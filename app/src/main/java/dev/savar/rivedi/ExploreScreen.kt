package dev.savar.rivedi

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/** Seen or not. Not seen is the default, because Explore is mostly "what next?". */
enum class Seen(val label: String) { NOT_SEEN("Not seen"), SEEN("Seen"), ALL("Seen or not") }

/** How Explore lays out what fits: the revolving stage (default) or a plain grid of posters. */
enum class ExploreView(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    STAGE("Stage", Icons.Rounded.ViewCarousel), GRID("Grid", Icons.Rounded.GridView),
}

/**
 * Tonight's order around the stage (0.38). [MINE] is the library's own: unseen first in watchlist order (pinned on
 * top), then seen by your score. Critics' sorts put titles without that score last.
 */
enum class ExploreSort(val label: String) {
    MINE("Your order"), IMDB("IMDb"), META("Metascore"), TOMATOES("Tomatoes"),
    NEWEST("Newest"), OLDEST("Oldest"), SHORTEST("Shortest"), TITLE("A–Z"),
}

internal fun sortFound(list: List<Found>, sort: ExploreSort): List<Found> = when (sort) {
    ExploreSort.MINE -> list
    ExploreSort.IMDB -> list.sortedByDescending { Critics.imdb(it.title) ?: -1.0 }
    ExploreSort.META -> list.sortedByDescending { Critics.meta(it.title) ?: -1 }
    ExploreSort.TOMATOES -> list.sortedByDescending { Critics.tomatoes(it.title) ?: -1 }
    ExploreSort.NEWEST -> list.sortedByDescending { it.title.year ?: Int.MIN_VALUE }
    ExploreSort.OLDEST -> list.sortedBy { it.title.year ?: Int.MAX_VALUE }
    ExploreSort.SHORTEST -> list.sortedBy { it.title.runtime ?: Int.MAX_VALUE }
    ExploreSort.TITLE -> list.sortedBy { sortName(it.title.name) }
}

/** The lengths the time slider stops at; the last stop (null) is "any length". */
internal val TIME_STOPS: List<Int?> = listOf(90, 120, 150, 180, null)

/**
 * Explore's choices, kept while the app is open (not across launches: Explore starts fresh, unseen, any mood, any
 * length, any year), except the view, which you choose once.
 */
object ExplorePrefs {
    var query by mutableStateOf("")
    var seen by mutableStateOf(Seen.NOT_SEEN)
    /** Films or shows; null is both. */
    var kind by mutableStateOf<Kind?>(null)
    var genres by mutableStateOf<Set<String>>(emptySet())
    var stop by mutableStateOf(TIME_STOPS.lastIndex)
    /** Release decades by their first year (1990 = the 1990s); empty is any. */
    var decades by mutableStateOf<Set<Int>>(emptySet())
    var view by mutableStateOf(ExploreView.STAGE)
    var sort by mutableStateOf(ExploreSort.MINE)
    fun reset() { query = ""; seen = Seen.NOT_SEEN; kind = null; genres = emptySet(); stop = TIME_STOPS.lastIndex; decades = emptySet() }
}

/** One title in Explore: whether it's seen, and its headline score from the latest watch that has one. */
internal data class Found(val title: Title, val seen: Boolean, val score: Int?)

/**
 * Your library: everything on the watchlist and everything you've logged, nothing from the internet. A title counts
 * as seen once it has a finished watch (one still "watching" doesn't). Unseen first in watchlist order (pinned at the
 * top), then seen by score, best first.
 */
internal fun library(titles: Collection<Title>, diary: List<Watch>, headline: String?): List<Found> {
    val byTitle = diary.groupBy { it.titleId }
    return titles.asSequence().filter { !it.deleted && (it.onWatchlist || byTitle.containsKey(it.id)) }.map { t ->
        val ws = byTitle[t.id].orEmpty()
        val score = headline?.let { h -> ws.firstNotNullOfOrNull { it.scores[h] } } // the diary comes newest first
        Found(t, ws.any { !it.watching }, score)
    }.sortedWith(
        compareBy<Found> { it.seen }
            .thenByDescending { if (it.seen) -1L else it.title.pinnedAt ?: -1L }
            .thenByDescending { if (it.seen) it.score ?: -1 else 0 }
            .thenByDescending { if (it.seen) 0L else it.title.watchlistAt ?: 0L }
            .thenBy { it.title.name.lowercase() },
    ).toList()
}

/**
 * Explore's narrowing: seen or not, films or shows, any of the picked moods, what fits the time (shows fit: an
 * episode is short), the release decades (titles without a year drop out once you pick one), and the search.
 */
internal fun explore(
    all: List<Found>,
    seen: Seen,
    genres: Set<String>,
    minutes: Int?,
    query: String = "",
    kind: Kind? = null,
    decades: Set<Int> = emptySet(),
): List<Found> {
    val q = Query(query)
    return all.filter { f ->
        val t = f.title
        (seen == Seen.ALL || f.seen == (seen == Seen.SEEN)) &&
            (kind == null || t.kind == kind) &&
            (genres.isEmpty() || Genres.of(t).any { it in genres }) &&
            (minutes == null || t.kind == Kind.TV || (t.runtime != null && t.runtime in 1..minutes)) &&
            (decades.isEmpty() || (t.year != null && t.year / 10 * 10 in decades)) &&
            (q.blank || q.hits(haystack(titleText(t))))
    }
}

/**
 * The faintest tick the phone can make: the vibrator's "low tick" primitive at a quarter strength where it has one
 * (Android 12+, most recent phones), played as touch feedback so the system's touch-haptics switch still applies;
 * otherwise the platform's lightest view haptic.
 */
private class Tick(private val view: android.view.View) {
    private val vibrator: android.os.Vibrator? =
        if (android.os.Build.VERSION.SDK_INT >= 31) view.context.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator else null
    private val low = android.os.Build.VERSION.SDK_INT >= 31 &&
        vibrator?.areAllPrimitivesSupported(android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK) == true

    operator fun invoke() {
        val v = vibrator
        if (low && v != null && android.os.Build.VERSION.SDK_INT >= 31) {
            val effect = android.os.VibrationEffect.startComposition()
                .addPrimitive(android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.25f)
                .compose()
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                v.vibrate(effect, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_TOUCH))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(effect)
            }
        } else {
            view.performHapticFeedback(
                if (android.os.Build.VERSION.SDK_INT >= 27) android.view.HapticFeedbackConstants.TEXT_HANDLE_MOVE else android.view.HapticFeedbackConstants.CLOCK_TICK,
            )
        }
    }
}

/** "1h 30m", "2h", for the slider. */
internal fun hours(min: Int): String = if (min % 60 == 0) "${min / 60}h" else "${min / 60}h ${min % 60}m"

/**
 * Explore: your own library as a stage. One poster in the spotlight with the rest revolving to either side like
 * a cylinder; choose seen or not, films or shows, a mood or two, how long you have and the years, and the stage
 * reloads. Surprise me spins it. The grid view lays the same titles out flat.
 */
@Composable
fun ExploreScreen(onPast: () -> Unit, header: @Composable () -> Unit = {}) {
    val nav = LocalNav.current
    val diary = Store.diary()
    val headline = Store.settings.headline?.id
    val all = remember(Store.titles, diary, headline) { library(Store.titles.values, diary, headline) }
    val p = ExplorePrefs
    val minutes = if (p.kind == Kind.TV) null else TIME_STOPS[p.stop]
    // The tiles and the year range follow seen-or-not and films-or-shows, so they never promise what can't show.
    val side = remember(all, p.seen, p.kind) { explore(all, p.seen, emptySet(), null, kind = p.kind) }
    val moods = remember(side) {
        side.flatMap { f -> Genres.of(f.title).map { it to f.title } }.groupBy({ it.first }, { it.second })
            .map { (g, ts) -> Mood(g, ts.size, ts.firstOrNull { it.poster.isNotBlank() }) }
            .sortedByDescending { it.count }
    }
    // Everything the choices leave, before the search; the search bar counts these, and searches only these.
    val narrowed = remember(all, p.seen, p.kind, p.genres, minutes, p.decades, p.sort) { sortFound(explore(all, p.seen, p.genres, minutes, "", p.kind, p.decades), p.sort) }
    val shown = remember(narrowed, p.query) { if (p.query.isBlank()) narrowed else explore(narrowed, Seen.ALL, emptySet(), null, p.query) }
    val stage = p.view == ExploreView.STAGE

    // Explore lives in the Watchlist since 0.38, as its Tonight mode (the owner found two tabs over one list redundant).
    Page("Watchlist", actions = { TabMenu(onPast) }) { pad ->
        val list = rememberLazyListState()
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            item("mode") { header() }
            if (all.isEmpty()) {
                item("empty") {
                    Empty(
                        Icons.Rounded.Explore,
                        "Nothing to choose from yet",
                        "Everything you save or log lands here, to browse by mood and by how long you have.",
                        "Add past watches",
                        onPast,
                    )
                }
                return@LazyColumn
            }
            item("search") {
                SearchField(
                    p.query, { p.query = it }, "Search ${narrowed.size} " + if (narrowed.size == 1) "title" else "titles", Modifier.padding(top = 4.dp, bottom = 8.dp),
                    options = { close -> ExploreOptions(close) },
                    optionsLabel = if (p.sort == ExploreSort.MINE) p.view.label else p.sort.label,
                )
            }
            item("chips") { Choices() }
            if (stage) {
                item("stage") { Stage(shown) }
            }
            if (moods.isNotEmpty()) {
                item("moods-head") {
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 16.dp, bottom = 8.dp).height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Mood", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        AnimatedVisibility(p.genres.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                            TextButton(onClick = { p.genres = emptySet() }) { Text("Clear") }
                        }
                    }
                }
                item("moods") {
                    LazyRow(
                        Modifier.bleed(16.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(moods, key = { it.genre }) { m ->
                            MoodTile(m, selected = m.genre in p.genres, dimmed = p.genres.isNotEmpty() && m.genre !in p.genres, modifier = Modifier.animateItem()) {
                                p.genres = if (m.genre in p.genres) p.genres - m.genre else p.genres + m.genre
                            }
                        }
                    }
                }
            }
            if (!stage) {
                item("count") {
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(count(shown.size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        FilledTonalButton(onClick = { nav.open(Route.TitlePage(shown.random(Random).title.id)) }, enabled = shown.isNotEmpty()) {
                            Icon(Icons.Rounded.Casino, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Surprise me")
                        }
                    }
                }
                // Three across; rows slide into place as the choices change, so the page visibly rearranges.
                shown.chunked(3).forEach { row ->
                    item(key = "r:" + row.first().title.id) {
                        Row(Modifier.animateItem().fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { f -> FoundCell(f, Modifier.weight(1f)) { nav.open(Route.TitlePage(f.title.id)) } }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

private fun count(n: Int) = when (n) { 0 -> "Nothing fits"; 1 -> "1 title"; else -> "$n titles" }


/**
 * Explore's filters, a page of their own (no sheet, no sliders): how long you have, as one choice among a few
 * lengths, and the decades, any number of them. Choices apply as you tap; the button goes back with the count.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ExploreFiltersPage() {
    val nav = LocalNav.current
    val p = ExplorePrefs
    val diary = Store.diary()
    val headline = Store.settings.headline?.id
    val all = remember(Store.titles, diary, headline) { library(Store.titles.values, diary, headline) }
    val minutes = if (p.kind == Kind.TV) null else TIME_STOPS[p.stop]
    val eras = remember(all) { all.mapNotNull { it.title.year?.let { y -> y / 10 * 10 } }.distinct().sortedDescending() }
    val recent = eras.take(6)
    val older = eras.drop(6).toSet()
    val n = remember(all, p.seen, p.kind, p.genres, minutes, p.decades, p.query) { explore(all, p.seen, p.genres, minutes, p.query, p.kind, p.decades).size }
    val any = p.seen != Seen.NOT_SEEN || p.kind != null || p.stop != TIME_STOPS.lastIndex || p.decades.isNotEmpty()
    Page(
        "Filters",
        onBack = { nav.back() },
        actions = {
            if (any) TextButton(onClick = { p.seen = Seen.NOT_SEEN; p.kind = null; p.stop = TIME_STOPS.lastIndex; p.decades = emptySet() }) { Text("Reset") }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                Column {
                    FilterHead("Show")
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // "Seen" is for picking a rewatch; the Diary holds everything you've watched.
                        Seen.entries.forEach { o -> FilterChip(selected = p.seen == o, onClick = { p.seen = o }, label = { Text(o.label) }) }
                    }
                }
                Column {
                    FilterHead("Films or shows")
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf<Kind?>(null, Kind.MOVIE, Kind.TV).forEach { k ->
                            FilterChip(
                                selected = p.kind == k,
                                onClick = { p.kind = k },
                                label = { Text(when (k) { null -> "Both"; Kind.MOVIE -> "Films"; Kind.TV -> "Shows" }) },
                            )
                        }
                    }
                }
                if (p.kind != Kind.TV) {
                    Column {
                        FilterHead("Time you have")
                        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            // "Any" first, then the lengths, shortest first.
                            (listOf(TIME_STOPS.lastIndex) + TIME_STOPS.indices.toList().dropLast(1)).forEach { i ->
                                val m = TIME_STOPS[i]
                                FilterChip(selected = p.stop == i, onClick = { p.stop = i }, label = { Text(m?.let { "Up to ${hours(it)}" } ?: "Any length") })
                            }
                        }
                    }
                }
                if (eras.size > 1) {
                    Column {
                        FilterHead("Released")
                        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = p.decades.isEmpty(), onClick = { p.decades = emptySet() }, label = { Text("Any year") })
                            recent.forEach { d ->
                                FilterChip(selected = d in p.decades, onClick = { p.decades = if (d in p.decades) p.decades - d else p.decades + d }, label = { Text("${d}s") })
                            }
                            if (older.isNotEmpty()) {
                                val on = p.decades.containsAll(older)
                                FilterChip(selected = on, onClick = { p.decades = if (on) p.decades - older else p.decades + older }, label = { Text("Older") })
                            }
                        }
                    }
                }
            }
            androidx.compose.material3.Button(
                onClick = { nav.back() },
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp).height(56.dp),
            ) { Text(if (n == 0) "Nothing fits" else "Show " + count(n)) }
        }
    }
}

@Composable
private fun FilterHead(text: String) =
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 12.dp))

/** The view, in the menu at the end of Explore's search bar, like the other tabs' sort and view. */
@Composable
private fun ColumnScope.ExploreOptions(close: () -> Unit) {
    OptionsPanel(
        ExploreSort.entries.map { it.label }, ExplorePrefs.sort.ordinal, { ExplorePrefs.sort = ExploreSort.entries[it] },
        ExploreView.entries.map { it.icon to it.label }, ExplorePrefs.view.ordinal, { ExplorePrefs.view = ExploreView.entries[it] },
    )
}

/**
 * Seen or not, and films or shows, as two chips that each open a small menu (0.27: the segmented bar was too loud
 * for a choice you rarely change). A chip is filled when it's narrowing; Reset appears once anything is.
 */
@Composable
private fun Choices() {
    val p = ExplorePrefs
    Row(
        Modifier.bleed(16.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Everything but the moods lives on the Filters page (0.38: seen-or-not and films-or-shows moved there too);
        // this chip says how many are narrowing.
        val nav = LocalNav.current
        val set = (if (p.seen != Seen.NOT_SEEN) 1 else 0) + (if (p.kind != null) 1 else 0) +
            (if (p.stop != TIME_STOPS.lastIndex && p.kind != Kind.TV) 1 else 0) + (if (p.decades.isNotEmpty()) 1 else 0)
        FilterChip(
            selected = set > 0,
            onClick = { nav.open(Route.ExploreFilters) },
            label = { Text(if (set > 0) "Filters · $set" else "Filters") },
        )
        val narrowing = p.seen != Seen.NOT_SEEN || p.kind != null || p.genres.isNotEmpty() || p.stop != TIME_STOPS.lastIndex || p.decades.isNotEmpty() || p.query.isNotBlank()
        AnimatedVisibility(narrowing, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
            TextButton(onClick = { p.reset() }) { Text("Reset") }
        }
    }
}

@Composable
private fun MenuChip(label: String, selected: Boolean, options: List<Pair<String, () -> Unit>>, current: Int) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected,
            onClick = { open = true },
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(18.dp)) },
        )
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, (text, pick) -> MenuChoice(text, i == current) { pick(); open = false } }
        }
    }
}

/**
 * The stage: one poster in the spotlight, the others turning away to either side as on a revolver's cylinder,
 * endlessly round (the last wraps to the first). Each step ticks. Tap the one in the spotlight to open it, a side
 * one to bring it round; Surprise me spins the cylinder and lands somewhere.
 */
@Composable
private fun Stage(shown: List<Found>) {
    val nav = LocalNav.current
    if (shown.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
            Text("Nothing fits", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val n = shown.size
    // A new set of titles starts a fresh cylinder, at its first title.
    key(shown.map { it.title.id }) {
        // Two titles don't loop (0.31): on a cylinder the same other poster would sit on both sides.
        val looped = n > 2
        val start = if (looped) (Int.MAX_VALUE / 2).let { it - it % n } else 0
        val pager = rememberPagerState(initialPage = start) { if (looped) Int.MAX_VALUE else n }
        val scope = rememberCoroutineScope()
        val view = androidx.compose.ui.platform.LocalView.current
        val tick = remember(view) { Tick(view) }
        // The faintest tick the phone has, at most one every 90 ms (0.32: even SegmentFrequentTick was too strong for
        // the owner).
        LaunchedEffect(pager) {
            var last = 0L
            snapshotFlow { pager.currentPage }.drop(1).collect {
                val now = android.os.SystemClock.uptimeMillis()
                if (now - last >= 90) {
                    tick()
                    last = now
                }
            }
        }
        // Sliding sideways on the title runs through the titles, one per 6 dp (0.33: the owner wanted it far more sensitive; 18 dp felt slow): the fast way through a long set
        // (0.32: no visible scrubber; the owner wanted the dots gone). Only sideways drags count, so the page
        // still scrolls up and down from here. While sliding, the facts line becomes "12 / 45".
        var sliding by remember { mutableStateOf(false) }
        val slide = Modifier.pointerInput(n, looped) {
            var acc = 0f
            var at = 0
            val step = 6.dp.toPx()
            fun go(d: Int) {
                at = if (looped) at + d else (at + d).coerceIn(0, n - 1)
                val to = at
                scope.launch { pager.scrollToPage(to) }
            }
            detectHorizontalDragGestures(
                onDragStart = { acc = 0f; at = pager.currentPage; sliding = true },
                onDragEnd = { sliding = false },
                onDragCancel = { sliding = false },
            ) { change, dx ->
                change.consume()
                acc += dx
                // Drag left for the next title, as the posters move.
                while (acc <= -step) { acc += step; go(1) }
                while (acc >= step) { acc -= step; go(-1) }
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BoxWithConstraints(Modifier.bleed(16.dp)) {
                val w = minOf(maxWidth * 0.52f, 240.dp)
                HorizontalPager(
                    state = pager,
                    pageSize = PageSize.Fixed(w),
                    contentPadding = PaddingValues(horizontal = (maxWidth - w) / 2),
                    beyondViewportPageCount = 2,
                    // A fling can carry the cylinder several posters, not just one (0.33: more sensitive).
                    flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
                        state = pager,
                        pagerSnapDistance = androidx.compose.foundation.pager.PagerSnapDistance.atMost(if (looped) 12 else n),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) { page ->
                    val f = shown[page % n]
                    Box(
                        Modifier.graphicsLayer {
                            val o = ((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(-2f, 2f)
                            val a = abs(o)
                            // Turned away and pulled in toward the middle, like chambers going round.
                            rotationY = o * 32f
                            scaleX = 1f - 0.2f * a.coerceAtMost(1.5f)
                            scaleY = scaleX
                            translationX = o * size.width * 0.18f
                            alpha = 1f - 0.45f * a.coerceAtMost(1.5f)
                            cameraDistance = 14f * density
                        },
                    ) {
                        Poster(
                            f.title, w, corner = 20.dp,
                            modifier = Modifier.clip(RoundedCornerShape(20.dp)).clickable {
                                if (page == pager.currentPage) nav.open(Route.TitlePage(f.title.id)) else scope.launch { pager.animateScrollToPage(page) }
                            },
                        )
                    }
                }
            }
            val now = shown[pager.currentPage % n]
            // A crossfade, not AnimatedContent: no size animation, so nothing below jumps or overlaps mid-scrub.
            androidx.compose.animation.Crossfade(now, Modifier.then(if (n > 1) slide else Modifier), animationSpec = tween(180), label = "spotlight") { f ->
                Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(f.title.name, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (sliding) "${pager.currentPage % n + 1} / $n" else listOfNotNull(
                            Fmt.years(f.title, short = true),
                            if (f.title.kind == Kind.MOVIE) Fmt.runtime(f.title.runtime) else f.title.seasons?.let { "$it season" + if (it == 1) "" else "s" },
                            f.score?.let { "Rated " + Scores.text(it) },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.Center) {
                FilledTonalButton(
                    onClick = {
                        // A real spin: at least once round (a few chambers for a big set), landing anywhere.
                        val steps = minOf(n, 12) + Random.nextInt(n)
                        // Scrolled by distance, not animateScrollToPage: that jumps most of a long way and only animates
                        // the end, which looks like a cut, not a spin. Then settle exactly on a poster. Two titles
                        // don't loop: just turn to the other one.
                        if (!looped) scope.launch { pager.animateScrollToPage(1 - pager.currentPage) } else scope.launch {
                            val target = pager.currentPage + steps
                            val step = pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing
                            val left = steps * step - pager.currentPageOffsetFraction * step
                            pager.animateScrollBy(left, tween(1100 + minOf(steps, 30) * 30, easing = FastOutSlowInEasing))
                            pager.animateScrollToPage(target)
                        }
                    },
                    enabled = n > 1,
                ) {
                    Icon(Icons.Rounded.Casino, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Surprise me")
                }
            }
        }
    }
}

/** A genre tile: its count, backed by one of its posters. */
internal data class Mood(val genre: String, val count: Int, val cover: Title?)

@Composable
private fun MoodTile(m: Mood, selected: Boolean, dimmed: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val grow by animateFloatAsState(if (selected) 1f else if (dimmed) 0.94f else 0.97f, spring(dampingRatio = 0.55f, stiffness = 500f), label = "mood")
    val fade by animateFloatAsState(if (dimmed) 0.55f else 1f, label = "dim")
    val ring by animateDpAsState(if (selected) 3.dp else 0.dp, label = "ring")
    val ringColor by animateColorAsState(if (selected) scheme.primary else Color.Transparent, label = "ringColor")
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier
            .width(112.dp)
            .height(148.dp)
            .scale(grow)
            .graphicsLayer { alpha = fade }
            .clip(shape)
            .background(scheme.surfaceContainerHigh)
            .border(ring, ringColor, shape)
            .clickable(onClick = onClick),
    ) {
        if (m.cover != null) Poster(m.cover, 112.dp, corner = 0.dp, showName = false)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.4f to Color.Black.copy(alpha = 0.15f), 1f to Color.Black.copy(alpha = 0.85f))))
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Text(m.genre, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${m.count}", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
        }
        AnimatedVisibility(selected, Modifier.align(Alignment.TopEnd).padding(8.dp), enter = scaleIn(spring(dampingRatio = 0.5f)) + fadeIn(), exit = scaleOut() + fadeOut()) {
            Box(Modifier.size(24.dp).clip(CircleShape).background(scheme.primary), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, "Picked", tint = scheme.onPrimary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** A poster in the results: seen ones wear their score. */
@Composable
private fun FoundCell(f: Found, modifier: Modifier, onClick: () -> Unit) {
    // Rounded on top like the poster, barely at the bottom, with room under the year line: a 12 dp corner there
    // used to clip the show mark at the start of the line.
    Column(modifier.clip(RoundedCornerShape(12.dp, 12.dp, 6.dp, 6.dp)).clickable(onClick = onClick).padding(bottom = 6.dp)) {
        CellPoster(f.title, badge = f.score?.let { s -> { Badge(Scores.text(s)) } })
        Text(f.title.name, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        YearLine(f.title, extra = Fmt.runtime(f.title.runtime).takeIf { f.title.kind == Kind.MOVIE })
    }
}

/** Reaches [by] past the list's side padding on both ends, so a row of tiles scrolls from edge to edge. */
private fun Modifier.bleed(by: androidx.compose.ui.unit.Dp) = layout { m, c ->
    val extra = (by * 2).roundToPx()
    val p = m.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra))
    layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
}
