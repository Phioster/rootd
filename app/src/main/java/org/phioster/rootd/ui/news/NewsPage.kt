package org.phioster.rootd.ui.news

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import java.util.TimeZone
import kotlinx.coroutines.delay
import org.phioster.rootd.core.NewsItem
import org.phioster.rootd.core.NewsSource
import org.phioster.rootd.core.newsAge
import org.phioster.rootd.core.newsListModel
import org.phioster.rootd.core.NewsRowKind
import org.phioster.rootd.core.pictureRowKind
import org.phioster.rootd.core.newsSelectedTopic
import org.phioster.rootd.core.newsTopics
import org.phioster.rootd.RootdApp
import org.phioster.rootd.data.NewsState
import org.phioster.rootd.ui.theme.Term

/** A downward pull at the top of the list past this refreshes, once per gesture. */
private val PullDistance = 72.dp
private const val AGE_TICK_MS = 60_000L
private const val PAUSE_RECHECK_MS = 2_000L

/**
 * The news page (spec 7.15, variant B): `> news` with the state on the right (a tap refreshes), the topic row
 * (wraps, never scrolls sideways), and the list, newest first, whose bounds end [bottomInset] above the page's
 * bottom (the prompt stays there, nothing is drawn behind it). A pull down at the top of the list refreshes. Rows get their pictures through
 * [NewsPictures]: only while RootD is in front and there was no safe start in this process, only for rows in
 * view (and up to 3 below); leaving the page drops the decoded pictures.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewsPage(
    state: NewsState,
    topic: String,
    sources: List<NewsSource>,
    onTopic: (String) -> Unit,
    onOpen: (NewsItem) -> Unit,
    onRefresh: () -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
    covered: Boolean = false,
    /** `hide ads`: items marked as advertising in their title are left out of the rows (and of the hero). */
    hideAds: Boolean = true,
) {
    // The ages and the 3-day cut follow the clock while the page is composed.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state) {
        now = System.currentTimeMillis()
        while (true) {
            delay(AGE_TICK_MS)
            now = System.currentTimeMillis()
        }
    }
    val model = remember(state, topic, sources, now, hideAds) {
        newsListModel(
            state.items, state.fetchedMs, state.loading, state.offline, state.loaded, topic, sources, now,
            TimeZone.getDefault().getOffset(state.fetchedMs.coerceAtLeast(0L)).toLong(),
            hideAds,
        )
    }
    val topics = remember(sources) { newsTopics(sources) }
    val selected = newsSelectedTopic(topic, sources)
    val listState = rememberLazyListState()
    val app = LocalContext.current.applicationContext as RootdApp
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val paused by app.picturesPaused.collectAsState()
    val shown = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && !covered
    val allowed = rememberUpdatedState(shown && !paused)
    val pictures = remember(app, listState) { NewsPictures(app, listState, allowed) }
    // A visit starts each time the page becomes shown (and on a pull): rows that are not final are tried again.
    LaunchedEffect(shown) { if (shown) pictures.newVisit() }
    // After a safe start without paused widgets the pictures come back once the run passed the crash window.
    // Checked again every few seconds while shown: the owner may remove the last paused widget meanwhile.
    LaunchedEffect(paused, shown) {
        if (!paused || !shown) return@LaunchedEffect
        while (true) {
            val left = app.picturePauseRemainingMs()
            if (left == 0L) break
            delay(left ?: PAUSE_RECHECK_MS)
        }
        app.liftPicturePauseIfDue()
    }
    DisposableEffect(pictures) { onDispose { pictures.trim() } }
    val sourceById = remember(sources) { sources.associateBy { it.id } }
    val density = LocalDensity.current
    val heroW = with(density) { (LocalConfiguration.current.screenWidthDp.dp - 32.dp).roundToPx() }.coerceAtLeast(1)
    val heroH = with(density) { NewsHeroHeight.roundToPx() }
    val thumbPx = with(density) { NewsThumbSize.roundToPx() }
    val heroSize = remember(heroW, heroH) { SlotSize(heroW, heroH, hero = true) }
    val thumbSize = remember(thumbPx) { SlotSize(thumbPx, thumbPx, hero = false) }
    // With stable keys the list keeps its first visible row in place when rows come in above it, also at the very
    // top. So: a list at its very top before new rows stays at the top (the newest headline shows); a scrolled
    // one keeps its place; a new topic starts at its top. Checked after the composition, before the list measures
    // the new rows; the first composition (back from the browser) keeps the place.
    val seen = remember { SeenList(model.keys.firstOrNull(), selected) }
    val firstKey = model.keys.firstOrNull()
    SideEffect {
        val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        if (selected != seen.topic || (firstKey != seen.firstKey && atTop)) listState.requestScrollToItem(0)
        seen.topic = selected
        seen.firstKey = firstKey
    }
    val pullPx = with(LocalDensity.current) { PullDistance.toPx() }
    val refresh by rememberUpdatedState {
        pictures.newVisit()
        onRefresh()
    }
    val pull = remember(pullPx) { PullToRefresh(pullPx) { refresh() } }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("> news", color = Term.Ink, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Box(
                Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).newsTap { refresh() }.padding(horizontal = 4.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text(model.header, color = Term.InkDim, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (t in topics) TopicChip(t, t == selected) { onTopic(t) }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            state = listState,
            // The list's own bounds end above the bottom column (and above the keyboard, as the column does), so
            // no row is ever drawn behind the prompt; clipped there, also while a pull moves the content down.
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .imePadding()
                .padding(bottom = bottomInset)
                .clipToBounds()
                .nestedScroll(pull)
                .graphicsLayer { translationY = pull.pull / 2f },
            contentPadding = PaddingValues(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val empty = model.empty
            if (empty != null) {
                item(key = "empty") {
                    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                        Text(empty.line, color = Term.InkDim, style = MaterialTheme.typography.bodyMedium)
                        empty.hint?.let { Text(it, color = Term.InkFaint, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            itemsIndexed(model.items, key = { i, _ -> model.keys[i] }) { i, item ->
                val key = model.keys[i]
                val source = sourceById[item.sourceId]
                val logo = state.logos[item.sourceId]
                // After a safe start: text rows only, exactly the page without pictures, until `[load widgets]`.
                val row = if (paused) null else pictures.row(key, item, source, logo, now)
                val slot = row?.slot
                val index by rememberUpdatedState(i)
                val kind = pictureRowKind(i, slot?.kind)
                val slotSize = if (kind == NewsRowKind.HERO) heroSize else thumbSize
                if (row != null) {
                    // The handed-on bitmap is held only while the row is composed.
                    DisposableEffect(row) { onDispose { row.held = null } }
                    // Run when the row is composed, at each visit, and for the slot's size (a row moved to the top
                    // loads its picture at the hero's size); what is there to do is decided by the visits.
                    LaunchedEffect(row, slotSize.hero, pictures.visit) {
                        pictures.work(row, key, item, source, logo, { index }) { k ->
                            if (pictureRowKind(index, k) == NewsRowKind.HERO) heroSize else thumbSize
                        }
                    }
                }
                NewsRow(
                    item = item,
                    age = newsAge(item.publishedMs, now),
                    kind = kind,
                    onOpen = { onOpen(item) },
                    image = {
                        if (row != null && slot != null) NewsPicture(pictures, row, slot, slotSize)
                    },
                )
            }
        }
    }
}

/** What the list last showed: its first row's key and the topic; not state, nothing redraws from it. */
private class SeenList(var firstKey: String?, var topic: String)

/** One topic: `[name]`, only the chosen one outlined in the accent; at least 48 dp to touch, the panel inside. */
@Composable
private fun TopicChip(topic: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).newsTap(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .then(if (selected) Modifier.border(1.dp, Term.Ink, RectangleShape) else Modifier)
                .background(Term.Panel, RectangleShape)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                "[$topic]",
                color = if (selected) Term.Ink else Term.InkDim,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
            )
        }
    }
}

/**
 * Pull to refresh without a container: the part of a drag down that the list does not use at its top is
 * collected in [pull]; past [thresholdPx] [onRefresh] runs once, and the drag's end (its fling) resets both.
 * Pulling back up first gives back the collected way before the list scrolls.
 */
private class PullToRefresh(private val thresholdPx: Float, private val onRefresh: () -> Unit) : NestedScrollConnection {
    var pull by mutableFloatStateOf(0f)
        private set
    private var fired = false

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y >= 0f || pull <= 0f) return Offset.Zero
        val used = available.y.coerceAtLeast(-pull)
        pull += used
        return Offset(0f, used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
        // Capped at the threshold: past it nothing more happens, and the list moves no further.
        pull = (pull + available.y).coerceAtMost(thresholdPx)
        if (!fired && pull >= thresholdPx) {
            fired = true
            onRefresh()
        }
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        pull = 0f
        fired = false
        return Velocity.Zero
    }
}
