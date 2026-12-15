package org.phioster.rootd.core

// Tolerant RSS 2.0 / RSS 1.0 / Atom reading (spec 7.15). A hand-written forward scanner instead of an XML parser:
// real feeds are often not well-formed, and here a broken entry costs that entry, never the feed. Everything is
// read in one linear pass over the text (every search is bounded or jumps past what it scanned, no regex), and
// nothing in here may throw. Text helpers: FeedText.kt; dates: FeedDate.kt.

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

/** Longest link or picture address kept; longer ones are dropped (this also bounds the work per picture). */
private const val MAX_URL = 2048

/** Picture candidates looked at: per item (media/enclosure entries) and per text body (`<img>` tags). */
private const val MAX_PICTURES = 20

/**
 * Index of the `>` ending a tag whose name ends before [from]; quotes are honoured, but a `<` always ends the tag
 * (it is invalid inside an attribute), so a stray quote costs one tag. Returns the `<` in that case, or the text length.
 */
private fun tagEnd(s: String, from: Int): Int {
    var q = 0.toChar()
    var j = from
    while (j < s.length) {
        val c = s[j]
        if (c == '<') return j
        if (q != 0.toChar()) { if (c == q) q = 0.toChar() }
        else if (c == '"' || c == '\'') q = c
        else if (c == '>') return j
        j++
    }
    return j
}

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
    val looseMedia = ArrayList<Img>(1)   // media:content without medium/type and without a picture extension
    val bodies = arrayOfNulls<String>(BODY_KEYS.size)
    private var pictures = 0
    /** Keeps at most [MAX_PICTURES] picture entries per item (media, thumbnails, enclosures together). */
    fun add(list: MutableList<Img>, img: Img) { if (pictures < MAX_PICTURES) { pictures++; list.add(img) } }
}

private val DATE_KEYS = listOf("pubdate", "published", "date", "updated")
private val BODY_KEYS = listOf("encoded", "content", "description", "summary")
private val FEED_ENDS = setOf("channel", "feed", "rss", "rdf")
private val PICTURE_EXT = listOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif")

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
        val j = tagEnd(s, i)
        val complete = j < n
        if (complete && s[j] == '<') return Tag(local, prefix, closing, false, i, j, j, true)   // broken tag, ends before the next one
        val self = complete && s[j - 1] == '/'
        return Tag(local, prefix, closing, self, i, if (self) j - 1 else j, if (complete) j + 1 else n, complete)
    }

    /** End index after `<!-- -->`, `<![CDATA[ ]]>`, `<!…>` or `<?…?>` at [at] ([n] when unclosed), or -1 when [at] is none of them. */
    fun skipSpecial(at: Int): Int {
        if (at + 1 >= n) return -1
        val c = s[at + 1]
        if (c != '!' && c != '?') return -1
        val close = when {
            s.startsWith("<![CDATA[", at) -> "]]>"
            s.startsWith("<!--", at) -> "-->"
            else -> ">"
        }
        val e = s.indexOf(close, at + 2)   // every caller continues after the result, so no text is scanned twice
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

    // A text element's content ends at its closing tag; returns the xml-decoded content and sets [next], which is
    // never before anything this call scanned. Inside an item, the item's (or the feed's) closing tag or a new item
    // ends the element early, keeping what was read. At channel level ([itemName] null) any other closing tag or a
    // new item means the element is broken: null, and scanning continues there. Null also when the text ends first.
    var next = 0

    fun readText(t: Tag, itemName: String?): String? {
        if (t.selfClosing) { next = t.end; return "" }
        var q = t.end
        while (q < n) {
            val lt = s.indexOf('<', q)
            if (lt < 0) break
            val sp = skipSpecial(lt)
            if (sp >= 0) { if (sp >= n) break; q = sp; continue }   // unclosed CDATA/comment: truncated
            val c = readTag(lt)
            if (c == null) { q = lt + 1; continue }
            if (!c.complete) break
            if (c.closing && c.local == t.local) { next = c.end; return xmlText(t.end, lt) }
            val ends = if (c.closing) itemName == null || c.local == itemName || c.local in FEED_ENDS
                       else c.local == "item" || c.local == "entry"
            if (ends) { next = lt; return if (itemName == null) null else xmlText(t.end, lt) }
            q = c.end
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
                val e = indexIn(s, "]]>", i + 9, to).let { if (it < 0) to else it }
                sb.append(s, minOf(i + 9, e), e)
                i = e + 3
            } else if (c == '&') {
                i = appendEntity(s, i, to, sb)
            } else { sb.append(c); i++ }
        }
        return sb.toString()
    }

    fun scan(maxItems: Int): FeedScan {
        val items = ArrayList<FeedItem>()
        val skip = ItemDraft()   // stands for items past maxItems: walked over (for a later logo), never read
        var cur: ItemDraft? = null
        var itemName: String? = null
        var inImage = false
        val logos = arrayOfNulls<String>(4)   // channel image, itunes:image, atom logo, atom icon
        var hasLogo = false   // set once when a usable logo is read, so the loop test stays O(1)
        fun logo(k: Int, v: String?) { if (logos[k] == null) { logos[k] = v; if (absoluteHttp(v) != null) hasLogo = true } }
        try {
            var p = 0
            while (p < n && (items.size < maxItems || !hasLogo)) {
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
                    if (cur != null && (local == itemName || local in FEED_ENDS)) { finish(cur, items, skip); cur = null }
                    else if (cur == null && local == "image") inImage = false
                    continue
                }
                if (local == "item" || local == "entry") {
                    if (cur != null) finish(cur, items, skip)   // a missing closing tag ends the previous item
                    cur = if (t.selfClosing) null else if (items.size >= maxItems) skip else ItemDraft()
                    itemName = local
                    continue
                }
                if (cur == null) {
                    when {
                        local == "image" && t.prefix == "itunes" -> logo(1, attrs(t)["href"])
                        local == "image" -> inImage = !t.selfClosing
                        local == "url" && inImage -> { val v = readText(t, null); p = next; logo(0, v) }
                        local == "logo" -> { val v = readText(t, null); p = next; logo(2, v) }
                        local == "icon" -> { val v = readText(t, null); p = next; logo(3, v) }
                    }
                    continue
                }
                if (cur === skip) continue
                readChild(cur, t, itemName)
                p = next
            }
        } catch (e: Exception) { /* keep what was read */ }
        return FeedScan(items, logos.firstNotNullOfOrNull { absoluteHttp(it) })
    }

    /** Reads one child element of an item into [d]; sets [next] to where scanning continues. */
    fun readChild(d: ItemDraft, t: Tag, itemName: String?) {
        next = t.end
        val local = t.local
        if (t.prefix == "media") {
            if (local == "content" || local == "thumbnail") {
                val a = attrs(t)
                val url = a["url"] ?: return
                val img = Img(url, a["width"], a["height"])
                val medium = a["medium"]
                val type = a["type"]
                if (medium != null && !medium.equals("image", true)) return   // video, audio, document: never a picture
                if (type != null && !isImageType(type)) return
                when {
                    local == "thumbnail" -> d.add(d.thumbs, img)
                    medium != null || type != null || hasPictureExtension(url) -> d.add(d.media, img)
                    else -> d.add(d.looseMedia, img)
                }
            }
            return
        }
        when (local) {
            "enclosure" -> {
                val a = attrs(t)
                val url = a["url"]
                if (url != null && a["type"]?.let(::isImageType) == true) d.add(d.enclosures, Img(url, a["width"], a["height"]))
            }
            "link" -> {
                val a = attrs(t)
                val href = a["href"]
                val rel = a["rel"]?.trim()?.lowercase()
                if (href != null) {
                    if ((rel == null || rel == "alternate") && d.link == null) d.link = validLink(href)
                    else if (rel == "enclosure" && a["type"]?.let(::isImageType) == true) d.add(d.enclosures, Img(href, null, null))
                }
                if (!t.selfClosing) {
                    val v = readText(t, itemName)
                    if (href == null && v != null && d.link == null) d.link = validLink(v)
                }
            }
            "title" -> { val v = readText(t, itemName); if (d.title == null) d.title = v }
            else -> {
                val di = DATE_KEYS.indexOf(local)
                val b = BODY_KEYS.indexOf(local)
                if (di >= 0 || b >= 0) {
                    val v = readText(t, itemName)
                    if (di >= 0 && d.dates[di] == null) d.dates[di] = v
                    if (b >= 0 && d.bodies[b] == null) d.bodies[b] = v
                }
            }
        }
    }

    fun attrs(t: Tag): Map<String, String> = parseAttrs(s, t.attrFrom, t.attrTo)

    fun finish(d: ItemDraft, out: MutableList<FeedItem>, skip: ItemDraft) {
        if (d === skip) return
        try {
            val title = htmlToText(d.title ?: return)
            val link = d.link ?: return
            if (title.isEmpty()) return
            var date = 0L
            for (raw in d.dates) { if (raw != null) { date = parseFeedDate(raw); if (date > 0) break } }
            val image = d.media.firstNotNullOfOrNull { acceptImage(it, link) }
                ?: d.thumbs.firstNotNullOfOrNull { acceptImage(it, link) }
                ?: d.enclosures.firstNotNullOfOrNull { acceptImage(it, link) }
                ?: d.bodies.firstNotNullOfOrNull { b -> b?.let { firstImg(it, link) } }
                ?: d.looseMedia.firstNotNullOfOrNull { acceptImage(it, link) }
            out.add(FeedItem(title, link, date, image))
        } catch (e: Exception) { /* drop this item only */ }
    }
}

// ---------------------------------------------------------------- links and pictures

/** The trimmed link when it is an absolute http(s) address without spaces, control characters or `<`; else null. */
private fun validLink(raw: String): String? {
    val u = raw.trim()
    if (u.length > MAX_URL || u.length <= 8 || !isHttp(u) || u.any { it <= ' ' || it == '<' }) return null
    return u
}

private fun hasPictureExtension(url: String): Boolean {
    if (url.length > MAX_URL) return false
    val path = url.lowercase().substringBefore('#').substringBefore('?')
    return PICTURE_EXT.any { path.endsWith(it) }
}

private fun firstImg(html: String, link: String): String? {
    var i = 0
    val n = html.length
    var seen = 0
    while (i < n && seen < MAX_PICTURES) {
        val lt = html.indexOf('<', i)
        if (lt < 0 || lt + 4 > n) return null
        if (html.regionMatches(lt + 1, "img", 0, 3, ignoreCase = true) && (lt + 4 == n || html[lt + 4] <= ' ' || html[lt + 4] == '/' || html[lt + 4] == '>')) {
            seen++
            val e = tagEnd(html, lt + 4)
            val a = parseAttrs(html, lt + 4, e)
            val src = a["src"]
            if (src != null) acceptImage(Img(src, a["width"], a["height"]), link)?.let { return it }
            i = if (e < n && html[e] == '<') e else e + 1
        } else i = lt + 1
    }
    return null
}

/** The resolved address when the picture may be shown; null for tracking pixels, tiny pictures and non-http(s). */
private fun acceptImage(img: Img, link: String): String? {
    val w = dimension(img.width)
    val h = dimension(img.height)
    if ((w != null && w < 100) || (h != null && h < 100)) return null
    if (img.url.length > MAX_URL) return null
    val url = resolveUrl(img.url, link) ?: return null
    val lower = url.lowercase()
    if (lower.contains("/pixel") || lower.contains("vgwort") || lower.contains("/count.") || lower.contains(".count.")) return null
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

/** A MIME type naming a picture: `image/…`, or the bare `image` some feeds write. */
private fun isImageType(type: String) = type.startsWith("image/", true) || type.trim().equals("image", true)

private fun isHttp(u: String) = u.startsWith("http://", true) || u.startsWith("https://", true)

/** [url] if it is an absolute http(s) address (trimmed, at most [MAX_URL] long), else null. */
private fun absoluteHttp(url: String?): String? {
    val u = url?.trim() ?: return null
    return if (isHttp(u) && u.length in 9..MAX_URL && u.none { it < ' ' }) u.replace(" ", "%20") else null
}

/** Resolves a picture address against the item link (a valid http(s) link); only http(s) results survive. */
private fun resolveUrl(raw: String, link: String): String? {
    val u = raw.trim()
    if (u.isEmpty()) return null
    val schemeEnd = u.indexOf(':')
    val hasScheme = schemeEnd > 0 && u.substring(0, schemeEnd).all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }
    val r = when {
        u.startsWith("//") -> link.substring(0, link.indexOf(':')) + ":" + u
        hasScheme -> u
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
