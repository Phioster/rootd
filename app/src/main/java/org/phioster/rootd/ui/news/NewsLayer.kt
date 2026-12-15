package org.phioster.rootd.ui.news

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import org.phioster.rootd.RootdApp
import kotlinx.coroutines.launch
import org.phioster.rootd.core.NewsItem
import org.phioster.rootd.core.NewsPauseLift
import org.phioster.rootd.core.RootdSettings
import org.phioster.rootd.core.safeNewsUrl
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import org.phioster.rootd.core.SWIPE_FLING_DP_PER_S
import org.phioster.rootd.core.settleNews

/** The news layer's dim over the wallpaper, at full open. */
private const val NEWS_SCRIM_ALPHA = 0.5f

/** A second tap on a row within this time opens nothing again. */
private const val OPEN_GUARD_MS = 600L

/**
 * The news layer's place on the home screen: its [motion] and what the home screen reads from it. [composed]:
 * any part shows (only then the layer exists and the repository is touched); [covers]: more than half shows
 * (dock, home-app card and edit panel are gone); [fullyOpen]: all of it shows (page 1 is hidden, also from
 * accessibility). [widthPx] is the way from closed to open, set from the layout.
 */
@Stable
class NewsControl internal constructor(val motion: NewsMotion) {
    var widthPx by mutableFloatStateOf(0f)
    /** The home screen's bottom column height in px (plain: nothing reads it as state but [bottomColumnPx]). */
    private var bottomPx = 0f
    /** Counts the bottom column's height changes while the layer is [composed]; none while it is not. */
    private val bottomChanges = mutableIntStateOf(0)
    val composed: Boolean by derivedStateOf { motion.shown > 0f }
    val covers: Boolean by derivedStateOf { motion.shown > 0.5f }
    val fullyOpen: Boolean by derivedStateOf { motion.shown >= 1f }
    private val tracker = VelocityTracker()

    /** The page is on (settings); where [motion] is going from outside; how to tell the activity. Set each composition. */
    var enabled = true
        internal set
    internal var open = false
    internal var setOpen: (Boolean) -> Unit = {}

    /**
     * The bottom column was measured ([px] high). Called from its layout: only while the layer is [composed]
     * does any state change, so with news closed nothing recomposes for it.
     */
    fun bottomColumnMeasured(px: Float) {
        bottomPx = px
        // Called from inside a layout pass: no read here may tie the column's measuring to the motion or to this count.
        Snapshot.withoutReadObservation { if (composed) bottomChanges.intValue++ }
    }

    /** The bottom column's last height; read inside the layer only, which then follows its changes. */
    fun bottomColumnPx(): Float {
        bottomChanges.intValue
        return bottomPx
    }

    /** A pull the home drag detector gave to the layer ([org.phioster.rootd.core.homeDragOwner]) starts. */
    fun dragStart() {
        tracker.resetTracking()
        motion.stop()
        startShown = motion.shown
        startMs = -1L
    }

    /** Where and when the current pull began (the first move's uptime), for [settleNews]'s rules. */
    private var startShown = 0f
    private var startMs = -1L
    /** Where the layer stood after the first applied move (left out of rule 3's speed, see settleNews). */
    private var flickFrom = 0f

    /** The release time, on the same clock as the moves' uptime. */
    internal var now: () -> Long = SystemClock::uptimeMillis

    /** The release speed for the layer: the pages' ([SWIPE_FLING_DP_PER_S]), set by [rememberNewsControl]. */
    internal var flingPx = 0f

    fun drag(change: PointerInputChange, dx: Float) {
        val first = startMs < 0L
        if (first) startMs = change.uptimeMillis
        tracker.addPosition(change.uptimeMillis, change.position)
        motion.dragBy(dx, widthPx)
        if (first) flickFrom = motion.shown
    }

    /**
     * Released: settles by [settleNews] (12 % of the width, a quick flick or a fling) and says where it went.
     * [callerFlingPx] is what the home drag block passes (the drawer's 600 dp/s; the block stays as it is): used only
     * before [rememberNewsControl] set the pages' speed, which the layer uses (owner decision 2026-12-15).
     */
    fun dragEnd(callerFlingPx: Float) {
        val fling = if (flingPx > 0f) flingPx else callerFlingPx
        val elapsed = if (startMs < 0L) 0L else now() - startMs
        val to = settleNews(
            motion.shown, startShown, tracker.calculateVelocity().x, fling, open, widthPx, elapsed,
            flickFrom = if (startMs < 0L) startShown else flickFrom,
        )
        motion.settle(to)
        setOpen(to)
    }

    /** Taken over by a child: back to where it was going. */
    fun dragCancel() = motion.settle(open)

    /** `:news`: opens the page, or says `news page is off` through [say]. False when it is off. */
    fun openFromPrompt(say: (String) -> Unit): Boolean {
        if (!enabled) say("news page is off") else setOpen(true)
        return enabled
    }
}

/**
 * The layer's position for the home screen. [newsOpen] is where it is going: a change from outside (`:news`,
 * Back, Home) settles it there; the pulls on the home screen and on the layer move it. A Home press
 * ([promptResetTick]) also brings it to [newsOpen] whatever a gesture left it at. A stop that closed the page
 * ([stopTick] counts them) closes it at once: the first frame after the return shows page 1, no slide-out.
 * With the page off ([enabled] false) it is closed at once.
 */
@Composable
fun rememberNewsControl(
    newsOpen: Boolean,
    onNewsOpenChange: (Boolean) -> Unit,
    enabled: Boolean,
    promptResetTick: Int,
    stopTick: Int,
): NewsControl {
    val motion = rememberNewsMotion()
    val control = remember(motion) { NewsControl(motion) }
    val flingPx = with(LocalDensity.current) { SWIPE_FLING_DP_PER_S.dp.toPx() }
    SideEffect {
        control.flingPx = flingPx
        control.enabled = enabled
        control.open = newsOpen
        control.setOpen = onNewsOpenChange
    }
    LaunchedEffect(newsOpen) { motion.settle(newsOpen) }
    LaunchedEffect(promptResetTick) { if (!control.open) motion.settle(false) }
    // Runs in the same frame as the settle above (either order ends closed, without an animation).
    LaunchedEffect(stopTick) { if (stopTick > 0) motion.snapClosed() }
    LaunchedEffect(enabled) {
        if (!enabled) {
            motion.snapClosed()
            control.setOpen(false)
        }
    }
    return control
}

/** Under the layer the wallpaper shows, dimmed with the layer's position. Draws nothing while it is closed. */
@Composable
fun BoxScope.NewsScrim(news: NewsControl) {
    if (!news.composed) return
    Box(
        Modifier.matchParentSize()
            .graphicsLayer { alpha = news.motion.shown }
            .background(Color.Black.copy(alpha = NEWS_SCRIM_ALPHA))
    )
}

/**
 * The layer itself, composed only while [NewsControl.composed]: the repository is reached here and nowhere
 * earlier. [NewsPage] slides in from the left with the motion. `pageShown` runs when the page becomes fully
 * visible and again on every resume while it is, but not while [covered] (settings or the claude panel over
 * it; their closing counts as the page becoming visible), and not while it is on its way closed ([open] false,
 * e.g. the return after a stop that closed it, before the layer is gone), and once more when a safe start's
 * pause is lifted while the page is shown ([NewsPauseLift]). A tap on a row opens its link in the browser
 * ([onArticleOpened]; no app for it → `no browser` through [say]); a second tap within 600 ms is ignored.
 */
@Composable
fun NewsLayer(
    news: NewsControl,
    open: Boolean,
    settings: RootdSettings,
    onTopic: (String) -> Unit,
    resumed: Boolean,
    covered: Boolean,
    bottomInset: () -> Dp,
    onArticleOpened: () -> Unit,
    say: (String) -> Unit,
) {
    if (!settings.newsEnabled || !news.composed) return
    val context = LocalContext.current
    val app = context.applicationContext as RootdApp
    val repo = app.newsRepository
    val state by repo.state.collectAsState()
    val visible = open && news.fullyOpen && resumed && !covered
    // The news pause as it is at this show (a safe start's pause may have been lifted since).
    LaunchedEffect(visible) { if (visible) repo.pageShown(app.newsPausedNow()) }
    // The pause lifted while the page stays shown (the pictures come back then): the feeds once too, by the same
    // page-show rule. Declared after the show's effect and reading the flow's value, so a pause the show lifted
    // itself is seen as already lifted (no second ask).
    val newsPaused by app.picturesPaused.collectAsState()
    val pauseLift = remember { NewsPauseLift() }
    LaunchedEffect(visible, newsPaused) {
        if (pauseLift.update(visible, app.picturesPaused.value)) repo.pageShown(app.newsPausedNow())
    }
    val lastOpen = remember { LastOpen() }
    NewsPage(
        state = state,
        topic = settings.newsTopic,
        sources = settings.newsSources,
        onTopic = onTopic,
        onOpen = { item: NewsItem ->
            val now = SystemClock.uptimeMillis()
            if (now - lastOpen.atMs >= OPEN_GUARD_MS || lastOpen.atMs == 0L) {
                lastOpen.atMs = now
                if (openNewsLink(context, item.link)) onArticleOpened() else say("no browser")
            }
        },
        onRefresh = { repo.refresh() },
        bottomInset = bottomInset(),
        modifier = Modifier.graphicsLayer { translationX = -(1f - news.motion.shown) * size.width },
        covered = covered,
        hideAds = settings.newsHideAds,
    )
}

/** When a row was last opened (uptime ms); not state, nothing redraws from it. */
private class LastOpen {
    var atMs = 0L
}

/**
 * `:news`: opens the page over page 1 (the pager goes there first, so Back and Home land on page 1), or says
 * `news page is off`.
 */
@Composable
fun rememberOpenNews(control: NewsControl, pager: PagerState, say: (String) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val latestSay by rememberUpdatedState(say)
    return remember(control, pager, scope) {
        { if (control.openFromPrompt(latestSay)) scope.launch { pager.scrollToPage(0) } }
    }
}

/** Opens a news link in the browser: only an `http`/`https` address ([safeNewsUrl]); false when none takes it. */
private fun openNewsLink(context: Context, link: String): Boolean {
    val url = safeNewsUrl(link) ?: return false
    return runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { Log.w("NewsLayer", "no app for a news link", it) }.isSuccess
}
