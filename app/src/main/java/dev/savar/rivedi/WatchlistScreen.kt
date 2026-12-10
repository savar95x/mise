@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material3.Surface
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** How the watchlist is ordered. Date and year orders come with section headings. */
enum class ListSort(val label: String) {
    ADDED_NEW("Recently added"),
    ADDED_OLD("First added"),
    TITLE("Title, A to Z"),
    YEAR_NEW("Newest release"),
    YEAR_OLD("Oldest release"),
    SHORTEST("Shortest first"),
}

/** How the watchlist is laid out: like a gallery (small or large tiles) or a file manager (rows). */
enum class ListView(val label: String, val columns: Int) { GRID("Grid", 3), LARGE("Large", 2), LIST("List", 1) }

/** The watchlist's sort and view, kept across launches. */
object WatchlistPrefs {
    var sort by mutableStateOf(ListSort.ADDED_NEW)
        private set
    var view by mutableStateOf(ListView.GRID)
        private set
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE)
        sort = ListSort.entries.firstOrNull { it.name == p.getString("sort", null) } ?: ListSort.ADDED_NEW
        view = ListView.entries.firstOrNull { it.name == p.getString("view", null) } ?: ListView.GRID
    }

    fun set(ctx: Context, sort: ListSort = this.sort, view: ListView = this.view) {
        this.sort = sort
        this.view = view
        ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE).edit().putString("sort", sort.name).putString("view", view.name).apply()
    }
}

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

private fun grouped(titles: List<Title>, sort: ListSort, today: LocalDate): List<Pair<String?, List<Title>>> {
    if (titles.isEmpty()) return emptyList()
    val sorted = when (sort) {
        ListSort.ADDED_NEW -> titles.sortedByDescending { it.watchlistAt ?: 0 }
        ListSort.ADDED_OLD -> titles.sortedBy { it.watchlistAt ?: 0 }
        ListSort.TITLE -> titles.sortedBy { it.name.removePrefix("The ").lowercase() }
        ListSort.YEAR_NEW -> titles.sortedWith(compareByDescending<Title> { it.year ?: Int.MIN_VALUE }.thenBy { it.name })
        ListSort.YEAR_OLD -> titles.sortedWith(compareBy<Title> { it.year ?: Int.MAX_VALUE }.thenBy { it.name })
        ListSort.SHORTEST -> titles.sortedWith(compareBy<Title> { it.runtime ?: Int.MAX_VALUE }.thenBy { it.name })
    }
    val key: ((Title) -> String)? = when (sort) {
        ListSort.ADDED_NEW, ListSort.ADDED_OLD -> { t -> monthHeading(t.watchlistAt, today) }
        ListSort.YEAR_NEW, ListSort.YEAR_OLD -> { t -> t.year?.let { "${it / 10 * 10}s" } ?: "Year unknown" }
        else -> null
    }
    if (key == null) return listOf(null to sorted)
    val out = mutableListOf<Pair<String?, MutableList<Title>>>()
    sorted.forEach { t ->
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
    val nav = LocalNav.current
    val ctx = LocalContext.current
    remember { WatchlistPrefs.load(ctx) }
    val all = Store.watchlist()
    var filter by rememberSaveable { mutableStateOf<Kind?>(null) }
    var options by remember { mutableStateOf(false) }
    val view = WatchlistPrefs.view
    val cols = view.columns
    val groups = sections(all.filter { filter == null || it.kind == filter }, WatchlistPrefs.sort)
    // The button folds to its icon while you scroll down, like Gmail's Compose.
    val fab = rememberFabState()
    Box(Modifier.fillMaxSize().nestedScroll(fab.connection)) {
        Page("Watchlist") { pad ->
            Box(Modifier.fillMaxSize().padding(pad)) {
                val list = rememberLazyGridState()
                LazyVerticalGrid(
                    columns = GridCells.Fixed(cols),
                    modifier = Modifier.fillMaxSize(),
                    state = list,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(if (view == ListView.LIST) 4.dp else 16.dp),
                ) {
                    if (all.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Empty(
                                Icons.Rounded.BookmarkAdd,
                                "Nothing to watch yet",
                                "Keep the films and shows you mean to get to. Logging one takes it off the list.",
                                "Add a title",
                                onAdd,
                            )
                        }
                    } else {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "chips") {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
                                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Chip(filter == null, { filter = null }) { Text("All ${all.size}") }
                                    Kind.entries.forEach { k ->
                                        val n = all.count { it.kind == k }
                                        if (n > 0) Chip(filter == k, { filter = if (filter == k) null else k }) { Text("${k.plural} $n") }
                                    }
                                }
                                IconButton(onClick = { options = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort and view") }
                            }
                        }
                        groups.forEach { (heading, titles) ->
                            if (heading != null) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "h:$heading") {
                                    Text(
                                        heading,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                                    )
                                }
                            }
                            items(titles, key = { it.id }) { t ->
                                WatchlistItem(t, view) { nav.open(Route.TitlePage(t.id)) }
                            }
                        }
                    }
                }
                // A scrollbar: the list can run long.
                ScrollThumb(list, Modifier.align(Alignment.TopEnd))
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
    if (options) OptionsSheet { options = false }
}

/** Sort and view in one sheet: the orders as radio rows, the three layouts as a segmented row. */
@Composable
private fun OptionsSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("View", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ListView.entries.forEachIndexed { i, v ->
                    SegmentedButton(
                        selected = WatchlistPrefs.view == v,
                        onClick = { WatchlistPrefs.set(ctx, view = v) },
                        shape = SegmentedButtonDefaults.itemShape(i, ListView.entries.size),
                        icon = {
                            Icon(
                                when (v) {
                                    ListView.GRID -> Icons.Rounded.Apps
                                    ListView.LARGE -> Icons.Rounded.GridView
                                    ListView.LIST -> Icons.AutoMirrored.Rounded.ViewList
                                },
                                null,
                                Modifier.size(18.dp),
                            )
                        },
                    ) { Text(v.label) }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("Sort by", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
            ListSort.entries.forEach { o ->
                val selected = WatchlistPrefs.sort == o
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .selectable(selected = selected, role = Role.RadioButton) { WatchlistPrefs.set(ctx, sort = o) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selected, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Text(o.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 10.dp))
                }
            }
        }
    }
}

/** A poster tile. The ripple stays inside the rounded shape. */
/** A tile or row with a long-press menu: pin to the top (or unpin), or take it off the watchlist. */
@Composable
private fun WatchlistItem(t: Title, view: ListView, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val onLong = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true }
    Box {
        if (view == ListView.LIST) TitleRow(t, onClick, onLong) else PosterTile(t, large = view == ListView.LARGE, onClick, onLong)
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

/** Marks a pinned title: a small pin on a tonal disc. */
@Composable
private fun PinMark(modifier: Modifier = Modifier) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = modifier.size(26.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PushPin, "Pinned", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun PosterTile(t: Title, large: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Poster(t, maxWidth, corner = 12.dp, showName = false)
            if (t.pinnedAt != null) PinMark(Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(t.name, style = if (large) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            // A show's run ("2022–now") says it's a show; otherwise the year, plus "Show" for one-year shows.
            Fmt.years(t, short = true).let { y -> listOfNotNull(y, t.kind.label.takeIf { t.kind == Kind.TV && y?.contains('–') != true }) }.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
}

/** A file-manager row: small poster, title, the facts line, and when it was added. */
@Composable
private fun TitleRow(t: Title, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Poster(t, 52.dp, corner = 8.dp, showName = false)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = Fmt.meta(t, short = true)
            if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            PinMark()
        }
    }
}
