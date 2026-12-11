@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.savar.rivedi

import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.background
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class RivediApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.load(this)
        Net.load(this)
        Imdb.load(this)
        Drive.load(this)
    }
}

enum class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    DIARY("Diary", Icons.Outlined.AutoStories, Icons.Rounded.AutoStories),
    WATCHLIST("Watchlist", Icons.Outlined.BookmarkBorder, Icons.Rounded.Bookmark),
    // Explore folded into the Watchlist in 0.38 (its Tonight mode). The third tab was Lines (0.38–0.39); since 0.40
    // it's Rewind, for looking back: on this day, your lines, your numbers.
    REWIND("Rewind", Icons.Outlined.History, Icons.Rounded.History),
}

/**
 * The tab bar (0.61): Rivedi's own. Each tab is an icon and its label side by side; the open one sits in a soft
 * neutral pill, its icon filled and coral, its label full strength (the others at 55%, outlined icons). The pill
 * slides to the next tab and stretches on the way: the edge in front moves on a stiff spring, the edge behind on a
 * softer one, so it pulls out and settles. Pressing is felt at once: a tick on touch-down, the pressed tab shrinks to
 * 0.9 in 80 ms (a faint pill shows under it) and springs back; the icon of the newly opened tab pops. Always shown.
 */
@Composable
internal fun TabBar(tab: Tab, onTab: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val view = androidx.compose.ui.platform.LocalView.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val dark = scheme.surface.luminance() < 0.5f
    val pillColor = scheme.onSurface.copy(alpha = if (dark) 0.11f else 0.07f)
    // Where each tab's content sits in the bar (left, right), measured, so the pill hugs it.
    val spots = remember { androidx.compose.runtime.mutableStateMapOf<Tab, Pair<Float, Float>>() }
    var barX by remember { mutableStateOf(0f) }
    val at = spots[tab]
    val left = remember { androidx.compose.animation.core.Animatable(0f) }
    val right = remember { androidx.compose.animation.core.Animatable(0f) }
    var placed by remember { mutableStateOf(false) }
    LaunchedEffect(at) {
        val (l, r) = at ?: return@LaunchedEffect
        if (!placed) { left.snapTo(l); right.snapTo(r); placed = true; return@LaunchedEffect }
        val lead = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.8f, stiffness = 900f)
        val trail = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.85f, stiffness = 340f)
        val goingRight = l > left.value
        launch { left.animateTo(l, if (goingRight) trail else lead) }
        right.animateTo(r, if (goingRight) lead else trail)
    }
    Column(Modifier.fillMaxWidth().background(scheme.surface).navigationBarsPadding()) {
        androidx.compose.material3.HorizontalDivider(thickness = 0.5.dp, color = scheme.outlineVariant.copy(alpha = 0.45f))
        Box(
            Modifier.fillMaxWidth().height(64.dp)
                .onGloballyPositioned { barX = it.positionInRoot().x },
            contentAlignment = Alignment.CenterStart,
        ) {
            if (placed) {
                Box(
                    Modifier
                        .offset { androidx.compose.ui.unit.IntOffset(left.value.toInt(), 0) }
                        .size(with(density) { (right.value - left.value).coerceAtLeast(0f).toDp() }, PillHeight)
                        .clip(CircleShape)
                        .background(pillColor),
                )
            }
            Row(Modifier.fillMaxSize().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                Tab.entries.forEach { t ->
                    val on = t == tab
                    val fade by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0.55f, tween(200), label = "tab")
                    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    val pressed by press.collectIsPressedAsState()
                    LaunchedEffect(press) {
                        press.interactions.collect {
                            if (it is androidx.compose.foundation.interaction.PressInteraction.Press) {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            }
                        }
                    }
                    // Down fast, back with a little bounce.
                    val squish by androidx.compose.animation.core.animateFloatAsState(
                        if (pressed) 0.9f else 1f,
                        if (pressed) tween(80, easing = FastOutSlowInEasing)
                        else androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 800f),
                        label = "squish",
                    )
                    val hint by androidx.compose.animation.core.animateFloatAsState(
                        if (pressed && !on) 1f else 0f, tween(if (pressed) 60 else 200), label = "hint",
                    )
                    // The icon of the tab just opened pops (not on first show).
                    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
                    var seen by remember { mutableStateOf(on) }
                    LaunchedEffect(on) {
                        if (on && !seen) {
                            pop.snapTo(0.78f)
                            pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.42f, stiffness = 650f))
                        }
                        seen = on
                    }
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .selectable(
                                selected = on,
                                interactionSource = press,
                                indication = null,
                                role = androidx.compose.ui.semantics.Role.Tab,
                                onClick = { onTab(t) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            Modifier
                                .onGloballyPositioned { c ->
                                    val x = c.positionInRoot().x - barX
                                    spots[t] = x to x + c.size.width
                                }
                                .graphicsLayer { scaleX = squish; scaleY = squish }
                                .clip(CircleShape)
                                .background(pillColor.copy(alpha = pillColor.alpha * 0.6f * hint))
                                .height(PillHeight)
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (on) t.selectedIcon else t.icon,
                                contentDescription = null,
                                tint = if (on) Accent.text else scheme.onSurface.copy(alpha = fade),
                                modifier = Modifier.size(22.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value },
                            )
                            Text(
                                t.label,
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                                color = scheme.onSurface.copy(alpha = fade),
                                maxLines = 1,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private val PillHeight = 40.dp

/** Full-screen pages that open over the tabs. */
sealed interface Route {
    /** [from]: the key of the poster it was opened from, for the poster-to-page transition (Shared.kt). */
    data class TitlePage(val id: String, val from: String? = null) : Route
    data object FontPage : Route
    data object LanguagePage : Route
    /** [finish]: a show marked "still watching" is being finished, so it opens with today's date and watching off. */
    data class Log(val titleId: String, val watchId: String? = null, val finish: Boolean = false) : Route
    data object ScoresPage : Route
    data object WatchingPage : Route
    /** Settings left the tab bar in 0.25: it opens from the ⋮ at the top of each tab. */
    data object SettingsPage : Route
    data object PickForLine : Route
    /** One film's lines under one header (0.39). */
    data class FilmLines(val titleId: String) : Route
    /** Every line, by film, with search (0.40: was the Lines tab). */
    data object AllLines : Route
    /** A year at a glance, from the Diary's subtitle (0.41). */
    data class YearPage(val year: Int) : Route
    /** Tonight's stage, from the Watchlist's Tonight button (0.42: a page, no longer a mode of the tab). */
    data object Tonight : Route
    /** One insight and the films behind it (0.45). */
    data class InsightDetail(val id: String, val span: Span) : Route
    /** Your year in film, the shareable card (0.46). */
    data class YearCard(val year: Int) : Route
    /** The ending after logging a new watch (0.62): over its title page; Done or Back returns there. */
    data class Closing(val watchId: String) : Route
}

/** Navigation and messages for every screen. */
class Nav(
    private val stack: MutableList<Route>,
    val snackbar: SnackbarHostState,
    private val scope: CoroutineScope,
) {
    /** Direction of the last move, for the page transition. */
    var forward = true
        private set

    fun open(r: Route) { forward = true; stack += r }
    fun back() { forward = false; if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    /** Replaces the top page (Log → its title page after saving). */
    fun replace(r: Route) { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex); forward = true; stack += r }
    /** After saving a log: back to that title's page, opening it if the log was started from search. */
    fun afterSave(titleId: String) {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        forward = false
        if (stack.lastOrNull() != Route.TitlePage(titleId)) { forward = true; stack += Route.TitlePage(titleId) }
    }

    /**
     * A watch whose story card the title page should open once it's on screen: a backfill just logged, or Share story
     * on the ending page (0.62; new logs no longer open it by themselves).
     */
    var storyFor by mutableStateOf<String?>(null)

    fun toast(msg: String) { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(msg) } }

    private var undoJob: kotlinx.coroutines.Job? = null

    /** A message with an "Undo" action (0.61): [onUndo] runs only if it's tapped. */
    fun undo(msg: String, onUndo: () -> Unit) {
        undoJob?.cancel()
        undoJob = scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(msg, actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Short)
            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) onUndo()
        }
    }

    /** Takes back a pending Undo when the screen it belongs to closes, so it can't act on a page that's gone. */
    fun dropUndo() { undoJob?.cancel(); undoJob = null }
}

val LocalNav = staticCompositionLocalOf<Nav> { error("no Nav") }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Store.load(this)
        setContent { RivediTheme { RivediRoot() } }
    }

    override fun onStop() {
        super.onStop()
        Player.stop()
    }
}

@Composable
fun RivediRoot(
    preview: Boolean = false,
    startTab: Tab = Tab.DIARY,
    startRoute: Route? = null,
    startSearch: SearchFor? = null,
) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(startTab) }
    val stack = remember { mutableStateListOf<Route>().apply { startRoute?.let { add(it) } } }
    var search by remember { mutableStateOf(startSearch) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val nav = remember { Nav(stack, snackbar, scope) }

    if (!preview) LifecycleResumeEffect(Unit) {
        Updater.checkIfDue(ctx)
        Updater.resumeAfterPermission(ctx)
        Imdb.refreshIfDue(ctx)
        Drive.syncIfStale(ctx)
        onPauseOrDispose { }
    }

    // Saved shows pick up new details (runs, posters) in the background once per app start, not only when opened.
    if (!preview) LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(3000) // after the first screen has settled
        Bg.scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            Wiki.refreshStaleShows(Store.titles.values.toList()) { t -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { Store.putTitle(t) } }
        }
        // Every poster's colours, worked out once and kept, so a film's page opens already lit (0.50).
        Bg.scope.launch(kotlinx.coroutines.Dispatchers.IO) { Glow.sweep(ctx) }
    }

    BackHandler(enabled = stack.isEmpty() && tab != Tab.DIARY) { tab = Tab.DIARY }

    CompositionLocalProvider(LocalNav provides nav) {
        // Tabs and pages are one stack, so opening a page moves both screens together (Material's shared X axis,
        // as in Hiatus's editor): the new one slides in from the side while the old one slides away and fades.
        // The tabs keep their scroll position while a page is open.
        val saved = rememberSaveableStateHolder()
        val top = stack.lastOrNull()
        // Each page keeps its saved state (scroll position above all) while it's in the stack, so coming back from
        // Edit lands where you were. Popped pages forget theirs, so opening a title again starts at the top.
        val kept = remember { mutableSetOf<String>() }
        LaunchedEffect(stack.toList()) {
            val live = stack.map { it.toString() }.toSet()
            (kept - live).forEach { saved.removeState(it); kept.remove(it) }
        }
        // Poster-to-page (0.50, Shared.kt): the stack sits in a SharedTransitionLayout, each page gets its scope.
        androidx.compose.animation.SharedTransitionLayout { CompositionLocalProvider(LocalShared provides this) {
        AnimatedContent(
            top,
            transitionSpec = {
                // Opening a title from its poster (or going back to it): the pages cross-fade in place while the
                // poster grows or shrinks between them; sliding them as well would pull the poster sideways.
                val hero = (targetState as? Route.TitlePage)?.from != null || (initialState as? Route.TitlePage)?.from != null
                if (hero) {
                    fadeIn(tween(300, delayMillis = 40)).togetherWith(fadeOut(tween(200)))
                } else {
                    val dir = if (nav.forward) 1 else -1
                    (slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { w -> dir * w / 6 } + fadeIn(tween(220, delayMillis = 60)))
                        .togetherWith(slideOutHorizontally(tween(320, easing = FastOutSlowInEasing)) { w -> -dir * w / 6 } + fadeOut(tween(120)))
                }
            },
            label = "page",
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        ) { r -> CompositionLocalProvider(LocalPageScope provides this) {
            if (r == null) {
                saved.SaveableStateProvider("tabs") {
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.surface,
                        // Above the tabs' floating Log / Add button, never over it.
                        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = 80.dp)) },
                        // Each tab's top bar pads for the status bar itself (and colours it).
                        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                        bottomBar = { TabBar(tab) { tab = it } },
                    ) { padding ->
                        Box(Modifier.fillMaxSize().padding(padding)) {
                            // Each tab keeps its own saved state (0.51), so switching tabs and back lands where you were.
                            val tabSaved = rememberSaveableStateHolder()
                            AnimatedContent(tab, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "tab") { t ->
                                tabSaved.SaveableStateProvider(t.name) {
                                    when (t) {
                                        Tab.DIARY -> DiaryScreen(onLog = { search = SearchFor.LOG }, onPast = { search = SearchFor.PAST })
                                        Tab.WATCHLIST -> WatchlistScreen(onAdd = { search = SearchFor.WATCHLIST }, onPast = { search = SearchFor.PAST })
                                        Tab.REWIND -> RewindScreen(onPast = { search = SearchFor.PAST })
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                BackHandler { nav.back() }
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.surface,
                    snackbarHost = { SnackbarHost(snackbar) },
                    // The title page draws its header under the status bar and pads itself.
                    contentWindowInsets = if (r is Route.TitlePage) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                ) { pad ->
                    Box(Modifier.fillMaxSize().padding(pad)) {
                        val key = r.toString()
                        kept += key
                        saved.SaveableStateProvider(key) {
                            when (r) {
                                is Route.TitlePage -> TitleScreen(r.id, r.from)
                                is Route.Log -> LogScreen(r.titleId, r.watchId, finish = r.finish)
                                Route.ScoresPage -> ScoresScreen()
                                Route.WatchingPage -> WatchingScreen()
                                Route.SettingsPage -> SettingsScreen(onBack = { nav.back() })
                                Route.PickForLine -> PickForLinePage()
                                is Route.FilmLines -> FilmLinesPage(r.titleId)
                                Route.AllLines -> LinesScreen()
                                is Route.YearPage -> YearPage(r.year)
                                Route.Tonight -> ExploreScreen()
                                is Route.InsightDetail -> InsightPage(r.id, r.span)
                                is Route.YearCard -> YearCardPage(r.year)
                                is Route.Closing -> ClosingScreen(r.watchId)
                                Route.FontPage -> FontPage()
                                Route.LanguagePage -> LanguagePage()
                            }
                        }
                    }
                }
            }
        } }
        } }

        search?.let { purpose ->
            SearchSheet(purpose, onDismiss = { search = null }) { title ->
                search = null
                when (purpose) {
                    SearchFor.LOG -> nav.open(Route.Log(title.id))
                    // These add inside the sheet and stay open for the next one.
                    SearchFor.WATCHLIST, SearchFor.PAST -> Unit
                }
            }
        }
    }
}
