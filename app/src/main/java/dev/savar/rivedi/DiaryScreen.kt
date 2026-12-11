@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.savar.rivedi

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.ColumnScope
import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewHeadline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** Diary order: by when you watched (months), or by your verdict and headline score (a ranking). Names are saved. */
enum class DiarySort(val label: String, val short: String) { DATE("Date watched", "Date"), RATING("Rating", "Rating") }

/**
 * Diary layouts (two since 0.41, the owner's rule: at most two views per screen): a dense list like a paper diary,
 * or a wall of posters. You remember what you watched, so text is the default. Names are saved in prefs: never
 * rename one; a saved LIST (0.14–0.40) reads as Compact.
 */
enum class DiaryView(val label: String, val icon: ImageVector) {
    COMPACT("Compact", Icons.Rounded.ViewHeadline),
    POSTERS("Posters", Icons.Rounded.Apps),
}

/** The Diary's search and filters (kept while the app is open), order and layout (kept across launches). */
object DiaryPrefs {
    var query by mutableStateOf("")
    var picks by mutableStateOf<Picks>(emptyMap())
    var sort by mutableStateOf(DiarySort.DATE)
        private set
    var view by mutableStateOf(DiaryView.COMPACT)
        private set
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences("diary", Context.MODE_PRIVATE)
        sort = DiarySort.entries.firstOrNull { it.name == p.getString("sort", null) } ?: DiarySort.DATE
        view = DiaryView.entries.firstOrNull { it.name == p.getString("view", null) } ?: DiaryView.COMPACT
    }

    fun set(ctx: Context, sort: DiarySort = this.sort, view: DiaryView = this.view) {
        loaded = true
        this.sort = sort
        this.view = view
        ctx.getSharedPreferences("diary", Context.MODE_PRIVATE).edit().putString("sort", sort.name).putString("view", view.name).apply()
    }

    /** For screenshots and tests. */
    internal fun reset() { query = ""; picks = emptyMap(); sort = DiarySort.DATE; view = DiaryView.COMPACT; loaded = true }
}

/** What a watch can be filtered by, worked out once per change to the diary. */
internal fun diaryFacetKeys(ws: List<Watch>, title: (String) -> Title?, headline: String? = Store.settings.headline?.id): Map<String, Map<String, List<String>>> =
    ws.associate { w ->
        val t = title(w.titleId)
        w.id to mapOf(
            "kind" to listOfNotNull(t?.kind?.name),
            "rating" to listOf(Band.of(headline?.let { w.scores[it] }).name),
            "year" to listOf(w.year?.toString() ?: "?"),
            "genre" to (t?.let(Genres::of) ?: emptyList()),
        )
    }

/** The words a diary search looks through: the title and its people, and everything you wrote. Never leaves the phone. */
internal fun diaryText(w: Watch, t: Title?): List<String> = listOfNotNull(
    t?.name, t?.credit, w.mood, w.thoughts, w.why, w.line, w.episodes,
) + t?.genres.orEmpty() + w.context.values.map(Opts::label)

/** The few filters worth a tap: what it is, how you rated it, its genre, the year you saw it. */
internal fun <T> diaryFacets(items: List<T>, picks: Picks, keys: (T, String) -> Collection<String>): List<Facet> {
    return listOf(
        facetOf("kind", "Show", items, picks, keys, { k -> Kind.entries.firstOrNull { it.name == k }?.plural ?: k }, compareBy<Facet.Option> { it.key }),
        facetOf("rating", "Rating", items, picks, keys, { k -> Band.entries.firstOrNull { it.name == k }?.label ?: k }, compareBy<Facet.Option> { o -> Band.entries.indexOfFirst { it.name == o.key } }),
        facetOf("genre", "Genre", items, picks, keys),
        facetOf("year", "Year watched", items, picks, keys, { if (it == "?") "Date unknown" else it }, compareByDescending<Facet.Option> { it.key.toIntOrNull() ?: Int.MIN_VALUE }),
    )
}

@Composable
fun DiaryScreen(onLog: () -> Unit, onPast: () -> Unit) {
    val ctx = LocalContext.current
    remember { DiaryPrefs.load(ctx) }
    val sort = DiaryPrefs.sort
    val view = DiaryPrefs.view
    val (diary, shown) = rememberDiarySearch()
    val searching = DiaryPrefs.query.isNotBlank()
    val headline = Store.settings.headline
    // The Diary is what you finished (0.76): shows in progress are on the Watching shelf, not in the timeline.
    val shelf = Store.shelf()
    val done = shown.filter { !it.watching }
    val groups = remember(done, sort, headline) {
        if (sort == DiarySort.DATE) groupDiary(done) else groupByRating(done, headline?.id)
    }
    // The search bar moves with the list and the button folds to its icon while it's gone, as in Gmail (0.73).
    val fab = rememberQuickBarState()
    DiaryBody(onLog, onPast, diary, done, searching, sort, view, shelf, groups, fab)
}

/** What the Diary shows: the whole diary, and what passes the search. */
internal data class DiaryShown(val diary: List<Watch>, val shown: List<Watch>)

/**
 * The Diary's search. Filters left the Diary in 0.25 (browsing by genre and length is Explore's job): the Diary is
 * search, sort and view, nothing more. Filters saved by older versions are ignored, never applied unseen.
 */
@Composable
internal fun rememberDiarySearch(): DiaryShown {
    val diary = Store.diary()
    val query = DiaryPrefs.query
    // The search index (your notes included) is built when you start typing, off the main thread: a journal of
    // thousands of long voice reviews takes a moment to fold. Until it's ready, search matches titles and people.
    val searching = query.isNotBlank()
    val hay by produceState<Map<String, String>?>(null, diary, searching) {
        value = if (searching) withContext(Dispatchers.Default) { diary.associate { it.id to haystack(diaryText(it, Store.title(it.titleId))) } } else null
    }
    val shown = remember(diary, query, hay) {
        val q = Query(query)
        val index = hay
        when {
            q.blank -> diary
            index != null -> diary.filter { q.hits(index[it.id].orEmpty()) }
            else -> diary.filter { w -> Store.title(w.titleId)?.let { q.hits(haystack(listOf(it.name, it.credit))) } == true }
        }
    }
    return DiaryShown(diary, shown)
}

/** The Diary's sort and view, in the menu at the end of its search bar. */
@Composable
internal fun ColumnScope.DiaryOptions(close: () -> Unit) {
    val ctx = LocalContext.current
    OptionsPanel(
        DiarySort.entries.map { it.label }, DiaryPrefs.sort.ordinal, { DiaryPrefs.set(ctx, sort = DiarySort.entries[it]) },
        DiaryView.entries.map { it.icon to it.label }, DiaryPrefs.view.ordinal, { DiaryPrefs.set(ctx, view = DiaryView.entries[it]) },
    )
}

@Composable
private fun DiaryBody(
    onLog: () -> Unit,
    onPast: () -> Unit,
    diary: List<Watch>,
    shown: List<Watch>,
    searching: Boolean,
    sort: DiarySort,
    view: DiaryView,
    shelf: List<Watch>,
    groups: List<Pair<String, List<Watch>>>,
    fab: QuickBarState,
) {
    val nav = LocalNav.current
    val year = LocalDate.now().year
    // The year in one line at the top of the list (0.41: the big card never changed what the owner did; 0.42: out
    // of the title bar so it scrolls away); it opens the year.
    val films = Store.countThisYear(Kind.MOVIE, year)
    val shows = Store.seasonsThisYear(year)
    Box(Modifier.fillMaxSize().nestedScroll(fab.connection)) {
        Page("Diary", serif = true, actions = { TabMenu(onPast) }) { pad ->
            Box(Modifier.fillMaxSize().padding(pad)) {
                val list = rememberLazyListState()
                val marks = remember { MarksRef() }
                ListManners(list, "${sort.name}/${view.name}", DiaryPrefs.query) { DiaryPrefs.query = "" }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = list,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp, top = if (diary.isEmpty()) 0.dp else QuickBarSpace),
                ) {
                    val ix = Indexer(this)
                    marks.marks = ix.marks
                    ix.item("update") { UpdateCard() }
                    if (diary.isEmpty()) {
                        ix.item("empty") {
                            Empty(
                                Icons.Rounded.AutoStories,
                                "Your diary is empty",
                                "Log what you watch, talk through what you thought, and keep it for later.",
                                "Log a watch",
                                onLog,
                                secondary = "Add what you've already seen",
                                onSecondary = onPast,
                            )
                        }
                        return@LazyColumn
                    }
                    if (!searching) {
                        yearLine(films, shows, year)?.let { line ->
                            ix.item("year") {
                                Text(
                                    "$line  ›",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    // The text starts at CONTENT_INSET (0.77); its tap target reaches 8 dp either side.
                                    modifier = Modifier.padding(start = CONTENT_INSET - 8.dp, top = 4.dp).clip(RoundedCornerShape(12.dp)).clickable { nav.open(Route.YearPage(year)) }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                )
                            }
                        }
                        // One card slot: something pending, else a memory, else nothing (0.41).
                        // No space under it (0.79): measured on the render, card → next heading read 8 dp wider than
                        // every other gap; the next heading's own 12 dp top makes it even.
                        ix.item("spotlight") { SpotlightCard(Modifier.padding(top = 12.dp)) }
                    }
                    if (searching) ix.item("result") { ResultLine(shown.size, diary.size, if (diary.size == 1) "watch" else "watches") }
                    if (shown.isEmpty()) return@LazyColumn
                    // Even spacing at the top (0.67, 20 dp since 0.68; re-measured 0.79): search bar → year line → card → Watching →
                    // first month all read 24 dp from edge to glyph (8 under the field + 4 + the year line's 8; 12 above the card,
                    // nothing below; first heading's top 12; 20 above a heading after rows).
                    var first = !searching
                    fun group(label: String, mark: String, ws: List<Watch>, byDate: Boolean = true) {
                        if (diaryGroup(ix, label, mark, ws, view, byDate, first)) first = false
                    }
                    // The shows you're in the middle of (0.76), after the card slot, before the months (0.78), in the
                    // Diary's view: Compact rows with "S2 · E5" on the right, or poster tiles. Only when there are some.
                    if (!searching && shelf.isNotEmpty()) {
                        if (view == DiaryView.COMPACT) {
                            ix.header("h:watching", "Watching") { GroupHeading("Watching", top = if (first) 12.dp else 20.dp, start = CONTENT_INSET) }
                            // When you last moved each one on, instead of a date (0.79).
                            val today = LocalDate.now()
                            val sinceLabels = shelf.associate { w ->
                                w.id to Spotlight.since(java.time.Instant.ofEpochMilli(w.updatedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate(), today)
                            }
                            shelf.forEachIndexed { i, w ->
                                val t = Store.title(w.titleId) ?: return@forEachIndexed
                                ix.item("watching:" + w.id) {
                                    val nav = LocalNav.current
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        shape = groupShape(i, shelf.size),
                                        modifier = Modifier.fillMaxWidth().padding(bottom = if (i == shelf.lastIndex) 0.dp else 2.dp),
                                    ) { CompactRow(t, w, byDate = true, progress = Shows.progress(w).label, since = sinceLabels.getValue(w.id), sinceAll = sinceLabels.values) { nav.open(Route.Progress(w.id)) } }
                                }
                            }
                        } else {
                            // The posters' titles end in a little leading of their own, so the month after it takes the
                            // first heading's 12 dp top, plus 4 here: the same visible gap as everywhere else (0.79).
                            ix.item("shelf") { WatchingShelf(shelf, Modifier.padding(top = if (first) 12.dp else 20.dp, bottom = 4.dp)) }
                        }
                        first = view == DiaryView.POSTERS
                    }
                    if (sort == DiarySort.DATE) {
                        groups.forEach { (label, ws) -> group(label, shortMark(label, ws), ws) }
                    } else {
                        groups.forEach { (label, ws) -> group(label, label, ws, byDate = false) }
                    }
                }
                FastScroller(list, { marks.marks.at(it) })
                // The search bar rides over the list, moving with it 1:1 (0.73; 0.42 slid it in and out on a trigger).
                if (diary.isNotEmpty()) {
                    val atTop by remember { derivedStateOf { !list.canScrollBackward } }
                    QuickReturnBar(fab, pinned = atTop || searching) {
                        val titles = remember(diary) { diary.mapTo(HashSet()) { it.titleId }.size }
                        SearchField(
                            DiaryPrefs.query, { DiaryPrefs.query = it }, "Search $titles " + if (titles == 1) "title" else "titles",
                            options = { close -> DiaryOptions(close) },
                            optionsLabel = sort.short,
                        )
                    }
                }
            }
        }
        if (diary.isNotEmpty()) {
            FoldingFab(
                expanded = fab.fabExpanded,
                icon = Icons.Rounded.Edit,
                text = "Log",
                onClick = onLog,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }
}

/** "December" → "Dec 2026" for the scrollbar's bubble (it has no year beside it); other headings as they are. */
private fun shortMark(label: String, ws: List<Watch>): String {
    val w = ws.firstOrNull() ?: return label
    if (!w.dated) return label
    return w.date.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " " + w.date.year
}

/**
 * One heading's worth of the diary, in the chosen layout: the heading stays at the top while its rows scroll under
 * it. Rows are the familiar tonal group (big corners at the ends, small between), one list item each so a month of
 * fifty watches scrolls as smoothly as one of five.
 */
private fun diaryGroup(
    ix: Indexer, label: String, mark: String, list: List<Watch>, view: DiaryView, byDate: Boolean = true, first: Boolean = false,
): Boolean {
    val rows = list.mapNotNull { w -> Store.title(w.titleId)?.let { it to w } }
    if (rows.isEmpty()) return false
    // Compact headings start at CONTENT_INSET, in line with the dates (0.77); poster grids' are flush with the first
    // poster column (0.78).
    val start = if (view == DiaryView.POSTERS) GRID_INSET else CONTENT_INSET
    ix.header("h:$label", mark) { GroupHeading(label, top = if (first) 12.dp else 20.dp, start = start) }
    when (view) {
        DiaryView.POSTERS -> ix.grid(rows, 3, { "$label:" + it.second.id }, gap = 12.dp) { (t, w), m ->
            val nav = LocalNav.current
            PosterCell(t, w, byDate, m) { nav.open(Route.TitlePage(t.id, from = "d:" + w.id)) }
        }
        DiaryView.COMPACT -> rows.forEachIndexed { i, (t, w) ->
            ix.item("$label:" + w.id) {
                val nav = LocalNav.current
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = groupShape(i, rows.size),
                    modifier = Modifier.fillMaxWidth().padding(bottom = if (i == rows.lastIndex) 0.dp else 2.dp),
                ) { CompactRow(t, w, byDate) { nav.open(Route.TitlePage(t.id)) } }
            }
        }
    }
    return true
}

/** A group's heading, as on every Group in the family, on the page colour so rows pass cleanly under it. */
@androidx.compose.runtime.Composable
private fun GroupHeading(label: String, top: Dp = 20.dp, start: Dp = 16.dp) {
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = start, top = top, bottom = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/** The headline score, unnamed: "7.1" (empty when unrated). */
@Composable
private fun scoreLine(w: Watch): String = Store.settings.headlineOf(w)?.let(Scores::text).orEmpty()

/**
 * The Compact row's geometry (0.69, 0.70): the same *visible* inset on both sides, a date column exactly as wide as
 * its widest text (measured, see [dateColumn]), a fixed score slot.
 */
private val ROW_INSET = CONTENT_INSET
private val SCORE_SLOT = 36.dp

/** Measured widths, per style, density, font scale and locale; worked out once, not per row. */
private val columnCache = HashMap<List<Any>, Dp>()

/**
 * The date column's width (0.70): the widest text it can hold at the current font and size, so that text's left
 * edge sits at [ROW_INSET], matching the score's right edge on the other side. By date: the widest weekday ("Wed")
 * or day number ("30"); by rating: a three-character score ("8.8") or the dash. 0.69's fixed 40 dp left ~10 dp of air
 * inside the column, so the dates looked ~30 dp in against the score's 20.
 */
@Composable
private fun dateColumn(
    byRating: Boolean,
    day: androidx.compose.ui.text.TextStyle,
    weekday: androidx.compose.ui.text.TextStyle,
    score: androidx.compose.ui.text.TextStyle,
): Dp {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 0)
    val locale = Locale.getDefault()
    val key = listOf(byRating, day, weekday, score, density.density, density.fontScale, locale)
    columnCache[key]?.let { return it }
    fun w(text: String, style: androidx.compose.ui.text.TextStyle) = measurer.measure(text, style, maxLines = 1, softWrap = false).size.width
    val px = if (byRating) {
        // A three-character score ("8.8"; tabular, so all of them): most rows hold one, and a rare 10.0 reaches a
        // digit into the inset rather than pushing every other score in.
        maxOf(w("8.8", score), w("–", day))
    } else {
        maxOf(
            java.time.DayOfWeek.entries.maxOf { w(it.getDisplayName(java.time.format.TextStyle.SHORT, locale), weekday) },
            (1..31).maxOf { w(it.toString(), day) },
            w("–", day),
        )
    }
    return with(density) { px.toDp() }.also { columnCache[key] = it }
}

/** Tabular figures, so 6.5, 7.1 and 10.0 line up. */
private const val TNUM = "tnum"

/**
 * A paper-diary line: the day on the left, the title, the score on the right. Optically symmetric (0.70): the widest
 * date text starts 20 dp from the card's left edge and the score ends 20 dp from its right edge; the day and weekday
 * are centred in a column measured to fit them, 16 dp to the title, the score right-aligned in a fixed slot with
 * tabular figures. A row is 64 dp at the default font size.
 */
@Composable
private fun CompactRow(
    t: Title,
    w: Watch,
    byDate: Boolean,
    progress: String? = null,
    since: String? = null,
    sinceAll: Collection<String> = emptyList(),
    onClick: () -> Unit,
) {
    // Sorted by rating, the score leads (0.34: the owner found a full date in the block messy there): the score in
    // the block on the left, where the day is when sorted by date, and the month it was watched, quiet, on the right.
    val byRating = !byDate
    val scheme = MaterialTheme.colorScheme
    val v = scoreLine(w)
    val dash = @Composable { Text("–", style = MaterialTheme.typography.titleMedium, color = scheme.onSurfaceVariant) }
    val dayStyle = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TNUM, lineHeight = 22.sp)
    val weekdayStyle = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp)
    val scoreStyle = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TNUM, fontWeight = FontWeight.SemiBold)
    val sinceStyle = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TNUM)
    val column = dateColumn(byRating, dayStyle, weekdayStyle, scoreStyle).let { base ->
        // The Watching rows' column is as wide as their widest "Yesterday", never narrower than the dates' (0.79).
        if (since == null) base else {
            val m = androidx.compose.ui.text.rememberTextMeasurer()
            val density = androidx.compose.ui.platform.LocalDensity.current
            val px = remember(sinceAll.toList(), sinceStyle, density) { sinceAll.maxOfOrNull { m.measure(it, sinceStyle, maxLines = 1, softWrap = false).size.width } ?: 0 }
            maxOf(base, with(density) { px.toDp() })
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(horizontal = ROW_INSET, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The date column: the day over its weekday (or the score, by rating), or a muted dash for an unknown or
        // year-only date, always centred in the same width so every title starts at the same place. The column is
        // only as wide as its widest text, so that text starts right at the inset. Scores, by rating, sit right in
        // it so their decimal points line up (a 10.0 reaches one digit further left).
        Box(Modifier.width(column), contentAlignment = if (byRating && v.isNotBlank()) Alignment.CenterEnd else Alignment.Center) {
            when {
                since != null -> Text(since, style = sinceStyle, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                byRating && v.isNotBlank() -> Text(
                    v,
                    style = scoreStyle,
                    color = Accent.text,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.wrapContentWidth(Alignment.End, unbounded = true),
                )
                byRating -> dash()
                w.dated -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(w.date.dayOfMonth.toString(), style = dayStyle, maxLines = 1, softWrap = false)
                    Text(
                        w.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()),
                        style = weekdayStyle,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                else -> dash()
            }
        }
        Spacer(Modifier.width(16.dp))
        // A show reads "Arcane · Season 2" with the TV mark (0.76): the season is the entry, like a film.
        // A show in progress (the Watching group, 0.78) shows where you are on the right instead.
        val season = if (t.kind == Kind.TV && progress == null) Fmt.scope(w, withEpisodes = false) else ""
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                t.name + if ((w.id in Store.rewatchIds())) " ↺" else "",
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            // Every row in Watching is a show, so no TV mark there (0.79); the month groups keep it.
            if (t.kind == Kind.TV && progress == null) {
                if (season.isNotBlank()) {
                    Text(" · $season", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Rounded.Tv, "Show", tint = scheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        if (progress != null) {
            Text(progress, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TNUM), color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
        } else if (byRating) {
            // The month it was watched, quiet, right-aligned to the inset.
            monthOf(w)?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false) }
        } else {
            // A fixed slot, kept even when unrated, so every score and every title end in the same place.
            Text(
                v,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TNUM),
                color = Accent.text,
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.width(SCORE_SLOT),
            )
        }
    }
}

/** "Apr 2025" for a dated watch, "2025" when only the year is known, nothing otherwise. */
internal fun monthOf(w: Watch): String? = when {
    w.dated -> w.date.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) + " " + w.date.year
    w.precision == Precision.YEAR -> w.date.year.toString()
    else -> null
}

/**
 * A poster on the wall (0.34: the owner found the bare wall bland, and the 12 dp clip cut the date in the corner):
 * the poster wears its score as a badge; under it, the title, and a quiet line saying when (the day when sorted by
 * date, under its month heading; the month and year when sorted by rating).
 */
@Composable
private fun PosterCell(t: Title, w: Watch, byDate: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val v = scoreLine(w)
    val byRating = !byDate
    // Rounded like the poster on top, barely at the foot, with room under the last line so nothing is clipped.
    Column(modifier.clip(RoundedCornerShape(14.dp, 14.dp, 6.dp, 6.dp)).clickable(onClick = onClick).padding(bottom = 6.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Poster(t, maxWidth, corner = 14.dp, showName = true, shared = "d:" + w.id)
            if (v.isNotBlank()) Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { Badge(v, accent = true) }
        }
        Text(
            t.name + (if (t.kind == Kind.TV) Fmt.scope(w, withEpisodes = false).takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty() else "") +
                if (w.id in Store.rewatchIds()) " ↺" else "",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        val whenLine = when {
            w.watching -> "Watching"
            byRating -> monthOf(w)
            w.dated -> Fmt.day(w.date)
            else -> null
        }
        if (whenLine != null) {
            Text(whenLine, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * The diary as a ranking by your headline score, in bands (8.5 and up, 7.5 – 8.4, 6.5 – 7.4, below 6.5, unrated),
 * highest first within each, then most recent.
 */
internal fun groupByRating(list: List<Watch>, headline: String?): List<Pair<String, List<Watch>>> {
    fun score(w: Watch) = headline?.let { w.scores[it] }
    return list.groupBy { Band.of(score(it)) }
        .toList()
        .sortedBy { (band, _) -> band.ordinal }
        .map { (band, ws) ->
            band.label to ws.sortedWith(compareByDescending<Watch> { score(it) ?: -1 }.thenByDescending { it.date }.thenByDescending { it.createdAt })
        }
}

@Composable
fun DiaryRow(t: Title, w: Watch, byDate: Boolean = true, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp), onClick: () -> Unit) {
    val rewatch = (w.id in Store.rewatchIds())
    Pill(onClick = onClick, shape = shape) {
        // Opened with `Route.TitlePage(t.id, from = "r:" + w.id)`, the poster grows into the page (0.50).
        Poster(t, 52.dp, corner = 12.dp, showName = false, shared = "r:" + w.id)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    // In "Earlier" and "Sometime in 2019" the group already says when.
                    (if (w.watching) "Since " + Fmt.day(w.date) else Fmt.day(w.date)).takeIf { w.dated }
                        ?: w.date.year.toString().takeIf { w.precision == Precision.YEAR && !byDate },
                    Fmt.scope(w).takeIf { t.kind == Kind.TV && it.isNotBlank() },
                    "Rewatch".takeIf { rewatch },
                ).joinToString(" · ").ifBlank { t.year?.toString() ?: t.kind.label },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // The headline score, in the accent: "7.1".
            val verdict = scoreLine(w)
            if (verdict.isNotBlank()) Text(verdict, style = MaterialTheme.typography.labelLarge, color = Accent.text)
        }
        if (w.memos.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.Mic, "Voice memo", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

/** Empty state: icon in a tonal circle, a line, a sentence, one button. */
@Composable
fun Empty(
    icon: ImageVector,
    title: String,
    body: String,
    action: String?,
    onAction: () -> Unit,
    secondary: String? = null,
    onSecondary: () -> Unit = {},
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(24.dp))
            Button(onClick = onAction) { Text(action) }
        }
        if (secondary != null) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onSecondary) { Text(secondary) }
        }
    }
}

/**
 * Diary sections, newest first: one per month for dated watches; "Sometime in 2019" for year-only ones, right
 * after that year's months; "Earlier" for undated ones, last.
 */
internal fun groupDiary(list: List<Watch>, today: LocalDate = LocalDate.now()): List<Pair<String, List<Watch>>> {
    data class Key(val year: Int, val month: Int) // month 0 = year only; year MIN = unknown
    return list.groupBy { w ->
        when (w.precision) {
            Precision.DAY -> Key(w.date.year, w.date.monthValue)
            Precision.YEAR -> Key(w.date.year, 0)
            Precision.UNKNOWN -> Key(Int.MIN_VALUE, 0)
        }
    }.toList()
        .sortedWith(compareByDescending<Pair<Key, List<Watch>>> { it.first.year }.thenByDescending { it.first.month })
        .map { (k, ws) ->
            when {
                k.year == Int.MIN_VALUE -> "Earlier"
                k.month == 0 -> "Sometime in ${k.year}"
                else -> Fmt.month(LocalDate.of(k.year, k.month, 1), today)
            } to ws
        }
}

/** In-app update, as a card on the home screen (no pop-up). Same as the sibling apps. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateCard() {
    val ctx = LocalContext.current
    val s = Updater.state
    val rel = when (s) {
        is Updater.State.Available -> s.release
        is Updater.State.Ready -> s.release
        is Updater.State.Downloading -> s.release
        is Updater.State.Installing -> s.release
        is Updater.State.Failed -> s.release
        else -> null
    } ?: return
    var dismissed by remember(rel.version) { mutableStateOf(Updater.dismissedVersion(ctx) == rel.version) }
    if (dismissed && (s is Updater.State.Available || s is Updater.State.Ready)) return
    var notes by remember { mutableStateOf(false) }
    val on = MaterialTheme.colorScheme.onPrimaryContainer
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp).animateContentSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.SystemUpdate, null, tint = on)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Rivedi ${rel.version}", style = MaterialTheme.typography.titleMedium, color = on)
                    Text(
                        when (s) {
                            is Updater.State.Downloading -> "Downloading ${(s.progress * 100).toInt()}%"
                            is Updater.State.Installing -> "Installing…"
                            is Updater.State.Ready -> "Downloaded, ready to install"
                            is Updater.State.Failed -> s.message
                            else -> "Update available" + if (rel.size > 0) " · ${"%.1f".format(rel.size / 1_048_576f)} MB" else ""
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (s is Updater.State.Failed) MaterialTheme.colorScheme.error else on,
                    )
                }
            }
            if (s is Updater.State.Downloading) {
                LinearWavyProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth().padding(start = 36.dp, end = 8.dp, top = 12.dp, bottom = 4.dp))
            }
            if (s is Updater.State.Installing) {
                LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(start = 36.dp, end = 8.dp, top = 12.dp, bottom = 4.dp))
            }
            if (notes && rel.notes.isNotBlank()) {
                Text(rel.notes, style = MaterialTheme.typography.bodyMedium, color = on, modifier = Modifier.padding(start = 36.dp, top = 8.dp, end = 8.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (rel.notes.isNotBlank()) TextButton(onClick = { notes = !notes }) { Text(if (notes) "Hide" else "What's new", color = on) }
                if (s is Updater.State.Available || s is Updater.State.Ready) {
                    TextButton(onClick = { Updater.dismiss(ctx, rel.version); dismissed = true }) { Text("Later", color = on) }
                }
                if (s !is Updater.State.Downloading && s !is Updater.State.Installing) {
                    TextButton(onClick = { Updater.update(ctx) }) {
                        Text(
                            when (s) {
                                is Updater.State.Failed -> "Retry"
                                is Updater.State.Ready -> "Install"
                                else -> "Update"
                            },
                            color = on,
                        )
                    }
                }
            }
        }
    }
}
