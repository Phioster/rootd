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
import androidx.compose.runtime.mutableStateMapOf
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

/**
 * The pictures of one composed news page, per row key: which picture each row ended with (or a text row), kept
 * while the page is composed, so a row scrolled out and back keeps its form. A row's chain (own picture, then
 * [nextPicture]'s fallbacks) is tried off-screen in one go, so the row changes its form at most once. Loads
 * wait for [allowed] (page in front, no safe start) and for the row to be in view or up to 3 rows below it.
 * The loader is touched only by the first load, never by composing.
 */
@Stable
internal class NewsPictures(
    private val app: RootdApp,
    private val list: LazyListState,
    private val allowed: State<Boolean>,
) {
    private class Resolved(val image: String?, val url: String?, val kind: PictureKind?)

    private val resolved = mutableStateMapOf<String, Resolved>()
    /** Logo results already told to the repository (main thread only). */
    private val reported = HashSet<String>()

    private val loader: NewsImages? get() = if (app.newsImagesCreated) app.newsImages else null

    /** What row [key] shows now; null: a text row. Cheap: a map lookup and the pure chain. */
    fun slot(key: String, item: NewsItem, source: NewsSource?, logo: SourceLogo?, nowMs: Long): PictureSlot? {
        val r = resolved[key]
        if (r != null && r.image == item.image) {
            return if (r.url != null && r.kind != null) PictureSlot(r.url, r.kind, settled = true) else null
        }
        val images = loader
        val next = nextPicture(item, source, logo, nowMs) { images?.blocked(it) == true } ?: return null
        return PictureSlot(next.first, next.second, settled = false)
    }

    /** The decoded picture if it is in memory (no IO). */
    fun peek(url: String, wantW: Int, wantH: Int): ImageBitmap? = loader?.peek(url, wantW, wantH)

    /**
     * Tries row [key]'s chain until a picture loads ([size] gives the slot in px for a kind) and remembers the
     * result; a feed logo's or site icon's answer goes to the repository. Cancelled when the row leaves.
     */
    suspend fun resolve(
        key: String,
        item: NewsItem,
        source: NewsSource?,
        logo: SourceLogo?,
        index: () -> Int,
        size: (PictureKind) -> IntSize,
    ) {
        awaitTurn(index)
        val images = app.newsImages
        repeat(MAX_TRIES) {
            val (url, kind) = nextPicture(item, source, logo, System.currentTimeMillis()) { images.blocked(it) }
                ?: run {
                    resolved[key] = Resolved(item.image, null, null)
                    return
                }
            val want = size(kind)
            val out = images.fetch(url, kind, want.width, want.height)
            if (source != null && (kind == PictureKind.FEED_LOGO || kind == PictureKind.SITE_ICON)) report(source, url, out)
            if (out is NewsImages.Outcome.Ok) {
                resolved[key] = Resolved(item.image, url, kind)
                return
            }
        }
        resolved[key] = Resolved(item.image, null, null)
    }

    /** A resolved row's picture again (it left the memory cache); failing now, the row becomes a text row. */
    suspend fun load(key: String, item: NewsItem, slot: PictureSlot, index: () -> Int, wantW: Int, wantH: Int): ImageBitmap? {
        awaitTurn(index)
        val out = app.newsImages.fetch(slot.url, slot.kind, wantW, wantH)
        if (out is NewsImages.Outcome.Ok) return out.bitmap
        resolved[key] = Resolved(item.image, null, null)
        return null
    }

    /** The page was left: the decoded pictures go (the loader is not created for it). */
    fun trim() {
        loader?.trim()
    }

    private fun report(source: NewsSource, url: String, out: NewsImages.Outcome) {
        val ok = when (out) {
            is NewsImages.Outcome.Ok -> true
            NewsImages.Outcome.Gone -> false
            // Offline or a timeout says nothing about the logo.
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
internal fun NewsPicture(
    pictures: NewsPictures,
    key: String,
    item: NewsItem,
    slot: PictureSlot,
    index: () -> Int,
    wantW: Int,
    wantH: Int,
) {
    val initial = remember(slot.url, wantW, wantH) { pictures.peek(slot.url, wantW, wantH) }
    var bitmap by remember(slot.url, wantW, wantH) { mutableStateOf(initial) }
    // Shown at once when it was there at the row's first composition (scrolled back), else faded in.
    val alpha = remember(key) { Animatable(if (initial != null) 1f else 0f) }
    if (bitmap == null && slot.settled) {
        LaunchedEffect(slot.url, wantW, wantH) { bitmap = pictures.load(key, item, slot, index, wantW, wantH) }
    }
    LaunchedEffect(bitmap) { if (bitmap != null) alpha.animateTo(1f, tween(FADE_MS)) }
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
