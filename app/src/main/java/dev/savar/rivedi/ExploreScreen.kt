package dev.savar.rivedi

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlin.random.Random

/** Seen or not: Explore's first question. Not seen is the default, because Explore is mostly "what next?". */
enum class Seen(val label: String) { NOT_SEEN("Not seen"), SEEN("Seen"), ALL("All") }

/** The lengths the time slider stops at; the last stop (null) is "any length". */
internal val TIME_STOPS: List<Int?> = listOf(90, 120, 150, 180, null)

/**
 * Explore's choices, kept while the app is open (not across launches: Explore starts fresh, unseen, any mood, any
 * length).
 */
object ExplorePrefs {
    var query by mutableStateOf("")
    var seen by mutableStateOf(Seen.NOT_SEEN)
    var genres by mutableStateOf<Set<String>>(emptySet())
    var stop by mutableStateOf(TIME_STOPS.lastIndex)
    fun reset() { query = ""; seen = Seen.NOT_SEEN; genres = emptySet(); stop = TIME_STOPS.lastIndex }
}

/** One title in Explore: whether it's seen, and its headline score from the latest watch that has one. */
internal data class Found(val title: Title, val seen: Boolean, val score: Int?)

/**
 * Your library: everything on the watchlist and everything you've logged, nothing from the internet. A title counts
 * as seen once it has a finished watch (one still "watching" doesn't). Unseen first in watchlist order (pinned at the
 * top), then seen by score, best first.
 */
internal fun library(titles: Collection<Title>, diary: List<Watch>, headline: String?): List<Found> {
    val byTitle = diary.groupBy { it.titleId }
    return titles.asSequence().filter { !it.deleted && (it.onWatchlist || byTitle.containsKey(it.id)) }.map { t ->
        val ws = byTitle[t.id].orEmpty()
        val score = headline?.let { h -> ws.firstNotNullOfOrNull { it.scores[h] } } // the diary comes newest first
        Found(t, ws.any { !it.watching }, score)
    }.sortedWith(
        compareBy<Found> { it.seen }
            .thenByDescending { if (it.seen) -1L else it.title.pinnedAt ?: -1L }
            .thenByDescending { if (it.seen) it.score ?: -1 else 0 }
            .thenByDescending { if (it.seen) 0L else it.title.watchlistAt ?: 0L }
            .thenBy { it.title.name.lowercase() },
    ).toList()
}

/** Explore's narrowing: seen or not, any of the picked moods, and what fits the time (shows fit: an episode is short). */
internal fun explore(all: List<Found>, seen: Seen, genres: Set<String>, minutes: Int?, query: String = ""): List<Found> {
    val q = Query(query)
    return all.filter { f ->
        val t = f.title
        (seen == Seen.ALL || f.seen == (seen == Seen.SEEN)) &&
            (genres.isEmpty() || Genres.of(t).any { it in genres }) &&
            (minutes == null || t.kind == Kind.TV || (t.runtime != null && t.runtime in 1..minutes)) &&
            (q.blank || q.hits(haystack(titleText(t))))
    }
}

/** "1h 30m", "2h", for the slider. */
internal fun hours(min: Int): String = if (min % 60 == 0) "${min / 60}h" else "${min / 60}h ${min % 60}m"

/**
 * Explore: your own library as a stage. Pick seen or not, a mood or two from the genre tiles and how long you have,
 * and the posters rearrange themselves; Surprise me opens one at random.
 */
@Composable
fun ExploreScreen(onPast: () -> Unit) {
    val nav = LocalNav.current
    val diary = Store.diary()
    val headline = Store.settings.headline?.id
    val all = remember(Store.titles, diary, headline) { library(Store.titles.values, diary, headline) }
    val seen = ExplorePrefs.seen
    val picked = ExplorePrefs.genres
    val minutes = TIME_STOPS[ExplorePrefs.stop]
    // The tiles count what the seen switch leaves, so a mood never promises titles it can't show.
    val side = remember(all, seen) { explore(all, seen, emptySet(), null) }
    val moods = remember(side) {
        side.flatMap { f -> Genres.of(f.title).map { it to f.title } }.groupBy({ it.first }, { it.second })
            .map { (g, ts) -> Mood(g, ts.size, ts.firstOrNull { it.poster.isNotBlank() }) }
            .sortedByDescending { it.count }
    }
    val shown = remember(all, seen, picked, minutes, ExplorePrefs.query) { explore(all, seen, picked, minutes, ExplorePrefs.query) }

    Page("Explore", actions = { TabMenu(onPast) }) { pad ->
        val list = rememberLazyListState()
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            if (all.isEmpty()) {
                item("empty") {
                    Empty(
                        Icons.Rounded.Explore,
                        "Nothing to explore yet",
                        "Everything you save or log lands here, to browse by mood and by how long you have.",
                        "Add past watches",
                        onPast,
                    )
                }
                return@LazyColumn
            }
            item("search") {
                SearchField(ExplorePrefs.query, { ExplorePrefs.query = it }, "Search all ${all.size} titles", Modifier.padding(top = 4.dp, bottom = 12.dp))
            }
            item("seen") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Seen.entries.forEachIndexed { i, s ->
                        SegmentedButton(
                            selected = seen == s,
                            onClick = { ExplorePrefs.seen = s },
                            shape = SegmentedButtonDefaults.itemShape(i, Seen.entries.size),
                        ) { Text(s.label) }
                    }
                }
            }
            if (moods.isNotEmpty()) {
                item("moods-head") {
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 20.dp, bottom = 8.dp).height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Mood", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        AnimatedVisibility(picked.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                            TextButton(onClick = { ExplorePrefs.genres = emptySet() }) { Text("Clear") }
                        }
                    }
                }
                item("moods") {
                    LazyRow(
                        Modifier.bleed(16.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(moods, key = { it.genre }) { m ->
                            MoodTile(m, selected = m.genre in picked, dimmed = picked.isNotEmpty() && m.genre !in picked, modifier = Modifier.animateItem()) {
                                ExplorePrefs.genres = if (m.genre in picked) picked - m.genre else picked + m.genre
                            }
                        }
                    }
                }
            }
            item("time") {
                Column(Modifier.padding(top = 20.dp)) {
                    Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Time you have", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        Text(
                            minutes?.let { "Up to ${hours(it)}" } ?: "Any length",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Slider(
                        value = ExplorePrefs.stop.toFloat(),
                        onValueChange = { ExplorePrefs.stop = it.roundToInt().coerceIn(0, TIME_STOPS.lastIndex) },
                        valueRange = 0f..TIME_STOPS.lastIndex.toFloat(),
                        steps = TIME_STOPS.size - 2,
                    )
                }
            }
            item("count") {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when (shown.size) { 0 -> "Nothing fits"; 1 -> "1 title"; else -> "${shown.size} titles" },
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(onClick = { nav.open(Route.TitlePage(shown.random(Random).title.id)) }, enabled = shown.isNotEmpty()) {
                        Icon(Icons.Rounded.Casino, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Surprise me")
                    }
                }
            }
            // Three across; rows slide into place as the choices change, so the stage visibly rearranges.
            shown.chunked(3).forEach { row ->
                item(key = "r:" + row.first().title.id) {
                    Row(Modifier.animateItem().fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { f -> FoundCell(f, Modifier.weight(1f)) { nav.open(Route.TitlePage(f.title.id)) } }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** A genre tile: its count, backed by one of its posters. */
internal data class Mood(val genre: String, val count: Int, val cover: Title?)

@Composable
private fun MoodTile(m: Mood, selected: Boolean, dimmed: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val grow by animateFloatAsState(if (selected) 1f else if (dimmed) 0.94f else 0.97f, spring(dampingRatio = 0.55f, stiffness = 500f), label = "mood")
    val fade by animateFloatAsState(if (dimmed) 0.55f else 1f, label = "dim")
    val ring by animateDpAsState(if (selected) 3.dp else 0.dp, label = "ring")
    val ringColor by animateColorAsState(if (selected) scheme.primary else Color.Transparent, label = "ringColor")
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier
            .width(112.dp)
            .height(148.dp)
            .scale(grow)
            .graphicsLayer { alpha = fade }
            .clip(shape)
            .background(scheme.surfaceContainerHigh)
            .border(ring, ringColor, shape)
            .clickable(onClick = onClick),
    ) {
        if (m.cover != null) Poster(m.cover, 112.dp, corner = 0.dp, showName = false)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.4f to Color.Black.copy(alpha = 0.15f), 1f to Color.Black.copy(alpha = 0.85f))))
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Text(m.genre, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${m.count}", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
        }
        AnimatedVisibility(selected, Modifier.align(Alignment.TopEnd).padding(8.dp), enter = scaleIn(spring(dampingRatio = 0.5f)) + fadeIn(), exit = scaleOut() + fadeOut()) {
            Box(Modifier.size(24.dp).clip(CircleShape).background(scheme.primary), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, "Picked", tint = scheme.onPrimary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** A poster in the results: seen ones wear their score. */
@Composable
private fun FoundCell(f: Found, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        CellPoster(f.title, badge = f.score?.let { s -> { Badge(Scores.text(s)) } })
        Text(f.title.name, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        YearLine(f.title, extra = Fmt.runtime(f.title.runtime).takeIf { f.title.kind == Kind.MOVIE })
    }
}

/** Reaches [by] past the list's side padding on both ends, so a row of tiles scrolls from edge to edge. */
private fun Modifier.bleed(by: androidx.compose.ui.unit.Dp) = layout { m, c ->
    val extra = (by * 2).roundToPx()
    val p = m.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra))
    layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
}
