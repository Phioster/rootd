# RootD News Page — Implementation Plan (Plan 4)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** RootD 0.4.0 — a news page left of page 1 that shows the newest headlines (with pictures) from the owner's chosen RSS/Atom feeds, opens an article in the browser on tap, and costs nothing while it is not looked at — without touching what works in 0.3.0.

**Architecture:** Everything decidable without Android is pure Kotlin in `core/`: a tolerant hand-written feed scanner (`core/Feed.kt`), the news model with sources, merge, de-duplication, cache codec and refresh rule (`core/News.kt`), and the swipe decisions (`core/NewsSwipe.kt`). `data/NewsRepository.kt` fetches with the existing OkHttp, keeps the last state in `news.json` and exposes one `StateFlow`; `data/NewsImages.kt` loads, downsamples and caches pictures. The page is **not** a pager page: it is its own layer (`ui/news/`) that slides in from the left when page 1 is pulled to the right, moved by a `NewsMotion` modelled on `DrawerMotion`, so no grid page index changes.

**Tech Stack:** Kotlin 2.1.0, Jetpack Compose (BOM 2024.12.01), OkHttp 4.12.0 (already a dependency), org.json, `BitmapFactory`, JUnit 4 via `tools/ktest.sh`; APK built only by GitHub Actions. No new dependency.

**Spec:** `docs/superpowers/specs/2026-12-14-terminal-launcher-design.md` — section **7.15** is binding; **7.8** (stability), **7.11** (pages) and **7.13** (short paths) are rules for every task. Mockup: `~/downloads/rootd/rootd-news-entwurf.jpg`, variant **B** only (right-hand screen), but **without the dock**.

## Global Constraints

- Package `org.phioster.rootd`; `minSdk 31`, `targetSdk 35`; DejaVu Sans Mono; colours only from `Term.*` (panels over the wallpaper use `Term.Panel` with `Term.TileAlpha`); square corners; UI text English, lowercase. Pictures keep their real colours (never tinted).
- `core/` has no `android.*` / `androidx.*` imports and is unit-tested first (TDD) with `nice -n 19 tools/ktest.sh` (320 tests before this plan). New pure files are registered in `tools/ktest-src.txt`.
- This is a phone: never run `gradle`, nothing heavy, one job at a time with `nice -n 19`; CI compiles. Every task ends with a push to `main` and a green CI run. No tag, no release.
- Nobody but the owner drives the phone. Each task appends its device checks in German to `docs/device-checks.md` under `## 0.4.0`.
- No code copied from third-party launchers, feed readers or image libraries. No real feed is committed: test fixtures are small hand-written snippets modelled on the real shapes.
- Must keep working exactly as in 0.3.0: crash guard and fallback (no news work on the crash-forward path — the repository and the image loader are `by lazy` in `RootdApp` and first touched from a composed, visible news page or the settings section), pages/grid/widgets/edit mode, drawer, dock, prompt, claude panel, settings, safe start.
- Network: requests go only to the feed address of an enabled source and to picture addresses found in those feeds; `http`/`https` only; header `User-Agent: RootD (feed reader)` and nothing else of ours (no cookies kept, no referrer, no identifiers). Nothing loads in the background: no `WorkManager`, no alarm, no service, no load from `onResume` unless the news page is the visible page.
- Feed content is data, never code: titles are shown as plain text; links are opened only when `http`/`https`; a broken entry is dropped, never the whole feed; a broken feed never touches the other sources.
- Spec 7.13: nothing needs doing twice, nothing scrolls sideways, touch targets ≥ 48 dp, no confirmations.
- Limits (exact): feed response ≤ 2 MB (more is cut, complete items before the cut still count); picture response ≤ 4 MB; ≤ 30 items kept per source; items older than 3 days hidden; refresh when the last attempt is older than 15 minutes; ≤ 4 feed requests at once; 10 s per request, 25 s for a whole refresh; picture disk cache ≤ 30 MB; picture memory cache ≤ 12 MB.

## Review Focus

1. **Hostile or broken input can never crash the launcher, nor crash-loop it:** a truncated feed, HTML instead of XML, a 200 MB response, a gzip bomb, a picture that is not a picture or is 20 000 px wide, a title of 5 000 characters with control and RTL characters, a `javascript:` link, a `news.json` or a cached picture file that is cut off or garbage. Everything read back at start is decoded tolerantly; a bad cache is dropped, not retried.
2. **Battery and data:** no request while the page is not visible, none on a safe start, no refresh storm (throttled by the *attempt* time, also when every feed fails or the phone is offline), downloads bounded in size, count and time; pictures only for rows that came into view.
3. **The 0.3.0 gestures stay exactly as they are:** page swipes between grid pages, the drawer swipe up, long press, edit-mode drags to the screen edge, the claude panel. The news layer takes a rightward pull only from page 1 at rest, outside the edit mode, with no overlay open.
4. **Memory on the home screen:** bitmaps are decoded at the size they are drawn, held in a bounded LRU, dropped on `onTrimMemory` and when the page is left; an `OutOfMemoryError` while decoding is caught and means "no picture".
5. **What the owner sees when things are half-working:** offline with and without a cached state, one source down, a source that answers 403 forever, every source switched off, a feed without dates, the same article from two sources, a paywalled link, the clock set wrong.

---

### Task 1: Pure feed scanner — RSS 2.0 and Atom to items

**Files:**
- Create: `core/Feed.kt`
- Test: `app/src/test/java/org/phioster/rootd/core/FeedTest.kt`; register `core/Feed.kt` in `tools/ktest-src.txt`

**Interfaces:**
- Produces:

```kotlin
data class FeedItem(val title: String, val link: String, val publishedMs: Long, val image: String?)   // publishedMs 0 = no usable date
fun parseFeed(text: String, maxItems: Int = 60): List<FeedItem>      // never throws; items in feed order
fun parseFeedDate(text: String?): Long                                // epoch ms, 0 when unreadable
fun htmlToText(html: String, maxLength: Int = 300): String            // tags dropped, entities decoded, whitespace folded, control chars removed
fun looksLikeFeed(text: String): Boolean                              // true when an <rss, <feed or <rdf:RDF root with at least one item/entry is found
```

- [ ] **Step 1: Write `FeedTest` first** with hand-written fixtures as Kotlin string constants (each ≤ 40 lines):
  - `atomLikeHeise`: `<feed>` with `<entry>`, `<title type="html">`, `<link rel="alternate" href=…/>` plus a `rel="self"` link, `<updated>2026-12-15T06:10:00+01:00</updated>`, `<content type="html">` holding an escaped `&lt;img src="https://x/a.jpg" width="696" height="391"&gt;` → title, the alternate link, the right epoch ms, that image.
  - `rssLikeTagesschau`: `<item>` with `<title>`, `<link>`, `<pubDate>Tue, 15 Dec 2026 06:10:00 +0100</pubDate>`, `<content:encoded><![CDATA[<p><img src="https://x/b.jpg"/>…]]>` → image from CDATA.
  - `rssWithTrackingPixels` (golem shape): description with `<img src="https://cpx.x/pixel.gif" width="1" height="1">` before the real `<img src="https://x/c.jpg" width="140" height="140">` → the second one; a description with only a 1×1 image → `image == null`; an image whose address contains `/pixel`, `count.`, `vgwort` or ends in `.gif` without a declared size → skipped.
  - `rssNoImages` (presseportal shape) → `image == null`, items intact.
  - Image precedence: `media:content url=… medium="image"` > `media:thumbnail` > `enclosure type="image/*"` > first acceptable `<img>`; an `enclosure type="audio/mpeg"` is not an image; a relative image address (`/img/a.jpg`, `//cdn.x/a.jpg`) is resolved against the item link, anything not `http`/`https` afterwards is dropped.
  - Titles: `Caf&eacute; &amp; &#8222;Bar&#8220; &#x1F600;` decoded; `<b>bold</b>` tags dropped; `&amp;lt;script&amp;gt;` stays visible text `<script>`; newlines, tabs and control characters fold to one space; a title of 5 000 characters is cut to 300; RTL override characters (U+202A–U+202E, U+2066–U+2069) are removed.
  - Dates: RFC 822 with `+0100`, `GMT`, `Z`, two-digit year, without weekday, without seconds; ISO 8601 with `Z`, `+01:00`, fractional seconds, date only; `dc:date`; garbage and null → 0.
  - Broken input: text cut in the middle of the third item → the first two items; `<html><body>404</body></html>` → empty list and `looksLikeFeed == false`; an empty string; an unclosed CDATA; an item without link or without title is dropped; `maxItems` respected; 100 000 `<item>` openings without content finish in well under a second (assert elapsed < 2000 ms) and yield nothing.
  - `looksLikeFeed` true for both good fixtures.
  Run `nice -n 19 tools/ktest.sh`: does not compile.
- [ ] **Step 2: Implement `core/Feed.kt`** as a forgiving forward scanner over the text (find `<item`/`<entry` blocks, read child elements by name with or without namespace prefix, handle CDATA and escaped HTML), using only `kotlin.*` and `java.time`. No regex with nested quantifiers on unbounded input.
- [ ] **Step 3: Run the tests** — all pass (320 + new).
- [ ] **Step 4: Commit and push** (`core: tolerant feed scanner (RSS 2.0, Atom), dates, images, html to text`), CI green.

**Decision (controller):** a hand-written scanner in pure Kotlin instead of `XmlPullParser` — the local harness has no Android jar (only junit, hamcrest, org.json), real feeds are regularly not well-formed and a strict parser drops the whole feed at the first error; a scanner drops one item.
**Decision (controller):** the description text is not kept — the page shows headlines only (spec), so it is read only to find the picture.

---

### Task 2: Pure news model — sources, settings, merge, cache, refresh rule

**Files:**
- Create: `core/News.kt`
- Modify: `core/Settings.kt`, `core/SettingsSummary.kt`, `core/PromptAction.kt` (command name `news`), `tools/ktest-src.txt`
- Test: `core/NewsTest.kt`, additions to the settings and prompt tests

**Interfaces:**
- Consumes: `FeedItem`, `parseFeed`, `looksLikeFeed` (Task 1).
- Produces:

```kotlin
data class NewsSource(val id: String, val name: String, val topic: String, val url: String, val enabled: Boolean = true, val custom: Boolean = false)
val NEWS_TOPICS: List<String>            // "lokal","polizei","welt","tech","android","ai","hardware","games" — order of the topic row
val DEFAULT_NEWS_SOURCES: List<NewsSource>   // the 21 rows of spec 7.15, verbatim, ids = lowercase slug of the name
data class NewsItem(val sourceId: String, val source: String, val topic: String, val title: String, val link: String, val publishedMs: Long, val image: String?)
data class NewsCache(val fetchedMs: Long, val attemptMs: Long, val items: List<NewsItem>, val validators: Map<String, String>)  // validators: sourceId -> ETag or Last-Modified line
fun toNewsItems(source: NewsSource, items: List<FeedItem>, seenMs: Long, known: Map<String, Long>): List<NewsItem>
fun mergeNews(old: List<NewsItem>, fresh: Map<String, List<NewsItem>>, sources: List<NewsSource>, nowMs: Long): List<NewsItem>
fun newsShown(items: List<NewsItem>, topic: String, nowMs: Long): List<NewsItem>
fun newsTopics(sources: List<NewsSource>): List<String>       // "all" + topics with an enabled source, in NEWS_TOPICS order, custom topics last
fun newsAge(publishedMs: Long, nowMs: Long): String           // "now", "12 min", "3 h", "2 d"
fun shouldRefreshNews(attemptMs: Long, nowMs: Long): Boolean   // older than 15 min, or the clock went backwards
fun normalizeLink(link: String): String; fun normalizeTitle(title: String): String
fun safeNewsUrl(url: String?): String?                         // trimmed http/https address or null
fun encodeNewsCache(c: NewsCache): String; fun decodeNewsCache(text: String?): NewsCache
fun newsHeader(loading: Boolean, offline: Boolean, fetchedMs: Long, zoneOffsetMs: Long): String   // "loading…", "offline 23:10", "updated 23:10", "" before the first state
enum class FeedCheck { OK, NOT_A_FEED, UNREACHABLE, BAD_ADDRESS }
fun feedCheck(url: String, body: String?, httpOk: Boolean): FeedCheck
fun newSource(name: String, topic: String, url: String, existing: List<NewsSource>): NewsSource?   // null when name/topic blank or the address is not http/https or already present
// RootdSettings gains:
val newsEnabled: Boolean = true
val newsSources: List<NewsSource> = DEFAULT_NEWS_SOURCES
val newsTopic: String = "all"
// SettingsSection gains NEWS (before SYSTEM); summary "off" | "N sources"
```

- [ ] **Step 1: Tests first** (`NewsTest`):
  - `DEFAULT_NEWS_SOURCES` has 21 entries with unique ids and exactly the addresses of spec 7.15 (assert each address literally); every topic is in `NEWS_TOPICS`.
  - `toNewsItems`: an item with `publishedMs == 0` gets the time it was first seen and keeps it on later refreshes (`known` maps normalised link → first-seen ms); a date more than 10 minutes in the future is clamped to `seenMs`; unsafe links dropped; at most 30 per source, newest first.
  - `mergeNews`: a source present in `fresh` replaces its old items; a source missing from `fresh` (failed) keeps its old items; items of a source that is disabled or removed disappear; result sorted newest first, ties by source order then title (stable across runs).
  - De-duplication in `mergeNews`: same `normalizeLink` (scheme, `www.`, trailing slash, fragment and `utm_*`/`ref` parameters ignored) or same `normalizeTitle` (lowercase, punctuation and whitespace folded) within 48 h → one item; the copy **with a picture** wins, otherwise the source earlier in the list. The fixture is the same headline from `ruhr nachrichten kamen` and `hellweger anzeiger kamen` with different hosts.
  - `newsShown`: topic `all` vs. one topic; items older than 3 days hidden; a topic that no longer exists behaves as `all`.
  - `newsAge`: 0–59 s `now`, `1 min`…`59 min`, `1 h`…`23 h`, `1 d`…; a future time `now`.
  - `shouldRefreshNews`: 14 min false, 15 min true, attempt in the future true, 0 true.
  - Cache codec: round trip; null, blank, `{`, wrong types, a 5 MB string of garbage → an empty `NewsCache` without throwing; one broken item is dropped, the rest kept; at most 21×30 + 300 items are read back.
  - `newsHeader` for the four states; `feedCheck` for the four verdicts (an HTML page → `NOT_A_FEED`); `newSource` rejects blank name, `ftp://`, a duplicate address; the id of a custom source is unique against existing ids.
  - Settings: decode without the three keys → defaults (page on, 21 sources, `all`); round trip with a disabled default and one custom source; a stored list that lacks a default source added in a later version gets it appended (matched by id) while removed-by-owner customs stay removed; garbage in `newsSources` → defaults; `sectionSummary(NEWS)` gives `off` and `20 sources`.
  - Prompt: `:news` parses to the command name `news` like `:claude` does.
- [ ] **Step 2: Implement.** `decodeSettings` follows the existing pattern (every field in its own `runCatching`).
- [ ] **Step 3: Run the tests**, commit and push (`core: news model, sources, merge, cache codec, settings`), CI green.

**Decision (controller):** default sources can be switched off but not removed (so `[reset sources]` is rarely needed and an update can add a source); only custom ones have `remove`.
**Decision (controller):** after an update the news page is **on** — the owner asked for it; the switch is in the settings.
**Decision (controller):** of two copies of one article the one with a picture wins — pictures matter to the owner (spec).

---

### Task 3: Repository — fetch, cache file, 15-minute rule

**Files:**
- Create: `data/NewsRepository.kt`
- Modify: `RootdApp.kt` (`val newsRepository by lazy { … }`), `AndroidManifest.xml` only if cleartext `http` feeds need it (decide: **no** cleartext — an `http://` feed address is tried as `https://`; state it in the README)
- Test: pure parts are covered in Task 2; add `core/NewsFetchPlan` tests if a pure planning function is extracted (which sources to ask, in which order)

**Interfaces:**
- Consumes: Task 1 and 2.
- Produces:

```kotlin
data class NewsState(val items: List<NewsItem>, val fetchedMs: Long, val loading: Boolean, val offline: Boolean, val loaded: Boolean)
class NewsRepository(context: Context, scope: CoroutineScope, settings: () -> RootdSettings) {
    val state: StateFlow<NewsState>          // first access reads news.json off the main thread; `loaded` false until then
    fun pageShown(safeStart: Boolean)        // refreshes when shouldRefreshNews and not safeStart
    fun refresh()                            // the owner pulled or tapped the header: always, unless one is running
    fun sourcesChanged()                     // re-merges at once (disabled sources vanish), then refreshes if a source is new
    suspend fun check(url: String): FeedCheck
}
```

- [ ] **Step 1:** Implement with one `OkHttpClient` (own instance, `callTimeout` 10 s, no cache, no cookie jar, `followRedirects` true, `followSslRedirects` true), a dispatcher limited to 4 parallel requests, the whole refresh under `withTimeoutOrNull(25_000)`. Per source: `If-None-Match`/`If-Modified-Since` from `validators`; 304 → keep old items; body read through a counting source that stops at 2 MB (also after gzip decoding); every exception and every non-2xx is that source's failure only. `attemptMs` is written **before** the first request. `offline` = every asked source failed. The cache is written atomically (temp file + rename) after each refresh.
- [ ] **Step 2:** Nothing is asked when no source is enabled or `newsEnabled` is false; `pageShown(safeStart = true)` only shows the cache.
- [ ] **Step 3:** A temporary proof of life without UI: `:news` in the prompt calls `refresh()` and shows `news: N items` through the existing prompt message. (Task 4 replaces what `:news` does.)
- [ ] **Step 4:** German device check (does `:news` report a number, is it ≈ the same with airplane mode on from the cache). Commit and push (`data: news repository (bounded fetch, cache, 15 minute rule)`), CI green.

**Decision (controller):** conditional requests from the start — one header per request, and most refreshes then cost a few hundred bytes per source instead of 70–200 KB.
**Decision (controller):** `news.json` lives in `filesDir` (it is the offline state), pictures in `cacheDir` (Android may clear them).

---

### Task 4: The page — layer left of page 1, text first

**Files:**
- Create: `core/NewsSwipe.kt` (+ test), `ui/news/NewsMotion.kt`, `ui/news/NewsPage.kt`, `ui/news/NewsRow.kt`
- Modify: `ui/home/HomeScreen.kt` (gesture branch, layer, bottom column), `MainActivity.kt` (`newsOpen` state, Home/Back/stop), `ui/home/PromptLine.kt` or wherever `:claude` is dispatched (`:news`)

**Interfaces:**
- Consumes: `NewsRepository.state`, `newsShown`, `newsTopics`, `newsAge`, `newsHeader`, `safeNewsUrl`; `DrawerMotion` as the model for `NewsMotion`; `detectHomeDrags` and `PageSwipe` in `HomeScreen.kt`/`HomeGrid.kt`.
- Produces:

```kotlin
// core/NewsSwipe.kt
fun newsDragStarts(enabled: Boolean, page: Int, pageFraction: Float, dx: Float, editActive: Boolean, overlayOpen: Boolean, newsShown: Float): Boolean
fun settleNews(shown: Float, velocityX: Float, flingThreshold: Float, wasOpen: Boolean): Boolean   // true = open
// ui/news
class NewsMotion { val shown: Float /* 0 closed … 1 open */; fun dragBy(dxPx: Float, widthPx: Float); fun settle(open: Boolean) }
@Composable fun NewsPage(state: NewsState, topic: String, topics: List<String>, onTopic: (String) -> Unit, onOpen: (NewsItem) -> Unit, onRefresh: () -> Unit, bottomInset: Dp, image: @Composable (NewsItem, Boolean) -> Unit)
```

- [ ] **Step 1: Tests first** (`NewsSwipeTest`): the drag starts only with `enabled`, `page == 0`, `pageFraction == 0f`, `dx > 0`, no edit mode, no overlay; with the layer open (`newsShown > 0`) a leftward drag belongs to it; `settleNews` opens past half or on a rightward fling, closes on a leftward fling, otherwise goes to the nearer end.
- [ ] **Step 2: Gesture ownership (state it in a comment where the branch is):** in the home drag detector, once the axis is horizontal, `newsDragStarts` decides *before* `pageSwipe.start()`: true → the drag moves `NewsMotion` and the pager is not touched; false → exactly today's code path. A drag is never handed from one to the other mid-gesture. While the layer is shown at all (`shown > 0`) the home drag detector does nothing else: no drawer swipe up, no long-press menu, no page swipe.
- [ ] **Step 3: The layer:** full-screen sibling above the home content and below drawer, settings, pickers and the claude panel, translated by `-(1 - shown) × width`; the home content is translated by `shown × width` so it reads as a page. It owns its touches: vertical scroll of the list; a horizontal drag to the left on it closes it (same detector rules: axis decided once by `dragAxis`). Under the layer the wallpaper shows (dimmed like the drawer's scrim).
- [ ] **Step 4: Bottom column:** while `shown > 0.5` the dock, the home-app card and the edit panel are not composed; the prompt line stays where it is and stays usable (search, commands); the page's list ends above it (`bottomInset` from the prompt's measured height; with the keyboard open the list simply stays behind it). `widgets paused` stays visible.
- [ ] **Step 5: The page (variant B, text only in this task):** header `> news` + `newsHeader(…)` on the right (tappable ≥ 48 dp → `onRefresh`); topic row as a `FlowRow` of `[all] [lokal] …` (wraps, selected one outlined, the choice is stored in `newsTopic`); a `LazyColumn` with stable keys (normalised link): first item in the hero layout **only when it has a picture**, the others as rows with source, age and up to 3 title lines and a square slot on the right when the item has a picture. `image(item, hero)` is the slot composable; in this task it draws an empty `Term.Panel` box. Empty states as one dim line: `loading…` (nothing cached yet), `offline, nothing saved yet`, `no sources on` (with the hint `:settings`), `nothing new in 3 days`.
- [ ] **Step 6: Pull to refresh:** at the top of the list a downward pull past 72 dp calls `onRefresh` once per gesture and the header shows `loading…`; no spinner graphic. (Own small nested-scroll connection; do not use the experimental material3 pull-to-refresh container.)
- [ ] **Step 7: Open and close:** a tap on an item opens `safeNewsUrl(link)` with `ACTION_VIEW` in `runCatching` (failure → prompt message `no browser`); the page stays open underneath, so Back from the browser returns to it. Back, Home (`onNewIntent`) → `settle(false)`, i.e. page 1; `onStop` leaves it as it is (coming back from the browser must show the same list at the same scroll position). `:news` opens the layer (enabled) or says `news page is off`. When `newsEnabled` is false nothing of the layer is composed and the rightward pull on page 1 does what it did in 0.3.0 (nothing).
- [ ] **Step 8:** `pageShown(safeStart)` is called when `shown` first reaches 1 and on `ON_RESUME` while it is open; the `LaunchedEffect` that reads `state` exists only while the layer is composed.
- [ ] **Step 9:** German device checks (swipe in/out, each 0.3.0 gesture still works on pages 1–n, dock gone and prompt usable on the page, topic row, tap opens the browser and Back returns, offline line, pull). Commit and push (`News page: layer left of page 1, list, topics, pull to refresh`), CI green.

**Decision (controller):** a separate layer instead of a pager page at index 0 — the grid, the edit mode and the layout store address pages by `pager.currentPage`; shifting every index by one would touch all of 0.2.0 for no gain, and a layer can simply not exist when the page is off.
**Decision (controller):** no drawer swipe-up on the news page — up/down is the list; apps are reached through the prompt, which stays.
**Decision (controller):** `onStop` does not close the page (unlike the claude panel): the whole point is tapping an article and coming back to the list; Home closes it.

---

### Task 5: Pictures — loader, caches, hero and thumbnails

**Files:**
- Create: `core/NewsImageMath.kt` (+ test), `data/NewsImages.kt`, `ui/news/NewsImage.kt`
- Modify: `RootdApp.kt` (`val newsImages by lazy`, `onTrimMemory`), `ui/news/NewsPage.kt` (pass the real slot)

**Interfaces:**
- Produces:

```kotlin
// core/NewsImageMath.kt
fun sampleSize(srcW: Int, srcH: Int, wantW: Int, wantH: Int): Int      // power of two ≥ 1; decoded size never below the wanted one unless the source is
fun isUsablePicture(w: Int, h: Int): Boolean                           // both edges ≥ 100 px, aspect between 1:4 and 4:1, w×h ≤ 40 MP
fun cacheFileName(url: String): String                                 // sha-256 hex, no path characters
fun evictOrder(files: List<Pair<String, Long>>, sizes: Map<String, Long>, capBytes: Long): List<String>   // oldest first until under the cap
// data/NewsImages.kt
class NewsImages(context: Context, scope: CoroutineScope) {
    suspend fun load(url: String, wantW: Int, wantH: Int): ImageBitmap?    // null = no picture; never throws
    fun trim()                                                             // drops the memory cache
}
```

- [ ] **Step 1: Tests first** for the four pure functions (incl. 1×1, 99×400, 20 000×20 000, zero and negative sizes, an address with `../` and 2 000 characters; eviction keeps the newest and gets under the cap).
- [ ] **Step 2: `NewsImages`:** memory `LruCache` sized in bytes (12 MB); disk files in `cacheDir/news-img/` (cap 30 MB, evicted after each write, touched on read); download with its own OkHttp client (same rules as Task 3: no cookies, UA line, 10 s), `Content-Length` over 4 MB or a body passing 4 MB aborts; decode in two passes (`inJustDecodeBounds`, then `inSampleSize`, `RGB_565` when the picture has no alpha) inside `try { } catch (t: Throwable)` so `OutOfMemoryError` and decoder crashes mean null; `isUsablePicture` false → null and the address is remembered as "no picture" for this process; at most 3 downloads at once; a failed address is not retried for 10 minutes.
- [ ] **Step 3: `NewsImage` composable:** asks `load` in a `LaunchedEffect(url)` only once the row is composed (the `LazyColumn` composes visible rows only), cancels when the row leaves; shows the `Term.Panel` box until the bitmap is there, then the picture `ContentScale.Crop` with a short fade. When `load` returns null the **row re-lays itself as a text-only row** (state hoisted per item key, so it does not flicker back on scroll); a hero whose picture fails becomes a normal text row.
- [ ] **Step 4:** `RootdApp.onTrimMemory(level ≥ TRIM_MEMORY_UI_HIDDEN)` and closing the page call `trim()`.
- [ ] **Step 5:** German device checks (pictures appear while scrolling, rows without picture are full width, airplane mode shows cached pictures, storage use under "Speicher → Cache" stays under ~30 MB after long scrolling). Commit and push (`News pictures: bounded loader, disk and memory cache`), CI green.

**Decision (controller):** no image library — the need is one list with ≤ 600 pictures; `BitmapFactory` + two small caches are ~200 lines we fully control, and a library would be the largest dependency in the app.
**Decision (controller):** a picture that fails makes the row text-only instead of leaving a grey box — the mockup's rhythm survives a few gaps, permanent grey squares would look broken.

---

### Task 6: Settings section `news`, `[+ feed]`

**Files:**
- Modify: `ui/settings/SettingsSections.kt` (+ a new file `ui/settings/NewsSection.kt` if the section passes ~150 lines), `ui/settings/SettingsScreen.kt`, `core/SettingsSummary.kt` (if not done in Task 2)

**Interfaces:**
- Consumes: `RootdSettings.newsEnabled/newsSources/newsTopic`, `newSource`, `feedCheck`, `NewsRepository.check`, `NewsRepository.sourcesChanged`, the accordion and row components of the existing sections, the form field of `ClaudeNewForm.kt` (reuse, do not copy).
- [ ] **Step 1:** Section `news` (closed summary `off` / `N sources`): switch `news page`; the sources grouped under dim topic lines in `NEWS_TOPICS` order, each row `name` + `on`/`off` toggle (whole row ≥ 48 dp); custom sources additionally `remove` (acts at once); `[+ feed]`; `[reset sources]` (restores the 21 defaults all on, keeps nothing custom — the one place a second tap is required: the button reads `[really reset?]` for 3 s after the first tap, because it deletes typed-in addresses).
- [ ] **Step 2:** `[+ feed]` unfolds three fields in place: `name`, `topic` (free text; below it the existing topics as tappable chips that fill the field), `address`; `[add]` validates with `newSource`, then `check(url)` with the line `checking…`; `OK` → added, form closes itself, `sourcesChanged()`; otherwise the line `not a feed` / `not reachable` / `address must start with https://` and the form stays with its text. The keyboard never opens by itself; Back closes the form first.
- [ ] **Step 3:** Every change calls `sourcesChanged()`; switching the page off closes the layer and cancels a running refresh.
- [ ] **Step 4:** German device checks (toggle a source and see its items vanish at once; add `https://www.tagesschau.de/index~rss2.xml` as a custom feed → rejected as already present; add a web page address → `not a feed`; add a real second feed and remove it; page off → the swipe does nothing and `:news` says so). Commit and push (`Settings: news section, custom feeds`), CI green.

**Decision (controller):** `[reset sources]` asks once more by changing its own label for 3 s — the only exception to "no confirmations" (7.13) in this plan, because it is the only action that deletes text the owner typed and cannot be undone; the owner may overrule it.
**Decision (controller):** a custom topic is free text — the owner may want `kamen` or `sanctum`; an unknown topic simply gets its own chip at the end of the topic row.

---

### Task 7: Hardening pass, docs, version 0.4.0

**Files:** whatever the pass finds; `docs/device-checks.md`, `README.md`, `app/build.gradle.kts`

- [ ] **Step 1: Walk the five Review Focus items through the final code**, one written verdict each with file:line, and fix what does not hold. In particular: start RootD in thought with `news.json` = garbage, = 50 MB, = valid but with 10 000 items; with a cached picture file of 0 bytes; with the clock one year back; offline since install.
- [ ] **Step 2: Count the requests** of one refresh and of one minute of scrolling by reading the code (expected: ≤ 21 feed requests, pictures only for rows that were visible) and write the numbers into the report; confirm nothing runs while the layer is closed (no collector, no ticker, no job).
- [ ] **Step 3: Short-paths walk-through** (spec 7.13) over every new surface: what closes when, any tap needed twice, any sideways scrolling, touch targets.
- [ ] **Step 4: 0.3.0 regression read:** the home drag detector diff line by line against 0.3.0 for the `newsEnabled == false` and the `page > 0` cases; the bottom column with edit mode, claude panel and keyboard; `MainActivity` state saving across process death (the page reopens closed).
- [ ] **Step 5: Docs:** `docs/device-checks.md` `## 0.4.0` rewritten as ONE German list in the order the owner would test (per-task sections merged, nothing dropped), including: offline, one dead feed (add a custom feed with a dead address), same article twice (Ruhr Nachrichten/Hellweger Anzeiger), paywall note, safe start (`:crash` twice → the page shows the saved state and loads nothing). `README.md`: section `Stand 0.4.0`, what the page loads and when, that requests go only to the listed feeds and their picture hosts, how to add a feed, `Was folgt` updated.
- [ ] **Step 6:** `versionCode = 5`, `versionName = "0.4.0"`. Commit and push, CI green. No tag.

---

## Self-review notes (writer)

- **Spec coverage (7.15):** placement and dock/prompt → Task 4; look B, hero rule, text-only rows → Tasks 4–5; open in browser, dedupe → Tasks 2, 4; loading rules, offline, per-source failure, 3 days / 30 per source → Tasks 2–3; pictures lazy, downsampled, 30 MB, tracking pixels → Tasks 1, 5; stability and safe start → Tasks 1–3, 5, 7; settings section, `[+ feed]`, `[reset sources]` → Task 6; default table → Task 2; "not in this version" items appear in no task.
- **Spec gap closed by decision:** "100 px edge" is checked on the decoded bounds (Task 5) *and* on declared `width`/`height` in the feed (Task 1), since most feeds declare no size.
- **Types:** `FeedItem` (Task 1) → `NewsItem` via `toNewsItems` (Task 2) → `NewsState.items` (Task 3) → `NewsPage` (Task 4) → `NewsImages.load(item.image)` (Task 5). `NewsSource` is the same type in settings, repository and the settings section.
- **Review Focus → owning tests:** 1 → `FeedTest` broken-input cases, cache-codec garbage cases, `isUsablePicture`; 2 → `shouldRefreshNews`, Task 7 Step 2; 3 → `NewsSwipeTest`, Task 7 Step 4; 4 → `sampleSize`, `evictOrder`; 5 → `mergeNews`, `newsHeader`, empty-state lines (device checks).
