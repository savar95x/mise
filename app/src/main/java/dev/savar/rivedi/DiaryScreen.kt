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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewHeadline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale

/** Diary order. Names are saved in prefs: never rename one. */
enum class DiarySort(val label: String) { DATE("Newest first"), OLDEST("Oldest first"), RATING("Rating"), TITLE("Title") }

/** Diary layouts: rows with posters, one line each like a paper diary, a wall of posters, or a month calendar. */
enum class DiaryView(val label: String, val icon: ImageVector) {
    LIST("List", Icons.AutoMirrored.Rounded.ViewList),
    COMPACT("Compact", Icons.Rounded.ViewHeadline),
    POSTERS("Posters", Icons.Rounded.Apps),
    CALENDAR("Calendar", Icons.Rounded.CalendarMonth),
}

/** The Diary's search, filters, order and layout: kept while the app is open, order and layout across launches. */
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
        lastList = DiaryView.entries.firstOrNull { it.name == p.getString("list", null) } ?: DiaryView.LIST
    }

    fun set(ctx: Context, sort: DiarySort = this.sort, view: DiaryView = this.view) {
        this.sort = sort
        this.view = view
        if (view != DiaryView.CALENDAR) lastList = view
        ctx.getSharedPreferences("diary", Context.MODE_PRIVATE).edit()
            .putString("sort", sort.name).putString("view", view.name).putString("list", lastList.name).apply()
    }

    fun toggleCalendar(ctx: Context) = set(ctx, view = if (view == DiaryView.CALENDAR) lastList else DiaryView.CALENDAR)

    /** For screenshots and tests. */
    internal fun reset() { query = ""; picks = emptyMap(); sort = DiarySort.DATE; view = DiaryView.LIST; lastList = DiaryView.LIST; loaded = true }
}

/** Gear for the top bar of each tab: Settings opens as its own page. */
@Composable
internal fun SettingsAction() {
    val nav = LocalNav.current
    IconButton(onClick = { nav.open(Route.SettingsPage) }) { Icon(Icons.Rounded.Settings, "Settings") }
}

/** What a watch can be filtered by, worked out once per change to the diary (rewatch checks aren't free). */
internal fun diaryFacetKeys(ws: List<Watch>, title: (String) -> Title?, rewatch: (Watch) -> Boolean): Map<String, Map<String, List<String>>> =
    ws.associate { w ->
        val t = title(w.titleId)
        w.id to mapOf(
            "kind" to listOfNotNull(t?.kind?.name),
            "tier" to listOf(w.tier?.name ?: "none"),
            "year" to listOf(w.year?.toString() ?: "?"),
            "genre" to t?.genres.orEmpty(),
            "company" to listOfNotNull(w.context["company"]),
            "screen" to listOfNotNull(w.context["screen"]),
            "place" to listOfNotNull(w.context["place"]),
            "more" to buildList {
                if (rewatch(w)) add("rewatch")
                if (w.memos.isNotEmpty()) add("memo")
                if (w.thoughts.isNotBlank() || w.mood.isNotBlank()) add("notes")
                if (w.watching) add("watching")
                if (w.backfill) add("backfill")
            },
        )
    }

private val MORE = mapOf("rewatch" to "Rewatches", "memo" to "Voice memos", "notes" to "With notes", "watching" to "Still watching", "backfill" to "From memory")

/** The words a diary search looks through: the title and its people, and everything you wrote. Never leaves the phone. */
internal fun diaryText(w: Watch, t: Title?): List<String> = listOfNotNull(
    t?.name, t?.credit, w.mood, w.thoughts, w.line, w.episodes,
) + t?.genres.orEmpty() + w.context.values.map(Opts::label)

@Composable
fun DiaryScreen(onLog: () -> Unit, onPast: () -> Unit) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    remember { DiaryPrefs.load(ctx) }
    val sort = DiaryPrefs.sort
    val view = DiaryPrefs.view
    var options by remember { mutableStateOf(false) }
    val diary = Store.diary()
    val rewatches = Store.rewatchIds()
    val keys = remember(diary) { diaryFacetKeys(diary, Store::title) { it.id in rewatches } }
    // The search index (your notes included) is built when you start typing, not on every visit.
    val searching = DiaryPrefs.query.isNotBlank()
    val hay = remember(diary, searching) { if (searching) diary.associate { it.id to haystack(diaryText(it, Store.title(it.titleId))) } else emptyMap() }
    val keyOf: (Watch, String) -> Collection<String> = { w, f -> keys[w.id]?.get(f).orEmpty() }
    val picks = DiaryPrefs.picks
    val query = DiaryPrefs.query
    val shown = remember(diary, picks, query) {
        val q = Query(query)
        diary.narrow(picks, keyOf).let { l -> if (q.blank) l else l.filter { q.hits(hay[it.id].orEmpty()) } }
    }
    val facets = remember(diary, picks) {
        val byTier = compareBy<Facet.Option> { o -> Tier.entries.indexOfFirst { it.name == o.key }.let { if (it < 0) 99 else it } }
        listOf(
            facetOf("kind", "Type", diary, picks, keyOf, { k -> Kind.entries.firstOrNull { it.name == k }?.plural ?: k }, compareBy<Facet.Option> { it.key }),
            facetOf("tier", "Verdict", diary, picks, keyOf, { k -> Tier.entries.firstOrNull { it.name == k }?.label ?: "No verdict" }, byTier),
            facetOf("year", "Year", diary, picks, keyOf, { if (it == "?") "Date unknown" else it }, compareByDescending<Facet.Option> { it.key.toIntOrNull() ?: Int.MIN_VALUE }),
            facetOf("genre", "Genre", diary, picks, keyOf),
            facetOf("company", "With", diary, picks, keyOf, Opts::label),
            facetOf("screen", "Screen", diary, picks, keyOf, Opts::label),
            facetOf("place", "Place", diary, picks, keyOf, Opts::label),
            facetOf("more", "More", diary, picks, keyOf, { MORE[it] ?: it }, compareBy<Facet.Option> { MORE.keys.indexOf(it.key) }),
        )
    }
    val filtering = picks.active().isNotEmpty() || query.isNotBlank()
    val fab = rememberFabState()
    Box(Modifier.fillMaxSize().nestedScroll(fab.connection)) {
        Page(
            "Diary",
            actions = {
                IconButton(onClick = { DiaryPrefs.toggleCalendar(ctx) }) {
                    if (view == DiaryView.CALENDAR) Icon(Icons.Rounded.ViewAgenda, "Show as a list") else Icon(Icons.Rounded.CalendarMonth, "Show as a calendar")
                }
                IconButton(onClick = onPast) { Icon(Icons.Rounded.History, "Add past watches") }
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
                        SearchField(DiaryPrefs.query, { DiaryPrefs.query = it }, "Search titles, people, your notes", Modifier.padding(top = 4.dp, bottom = 8.dp))
                    }
                    ix.item("filters") {
                        FilterRow(facets, picks, { DiaryPrefs.picks = it }) {
                            IconButton(onClick = { options = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort and view") }
                        }
                    }
                    if (filtering) {
                        ix.item("result") {
                            ResultLine(shown.size, diary.size, if (diary.size == 1) "watch" else "watches") { DiaryPrefs.picks = emptyMap(); DiaryPrefs.query = "" }
                        }
                    }
                    if (shown.isEmpty()) return@LazyColumn
                    if (view == DiaryView.CALENDAR) {
                        ix.item("calendar") { DiaryCalendar(shown) }
                        return@LazyColumn
                    }
                    when (sort) {
                        DiarySort.DATE, DiarySort.OLDEST -> byDate(ix, shown, view, oldest = sort == DiarySort.OLDEST)
                        DiarySort.RATING -> {
                            groupByRating(shown.filter { !it.watching }, Store.settings.headline?.id).forEach { (label, ws) ->
                                ix.header("t:$label", label) { SectionHeader(label, ws.size) }
                                diaryEntries(ix, "t:$label", ws, view, gutter = false, showTier = false)
                            }
                        }
                        DiarySort.TITLE -> {
                            shown.sortedByDescending { it.day }.sortedByName { Store.title(it.titleId)?.name.orEmpty() }
                                .groupBy { initial(Store.title(it.titleId)?.name.orEmpty()) }
                                .forEach { (letter, ws) ->
                                    ix.header("l:$letter", letter) { SectionHeader(letter, ws.size) }
                                    diaryEntries(ix, "l:$letter", ws, view, gutter = false)
                                }
                        }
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
        OptionsSheet({ options = false }) {
            ViewChoice(DiaryView.entries, view, { it.label }, { it.icon }) { DiaryPrefs.set(ctx, view = it) }
            ChoiceRow("Sort by", DiarySort.entries, sort, { it.label }) { DiaryPrefs.set(ctx, sort = it) }
        }
    }
}

/**
 * The diary by date: what you're still watching, then each year with its summary, then its months under headers
 * that stay at the top while you scroll them ("Sometime in 2019" after that year's months, "Earlier" last).
 */
private fun byDate(ix: Indexer, shown: List<Watch>, view: DiaryView, oldest: Boolean) {
    val watching = shown.filter { it.watching }
    val done = shown.filter { !it.watching }
    if (watching.isNotEmpty() && !oldest) {
        ix.header("watching", "Watching") { SectionHeader("Watching", watching.size) }
        diaryEntries(ix, "watching", watching, view, gutter = true)
    }
    val today = LocalDate.now()
    val years = done.groupBy { it.year }.toList().sortedWith(compareBy<Pair<Int?, List<Watch>>> { it.first == null }.thenByDescending { it.first ?: 0 })
    val ordered = if (oldest) years.sortedWith(compareBy<Pair<Int?, List<Watch>>> { it.first == null }.thenBy { it.first ?: 0 }) else years
    ordered.forEach { (year, ws) ->
        if (year != null) ix.item("y:$year") { YearStrip(year, ws, today) }
        val groups = groupDiary(ws, today).let { g -> if (oldest) g.reversed().map { (l, list) -> l to list.reversed() } else g }
        groups.forEach { (label, list) ->
            ix.header("m:$year:$label", shortMonthMark(label, year)) { SectionHeader(label, list.size) }
            diaryEntries(ix, "m:$year:$label", list, view, gutter = list.first().dated)
        }
    }
    if (watching.isNotEmpty() && oldest) {
        ix.header("watching", "Watching") { SectionHeader("Watching", watching.size) }
        diaryEntries(ix, "watching", watching, view, gutter = true)
    }
}

/** "December" (this year) → "Dec 2026" for the scrubber bubble, which has no year strip beside it. */
private fun shortMonthMark(label: String, year: Int?): String {
    if (year == null) return label
    val m = java.time.Month.entries.firstOrNull { label.startsWith(it.getDisplayName(TextStyle.FULL, Locale.getDefault())) } ?: return "$year"
    return m.getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " " + year
}

/** One section's watches in the chosen layout. [gutter]: the day of the month down the left, as in a paper diary. */
private fun diaryEntries(ix: Indexer, section: String, ws: List<Watch>, view: DiaryView, gutter: Boolean, showTier: Boolean = true) {
    val rows = ws.mapNotNull { w -> Store.title(w.titleId)?.let { it to w } }
    when (view) {
        DiaryView.POSTERS -> ix.grid(rows, 4, { "$section:" + it.second.id }, gap = 10.dp) { (t, w), m -> PosterCell(t, w, showTier, m) }
        else -> rows.forEachIndexed { i, (t, w) ->
            val firstOfDay = gutter && w.dated && (i == 0 || rows[i - 1].second.day != w.day || !rows[i - 1].second.dated)
            ix.item("$section:" + w.id) {
                if (view == DiaryView.COMPACT) CompactLine(t, w, gutter, firstOfDay, showTier) else DiaryLine(t, w, gutter, firstOfDay, showTier)
            }
        }
    }
}

/** "Good · 7.1", or just "7.1" where the heading already gives the verdict (the headline score goes unnamed). */
private fun verdictLine(w: Watch, showTier: Boolean): String {
    val score = Store.settings.headlineOf(w)?.let(Scores::text)
    return listOfNotNull(w.tier?.label?.takeIf { showTier }, score).joinToString(" · ")
}

/** The day of the month and its weekday, on the first watch of each day. */
@Composable
private fun DayGutter(w: Watch, show: Boolean) {
    Column(Modifier.width(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (show) {
            Text(w.date.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium)
            Text(
                w.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * A diary line: the day, a small poster, the title, and one line for your verdict (in the accent) followed by what
 * part of a show it was and whether it was a rewatch. Flat, no card: twenty of these read as a page, not a stack.
 */
@Composable
internal fun DiaryLine(t: Title, w: Watch, gutter: Boolean, firstOfDay: Boolean, showTier: Boolean = true) {
    val nav = LocalNav.current
    val scheme = MaterialTheme.colorScheme
    val rewatch = w.id in Store.rewatchIds()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { nav.open(Route.TitlePage(t.id)) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (gutter) DayGutter(w, firstOfDay) else Spacer(Modifier.width(4.dp))
        Spacer(Modifier.width(8.dp))
        Poster(t, 40.dp, corner = 6.dp, showName = false)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val verdict = verdictLine(w, showTier)
            val rest = listOfNotNull(
                (if (w.watching) "Since " + Fmt.day(w.date) else null),
                Fmt.scope(w).takeIf { t.kind == Kind.TV && it.isNotBlank() },
                "Rewatch".takeIf { rewatch },
                Fmt.watched(w, long = false).takeIf { !gutter && !w.watching },
            ).joinToString(" · ")
            val line = buildAnnotatedString {
                if (verdict.isNotBlank()) {
                    pushStyle(SpanStyle(color = scheme.primary))
                    append(verdict)
                    pop()
                    if (rest.isNotBlank()) append("  ·  ")
                }
                append(rest)
            }
            if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            else YearLine(t)
        }
        if (w.memos.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.Mic, "Voice memo", tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(8.dp))
    }
}

/** A paper-diary line: the day on the left, the title, the verdict on the right. */
@Composable
private fun CompactLine(t: Title, w: Watch, gutter: Boolean, firstOfDay: Boolean, showTier: Boolean) {
    val nav = LocalNav.current
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { nav.open(Route.TitlePage(t.id)) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (gutter) DayGutter(w, firstOfDay) else Spacer(Modifier.width(4.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            t.name + if (w.id in Store.rewatchIds()) "  ↺" else "",
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        val v = verdictLine(w, showTier).ifBlank { if (w.watching) "Watching" else "" }
        if (v.isNotBlank()) {
            Spacer(Modifier.width(12.dp))
            Text(v, style = MaterialTheme.typography.labelLarge, color = scheme.primary, maxLines = 1)
        }
        Spacer(Modifier.width(12.dp))
    }
}

/** A poster on the wall, with its verdict (or the day) under it. */
@Composable
private fun PosterCell(t: Title, w: Watch, showTier: Boolean, modifier: Modifier) {
    val nav = LocalNav.current
    Column(modifier.clip(RoundedCornerShape(10.dp)).clickable { nav.open(Route.TitlePage(t.id)) }) {
        CellPoster(t, corner = 10.dp, badge = if (w.id in Store.rewatchIds()) ({ Badge("↺") }) else null)
        val v = verdictLine(w, showTier)
        Text(
            v.ifBlank { Fmt.watched(w, long = false) },
            style = MaterialTheme.typography.labelMedium,
            color = if (v.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
        )
    }
}

/**
 * A year at a glance, opening each year of the diary: the year, then what it held ("12 films · 3 shows · 2 all-time
 * · 31h") and what you watched most. Counts follow your filters, so "Sci-fi" shows your sci-fi year.
 */
@Composable
private fun YearStrip(year: Int, ws: List<Watch>, today: LocalDate) {
    val scheme = MaterialTheme.colorScheme
    val films = ws.count { Store.title(it.titleId)?.kind == Kind.MOVIE }
    val shows = ws.filter { Store.title(it.titleId)?.kind == Kind.TV }.map { it.titleId }.distinct().size
    val allTime = ws.count { it.tier == Tier.ALL_TIME }
    val minutes = ws.sumOf { w -> Store.title(w.titleId)?.takeIf { it.kind == Kind.MOVIE }?.runtime ?: 0 }
    val genres = ws.flatMap { Store.title(it.titleId)?.genres.orEmpty() }.groupingBy { it }.eachCount()
        .entries.sortedByDescending { it.value }.take(2).filter { it.value > 1 }.map { it.key }
    Column(Modifier.fillMaxWidth().padding(start = 4.dp, top = 20.dp, bottom = 2.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(year.toString(), style = MaterialTheme.typography.headlineMedium)
            if (year == today.year) {
                Spacer(Modifier.width(8.dp))
                Text("so far", style = MaterialTheme.typography.titleSmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            listOfNotNull(
                films.takeIf { it > 0 }?.let { "$it ${if (it == 1) "film" else "films"}" },
                shows.takeIf { it > 0 }?.let { "$it ${if (it == 1) "show" else "shows"}" },
                allTime.takeIf { it > 0 }?.let { "$it all-time" },
                (minutes / 60).takeIf { it > 0 }?.let { "${it}h of film" },
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
        if (genres.isNotEmpty()) {
            Text("Mostly " + genres.joinToString(" and "), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}

/**
 * The diary as a calendar: one month at a time (swipe or the arrows), each day you watched something showing its
 * poster. Tap a day to see just that day below; tap it again for the whole month.
 */
@Composable
private fun DiaryCalendar(ws: List<Watch>) {
    val today = LocalDate.now()
    val dated = ws.filter { it.dated }
    val byDay = remember(dated) { dated.groupBy { it.date } }
    val now = YearMonth.from(today)
    val first = dated.minOfOrNull { it.date }?.let { YearMonth.from(it) }?.takeIf { it < now } ?: now
    val last = dated.maxOfOrNull { it.date }?.let { YearMonth.from(it) }?.takeIf { it > now } ?: now
    val count = (ChronoUnit.MONTHS.between(first, last) + 1).toInt()
    val pager = rememberPagerState(initialPage = (ChronoUnit.MONTHS.between(first, now)).toInt().coerceIn(0, count - 1)) { count }
    val scope = rememberCoroutineScope()
    var picked by rememberSaveable { mutableStateOf<Long?>(null) }
    val month = first.plusMonths(pager.currentPage.toLong())
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, enabled = pager.currentPage > 0) {
                Icon(Icons.Rounded.ChevronLeft, "Previous month")
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    month.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + month.year,
                    style = MaterialTheme.typography.titleLarge,
                )
                val n = dated.count { YearMonth.from(it.date) == month }
                Text(if (n == 0) "Nothing logged" else "$n ${if (n == 1) "watch" else "watches"}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, enabled = pager.currentPage < count - 1) {
                Icon(Icons.Rounded.ChevronRight, "Next month")
            }
        }
        Spacer(Modifier.height(8.dp))
        val firstDay = WeekFields.of(Locale.getDefault()).firstDayOfWeek
        Row(Modifier.fillMaxWidth()) {
            (0 until 7).forEach { i ->
                Text(
                    firstDay.plus(i.toLong()).getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        HorizontalPager(pager, Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) { page ->
            MonthGrid(first.plusMonths(page.toLong()), firstDay, byDay, today, picked?.let(LocalDate::ofEpochDay)) { d ->
                picked = if (picked == d.toEpochDay()) null else d.toEpochDay()
            }
        }
        // The month's watches (or the picked day's), newest first, as diary lines.
        val pickedDay = picked?.let(LocalDate::ofEpochDay)?.takeIf { YearMonth.from(it) == month }
        val list = if (pickedDay != null) byDay[pickedDay].orEmpty() else dated.filter { YearMonth.from(it.date) == month }
        if (list.isNotEmpty()) {
            SectionHeader(if (pickedDay != null) Fmt.longDay(pickedDay) else "This month", list.size)
            list.forEachIndexed { i, w ->
                Store.title(w.titleId)?.let { t -> DiaryLine(t, w, gutter = true, firstOfDay = i == 0 || list[i - 1].day != w.day) }
            }
        }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, firstDay: DayOfWeek, byDay: Map<LocalDate, List<Watch>>, today: LocalDate, picked: LocalDate?, onPick: (LocalDate) -> Unit) {
    val nav = LocalNav.current
    val scheme = MaterialTheme.colorScheme
    val start = month.atDay(1)
    val lead = ((start.dayOfWeek.value - firstDay.value) + 7) % 7
    val cells = lead + month.lengthOfMonth()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        (0 until (cells + 6) / 7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until 7).forEach { col ->
                    val n = week * 7 + col - lead + 1
                    Box(Modifier.weight(1f).aspectRatio(2f / 3f)) {
                        if (n in 1..month.lengthOfMonth()) {
                            val d = month.atDay(n)
                            val ws = byDay[d].orEmpty()
                            val t = ws.firstOrNull()?.let { Store.title(it.titleId) }
                            val ring = when {
                                d == picked -> Modifier.border(2.dp, scheme.primary, RoundedCornerShape(8.dp))
                                d == today -> Modifier.border(1.dp, scheme.outline, RoundedCornerShape(8.dp))
                                else -> Modifier
                            }
                            Box(
                                Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
                                    .background(if (t != null) scheme.surfaceContainerHighest else scheme.surfaceContainerLow)
                                    .then(ring)
                                    .clickable(enabled = ws.isNotEmpty()) {
                                        if (ws.size == 1 && d == picked) nav.open(Route.TitlePage(ws[0].titleId)) else onPick(d)
                                    },
                            ) {
                                if (t != null) {
                                    BoxWithConstraints(Modifier.fillMaxSize()) { Poster(t, maxWidth, corner = 8.dp, showName = false) }
                                    if (ws.size > 1) Box(Modifier.align(Alignment.TopEnd).padding(2.dp)) { Badge("+${ws.size - 1}") }
                                }
                                Text(
                                    n.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (t != null) scheme.onSurface else scheme.onSurfaceVariant,
                                    modifier = Modifier.align(if (t != null) Alignment.BottomStart else Alignment.Center)
                                        .then(if (t != null) Modifier.padding(3.dp).background(scheme.surface.copy(alpha = 0.75f), CircleShape).padding(horizontal = 4.dp) else Modifier),
                                )
                            }
                        }
                    }
                }
            }
        }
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
