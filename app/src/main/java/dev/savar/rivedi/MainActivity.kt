@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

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
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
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

/** Full-screen pages that open over the tabs. */
sealed interface Route {
    data class TitlePage(val id: String) : Route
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

    /** A watch just logged: its title page opens the story sheet once it's on screen. */
    var storyFor by mutableStateOf<String?>(null)

    fun toast(msg: String) { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(msg) } }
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
        AnimatedContent(
            top,
            transitionSpec = {
                val dir = if (nav.forward) 1 else -1
                (slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { w -> dir * w / 6 } + fadeIn(tween(220, delayMillis = 60)))
                    .togetherWith(slideOutHorizontally(tween(320, easing = FastOutSlowInEasing)) { w -> -dir * w / 6 } + fadeOut(tween(120)))
            },
            label = "page",
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        ) { r ->
            if (r == null) {
                saved.SaveableStateProvider("tabs") {
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.surface,
                        // Above the tabs' floating Log / Add button, never over it.
                        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = 80.dp)) },
                        // Each tab's top bar pads for the status bar itself (and colours it).
                        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                        bottomBar = {
                            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                                Tab.entries.forEach { t ->
                                    NavigationBarItem(
                                        selected = tab == t,
                                        onClick = { tab = t },
                                        icon = { Icon(if (tab == t) t.selectedIcon else t.icon, contentDescription = null) },
                                        label = { Text(t.label) },
                                        colors = NavigationBarItemDefaults.colors(indicatorColor = Accent.selected, selectedIconColor = Accent.onSelected),
                                    )
                                }
                            }
                        },
                    ) { padding ->
                        Box(Modifier.fillMaxSize().padding(padding)) {
                            AnimatedContent(tab, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "tab") { t ->
                                when (t) {
                                    Tab.DIARY -> DiaryScreen(onLog = { search = SearchFor.LOG }, onPast = { search = SearchFor.PAST })
                                    Tab.WATCHLIST -> WatchlistScreen(onAdd = { search = SearchFor.WATCHLIST }, onPast = { search = SearchFor.PAST })
                                    Tab.REWIND -> RewindScreen(onPast = { search = SearchFor.PAST })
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
                                is Route.TitlePage -> TitleScreen(r.id)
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
                            }
                        }
                    }
                }
            }
        }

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
