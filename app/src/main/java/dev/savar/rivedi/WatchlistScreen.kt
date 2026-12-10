@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ViewHeadline
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.random.Random

/** How the watchlist is ordered. Names are saved in prefs: never rename one. */
enum class ListSort(val label: String) {
    ADDED_NEW("Recently added"),
    ADDED_OLD("First added"),
    TITLE("Title, A to Z"),
    YEAR_NEW("Newest release"),
    YEAR_OLD("Oldest release"),
    SHORTEST("Shortest first"),
}

/**
 * How the watchlist is laid out: one line per title (Compact, the default: a watchlist is a herd that only grows),
 * a row with its poster, or posters three or two across. Names are saved: never rename one.
 */
enum class ListView(val label: String, val columns: Int, val icon: ImageVector) {
    COMPACT("Compact", 1, Icons.Rounded.ViewHeadline),
    LIST("List", 1, Icons.AutoMirrored.Rounded.ViewList),
    GRID("Grid", 3, Icons.Rounded.Apps),
    LARGE("Large", 2, Icons.Rounded.GridView),
}

/** The watchlist's search and filters (kept while the app is open), sort and view (kept across launches). */
object WatchlistPrefs {
    var query by mutableStateOf("")
    var picks by mutableStateOf<Picks>(emptyMap())
    var sort by mutableStateOf(ListSort.ADDED_NEW)
        private set
    var view by mutableStateOf(ListView.LIST)
        private set
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE)
        sort = ListSort.entries.firstOrNull { it.name == p.getString("sort", null) } ?: ListSort.ADDED_NEW
        // Posters by default (0.24): on a watchlist you need them to remember what a film is. "layout" since 0.23.
        view = ListView.entries.firstOrNull { it.name == p.getString("layout", null) } ?: ListView.LIST
    }

    fun set(ctx: Context, sort: ListSort = this.sort, view: ListView = this.view) {
        loaded = true
        this.sort = sort
        this.view = view
        ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE).edit().putString("sort", sort.name).putString("layout", view.name).apply()
    }
}

/** Everything a watchlist title can be filtered by. */
internal fun titleKeys(t: Title, facet: String): Collection<String> = when (facet) {
    "kind" -> listOf(t.kind.name)
    "genre" -> Genres.of(t)
    "decade" -> listOfNotNull(decade(t.year))
    "length" -> listOfNotNull(Length.of(t)?.name)
    "credit" -> t.credit.split(",", " and ").map { it.trim() }.filter { it.isNotEmpty() }
    else -> emptyList()
}

internal fun titleText(t: Title): List<String> = listOf(t.name, t.credit) + t.genres + listOfNotNull(t.year?.toString())

/**
 * Pinned titles first (most recently pinned on top), then the rest sorted and cut into headed sections where the
 * order has natural groups (months added, decades).
 */
internal fun sections(all: List<Title>, sort: ListSort, today: LocalDate = LocalDate.now()): List<Pair<String?, List<Title>>> {
    val pinned = all.filter { it.pinnedAt != null }.sortedByDescending { it.pinnedAt }
    val rest = grouped(all.filter { it.pinnedAt == null }, sort, today)
    if (pinned.isEmpty()) return rest
    // An unheaded rest would read as part of the pinned group.
    return listOf("Pinned" to pinned) + rest.map { (h, list) -> (h ?: "Everything else") to list }
}

internal fun sorted(titles: List<Title>, sort: ListSort): List<Title> {
    // By name first, then a stable sort on the real key: ties stay alphabetical, and names are folded once.
    val byName = titles.sortedByName { it.name }
    return when (sort) {
        ListSort.ADDED_NEW -> titles.sortedByDescending { it.watchlistAt ?: 0 }
        ListSort.ADDED_OLD -> titles.sortedBy { it.watchlistAt ?: 0 }
        ListSort.TITLE -> byName
        ListSort.YEAR_NEW -> byName.sortedByDescending { it.year ?: Int.MIN_VALUE }
        ListSort.YEAR_OLD -> byName.sortedBy { it.year ?: Int.MAX_VALUE }
        ListSort.SHORTEST -> byName.sortedBy { it.runtime ?: Int.MAX_VALUE }
    }
}

private fun grouped(titles: List<Title>, sort: ListSort, today: LocalDate): List<Pair<String?, List<Title>>> {
    if (titles.isEmpty()) return emptyList()
    val list = sorted(titles, sort)
    val key: ((Title) -> String)? = when (sort) {
        ListSort.ADDED_NEW, ListSort.ADDED_OLD -> { t -> monthHeading(t.watchlistAt, today) }
        ListSort.YEAR_NEW, ListSort.YEAR_OLD -> { t -> decade(t.year) ?: "Year unknown" }
        else -> null
    }
    if (key == null) return listOf(null to list)
    val out = mutableListOf<Pair<String?, MutableList<Title>>>()
    list.forEach { t ->
        val k = key(t)
        if (out.lastOrNull()?.first == k) out.last().second += t else out += k to mutableListOf(t)
    }
    return out
}

/** Before 2001: not a real date (very old data or tests stored an order, not a time). */
private const val SANE = 978_307_200_000L

/** "This month", "Last month", "October", "October 2025". */
internal fun monthHeading(at: Long?, today: LocalDate): String {
    if (at == null || at < SANE) return "Earlier"
    val d = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    val m = YearMonth.from(d)
    val now = YearMonth.from(today)
    return when {
        m == now -> "This month"
        m == now.minusMonths(1) -> "Last month"
        m.year == now.year -> m.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
        else -> m.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + m.year
    }
}

@Composable
fun WatchlistScreen(onAdd: () -> Unit) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    remember { WatchlistPrefs.load(ctx) }
    val view = WatchlistPrefs.view
    val sort = WatchlistPrefs.sort
    val picks = WatchlistPrefs.picks
    val query = WatchlistPrefs.query
    val (all, shown, facets) = rememberWatchlistFilter()
    val groups = remember(shown, sort) { sections(shown, sort) }
    val filtering = picks.active().isNotEmpty() || query.isNotBlank()
    // The button folds to its icon while you scroll down, like Gmail's Compose.
    val fab = rememberFabState()
    Box(Modifier.fillMaxSize().nestedScroll(fab.connection)) {
        Page(
            "Watchlist",
            actions = { if (all.isNotEmpty()) IconButton(onClick = { nav.open(Route.WhatToWatch) }) { Icon(Icons.Rounded.Casino, "What to watch") } },
        ) { pad ->
            Box(Modifier.fillMaxSize().padding(pad)) {
                val list = rememberLazyListState()
                val marks = remember { MarksRef() }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = list,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp),
                ) {
                    val ix = Indexer(this)
                    marks.marks = ix.marks
                    if (all.isEmpty()) {
                        ix.item("empty") {
                            Empty(
                                Icons.Rounded.BookmarkAdd,
                                "Nothing to watch yet",
                                "Keep the films and shows you mean to get to. Logging one takes it off the list.",
                                "Add a title",
                                onAdd,
                            )
                        }
                        return@LazyColumn
                    }
                    ix.item("search") {
                        SearchField(
                            WatchlistPrefs.query, { WatchlistPrefs.query = it }, "Search ${all.size} titles", Modifier.padding(top = 4.dp, bottom = 8.dp),
                            filtering = picks.active().isNotEmpty(), onFilter = { nav.open(Route.WatchlistFilter) },
                        )
                    }
                    ix.item("active") { ActiveFilters(facets, picks) { WatchlistPrefs.picks = it } }
                    if (filtering) ix.item("result") { ResultLine(shown.size, all.size, "titles") }
                    groups.forEach { (heading, titles) ->
                        if (heading != null) {
                            ix.header("h:$heading", heading) {
                                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = 4.dp, top = 12.dp, bottom = 10.dp)) {
                                    Text(heading, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        } else {
                            ix.item("pad:$heading") { Spacer(Modifier.height(8.dp)) }
                        }
                        // Sorted by title, each row marks its first letter, so the scrollbar's bubble reads A to Z.
                        val letter: ((Title) -> String?)? = if (heading == null && sort == ListSort.TITLE) { t -> initial(t.name) } else null
                        // Rows sit in one Material list group (big corners at its ends, small between, 2 dp apart).
                        // Pinned titles keep their poster whatever the layout: they're the ones that stand out.
                        val rowView = when {
                            heading == "Pinned" && view == ListView.COMPACT -> ListView.LIST
                            else -> view
                        }
                        if (rowView == ListView.COMPACT || rowView == ListView.LIST) {
                            titles.forEachIndexed { i, t ->
                                if (letter != null) {
                                    val l = letter(t)
                                    if (l != null && (i == 0 || letter(titles[i - 1]) != l)) ix.mark(l)
                                }
                                ix.item(t.id) {
                                    WatchlistItem(t, rowView, Modifier.padding(bottom = if (i == titles.lastIndex) 0.dp else ListGap), groupShape(i, titles.size))
                                }
                            }
                        } else {
                            ix.grid(titles, view.columns, { it.id }, gap = 16.dp, hgap = 12.dp, mark = letter) { t, m -> WatchlistItem(t, view, m) }
                        }
                    }
                }
                FastScroller(list, { marks.marks.at(it) })
            }
        }
        if (all.isNotEmpty()) {
            FoldingFab(
                expanded = fab.expanded,
                icon = Icons.Rounded.Add,
                text = "Add",
                onClick = onAdd,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }
}

/** What the Watchlist shows: the whole list, what passes the search and filters, and the filters with their options. */
internal data class WatchlistShown(val all: List<Title>, val shown: List<Title>, val facets: List<Facet>)

/** The Watchlist's search and filters applied; shared by the Watchlist and its filter page so both count the same. */
@Composable
internal fun rememberWatchlistFilter(): WatchlistShown {
    val all = Store.watchlist()
    val picks = WatchlistPrefs.picks
    val query = WatchlistPrefs.query
    val hay = remember(all) { all.associate { it.id to haystack(titleText(it)) } }
    val shown = remember(all, picks, query) {
        val q = Query(query)
        all.narrow(picks, ::titleKeys).let { l -> if (q.blank) l else l.filter { q.hits(hay[it.id].orEmpty()) } }
    }
    val facets = remember(all, picks) {
        listOf(
            facetOf("kind", "Show", all, picks, ::titleKeys, { k -> Kind.entries.firstOrNull { it.name == k }?.plural ?: k }, compareBy<Facet.Option> { it.key }),
            facetOf("genre", "Genre", all, picks, ::titleKeys),
            facetOf("length", "Length", all, picks, ::titleKeys, { k -> Length.entries.firstOrNull { it.name == k }?.label ?: k }, compareBy<Facet.Option> { o -> Length.entries.indexOfFirst { it.name == o.key } }),
        )
    }
    return WatchlistShown(all, shown, facets)
}

/** The Watchlist's filter page: filters, then order and layout. */
@Composable
fun WatchlistFilterPage() {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    remember { WatchlistPrefs.load(ctx) }
    val f = rememberWatchlistFilter()
    FilterPage(f.facets, WatchlistPrefs.picks, { WatchlistPrefs.picks = it }, f.shown.size, if (f.shown.size == 1) "title" else "titles", onBack = { nav.back() }) {
        ChoiceRow("Sort by", ListSort.entries, WatchlistPrefs.sort, { it.label }) { WatchlistPrefs.set(ctx, sort = it) }
        ViewChoice(ListView.entries, WatchlistPrefs.view, { it.label }, { it.icon }) { WatchlistPrefs.set(ctx, view = it) }
    }
}

/** A tile or row with a long-press menu: pin to the top (or unpin), or take it off the watchlist. */
@Composable
private fun WatchlistItem(t: Title, view: ListView, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp)) {
    val nav = LocalNav.current
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val onClick = { nav.open(Route.TitlePage(t.id)) }
    val onLong = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true }
    Box(modifier) {
        when (view) {
            ListView.COMPACT -> CompactTitleRow(t, shape, onClick, onLong)
            ListView.LIST -> TitleRow(t, shape, onClick, onLong)
            else -> PosterTile(t, view, onClick, onLong)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            val pinned = t.pinnedAt != null
            DropdownMenuItem(
                text = { Text(if (pinned) "Unpin" else "Pin to top") },
                leadingIcon = { Icon(Icons.Rounded.PushPin, null) },
                onClick = { menu = false; Store.setPinned(t.id, !pinned) },
            )
            DropdownMenuItem(
                text = { Text("Remove from watchlist") },
                leadingIcon = { Icon(Icons.Rounded.BookmarkRemove, null) },
                onClick = { menu = false; Store.setWatchlist(t.id, false) },
            )
        }
    }
}

/** A poster tile with its title and the year line under it. The ripple stays inside the rounded shape. */
@Composable
private fun PosterTile(t: Title, view: ListView, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        CellPoster(t, corner = 12.dp, badge = if (t.pinnedAt != null) ({ Badge(icon = Icons.Rounded.PushPin, desc = "Pinned") }) else null)
        Spacer(Modifier.height(6.dp))
        Text(
            t.name,
            style = if (view == ListView.LARGE) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        YearLine(t, Modifier.padding(top = 2.dp, bottom = 4.dp))
    }
}

/**
 * A title in the list as its own pill: poster, name, and one quiet line. Films show only their year; shows their
 * run and seasons ("2013 – 2016 · 4 seasons"). Director, runtime and when you added it live on the title page.
 */
@Composable
private fun TitleRow(t: Title, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit, onLongClick: () -> Unit) {
    Pill(onClick = onClick, shape = shape, onLongClick = onLongClick) {
        Poster(t, 52.dp, corner = 12.dp, showName = false)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            YearLine(t, extra = if (t.kind == Kind.TV) t.seasons?.let { "$it season" + if (it == 1) "" else "s" } else null)
        }
        if (t.pinnedAt != null) {
            Spacer(Modifier.width(8.dp))
            Badge(icon = Icons.Rounded.PushPin, desc = "Pinned")
        }
    }
}

/**
 * One line per title, for a list that only grows: the name, and the year (a show's run) on the right. Long-press
 * for pin and remove, as everywhere.
 */
@Composable
private fun CompactTitleRow(t: Title, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit, onLongClick: () -> Unit) {
    Pill(onClick = onClick, shape = shape, onLongClick = onLongClick, padding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
        Text(t.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(Fmt.compactFacts(t), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        if (t.pinnedAt != null) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.PushPin, "Pinned", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** How much time you have tonight, for [WhatToWatchPage]. */
internal enum class TimeFit(val label: String) {
    ANY("Any length"), SHORT("Under 2h"), MID("Up to 3h"), LONG("Over 3h"), EPISODE("A show");

    fun fits(t: Title): Boolean = when (this) {
        ANY -> true
        SHORT -> Length.of(t) == Length.SHORT
        MID -> Length.of(t) == Length.SHORT || Length.of(t) == Length.MID
        LONG -> Length.of(t) == Length.LONG
        EPISODE -> t.kind == Kind.TV
    }
}

/**
 * "What should I watch?": say how long you've got and what you're in the mood for, and the watchlist offers three
 * that fit. Shuffle for three more, or let it pick one and open it.
 */
@Composable
fun WhatToWatchPage() {
    val nav = LocalNav.current
    val all = Store.watchlist()
    var time by remember { mutableStateOf(TimeFit.ANY) }
    var genre by remember { mutableStateOf<String?>(null) }
    var seed by remember { mutableIntStateOf(Random.nextInt()) }
    val genres = remember(all) { all.flatMap { Genres.of(it) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(10).map { it.key } }
    val pool = all.filter { time.fits(it) && (genre == null || genre in Genres.of(it)) }
    val offer = remember(pool, seed) { pool.shuffled(Random(seed)).take(3) }
    Page("What to watch", onBack = { nav.back() }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            ChoiceRow("Time", TimeFit.entries, time, { it.label }) { time = it }
            if (genres.size > 1) ChoiceRow("In the mood for", listOf<String?>(null) + genres, genre, { it ?: "Anything" }) { genre = it }
            if (offer.isEmpty()) {
                Text("Nothing on your watchlist fits that.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("${pool.size} ${if (pool.size == 1) "fits" else "fit"}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    offer.forEach { t ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { nav.replace(Route.TitlePage(t.id)) }) {
                            CellPoster(t)
                            Text(t.name, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start, modifier = Modifier.padding(top = 6.dp))
                            YearLine(t, extra = Fmt.runtime(t.runtime).takeIf { t.kind == Kind.MOVIE })
                        }
                    }
                    repeat(3 - offer.size) { Spacer(Modifier.weight(1f)) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onClick = { seed++ }, enabled = pool.size > 3, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Shuffle, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Shuffle")
                    }
                    Button(onClick = { nav.replace(Route.TitlePage(pool.random(Random(seed + 1)).id)) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Casino, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Pick one")
                    }
                }
            }
        }
    }
}
