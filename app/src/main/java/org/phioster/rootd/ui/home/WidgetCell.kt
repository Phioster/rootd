package org.phioster.rootd.ui.home

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHostView
import android.content.Context
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.SizeF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.phioster.rootd.core.WidgetDrag
import org.phioster.rootd.core.WidgetItem
import org.phioster.rootd.core.WidgetTouchGate
import org.phioster.rootd.core.awaitingRestore
import org.phioster.rootd.core.restoreFallbackLabel
import org.phioster.rootd.core.spanDp
import org.phioster.rootd.core.widgetDragStep
import org.phioster.rootd.data.RootdWidgetHostView
import org.phioster.rootd.data.WidgetHost
import org.phioster.rootd.ui.theme.Term

private const val TAG = "WidgetCell"

/**
 * The widget views of the home screen, one [WidgetFrame] per widget id, kept across recompositions and
 * across the places one widget is drawn (its cell, the edit mode's drag overlay): never two views for one id.
 * A frame goes when its id leaves the layout ([retain]); a failed one is made anew when a provider changes.
 */
@Stable
class WidgetViews internal constructor(private val host: WidgetHost) {
    val gate = WidgetTouchGate()
    private val frames = HashMap<Int, WidgetFrame>()

    /** Bumped when frames were dropped to be made anew. */
    internal var revision by mutableIntStateOf(0)
        private set

    internal fun frame(context: Context, widgetId: Int): WidgetFrame = frames.getOrPut(widgetId) {
        WidgetFrame(context, gate) { w, h -> host.reportSize(widgetId, w, h) }
            .also { it.attach(host.createView(context, widgetId)) }
    }

    internal fun retain(ids: Set<Int>) {
        val gone = frames.keys.filter { it !in ids }
        for (id in gone) frames.remove(id)?.dispose()
    }

    /** A provider changed: cells that show `widget unavailable` try again. */
    internal fun retryFailed() {
        val failed = frames.filterValues { it.broken }.keys
        if (failed.isEmpty()) return
        for (id in failed) frames.remove(id)?.dispose()
        revision++
    }

    internal fun clear() {
        frames.values.forEach { it.dispose() }
        frames.clear()
    }
}

@Composable
fun rememberWidgetViews(host: WidgetHost): WidgetViews {
    val views = remember(host) { WidgetViews(host) }
    LaunchedEffect(views) { host.providerChanges.collect { views.retryFailed() } }
    DisposableEffect(views) { onDispose { views.clear() } }
    return views
}

/**
 * One widget in its cell (the span less the inset, as laid out by [GridItemBody]): the provider's own view,
 * with its size told to the provider in dp whenever it changes. In normal mode the widget gets its touches;
 * a long press on it calls [onLongPress] (the edit mode), a drag it does not claim goes to the home screen
 * (see [WidgetFrame]). In the edit mode ([editMode]) it gets no touch at all. A widget whose provider is
 * gone or that throws shows `widget unavailable` with `remove` ([onRemove]) instead. A [paused] widget (safe
 * start after a crash) gets no view at all, not even a frame: `widget paused` with `remove`, until the
 * owner loads the widgets again. A `tap to restore` cell ([awaitingRestore], decided before anything asks the
 * widget service about its id) shows that box with [restoreLabel] under it: a tap runs [onRestore].
 */
@Composable
fun WidgetCell(
    item: WidgetItem,
    views: WidgetViews,
    metrics: GridMetrics,
    editMode: Boolean,
    paused: Boolean,
    onLongPress: () -> Unit,
    onRemove: () -> Unit,
    hiddenFromAccessibility: Boolean = false,
    restoreLabel: String = "",
    onRestore: () -> Unit = {},
) {
    // First: a placeholder's negative id never reaches the widget service (no frame, no view, no size).
    if (item.awaitingRestore) {
        RestorePlaceholder(restoreLabel, onRestore, onRemove)
        return
    }
    if (paused) {
        WidgetPlaceholder("widget paused", onRemove)
        return
    }
    val context = LocalContext.current
    val frame = remember(item.widgetId, views.revision) { views.frame(context, item.widgetId) }
    if (frame.broken) {
        WidgetPlaceholder("widget unavailable", onRemove)
        return
    }
    val density = LocalDensity.current.density
    val insetDp = metrics.insetPx / density
    val widthDp = spanDp(item.spanX, metrics.cellWidthPx / density, insetDp)
    val heightDp = spanDp(item.spanY, metrics.cellHeightPx(item.page) / density, insetDp)
    val latestLongPress by rememberUpdatedState(onLongPress)
    key(frame) {
        AndroidView(
            factory = { frame.takeFromParent() },
            modifier = Modifier.fillMaxSize(),
            update = { f ->
                f.editMode = editMode
                f.onLongPress = { latestLongPress() }
                f.reportSize(widthDp, heightDp)
                // Covered by the news page: TalkBack must not find the widget's views behind it.
                f.importantForAccessibility = if (hiddenFromAccessibility) {
                    View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                } else {
                    View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                }
            },
        )
    }
}

/**
 * A widget that is not shown: a filled panel with [label] (`widget unavailable`, `widget paused`) and
 * `remove` (one tap, also outside the edit mode).
 */
@Composable
private fun WidgetPlaceholder(label: String, onRemove: () -> Unit) {
    PlaceholderPanel {
        Text(
            label,
            color = Term.InkDim,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        RemoveBox(onRemove)
    }
}

/**
 * A widget waiting to be restored: the panel of `widget unavailable` with a bordered `tap to restore` box
 * (at least 48 dp high, [onRestore]), the widget's [name] small and dim under it, then `remove`. Only the two
 * boxes take taps: a long press on the free panel still reaches the home grid (edit mode).
 */
@Composable
private fun RestorePlaceholder(name: String, onRestore: () -> Unit, onRemove: () -> Unit) {
    PlaceholderPanel {
        Box(
            Modifier
                .heightIn(min = 48.dp)
                .border(1.dp, Term.Ink, RectangleShape)
                .clickable(onClick = onRestore)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("tap to restore", color = Term.Ink, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        if (name.isNotEmpty()) {
            Text(
                name,
                color = Term.InkDim,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        RemoveBox(onRemove)
    }
}

@Composable
private fun PlaceholderPanel(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .border(1.dp, Term.InkFaint, RectangleShape)
            .background(Term.Panel.copy(alpha = Term.TileAlpha), RectangleShape)
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        content()
    }
}

/** `remove` (one tap, also outside the edit mode). */
@Composable
private fun RemoveBox(onRemove: () -> Unit) {
    Box(
        Modifier
            .border(1.dp, Term.Ink, RectangleShape)
            .clickable(onClick = onRemove)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text("remove", color = Term.Ink, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/**
 * The name a `tap to restore` cell shows for [provider]: the provider's own label, looked up off the main
 * thread ([WidgetHost.providerLabel]); until then, and when there is none, the package's last segment.
 */
@Composable
internal fun rememberProviderLabel(host: WidgetHost, provider: String): String {
    val label by produceState(restoreFallbackLabel(provider), host, provider) {
        value = restoreFallbackLabel(provider)
        withContext(Dispatchers.IO) { host.providerLabel(provider) }?.let { value = it }
    }
    return label
}

/**
 * Holds one widget's [AppWidgetHostView] and stands between it and the touches and frames Compose gives it.
 *
 * Touch, normal mode: every gesture that goes down here is taken (so Compose keeps sending it) and passed
 * to the widget, while this frame watches it in [dispatchTouchEvent] (not only in onInterceptTouchEvent,
 * which Android skips once a child disallowed intercepting and while no child holds the touch):
 * - held still for the long-press timeout: the widget's touch is cancelled and [onLongPress] runs (only for
 *   the gesture the home detector follows, never for a second finger: [WidgetTouchGate.mayLongPress]);
 * - moved past the touch slop: no long press; a child that claimed the gesture (requestDisallowIntercept-
 *   TouchEvent, a list scrolling) keeps it; otherwise, past twice the slop and one more move for the
 *   child, the widget's touch is cancelled and the gesture handed to the home screen through
 *   [WidgetTouchGate.release] (see [widgetDragStep]).
 * Edit mode: nothing reaches the widget, and the down is not taken, so Compose's edit gestures own it.
 *
 * Failures: measuring, laying out, drawing or touching the widget that throws marks the frame [broken]
 * (the cell then shows `widget unavailable`); so does the widget's own error view, until a good update.
 */
@SuppressLint("ViewConstructor")
internal class WidgetFrame(
    context: Context,
    private val gate: WidgetTouchGate,
    /** Tells the provider the shown size in dp ([WidgetHost.reportSize]); true when the service took it. */
    private val report: (widthDp: Float, heightDp: Float) -> Boolean,
) : FrameLayout(context) {
    var broken by mutableStateOf(false)
        private set

    var onLongPress: () -> Unit = {}

    var editMode = false
        set(value) {
            if (value && !field && (phase == Phase.Watching || phase == Phase.ChildOwns)) takeAway(release = false)
            field = value
        }

    private var hostView: AppWidgetHostView? = null

    /** Threw while measured, laid out, drawn or touched: stays unavailable until a provider change retries it. */
    private var crashed = false
    private val main = Handler(Looper.getMainLooper())
    private var sizeDp: SizeF? = null

    private enum class Phase { Idle, Watching, ChildOwns, TakenAway }

    private var phase = Phase.Idle
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    /** The down's event time: this gesture's identity in the [WidgetTouchGate]. */
    private var downAt = 0L
    /** The first finger; a second one is passed on but never watched. */
    private var pointerId = 0
    private var childClaimed = false
    private var graced = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val longPressMs = ViewConfiguration.getLongPressTimeout().toLong()
    private val longPress = Runnable {
        if (phase == Phase.Watching && !editMode && !crashed && gate.mayLongPress(downAt)) {
            takeAway(release = false)
            onLongPress()
        }
    }

    fun attach(view: AppWidgetHostView?) {
        if (view == null) {
            broken = true
            return
        }
        hostView = view
        (view.parent as? ViewGroup)?.removeView(view)
        addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        if (view is RootdWidgetHostView) {
            view.onFailedChange = { failed -> broken = failed || crashed }
            if (view.failed) broken = true
        }
    }

    /** Off whatever holds it now (the cell or the drag overlay), for the one about to show it. */
    fun takeFromParent(): WidgetFrame {
        (parent as? ViewGroup)?.removeView(this)
        return this
    }

    /**
     * Tells the provider the size it is shown at, in dp (the whole inset box: the host view has no padding);
     * only when it changed and is known. Remembered only once the service took it, so a failed report is
     * tried again on the next size pass.
     */
    fun reportSize(widthDp: Float, heightDp: Float) {
        if (widthDp <= 0f || heightDp <= 0f) return
        val size = SizeF(widthDp, heightDp)
        if (size == sizeDp || hostView == null) return
        if (report(widthDp, heightDp)) sizeDp = size
    }

    fun dispose() {
        removeCallbacks(longPress)
        main.removeCallbacksAndMessages(null)
        (hostView as? RootdWidgetHostView)?.onFailedChange = null
        hostView = null
        removeAllViews()
        (parent as? ViewGroup)?.removeView(this)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            endGesture()
            // Edit mode or nothing to show: not taken, the widget sees nothing, Compose's gestures decide.
            if (editMode || broken || crashed) return false
            phase = Phase.Watching
            downX = ev.x
            downY = ev.y
            downTime = ev.downTime
            downAt = ev.eventTime
            pointerId = ev.getPointerId(0)
            gate.widgetDown(downAt)
            postDelayed(longPress, longPressMs)
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            // A second finger: never a long press.
            removeCallbacks(longPress)
        } else if (action == MotionEvent.ACTION_MOVE && phase == Phase.Watching) {
            val i = ev.findPointerIndex(pointerId)
            val distance = if (i < 0) 0f else hypot(ev.getX(i) - downX, ev.getY(i) - downY)
            when (widgetDragStep(distance, slop, childClaimed, graced)) {
                WidgetDrag.Wait -> if (distance > slop) removeCallbacks(longPress)
                WidgetDrag.ChildOwns -> {
                    removeCallbacks(longPress)
                    phase = Phase.ChildOwns
                }
                WidgetDrag.Grace -> {
                    removeCallbacks(longPress)
                    graced = true
                }
                WidgetDrag.Release -> takeAway(release = true)
            }
        }
        val handled = when (phase) {
            Phase.Idle -> false
            Phase.TakenAway -> true
            Phase.Watching, Phase.ChildOwns -> try {
                super.dispatchTouchEvent(ev)
            } catch (e: Exception) {
                fail("touch", e)
                true
            }
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) endGesture()
        return handled
    }

    /** Takes every touch it is given while a gesture is watched, so Compose keeps sending the rest of it. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = phase != Phase.Idle

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept && phase == Phase.Watching) childClaimed = true
        // Up to Compose too: from now on it sends the moves to this view before its own gestures see them.
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    /** The widget loses the gesture (a cancel, so a pressed button does not click); with [release] the home screen gets it. */
    private fun takeAway(release: Boolean) {
        removeCallbacks(longPress)
        phase = Phase.TakenAway
        if (release) gate.release(downAt)
        val cancel = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, downX, downY, 0)
        try {
            super.dispatchTouchEvent(cancel)
        } catch (e: Exception) {
            fail("touch", e)
        } finally {
            cancel.recycle()
        }
    }

    private fun endGesture() {
        removeCallbacks(longPress)
        phase = Phase.Idle
        childClaimed = false
        graced = false
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPress)
        super.onDetachedFromWindow()
    }

    /**
     * A view inside the widget redrew itself: Android would re-record only that child's display list,
     * without passing through [dispatchDraw] and its guard. Re-recording this frame makes every redraw go
     * through the guard (cheap: the children's display lists are reused).
     */
    override fun onDescendantInvalidated(child: View, target: View) {
        super.onDescendantInvalidated(child, target)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (!crashed) {
            try {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
                return
            } catch (e: Exception) {
                fail("measure", e)
            }
        }
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        if (crashed) return
        try {
            super.onLayout(changed, left, top, right, bottom)
        } catch (e: Exception) {
            fail("lay out", e)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (crashed) return
        val save = canvas.save()
        try {
            super.dispatchDraw(canvas)
        } catch (e: Exception) {
            fail("draw", e)
        } finally {
            canvas.restoreToCount(save)
        }
    }

    /**
     * Stops measuring, laying out and drawing the widget at once; the cell switches to `widget unavailable`
     * a moment later (the state change is posted, never made inside Compose's own measure or draw).
     */
    private fun fail(what: String, e: Exception) {
        Log.w(TAG, "widget ${hostView?.appWidgetId} failed to $what", e)
        crashed = true
        main.post { broken = true }
    }
}
