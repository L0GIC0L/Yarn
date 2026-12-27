package com.l0gic0l.materialaudiobook.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first

/** True where there is height to spare for a large title: not on a phone held sideways. */
@Composable
internal fun roomForLargeTitle(): Boolean = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } >= 600.dp

/**
 * A screen with a back arrow, unless [onBack] is null, and a large title that shrinks into the bar as the page
 * scrolls, or while [typing] needs the room; [actions] sit at the end of the bar and [tabs] below it. A [bottomBar] and a [floating] button
 * stay where they are while the page scrolls. A [clear] page has no ground of its own, and shows what lies behind it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageScaffold(
    title: String,
    onBack: (() -> Unit)?,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    tabs: (@Composable () -> Unit)? = null,
    messages: SnackbarHostState? = null,
    typing: Boolean = false,
    bottomBar: (@Composable () -> Unit)? = null,
    floating: @Composable () -> Unit = {},
    clear: Boolean = false,
    content: @Composable (Modifier) -> Unit,
) {
    val large = roomForLargeTitle()
    val behaviour = if (large) TopAppBarDefaults.exitUntilCollapsedScrollBehavior() else TopAppBarDefaults.pinnedScrollBehavior()
    val shrink = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(typing) {
        if (!typing || !large) return@LaunchedEffect
        val bar = behaviour.state
        // The bar knows how far it can shrink once it has been measured.
        val least = snapshotFlow { bar.heightOffsetLimit }.first { it > -Float.MAX_VALUE }
        animate(bar.heightOffset, least, animationSpec = shrink) { offset, _ -> bar.heightOffset = offset }
    }
    val back: @Composable () -> Unit = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
    Scaffold(
        modifier = Modifier.nestedScroll(behaviour.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { if (messages != null) SnackbarHost(messages) },
        bottomBar = { bottomBar?.invoke() },
        floatingActionButton = floating,
        containerColor = if (clear) Color.Transparent else MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            // Nothing marks where the bar ends, as it would beside the rail of a wide screen, or a second page.
            val none = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent)
            Column(if (clear) Modifier else Modifier.background(MaterialTheme.colorScheme.background)) {
            if (typing && tabs != null) {
                // The keyboard leaves little room, and what is typed is worth more than the title.
                Spacer(Modifier.windowInsetsPadding(appBarInsets))
            } else if (large) {
                MediumFlexibleTopAppBar(
                    title = { Text(title, fontWeight = FontWeight.Bold) },
                    subtitle = subtitle?.let { { Text(it) } },
                    navigationIcon = back,
                    actions = actions,
                    windowInsets = appBarInsets,
                    colors = none,
                    scrollBehavior = behaviour,
                )
            } else {
                TopAppBar(title = { Text(title, fontWeight = FontWeight.Bold) }, navigationIcon = back, actions = actions, windowInsets = appBarInsets, colors = none, scrollBehavior = behaviour)
            }
            tabs?.invoke()
            }
        },
    ) { padding -> content(if (bottomBar == null) Modifier.pagePadding(padding) else Modifier.padding(padding).consumeWindowInsets(padding)) }
}

/** The tabs of a page. The open one has the main colour and the others step back; more than three scroll sideways, without their [icons]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageTabs(names: List<String>, selected: Int, icons: List<ImageVector?> = emptyList(), onSelect: (Int) -> Unit) {
    val many = names.size > 3
    val tabs: @Composable () -> Unit = {
        names.forEachIndexed { i, name ->
            Tab(
                selected = selected == i,
                onClick = { onSelect(i) },
                text = { Text(name, maxLines = 1) },
                icon = icons.getOrNull(i)?.takeIf { !many }?.let { { Icon(it, contentDescription = null) } },
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (many) PrimaryScrollableTabRow(selectedTabIndex = selected, edgePadding = 8.dp, containerColor = Color.Transparent, divider = {}, tabs = tabs) else PrimaryTabRow(selectedTabIndex = selected, containerColor = Color.Transparent, divider = {}, tabs = tabs)
}

/** The scrolling column a tool's cards sit in; centred and width-limited on big screens. */
@Composable
internal fun PageColumn(modifier: Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).windowInsetsPadding(bottomInsets), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) { content() }
    }
}

/** The same in two columns, where there is room for them. */
@Composable
internal fun PageColumns(modifier: Modifier, first: @Composable () -> Unit, second: @Composable () -> Unit) = BoxWithConstraints(modifier) {
    if (maxWidth < 700.dp) PageColumn(Modifier) { first(); second() }
    else Row(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).windowInsetsPadding(bottomInsets).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) { first() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) { second() }
    }
}

/** Whether Android's keyboard is up. */
@OptIn(ExperimentalLayoutApi::class)
val keyboardUp: Boolean @Composable get() = WindowInsets.isImeVisible
