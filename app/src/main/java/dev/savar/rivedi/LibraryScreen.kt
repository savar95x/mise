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
enum class ShelfGroup(val label: String) { VERDICT("Verdict"), KIND("Type"), GENRE("Genre"), DECADE("Decade"), WATCHED("Year watched"), NONE("None") }

enum class ShelfView(val label: String, val columns: Int, val icon: ImageVector) {
    LIST("List", 1, Icons.AutoMirrored.Rounded.ViewList),
    GRID("Grid", 3, Icons.Rounded.ViewModule),
    DENSE("Dense", 4, Icons.Rounded.Apps),
}

object LibraryPrefs {
    var query by mutableStateOf("")
    var picks by mutableStateOf<Picks>(emptyMap())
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
    "more" -> buildList { if (s.times > 1) add("rewatched"); if (s.watching) add("watching") }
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
        ShelfGroup.GENRE -> sorted.groupBy { it.title.genres.firstOrNull() ?: "No genre" }.toList()
            .sortedWith(compareBy<Pair<String, List<Shelf>>> { it.first == "No genre" }.thenByDescending { it.second.size }.thenBy { it.first })
        ShelfGroup.DECADE -> sorted.groupBy { decade(it.title.year) ?: "Year unknown" }.toList()
            .sortedBy { (k, _) -> k.removeSuffix("s").toIntOrNull()?.let { if (sort == ShelfSort.RELEASE_OLD) it else -it } ?: Int.MAX_VALUE }
        ShelfGroup.WATCHED -> sorted.groupBy { it.latest.year?.toString() ?: "Date unknown" }.toList()
            .sortedBy { (k, _) -> k.toIntOrNull()?.let { -it } ?: Int.MAX_VALUE }
    }
}

/**
 * The Library: every film and show you've seen, once each, like a game's roster. Sections by verdict (or type,
 * genre, decade, the year you saw it), each foldable; search and filters to find one in a few taps.
 */
@Composable
fun LibraryScreen(onPast: () -> Unit) {
    val ctx = LocalContext.current
    remember { LibraryPrefs.load(ctx) }
    var options by remember { mutableStateOf(false) }
    val diary = Store.diary()
    val all = remember(diary) { shelves(diary, Store::title) }
    val picks = LibraryPrefs.picks
    val query = LibraryPrefs.query
    val sort = LibraryPrefs.sort
    val group = LibraryPrefs.group
    val view = LibraryPrefs.view
    val folds = LibraryPrefs.folds
    val headline = Store.settings.headline?.id
    val more = mapOf("rewatched" to "Seen more than once", "watching" to "Still watching")
    val facets = remember(all, picks) {
        val byTier = compareBy<Facet.Option> { o -> Tier.entries.indexOfFirst { it.name == o.key }.let { if (it < 0) 99 else it } }
        listOf(
            facetOf("kind", "Type", all, picks, ::shelfKeys, { k -> Kind.entries.firstOrNull { it.name == k }?.plural ?: k }, compareBy<Facet.Option> { it.key }),
            facetOf("tier", "Verdict", all, picks, ::shelfKeys, { k -> Tier.entries.firstOrNull { it.name == k }?.label ?: "No verdict" }, byTier),
            facetOf("genre", "Genre", all, picks, ::shelfKeys),
            facetOf("decade", "Decade", all, picks, ::shelfKeys, order = newestDecade),
            facetOf("credit", "Director", all, picks, ::shelfKeys),
            facetOf("more", "More", all, picks, ::shelfKeys, { more[it] ?: it }),
        )
    }
    val hay = remember(all) { all.associate { it.title.id to haystack(titleText(it.title)) } }
    val shown = remember(all, picks, query) {
        val q = Query(query)
        all.narrow(picks, ::shelfKeys).let { l -> if (q.blank) l else l.filter { q.hits(hay[it.title.id].orEmpty()) } }
    }
    val groups = remember(shown, sort, group, headline) { shelfSections(shown, sort, group, headline) }
    val filtering = picks.active().isNotEmpty() || query.isNotBlank()
    Page(
        "Library",
        actions = {
            IconButton(onClick = onPast) { Icon(Icons.Rounded.History, "Add past watches") }
            SettingsAction()
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            val list = rememberLazyListState()
            val marks = remember { MarksRef() }
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
                val ix = Indexer(this)
                marks.marks = ix.marks
                if (all.isEmpty()) {
                    ix.item("empty") {
                        Empty(
                            Icons.Rounded.VideoLibrary,
                            "Nothing here yet",
                            "Everything you log lands here, once per title, sorted by what you thought of it.",
                            "Add what you've already seen",
                            onPast,
                        )
                    }
                    return@LazyColumn
                }
                ix.item("search") {
                    SearchField(LibraryPrefs.query, { LibraryPrefs.query = it }, "Search ${all.size} titles you've seen", Modifier.padding(top = 4.dp, bottom = 8.dp))
                }
                ix.item("filters") {
                    FilterRow(facets, picks, { LibraryPrefs.picks = it }) {
                        IconButton(onClick = { options = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort, group and view") }
                    }
                }
                if (filtering) ix.item("result") { ResultLine(shown.size, all.size, "titles") { LibraryPrefs.picks = emptyMap(); LibraryPrefs.query = "" } }
                groups.forEach { (heading, items) ->
                    val key = "${group.name}:$heading"
                    val folded = heading != null && key in folds
                    if (heading != null) {
                        ix.header("h:$key", heading) { SectionHeader(heading, items.size, folded = folded, onToggle = { folds.toggle(ctx, key) }) }
                    } else {
                        ix.item("pad") { Spacer(Modifier.height(8.dp)) }
                    }
                    if (!folded) {
                        // In a verdict section the verdict goes without saying: just the score.
                        val showTier = group != ShelfGroup.VERDICT
                        if (view == ShelfView.LIST) ix.rows(items, { it.title.id }) { s -> ShelfRow(s, headline, showTier) }
                        else ix.grid(items, view.columns, { it.title.id }, gap = if (view == ShelfView.DENSE) 8.dp else 12.dp) { s, m -> ShelfTile(s, headline, showTier, view == ShelfView.DENSE, m) }
                    }
                }
            }
            FastScroller(list, { marks.marks.at(it) })
        }
    }
    if (options) {
        OptionsSheet({ options = false }) {
            ViewChoice(ShelfView.entries, view, { it.label }, { it.icon }) { LibraryPrefs.set(ctx, view = it) }
            ChoiceRow("Group by", ShelfGroup.entries, group, { it.label }) { LibraryPrefs.set(ctx, group = it) }
            ChoiceRow("Sort by", ShelfSort.entries, sort, { it.label }) { LibraryPrefs.set(ctx, sort = it) }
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
