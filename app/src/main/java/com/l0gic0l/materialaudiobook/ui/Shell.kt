package com.l0gic0l.materialaudiobook.ui

import com.l0gic0l.materialaudiobook.ui.effects.PageBackdrop
import androidx.compose.material3.ShortNavigationBarDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigationevent.NavigationEvent
import com.l0gic0l.materialaudiobook.data.UiPrefs
import com.l0gic0l.materialaudiobook.ui.adaptive.Fold
import com.l0gic0l.materialaudiobook.ui.adaptive.LocalFold
import com.l0gic0l.materialaudiobook.ui.adaptive.LocalRoom
import com.l0gic0l.materialaudiobook.ui.adaptive.LocalScreenSettled
import com.l0gic0l.materialaudiobook.ui.adaptive.Room
import com.l0gic0l.materialaudiobook.ui.adaptive.currentFold
import com.l0gic0l.materialaudiobook.ui.adaptive.rememberFold
import com.l0gic0l.materialaudiobook.ui.adaptive.roomFor
import com.l0gic0l.materialaudiobook.ui.adaptive.splitAt
import com.l0gic0l.materialaudiobook.ui.book.BookScreen
import com.l0gic0l.materialaudiobook.ui.book.SaidScreen
import com.l0gic0l.materialaudiobook.ui.book.StoryScreen
import com.l0gic0l.materialaudiobook.ui.components.LocalReachesBottom
import com.l0gic0l.materialaudiobook.ui.components.keyboardUp
import com.l0gic0l.materialaudiobook.ui.discover.DiscoverScreen
import com.l0gic0l.materialaudiobook.ui.discover.SourceScreen
import com.l0gic0l.materialaudiobook.ui.library.AddSheet
import com.l0gic0l.materialaudiobook.ui.library.LibraryScreen
import com.l0gic0l.materialaudiobook.ui.library.PartsSheet
import com.l0gic0l.materialaudiobook.ui.listen.ListenScreen
import com.l0gic0l.materialaudiobook.ui.listen.StatsScreen
import com.l0gic0l.materialaudiobook.ui.motion.AnimationSpeed
import com.l0gic0l.materialaudiobook.ui.motion.BackGestureState
import com.l0gic0l.materialaudiobook.ui.motion.ScreenMotion
import com.l0gic0l.materialaudiobook.ui.motion.notesTouch
import com.l0gic0l.materialaudiobook.ui.motion.predictiveBack
import com.l0gic0l.materialaudiobook.ui.motion.rememberBackGesture
import com.l0gic0l.materialaudiobook.ui.motion.rememberScreenMotion
import com.l0gic0l.materialaudiobook.ui.motion.roundedWhileMoving
import com.l0gic0l.materialaudiobook.ui.player.MiniPlayer
import com.l0gic0l.materialaudiobook.ui.player.PlayerScreen
import com.l0gic0l.materialaudiobook.ui.settings.SETTINGS_FIRST
import com.l0gic0l.materialaudiobook.ui.settings.SettingsPageScreen
import com.l0gic0l.materialaudiobook.ui.settings.SettingsScreen
import com.l0gic0l.materialaudiobook.ui.theme.AudiobookTheme
import com.l0gic0l.materialaudiobook.ui.theme.LocalDark

internal enum class Tab(val label: String, val icon: ImageVector, val chosen: ImageVector, val route: String) {
    LISTEN("Listen", Icons.Outlined.Headphones, Icons.Rounded.Headphones, "listen"),
    LIBRARY("Library", Icons.AutoMirrored.Outlined.LibraryBooks, Icons.AutoMirrored.Rounded.LibraryBooks, "library"),
    DISCOVER("Discover", Icons.Outlined.Explore, Icons.Rounded.Explore, "discover"),
    SETTINGS("Settings", Icons.Outlined.Settings, Icons.Rounded.Settings, "settings"),
}

/** What the app was opened for, by the notification, a shortcut, a shared address, or words [said] to an assistant. */
data class Opening(val player: Boolean = false, val play: Boolean = false, val link: String? = null, val said: String? = null, val book: String? = null, /** The story so far of [book], and not its page. */ val story: Boolean = false)

/** The whole app. [opening] is what it was opened for, until that has been done. */
@Composable
fun Shell(model: AppModel, opening: MutableState<Opening?>, fold: Fold = rememberFold()) {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    SideEffect { AnimationSpeed.user = shelf.prefs.motionSpeed.factor }
    LifecycleStartEffect(model) {
        (model.player.now.value.book ?: model.library.now.current.firstOrNull()?.id)?.let(model::catchUp)
        onStopOrDispose { }
    }
    AudiobookTheme(shelf.prefs) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            CompositionLocalProvider(LocalFold provides fold, LocalRoom provides roomFor(maxWidth, maxHeight, fold)) { Frame(model, shelf.prefs, opening) }
        }
    }
}

@Composable
private fun Frame(model: AppModel, prefs: UiPrefs, opening: MutableState<Opening?>) {
    val nav = rememberNavController()
    // Only the next start of the app begins at another page.
    val start = rememberSaveable { Tab.valueOf(prefs.start.name).route }
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    var tab by rememberSaveable { mutableStateOf(Tab.LISTEN) }
    Tab.entries.firstOrNull { it.route == route }?.let { if (it != tab) SideEffect { tab = it } }
    var player by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var link by rememberSaveable { mutableStateOf("") }
    var serving by rememberSaveable { mutableStateOf(false) }
    // The book that lies beside its list on a wide screen.
    var beside by rememberSaveable { mutableStateOf<String?>(null) }
    // The page of Settings that is open.
    var setting by rememberSaveable { mutableStateOf<String?>(null) }
    val messages = remember { SnackbarHostState() }
    val motion = rememberScreenMotion(prefs.transition)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val activity = LocalActivity.current

    val room = LocalRoom.current
    val pair = room == Room.PAIR || room == Room.BOOK
    fun open(id: String) { if (pair && (route == "library" || route == "discover" || route == "source/{id}")) beside = id else nav.navigate("book/$id") { launchSingleTop = true } }
    fun said(id: String) = nav.navigate("said/$id") { launchSingleTop = true }
    fun story(id: String) = nav.navigate("story/$id") { launchSingleTop = true }
    fun download(start: () -> Unit) {
        // Without the permission downloads run all the same, only unseen.
        if (Build.VERSION.SDK_INT >= 33 && activity?.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) runCatching { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
        start()
    }
    LaunchedEffect(opening.value) {
        val o = opening.value ?: return@LaunchedEffect
        opening.value = null
        if (o.play && !model.player.now.value.playing) model.player.toggle()
        if (o.player && (model.player.now.value.book != null || model.library.now.current.isNotEmpty())) player = true
        o.said?.let { words -> model.library.now.sought(words)?.let { model.play(it); player = true } }
        o.book?.takeIf { model.library.now.book(it) != null }?.let { player = false; nav.navigate(if (o.story) "story/$it" else "book/$it") { launchSingleTop = true } }
        o.link?.let { link = it; adding = true; player = false }
    }
    LaunchedEffect(Unit) {
        model.told.collect { n -> if (n.until > System.currentTimeMillis() && messages.showSnackbar(n.text, n.action, duration = if (n.action == null) SnackbarDuration.Short else SnackbarDuration.Long) == SnackbarResult.ActionPerformed) n.act() }
    }
    Bars()
    BackHandler(beside != null && !player) { beside = null }

    val wide = room == Room.RAIL || room == Room.PAIR || room == Room.BOOK
    fun go(t: Tab) { beside = null; if (t == tab) setting = null; nav.toTab(t.route, t == tab) }
    val book: @Composable (String, () -> Unit) -> Unit = { id, back -> BookScreen(model, id, back, onPlayer = { player = true }, onDownload = { b -> download { model.download(b) } }, onBook = ::open, onSaid = { said(id) }, onStory = { story(id) }) }
    val listed: @Composable (@Composable () -> Unit) -> Unit = { list -> ListAndBook(beside, pair, list) { id -> book(id) { beside = null } } }
    val mini: @Composable () -> Unit = { MiniPlayer(model, onOpen = { player = true }) }
    // What drifts behind the Listen page fills the screen, also behind the bars.
    val drift by animateFloatAsState(if ((route ?: start) == "listen") 1f else 0f, tween(220), label = "backdrop")
    Box(Modifier.fillMaxSize()) {
        if (drift > 0) PageBackdrop(prefs.backdrop, Modifier.fillMaxSize().graphicsLayer { alpha = drift })
        Row(Modifier.fillMaxSize()) {
            if (wide) NavigationRail(containerColor = Color.Transparent) {
                Spacer(Modifier.weight(1f))
                for (t in Tab.entries) NavigationRailItem(t == tab, { go(t) }, { TabIcon(t, t == tab) }, label = { Text(t.label) })
                Spacer(Modifier.weight(1f))
            }
            Column(Modifier.weight(1f).then(if (wide) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier)) {
                Box(Modifier.weight(1f).notesTouch(motion).consumeWindowInsets(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))) {
                    CompositionLocalProvider(LocalReachesBottom provides false) {
                        Pages(nav, start, motion, { 1 - drift }) { gesture ->
                            screen("stats", gesture, motion) { e -> StatsScreen(model, ::open) { if (e.resumed) nav.popBackStack() } }
                            screen("listen", gesture, motion) { ListenScreen(model, ::open, onStats = { nav.navigate("stats") { launchSingleTop = true } }, onPlayer = { player = true }, onAdd = { adding = true }, onDiscover = { go(Tab.DISCOVER) }, onStory = ::story) }
                            screen("library", gesture, motion) { listed { LibraryScreen(model, ::open, onAdd = { adding = true }, covered = beside != null || player, onDownload = { b -> download { b.forEach(model::download) } }) } }
                            screen("discover", gesture, motion) { listed { DiscoverScreen(model, ::open, onSource = { beside = null; nav.navigate("source/$it") }, onAdd = { adding = true }) } }
                            screen("settings", gesture, motion) {
                                val onServer = { serving = true; adding = true }
                                // Beside the list there is always a page.
                                val page = setting ?: if (pair) SETTINGS_FIRST else null
                                BackHandler(setting != null && !player) { setting = null }
                                ListAndBook(page, pair, { SettingsScreen(model, page.takeIf { pair }, setting == null && !player || pair, onServer) { setting = it } }) { id -> SettingsPageScreen(model, id, onServer, if (pair) null else ({ setting = null })) }
                            }
                            screen("book/{id}", gesture, motion) { e -> book(e.arguments?.getString("id").orEmpty()) { if (e.resumed) nav.popBackStack() } }
                            screen("said/{id}", gesture, motion) { e -> SaidScreen(model, e.arguments?.getString("id").orEmpty(), onPlayer = { player = true }) { if (e.resumed) nav.popBackStack() } }
                            screen("story/{id}", gesture, motion) { e -> StoryScreen(model, e.arguments?.getString("id").orEmpty(), onPlayer = { player = true }) { if (e.resumed) nav.popBackStack() } }
                            screen("source/{id}", gesture, motion) { e -> listed { SourceScreen(model, e.arguments?.getString("id").orEmpty(), ::open) { if (e.resumed) { beside = null; nav.popBackStack() } } } }
                        }
                    }
                    if (!player) SnackbarHost(messages, Modifier.align(Alignment.BottomCenter))
                }
                // The keyboard leaves no room for the player and the tabs.
                if (keyboardUp && !player) Unit else if (wide) Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.End))) { mini() } else {
                    mini()
                    ShortNavigationBar(containerColor = ShortNavigationBarDefaults.containerColor.let { it.copy(alpha = it.alpha * (1 - drift)) }) { for (t in Tab.entries) ShortNavigationBarItem(t == tab, { go(t) }, { TabIcon(t, t == tab) }, { Text(t.label) }) }
                }
            }
        }
        PlayerScreen(model, player, onClose = { player = false }, onBook = { id -> player = false; open(id) }, onSaid = { id -> player = false; said(id) })
        if (player) SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing))
        BackHandler(player) { player = false }
    }
    if (model.gather != null) PartsSheet(model, ::open)
    if (adding) AddSheet(model, link, serving, onClose = { adding = false; serving = false; link = "" }) { id -> adding = false; serving = false; link = ""; open(id) }
}

private val NavBackStackEntry.resumed get() = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

/** Opens a tab as it was left, or, touched [again], at its first page. */
private fun NavController.toTab(route: String, again: Boolean) {
    if (again && popBackStack(route, false)) return
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** An icon that does a small hop or turn when it is chosen. */
@Composable
private fun TabIcon(tab: Tab, chosen: Boolean) {
    val at by animateFloatAsState(if (chosen) 1f else 0f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "tab")
    Icon(if (chosen) tab.chosen else tab.icon, null, Modifier.graphicsLayer {
        when (tab) {
            Tab.LISTEN, Tab.LIBRARY -> translationY = -8.dp.toPx() * at * (1 - at) * 4
            Tab.DISCOVER -> rotationZ = 180 * at
            Tab.SETTINGS -> rotationZ = 90 * at
        }
    })
}

/*
 * The back gesture scrubs these with the finger, like Android's Settings: the shrink shows from the start of the drag,
 * the slide and the fade come once the finger lets go.
 */
private const val GESTURE = 400
private val gestureExit: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> ExitTransition = { edge ->
    val side = if (edge == NavigationEvent.EDGE_RIGHT) -1 else 1
    scaleOut(tween(GESTURE, easing = LinearOutSlowInEasing), targetScale = 0.9f, transformOrigin = TransformOrigin.Center) +
        slideOutHorizontally(tween(GESTURE, easing = EaseInCubic)) { side * it / 3 } +
        fadeOut(keyframes { durationMillis = GESTURE; 1f at GESTURE / 2 using LinearEasing })
}
private val gestureEnter: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> EnterTransition = { fadeIn(tween(GESTURE, easing = LinearEasing), initialAlpha = 0.5f) }

private val TABS = Tab.entries.map { it.route }
/** From one tab to another is no way deeper into the app, so the new one only fades in, a little smaller at first. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs() = initialState.destination.route in TABS && targetState.destination.route in TABS

@Composable
private fun Pages(nav: NavHostController, start: String, motion: ScreenMotion, ground: () -> Float, build: NavGraphBuilder.(BackGestureState) -> Unit) {
    val gesture = rememberBackGesture()
    val come = fadeIn(tween(220, 60)) + scaleIn(tween(280, 60, LinearOutSlowInEasing), 0.96f)
    val go = fadeOut(tween(90))
    NavHost(
        nav, start,
        // A solid background so screens never show through each other mid-transition, but for the page with a backdrop.
        MaterialTheme.colorScheme.background.let { c -> Modifier.fillMaxSize().drawBehind { drawRect(c, alpha = ground()) } },
        enterTransition = { if (betweenTabs()) come else motion.enter(targetState.id) },
        exitTransition = { if (betweenTabs()) go else motion.exit(targetState.id) },
        popEnterTransition = { if (betweenTabs()) come else motion.popEnter(initialState.id) },
        popExitTransition = { if (betweenTabs()) go else motion.popExit(initialState.id) },
        predictivePopEnterTransition = gestureEnter,
        predictivePopExitTransition = { edge -> motion.gestureStarted(); gestureExit(edge) },
    ) { build(gesture) }
}

private fun NavGraphBuilder.screen(route: String, gesture: BackGestureState, motion: ScreenMotion, content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit) {
    composable(route) { entry ->
        val settled = transition.currentState == transition.targetState
        Box(Modifier.fillMaxSize().roundedWhileMoving(this, motion, entry.id).predictiveBack(this, gesture)) {
            CompositionLocalProvider(LocalScreenSettled provides settled) { content(entry) }
        }
    }
}

/** A list, and [beside] it the book that was opened from it, on either side of a fold. Where there is no room for both, the book lies on top. */
@Composable
private fun ListAndBook(beside: String?, pair: Boolean, list: @Composable () -> Unit, book: @Composable (String) -> Unit) {
    var origin by remember { mutableStateOf<Offset?>(null) }
    val settled = LocalScreenSettled.current
    val hinge = currentFold().hinge
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { if (settled) origin = it.positionInWindow() }) {
        val (from, to) = splitAt(hinge, origin, true, constraints.maxWidth)
        val density = LocalDensity.current
        // The list stays the same one, so that it keeps its place when a book opens and closes.
        Box(if (beside != null && pair) Modifier.fillMaxHeight().width(with(density) { from.toDp() }) else Modifier.fillMaxSize()) { list() }
        if (beside != null) Box((if (pair) Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(with(density) { (constraints.maxWidth - to).toDp() }) else Modifier.fillMaxSize()).background(MaterialTheme.colorScheme.background)) { key(beside) { book(beside) } }
    }
}

/** The icons in the bars of the phone suit the theme of the app, not that of the phone. */
@Composable
private fun Bars() {
    val view = LocalView.current
    val dark = LocalDark.current
    val activity = LocalActivity.current
    LaunchedEffect(activity, dark) {
        val window = activity?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
    }
}
