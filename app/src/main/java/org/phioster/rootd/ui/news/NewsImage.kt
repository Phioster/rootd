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
import org.phioster.rootd.core.PictureChoice
import org.phioster.rootd.core.PictureKind
import org.phioster.rootd.core.SourceLogo
import org.phioster.rootd.core.cropRect
import org.phioster.rootd.core.fitRect
import org.phioster.rootd.core.nextPicture
import org.phioster.rootd.core.picturesMayLoad
import org.phioster.rootd.data.NewsImages
import org.phioster.rootd.ui.theme.Term

private const val FADE_MS = 150
/** Tries per row: the own picture and the three fallbacks, one spare. */
private const val MAX_TRIES = 5

/** A row's picture: its address and kind; [settled] once the whole chain was tried, else the first candidate. */
internal data class PictureSlot(val url: String, val kind: PictureKind, val settled: Boolean)

/** The slot a picture is decoded for, in px; [hero]: the big one on top. */
internal class SlotSize(val w: Int, val h: Int, val hero: Boolean)

/**
 * One row's picture, kept per row key: [first] is the candidate the row shows as its placeholder until the whole
 * chain is [settled] (so the row changes its form at most once); [bitmap] is what the chain or a reload handed
 * on, held only while the row is composed. Each row has its own state: one settled picture recomposes one row.
 */
@Stable
internal class RowPicture(val image: String?, private val first: Pair<String, PictureKind>?, settled: PictureChoice?) {
    var settled by mutableStateOf(settled)
    var bitmap by mutableStateOf<ImageBitmap?>(null)

    /** What the row shows: its settled picture, else its first candidate; null: a text row. */
    val slot: PictureSlot?
        get() {
            val s = settled
            if (s != null) return if (s.url != null && s.kind != null) PictureSlot(s.url, s.kind, settled = true) else null
            return first?.let { PictureSlot(it.first, it.second, settled = false) }
        }
}

/**
 * The pictures of the composed news page. A row's chain (own picture, then [nextPicture]'s fallbacks) is tried
 * off-screen; every try waits for [allowed] (page in front, no safe start) and for the row to be in view or up
 * to 3 rows below. What a row ended with is kept for the process by the loader, so a row settled as text stays
 * text. The loader is created by the first load, never by composing.
 */
@Stable
internal class NewsPictures(
    private val app: RootdApp,
    private val list: LazyListState,
    private val allowed: State<Boolean>,
) {
    private val rows = HashMap<String, RowPicture>()
    /** Logo results already told to the repository (main thread only). */
    private val reported = HashSet<String>()

    private val loader: NewsImages? get() = if (app.newsImagesCreated) app.newsImages else null

    /** Row [key]'s picture state; made once per key and own picture (a memo, no state is written). */
    fun row(key: String, item: NewsItem, source: NewsSource?, logo: SourceLogo?, nowMs: Long): RowPicture {
        rows[key]?.takeIf { it.image == item.image }?.let { return it }
        val images = loader
        val settled = images?.settledRow(key, item.image)
        val first = if (settled != null) null else nextPicture(item, source, logo, nowMs) { u, k -> images?.blocked(u, k) == true }
        return RowPicture(item.image, first, settled).also { rows[key] = it }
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
                row.bitmap = out.bitmap
                return
            }
            // Failing now: the row keeps its form while the rest of the chain is tried.
        }
        repeat(MAX_TRIES) {
            awaitTurn(index)
            val images = app.newsImages
            val (url, kind) = nextPicture(item, source, logo, System.currentTimeMillis()) { u, k -> images.blocked(u, k) }
                ?: return settle(row, key, null, null, null)
            val want = size(kind)
            val out = images.fetch(url, kind, want.w, want.h, want.hero)
            if (source != null && (kind == PictureKind.FEED_LOGO || kind == PictureKind.SITE_ICON)) report(source, url, out)
            if (out is NewsImages.Outcome.Ok) return settle(row, key, url, kind, out.bitmap)
        }
        settle(row, key, null, null, null)
    }

    private fun settle(row: RowPicture, key: String, url: String?, kind: PictureKind?, bitmap: ImageBitmap?) {
        val choice = PictureChoice(url, kind)
        row.bitmap = bitmap
        row.settled = choice
        loader?.settleRow(key, row.image, choice)
    }

    /** The page was left: the decoded pictures go (the loader is not created for it). */
    fun trim() {
        loader?.trim()
    }

    private fun report(source: NewsSource, url: String, out: NewsImages.Outcome) {
        val ok = when (out) {
            is NewsImages.Outcome.Ok -> true
            NewsImages.Outcome.Gone -> false
            // Offline, a timeout, out of memory: says nothing about the logo.
            NewsImages.Outcome.Unavailable -> return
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
    val bitmap = row.bitmap ?: peeked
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
