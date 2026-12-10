@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import android.content.Context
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

/** How the watchlist is laid out: rows, or posters two, three or four across. Names are saved: never rename one. */
enum class ListView(val label: String, val columns: Int, val icon: ImageVector) {
    LIST("List", 1, Icons.AutoMirrored.Rounded.ViewList),
    LARGE("Large", 2, Icons.Rounded.GridView),
    GRID("Grid", 3, Icons.Rounded.ViewModule),
    DENSE("Dense", 4, Icons.Rounded.Apps),
}

/** Sections the watchlist can be cut into, each one foldable. Names are saved: never rename one. */
enum class ListGroup(val label: String) {
    NONE("None"), ADDED("Date added"), GENRE("Genre"), DECADE("Decade"), KIND("Type"), LENGTH("Length"),
}

/** The watchlist's search, filters, sort, grouping and view: sort, grouping and view kept across launches. */
object WatchlistPrefs {
    var query by mutableStateOf("")
    var picks by mutableStateOf<Picks>(emptyMap())
    var sort by mutableStateOf(ListSort.ADDED_NEW)
        private set
    var view by mutableStateOf(ListView.GRID)
        private set
    var group by mutableStateOf(ListGroup.ADDED)
        private set
    val folds = Folds("watchlist")
    private var loaded = false

    fun load(ctx: Context) {
        folds.load(ctx)
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE)
        sort = ListSort.entries.firstOrNull { it.name == p.getString("sort", null) } ?: ListSort.ADDED_NEW
        view = ListView.entries.firstOrNull { it.name == p.getString("view", null) } ?: ListView.GRID
        group = ListGroup.entries.firstOrNull { it.name == p.getString("group", null) } ?: defaultGroup(sort)
    }

    fun set(ctx: Context, sort: ListSort = this.sort, view: ListView = this.view, group: ListGroup = this.group) {
        loaded = true
        this.sort = sort
        this.view = view
        this.group = group
        ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE).edit()
            .putString("sort", sort.name).putString("view", view.name).putString("group", group.name).apply()
    }
}

/** The sections each order brought before grouping was its own choice (0.19): months for dates, decades for years. */
internal fun defaultGroup(sort: ListSort): ListGroup = when (sort) {
    ListSort.ADDED_NEW, ListSort.ADDED_OLD -> ListGroup.ADDED
    ListSort.YEAR_NEW, ListSort.YEAR_OLD -> ListGroup.DECADE
    else -> ListGroup.NONE
}

/** Everything a watchlist title can be filtered by. */
internal fun titleKeys(t: Title, facet: String): Collection<String> = when (facet) {
    "kind" -> listOf(t.kind.name)
    "genre" -> t.genres
    "decade" -> listOfNotNull(decade(t.year))
    "length" -> listOfNotNull(Length.of(t)?.name)
    "credit" -> t.credit.split(",", " and ").map { it.trim() }.filter { it.isNotEmpty() }
    else -> emptyList()
}

internal fun titleText(t: Title): List<String> = listOf(t.name, t.credit) + t.genres + listOfNotNull(t.year?.toString())

/**
 * Pinned titles first (most recently pinned on top), then the rest sorted, cut into [group]'s sections. With no
 * grouping the rest is one unheaded section.
 */
internal fun sections(all: List<Title>, sort: ListSort, today: LocalDate = LocalDate.now(), group: ListGroup = defaultGroup(sort)): List<Pair<String?, List<Title>>> {
    val pinned = all.filter { it.pinnedAt != null }.sortedByDescending { it.pinnedAt }
    val rest = grouped(all.filter { it.pinnedAt == null }, sort, group, today)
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

private fun grouped(titles: List<Title>, sort: ListSort, group: ListGroup, today: LocalDate): List<Pair<String?, List<Title>>> {
    if (titles.isEmpty()) return emptyList()
    val list = sorted(titles, sort)
    return when (group) {
        ListGroup.NONE -> listOf(null to list)
        // Months in the order you added (newest first unless sorted oldest first).
        ListGroup.ADDED -> {
            val old = sort == ListSort.ADDED_OLD
            list.groupBy { monthHeading(it.watchlistAt, today) }.toList()
                .sortedBy { (_, ts) -> ts.maxOf { it.watchlistAt ?: 0 }.let { if (old) it else -it } }
        }
        ListGroup.DECADE -> {
            val old = sort == ListSort.YEAR_OLD
            list.groupBy { decade(it.year) ?: "Year unknown" }.toList()
                .sortedBy { (k, _) -> k.removeSuffix("s").toIntOrNull()?.let { if (old) it else -it } ?: Int.MAX_VALUE }
        }
        // Each title under its first genre, so it appears once: the biggest genres first.
        ListGroup.GENRE -> list.groupBy { it.genres.firstOrNull() ?: "No genre" }.toList()
            .sortedWith(compareBy<Pair<String, List<Title>>> { it.first == "No genre" }.thenByDescending { it.second.size }.thenBy { it.first })
        ListGroup.KIND -> list.groupBy { it.kind }.toList().sortedBy { it.first.ordinal }.map { (k, ts) -> k.plural to ts }
        ListGroup.LENGTH -> list.groupBy { Length.of(it) }.toList()
            .sortedBy { (l, _) -> l?.ordinal?.let { if (l == Length.UNKNOWN) 9 else it } ?: 5 }
            .map { (l, ts) -> (l?.label ?: "Shows") to ts }
    }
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
    remember { WatchlistPrefs.load(ctx) }
    val all = Store.watchlist()
    var options by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    val view = WatchlistPrefs.view
    val sort = WatchlistPrefs.sort
    val group = WatchlistPrefs.group
    val picks = WatchlistPrefs.picks
    val query = WatchlistPrefs.query
    val folds = WatchlistPrefs.folds
    val hay = remember(all) { all.associate { it.id to haystack(titleText(it)) } }
    val shown = remember(all, picks, query) {
        val q = Query(query)
        all.narrow(picks, ::titleKeys).let { l -> if (q.blank) l else l.filter { q.hits(hay[it.id].orEmpty()) } }
    }
    val facets = remember(all, picks) {
        listOf(
            facetOf("kind", "Type", all, picks, ::titleKeys, { k -> Kind.entries.firstOrNull { it.name == k }?.plural ?: k }, compareBy<Facet.Option> { it.key }),
            facetOf("genre", "Genre", all, picks, ::titleKeys),
            facetOf("decade", "Decade", all, picks, ::titleKeys, order = newestDecade),
            facetOf("length", "Length", all, picks, ::titleKeys, { k -> Length.entries.firstOrNull { it.name == k }?.label ?: k }, compareBy<Facet.Option> { o -> Length.entries.indexOfFirst { it.name == o.key } }),
            facetOf("credit", "Director", all, picks, ::titleKeys),
        )
    }
    val groups = remember(shown, sort, group) {
        sections(shown, sort, group = group).flatMap { (h, ts) ->
            // Sorted by title with no sections: a letter heading for each initial, so the scrollbar jumps A to Z.
            if (h == null && sort == ListSort.TITLE) ts.groupBy { initial(it.name) }.toList() else listOf(h to ts)
        }
    }
    val filtering = picks.active().isNotEmpty() || query.isNotBlank()
    val fab = rememberFabState()
    Box(Modifier.fillMaxSize().nestedScroll(fab.connection)) {
        Page(
            "Watchlist",
            actions = {
                if (all.isNotEmpty()) IconButton(onClick = { picker = true }) { Icon(Icons.Rounded.Casino, "What to watch") }
                SettingsAction()
            },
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
                        SearchField(WatchlistPrefs.query, { WatchlistPrefs.query = it }, "Search ${all.size} titles", Modifier.padding(top = 4.dp, bottom = 8.dp))
                    }
                    ix.item("filters") {
                        FilterRow(facets, picks, { WatchlistPrefs.picks = it }) {
                            IconButton(onClick = { options = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort, group and view") }
                        }
                    }
                    if (filtering) {
                        ix.item("result") { ResultLine(shown.size, all.size, "titles") { WatchlistPrefs.picks = emptyMap(); WatchlistPrefs.query = "" } }
                    }
                    groups.forEach { (heading, titles) ->
                        val key = "${group.name}:$heading"
                        val folded = heading != null && key in folds
                        if (heading != null) {
                            ix.header("h:$key", heading) {
                                SectionHeader(heading, titles.size, folded = folded, onToggle = { folds.toggle(ctx, key) })
                            }
                        } else {
                            ix.item("pad:$key") { Spacer(Modifier.height(8.dp)) }
                        }
                        if (!folded) {
                            if (view == ListView.LIST) ix.rows(titles, { it.id }) { t -> WatchlistItem(t, view, Modifier) }
                            else ix.grid(titles, view.columns, { it.id }, gap = if (view == ListView.DENSE) 8.dp else 12.dp) { t, m -> WatchlistItem(t, view, m) }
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
    if (options) {
        OptionsSheet({ options = false }) {
            ViewChoice(ListView.entries, view, { it.label }, { it.icon }) { WatchlistPrefs.set(ctx, view = it) }
            ChoiceRow("Group by", ListGroup.entries, group, { it.label }) { WatchlistPrefs.set(ctx, group = it) }
            ChoiceRow("Sort by", ListSort.entries, sort, { it.label }) { WatchlistPrefs.set(ctx, sort = it) }
        }
    }
    if (picker) WhatToWatch(all) { picker = false }
}

/** A tile or row with a long-press menu: pin to the top (or unpin), or take it off the watchlist. */
@Composable
private fun WatchlistItem(t: Title, view: ListView, modifier: Modifier) {
    val nav = LocalNav.current
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val onClick = { nav.open(Route.TitlePage(t.id)) }
    val onLong = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true }
    Box(modifier) {
        if (view == ListView.LIST) TitleRow(t, onClick, onLong) else PosterTile(t, view, onClick, onLong)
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

/** A poster with its title and the year line under it; denser views use smaller type. */
@Composable
private fun PosterTile(t: Title, view: ListView, onClick: () -> Unit, onLongClick: () -> Unit) {
    val dense = view == ListView.DENSE
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        CellPoster(t, corner = if (dense) 8.dp else 12.dp, badge = if (t.pinnedAt != null) ({ Badge(icon = Icons.Rounded.PushPin, desc = "Pinned") }) else null)
        Spacer(Modifier.height(6.dp))
        Text(
            t.name,
            style = when (view) { ListView.LARGE -> MaterialTheme.typography.titleSmall; ListView.DENSE -> MaterialTheme.typography.labelMedium; else -> MaterialTheme.typography.labelLarge },
            maxLines = if (dense) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
        YearLine(t, Modifier.padding(top = 2.dp, bottom = 4.dp))
    }
}

/** A file-manager row: small poster, title, the facts line, and when it was added. */
@Composable
private fun TitleRow(t: Title, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Poster(t, 44.dp, corner = 6.dp, showName = false)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            YearLine(t, extra = listOfNotNull(
                t.credit.takeIf { it.isNotBlank() },
                if (t.kind == Kind.TV) t.seasons?.let { "$it season" + if (it == 1) "" else "s" } else Fmt.runtime(t.runtime),
            ).joinToString(" · ").ifBlank { null })
            t.watchlistAt?.takeIf { it >= SANE }?.let { at ->
                val d = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
                val today = LocalDate.now()
                val whenAdded = when (java.time.temporal.ChronoUnit.DAYS.between(d, today)) {
                    0L -> "today"
                    1L -> "yesterday"
                    else -> java.time.format.DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMM" else "d MMM yyyy", Locale.getDefault()).format(d)
                }
                Text("Added $whenAdded", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (t.pinnedAt != null) {
            Spacer(Modifier.width(8.dp))
            Badge(icon = Icons.Rounded.PushPin, desc = "Pinned")
        }
        Spacer(Modifier.width(8.dp))
    }
}

/** How much time you have tonight, for [WhatToWatch]. */
internal enum class TimeFit(val label: String) {
    ANY("Any length"), SHORT("Under 1h 45m"), MID("Up to 2h 30m"), LONG("A long one"), EPISODE("A show");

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
internal fun WhatToWatch(all: List<Title>, onDismiss: () -> Unit) {
    val nav = LocalNav.current
    var time by remember { mutableStateOf(TimeFit.ANY) }
    var genre by remember { mutableStateOf<String?>(null) }
    var seed by remember { mutableIntStateOf(Random.nextInt()) }
    val genres = remember(all) { all.flatMap { it.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(10).map { it.key } }
    val pool = all.filter { time.fits(it) && (genre == null || genre in it.genres) }
    val offer = remember(pool, seed) { pool.shuffled(Random(seed)).take(3) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("What to watch", style = MaterialTheme.typography.titleLarge)
            ChoiceRow("Time", TimeFit.entries, time, { it.label }) { time = it }
            if (genres.size > 1) ChoiceRow("In the mood for", listOf<String?>(null) + genres, genre, { it ?: "Anything" }) { genre = it }
            if (offer.isEmpty()) {
                Text("Nothing on your watchlist fits that.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("${pool.size} ${if (pool.size == 1) "fits" else "fit"}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    offer.forEach { t ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { onDismiss(); nav.open(Route.TitlePage(t.id)) }) {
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
                    Button(onClick = { onDismiss(); nav.open(Route.TitlePage(pool.random(Random(seed + 1)).id)) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Casino, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Pick one")
                    }
                }
            }
        }
    }
}
