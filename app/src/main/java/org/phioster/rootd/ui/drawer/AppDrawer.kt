package org.phioster.rootd.ui.drawer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import org.phioster.rootd.RootdApp
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.MAX_DOCK
import org.phioster.rootd.core.rankApps
import org.phioster.rootd.ui.theme.Term

private val PullToClose = 64.dp

@Composable
fun AppDrawer(
    apps: List<AppEntry>,
    hidden: Set<String>,
    showIcons: Boolean,
    dock: List<String>,
    onLaunch: (AppEntry) -> Unit,
    onInfo: (AppEntry) -> Unit,
    onUninstall: (AppEntry) -> Unit,
    onToggleDock: (AppEntry) -> Unit,
    onToggleHidden: (AppEntry) -> Unit,
    onClose: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var expandedKey by remember { mutableStateOf<String?>(null) }
    val ranked = remember(query, apps, hidden) { rankApps(query, apps, hidden) }
    val listState = rememberLazyListState()
    val latestClose by rememberUpdatedState(onClose)
    val pullPx = with(LocalDensity.current) { PullToClose.toPx() }

    BackHandler { onClose() }
    LaunchedEffect(query) { if (ranked.isNotEmpty()) listState.scrollToItem(0) }

    // Pulling down while the list is already at its top closes the drawer.
    val pullToClose = remember(pullPx) {
        object : NestedScrollConnection {
            var pulled = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    pulled += available.y
                    if (pulled > pullPx) {
                        pulled = 0f
                        latestClose()
                    }
                } else if (consumed.y != 0f) {
                    pulled = 0f
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                pulled = 0f
                return Velocity.Zero
            }
        }
    }

    fun launch(app: AppEntry) {
        onLaunch(app)
        onClose()
    }

    Box(
        Modifier
            .fillMaxSize()
            // Opaque enough that nothing of the home screen is readable behind; the wallpaper may still tint.
            .background(Term.Background.copy(alpha = 0.96f))
            // Swallows touches so nothing underneath the drawer reacts to them.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .systemBarsPadding()
            .imePadding()
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .pointerInput(pullPx) {
                        var dragged = 0f
                        detectVerticalDragGestures(
                            onDragStart = { dragged = 0f },
                            onVerticalDrag = { change, dy ->
                                dragged += dy
                                if (dragged > pullPx) {
                                    dragged = Float.NEGATIVE_INFINITY
                                    latestClose()
                                }
                                change.consume()
                            },
                        )
                    }
                    .padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("> ", color = Term.Ink, style = MaterialTheme.typography.bodyLarge)
                val ink = Term.Ink
                val cursor = remember(ink) { TrailingCursor(ink) }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it; expandedKey = null },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Term.Ink),
                    cursorBrush = SolidColor(Color.Transparent),
                    visualTransformation = cursor,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { ranked.firstOrNull()?.let { launch(it) } }),
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Term.InkFaint))
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().nestedScroll(pullToClose),
            ) {
                items(ranked, key = { it.key }) { app ->
                    val inDock = app.key in dock
                    AppRow(
                        app = app,
                        showIcons = showIcons,
                        expanded = expandedKey == app.key,
                        inDock = inDock,
                        dockFull = !inDock && dock.size >= MAX_DOCK,
                        isHidden = app.key in hidden,
                        onTap = { launch(app) },
                        onLongPress = { expandedKey = if (expandedKey == app.key) null else app.key },
                        onInfo = { expandedKey = null; onInfo(app) },
                        onUninstall = { expandedKey = null; onUninstall(app) },
                        onToggleDock = { onToggleDock(app) },
                        onToggleHidden = { onToggleHidden(app) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(
    app: AppEntry,
    showIcons: Boolean,
    expanded: Boolean,
    inDock: Boolean,
    dockFull: Boolean,
    isHidden: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onInfo: () -> Unit,
    onUninstall: () -> Unit,
    onToggleDock: () -> Unit,
    onToggleHidden: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onTap, onLongClick = onLongPress)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showIcons) {
                AppIcon(app)
                Spacer(Modifier.width(12.dp))
            }
            Text(
                "> ${app.displayName}",
                color = if (isHidden) Term.InkDim else Term.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (expanded) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ActionText("info", onClick = onInfo)
                ActionText("uninstall", onClick = onUninstall)
                ActionText(if (inDock) "from dock" else "to dock", enabled = !dockFull, onClick = onToggleDock)
                ActionText(if (isHidden) "show" else "hide", onClick = onToggleHidden)
            }
        }
    }
}

@Composable
private fun ActionText(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        "[$label]",
        color = if (enabled) Term.Ink else Term.InkFaint,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 1,
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick).padding(vertical = 8.dp, horizontal = 2.dp),
    )
}

@Composable
private fun AppIcon(app: AppEntry) {
    val iconCache = (LocalContext.current.applicationContext as RootdApp).iconCache
    val icon by produceState(initialValue = iconCache.peek(app), app.key) {
        if (value == null) value = iconCache.icon(app)
    }
    Box(Modifier.size(28.dp)) {
        icon?.let {
            Image(it, contentDescription = null, modifier = Modifier.size(28.dp), filterQuality = FilterQuality.Medium)
        }
    }
}

/** Draws the terminal cursor `_` after the query; the real cursor is transparent. */
private class TrailingCursor(private val color: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val shown = buildAnnotatedString {
            append(text)
            withStyle(SpanStyle(color = color)) { append("_") }
        }
        val length = text.length
        return TransformedText(shown, object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = offset
            override fun transformedToOriginal(offset: Int): Int = offset.coerceAtMost(length)
        })
    }
}
