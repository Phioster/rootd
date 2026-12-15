package org.phioster.rootd.core

import java.util.Locale

// Prompt hits (spec 7.17): apps mixed with owner entries, published shortcuts and contacts. Pure. Labels of other
// apps and the address book are hostile input: they are cleaned here before they get anywhere near a hit.

const val MAX_SHORTCUTS_PER_APP = 40
const val MAX_SHORTCUTS = 600
const val MAX_CONTACT_ROWS = 3000
const val MAX_CONTACTS = 2000
const val SHORTCUT_STALE_MS = 10 * 60 * 1000L

data class RawShortcut(
    val pkg: String, val id: String, val shortLabel: String?, val longLabel: String?,
    val categories: Set<String>, val manifest: Boolean, val cached: Boolean, val enabled: Boolean,
)

/** A shortcut an app publishes, already cleaned and capped. */
data class Published(val pkg: String, val id: String, val label: String, val source: String, val word: String) {
    val targetId: String get() = "s:$pkg/$id"
    internal val labelLc: String by lazy(LazyThreadSafetyMode.PUBLICATION) { label.lowercase(Locale.ROOT) }

    fun asTarget(added: Boolean = false): Target =
        Target(kind = TargetKind.SHORTCUT, label = label, pkg = pkg, shortcutId = id, source = source, word = word, added = added)
}

/** Messenger apps in the order their chats rank among equal matches (ruling 2026-12-15): WhatsApp first. */
private val MESSENGERS = listOf(
    "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web",
    "org.thoughtcrime.securesms", "com.discord", "com.microsoft.teams", "com.facebook.orca",
)
/** SMS apps: their chats come after the contact's call row. */
private val SMS_APPS = setOf("com.google.android.apps.messaging", "com.android.messaging", "com.samsung.android.messaging")
private val CHAT_APPS = MESSENGERS.toSet() + SMS_APPS
private val ID_WORDS = listOf("playlist", "album", "artist", "search")

fun shortcutWord(pkg: String, id: String, categories: Set<String>, manifest: Boolean, cached: Boolean): String {
    if (cached || categories.any { it.contains("conversation", ignoreCase = true) }) return "chat"
    if (pkg in CHAT_APPS && !manifest) return "chat"
    val lowId = id.lowercase(Locale.ROOT)
    return ID_WORDS.firstOrNull { lowId.contains(it) } ?: ""
}

/** Cleaned, capped (40 per app, 600 in all) and deduplicated; unusable entries are dropped silently. */
fun publishedFrom(raw: List<RawShortcut>, appLabels: Map<String, String>): List<Published> {
    val out = ArrayList<Published>()
    val perApp = HashMap<String, Int>()
    val sources = HashMap<String, String>()
    val seen = HashSet<String>()
    for (r in raw) {
        if (out.size >= MAX_SHORTCUTS) break
        if (!r.enabled || !validPackage(r.pkg)) continue
        if (r.id.isBlank() || r.id.length > MAX_SHORTCUT_ID) continue
        if ((perApp[r.pkg] ?: 0) >= MAX_SHORTCUTS_PER_APP) continue
        val label = cleanLabel(r.shortLabel).ifEmpty { cleanLabel(r.longLabel) }
        if (label.isEmpty()) continue
        if (!seen.add(r.pkg + "/" + r.id)) continue
        perApp[r.pkg] = (perApp[r.pkg] ?: 0) + 1
        val source = sources.getOrPut(r.pkg) { sourceLabel(appLabels[r.pkg], r.pkg) }
        out.add(Published(r.pkg, r.id, label, source, shortcutWord(r.pkg, r.id, r.categories, r.manifest, r.cached)))
    }
    return out
}

data class ContactRow(val contactId: Long, val name: String?, val number: String?, val type: Int, val superPrimary: Boolean)
data class PhoneNumber(val number: String, val type: String)
data class Contact(val name: String, val numbers: List<PhoneNumber>) {
    internal val nameLc: String by lazy(LazyThreadSafetyMode.PUBLICATION) { name.lowercase(Locale.ROOT) }
    /** The name as `:call` matches and compares it ([callNameKey]). */
    internal val callKey: String by lazy(LazyThreadSafetyMode.PUBLICATION) { callNameKey(name) }
}

private fun numberType(t: Int) = when (t) { 2 -> "mobile"; 1 -> "home"; 3 -> "work"; else -> "other" }
private fun numberKey(n: String) = n.filter { it != ' ' && it != '-' && it != '/' && it != '(' && it != ')' && it != '[' && it != ']' }

/** One contact per id, best number first (super-primary, then mobile, then row order); at most 3000 rows read, 2000 contacts kept. */
fun contactsFrom(rows: List<ContactRow>): List<Contact> {
    class Acc(val name: String) { val nums = ArrayList<Triple<Int, Int, PhoneNumber>>() }
    val byId = LinkedHashMap<Long, Acc>()
    var order = 0
    for (row in rows.asSequence().take(MAX_CONTACT_ROWS)) {
        val name = cleanLabel(row.name)
        val number = cleanLabel(row.number, 40)
        if (name.isEmpty() || number.isEmpty()) continue
        val type = numberType(row.type)
        val rank = if (row.superPrimary) 0 else if (type == "mobile") 1 else 2
        val acc = byId[row.contactId] ?: Acc(name).also { byId[row.contactId] = it }
        acc.nums.add(Triple(rank, order++, PhoneNumber(number, type)))
    }
    val seenPairs = HashSet<String>() // the same name with the same number is one hit, even across contact ids
    val out = ArrayList<Contact>()
    for (acc in byId.values) {
        if (out.size >= MAX_CONTACTS) break
        val sorted = acc.nums.sortedWith(compareBy({ it.first }, { it.second }))
        val seen = HashSet<String>()
        val nums = sorted.map { it.third }.filter { seen.add(numberKey(it.number)) && seenPairs.add(acc.name + "\u0000" + numberKey(it.number)) }
        if (nums.isNotEmpty()) out.add(Contact(acc.name, nums))
    }
    return out
}

sealed interface Hit { val title: String; val tag: String; val key: String }
data class AppHit(val app: AppEntry) : Hit {
    override val title get() = app.displayName
    override val tag get() = "app"
    override val key get() = app.key
}
data class TargetHit(val target: Target) : Hit {
    override val title get() = target.shown
    override val tag get() = targetTag(target)
    override val key get() = target.id
}
data class ShortcutHit(val shortcut: Published) : Hit {
    override val title get() = shortcut.label
    override val tag get() = targetTag(shortcut.asTarget())
    override val key get() = shortcut.targetId
}
data class CallHit(val contact: Contact, val number: PhoneNumber, val direct: Boolean) : Hit {
    override val title get() = contact.name
    /** `mobile` / `call`; with more than one number the last four digits (`mobile …4567`), so no two rows look alike. */
    override val tag get() = (if (direct) number.type else "call") + numberEnd()

    private fun numberEnd(): String {
        if (contact.numbers.size < 2) return ""
        val digits = number.number.filter { it in '0'..'9' }.takeLast(4)
        return if (digits.isEmpty()) "" else " …$digits"
    }
    override val key get() = "c:${contact.name}/${number.number}"
}

private class Cand(val tier: Int, val kind: Int, val title: String, val key: String, val hit: Hit) {
    // Computed once per candidate, not per comparison.
    val role: Int by lazy(LazyThreadSafetyMode.NONE) { roleOf(hit) }
    val person: String by lazy(LazyThreadSafetyMode.NONE) { personKey(title) }
    val chat: Int by lazy(LazyThreadSafetyMode.NONE) { chatFirst(hit) }
}

private val candOrder = compareBy<Cand>({ it.tier }, { it.kind }, { it.title }, { it.key })

/**
 * What a group C row does, for equal matches (ruling 2026-12-15 after the device test): owner entries, then chats
 * of messenger apps in [MESSENGERS] order, the contact's call row, SMS chats, everything else. Lower first.
 */
private fun roleOf(hit: Hit): Int = when (hit) {
    is TargetHit -> 0
    is ShortcutHit -> {
        val p = hit.shortcut
        val m = MESSENGERS.indexOf(p.pkg)
        when {
            m >= 0 && p.word == "chat" -> 10 + m
            p.pkg in SMS_APPS -> 200
            else -> 300
        }
    }
    is CallHit -> 100
    else -> 300
}

/** A shortcut's chat beats the same app's other entry for the same person ("phone chat" over "phone"). */
private fun chatFirst(hit: Hit): Int = if (hit is ShortcutHit && hit.shortcut.word == "chat") 0 else 1

/** The label as two apps write the same person: emoji variation selectors and joiners do not count. */
internal fun personKey(labelLc: String): String = labelLc.filterNot { it == '\uFE0F' || it == '\uFE0E' || it == '\u200D' }

private val personOrder = compareBy<Cand>({ it.tier }, { it.role }, { it.person }, { it.chat }, { it.title }, { it.key })

/** Prefix, word start or contained ([matchTier] 0 to 2); tier 3 (scattered letters) is weak. */
private const val STRONG_TIERS = 2

private fun low(s: String) = s.lowercase(Locale.ROOT)

/** Apps, owner entries, published shortcuts and contacts in the order of spec 7.17 (A: named first, B: apps, C: the rest). */
fun promptHits(
    query: String, apps: List<AppEntry>, hidden: Set<String>, targets: List<Target>,
    published: List<Published>, contacts: List<Contact>, max: Int = 4,
): List<Hit> {
    val q = low(query.trim())
    if (q.isEmpty() || q.startsWith(":") || max <= 0) return emptyList() // ":" is for commands
    val out = ArrayList<Hit>()

    // A: owner entries whose own name starts with, or has a word starting with, the query.
    val inA = HashSet<String>()
    val a = ArrayList<Cand>()
    for (t in targets) {
        if (t.name.isEmpty()) continue
        val nameLc = low(t.name)
        val tier = matchTier(nameLc, q)
        if (tier != null && tier <= 1) { inA.add(t.id); a.add(Cand(tier, 0, nameLc, t.id, TargetHit(t))) }
    }
    a.sortWith(candOrder)
    a.forEach { out.add(it.hit) }

    // B: apps, exactly as before.
    // Ruling 2026-12-15 after the device test: strong matches of every group before weak ones. Only apps match
    // weakly (A takes tiers 0-1, C 0-2), so the apps' scattered-letter hits move below C, in rankApps' order.
    val ranked = rankApps(q, apps, hidden)
    val weakApps = ArrayList<AppEntry>()
    for (app in ranked) {
        if ((matchTier(low(app.displayName), q) ?: Int.MAX_VALUE) <= STRONG_TIERS) out.add(AppHit(app)) else weakApps.add(app)
    }

    // C: the rest, tiers 0 to 2 (contacts 0 and 1).
    val c = ArrayList<Cand>()
    val ownerIds = HashSet<String>()
    for (t in targets) {
        ownerIds.add(t.id)
        if (t.id in inA) continue
        val n = if (t.name.isEmpty()) null else matchTier(low(t.name), q)
        val l = matchTier(low(t.label), q)
        val tier = listOfNotNull(n, l).filter { it <= 2 }.minOrNull() ?: continue
        c.add(Cand(tier, 0, low(t.shown), t.id, TargetHit(t)))
    }
    if (published.isNotEmpty()) {
        val known = HashSet<String>(); val visible = HashSet<String>()
        for (app in apps) { known.add(app.packageName); if (app.key !in hidden) visible.add(app.packageName) }
        for (p in published) {
            if (p.targetId in ownerIds) continue
            if (p.pkg in known && p.pkg !in visible) continue
            val tier = matchTier(p.labelLc, q)?.takeIf { it <= 2 } ?: continue
            c.add(Cand(tier, 1, p.labelLc, p.targetId, ShortcutHit(p)))
        }
    }
    for (ct in contacts) {
        val number = ct.numbers.firstOrNull() ?: continue
        val tier = matchTier(ct.nameLc, q)?.takeIf { it <= 1 } ?: continue
        c.add(Cand(tier, 2, ct.nameLc, "c:${ct.name}/${number.number}", CallHit(ct, number, direct = false)))
    }
    c.sortWith(personOrder)
    // One person-name gets at most one row per app: four rows are not spent on one app's entries for one person.
    val perPersonApp = HashSet<String>()
    for (cand in c) {
        val sc = cand.hit as? ShortcutHit
        if (sc != null && !perPersonApp.add(sc.shortcut.pkg + "\u0000" + personKey(cand.title))) continue
        out.add(cand.hit)
    }
    weakApps.forEach { out.add(AppHit(it)) }
    return out.take(max)
}

/**
 * `:call <name>`: contacts by prefix or word start, one hit per number, best number first, dialled directly. Both
 * sides are compared in [callNameKey] form (the same one Enter uses), so a written-out name finds its own row first.
 */
fun callHits(arg: String, contacts: List<Contact>, max: Int = 4): List<CallHit> {
    val q = callNameKey(arg)
    if (q.isEmpty() || max <= 0) return emptyList()
    val found = ArrayList<Cand>()
    for (ct in contacts) {
        val tier = matchTier(ct.callKey, q)?.takeIf { it <= 1 } ?: continue
        found.add(Cand(tier, 0, ct.callKey, ct.name, CallHit(ct, ct.numbers.firstOrNull() ?: continue, direct = true)))
    }
    found.sortWith(candOrder)
    val out = ArrayList<CallHit>()
    for (f in found) {
        val ct = (f.hit as CallHit).contact
        for (n in ct.numbers) { if (out.size >= max) return out; out.add(CallHit(ct, n, direct = true)) }
    }
    return out
}

/** The read of published shortcuts: only when none was done yet, the apps say it is stale or it is 10 minutes old; never during the crash pause. */
fun shouldLoadShortcuts(loadedAtMs: Long, nowMs: Long, dirty: Boolean, loading: Boolean, paused: Boolean): Boolean {
    if (paused || loading) return false
    if (loadedAtMs <= 0L) return true
    if (dirty || nowMs < loadedAtMs) return true
    return nowMs - loadedAtMs >= SHORTCUT_STALE_MS
}

/** How a read of the published shortcuts ended. */
enum class ShortcutLoad { DONE, NO_HOST, FAILED }

/**
 * Whether the list is to be read again at the next trigger after a load that ended with [result]; [dirtyNow] is what
 * the apps reported meanwhile. NO_HOST (RootD not the home app) always leaves it dirty: once RootD is home again, the
 * next focus reads at once instead of waiting out the fresh stamp (also covers a host check that was false briefly).
 */
fun dirtyAfterLoad(result: ShortcutLoad, dirtyNow: Boolean): Boolean = result == ShortcutLoad.NO_HOST || dirtyNow

enum class OpenResult { OK, GONE, APP_MISSING, NOT_HOME, NO_ACCESS, NO_APP, LOCKED, FAILED }

fun openLine(result: OpenResult, name: String): String? = when (result) {
    OpenResult.OK -> null
    OpenResult.GONE -> "gone: $name"
    OpenResult.APP_MISSING -> "app missing: $name"
    OpenResult.NOT_HOME -> "set rootd as home app first"
    OpenResult.NO_ACCESS -> "no access: $name"
    OpenResult.NO_APP -> "nothing opens this: $name"
    OpenResult.LOCKED -> "unlock first"
    OpenResult.FAILED -> "could not open: $name"
}
