@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.runtime.derivedStateOf
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.rounded.Tv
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

/**
 * How the watchlist is ordered (0.41: three sorts, the owner's rule; A–Z, First added, Shortest, Metascore and
 * Tomatoes went: search covers names, Tonight's time chip covers length, and the critics' scores only fill in once
 * details load). Release year is one sort that flips between newest and oldest. Names are saved in prefs: never
 * rename one; a removed one reads as Recently added.
 */
/** [short] is what the search bar's capsule says. */
enum class ListSort(val label: String, val short: String) {
    ADDED_NEW("Recently added", "Recent"),
    IMDB("Top rated", "Top rated"),
    // 0.51: tapping Recently added again flips it, as the year does.
    ADDED_OLD("Oldest added", "Oldest added"),
    YEAR_NEW("Newest first", "Newest"),
    YEAR_OLD("Oldest first", "Oldest"),
}

/** The three sorts the panel shows; the year pill flips direction when tapped again. */
internal val LIST_SORTS = listOf(ListSort.ADDED_NEW, ListSort.IMDB, ListSort.YEAR_NEW)

/** Tapping sort pill [i]: the added and year pills flip direction when they're already the sort. */
internal fun nextListSort(current: ListSort, i: Int): ListSort = when {
    i == 0 && current == ListSort.ADDED_NEW -> ListSort.ADDED_OLD
    i == 0 && current == ListSort.ADDED_OLD -> ListSort.ADDED_NEW
    i == 2 && current == ListSort.YEAR_NEW -> ListSort.YEAR_OLD
    i == 2 && current == ListSort.YEAR_OLD -> ListSort.YEAR_NEW
    else -> LIST_SORTS[i]
}


/**
 * How the watchlist is laid out (0.41: two views): a row with a small poster (List, the default: you haven't seen
 * these, so the poster helps you recall them), or posters two across. Names are saved: never rename one; LARGE is
 * shown as Posters, and a saved COMPACT or GRID reads as List.
 */
enum class ListView(val label: String, val columns: Int, val icon: ImageVector) {
    LIST("List", 1, Icons.AutoMirrored.Rounded.ViewList),
    LARGE("Posters", 2, Icons.Rounded.GridView),
}

/**
 * The watchlist's search and filters (kept while the app is open), and per segment (0.76: Films | Shows) its sort and
 * view (kept across launches). The segment opens on Films each launch; the films' prefs keep their old keys.
 */
object WatchlistPrefs {
    var query by mutableStateOf("")
    var picks by mutableStateOf<Picks>(emptyMap())
    /** Which list you're looking at (0.76): films (the default) or shows. Not a view or a sort. */
    var segment by mutableStateOf(Kind.MOVIE)
    private var sorts by mutableStateOf(mapOf(Kind.MOVIE to ListSort.ADDED_NEW, Kind.TV to ListSort.ADDED_NEW))
    private var views by mutableStateOf(mapOf(Kind.MOVIE to ListView.LIST, Kind.TV to ListView.LIST))
    val sort: ListSort get() = sorts.getValue(segment)
    val view: ListView get() = views.getValue(segment)
    fun sortOf(k: Kind): ListSort = sorts.getValue(k)
    fun viewOf(k: Kind): ListView = views.getValue(k)
    private var loaded = false

    private fun suffix(k: Kind) = if (k == Kind.TV) "_tv" else ""

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE)
        sorts = Kind.entries.associateWith { k -> ListSort.entries.firstOrNull { it.name == p.getString("sort" + suffix(k), null) } ?: ListSort.ADDED_NEW }
        // A row with a poster by default: on a watchlist you need it to remember what a film is. "layout" since 0.23.
        views = Kind.entries.associateWith { k -> ListView.entries.firstOrNull { it.name == p.getString("layout" + suffix(k), null) } ?: ListView.LIST }
    }

    /** Sets the current segment's sort and view. */
    fun set(ctx: Context, sort: ListSort = this.sort, view: ListView = this.view) {
        loaded = true
        sorts = sorts + (segment to sort)
        views = views + (segment to view)
        ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE).edit()
            .putString("sort" + suffix(segment), sort.name).putString("layout" + suffix(segment), view.name).apply()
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
        ListSort.YEAR_NEW -> byName.sortedByDescending { it.year ?: Int.MIN_VALUE }
        ListSort.YEAR_OLD -> byName.sortedBy { it.year ?: Int.MAX_VALUE }
        ListSort.IMDB -> byName.sortedByDescending { Critics.imdb(it) ?: -1.0 }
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
fun WatchlistScreen(onAdd: () -> Unit, onPast: () -> Unit) {
    val ctx = LocalContext.current
    remember { WatchlistPrefs.load(ctx) }
    val query = WatchlistPrefs.query
    val segment = WatchlistPrefs.segment
    val any = Store.watchlist().isNotEmpty()
    // The pill's thumb lives out here, above both segments' lists, so it slides across instead of jumping (0.79).
    val pill = rememberSlidePillState()
    // Each segment keeps its own scroll position (and its list manners) while you flip between them.
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val searching = query.isNotBlank()
    // The search bar moves with the list and the button folds to its icon while it's gone, as in Gmail (0.73).
    val fab = rememberQuickBarState()
    Box(Modifier.fillMaxSize().nestedScroll(fab.connection)) {
        val nav = LocalNav.current
        // Tonight opens as its own page (0.42: the List | Tonight switch is gone); back returns here.
        Page("Watchlist", serif = true, actions = {
            if (any) {
                FilledTonalButton(onClick = { ExplorePrefs.opened(); nav.open(Route.Tonight) }, contentPadding = PaddingValues(start = 12.dp, end = 16.dp), modifier = Modifier.height(36.dp)) {
                    Icon(Icons.Rounded.Theaters, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Tonight")
                }
            }
            TabMenu(onPast)
        }) { pad ->
            // Switching Films | Shows crossfades the lists (0.79, 150 ms); each keeps its own scroll position.
            Box(Modifier.fillMaxSize().padding(pad)) { androidx.compose.animation.Crossfade(segment, animationSpec = androidx.compose.animation.core.tween(150), label = "segment") { seg -> holder.SaveableStateProvider(seg.name) {
                val view = WatchlistPrefs.viewOf(seg)
                val sort = WatchlistPrefs.sortOf(seg)
                val (all, shown) = rememberWatchlistSearch(seg)
                val groups = remember(shown, sort) { sections(shown, sort) }
                val list = rememberLazyListState()
                val marks = remember { MarksRef() }
                ListManners(list, "${sort.name}/${view.name}", query) { WatchlistPrefs.query = "" }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = list,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp, top = if (!any) 0.dp else QuickBarSpace),
                ) {
                    val ix = Indexer(this)
                    marks.marks = ix.marks
                    if (!any) {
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
                    // Films | Shows (0.76): which list you're looking at, not a view or a sort.
                    // A compact pill (0.78: the full-width segmented row was too bold), with each list's count.
                    ix.item("segments") {
                        val whole = Store.watchlist()
                        val counts = remember(whole) { whole.groupingBy { it.kind }.eachCount() }
                        SlidePill(
                            pill, listOf(Kind.MOVIE, Kind.TV), segment,
                            { (if (it == Kind.TV) "Shows" else "Films") to (counts[it] ?: 0).toString() },
                            Modifier.padding(start = CONTENT_INSET, top = 4.dp, bottom = 4.dp),
                        ) { WatchlistPrefs.segment = it }
                    }
                    if (all.isEmpty()) {
                        ix.item("none") {
                            Text(
                                if (seg == Kind.TV) "No shows on your watchlist" else "No films on your watchlist",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = CONTENT_INSET, top = 24.dp),
                            )
                        }
                        return@LazyColumn
                    }
                    if (searching) ix.item("result") { ResultLine(shown.size, all.size, "titles") }
                    groups.forEach { (heading, titles) ->
                        if (heading != null) {
                            ix.header("h:$heading", heading) {
                                // List headings at CONTENT_INSET (over the row posters); Posters headings flush with the grid (0.78).
                                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = if (view == ListView.LARGE) GRID_INSET else CONTENT_INSET, top = 12.dp, bottom = 10.dp)) {
                                    Text(heading, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        } else {
                            ix.item("pad:$heading") { Spacer(Modifier.height(8.dp)) }
                        }
                        // Rows sit in one Material list group (big corners at its ends, small between, 2 dp apart).
                        if (view == ListView.LIST) {
                            titles.forEachIndexed { i, t ->
                                ix.item(t.id) {
                                    WatchlistItem(t, view, Modifier.padding(bottom = if (i == titles.lastIndex) 0.dp else ListGap), groupShape(i, titles.size))
                                }
                            }
                        } else {
                            ix.grid(titles, view.columns, { it.id }, gap = 16.dp, hgap = 12.dp) { t, m -> WatchlistItem(t, view, m) }
                        }
                    }
                }
                FastScroller(list, { marks.marks.at(it) })
                // The search bar rides over the list, moving with it 1:1 (0.73; 0.42 slid it in and out on a trigger).
                if (any) {
                    val atTop by remember { derivedStateOf { !list.canScrollBackward } }
                    QuickReturnBar(fab, pinned = atTop || searching) {
                        SearchField(
                            WatchlistPrefs.query, { WatchlistPrefs.query = it }, "Search ${all.size} " + if (seg == Kind.TV) (if (all.size == 1) "show" else "shows") else (if (all.size == 1) "film" else "films"),
                            options = { close -> WatchlistOptions(close) },
                            optionsLabel = sort.short,
                        )
                    }
                }
            } } }
        }
        if (any) {
            FoldingFab(
                expanded = fab.fabExpanded,
                icon = Icons.Rounded.Add,
                text = "Add",
                onClick = onAdd,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }
}

/** What the Watchlist shows: the segment's list, what passes the search, and whether the watchlist has anything. */
internal data class WatchlistShown(val all: List<Title>, val shown: List<Title>, val any: Boolean = all.isNotEmpty())

/** The Watchlist's search. Filters moved to Explore in 0.25; ones saved by older versions are never applied. */
@Composable
internal fun rememberWatchlistSearch(segment: Kind = WatchlistPrefs.segment): WatchlistShown {
    val whole = Store.watchlist()
    val all = remember(whole, segment) { whole.filter { it.kind == segment } }
    val query = WatchlistPrefs.query
    val hay = remember(all) { all.associate { it.id to haystack(titleText(it)) } }
    val shown = remember(all, query) {
        val q = Query(query)
        if (q.blank) all else all.filter { q.hits(hay[it.id].orEmpty()) }
    }
    return WatchlistShown(all, shown, whole.isNotEmpty())
}

/** The Watchlist's sort and view, in the menu at the end of its search bar. */
@Composable
internal fun ColumnScope.WatchlistOptions(close: () -> Unit) {
    val ctx = LocalContext.current
    val cur = WatchlistPrefs.sort
    OptionsPanel(
        listOf(
            if (cur == ListSort.ADDED_OLD) "Oldest added ↑" else "Recently added ↓",
            "Top rated",
            if (cur == ListSort.YEAR_OLD) "Oldest first ↑" else "Newest first ↓",
        ),
        when (cur) { ListSort.YEAR_OLD -> 2; ListSort.ADDED_OLD -> 0; else -> LIST_SORTS.indexOf(cur).coerceAtLeast(0) },
        { WatchlistPrefs.set(ctx, sort = nextListSort(WatchlistPrefs.sort, it)) },
        ListView.entries.map { it.icon to it.label }, WatchlistPrefs.view.ordinal, { WatchlistPrefs.set(ctx, view = ListView.entries[it]) },
    )
}

/** A tile or row with a long-press menu: pin to the top (or unpin), or take it off the watchlist. */
@Composable
private fun WatchlistItem(t: Title, view: ListView, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp)) {
    val nav = LocalNav.current
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val onClick = { nav.open(Route.TitlePage(t.id, from = "w:" + t.id)) }
    val onLong = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true }
    Box(modifier) {
        when (view) {
            ListView.LIST -> TitleRow(t, shape, onClick, onLong)
            ListView.LARGE -> PosterTile(t, view, onClick, onLong)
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
        CellPoster(t, corner = 12.dp, shared = "w:" + t.id, badge = if (t.pinnedAt != null) ({ Badge(icon = Icons.Rounded.PushPin, desc = "Pinned", accent = true) }) else null)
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
    // The poster starts at CONTENT_INSET (0.77), under the heading, like the Diary's dates.
    Pill(onClick = onClick, shape = shape, onLongClick = onLongClick, padding = PaddingValues(start = CONTENT_INSET, end = 16.dp, top = 12.dp, bottom = 12.dp)) {
        Poster(t, 52.dp, corner = 12.dp, showName = false, shared = "w:" + t.id)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            YearLine(t, extra = if (t.kind == Kind.TV) t.seasons?.let { "$it season" + if (it == 1) "" else "s" } else null)
        }
        if (t.pinnedAt != null) {
            Spacer(Modifier.width(8.dp))
            Badge(icon = Icons.Rounded.PushPin, desc = "Pinned", accent = true)
        }
    }
}

