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
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.indication
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
 * The tab bar (0.50–0.56): Rivedi's own, not Material's pill. Three plain labels on the page's ink (paper in light), a
 * thin line above. The open tab's label is full strength, the others half; under the open one a short coral line, as
 * wide as its label. Always shown (it never hides on scroll).
 *
 * Press feedback (0.56): the stock Material 3 ripple, unchanged (colour, alpha, timing, spread from the touch), drawn
 * on its own layer behind the label and feathered by a mask ([featherMask], the outer 10 % since 0.57) so it dissolves at the tab's edges: no
 * rectangle or boundary ever shows. (0.53's custom glow was too faint, 0.52's label dip too sluggish.)
 *
 * Snappy: on press-down the tick fires, the label turns bold and the line starts moving, all in the same instant,
 * from the touch handler itself; the screen switches a frame later, so composing the new tab can't hold the line back.
 * The line settles on a stiff spring in about 200 ms and is laid out without recomposing. TalkBack still sees
 * selectable tabs.
 */
@Composable
internal fun TabBar(tab: Tab, onTab: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val view = androidx.compose.ui.platform.LocalView.current
    val scope = rememberCoroutineScope()
    // The tab the bar shows as open: set on press-down, ahead of the screen; follows [tab] for changes from elsewhere
    // (Back to the Diary).
    var open by remember { mutableStateOf(tab) }
    LaunchedEffect(tab) { open = tab }
    // Where each label sits, measured, so the line matches the label's own width.
    val spots = remember { androidx.compose.runtime.mutableStateMapOf<Tab, Pair<Float, Float>>() }
    val lineX = remember { androidx.compose.animation.core.Animatable(0f) }
    val lineW = remember { androidx.compose.animation.core.Animatable(0f) }
    var placed by remember { mutableStateOf(false) }
    val stiff = remember { androidx.compose.animation.core.spring<Float>(dampingRatio = 0.86f, stiffness = 1500f) }
    fun moveLine(to: Tab) {
        val (x, w) = spots[to] ?: return
        scope.launch { lineX.animateTo(x, stiff) }
        scope.launch { lineW.animateTo(w, stiff) }
    }
    val at = spots[open]
    LaunchedEffect(at) {
        val (x, w) = at ?: return@LaunchedEffect
        if (!placed) { lineX.snapTo(x); lineW.snapTo(w); placed = true } else moveLine(open)
    }
    Column(Modifier.fillMaxWidth().background(scheme.surface).navigationBarsPadding()) {
        androidx.compose.material3.HorizontalDivider(thickness = 0.5.dp, color = scheme.outlineVariant.copy(alpha = 0.6f))
        Box(Modifier.fillMaxWidth().height(56.dp)) {
            Row(Modifier.fillMaxSize().selectableGroup()) {
                Tab.entries.forEach { t ->
                    val on = t == open
                    val fade by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0.5f, tween(120), label = "tab")
                    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    val latestTab = androidx.compose.runtime.rememberUpdatedState(onTab)
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .pointerInput(t) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    // Everything the eye follows starts now, together.
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                    open = t
                                    moveLine(t)
                                    val p = androidx.compose.foundation.interaction.PressInteraction.Press(down.position)
                                    press.tryEmit(p)
                                    // The screen a frame later, once the line is on its way.
                                    scope.launch {
                                        androidx.compose.runtime.withFrameNanos { }
                                        latestTab.value(t)
                                    }
                                    val up = waitForUpOrCancellation()
                                    press.tryEmit(
                                        if (up != null) androidx.compose.foundation.interaction.PressInteraction.Release(p)
                                        else androidx.compose.foundation.interaction.PressInteraction.Cancel(p),
                                    )
                                }
                            }
                            .semantics {
                                role = androidx.compose.ui.semantics.Role.Tab
                                selected = on
                                onClick { latestTab.value(t); true }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        // The stock ripple on its own layer, feathered so its edges never show; the label sits above it.
                        Box(
                            Modifier.matchParentSize()
                                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    featherMask()
                                }
                                .indication(press, androidx.compose.material3.ripple()),
                        )
                        Text(
                            t.label,
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                            color = scheme.onSurface.copy(alpha = fade),
                            modifier = Modifier.onGloballyPositioned { c ->
                                val x = c.positionInParent().x + (c.parentLayoutCoordinates?.positionInParent()?.x ?: 0f)
                                spots[t] = x to c.size.width.toFloat()
                            },
                        )
                    }
                }
            }
            if (placed) {
                Box(
                    Modifier
                        .offset { androidx.compose.ui.unit.IntOffset(lineX.value.toInt(), 42.dp.roundToPx()) }
                        // Width read while laying out, so the moving line never recomposes the bar.
                        .layout { m, _ ->
                            val w = lineW.value.toInt().coerceAtLeast(0)
                            val h = 2.5.dp.roundToPx()
                            val placeable = m.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
                            layout(w, h) { placeable.place(0, 0) }
                        }
                        .clip(RoundedCornerShape(50))
                        .background(Brand.Coral),
                )
            }
        }
    }
}

/**
 * The tab ripple's feather (0.57): keeps what's under it fully over the central 80 % and fades it to nothing in the
 * outer 10 % toward every edge, on an eased (smoothstep) curve so the cut-off never reads as a line. A horizontal fade
 * times a vertical one: a soft rounded rectangle. Drawn with DstIn on an offscreen layer.
 */
internal fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.featherMask() {
    val dstIn = androidx.compose.ui.graphics.BlendMode.DstIn
    drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(*FEATHER), blendMode = dstIn)
    drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(*FEATHER), blendMode = dstIn)
}

/** How far in from each edge the feather reaches (fraction of the side). */
internal const val FEATHER_EDGE = 0.10f

/** The mask's stops: smoothstep from clear to solid over [FEATHER_EDGE], solid across the middle, and back. */
private val FEATHER: Array<Pair<Float, androidx.compose.ui.graphics.Color>> = run {
    fun ease(t: Float) = t * t * (3 - 2 * t)
    val steps = 8
    val rise = (0..steps).map { k ->
        val t = k / steps.toFloat()
        (t * FEATHER_EDGE) to androidx.compose.ui.graphics.Color.Black.copy(alpha = ease(t))
    }
    val fall = rise.reversed().map { (x, c) -> (1f - x) to c }
    (rise + fall).toTypedArray()
}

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
                            // Tabs cross-fade in 120 ms at most (0.54): the switch should feel instant.
                            AnimatedContent(tab, transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(90)) }, label = "tab") { t ->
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
