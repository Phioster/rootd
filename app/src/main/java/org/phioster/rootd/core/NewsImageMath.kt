package org.phioster.rootd.core

import java.security.MessageDigest

/** A picture response larger than this (header or counted while streaming) is dropped. */
const val PICTURE_MAX_BYTES = 4_000_000L
/** The picture files on disk are kept under this; the oldest-used go first. */
const val PICTURE_DISK_CAP_BYTES = 30_000_000L
/** The decoded pictures in memory, counted by their bitmaps' bytes. */
const val PICTURE_MEMORY_CAP_BYTES = 12_000_000
/** No decoded picture is larger than this (4 bytes a pixel); planned from the bounds before decoding. */
const val PICTURE_MAX_DECODED_BYTES = 8_000_000L
/** At most this many picture files on disk. */
const val PICTURE_DISK_MAX_FILES = 600
/** The deny list keeps at most this many hashes. */
const val PICTURE_DENY_MAX = 200
/** A picture that failed to download is not asked again for this long. */
const val PICTURE_RETRY_MS = 10 * 60_000L
/**
 * Rows below the last visible one whose pictures may load already, if the list has composed them at all (it
 * composes only what is in view and the next row or so it prepares while scrolling; a row it never composes
 * asks nothing).
 */
const val PICTURE_AHEAD = 3
private const val MAX_EDGE = 8_000
// Progressive JPEG needs buffers for the whole picture whatever the sampling.
private const val MAX_PIXELS = 24_000_000L
// Interlaced PNG and similar need a full-size buffer whatever the sampling.
private const val MAX_PIXELS_NOT_JPEG = 16_000_000L
private const val MARKER_PREFIX = "decoding-"
private const val MIN_OWN_EDGE = 100
private const val MIN_FEED_LOGO_EDGE = 48
private const val MAX_ASPECT = 4L
private const val MAX_SAMPLE = 1 shl 16
private const val HEX = "0123456789abcdef"

/** Where a row's picture comes from (spec 7.15): its own, or one of the source's fallbacks. */
enum class PictureKind { OWN, SOURCE_DEFAULT, FEED_LOGO, SITE_ICON }

/** What a row ended with: the picture's address and kind, or both null for a text row. */
data class PictureChoice(val url: String?, val kind: PictureKind?)

/** A rectangle in pixels. */
data class PicRect(val x: Int, val y: Int, val w: Int, val h: Int)

/**
 * The `inSampleSize` for a [srcW]×[srcH] picture drawn at [wantW]×[wantH]: the largest power of two that keeps
 * both decoded edges at least as large as wanted (so the limiting edge ends below twice the wanted one); 1 for a
 * source smaller than wanted or any size that is not positive.
 */
fun sampleSize(srcW: Int, srcH: Int, wantW: Int, wantH: Int): Int {
    if (srcW <= 0 || srcH <= 0 || wantW <= 0 || wantH <= 0) return 1
    var s = 1
    while (s < MAX_SAMPLE && srcW / (s * 2L) >= wantW && srcH / (s * 2L) >= wantH) s *= 2
    return s
}

/** An item's own picture: both edges at least 100 px, between 1:4 and 4:1, at most 24 MP. */
fun isUsablePicture(w: Int, h: Int): Boolean {
    if (w < MIN_OWN_EDGE || h < MIN_OWN_EDGE) return false
    if (w.toLong() * h > MAX_PIXELS) return false
    return w <= MAX_ASPECT * h && h <= MAX_ASPECT * w
}

/**
 * Whether decoded bounds are acceptable for a picture of [kind]: never absurd ones (an edge not positive or over
 * 8 000 px, more than 24 MP for a [jpeg], more than 16 MP for anything else); an own picture by
 * [isUsablePicture]; the feed's logo with a shorter edge of at least 48 px; the source's default picture and the
 * site icon at any size.
 */
fun pictureBoundsOk(kind: PictureKind, w: Int, h: Int, jpeg: Boolean = true): Boolean {
    if (w <= 0 || h <= 0 || w > MAX_EDGE || h > MAX_EDGE) return false
    if (w.toLong() * h > (if (jpeg) MAX_PIXELS else MAX_PIXELS_NOT_JPEG)) return false
    return when (kind) {
        PictureKind.OWN -> isUsablePicture(w, h)
        PictureKind.FEED_LOGO -> minOf(w, h) >= MIN_FEED_LOGO_EDGE
        PictureKind.SOURCE_DEFAULT, PictureKind.SITE_ICON -> true
    }
}

/** The disk cache's file name for [url]: its SHA-256 in lowercase hex (never a path character). */
fun cacheFileName(url: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
    val sb = StringBuilder(64)
    for (b in digest) {
        val v = b.toInt() and 0xff
        sb.append(HEX[v ushr 4]).append(HEX[v and 0x0f])
    }
    return sb.toString()
}

/**
 * The files to delete so that the rest fits [capBytes] and [maxFiles]: [files] are (name, last use), [sizes]
 * their bytes (a missing size counts 0), [pinnedBytes] what files outside the list (being written) take; the
 * least recently used first, ties by name.
 */
fun evictOrder(
    files: List<Pair<String, Long>>,
    sizes: Map<String, Long>,
    capBytes: Long,
    maxFiles: Int = Int.MAX_VALUE,
    pinnedBytes: Long = 0L,
): List<String> {
    var total = pinnedBytes.coerceAtLeast(0L) + files.sumOf { (sizes[it.first] ?: 0L).coerceAtLeast(0L) }
    var count = files.size
    val out = ArrayList<String>()
    for ((name, _) in files.sortedWith(compareBy<Pair<String, Long>> { it.second }.thenBy { it.first })) {
        if (total <= capBytes && count <= maxFiles) break
        total -= (sizes[name] ?: 0L).coerceAtLeast(0L)
        count--
        out += name
    }
    return out
}

/**
 * How to decode a picture: [region] of the source (null: all of it), every [sample]th pixel, giving about
 * [outW]×[outH] px.
 */
data class DecodePlan(val region: PicRect?, val sample: Int, val outW: Int, val outH: Int)

/**
 * The plan for a [srcW]×[srcH] picture of [kind] in a [slotW]×[slotH] px slot, or null when [pictureBoundsOk]
 * refuses it. An own picture with [crop] decodes only its [cropRect] (both edges below twice the slot); without
 * [crop] (the format has no region decoder) the whole picture so that the crop still covers the slot. A fallback
 * is fitted: sampled so that its fitted size ([fitRect]) is still covered, i.e. by its longer edge. Sampled
 * further until the result is at most [PICTURE_MAX_DECODED_BYTES] at 4 bytes a pixel.
 */
fun decodePlan(kind: PictureKind, srcW: Int, srcH: Int, jpeg: Boolean, slotW: Int, slotH: Int, crop: Boolean): DecodePlan? {
    if (slotW <= 0 || slotH <= 0 || !pictureBoundsOk(kind, srcW, srcH, jpeg)) return null
    val region = if (kind == PictureKind.OWN && crop) cropRect(srcW, srcH, slotW, slotH) else null
    val w = region?.w ?: srcW
    val h = region?.h ?: srcH
    var sample = if (kind == PictureKind.OWN) {
        sampleSize(w, h, slotW, slotH)
    } else {
        // By the edge that meets the slot's edge when fitted (the longer one relative to the slot).
        val fit = fitRect(srcW, srcH, slotW, slotH)
        if (srcW.toLong() * slotH >= srcH.toLong() * slotW) sampleSize(srcW, srcW, fit.w, fit.w) else sampleSize(srcH, srcH, fit.h, fit.h)
    }
    while (sample <= MAX_SAMPLE) {
        val outW = ceilDiv(w, sample)
        val outH = ceilDiv(h, sample)
        if (outW.toLong() * outH * 4 <= PICTURE_MAX_DECODED_BYTES) return DecodePlan(region, sample, outW, outH)
        sample *= 2
    }
    return null
}

private fun ceilDiv(a: Int, b: Int): Int = ((a.toLong() + b - 1) / b).toInt()

/**
 * The address a picture is asked at: a safe `https` one as it is, `http` asked as `https`; null for anything
 * else, also for a host that is an IPv4 address (names only, as `localhost` and IPv6 literals already are).
 */
fun pictureRequestUrl(url: String?): String? {
    val u = feedRequestUrl(url) ?: return null
    val rest = u.substring("https://".length)
    val end = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
    val host = rest.substring(0, end).substringBefore(':')
    if (numericHost(host)) return null
    return u
}

/**
 * A host that `inet_aton` would read as an IPv4 address: every label decimal (also with leading zeros, octal)
 * or `0x` hexadecimal, as in `127.0.0.1`, `0x7f.1`, `2130706433`.
 */
private fun numericHost(host: String): Boolean = host.split('.').all { label ->
    val l = label.lowercase()
    when {
        l.startsWith("0x") -> l.substring(2).all { it in '0'..'9' || it in 'a'..'f' }
        else -> l.isNotEmpty() && l.all { it in '0'..'9' }
    }
}

/** At most this many redirects are followed for one picture. */
const val PICTURE_MAX_REDIRECTS = 5

/** A redirect target may be this long (signed CDN addresses are long); a first address keeps the shorter limit. */
const val PICTURE_REDIRECT_MAX_URL = 8192

/**
 * Where a picture request may be redirected to (the resolved `Location`): an `https` address of at most
 * [PICTURE_REDIRECT_MAX_URL] characters, without blanks or control characters, whose host is a real name: never
 * `http`, an IPv4 address in any form or an IPv6 literal, or a host without a dot (`localhost`, a name of the
 * home network); else null and the redirect is not followed.
 */
fun pictureRedirectUrl(location: String?): String? {
    val u = location ?: return null
    if (u.length > PICTURE_REDIRECT_MAX_URL || !u.startsWith("https://", ignoreCase = true)) return null
    if (u.any { it.isWhitespace() || it.isISOControl() }) return null
    val host = urlHost(u) ?: return null
    // OkHttp reads `\` as a path separator and decodes `%` in hosts: such a raw host may be an IP address after all.
    if ('\\' in host || '%' in host) return null
    return if (numericHost(host)) null else u
}

/**
 * The next address of a redirected picture request: `Location` [location] resolved against [current] (absolute,
 * `//host/…`, `/path`, `?query` or a path relative to the current folder), checked by [pictureRedirectUrl];
 * null after [hops] = [PICTURE_MAX_REDIRECTS] redirects, without a `Location`, or for a target not allowed.
 */
fun pictureRedirectHop(current: String, location: String?, hops: Int): String? {
    if (hops >= PICTURE_MAX_REDIRECTS) return null
    val loc = location?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val scheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").find(loc)
    val schemeEnd = current.indexOf("://").takeIf { it > 0 } ?: return null
    val afterScheme = current.substring(schemeEnd + 3)
    val authorityEnd = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
        .let { if (it < 0) afterScheme.length else it }
    val origin = current.substring(0, schemeEnd + 3 + authorityEnd)
    val pathAndMore = afterScheme.substring(authorityEnd)
    val path = pathAndMore.substringBefore('?').substringBefore('#')
    val resolved = when {
        scheme != null -> loc
        loc.startsWith("//") -> current.substring(0, schemeEnd + 1) + loc
        loc.startsWith("/") -> origin + loc
        loc.startsWith("?") -> origin + path + loc
        loc.startsWith("#") -> origin + pathAndMore.substringBefore('#') + loc
        else -> origin + path.substringBeforeLast('/', "") + "/" + loc
    }
    return pictureRedirectUrl(resolved)
}

/** Whether a file of the picture folder is a cached picture (its name a [cacheFileName]). */
fun isCacheEntryName(name: String): Boolean = name.length == 64 && name.all { it in '0'..'9' || it in 'a'..'f' }

/** The marker file that stands while the picture with [hash] is decoded for the first time. */
fun markerName(hash: String): String = MARKER_PREFIX + hash

/** The hash of a [markerName], or null for any other name. */
fun markerHash(name: String): String? =
    if (name.startsWith(MARKER_PREFIX)) name.substring(MARKER_PREFIX.length).takeIf(::isCacheEntryName) else null

/** The deny list file's hashes: valid ones only, each once, the last [PICTURE_DENY_MAX]. */
fun parseDenyList(text: String): List<String> =
    addDenied(emptyList(), text.lineSequence().map { it.trim() }.toList(), PICTURE_DENY_MAX)

/** [list] with the valid [new] hashes appended (each once), at most [max], the oldest dropped. */
fun addDenied(list: List<String>, new: List<String>, max: Int = PICTURE_DENY_MAX): List<String> {
    val out = LinkedHashSet<String>()
    for (h in list) if (isCacheEntryName(h)) out += h
    for (h in new) if (isCacheEntryName(h)) out += h
    return out.toList().takeLast(max.coerceAtLeast(0))
}

/** The centred part of a [srcW]×[srcH] picture with the shape of a [boxW]×[boxH] box (crop to fill). */
fun cropRect(srcW: Int, srcH: Int, boxW: Int, boxH: Int): PicRect {
    if (srcW <= 0 || srcH <= 0) return PicRect(0, 0, 0, 0)
    if (boxW <= 0 || boxH <= 0) return PicRect(0, 0, srcW, srcH)
    // srcW / srcH > boxW / boxH: the source is wider, its sides are cut.
    return if (srcW.toLong() * boxH > srcH.toLong() * boxW) {
        val w = (srcH.toLong() * boxW / boxH).toInt().coerceIn(1, srcW)
        PicRect((srcW - w) / 2, 0, w, srcH)
    } else {
        val h = (srcW.toLong() * boxH / boxW).toInt().coerceIn(1, srcH)
        PicRect(0, (srcH - h) / 2, srcW, h)
    }
}

/** Where a [srcW]×[srcH] picture goes, whole and centred, in a [boxW]×[boxH] box (fit, scaled up or down). */
fun fitRect(srcW: Int, srcH: Int, boxW: Int, boxH: Int): PicRect {
    if (srcW <= 0 || srcH <= 0 || boxW <= 0 || boxH <= 0) return PicRect(0, 0, 0, 0)
    val scale = minOf(boxW.toDouble() / srcW, boxH.toDouble() / srcH)
    val w = Math.round(srcW * scale).toInt().coerceIn(1, boxW)
    val h = Math.round(srcH * scale).toInt().coerceIn(1, boxH)
    return PicRect((boxW - w) / 2, (boxH - h) / 2, w, h)
}

/** Whether row [index] may load its picture: it is in view ([firstVisible]..[lastVisible]) or up to [ahead] below. */
fun picturesMayLoad(index: Int, firstVisible: Int, lastVisible: Int, ahead: Int = PICTURE_AHEAD): Boolean =
    index >= 0 && lastVisible >= firstVisible && index >= firstVisible && index <= lastVisible + ahead

/** A row's layout for its picture: the hero only for the top row with its own picture; no picture, a text row. */
fun pictureRowKind(index: Int, kind: PictureKind?): NewsRowKind = when {
    kind == null -> NewsRowKind.TEXT
    index == 0 && kind == PictureKind.OWN -> NewsRowKind.HERO
    else -> NewsRowKind.THUMB
}

/**
 * Every picture [item] could show, best first: its own, then what [fallbackFor] gives for its [source] (none when
 * the source is unknown): the source's default picture, the feed's logo, the site icon.
 */
fun pictureCandidates(item: NewsItem, source: NewsSource?, logo: SourceLogo?, nowMs: Long): List<Pair<String, PictureKind>> {
    val out = ArrayList<Pair<String, PictureKind>>()
    item.image?.let { out += it to PictureKind.OWN }
    if (source == null) return out
    val rejected = HashSet<String>()
    repeat(3) {
        val url = fallbackFor(source, logo, nowMs, rejected) ?: return out
        val kind = when (url) {
            safeNewsUrl(source.fallbackImage) -> PictureKind.SOURCE_DEFAULT
            safeNewsUrl(logo?.feedLogo) -> PictureKind.FEED_LOGO
            else -> PictureKind.SITE_ICON
        }
        out += url to kind
        rejected += url
    }
    return out
}

/** What a remembered miss says about an address and kind right now. */
enum class MissState { NONE, DEFINITE, INCONCLUSIVE }

/** How one candidate of a row ended: its picture shows, a definite no, or nothing known. */
enum class CandidateEnd { PICTURE, DEFINITE, INCONCLUSIVE }

/**
 * The one rule for keeping a row's result for the process: every candidate before the picture shown (for a text
 * row, every candidate) ended definitely (gone, refused for its kind, denied, a bad address). One that was tried
 * and gave nothing known, hit a disk failure, or was skipped for a recent such failure makes the result count for
 * this visit of the page only. No candidate at all: a text row for good.
 */
fun keepRowForProcess(ends: List<CandidateEnd>): Boolean = ends.none { it == CandidateEnd.INCONCLUSIVE }

/** The placeholder of a row never seen before: the first candidate [miss] does not block; null: a text row. */
fun firstPicture(candidates: List<Pair<String, PictureKind>>, miss: (String, PictureKind) -> MissState): Pair<String, PictureKind>? =
    candidates.firstOrNull { miss(it.first, it.second) == MissState.NONE }

/** What a try gives without asking while a miss is remembered: a definite miss is a definite no. Null: ask. */
fun blockedTry(state: MissState): PictureTry? = when (state) {
    MissState.NONE -> null
    MissState.DEFINITE -> PictureTry.GONE
    MissState.INCONCLUSIVE -> PictureTry.UNAVAILABLE
}

/**
 * How a row's chain ended: the picture that loaded ([url] null: none), whether that is final ([keepRowForProcess]),
 * and how each candidate it came to ended, in the candidates' order.
 */
class ChainEnd(val url: String?, val kind: PictureKind?, val keep: Boolean, val ends: List<CandidateEnd>)

/**
 * A row's chain: each candidate in order, skipped when [miss] blocks it, else [fetch]ed (the caller waits there
 * until the row may load); it stops at the first picture, and at a disk failure (the next candidates would fail
 * the same way).
 */
suspend fun runPictureChain(
    candidates: List<Pair<String, PictureKind>>,
    miss: (String, PictureKind) -> MissState,
    fetch: suspend (String, PictureKind) -> PictureTry,
): ChainEnd {
    val ends = ArrayList<CandidateEnd>()
    for ((url, kind) in candidates) {
        val got = blockedTry(miss(url, kind)) ?: fetch(url, kind)
        when (got) {
            PictureTry.OK -> return ChainEnd(url, kind, keepRowForProcess(ends), ends + CandidateEnd.PICTURE)
            PictureTry.GONE -> ends += CandidateEnd.DEFINITE
            PictureTry.UNAVAILABLE -> ends += CandidateEnd.INCONCLUSIVE
            PictureTry.DISK -> return ChainEnd(null, null, false, ends + CandidateEnd.INCONCLUSIVE)
        }
    }
    return ChainEnd(null, null, keepRowForProcess(ends), ends)
}

/** What a row shows after a chain, and whether that is [final] (kept for the process) or tried again next visit. */
class RowResult(val choice: PictureChoice, val final: Boolean)

/**
 * A row that showed [prev] (a picture, or text) and whose chain ran again over [candidates]: it takes the chain's
 * [end] when that is a picture and [prev]'s own candidate did not end with nothing known (so: a better one
 * loaded, or the shown one is definitely gone), or when the end is final, or when it is text and the shown
 * picture is definitely gone. Else it stays exactly as it is, not final: nothing visible happens. When [prev]'s
 * picture could not be shown in this visit ([prevShown] false: not in memory or on disk, and the try said
 * nothing), the row takes the chain's end (a picture there is, else text) for this visit: never an empty box;
 * not final while that picture's candidate ended with nothing known, so the next visit tries again.
 */
fun retriedRow(prev: PictureChoice, candidates: List<Pair<String, PictureKind>>, end: ChainEnd, prevShown: Boolean = true): RowResult {
    if (!prevShown) return RowResult(PictureChoice(end.url, end.kind), end.keep)
    val prevEnd = end.ends.getOrNull(candidates.indexOfFirst { it.first == prev.url && it.second == prev.kind })
    val stays = prevEnd == CandidateEnd.INCONCLUSIVE || (end.url == null && !end.keep && prevEnd != CandidateEnd.DEFINITE)
    return if (stays) RowResult(prev, false) else RowResult(PictureChoice(end.url, end.kind), end.keep)
}

/**
 * The addresses that gave no picture in this process, per address and kind (a picture too small to be an own
 * picture may still be a site icon): a failure blocks for [PICTURE_RETRY_MS] (or until the clock goes back), an
 * unusable picture for good. A miss is [definite] (404/410, not a picture, unusable) or inconclusive (offline, a
 * timeout, memory; the default for one that is not [permanent]). At most [maxEntries], the least recently used
 * dropped. Safe from any thread.
 */
class PictureMisses(private val maxEntries: Int = 2_000) {
    private class Miss(val atMs: Long, val permanent: Boolean, val definite: Boolean)

    private val map = object : LinkedHashMap<String, Miss>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Miss>?): Boolean = size > maxEntries
    }

    @Synchronized
    fun record(url: String, kind: PictureKind, nowMs: Long, permanent: Boolean, definite: Boolean = permanent) {
        map[key(url, kind)] = Miss(nowMs, permanent, definite || permanent)
    }

    @Synchronized
    fun state(url: String, kind: PictureKind, nowMs: Long): MissState {
        val m = map[key(url, kind)] ?: return MissState.NONE
        val active = m.permanent || (m.atMs <= nowMs && nowMs - m.atMs < PICTURE_RETRY_MS)
        return when {
            !active -> MissState.NONE
            m.definite -> MissState.DEFINITE
            else -> MissState.INCONCLUSIVE
        }
    }

    fun blocks(url: String, kind: PictureKind, nowMs: Long): Boolean = state(url, kind, nowMs) != MissState.NONE

    /** A visit start: the inconclusive failures are asked again; definite ones stay. */
    @Synchronized
    fun clearTransient() {
        map.values.removeAll { !it.definite }
    }

    @Synchronized
    fun forget(url: String, kind: PictureKind) {
        map.remove(key(url, kind))
    }

    private fun key(url: String, kind: PictureKind) = kind.name + " " + url

}

/**
 * The visits of the news page and what each row last showed, for the process (the page object comes and goes).
 * A visit starts each time the page becomes shown and on a pull ([newVisit]): every inconclusive miss is
 * dropped. A row's last result is final (every candidate before it ended definitely) or not; a row that is not
 * final is drawn as last time and its chain runs again once per visit, from the top ([retriedRow]). While the
 * page simply stays open nothing is tried again. At most [maxRows] rows, the least recently used dropped. Safe
 * from any thread.
 */
class PictureVisits(
    val misses: PictureMisses = PictureMisses(),
    private val maxRows: Int = 2_000,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private class Last(val choice: PictureChoice, val final: Boolean, val visit: Int)

    private val rows = object : LinkedHashMap<String, Last>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Last>?): Boolean = size > maxRows
    }
    private var visit = 0

    @Synchronized
    fun newVisit() {
        misses.clearTransient()
        visit++
    }

    /**
     * What row [rowKey] with its own picture [image] draws when it is built: what it showed last, else (never
     * seen) its first candidate without a miss as the placeholder. Changes nothing.
     */
    fun shown(rowKey: String, image: String?, candidates: List<Pair<String, PictureKind>>): PictureChoice {
        last(rowKey, image)?.let { return it.choice }
        val first = firstPicture(candidates, ::miss)
        return PictureChoice(first?.first, first?.second)
    }

    /**
     * The row's work, each time it is composed and at each visit; returns what it shows from now on. The picture
     * it shows is [fetch]ed first (from memory or disk at once). The chain runs for a row never seen, for one
     * that is not final once per visit, when the shown picture is definitely gone now, and when it cannot be
     * shown in this visit (gone from memory and disk, the try inconclusive: [retriedRow] with `prevShown` false).
     * The visit is read once, at the start: a visit that starts while the chain runs still runs the row again.
     */
    suspend fun load(
        rowKey: String,
        image: String?,
        candidates: List<Pair<String, PictureKind>>,
        fetch: suspend (String, PictureKind) -> PictureTry,
    ): PictureChoice {
        val visit = visitNow()
        val last = last(rowKey, image)
        var run = last == null || (!last.final && last.visit != visit)
        val prev = last?.choice
        val prevTry = if (prev?.url != null && prev.kind != null) fetch(prev.url, prev.kind) else null
        val prevShown = prevTry != PictureTry.UNAVAILABLE && prevTry != PictureTry.DISK
        if (prevTry == PictureTry.GONE || !prevShown) run = true
        if (prev != null && !run) return prev
        val end = runPictureChain(candidates, ::miss, fetch)
        val result = if (prev == null) RowResult(PictureChoice(end.url, end.kind), end.keep) else retriedRow(prev, candidates, end, prevShown)
        synchronized(this) { rows[rowKey + "\n" + image] = Last(result.choice, result.final, visit) }
        return result.choice
    }

    private fun miss(url: String, kind: PictureKind): MissState = misses.state(url, kind, now())

    @Synchronized
    private fun last(rowKey: String, image: String?): Last? = rows[rowKey + "\n" + image]

    @Synchronized
    private fun visitNow(): Int = visit
}

/** What a row's bitmap held from an earlier load means for the slot it is in now. */
enum class HeldPicture { USE, DRAW_AND_RELOAD, RELOAD }

/**
 * A bitmap decoded for the hero ([heldHero] true) or a thumbnail, or none (null), in a hero or thumbnail slot:
 * the same size is used; a hero bitmap in a thumbnail is drawn until the thumbnail's size is there; a thumbnail
 * crop is never stretched over the hero.
 */
fun heldPicture(heldHero: Boolean?, slotHero: Boolean): HeldPicture = when {
    heldHero == null -> HeldPicture.RELOAD
    heldHero == slotHero -> HeldPicture.USE
    heldHero -> HeldPicture.DRAW_AND_RELOAD
    else -> HeldPicture.RELOAD
}

/**
 * One try of a row's chain: a picture, a definite no ([GONE]), nothing known ([UNAVAILABLE]: offline, timeout,
 * memory), or our own disk failed ([DISK]).
 */
enum class PictureTry { OK, GONE, UNAVAILABLE, DISK }

/**
 * After a safe start, how long the news pictures stay paused when no widget is paused: until the run has passed
 * the crash guard's [QUICK_CRASH_WINDOW_MS] since [firstActivityAtMs] (0 = now). Null: not by itself (widgets
 * are paused, `[load widgets]` lifts it; or no activity yet).
 */
fun picturePauseLeftMs(firstActivityAtMs: Long?, nowMs: Long, widgetsPaused: Boolean): Long? {
    if (widgetsPaused || firstActivityAtMs == null) return null
    return (QUICK_CRASH_WINDOW_MS - (nowMs - firstActivityAtMs)).coerceIn(0L, QUICK_CRASH_WINDOW_MS)
}


/**
 * Whether the news page is paused (no feed refresh by a page show, no pictures) when it is shown: [flag] is the
 * process's pause after a safe start; it ends once [leftMs] ([picturePauseLeftMs]) says 0. Asked at each page
 * show, so a pause lifted meanwhile counts at once.
 */
fun newsPausedAt(flag: Boolean, leftMs: () -> Long?): Boolean = flag && leftMs() != 0L

/**
 * The pause lifted while the news page is shown (visible and resumed): [update] says true exactly once, at the
 * flip from paused to not paused seen while visible; the caller then asks for one page-show refresh (the
 * 15-minute rule still applies). A lift while hidden, or one made by the page show itself, asks nothing: that
 * show's own refresh covers it. Main thread only.
 */
class NewsPauseLift {
    private var pausedWhileVisible = false

    fun update(visible: Boolean, paused: Boolean): Boolean {
        if (!visible) {
            pausedWhileVisible = false
            return false
        }
        if (paused) {
            pausedWhileVisible = true
            return false
        }
        val lifted = pausedWhileVisible
        pausedWhileVisible = false
        return lifted
    }
}

private val PICTURE_FORMATS = setOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/heif", "image/avif")

/** The formats a picture is decoded from (the bounds' MIME type); anything else is refused for good. */
fun pictureFormatAllowed(mime: String?): Boolean = mime != null && mime.lowercase() in PICTURE_FORMATS
