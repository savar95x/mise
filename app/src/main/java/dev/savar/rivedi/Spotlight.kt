package dev.savar.rivedi

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * The Diary's one card slot (0.41, the owner's spec): something pending first (a score to give),
 * else a memory (on this day, or a line you kept), else nothing at all. Pure logic here, tested in ModelTest.
 */
sealed interface Spot {
    /** Dismissing hides this exact action card for good. Memories can't be dismissed (0.42); they rotate daily. */
    val key: String

    /** Memorable, a few days on (Advanced logging only: that's where the score lives). */
    data class StillWithYou(val w: Watch, val days: Long) : Spot { override val key get() = "memorable:" + w.id }
    /** Finished recently, no headline score yet. */
    data class Unrated(val w: Watch, val days: Long) : Spot { override val key get() = "rate:" + w.id }
    data class Memory(val w: Watch, val exact: Boolean, val day: Long) : Spot { override val key get() = "memory:${w.id}:$day" }
    data class KeptLine(val t: Title, val l: Line, val day: Long) : Spot { override val key get() = "line:${l.id}:$day" }
}

object Spotlight {
    /** How far back a finished watch still counts as pending. */
    const val RECENT_DAYS = 14L

    fun pick(
        diary: List<Watch>,
        settings: Settings,
        today: LocalDate,
        dismissed: Set<String>,
        lines: List<Pair<Title, Line>> = emptyList(),
    ): Spot? {
        fun ok(s: Spot) = s.key !in dismissed
        val day = today.toEpochDay()
        val recent = diary.filter { !it.watching && it.dated && ChronoUnit.DAYS.between(it.date, today) in 0..RECENT_DAYS }
            .sortedWith(compareByDescending<Watch> { it.day }.thenByDescending { it.createdAt })
        val memorable = settings.advanced && settings.activeAxes.any { it.id == "memorable" }
        val actions = sequence {
            if (memorable) recent.filter { "memorable" !in it.scores && ChronoUnit.DAYS.between(it.date, today) >= 2 }
                .forEach { yield(Spot.StillWithYou(it, ChronoUnit.DAYS.between(it.date, today))) }
            val head = settings.headline?.id
            if (head != null) recent.filter { head !in it.scores }.forEach { yield(Spot.Unrated(it, ChronoUnit.DAYS.between(it.date, today))) }
            // Shows in progress live on the Watching shelf above (0.76), never here: nothing shows twice.
        }
        actions.firstOrNull(::ok)?.let { return it }

        val otd = Rewind.onThisDay(diary, today)
        otd.watches.sortedByDescending { it.memos.isNotEmpty() }.map { Spot.Memory(it, otd.exact, day) }.firstOrNull(::ok)?.let { return it }
        if (lines.isNotEmpty()) {
            // A line of the day: the same one all day, a different one tomorrow.
            val stable = lines.sortedBy { it.second.id }
            val (t, l) = stable[Math.floorMod(day, stable.size.toLong()).toInt()]
            Spot.KeptLine(t, l, day).takeIf(::ok)?.let { return it }
        }
        return null
    }

    fun ago(days: Long): String = when (days) { 0L -> "today"; 1L -> "yesterday"; else -> "$days days ago" }

    /**
     * How long since you last moved a show on (the Watching rows, 0.79): "Today", "Yesterday", "3d", "2w", "3mo", "2y".
     */
    fun since(then: LocalDate, today: LocalDate): String {
        val d = java.time.temporal.ChronoUnit.DAYS.between(then, today).coerceAtLeast(0)
        return when {
            d == 0L -> "Today"
            d == 1L -> "Yesterday"
            d < 7 -> "${d}d"
            d < 30 -> "${d / 7}w"
            d < 365 -> "${java.time.temporal.ChronoUnit.MONTHS.between(then, today).coerceAtLeast(1)}mo"
            else -> "${java.time.temporal.ChronoUnit.YEARS.between(then, today).coerceAtLeast(1)}y"
        }
    }

    /** "S2" for one season, otherwise the scope as written ("Seasons 1–3"), or nothing. */
    fun season(w: Watch): String = if (w.seasons.size == 1 && !w.whole) "S${w.seasons[0]}" else Fmt.scope(w, withEpisodes = false)
}

/** Cards you closed, kept across launches. */
object SpotPrefs {
    var dismissed by mutableStateOf<Set<String>>(emptySet())
        private set
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        dismissed = ctx.getSharedPreferences("spotlight", Context.MODE_PRIVATE).getStringSet("dismissed", emptySet()).orEmpty().toSet()
    }

    fun dismiss(ctx: Context, key: String) {
        // Memories and lines are keyed by day; yesterday's keys are dropped so the set never grows without end.
        val today = LocalDate.now().toEpochDay().toString()
        dismissed = dismissed.filter { !(it.startsWith("memory:") || it.startsWith("line:")) || it.endsWith(":$today") }.toSet() + key
        ctx.getSharedPreferences("spotlight", Context.MODE_PRIVATE).edit().putStringSet("dismissed", dismissed).apply()
    }

    internal fun reset() { dismissed = emptySet(); loaded = true }
}

/** The card itself, or nothing. */
@Composable
fun SpotlightCard(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    remember { SpotPrefs.load(ctx) }
    val diary = Store.diary()
    val spot = remember(diary, Store.settings, SpotPrefs.dismissed, Store.titles) {
        Spotlight.pick(diary, Store.settings, LocalDate.now(), SpotPrefs.dismissed, Store.lines())
    } ?: return
    val w = when (spot) {
        is Spot.StillWithYou -> spot.w
        is Spot.Unrated -> spot.w
        is Spot.Memory -> spot.w
        is Spot.KeptLine -> null
    }
    val t = (if (spot is Spot.KeptLine) spot.t else w?.let { Store.title(it.titleId) }) ?: return
    val action = spot is Spot.StillWithYou || spot is Spot.Unrated
    // A memory looks like one (0.87): the film's poster, blurred and darkened, fills the card; not a list row.
    MemoryCard(
        t,
        onClick = { nav.open(if (spot is Spot.KeptLine) Route.FilmLines(t.id) else Route.TitlePage(t.id)) },
        modifier = modifier,
        // Only actions can be closed (0.42): memories aren't a task, they just change each day.
        trailing = if (action) ({
            IconButton(onClick = { SpotPrefs.dismiss(ctx, spot.key) }) { Icon(Icons.Rounded.Close, "Hide", Modifier.size(20.dp)) }
        }) else null,
    ) {
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        when (spot) {
            is Spot.StillWithYou -> {
                // The title alone, then when and the question (0.79): the meaning never gets cut off.
                MemoryTitle(t.name)
                Text(Spotlight.ago(spot.days).replaceFirstChar { it.uppercase() } + " · Still with you?", style = MaterialTheme.typography.bodyMedium, color = quiet)
                ActionButton("Rate it") { nav.open(Route.Log(t.id, spot.w.id)) }
            }
            is Spot.Unrated -> {
                MemoryTitle(t.name)
                Text(Spotlight.ago(spot.days).replaceFirstChar { it.uppercase() } + " · No score yet", style = MaterialTheme.typography.bodyMedium, color = quiet)
                ActionButton("Rate it") { nav.open(Route.Log(t.id, spot.w.id)) }
            }
            is Spot.Memory -> {
                val ago = Rewind.yearsAgo(spot.w, LocalDate.now())
                Text(if (spot.exact) ago else "This week, " + ago.replaceFirstChar { it.lowercase() }, style = MaterialTheme.typography.labelLarge, color = quiet)
                MemoryTitle(t.name)
                // Your words in the serif italic (0.88): why this score, else Thoughts, else a line you kept.
                memoryLine(t, spot.w)?.let { MemoryVerdict(it) }
                Store.settings.headlineOf(spot.w)?.let { ScorePill(Scores.text(it), Modifier.padding(top = 10.dp)) }
                spot.w.memos.firstOrNull()?.let { MemoPill(it) }
            }
            is Spot.KeptLine -> {
                Text("A line you kept", style = MaterialTheme.typography.labelLarge, color = quiet)
                Spacer(Modifier.height(4.dp))
                Text(
                    "“" + spot.l.text + "”",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = QuoteFont, fontStyle = FontStyle.Italic),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(spot.l.who, t.name).filter { it.isNotBlank() }.joinToString(" · ", prefix = "— "),
                    style = MaterialTheme.typography.bodySmall,
                    color = quiet,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/**
 * A memory (0.87: the Diary's card slot and Rewind's "This week, years ago"): the film's poster, blurred and darkened,
 * fills the card edge to edge (pre-blurred and cached, `PosterBackdrop`), and everything on it is drawn in the dark
 * scheme so it reads the same in light mode. A 60 dp poster with a soft shadow on the left, the content beside it,
 * the rows' 24 dp corners, a little more air than a row.
 */
@Composable
internal fun MemoryCard(
    t: Title,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    MaterialTheme(colorScheme = RivediDark, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        Surface(onClick = onClick, color = Brand.Ink, contentColor = RivediDark.onSurface, shape = RoundedCornerShape(24.dp), modifier = modifier.fillMaxWidth()) {
            Box {
                if (t.poster.isNotBlank()) {
                    PosterBackdrop(t, Modifier.matchParentSize(), blur = 28.dp, placeholder = false)
                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.55f)))
                }
                // A hero (0.88): about twice a row's height, the poster twice a row's thumbnail.
                Row(Modifier.padding(start = 20.dp, top = 20.dp, bottom = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Poster(t, 104.dp, Modifier.shadow(10.dp, RoundedCornerShape(12.dp)), corner = 12.dp, showName = false)
                    Spacer(Modifier.width(20.dp))
                    Column(Modifier.weight(1f), content = content)
                    if (trailing != null) Box(Modifier.align(Alignment.Top)) { trailing() } else Spacer(Modifier.width(16.dp))
                }
            }
        }
    }
}

/**
 * Your verdict on a watch, in your words (0.88): why this score; else the first line of Thoughts, tidied; else null.
 * The Diary's rows show it as their second line, the memory cards in the serif.
 */
internal fun verdictOf(w: Watch): String? =
    w.why.trim().lineSequence().firstOrNull { it.isNotBlank() }?.trim()
        ?: w.thoughts.trim().lineSequence().firstOrNull { it.isNotBlank() }?.let { Tidy.tidy(it).trim() }?.takeIf { it.isNotBlank() }

/** For a memory card: the verdict, else a line you kept from this watch (or the film). */
internal fun memoryLine(t: Title, w: Watch): String? =
    verdictOf(w) ?: (t.lines.firstOrNull { it.watchId == w.id && it.text.isNotBlank() } ?: t.lines.firstOrNull { it.text.isNotBlank() })?.let { "“" + it.text.trim() + "”" }

/** The film's name on a memory: the serif, a step larger than a row's title. */
@Composable
internal fun MemoryTitle(name: String, lines: Int = 2) {
    Text(name, style = MaterialTheme.typography.titleLarge.copy(fontFamily = QuoteFont, fontSize = 26.sp, lineHeight = 32.sp), maxLines = lines, overflow = TextOverflow.Ellipsis)
}

/** Your verdict on a memory card: the serif italic, up to two lines. */
@Composable
internal fun MemoryVerdict(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = QuoteFont, fontStyle = FontStyle.Italic, fontSize = 17.sp, lineHeight = 23.sp),
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun ActionButton(label: String, onClick: () -> Unit) {
    androidx.compose.material3.Button(onClick = onClick, contentPadding = PaddingValues(horizontal = 16.dp), modifier = Modifier.padding(top = 10.dp).height(36.dp)) {
        Text(label)
    }
}

/** "▶ 0:42 memo": plays right here, from the card. */
@Composable
private fun MemoPill(m: Memo) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var here by remember(m.file) { mutableStateOf(Store.memoFile(ctx, m).exists()) }
    val playing = Player.playing == m.file && !Player.paused
    FilledTonalButton(
        onClick = { play(ctx, nav, scope, m, here) { here = true } },
        enabled = here || Drive.on,
        contentPadding = PaddingValues(start = 10.dp, end = 14.dp),
        modifier = Modifier.padding(top = 10.dp).height(36.dp),
    ) {
        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(20.dp))
        Spacer(Modifier.width(4.dp))
        Text(Fmt.duration(m.durationMs) + " memo")
    }
}

/**
 * A year at a glance (0.41): opened from the Diary's "14 films in 2026 ›". The year card moved here, off the
 * home screen, because its numbers never changed what the owner did next.
 */
@Composable
fun YearPage(start: Int) {
    val nav = LocalNav.current
    val diary = Store.diary()
    val years = remember(diary) { diary.filter { !it.watching }.mapNotNull { it.year }.distinct().sortedDescending() }
    var year by remember { mutableIntStateOf(start) }
    val ofYear = remember(diary, year) { diary.filter { it.year == year } }
    val n = remember(ofYear) { Rewind.numbers(ofYear, Store.titles, Store.rewatchIds()) }
    val head = Store.settings.headline?.id
    val best = remember(ofYear, head) {
        if (head == null) emptyList() else ofYear.filter { !it.watching && head in it.scores }
            .sortedWith(compareByDescending<Watch> { it.scores[head] }.thenByDescending { it.day }).take(5)
    }
    val great = remember(ofYear, head) { ofYear.count { !it.watching && Band.of(head?.let { h -> it.scores[h] }) == Band.TOP } }
    Page(year.toString(), onBack = { nav.back() }, serif = true, actions = {
        // The year as a story card (0.46).
        if (ofYear.any { !it.watching }) {
            FilledTonalButton(onClick = { nav.open(Route.YearCard(year)) }, contentPadding = PaddingValues(horizontal = 16.dp), modifier = Modifier.height(36.dp)) {
                Text("Share your year")
            }
        }
    }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            state = rememberKeptListState("year"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            if (years.size > 1) {
                item("years") {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        years.forEach { y -> FilterChip(selected = y == year, onClick = { year = y }, label = { Text(y.toString()) }, colors = chipColors()) }
                    }
                }
            }
            item("card") {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
                    // Films and shows counted apart (0.76): films and their hours, then shows (0.81, not seasons) and theirs.
                    Column(Modifier.padding(horizontal = 24.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row {
                            YearStat(n.films, if (n.films == 1) "film" else "films", Modifier.weight(1f))
                            YearStat(n.filmHours, if (n.filmHours == 1) "hour of film" else "hours of film", Modifier.weight(1f))
                        }
                        if (n.shows > 0) Row {
                            YearStat(n.shows, if (n.shows == 1) "show" else "shows", Modifier.weight(1f))
                            if (n.showHours > 0) YearStat(n.showHours, if (n.showHours == 1) "hour of shows" else "hours of shows", Modifier.weight(1f))
                            else Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            val facts = listOfNotNull(
                great.takeIf { it > 0 }?.let { "Rated 8.5 or more" to it.toString() },
                n.topGenres.takeIf { it.isNotEmpty() }?.let { "Most watched" to it.joinToString(", ") },
                n.busiest?.let { (m, c) -> "Busiest month" to "${m.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault())} · $c" },
                n.rewatches.takeIf { it > 0 }?.let { "Rewatches" to it.toString() },
            )
            if (facts.isNotEmpty()) item("gap") { Spacer(Modifier.height(12.dp)) }
            facts.forEachIndexed { i, (k, v) ->
                item(key = "f:$k") {
                    Box(Modifier.padding(bottom = if (i == facts.lastIndex) 0.dp else ListGap)) {
                        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = groupShape(i, facts.size), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(k, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                Text(v, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            if (best.isNotEmpty()) {
                item("best") {
                    Text(
                        "Your best of $year",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = CONTENT_INSET, top = 24.dp, bottom = 8.dp),
                    )
                }
                best.forEachIndexed { i, w ->
                    val t = Store.title(w.titleId) ?: return@forEachIndexed
                    item(key = "b:" + w.id) {
                        Box(Modifier.padding(bottom = if (i == best.lastIndex) 0.dp else ListGap)) {
                            DiaryRow(t, w, shape = groupShape(i, best.size)) { nav.open(Route.TitlePage(t.id, from = "r:" + w.id)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YearStat(n: Int, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(n.toString(), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

/** "14 films in 2026", "14 films · 1 show in 2026" (0.81: shows count as shows), or null with nothing finished. */
internal fun yearLine(films: Int, shows: Int, year: Int): String? {
    if (films == 0 && shows == 0) return null
    val parts = listOfNotNull(
        films.takeIf { it > 0 }?.let { "$it " + if (it == 1) "film" else "films" },
        shows.takeIf { it > 0 }?.let { "$it " + if (it == 1) "show" else "shows" },
    )
    return parts.joinToString(" · ") + " in $year"
}
