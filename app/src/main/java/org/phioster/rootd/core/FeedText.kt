package org.phioster.rootd.core

// Text helpers of the feed scanner (Feed.kt): entities, attributes, html to plain text. Every search here is bounded
// by its caller's range, so the scanner stays linear on hostile input.

/** Index of [c] in `s[from, to)`, or -1. */
internal fun indexIn(s: String, c: Char, from: Int, to: Int): Int {
    var k = from
    while (k < to) { if (s[k] == c) return k; k++ }
    return -1
}

/** Index of [str] starting inside `s[from, to - str.length]`, or -1. */
internal fun indexIn(s: String, str: String, from: Int, to: Int): Int {
    var k = from
    val last = to - str.length
    while (k <= last) { if (s.startsWith(str, k)) return k; k++ }
    return -1
}

/** Attributes of a tag between [from] and [to]: lower-case local names (prefix dropped), values entity-decoded; first wins. */
internal fun parseAttrs(s: String, from: Int, to: Int): Map<String, String> {
    val m = HashMap<String, String>()
    var i = from
    val end = minOf(to, s.length)
    while (i < end) {
        val c = s[i]
        if (c <= ' ' || c == '/') { i++; continue }
        val ns = i
        while (i < end && s[i] > ' ' && s[i] != '=' && s[i] != '>' && s[i] != '/') i++
        if (i == ns) { i++; continue }
        val full = s.substring(ns, i).lowercase()
        val name = full.substring(full.lastIndexOf(':') + 1)
        while (i < end && s[i] <= ' ') i++
        var value = ""
        if (i < end && s[i] == '=') {
            i++
            while (i < end && s[i] <= ' ') i++
            if (i < end && (s[i] == '"' || s[i] == '\'')) {
                val e = indexIn(s, s[i], i + 1, end).let { if (it < 0) end else it }
                value = s.substring(i + 1, e)
                i = e + 1
            } else {
                val vs = i
                while (i < end && s[i] > ' ' && s[i] != '>') i++
                value = s.substring(vs, i)
            }
        }
        if (name !in m) m[name] = decodeEntities(value)
    }
    return m
}

internal fun decodeEntities(v: String): String {
    if (v.indexOf('&') < 0) return v
    val sb = StringBuilder(v.length)
    var i = 0
    while (i < v.length) { if (v[i] == '&') i = appendEntity(v, i, v.length, sb) else { sb.append(v[i]); i++ } }
    return sb.toString()
}

private val ENTITIES = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0",
    "auml" to "ä", "ouml" to "ö", "uuml" to "ü", "Auml" to "Ä", "Ouml" to "Ö", "Uuml" to "Ü", "szlig" to "ß",
    "eacute" to "é", "egrave" to "è", "ecirc" to "ê", "Eacute" to "É", "aacute" to "á", "agrave" to "à", "acirc" to "â",
    "iacute" to "í", "oacute" to "ó", "ocirc" to "ô", "uacute" to "ú", "ccedil" to "ç", "ntilde" to "ñ",
    "ndash" to "–", "mdash" to "—", "hellip" to "…", "lsquo" to "‘", "rsquo" to "’", "sbquo" to "‚",
    "ldquo" to "“", "rdquo" to "”", "bdquo" to "„", "laquo" to "«", "raquo" to "»", "lsaquo" to "‹", "rsaquo" to "›",
    "euro" to "€", "copy" to "©", "reg" to "®", "trade" to "™", "deg" to "°", "middot" to "·", "bull" to "•",
    "shy" to "", "times" to "×", "divide" to "÷", "sect" to "§", "para" to "¶", "pound" to "£", "cent" to "¢",
    "yen" to "¥", "frac12" to "½", "thinsp" to "\u2009", "ensp" to "\u2002", "emsp" to "\u2003",
    "zwnj" to "", "zwj" to "", "lrm" to "", "rlm" to "",
)

/** Decodes the entity at [i] (`s[i] == '&'`, `i < to`) into [sb]; returns the index after it. Unknown ones stay literal. */
internal fun appendEntity(s: String, i: Int, to: Int, sb: StringBuilder): Int {
    val semi = indexIn(s, ';', i + 2, minOf(to, i + 13))   // an entity is at most 12 characters long
    if (semi < 0) { sb.append('&'); return i + 1 }
    if (s[i + 1] == '#') {
        val hex = semi > i + 2 && (s[i + 2] == 'x' || s[i + 2] == 'X')
        val ds = if (hex) i + 3 else i + 2
        if (ds >= semi || semi - ds > 8) { sb.append('&'); return i + 1 }
        var cp = 0L
        for (k in ds until semi) {
            val d = Character.digit(s[k], if (hex) 16 else 10)
            if (d < 0) { sb.append('&'); return i + 1 }
            cp = cp * (if (hex) 16 else 10) + d
        }
        if (cp in 1..0x10FFFF && cp !in 0xD800..0xDFFF) sb.appendCodePoint(cp.toInt())
        return semi + 1
    }
    val rep = ENTITIES[s.substring(i + 1, semi)] ?: run { sb.append('&'); return i + 1 }
    sb.append(rep)
    return semi + 1
}

private fun isBidiControl(c: Char) =
    c in '\u202A'..'\u202E' || c in '\u2066'..'\u2069' || c == '\u200E' || c == '\u200F' || c == '\u061C'

private val BLOCK_TAGS = setOf("br", "p", "div", "li", "tr", "td", "h1", "h2", "h3", "h4", "h5", "h6")

/** Plain text from feed HTML: tags dropped, entities decoded (once), whitespace folded, control and bidi characters removed. */
fun htmlToText(html: String, maxLength: Int = 300): String {
    if (maxLength <= 0) return ""
    val out = StringBuilder(minOf(html.length, maxLength, 4096) + 2)
    var pendingSpace = false
    fun emit(c: Char) {
        if (isBidiControl(c)) return
        if (c.isWhitespace() || Character.isSpaceChar(c) || Character.isISOControl(c)) { if (out.isNotEmpty()) pendingSpace = true; return }
        if (pendingSpace) { out.append(' '); pendingSpace = false }
        out.append(c)
    }
    val n = html.length
    var i = 0
    val one = StringBuilder(4)
    while (i < n && out.length <= maxLength) {
        val c = html[i]
        if (c == '<' && i + 1 < n && (html[i + 1].isLetter() || html[i + 1] == '/' || html[i + 1] == '!' || html[i + 1] == '?')) {
            val e = if (html.startsWith("<!--", i)) indexIn(html, "-->", i + 4, n).let { if (it < 0) n else it + 3 }
                    else indexIn(html, '>', i + 1, n).let { if (it < 0) n else it + 1 }
            var k = i + 1
            if (k < n && html[k] == '/') k++
            val ns = k
            while (k < e && k - ns < 3 && html[k].isLetterOrDigit()) k++
            if ((k == e || !html[k].isLetterOrDigit()) && html.substring(ns, k).lowercase() in BLOCK_TAGS && out.isNotEmpty()) pendingSpace = true
            i = e
        } else if (c == '&') {
            one.setLength(0)
            i = appendEntity(html, i, n, one)
            for (ch in one) emit(ch)
        } else { emit(c); i++ }
    }
    var len = minOf(out.length, maxLength)
    if (len in 1 until out.length && Character.isHighSurrogate(out[len - 1])) len--
    return out.substring(0, len).trimEnd()
}
