package org.phioster.rootd.core

import java.security.MessageDigest

// Targets (spec 7.17): what the prompt can open besides apps. Everything here is pure: other apps' text and the
// settings file are hostile input, so every label, name, link and id passes the checks of this file first.

const val MAX_TARGETS = 100
const val MAX_TARGET_TILES = 6
const val MAX_NAME = 24
const val MAX_LABEL = 60
const val MAX_SOURCE = 14
const val MAX_LINK = 2000
const val MAX_SHORTCUT_ID = 200
private const val MAX_MIME = 100

enum class TargetKind { SHORTCUT, LINK, FILE, FOLDER }

data class Target(
    val kind: TargetKind,
    /** The owner's name; empty only for a [TargetKind.SHORTCUT]. */
    val name: String = "",
    /** The cleaned original: shortcut label, file name, link host, folder name. */
    val label: String,
    val pkg: String = "",
    val shortcutId: String = "",
    /** SHORTCUT: the app's short name (`whatsapp`) and the derived word (`chat`). */
    val source: String = "",
    val word: String = "",
    /** LINK: the link; FILE: the document uri; FOLDER: the tree uri. */
    val uri: String = "",
    val mime: String = "",
    /** SHORTCUT: it came by an "add to home screen" request. */
    val added: Boolean = false,
) {
    /** `s:<pkg>/<shortcutId>`, else `l:` / `f:` / `d:` and the first 12 hex digits of the sha-256 of the uri. */
    val id: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        when (kind) {
            TargetKind.SHORTCUT -> "s:$pkg/$shortcutId"
            TargetKind.LINK -> "l:" + uriHash(uri)
            TargetKind.FILE -> "f:" + uriHash(uri)
            TargetKind.FOLDER -> "d:" + uriHash(uri)
        }
    }

    val shown: String get() = name.ifEmpty { label }
}

private fun uriHash(uri: String): String {
    val d = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray(Charsets.UTF_8))
    val sb = StringBuilder(12)
    for (i in 0 until 6) sb.append(Character.forDigit((d[i].toInt() shr 4) and 0xF, 16)).append(Character.forDigit(d[i].toInt() and 0xF, 16))
    return sb.toString()
}

/** Invisible or unpaired: zero-width space, word joiner, BOM, soft hyphen, lone surrogates. ZWNJ, ZWJ and VS16 stay (emoji). */
private fun isInvisible(cp: Int) = cp == 0x200B || cp == 0x2060 || cp == 0xFEFF || cp == 0x00AD || cp in 0xD800..0xDFFF
private fun isBidi(cp: Int) = cp == 0x200E || cp == 0x200F || cp == 0x061C || cp in 0x202A..0x202E || cp in 0x2066..0x2069
private fun isControl(cp: Int) = cp in 0..0x1F || cp in 0x7F..0x9F
private fun isFoldedSpace(cp: Int) = cp == 0x09 || cp == 0x0A || cp == 0x0B || cp == 0x0C || cp == 0x0D || Character.isSpaceChar(cp)

/**
 * Text of another app made safe to store and draw: control and bidi characters removed, runs of white space
 * folded to one space, trimmed, cut after [max] code points (never inside a surrogate pair). Never throws.
 */
fun cleanLabel(raw: CharSequence?, max: Int = MAX_LABEL): String = try {
    if (raw == null || max <= 0) ""
    else {
        val sb = StringBuilder(minOf(raw.length, max * 2))
        var count = 0
        var space = false
        var i = 0
        while (i < raw.length && count < max) {
            val cp = Character.codePointAt(raw, i)
            i += Character.charCount(cp)
            when {
                isFoldedSpace(cp) -> space = sb.isNotEmpty()
                isControl(cp) || isBidi(cp) || isInvisible(cp) -> Unit
                else -> {
                    if (space) { sb.append(' '); count++; space = false }
                    if (count < max) { sb.appendCodePoint(cp); count++ }
                }
            }
        }
        sb.toString().trimEnd()
    }
} catch (e: Exception) {
    ""
}

fun cleanName(raw: String): String = cleanLabel(raw, MAX_NAME)

private fun cutSource(s: String): String =
    if (s.codePointCount(0, s.length) <= MAX_SOURCE) s
    else s.substring(0, s.offsetByCodePoints(0, MAX_SOURCE - 1)) + "…"

/** The app's name as the tag of a hit: lowercase, at most 14 characters (13 and `…`); blank falls back to the last package segment. */
fun sourceLabel(appLabel: String?, pkg: String): String {
    val own = cleanLabel(appLabel).lowercase()
    if (own.isNotEmpty()) return cutSource(own)
    val seg = cleanLabel(pkg.substringAfterLast('.').ifBlank { pkg }).lowercase()
    return cutSource(seg)
}

fun validPackage(pkg: String?): Boolean =
    pkg != null && pkg.length in 1..200 && pkg.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '.' }

sealed interface LinkCheck {
    data class Ok(val link: String) : LinkCheck
    data object Empty : LinkCheck
    data object Forbidden : LinkCheck
    /** White space or a control character inside the link. */
    data object Spaces : LinkCheck
    data object TooLong : LinkCheck
}

private val FORBIDDEN_SCHEMES = setOf(
    "javascript", "file", "content", "intent", "android-app", "data", "blob", "about", "vbscript", "view-source", "filesystem", "jar",
)
private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.-]*):")
private val HOST_PORT = Regex("^[A-Za-z0-9.-]+:[0-9]{1,5}([/?#].*)?$")

private val DOTLESS_HOST_PORT = Regex("^([A-Za-z][A-Za-z0-9-]*):([0-9]{1,5})(/.*)?$")

/** Schemes whose address is (or may start with) a bare number: `tel:123` is never read as host `tel`, port 123. */
private val NUMBER_SCHEMES = setOf("tel", "sms", "smsto", "mms", "mmsto", "geo", "fax", "callto", "sip", "sips", "wtai", "facetime", "skype")

/**
 * `nas.local:8080/x`, `localhost:3000`, and (spec 7.17: `host:8080/x` is an address without a scheme) a dotless name
 * with a port 1–65535 followed by nothing or `/` (`serverhandy:8080`), unless the name is a scheme that takes a bare
 * number ([NUMBER_SCHEMES]: `tel:123`, `sms:5`, `geo:52` stay links of their scheme).
 */
private fun isHostPort(l: String): Boolean {
    if (HOST_PORT.matches(l)) {
        val host = l.substringBefore(':')
        if ('.' in host || host.equals("localhost", ignoreCase = true)) return true
    }
    return isDotlessHostPort(l)
}

private fun isDotlessHostPort(l: String): Boolean {
    val m = DOTLESS_HOST_PORT.matchEntire(l) ?: return false
    if (m.groupValues[1].lowercase() in NUMBER_SCHEMES) return false
    return m.groupValues[2].toInt() in 1..65535
}

/** `localhost`, `*.local` and private or link-local IPv4 literals: bare addresses of these get `http://`. */
private fun isLocalHost(l: String): Boolean {
    val host = l.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':').lowercase()
    if (host == "localhost" || host.endsWith(".local")) return true
    val p = host.split('.')
    if (p.size != 4 || p.any { it.isEmpty() || it.length > 3 || !it.all { c -> c in '0'..'9' } }) return false
    val n = p.map { it.toInt() }
    if (n.any { it > 255 }) return false
    return n[0] == 10 || n[0] == 127 || (n[0] == 172 && n[1] in 16..31) || (n[0] == 192 && n[1] == 168) || (n[0] == 169 && n[1] == 254)
}

/** What the owner typed as a link: `https://` put in front of a bare address, dangerous schemes and odd characters refused. */
fun checkLink(raw: String): LinkCheck {
    // A pasted link often brings a zero-width space or a BOM at an end: dropped there with the white space; inside it refuses.
    val l = raw.trim { it.isWhitespace() || it.code == 0x200B || it.code == 0x2060 || it.code == 0xFEFF || it.code == 0x00AD }
    if (l.isEmpty()) return LinkCheck.Empty
    if (l.length > MAX_LINK) return LinkCheck.TooLong
    if (l.codePoints().anyMatch { isControl(it) || isFoldedSpace(it) || Character.isWhitespace(it) }) return LinkCheck.Spaces
    if (l.codePoints().anyMatch { isBidi(it) || isInvisible(it) }) return LinkCheck.Forbidden
    if (l.startsWith("/") || l.startsWith("\\")) return LinkCheck.Forbidden
    val scheme = SCHEME.find(l)?.groupValues?.get(1)?.lowercase()
    if (scheme != null && scheme in FORBIDDEN_SCHEMES) return LinkCheck.Forbidden
    val out = when {
        // A dotless name with a port is a machine on the home network: plain http like the other local addresses.
        scheme == null || isHostPort(l) -> (if (isLocalHost(l) || isDotlessHostPort(l)) "http://" else "https://") + l
        else -> scheme + l.substring(scheme.length)
    }
    if (out.length > MAX_LINK) return LinkCheck.TooLong
    if ((scheme == "http" || scheme == "https") && out.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#').isEmpty())
        return LinkCheck.Forbidden
    return LinkCheck.Ok(out)
}

/** The host without `www.` (and without user info and port) for a web link, else the scheme. */
fun linkLabel(link: String): String {
    val scheme = SCHEME.find(link)?.groupValues?.get(1)?.lowercase()
    val text = if (link.contains("://") && scheme != null) {
        link.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfterLast('@').substringBefore(':').lowercase().removePrefix("www.")
    } else scheme ?: ""
    return cleanLabel(text).ifEmpty { "link" }
}

/** A file's display name as the owner's start name: cleaned, a short extension dropped, `file` when nothing is left. */
fun fileBaseName(displayName: String?): String {
    val n = cleanLabel(displayName)
    val dot = n.lastIndexOf('.')
    val base = if (dot > 0 && n.length - dot - 1 in 1..8 && !n.substring(dot).contains(' ')) n.substring(0, dot) else n
    return base.trimEnd().ifEmpty { "file" }
}

/** The small word right of a hit: `whatsapp chat`, `spotify`, `link`, `file`, `folder`. */
fun targetTag(t: Target): String = when (t.kind) {
    TargetKind.SHORTCUT -> (t.source.ifEmpty { "shortcut" }) + if (t.word.isNotEmpty()) " ${t.word}" else ""
    TargetKind.LINK -> "link"
    TargetKind.FILE -> "file"
    TargetKind.FOLDER -> "folder"
}

/** The dim line under a row of settings → shortcuts: [targetTag], and what is wrong with the entry itself. */
fun targetRowTag(t: Target, state: OpenResult?): String = targetTag(t) + when (state) {
    OpenResult.GONE -> " · gone"
    OpenResult.APP_MISSING -> " · app missing"
    OpenResult.NO_ACCESS -> " · no access"
    else -> ""
}

/** The small label above a target tile. */
fun targetTileLabel(t: Target): String = when (t.kind) {
    TargetKind.SHORTCUT -> t.source.ifEmpty { "shortcut" }
    TargetKind.LINK -> "link"
    TargetKind.FILE -> "file"
    TargetKind.FOLDER -> "folder"
}

sealed interface NewTarget {
    data class Added(val target: Target) : NewTarget
    data class Refused(val line: String) : NewTarget
}

private fun refuseOrAdd(t: Target, existing: List<Target>): NewTarget = when {
    existing.any { it.id == t.id } -> NewTarget.Refused("already there")
    existing.size >= MAX_TARGETS -> NewTarget.Refused("list is full ($MAX_TARGETS)")
    else -> NewTarget.Added(t)
}

fun newLink(name: String, raw: String, existing: List<Target>): NewTarget {
    val n = cleanName(name)
    if (n.isEmpty() || raw.isBlank()) return NewTarget.Refused("name and link needed")
    val link = when (val c = checkLink(raw)) {
        is LinkCheck.Ok -> c.link
        LinkCheck.Empty -> return NewTarget.Refused("name and link needed")
        LinkCheck.Forbidden -> return NewTarget.Refused("this kind of link is not allowed")
        LinkCheck.Spaces -> return NewTarget.Refused("links cannot contain spaces")
        LinkCheck.TooLong -> return NewTarget.Refused("link too long")
    }
    return refuseOrAdd(Target(TargetKind.LINK, name = n, label = linkLabel(link), uri = link), existing)
}

/** A file or folder the owner picked; [uri] must be a `content://` address of the system picker. */
fun newDocument(kind: TargetKind, uri: String, displayName: String?, mime: String?, existing: List<Target>): NewTarget {
    if ((kind != TargetKind.FILE && kind != TargetKind.FOLDER) || !uri.startsWith("content://") || uri.length > MAX_LINK || uri.any { isControl(it.code) })
        return NewTarget.Refused("could not add")
    val t = if (kind == TargetKind.FILE) {
        val label = cleanLabel(displayName).ifEmpty { "file" }
        Target(kind, name = cleanName(fileBaseName(displayName)).ifEmpty { "file" }, label = label, uri = uri,
            mime = cleanLabel(mime, MAX_MIME).ifEmpty { "*/*" })
    } else {
        val label = cleanLabel(displayName).ifEmpty { "folder" }
        Target(kind, name = cleanName(label), label = label, uri = uri)
    }
    return refuseOrAdd(t, existing)
}

enum class PinOutcome {
    ADDED, ALREADY, INVALID, FULL, WIDGET,
    /** Accepted, but RootD may not ask the system whether the shortcut is real (not the home app): nothing stored. */
    NOT_HOME,
}

fun pinLine(outcome: PinOutcome, name: String): String = when (outcome) {
    PinOutcome.ADDED -> "added: $name"
    PinOutcome.ALREADY -> "already there: $name"
    PinOutcome.INVALID -> "could not add"
    PinOutcome.FULL -> "list is full ($MAX_TARGETS)"
    PinOutcome.WIDGET -> "widgets: long press on the home screen"
    PinOutcome.NOT_HOME -> openLine(OpenResult.NOT_HOME, name) ?: "could not add"
}
