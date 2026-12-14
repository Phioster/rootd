package org.phioster.rootd.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.rankApps
import org.phioster.rootd.data.IconCache
import org.phioster.rootd.ui.drawer.AppSearchGrid
import org.phioster.rootd.ui.theme.Term

/**
 * `[+ app]` from the home menu: the drawer's grid and search over the whole screen. A tap calls [onPick]
 * (the caller adds the app to the grid and closes this); Back closes it.
 */
@Composable
fun AppPicker(
    apps: List<AppEntry>,
    hidden: Set<String>,
    tintIcons: Boolean,
    icons: IconCache,
    onPick: (AppEntry) -> Unit,
    onClose: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val ranked = remember(query, apps, hidden) { rankApps(query, apps, hidden) }
    val gridState = rememberLazyGridState()
    val keyboard by rememberUpdatedState(LocalSoftwareKeyboardController.current)

    BackHandler { onClose() }
    LaunchedEffect(query) { if (ranked.isNotEmpty()) gridState.scrollToItem(0) }
    DisposableEffect(Unit) { onDispose { keyboard?.hide() } }

    Box(
        Modifier
            .fillMaxSize()
            // Swallows touches so nothing on the home screen underneath reacts to them.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .background(Term.Background.copy(alpha = 0.96f))
            .systemBarsPadding()
            .imePadding()
    ) {
        AppSearchGrid(
            ranked = ranked,
            gridState = gridState,
            showIcons = true,
            tintIcons = tintIcons,
            icons = icons,
            hidden = hidden,
            query = query,
            focused = focused,
            onQueryChange = { query = it },
            onFocusChange = { focused = it },
            onTap = onPick,
            onLongPress = null,
            onGo = { ranked.firstOrNull()?.let(onPick) },
        )
    }
}
