@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import android.content.Context
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * One title in the Library: everything you've seen, once each. Its verdict and score are from the latest watch you
 * gave a verdict, [times] counts finished watches (a rewatch makes 2).
 */
data class Shelf(val title: Title, val watches: List<Watch>) {
    private val done = watches.filter { !it.watching }
    val latest: Watch = watches.maxWith(compareBy<Watch> { it.day }.thenBy { it.createdAt })
    private val judged: Watch? = done.filter { it.tier != null || it.scores.isNotEmpty() }.maxWithOrNull(compareBy<Watch> { it.day }.thenBy { it.createdAt })
    val tier: Tier? = judged?.tier
    fun score(headline: String?): Int? = headline?.let { judged?.scores?.get(it) }
    val times: Int = done.size
    val watching: Boolean = watches.any { it.watching }
}

/** Library order. Names are saved in prefs: never rename one. */
enum class ShelfSort(val label: String) {
    LATEST("Last watched"), RATING("Rating"), TITLE("Title, A to Z"), RELEASE_NEW("Newest release"), RELEASE_OLD("Oldest release"), MOST("Most watched"),
}

/** Library sections. Names are saved in prefs: never rename one. */
enum class ShelfGroup(val label: String) { VERDICT("Verdict"), GENRE("Genre"), DECADE("Decade"), WATCHED("Year watched"), KIND("Type"), NONE("None") }

enum class ShelfView(val label: String, val columns: Int, val icon: ImageVector) {
    LIST("List", 1, Icons.AutoMirrored.Rounded.ViewList),
    GRID("Grid", 3, Icons.Rounded.ViewModule),
    DENSE("Dense", 4, Icons.Rounded.Apps),
}

/** The Diary's Collection: its order, sections and layout, kept across launches (prefs "library", from 0.19). */
object LibraryPrefs {
    var sort by mutableStateOf(ShelfSort.RATING)
        private set
    var group by mutableStateOf(ShelfGroup.VERDICT)
        private set
    var view by mutableStateOf(ShelfView.GRID)
        private set
    val folds = Folds("library")
    private var loaded = false

    fun load(ctx: Context) {
        folds.load(ctx)
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences("library", Context.MODE_PRIVATE)
        sort = ShelfSort.entries.firstOrNull { it.name == p.getString("sort", null) } ?: ShelfSort.RATING
        group = ShelfGroup.entries.firstOrNull { it.name == p.getString("group", null) } ?: ShelfGroup.VERDICT
        view = ShelfView.entries.firstOrNull { it.name == p.getString("view", null) } ?: ShelfView.GRID
    }

    fun set(ctx: Context, sort: ShelfSort = this.sort, group: ShelfGroup = this.group, view: ShelfView = this.view) {
        loaded = true
        this.sort = sort
        this.group = group
        this.view = view
        ctx.getSharedPreferences("library", Context.MODE_PRIVATE).edit()
            .putString("sort", sort.name).putString("group", group.name).putString("view", view.name).apply()
    }
}

/** Every title with at least one watch, as [Shelf]s. */
internal fun shelves(diary: List<Watch>, title: (String) -> Title?): List<Shelf> =
    diary.groupBy { it.titleId }.mapNotNull { (id, ws) -> title(id)?.let { Shelf(it, ws) } }

internal fun shelfKeys(s: Shelf, facet: String): Collection<String> = when (facet) {
    "tier" -> listOf(s.tier?.name ?: "none")
    "year" -> s.watches.map { it.year?.toString() ?: "?" }.distinct()
    else -> titleKeys(s.title, facet)
}

/** Sorts and cuts the Library into sections. [headline] is the score shown beside the verdict. */
internal fun shelfSections(list: List<Shelf>, sort: ShelfSort, group: ShelfGroup, headline: String?): List<Pair<String?, List<Shelf>>> {
    // By name first, then stable sorts on the real keys: ties stay alphabetical, and names are folded once.
    val byName = list.sortedByName { it.title.name }
    val byRating = compareBy<Shelf> { it.tier?.ordinal ?: Int.MAX_VALUE }.thenByDescending { it.score(headline) ?: -1 }
    val sorted = when (sort) {
        ShelfSort.LATEST -> list.sortedWith(compareByDescending<Shelf> { it.latest.day }.thenByDescending { it.latest.createdAt })
        ShelfSort.RATING -> byName.sortedWith(byRating)
        ShelfSort.TITLE -> byName
        ShelfSort.RELEASE_NEW -> byName.sortedByDescending { it.title.year ?: Int.MIN_VALUE }
        ShelfSort.RELEASE_OLD -> byName.sortedBy { it.title.year ?: Int.MAX_VALUE }
        ShelfSort.MOST -> byName.sortedWith(compareByDescending<Shelf> { it.times }.then(byRating))
    }
    return when (group) {
        ShelfGroup.NONE -> if (sort == ShelfSort.TITLE) sorted.groupBy { initial(it.title.name) }.toList() else listOf(null to sorted)
        ShelfGroup.VERDICT -> sorted.groupBy { it.tier }.toList().sortedBy { it.first?.ordinal ?: Int.MAX_VALUE }.map { (t, l) -> (t?.label ?: "No verdict") to l }
        ShelfGroup.KIND -> sorted.groupBy { it.title.kind }.toList().sortedBy { it.first.ordinal }.map { (k, l) -> k.plural to l }
        ShelfGroup.GENRE -> sorted.groupBy { Genres.of(it.title).firstOrNull() ?: "No genre" }.toList()
            .sortedWith(compareBy<Pair<String, List<Shelf>>> { it.first == "No genre" }.thenByDescending { it.second.size }.thenBy { it.first })
        ShelfGroup.DECADE -> sorted.groupBy { decade(it.title.year) ?: "Year unknown" }.toList()
            .sortedBy { (k, _) -> k.removeSuffix("s").toIntOrNull()?.let { if (sort == ShelfSort.RELEASE_OLD) it else -it } ?: Int.MAX_VALUE }
        ShelfGroup.WATCHED -> sorted.groupBy { it.latest.year?.toString() ?: "Date unknown" }.toList()
            .sortedBy { (k, _) -> k.toIntOrNull()?.let { -it } ?: Int.MAX_VALUE }
    }
}

/**
 * The Diary's Collection: every film and show you've seen, once each, like a game's roster. Sections by verdict
 * (or genre, decade, the year you saw it), each foldable. A lone section goes unheaded: a heading over everything
 * says nothing.
 */
internal fun collectionItems(ix: Indexer, ctx: Context, groups: List<Pair<String?, List<Shelf>>>, headline: String?) {
    val group = LibraryPrefs.group
    val view = LibraryPrefs.view
    val folds = LibraryPrefs.folds
    val lone = groups.size == 1
    groups.forEach { (heading, items) ->
        val key = "${group.name}:$heading"
        val folded = heading != null && !lone && key in folds
        if (heading != null && !lone) {
            ix.header("c:$key", heading) { SectionHeader(heading, items.size, folded = folded, onToggle = { folds.toggle(ctx, key) }) }
        } else {
            ix.item("c:pad") { Spacer(Modifier.height(8.dp)) }
        }
        if (!folded) {
            // In a verdict section the verdict goes without saying: just the score.
            val showTier = group != ShelfGroup.VERDICT || lone
            if (view == ShelfView.LIST) ix.rows(items, { "c:" + it.title.id }) { s -> ShelfRow(s, headline, showTier) }
            else ix.grid(items, view.columns, { "c:" + it.title.id }, gap = if (view == ShelfView.DENSE) 8.dp else 12.dp) { s, m -> ShelfTile(s, headline, showTier, view == ShelfView.DENSE, m) }
        }
    }
}

private fun shelfVerdict(s: Shelf, headline: String?, showTier: Boolean): String =
    listOfNotNull(s.tier?.label?.takeIf { showTier }, s.score(headline)?.let(Scores::text)).joinToString(" · ")

@Composable
private fun ShelfTile(s: Shelf, headline: String?, showTier: Boolean, dense: Boolean, modifier: Modifier) {
    val nav = LocalNav.current
    Column(modifier.clip(RoundedCornerShape(12.dp)).clickable { nav.open(Route.TitlePage(s.title.id)) }) {
        CellPoster(s.title, corner = if (dense) 8.dp else 12.dp, badge = if (s.times > 1) ({ Badge("×${s.times}") }) else null)
        Spacer(Modifier.height(6.dp))
        Text(s.title.name, style = if (dense) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge, maxLines = if (dense) 1 else 2, overflow = TextOverflow.Ellipsis)
        val v = shelfVerdict(s, headline, showTier)
        if (v.isNotBlank()) Text(v, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 4.dp))
        else YearLine(s.title, Modifier.padding(top = 2.dp, bottom = 4.dp))
    }
}

@Composable
private fun ShelfRow(s: Shelf, headline: String?, showTier: Boolean) {
    val nav = LocalNav.current
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { nav.open(Route.TitlePage(s.title.id)) }.padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Poster(s.title, 44.dp, corner = 6.dp, showName = false)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(s.title.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            YearLine(s.title, extra = s.title.credit.takeIf { it.isNotBlank() })
            val v = shelfVerdict(s, headline, showTier)
            val seen = listOfNotNull(
                if (s.watching) "Watching" else null,
                if (s.times > 1) "Seen ${s.times} times" else null,
                Fmt.watched(s.latest, long = false).takeIf { s.latest.year != null }?.let { if (s.times > 1) "last " + (if (it == "Today" || it == "Yesterday") it.lowercase() else it) else it },
            ).joinToString(" · ")
            Row {
                if (v.isNotBlank()) Text(v, style = MaterialTheme.typography.labelLarge, color = scheme.primary, maxLines = 1)
                if (v.isNotBlank() && seen.isNotBlank()) Text("  ·  ", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                if (seen.isNotBlank()) Text(seen, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
    }
}
