package org.phioster.rootd.ui.news

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.flow.first
import org.phioster.rootd.RootdApp
import org.phioster.rootd.core.NewsItem
import org.phioster.rootd.core.NewsSource
import org.phioster.rootd.core.HeldPicture
import org.phioster.rootd.core.PictureChoice
import org.phioster.rootd.core.ChainEnd
import org.phioster.rootd.core.MissState
import org.phioster.rootd.core.PictureTry
import org.phioster.rootd.core.firstPicture
import org.phioster.rootd.core.heldPicture
import org.phioster.rootd.core.pictureCandidates
import org.phioster.rootd.core.runPictureChain
import org.phioster.rootd.core.PictureKind
import org.phioster.rootd.core.SourceLogo
import org.phioster.rootd.core.cropRect
import org.phioster.rootd.core.fitRect
import org.phioster.rootd.core.picturesMayLoad
import org.phioster.rootd.data.NewsImages
import org.phioster.rootd.ui.theme.Term

private const val FADE_MS = 150

/** A row's picture: its address and kind; [settled] once the whole chain was tried, else the first candidate. */
internal data class PictureSlot(val url: String, val kind: PictureKind, val settled: Boolean)

/** The slot a picture is decoded for, in px; [hero]: the big one on top. */
internal class SlotSize(val w: Int, val h: Int, val hero: Boolean)

/** A bitmap handed on to a row, with the slot it was decoded for ([hero] or a thumbnail). */
internal class HeldBitmap(val bitmap: ImageBitmap, val hero: Boolean)

/**
 * One row's picture, kept per row key: [first] is the candidate the row shows as its placeholder until the whole
 * chain is [settled] (so the row changes its form at most once); [held] is what the chain or a reload handed on,
 * held only while the row is composed. [forVisitOnly]: a candidate ended with nothing known (offline, a timeout,
 * skipped for such a recent failure), so the result counts for this visit of the page only ([keepRowForProcess]);
 * [inconclusive] are those candidates. Each row has its own state: one settled picture recomposes one row.
 */
@Stable
internal class RowPicture(val image: String?, private val first: Pair<String, PictureKind>?, settled: PictureChoice?) {
    var settled by mutableStateOf(settled)
    var held by mutableStateOf<HeldBitmap?>(null)
    var forVisitOnly = false
    var inconclusive: List<Pair<String, PictureKind>> = emptyList()

    /** What the row shows: its settled picture, else its first candidate; null: a text row. */
    val slot: PictureSlot?
        get() {
            val s = settled
            if (s != null) return if (s.url != null && s.kind != null) PictureSlot(s.url, s.kind, settled = true) else null
            return first?.let { PictureSlot(it.first, it.second, settled = false) }
        }
}

/**
 * The pictures of the composed news page. A row's chain ([pictureCandidates], run by [runPictureChain]) is tried
 * off-screen; every try waits for [allowed] (page in front, no safe start) and for the row to be in view
 * or at most 3 rows below the last visible one ([picturesMayLoad]); only rows the list has composed try at all,
 * and a row that leaves the list is cancelled. What a row ended with on definite answers only is kept for the
 * process by the loader, so such a row settled as text stays text; any other result is tried again on the next
 * visit. The loader is created by the first load, never by composing.
 */
@Stable
internal class NewsPictures(
    private val app: RootdApp,
    private val list: LazyListState,
    private val allowed: State<Boolean>,
) {
    private val rows = HashMap<String, RowPicture>()
    /** Counts the visits of the page; read by [row], so a new visit recomposes the rows it dropped. */
    private var visit by mutableIntStateOf(0)
    /** Logo results already told to the repository (main thread only). */
    private val reported = HashSet<String>()

    private val loader: NewsImages? get() = if (app.newsImagesCreated) app.newsImages else null

    /** Row [key]'s picture state; made once per key and own picture (a memo, no state is written). */
    fun row(key: String, item: NewsItem, source: NewsSource?, logo: SourceLogo?, nowMs: Long): RowPicture {
        visit
        rows[key]?.takeIf { it.image == item.image }?.let { return it }
        val images = loader
        val settled = images?.settledRow(key, item.image)
        if (settled != null) return RowPicture(item.image, null, settled).also { rows[key] = it }
        val first = firstPicture(pictureCandidates(item, source, logo, nowMs)) { u, k -> images?.missState(u, k) ?: MissState.NONE }
        val row = RowPicture(item.image, first.pick, null)
        // A text row because every candidate is blocked: for this visit only, unless all of them definitely.
        if (first.pick == null) {
            row.forVisitOnly = !first.keep
            row.inconclusive = first.inconclusive
        }
        return row.also { rows[key] = it }
    }

    /**
     * The page is shown again (or pulled): rows whose result counted for the last visit only are tried again.
     * Rows settled on definite results stay as they are.
     */
    fun newVisit() {
        val again = rows.values.filter { it.forVisitOnly }
        if (again.isEmpty()) return
        // Their inconclusive misses go, so "tried again" really asks again; definite misses stay.
        val images = loader
        for (r in again) for ((u, k) in r.inconclusive) images?.forgetMiss(u, k)
        rows.values.removeAll { it.forVisitOnly }
        visit++
    }

    /** Pull to refresh: failed addresses are asked again, and so are the rows they made. */
    fun refresh() {
        loader?.clearFailures()
        newVisit()
    }

    /** The decoded picture if it is in memory (no IO). */
    fun peek(url: String, size: SlotSize): ImageBitmap? = loader?.peek(url, size.w, size.h)

    /**
     * Brings row [key]'s picture: its settled one again (it left the memory cache), else, or when that fails, the
     * chain until a picture loads, then settles the row once. Cancelled when the row leaves.
     */
    suspend fun work(
        row: RowPicture,
        key: String,
        item: NewsItem,
        source: NewsSource?,
        logo: SourceLogo?,
        index: () -> Int,
        size: (PictureKind) -> SlotSize,
    ) {
        val s = row.settled
        if (s?.url != null && s.kind != null) {
            awaitTurn(index)
            val want = size(s.kind)
            val out = app.newsImages.fetch(s.url, s.kind, want.w, want.h, want.hero)
            if (out is NewsImages.Outcome.Ok) {
                row.held = HeldBitmap(out.bitmap, want.hero)
                return
            }
            // Failing now: the row keeps its form while its chain is tried again.
        }
        val images = app.newsImages
        var got: HeldBitmap? = null
        val end = runPictureChain(pictureCandidates(item, source, logo, System.currentTimeMillis()), images::missState) { url, kind ->
            awaitTurn(index)
            val want = size(kind)
            val out = images.fetch(url, kind, want.w, want.h, want.hero)
            if (source != null && (kind == PictureKind.FEED_LOGO || kind == PictureKind.SITE_ICON)) report(source, url, out)
            if (out is NewsImages.Outcome.Ok) got = HeldBitmap(out.bitmap, want.hero)
            tryOf(out)
        }
        settle(row, key, end, if (end.url != null) got else null)
    }

    private fun tryOf(out: NewsImages.Outcome): PictureTry = when (out) {
        is NewsImages.Outcome.Ok -> PictureTry.OK
        NewsImages.Outcome.Gone -> PictureTry.GONE
        NewsImages.Outcome.Unavailable -> PictureTry.UNAVAILABLE
        NewsImages.Outcome.Disk -> PictureTry.DISK
    }

    /** The row takes its final form; the loader keeps it for the process only on definite results. */
    private fun settle(row: RowPicture, key: String, end: ChainEnd, held: HeldBitmap?) {
        val choice = PictureChoice(end.url, end.kind)
        row.held = held
        row.settled = choice
        row.forVisitOnly = !end.keep
        row.inconclusive = end.inconclusive
        if (end.keep) loader?.settleRow(key, row.image, choice)
    }

    /** The page was left: the decoded pictures go (the loader is not created for it). */
    fun trim() {
        loader?.trim()
    }

    private fun report(source: NewsSource, url: String, out: NewsImages.Outcome) {
        val ok = when (out) {
            is NewsImages.Outcome.Ok -> true
            NewsImages.Outcome.Gone -> false
            // Offline, a timeout, out of memory, our disk: says nothing about the logo.
            NewsImages.Outcome.Unavailable, NewsImages.Outcome.Disk -> return
        }
        if (reported.add("${source.id} $ok $url")) app.newsRepository.reportLogo(source.id, url, ok)
    }

    private suspend fun awaitTurn(index: () -> Int) {
        snapshotFlow {
            val visible = list.layoutInfo.visibleItemsInfo
            allowed.value && picturesMayLoad(index(), visible.firstOrNull()?.index ?: 0, visible.lastOrNull()?.index ?: -1)
        }.first { it }
    }
}

/**
 * The picture in a row's slot: the [Term.Panel] box until the bitmap is there, then the picture with a short
 * fade; an own picture cropped to fill, a fallback (source picture, feed logo, site icon) whole on white.
 * Drawing only; the bitmap was decoded off the main thread.
 */
@Composable
internal fun NewsPicture(pictures: NewsPictures, row: RowPicture, slot: PictureSlot, slotSize: SlotSize) {
    val peeked = remember(slot.url, slotSize.w, slotSize.h) { pictures.peek(slot.url, slotSize) }
    // Never a thumbnail's crop stretched over the hero; a hero bitmap may stand in a thumbnail until its own size.
    val held = row.held
    val bitmap = when {
        held == null -> peeked
        heldPicture(held.hero, slotSize.hero) == HeldPicture.USE -> held.bitmap
        // A hero bitmap in a thumbnail: the thumbnail-size one from memory first (no one-off zoom).
        heldPicture(held.hero, slotSize.hero) == HeldPicture.DRAW_AND_RELOAD -> peeked ?: held.bitmap
        else -> peeked
    }
    // Shown at once when it was there at the first composition (scrolled back), else faded in.
    val alpha = remember(row) { Animatable(if (bitmap != null) 1f else 0f) }
    LaunchedEffect(bitmap != null) { if (bitmap != null) alpha.animateTo(1f, tween(FADE_MS)) }
    val panel = Term.Panel
    val fitted = slot.kind != PictureKind.OWN
    Canvas(Modifier.fillMaxSize()) {
        drawRect(panel)
        val b = bitmap ?: return@Canvas
        val a = alpha.value
        val boxW = size.width.toInt()
        val boxH = size.height.toInt()
        if (fitted) {
            drawRect(Color.White, alpha = a)
            val r = fitRect(b.width, b.height, boxW, boxH)
            drawImage(b, IntOffset.Zero, IntSize(b.width, b.height), IntOffset(r.x, r.y), IntSize(r.w, r.h), alpha = a)
        } else {
            val r = cropRect(b.width, b.height, boxW, boxH)
            drawImage(b, IntOffset(r.x, r.y), IntSize(r.w, r.h), IntOffset.Zero, IntSize(boxW, boxH), alpha = a)
        }
    }
}
