@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.savar.rivedi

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** Diary order: by when you watched (months), or by your verdict and headline score (a ranking). Names are saved. */
enum class DiarySort(val label: String) { DATE("Date watched"), RATING("Rating") }

/**
 * Diary layouts: rows with posters, a dense list like a paper diary, a wall of posters, or a calendar of every
 * month you watched something. Names are saved in prefs: never rename one.
 */
enum class DiaryView(val label: String, val icon: ImageVector) {
    LIST("List", Icons.AutoMirrored.Rounded.ViewList),
    COMPACT("Compact", Icons.Rounded.ViewHeadline),
    POSTERS("Posters", Icons.Rounded.Apps),
    CALENDAR("Calendar", Icons.Rounded.CalendarMonth),
}

/** The Diary's search and filters (kept while the app is open), order and layout (kept across launches). */
object DiaryPrefs {
    var query by mutableStateOf("")
    var picks by mutableStateOf<Picks>(emptyMap())
    var sort by mutableStateOf(DiarySort.DATE)
        private set
    var view by mutableStateOf(DiaryView.LIST)
        private set
    /** The layout to go back to from the calendar. */
    private var lastList = DiaryView.LIST
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences("diary", Context.MODE_PRIVATE)
        sort = DiarySort.entries.firstOrNull { it.name == p.getString("sort", null) } ?: DiarySort.DATE
        view = DiaryView.entries.firstOrNull { it.name == p.getString("view", null) } ?: DiaryView.LIST
        lastList = DiaryView.entries.firstOrNull { it.name == p.getString("list", null) && it != DiaryView.CALENDAR } ?: DiaryView.LIST
    }

    fun set(ctx: Context, sort: DiarySort = this.sort, view: DiaryView = this.view) {
        loaded = true
        this.sort = sort
        this.view = view
        if (view != DiaryView.CALENDAR) lastList = view
        ctx.getSharedPreferences("diary", Context.MODE_PRIVATE).edit()
            .putString("sort", sort.name).putString("view", view.name).putString("list", lastList.name).apply()
    }

    /** The calendar button: into the calendar, or back to the list you had. */
    fun toggleCalendar(ctx: Context) = set(ctx, view = if (view == DiaryView.CALENDAR) lastList else DiaryView.CALENDAR)

    /** For screenshots and tests. */
    internal fun reset() { query = ""; picks = emptyMap(); sort = DiarySort.DATE; view = DiaryView.LIST; lastList = DiaryView.LIST; loaded = true }
}

/** What a watch can be filtered by, worked out once per change to the diary. */
internal fun diaryFacetKeys(ws: List<Watch>, title: (String) -> Title?): Map<String, Map<String, List<String>>> =
    ws.associate { w ->
        val t = title(w.titleId)
        w.id to mapOf(
            "kind" to listOfNotNull(t?.kind?.name),
            "tier" to listOf(w.tier?.name ?: "none"),
            "year" to listOf(w.year?.toString() ?: "?"),
            "genre" to (t?.let(Genres::of) ?: emptyList()),
        )
    }

/** The words a diary search looks through: the title and its people, and everything you wrote. Never leaves the phone. */
internal fun diaryText(w: Watch, t: Title?): List<String> = listOfNotNull(
    t?.name, t?.credit, w.mood, w.thoughts, w.line, w.episodes,
) + t?.genres.orEmpty() + w.context.values.map(Opts::label)

/** The few filters worth a tap: what it is, your verdict, its genre, the year you saw it. */
internal fun <T> diaryFacets(items: List<T>, picks: Picks, keys: (T, String) -> Collection<String>): List<Facet> {
    val byTier = compareBy<Facet.Option> { o -> Tier.entries.indexOfFirst { it.name == o.key }.let { if (it < 0) 99 else it } }
    return listOf(
        facetOf("kind", "Show", items, picks, keys, { k -> Kind.entries.firstOrNull { it.name == k }?.plural ?: k }, compareBy<Facet.Option> { it.key }),
        facetOf("tier", "Verdict", items, picks, keys, { k -> Tier.entries.firstOrNull { it.name == k }?.label ?: "No verdict" }, byTier),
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
    var options by remember { mutableStateOf(false) }
    val diary = Store.diary()
    val keys = remember(diary) { diaryFacetKeys(diary, Store::title) }
    val keyOf: (Watch, String) -> Collection<String> = { w, f -> keys[w.id]?.get(f).orEmpty() }
    val picks = DiaryPrefs.picks
    val query = DiaryPrefs.query
    // The search index (your notes included) is built when you start typing, off the main thread: a journal of
    // thousands of long voice reviews takes a moment to fold. Until it's ready, search matches titles and people.
    val searching = query.isNotBlank()
    val hay by produceState<Map<String, String>?>(null, diary, searching) {
        value = if (searching) withContext(Dispatchers.Default) { diary.associate { it.id to haystack(diaryText(it, Store.title(it.titleId))) } } else null
    }
    val shown = remember(diary, picks, query, hay) {
        val q = Query(query)
        val index = hay
        diary.narrow(picks, keyOf).let { l ->
            when {
                q.blank -> l
                index != null -> l.filter { q.hits(index[it.id].orEmpty()) }
                else -> l.filter { w -> Store.title(w.titleId)?.let { q.hits(haystack(listOf(it.name, it.credit))) } == true }
            }
        }
    }
    val facets = remember(diary, picks) { diaryFacets(diary, picks, keyOf) }
    val filtering = picks.active().isNotEmpty() || query.isNotBlank()
    val headline = Store.settings.headline
    val watching = shown.filter { it.watching }
    val done = shown.filter { !it.watching }
    val groups = remember(done, sort, headline) {
        if (sort == DiarySort.DATE) groupDiary(done) else groupByRating(done, headline?.id)
    }
    var dayPick by remember { mutableStateOf<List<Watch>?>(null) }
    // The button folds to its icon while you scroll down, like Gmail's Compose.
    val fab = rememberFabState()
    Box(Modifier.fillMaxSize().nestedScroll(fab.connection)) {
        Page(
            "Diary",
            flat = true,
            actions = {
                IconButton(onClick = { DiaryPrefs.toggleCalendar(ctx) }) {
                    if (view == DiaryView.CALENDAR) Icon(Icons.Rounded.ViewAgenda, "Show as a list") else Icon(Icons.Rounded.CalendarMonth, "Show as a calendar")
                }
                IconButton(onClick = onPast) { Icon(Icons.Rounded.History, "Add past watches") }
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
                    ix.item("search") {
                        SearchField(
                            DiaryPrefs.query, { DiaryPrefs.query = it }, "Search titles, people, your notes",
                            Modifier.padding(top = 4.dp, bottom = 8.dp),
                            filtering = picks.active().isNotEmpty(), onFilter = { options = true },
                        )
                    }
                    ix.item("active") { ActiveFilters(facets, picks) { DiaryPrefs.picks = it } }
                    if (filtering) ix.item("result") { ResultLine(shown.size, diary.size, if (diary.size == 1) "watch" else "watches") }
                    if (shown.isEmpty()) return@LazyColumn
                    if (view == DiaryView.CALENDAR) {
                        calendarItems(ix, shown) { ws -> dayPick = ws }
                        return@LazyColumn
                    }
                    if (sort == DiarySort.DATE) {
                        if (!filtering) ix.item("year") { Box(Modifier.padding(top = 12.dp)) { YearCard() } }
                        if (watching.isNotEmpty()) diaryGroup(ix, "Watching", "Watching", watching, view)
                        groups.forEach { (label, ws) -> diaryGroup(ix, label, shortMark(label, ws), ws, view) }
                    } else {
                        groups.forEach { (label, ws) -> diaryGroup(ix, label, label, ws, view, showTier = false) }
                    }
                }
                FastScroller(list, { marks.marks.at(it) })
            }
        }
        if (diary.isNotEmpty()) {
            FoldingFab(
                expanded = fab.expanded,
                icon = Icons.Rounded.Edit,
                text = "Log",
                onClick = onLog,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }
    if (options) {
        FilterSheet(facets, picks, { DiaryPrefs.picks = it }, shown.size, if (shown.size == 1) "watch" else "watches", { options = false }) {
            ChoiceRow("Sort by", DiarySort.entries, sort, { it.label }) { DiaryPrefs.set(ctx, sort = it) }
            val lists = DiaryView.entries - DiaryView.CALENDAR
            ViewChoice(lists, if (view == DiaryView.CALENDAR) DiaryView.LIST else view, { it.label }, { it.icon }) { DiaryPrefs.set(ctx, view = it) }
        }
    }
    dayPick?.let { ws ->
        ModalBottomSheet(onDismissRequest = { dayPick = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            val nav = LocalNav.current
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                Text(Fmt.longDay(ws.first().date), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp, bottom = 12.dp))
                Group {
                    ws.forEach { w -> Store.title(w.titleId)?.let { t -> item { DiaryRow(t, w) { dayPick = null; nav.open(Route.TitlePage(t.id)) } } } }
                }
            }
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
private fun diaryGroup(ix: Indexer, label: String, mark: String, list: List<Watch>, view: DiaryView, showTier: Boolean = true) {
    val rows = list.mapNotNull { w -> Store.title(w.titleId)?.let { it to w } }
    if (rows.isEmpty()) return
    ix.header("h:$label", mark) { GroupHeading(label) }
    when (view) {
        DiaryView.POSTERS -> ix.grid(rows, 3, { "$label:" + it.second.id }, gap = 12.dp) { (t, w), m ->
            val nav = LocalNav.current
            PosterCell(t, w, showTier, m) { nav.open(Route.TitlePage(t.id)) }
        }
        else -> rows.forEachIndexed { i, (t, w) ->
            ix.item("$label:" + w.id) {
                val nav = LocalNav.current
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = groupShape(i, rows.size),
                    modifier = Modifier.fillMaxWidth().padding(bottom = if (i == rows.lastIndex) 0.dp else 2.dp),
                ) {
                    if (view == DiaryView.COMPACT) CompactRow(t, w, showTier) { nav.open(Route.TitlePage(t.id)) }
                    else DiaryRow(t, w, showTier) { nav.open(Route.TitlePage(t.id)) }
                }
            }
        }
    }
}

/** A group's heading, as on every Group in the family, on the page colour so rows pass cleanly under it. */
@androidx.compose.runtime.Composable
private fun GroupHeading(label: String) {
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = 16.dp, top = 20.dp, bottom = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/**
 * The diary as a calendar you scroll through: every month you watched something, newest first, each a grid with
 * the poster on the days you watched. A day with one watch opens it; a busier day lists them.
 */
private fun calendarItems(ix: Indexer, ws: List<Watch>, onDay: (List<Watch>) -> Unit) {
    val dated = ws.filter { it.dated }
    if (dated.isEmpty()) return
    val byDay = dated.groupBy { it.date }
    val today = LocalDate.now()
    val firstDay = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    dated.map { YearMonth.from(it.date) }.distinct().sortedDescending().forEach { month ->
        val label = month.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + month.year
        val count = dated.count { YearMonth.from(it.date) == month }
        ix.header("cal:$month", month.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " " + month.year) {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                Row(Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(if (count == 1) "1 watch" else "$count watches", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                    (0 until 7).forEach { i ->
                        Text(
                            firstDay.plus(i.toLong()).getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        val lead = ((month.atDay(1).dayOfWeek.value - firstDay.value) + 7) % 7
        val weeks = (lead + month.lengthOfMonth() + 6) / 7
        (0 until weeks).forEach { week ->
            ix.item("cal:$month:$week") {
                // Shorter than a poster (the top of it shows), so a few months fit on a screen.
                Row(Modifier.padding(bottom = 3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    (0 until 7).forEach { col ->
                        val n = week * 7 + col - lead + 1
                        Box(Modifier.weight(1f).aspectRatio(0.82f)) {
                            if (n in 1..month.lengthOfMonth()) DayCell(month.atDay(n), byDay[month.atDay(n)].orEmpty(), today, onDay)
                        }
                    }
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun DayCell(d: LocalDate, ws: List<Watch>, today: LocalDate, onDay: (List<Watch>) -> Unit) {
    val nav = LocalNav.current
    val scheme = MaterialTheme.colorScheme
    val t = ws.firstOrNull()?.let { Store.title(it.titleId) }
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
            .background(if (t != null) scheme.surfaceContainerHighest else scheme.surfaceContainerLow)
            .then(if (d == today) Modifier.border(1.dp, scheme.outline, RoundedCornerShape(8.dp)) else Modifier)
            .clickable(enabled = ws.isNotEmpty()) { if (ws.size == 1) nav.open(Route.TitlePage(ws[0].titleId)) else onDay(ws) },
    ) {
        if (t != null) {
            BoxWithConstraints(Modifier.fillMaxSize()) { Poster(t, maxWidth, corner = 8.dp, showName = false) }
            if (ws.size > 1) Box(Modifier.align(Alignment.TopEnd).padding(2.dp)) { Badge("+${ws.size - 1}") }
        }
        Text(
            d.dayOfMonth.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = if (t != null) scheme.onSurface else scheme.onSurfaceVariant,
            modifier = Modifier.align(if (t != null) Alignment.BottomStart else Alignment.Center)
                .then(if (t != null) Modifier.padding(3.dp).background(scheme.surface.copy(alpha = 0.75f), CircleShape).padding(horizontal = 4.dp) else Modifier),
        )
    }
}

/** "Good · 7.1", or just "7.1" where the heading already gives the verdict (the headline score goes unnamed). */
@Composable
private fun verdictLine(w: Watch, showTier: Boolean): String {
    val score = Store.settings.headlineOf(w)?.let(Scores::text)
    return listOfNotNull(
        w.tier?.label?.takeIf { showTier },
        score,
    ).joinToString(" · ")
}

/** A paper-diary line: the day on the left, the title, the verdict on the right. */
@Composable
private fun CompactRow(t: Title, w: Watch, showTier: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (w.dated) {
                Text(w.date.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium)
                Text(
                    w.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            } else {
                Text("–", style = MaterialTheme.typography.titleMedium, color = scheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            t.name + if ((w.id in Store.rewatchIds())) " ↺" else "",
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        val v = verdictLine(w, showTier)
        if (v.isNotBlank()) {
            Spacer(Modifier.width(12.dp))
            Text(v, style = MaterialTheme.typography.labelLarge, color = scheme.primary, maxLines = 1)
        }
    }
}

/** A poster on the wall, with its verdict under it. */
@Composable
private fun PosterCell(t: Title, w: Watch, showTier: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) { Poster(t, maxWidth, corner = 12.dp, showName = true) }
        val v = verdictLine(w, showTier)
        Text(
            v.ifBlank { if (w.dated) Fmt.day(w.date) else t.year?.toString().orEmpty() },
            style = MaterialTheme.typography.labelMedium,
            color = if (v.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
        )
    }
}

/**
 * The diary as a ranking: grouped by verdict (All-time first), then by headline score, highest first, then most
 * recent. Watches without a verdict come last.
 */
internal fun groupByRating(list: List<Watch>, headline: String?): List<Pair<String, List<Watch>>> {
    fun score(w: Watch) = headline?.let { w.scores[it] } ?: -1
    return list.groupBy { it.tier }
        .toList()
        .sortedBy { (tier, _) -> tier?.ordinal ?: Int.MAX_VALUE }
        .map { (tier, ws) ->
            (tier?.label ?: "No verdict") to ws.sortedWith(compareByDescending<Watch> { score(it) }.thenByDescending { it.date }.thenByDescending { it.createdAt })
        }
}

/** This year at a glance. */
@Composable
private fun YearCard() {
    val year = LocalDate.now().year
    val films = Store.countThisYear(Kind.MOVIE, year)
    val shows = Store.countThisYear(Kind.TV, year)
    val allTime = Store.diary().count { it.date.year == year && it.tier == Tier.ALL_TIME }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
            Text("$year so far", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                Stat(films, if (films == 1) "film" else "films", Modifier.weight(1f))
                Stat(shows, if (shows == 1) "show" else "shows", Modifier.weight(1f))
                Stat(allTime, "all-time", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Stat(n: Int, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(n.toString(), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
fun DiaryRow(t: Title, w: Watch, showTier: Boolean = true, onClick: () -> Unit) {
    val rewatch = (w.id in Store.rewatchIds())
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Poster(t, 48.dp, corner = 8.dp, showName = false)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    // In "Earlier" and "Sometime in 2019" the group already says when.
                    (if (w.watching) "Since " + Fmt.day(w.date) else Fmt.day(w.date)).takeIf { w.dated },
                    Fmt.scope(w).takeIf { t.kind == Kind.TV && it.isNotBlank() },
                    "Rewatch".takeIf { rewatch },
                ).joinToString(" · ").ifBlank { t.year?.toString() ?: t.kind.label },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Verdict and headline score share one quiet line: "Good · 7".
            val verdict = verdictLine(w, showTier)
            if (verdict.isNotBlank()) Text(verdict, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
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
