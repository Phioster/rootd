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
import org.phioster.rootd.core.PictureTry
import org.phioster.rootd.core.heldPicture
import org.phioster.rootd.core.pictureCandidates
import org.phioster.rootd.core.PictureKind
import org.phioster.rootd.core.SourceLogo
import org.phioster.rootd.core.cropRect
import org.phioster.rootd.core.fitRect
import org.phioster.rootd.core.picturesMayLoad
import org.phioster.rootd.data.NewsImages
import org.phioster.rootd.ui.theme.Term

private const val FADE_MS = 150

/** A row's picture: its address and kind. */
internal data class PictureSlot(val url: String, val kind: PictureKind)

/** The slot a picture is decoded for, in px; [hero]: the big one on top. */
internal class SlotSize(val w: Int, val h: Int, val hero: Boolean)

/** A bitmap handed on to a row, with the slot it was decoded for ([hero] or a thumbnail). */
internal class HeldBitmap(val bitmap: ImageBitmap, val hero: Boolean)

/**
 * One row's picture, kept per row key: [shown] is what the row draws (what it showed last, or for a row never
 * seen its first candidate as the placeholder; no address: a text row); only [NewsPictures.work] changes it, at
 * most once per visit. [held] is the bitmap a load handed on, held only while the row is composed. Each row has
 * its own state: one changed picture recomposes one row.
 */
@Stable
internal class RowPicture(val image: String?, shown: PictureChoice) {
    var shown by mutableStateOf(shown)
    var held by mutableStateOf<HeldBitmap?>(null)

    val slot: PictureSlot?
        get() {
            val s = shown
            return if (s.url != null && s.kind != null) PictureSlot(s.url, s.kind) else null
        }
}

/**
 * The pictures of the composed news page; a thin shell over the app's `PictureVisits` (pure, for the process),
 * which decides what a row shows and when its chain runs. Every try waits for [allowed] (page in front, no safe
 * start) and for the row to be in view or at most 3 rows below the last visible one ([picturesMayLoad]); only
 * rows the list has composed try at all, and a row that leaves the list is cancelled. The loader is created by
 * the first load, never by composing.
 */
@Stable
internal class NewsPictures(
    private val app: RootdApp,
    private val list: LazyListState,
    private val allowed: State<Boolean>,
) {
    private val rows = HashMap<String, RowPicture>()
    /** Counts this page object's visits; the rows' loads are keyed on it, so each visit runs them again. */
    var visit by mutableIntStateOf(0)
        private set
    /** Logo results already told to the repository (main thread only). */
    private val reported = HashSet<String>()

    private val loader: NewsImages? get() = if (app.newsImagesCreated) app.newsImages else null

    /** Row [key]'s picture state; made once per key and own picture (a memo, no state is written). */
    fun row(key: String, item: NewsItem, source: NewsSource?, logo: SourceLogo?, nowMs: Long): RowPicture {
        rows[key]?.takeIf { it.image == item.image }?.let { return it }
        val shown = app.newsVisits.shown(key, item.image, pictureCandidates(item, source, logo, nowMs))
        return RowPicture(item.image, shown).also { rows[key] = it }
    }

    /** The page became shown, or was pulled: failed addresses are asked again, rows that are not final run again. */
    fun newVisit() {
        app.newsVisits.newVisit()
        visit++
    }

    /** The decoded picture if it is in memory (no IO). */
    fun peek(url: String, size: SlotSize): ImageBitmap? = loader?.peek(url, size.w, size.h)

    /**
     * Row [key]'s load (`PictureVisits.load`): the picture it shows again (it left the memory cache, or the slot
     * has another size), and its chain when that is due; then the row changes at most once. Cancelled when the
     * row leaves. A text row that is final asks nothing and creates nothing.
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
        var got: Pair<PictureChoice, HeldBitmap>? = null
        val candidates = pictureCandidates(item, source, logo, System.currentTimeMillis())
        val choice = app.newsVisits.load(key, item.image, candidates) { url, kind ->
            awaitTurn(index)
            val want = size(kind)
            val out = app.newsImages.fetch(url, kind, want.w, want.h, want.hero)
            if (source != null && (kind == PictureKind.FEED_LOGO || kind == PictureKind.SITE_ICON)) report(source, url, out)
            if (out is NewsImages.Outcome.Ok) {
                val bitmap = HeldBitmap(out.bitmap, want.hero)
                // The picture the row shows is handed on at once; another one only if the row changes to it.
                if (row.shown == PictureChoice(url, kind)) row.held = bitmap else got = PictureChoice(url, kind) to bitmap
            }
            tryOf(out)
        }
        if (choice != row.shown) {
            row.held = got?.takeIf { it.first == choice }?.second
            row.shown = choice
        }
    }

    private fun tryOf(out: NewsImages.Outcome): PictureTry = when (out) {
        is NewsImages.Outcome.Ok -> PictureTry.OK
        NewsImages.Outcome.Gone -> PictureTry.GONE
        NewsImages.Outcome.Unavailable -> PictureTry.UNAVAILABLE
        NewsImages.Outcome.Disk -> PictureTry.DISK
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
