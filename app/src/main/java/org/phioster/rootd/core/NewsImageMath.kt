package org.phioster.rootd.core

import java.security.MessageDigest

/** A picture response larger than this (header or counted while streaming) is dropped. */
const val PICTURE_MAX_BYTES = 4_000_000L
/** The picture files on disk are kept under this; the oldest-used go first. */
const val PICTURE_DISK_CAP_BYTES = 30_000_000L
/** The decoded pictures in memory, counted by their bitmaps' bytes. */
const val PICTURE_MEMORY_CAP_BYTES = 12_000_000
/** A picture that failed to download is not asked again for this long. */
const val PICTURE_RETRY_MS = 10 * 60_000L
/** Rows below the last visible one whose pictures may load already. */
const val PICTURE_AHEAD = 3
private const val MAX_EDGE = 8_000
private const val MAX_PIXELS = 40_000_000L
private const val MIN_OWN_EDGE = 100
private const val MIN_FEED_LOGO_EDGE = 48
private const val MAX_ASPECT = 4L
private const val MAX_SAMPLE = 1 shl 16
private const val HEX = "0123456789abcdef"

/** Where a row's picture comes from (spec 7.15): its own, or one of the source's fallbacks. */
enum class PictureKind { OWN, SOURCE_DEFAULT, FEED_LOGO, SITE_ICON }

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

/** An item's own picture: both edges at least 100 px, between 1:4 and 4:1, at most 40 MP. */
fun isUsablePicture(w: Int, h: Int): Boolean {
    if (w < MIN_OWN_EDGE || h < MIN_OWN_EDGE) return false
    if (w.toLong() * h > MAX_PIXELS) return false
    return w <= MAX_ASPECT * h && h <= MAX_ASPECT * w
}

/**
 * Whether decoded bounds are acceptable for a picture of [kind]: never absurd ones (an edge not positive or over
 * 8 000 px, more than 40 MP); an own picture by [isUsablePicture]; the feed's logo with a shorter edge of at
 * least 48 px; the source's default picture and the site icon at any size.
 */
fun pictureBoundsOk(kind: PictureKind, w: Int, h: Int): Boolean {
    if (w <= 0 || h <= 0 || w > MAX_EDGE || h > MAX_EDGE || w.toLong() * h > MAX_PIXELS) return false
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
 * The files to delete so that the rest fits [capBytes]: [files] are (name, last use), [sizes] their bytes (a
 * missing size counts 0); the least recently used first, ties by name.
 */
fun evictOrder(files: List<Pair<String, Long>>, sizes: Map<String, Long>, capBytes: Long): List<String> {
    var total = files.sumOf { (sizes[it.first] ?: 0L).coerceAtLeast(0L) }
    val out = ArrayList<String>()
    for ((name, _) in files.sortedWith(compareBy<Pair<String, Long>> { it.second }.thenBy { it.first })) {
        if (total <= capBytes) break
        total -= (sizes[name] ?: 0L).coerceAtLeast(0L)
        out += name
    }
    return out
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
 * The next picture to try for [item]: its own, else what [fallbackFor] gives for its [source] (null when the
 * source is unknown), skipping every address [blocked] says failed or was unusable in this process. Null: a
 * text row.
 */
fun nextPicture(
    item: NewsItem,
    source: NewsSource?,
    logo: SourceLogo?,
    nowMs: Long,
    blocked: (String) -> Boolean,
): Pair<String, PictureKind>? {
    item.image?.let { if (!blocked(it)) return it to PictureKind.OWN }
    if (source == null) return null
    val rejected = HashSet<String>()
    repeat(4) {
        val url = fallbackFor(source, logo, nowMs, rejected) ?: return null
        if (!blocked(url)) {
            val kind = when (url) {
                safeNewsUrl(source.fallbackImage) -> PictureKind.SOURCE_DEFAULT
                safeNewsUrl(logo?.feedLogo) -> PictureKind.FEED_LOGO
                else -> PictureKind.SITE_ICON
            }
            return url to kind
        }
        rejected += url
    }
    return null
}

/**
 * The addresses that gave no picture in this process: a failed download blocks for [PICTURE_RETRY_MS] (or until
 * the clock goes back), an unusable picture for good. At most [maxEntries], the least recently used dropped.
 * Safe from any thread.
 */
class PictureMisses(private val maxEntries: Int = 2_000) {
    private val map = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > maxEntries
    }

    @Synchronized
    fun record(url: String, nowMs: Long, permanent: Boolean) {
        map[url] = if (permanent) PERMANENT else nowMs
    }

    @Synchronized
    fun blocks(url: String, nowMs: Long): Boolean {
        val at = map[url] ?: return false
        if (at == PERMANENT) return true
        return at <= nowMs && nowMs - at < PICTURE_RETRY_MS
    }

    @Synchronized
    fun forget(url: String) {
        map.remove(url)
    }

    private companion object {
        const val PERMANENT = Long.MIN_VALUE
    }
}
