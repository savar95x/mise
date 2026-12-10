package dev.savar.rivedi

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/**
 * Looking back (0.40), pure logic: what you watched on this day in earlier years, and your numbers. Tested in
 * ModelTest; the screen below only lays it out. There is no averaged score here on purpose (see CLAUDE.md, rule 5).
 */
object Rewind {
    /** Watches on today's date in earlier years, newest first. [exact] is false when it fell back to this week. */
    data class OnThisDay(val exact: Boolean, val watches: List<Watch>)

    fun onThisDay(diary: List<Watch>, today: LocalDate): OnThisDay {
        val earlier = diary.filter { it.dated && !it.watching && it.date.year < today.year }
        val exact = earlier.filter { it.date.monthValue == today.monthValue && it.date.dayOfMonth == today.dayOfMonth }
        if (exact.isNotEmpty()) return OnThisDay(true, exact.sortedByDescending { it.day })
        // Nothing on the day itself: the same week (three days either side), in any earlier year.
        val week = earlier.filter { w ->
            val sameDay = runCatching { w.date.withYear(today.year) }.getOrNull() ?: return@filter false
            abs(ChronoUnit.DAYS.between(today, sameDay)) <= 3
        }
        return OnThisDay(false, week.sortedByDescending { it.day })
    }

    data class Numbers(
        val films: Int,
        val shows: Int,
        /** Hours of film (runtime × film watches; shows have no reliable episode count, so they're left out). */
        val filmHours: Int,
        val rewatches: Int,
        /** Year → finished watches that year, newest first; undated watches aren't in it. */
        val byYear: List<Pair<Int, Int>>,
        /** The three genres you've watched most, by finished watches. */
        val topGenres: List<String>,
        /** The month with the most finished watches, and how many (null with none dated). */
        val busiest: Pair<YearMonth, Int>?,
    )

    fun numbers(diary: List<Watch>, titles: Map<String, Title>, rewatchIds: Set<String>): Numbers {
        val done = diary.filter { !it.watching && titles[it.titleId] != null }
        val kindOf = { w: Watch -> titles.getValue(w.titleId).kind }
        val films = done.filter { kindOf(it) == Kind.MOVIE }
        return Numbers(
            films = films.map { it.titleId }.distinct().size,
            shows = done.filter { kindOf(it) == Kind.TV }.map { it.titleId }.distinct().size,
            filmHours = films.sumOf { titles.getValue(it.titleId).runtime ?: 0 } / 60,
            rewatches = done.count { it.id in rewatchIds },
            byYear = done.mapNotNull { it.year }.groupingBy { it }.eachCount().toList().sortedByDescending { it.first },
            topGenres = done.flatMap { Genres.of(titles.getValue(it.titleId)) }.groupingBy { it }.eachCount()
                .toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }).take(3).map { it.first },
            busiest = done.filter { it.dated }.groupingBy { YearMonth.from(it.date) }.eachCount()
                .maxWithOrNull(compareBy<Map.Entry<YearMonth, Int>> { it.value }.thenBy { it.key })?.let { it.key to it.value },
        )
    }

    fun yearsAgo(w: Watch, today: LocalDate): String {
        val n = today.year - w.date.year
        return if (n == 1) "A year ago" else "$n years ago"
    }
}

/**
 * The third tab (0.40, replacing Lines): looking back. On this day, the lines you've kept (the deck, with all of
 * them a tap away), and your numbers. The owner's later analysis goes here too.
 */
@Composable
fun RewindScreen(onPast: () -> Unit) {
    val nav = LocalNav.current
    val today = remember { LocalDate.now() }
    val diary = remember(Store.watches, Store.titles) { Store.diary() }
    val day = remember(diary) { Rewind.onThisDay(diary, today) }
    val lines = remember(Store.titles) { Store.lines() }
    val deck = remember(lines, LinesPrefs.seed) { deal(lines, LinesPrefs.seed) }
    val numbers = remember(diary) { Rewind.numbers(diary, Store.titles, Store.rewatchIds()) }

    Page("Rewind", actions = { TabMenu(onPast) }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            state = rememberLazyListState(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            if (diary.isEmpty() && lines.isEmpty()) {
                item("empty") {
                    Empty(
                        Icons.Rounded.History,
                        "Nothing to look back on yet",
                        "What you watched on this day, the lines you kept and your numbers gather here as you log.",
                        null, {},
                    )
                }
                return@LazyColumn
            }

            if (day.watches.isNotEmpty()) {
                item("day:head") { Heading(if (day.exact) "On this day" else "This week, years ago") }
                day.watches.forEachIndexed { i, w ->
                    val t = Store.titles[w.titleId] ?: return@forEachIndexed
                    item(key = "otd:" + w.id) {
                        Column(Modifier.padding(bottom = if (i == day.watches.lastIndex) 0.dp else ListGap)) {
                            DiaryRow(t, w, shape = groupShape(i, day.watches.size)) { nav.open(Route.TitlePage(t.id)) }
                        }
                    }
                }
                item("day:years") {
                    // How long ago, once, under the group: the rows already carry their dates.
                    val agos = day.watches.map { Rewind.yearsAgo(it, today) }.distinct()
                    Text(
                        agos.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                    )
                }
            }

            if (lines.isNotEmpty()) {
                item("lines:head") {
                    Heading(
                        "Lines",
                        trailing = if (lines.size == 1) "1 line" else "All ${lines.size}",
                        onTrailing = { nav.open(Route.AllLines) },
                    )
                }
                item("lines:deck") { Deck(deck) { t -> nav.open(Route.FilmLines(t.id)) } }
            }

            if (diary.isNotEmpty()) {
                item("numbers:head") { Heading("Your numbers") }
                item("numbers:card") { NumbersCard(numbers) }
                val facts = listOfNotNull(
                    numbers.topGenres.takeIf { it.isNotEmpty() }?.let { "Most watched" to it.joinToString(", ") },
                    numbers.busiest?.let { (m, n) -> "Busiest month" to "${m.format(MONTH)} · $n" },
                    numbers.rewatches.takeIf { it > 0 }?.let { "Rewatches" to it.toString() },
                )
                if (facts.isNotEmpty()) {
                    item("numbers:gap") { Spacer(Modifier.height(12.dp)) }
                    facts.forEachIndexed { i, (k, v) ->
                        item(key = "fact:$k") {
                            Column(Modifier.padding(bottom = if (i == facts.lastIndex) 0.dp else ListGap)) { FactRow(k, v, groupShape(i, facts.size)) }
                        }
                    }
                }
                if (numbers.byYear.size > 1) {
                    item("years:head") { Heading("By year") }
                    val top = numbers.byYear.maxOf { it.second }
                    numbers.byYear.forEachIndexed { i, (year, n) ->
                        item(key = "year:$year") {
                            Column(Modifier.padding(bottom = if (i == numbers.byYear.lastIndex) 0.dp else ListGap)) {
                                YearBar(year, n, n.toFloat() / top, groupShape(i, numbers.byYear.size))
                            }
                        }
                    }
                }
            }
        }
    }
}

private val MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault())

@Composable
private fun Heading(label: String, trailing: String? = null, onTrailing: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f).padding(start = 16.dp),
        )
        if (trailing != null) {
            TextButton(onClick = onTrailing) {
                Text(trailing)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
            }
        }
    }
}

@Composable
private fun NumbersCard(n: Rewind.Numbers) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
            Figure(n.films, if (n.films == 1) "film" else "films", Modifier.weight(1f))
            Figure(n.shows, if (n.shows == 1) "show" else "shows", Modifier.weight(1f))
            Figure(n.filmHours, if (n.filmHours == 1) "hour of film" else "hours of film", Modifier.weight(1f))
        }
    }
}

@Composable
private fun Figure(n: Int, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(n.toString(), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
private fun FactRow(label: String, value: String, shape: androidx.compose.ui.graphics.Shape) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = shape, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A year, a quiet bar for how full it was next to your fullest, and the count. */
@Composable
private fun YearBar(year: Int, n: Int, share: Float, shape: androidx.compose.ui.graphics.Shape) {
    val scheme = MaterialTheme.colorScheme
    Surface(color = scheme.surfaceContainer, shape = shape, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(year.toString(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(56.dp))
            Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(scheme.surfaceContainerHighest)) {
                Box(Modifier.fillMaxWidth(share.coerceIn(0.03f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(scheme.primary))
            }
            Spacer(Modifier.width(16.dp))
            Text(n.toString(), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(32.dp), maxLines = 1)
        }
    }
}
