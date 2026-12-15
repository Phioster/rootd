package org.phioster.rootd.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

// Tolerant RSS 2.0 / RSS 1.0 / Atom reading (spec 7.15). A hand-written forward scanner instead of an XML parser:
// real feeds are often not well-formed, and here a broken entry costs that entry, never the feed. Everything is
// read in one pass over the text (no substring of the remainder, no regex), and nothing in here may throw.

data class FeedItem(val title: String, val link: String, val publishedMs: Long, val image: String?)   // publishedMs 0 = no usable date

/** Items plus document-level data. [logo] is the feed's own picture (RSS channel image, itunes:image, Atom logo/icon). */
data class FeedScan(val items: List<FeedItem>, val logo: String?)

fun parseFeed(text: String, maxItems: Int = 60): List<FeedItem> = scanFeed(text, maxItems).items

fun scanFeed(text: String, maxItems: Int = 60): FeedScan = FeedScanner(text).scan(maxItems)

/** True when the first element is `<rss`, `<feed` or `<rdf:RDF` and at least one item/entry opens after it. */
fun looksLikeFeed(text: String): Boolean = try {
    val sc = FeedScanner(text)
    var root: String? = null
    var found = false
    sc.walk { t ->
        if (root == null) { root = t.local; root == "rss" || root == "feed" || root == "rdf" }
        else if (!t.closing && (t.local == "item" || t.local == "entry")) { found = true; false }
        else true
    }
    found
} catch (e: Exception) { false }

// ---------------------------------------------------------------- scanner

private class Tag(val local: String, val prefix: String, val closing: Boolean, val selfClosing: Boolean,
                  val attrFrom: Int, val attrTo: Int, val end: Int, val complete: Boolean)

private class Img(val url: String, val width: String?, val height: String?)

private class ItemDraft {
    var title: String? = null
    var link: String? = null
    val dates = arrayOfNulls<String>(DATE_KEYS.size)
    val media = ArrayList<Img>(2)
    val thumbs = ArrayList<Img>(2)
    val enclosures = ArrayList<Img>(2)
    val bodies = arrayOfNulls<String>(BODY_KEYS.size)
}

private val DATE_KEYS = listOf("pubdate", "published", "date", "updated")
private val BODY_KEYS = listOf("encoded", "content", "description", "summary")

private class FeedScanner(val s: String) {
    val n = s.length

    /** Reads the tag starting at [at] (`s[at] == '<'`); null when it is not an element tag. */
    fun readTag(at: Int): Tag? {
        var i = at + 1
        var closing = false
        if (i < n && s[i] == '/') { closing = true; i++ }
        val ns = i
        while (i < n) { val c = s[i]; if (c <= ' ' || c == '>' || c == '/' || c == '<') break; i++ }
        if (i == ns || !(s[ns].isLetter() || s[ns] == '_')) return null
        var colon = -1
        for (k in ns until i) if (s[k] == ':') colon = k
        val local = (if (colon >= 0) s.substring(colon + 1, i) else s.substring(ns, i)).lowercase()
        val prefix = if (colon >= 0) s.substring(ns, colon).lowercase() else ""
        var q = 0.toChar()
        var j = i
        while (j < n) {
            val c = s[j]
            if (q != 0.toChar()) { if (c == q) q = 0.toChar() }
            else if (c == '"' || c == '\'') q = c
            else if (c == '>') break
            j++
        }
        val complete = j < n
        val self = complete && s[j - 1] == '/'
        return Tag(local, prefix, closing, self, i, if (self) j - 1 else j, if (complete) j + 1 else n, complete)
    }

    /** End index after `<!-- -->`, `<![CDATA[ ]]>`, `<!…>` or `<?…?>` at [at], or -1 when [at] is none of them. */
    fun skipSpecial(at: Int): Int {
        if (at + 1 >= n) return -1
        val c = s[at + 1]
        if (c != '!' && c != '?') return -1
        val close = when {
            s.startsWith("<![CDATA[", at) -> "]]>"
            s.startsWith("<!--", at) -> "-->"
            else -> ">"
        }
        val e = s.indexOf(close, at + 2)
        return if (e < 0) n else e + close.length
    }

    /** Calls [onTag] for every element tag in order; stops when it returns false or the text ends mid-tag. */
    inline fun walk(onTag: (Tag) -> Boolean) {
        var p = 0
        while (p < n) {
            val lt = s.indexOf('<', p)
            if (lt < 0) return
            val sp = skipSpecial(lt)
            if (sp >= 0) { p = sp; continue }
            val t = readTag(lt)
            if (t == null) { p = lt + 1; continue }
            if (!t.complete) return
            p = t.end
            if (!onTag(t)) return
        }
    }

    // A text element's content ends at its closing tag. Returns the xml-decoded content and sets [next];
    // null when the text ends first (truncated). Hitting the enclosing item's closing tag ends the element early.
    var next = 0

    fun readText(t: Tag, itemName: String?): String? {
        if (t.selfClosing) { next = t.end; return "" }
        var q = t.end
        while (q < n) {
            val lt = s.indexOf('<', q)
            if (lt < 0) break
            val sp = skipSpecial(lt)
            if (sp >= 0) { if (sp >= n) break; q = sp; continue }   // unclosed CDATA/comment: truncated
            if (lt + 1 < n && s[lt + 1] == '/') {
                val c = readTag(lt)
                if (c != null) {
                    if (!c.complete) break
                    if (c.local == t.local) { next = c.end; return xmlText(t.end, lt) }
                    if (itemName != null && c.local == itemName) { next = lt; return xmlText(t.end, lt) }
                }
            }
            q = lt + 1
        }
        next = n
        return null
    }

    /** Text between [from] and [to]: CDATA taken verbatim, entities decoded, tags left as they are. */
    fun xmlText(from: Int, to: Int): String {
        val sb = StringBuilder(to - from)
        var i = from
        while (i < to) {
            val c = s[i]
            if (c == '<' && s.startsWith("<![CDATA[", i)) {
                val e = s.indexOf("]]>", i + 9).let { if (it < 0 || it > to) to else it }
                sb.append(s, i + 9, e)
                i = e + 3
            } else if (c == '&') {
                i = appendEntity(s, i, to, sb)
            } else { sb.append(c); i++ }
        }
        return sb.toString()
    }

    fun scan(maxItems: Int): FeedScan {
        val items = ArrayList<FeedItem>()
        var cur: ItemDraft? = null
        var itemName: String? = null
        var inImage = false
        val logos = arrayOfNulls<String>(4)   // channel image, itunes:image, atom logo, atom icon
        try {
            var p = 0
            while (p < n && items.size < maxItems) {
                val lt = s.indexOf('<', p)
                if (lt < 0) break
                val sp = skipSpecial(lt)
                if (sp >= 0) { p = sp; continue }
                val t = readTag(lt)
                if (t == null) { p = lt + 1; continue }
                if (!t.complete) break
                p = t.end
                val local = t.local
                if (t.closing) {
                    if (cur != null && local == itemName) { finish(cur, items); cur = null }
                    else if (cur == null && local == "image") inImage = false
                    continue
                }
                if (local == "item" || local == "entry") {
                    if (cur != null) finish(cur, items)   // a missing closing tag ends the previous item
                    cur = if (t.selfClosing) null else ItemDraft()
                    itemName = local
                    continue
                }
                if (cur == null) {
                    when {
                        local == "image" && t.prefix == "itunes" -> { if (logos[1] == null) logos[1] = attrs(t)["href"] }
                        local == "image" -> inImage = !t.selfClosing
                        local == "url" && inImage -> { val v = readText(t, null); p = next; if (logos[0] == null) logos[0] = v }
                        local == "logo" -> { val v = readText(t, null); p = next; if (logos[2] == null) logos[2] = v }
                        local == "icon" -> { val v = readText(t, null); p = next; if (logos[3] == null) logos[3] = v }
                    }
                    continue
                }
                val d = cur
                if (t.prefix == "media") {
                    if (local == "content" || local == "thumbnail") {
                        val a = attrs(t)
                        val url = a["url"]
                        val medium = a["medium"]
                        val type = a["type"]
                        val isImage = (medium == null || medium.equals("image", true)) && (type == null || type.startsWith("image/", true))
                        if (url != null && isImage) (if (local == "content") d.media else d.thumbs).add(Img(url, a["width"], a["height"]))
                    }
                    continue
                }
                when (local) {
                    "enclosure" -> {
                        val a = attrs(t)
                        val url = a["url"]
                        if (url != null && a["type"]?.startsWith("image/", true) == true) d.enclosures.add(Img(url, a["width"], a["height"]))
                    }
                    "link" -> {
                        val a = attrs(t)
                        val href = a["href"]
                        val rel = a["rel"]?.trim()?.lowercase()
                        if (href != null) {
                            if ((rel == null || rel == "alternate") && d.link.isNullOrBlank()) d.link = href.trim()
                            else if (rel == "enclosure" && a["type"]?.startsWith("image/", true) == true) d.enclosures.add(Img(href, null, null))
                        }
                        if (!t.selfClosing) {
                            val v = readText(t, itemName); p = next
                            if (href == null && v != null && d.link.isNullOrBlank()) d.link = v.trim()
                        }
                    }
                    "title" -> { val v = readText(t, itemName); p = next; if (d.title == null) d.title = v }
                    else -> {
                        val di = DATE_KEYS.indexOf(local)
                        val b = BODY_KEYS.indexOf(local)
                        if (di >= 0 || b >= 0) {
                            val v = readText(t, itemName); p = next
                            if (di >= 0 && d.dates[di] == null) d.dates[di] = v
                            if (b >= 0 && d.bodies[b] == null) d.bodies[b] = v
                        }
                    }
                }
            }
        } catch (e: Exception) { /* keep what was read */ }
        val logo = logos.firstNotNullOfOrNull { absoluteHttp(it) }
        return FeedScan(items, logo)
    }

    fun attrs(t: Tag): Map<String, String> = parseAttrs(s, t.attrFrom, t.attrTo)

    fun finish(d: ItemDraft, out: MutableList<FeedItem>) {
        try {
            val title = htmlToText(d.title ?: return)
            val link = d.link?.trim().orEmpty()
            if (title.isEmpty() || link.isEmpty()) return
            var date = 0L
            for (raw in d.dates) { if (raw != null) { date = parseFeedDate(raw); if (date > 0) break } }
            val image = d.media.firstNotNullOfOrNull { acceptImage(it, link) }
                ?: d.thumbs.firstNotNullOfOrNull { acceptImage(it, link) }
                ?: d.enclosures.firstNotNullOfOrNull { acceptImage(it, link) }
                ?: d.bodies.firstNotNullOfOrNull { b -> b?.let { firstImg(it, link) } }
            out.add(FeedItem(title, link, date, image))
        } catch (e: Exception) { /* drop this item only */ }
    }
}

// ---------------------------------------------------------------- pictures

private fun firstImg(html: String, link: String): String? {
    var i = 0
    val n = html.length
    while (i < n) {
        val lt = html.indexOf('<', i)
        if (lt < 0 || lt + 4 > n) return null
        if (html.regionMatches(lt + 1, "img", 0, 3, ignoreCase = true) && (lt + 4 == n || html[lt + 4] <= ' ' || html[lt + 4] == '/' || html[lt + 4] == '>')) {
            var e = lt + 4
            var q = 0.toChar()
            while (e < n) { val c = html[e]; if (q != 0.toChar()) { if (c == q) q = 0.toChar() } else if (c == '"' || c == '\'') q = c else if (c == '>') break; e++ }
            val a = parseAttrs(html, lt + 4, e)
            val src = a["src"]
            if (src != null) acceptImage(Img(src, a["width"], a["height"]), link)?.let { return it }
            i = e + 1
        } else i = lt + 1
    }
    return null
}

/** The resolved address when the picture may be shown; null for tracking pixels, tiny pictures and non-http(s). */
private fun acceptImage(img: Img, link: String): String? {
    val url = resolveUrl(img.url, link) ?: return null
    val lower = url.lowercase()
    if (lower.contains("/pixel") || lower.contains("vgwort") || lower.contains("//count.") || lower.contains(".count.")) return null
    val w = dimension(img.width)
    val h = dimension(img.height)
    if ((w != null && w < 100) || (h != null && h < 100)) return null
    if (w == null && h == null && lower.substringBefore('#').substringBefore('?').endsWith(".gif")) return null
    return url
}

private fun dimension(v: String?): Int? {
    val t = v?.trim() ?: return null
    if (t.isEmpty() || t.contains('%')) return null
    var i = 0
    var r = 0
    while (i < t.length && i < 6 && t[i].isDigit()) { r = r * 10 + (t[i] - '0'); i++ }
    return if (i == 0) null else r
}

private fun isHttp(u: String) = u.startsWith("http://", true) || u.startsWith("https://", true)

/** [url] if it is an absolute http(s) address (trimmed), else null. */
private fun absoluteHttp(url: String?): String? {
    val u = url?.trim() ?: return null
    return if (isHttp(u) && u.length > 8 && u.none { it < ' ' }) u.replace(" ", "%20") else null
}

/** Resolves a picture address against the item link; only http(s) results survive. */
private fun resolveUrl(raw: String, link: String): String? {
    val u = raw.trim()
    if (u.isEmpty()) return null
    val schemeEnd = u.indexOf(':')
    val hasScheme = schemeEnd > 0 && u.substring(0, schemeEnd).all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }
    val r = when {
        u.startsWith("//") -> { if (!isHttp(link)) return null; link.substring(0, link.indexOf(':')) + ":" + u }
        hasScheme -> u
        !isHttp(link) -> return null
        else -> {
            val authStart = link.indexOf("://") + 3
            var authEnd = authStart
            while (authEnd < link.length && link[authEnd] != '/' && link[authEnd] != '?' && link[authEnd] != '#') authEnd++
            if (u.startsWith("/")) link.substring(0, authEnd) + u
            else {
                var pathEnd = authEnd
                while (pathEnd < link.length && link[pathEnd] != '?' && link[pathEnd] != '#') pathEnd++
                val slash = link.lastIndexOf('/', pathEnd - 1)
                if (slash >= authEnd) link.substring(0, slash + 1) + u else link.substring(0, authEnd) + "/" + u
            }
        }
    }
    return absoluteHttp(r)
}

// ---------------------------------------------------------------- text

private fun parseAttrs(s: String, from: Int, to: Int): Map<String, String> {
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
                val q = s[i]
                val e = s.indexOf(q, i + 1).let { if (it < 0 || it > end) end else it }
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

private fun decodeEntities(v: String): String {
    if (v.indexOf('&') < 0) return v
    val sb = StringBuilder(v.length)
    var i = 0
    while (i < v.length) { if (v[i] == '&') i = appendEntity(v, i, v.length, sb) else { sb.append(v[i]); i++ } }
    return sb.toString()
}

private val ENTITIES = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
    "auml" to "ä", "ouml" to "ö", "uuml" to "ü", "Auml" to "Ä", "Ouml" to "Ö", "Uuml" to "Ü", "szlig" to "ß",
    "eacute" to "é", "egrave" to "è", "ecirc" to "ê", "Eacute" to "É", "aacute" to "á", "agrave" to "à", "acirc" to "â",
    "iacute" to "í", "oacute" to "ó", "ocirc" to "ô", "uacute" to "ú", "ccedil" to "ç", "ntilde" to "ñ",
    "ndash" to "–", "mdash" to "—", "hellip" to "…", "lsquo" to "‘", "rsquo" to "’", "sbquo" to "‚",
    "ldquo" to "“", "rdquo" to "”", "bdquo" to "„", "laquo" to "«", "raquo" to "»", "lsaquo" to "‹", "rsaquo" to "›",
    "euro" to "€", "copy" to "©", "reg" to "®", "trade" to "™", "deg" to "°", "middot" to "·", "bull" to "•",
    "shy" to "", "times" to "×", "divide" to "÷", "sect" to "§", "para" to "¶", "pound" to "£", "cent" to "¢",
    "yen" to "¥", "frac12" to "½", "thinsp" to " ", "ensp" to " ", "emsp" to " ",
    "zwnj" to "", "zwj" to "", "lrm" to "", "rlm" to "",
)

/** Decodes the entity at [i] (`s[i] == '&'`) into [sb]; returns the index after it. Unknown ones stay literal. */
private fun appendEntity(s: String, i: Int, to: Int, sb: StringBuilder): Int {
    val semi = s.indexOf(';', i + 1)
    if (semi < 0 || semi > to || semi - i > 12 || semi == i + 1) { sb.append('&'); return i + 1 }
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

private fun isBidiControl(c: Char) = c in '‪'..'‮' || c in '⁦'..'⁩' || c == '‎' || c == '‏'

private val BLOCK_TAGS = setOf("br", "p", "div", "li", "tr", "td", "h1", "h2", "h3", "h4", "h5", "h6")

/** Plain text from feed HTML: tags dropped, entities decoded (once), whitespace folded, control and bidi characters removed. */
fun htmlToText(html: String, maxLength: Int = 300): String {
    val out = StringBuilder(minOf(html.length, maxLength + 2))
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
            val e = if (html.startsWith("<!--", i)) html.indexOf("-->", i + 4).let { if (it < 0) n else it + 3 }
                    else html.indexOf('>', i + 1).let { if (it < 0) n else it + 1 }
            var k = i + 1
            if (k < n && html[k] == '/') k++
            val ns = k
            while (k < e && html[k].isLetterOrDigit()) k++
            if (html.substring(ns, k).lowercase() in BLOCK_TAGS && out.isNotEmpty()) pendingSpace = true
            i = e
        } else if (c == '&') {
            one.setLength(0)
            i = appendEntity(html, i, n, one)
            for (ch in one) emit(ch)
        } else { emit(c); i++ }
    }
    var len = minOf(out.length, maxOf(maxLength, 0))
    if (len in 1 until out.length && Character.isHighSurrogate(out[len - 1])) len--
    return out.substring(0, len).trimEnd()
}

// ---------------------------------------------------------------- dates

/** Feed date (RFC 822 or ISO 8601) as epoch ms; 0 when unreadable. */
fun parseFeedDate(text: String?): Long {
    val t = text?.trim() ?: return 0
    if (t.isEmpty() || t.length > 64) return 0
    return try {
        val v = if (t.length >= 10 && t[0].isDigit() && t[4] == '-') parseIso(t) else parseRfc822(t)
        if (v > 0) v else 0
    } catch (e: Exception) { 0 }
}

private fun parseIso(t: String): Long {
    if (t.length == 10) return LocalDate.parse(t).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    var x = t.uppercase()
    if (x.length > 10 && x[10] == ' ') x = x.substring(0, 10) + "T" + x.substring(11)
    val l = x.length
    if (l > 16 && (x[l - 5] == '+' || x[l - 5] == '-') && x.substring(l - 4).all { it.isDigit() } && x[l - 6].isDigit())
        x = x.substring(0, l - 2) + ":" + x.substring(l - 2)
    return try { OffsetDateTime.parse(x).toInstant().toEpochMilli() }
    catch (e: Exception) { LocalDateTime.parse(x).toInstant(ZoneOffset.UTC).toEpochMilli() }
}

private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
private val ZONES = mapOf("GMT" to 0, "UT" to 0, "UTC" to 0, "Z" to 0, "EST" to -5, "EDT" to -4, "CST" to -6, "CDT" to -5,
    "MST" to -7, "MDT" to -6, "PST" to -8, "PDT" to -7, "CET" to 1, "CEST" to 2, "MEZ" to 1, "MESZ" to 2)

private fun parseRfc822(t: String): Long {
    val tok = t.split(' ', ',', '\t').filter { it.isNotEmpty() }
    val start = tok.indexOfFirst { it[0].isDigit() }
    if (start < 0 || tok.size - start < 4) return 0
    val day = tok[start].toInt()
    val mon = MONTHS.indexOf(tok[start + 1].take(3).lowercase()) + 1
    if (mon == 0) return 0
    val yt = tok[start + 2]
    var year = yt.toInt()
    if (yt.length <= 2) year += if (year < 50) 2000 else 1900
    val hms = tok[start + 3].split(':')
    if (hms.size < 2 || hms.size > 3) return 0
    val sec = if (hms.size == 3) hms[2].toInt() else 0
    val local = LocalDateTime.of(year, mon, day, hms[0].toInt(), hms[1].toInt(), sec)
    val z = tok.getOrNull(start + 4)?.uppercase()
    val offset = when {
        z == null -> ZoneOffset.UTC
        (z[0] == '+' || z[0] == '-') -> {
            val digits = z.substring(1).replace(":", "")
            if (digits.length != 4 || !digits.all { it.isDigit() }) return 0
            val secs = (digits.substring(0, 2).toInt() * 3600 + digits.substring(2).toInt() * 60) * (if (z[0] == '-') -1 else 1)
            ZoneOffset.ofTotalSeconds(secs)
        }
        else -> ZoneOffset.ofHours(ZONES[z] ?: 0)
    }
    return local.toInstant(offset).toEpochMilli()
}
