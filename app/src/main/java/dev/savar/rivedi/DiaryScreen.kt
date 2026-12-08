@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.rounded.Edit
import java.time.LocalDate

/** Diary order: by when you watched (months), or by your verdict and headline score (a ranking). */
enum class DiarySort { DATE, RATING }

@Composable
fun DiaryScreen(onLog: () -> Unit, onPast: () -> Unit) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("diary", android.content.Context.MODE_PRIVATE) }
    var sort by remember { mutableStateOf(DiarySort.entries.firstOrNull { it.name == prefs.getString("sort", null) } ?: DiarySort.DATE) }
    var year by rememberSaveable { mutableStateOf<Int?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    val diary = Store.diary()
    val watching = diary.filter { it.watching }
    val done = diary.filter { !it.watching }
    val years = remember(done) { done.filter { it.precision != Precision.UNKNOWN }.map { it.date.year }.distinct().sortedDescending() }
    val headline = Store.settings.headline
    val groups = remember(done, sort, year, headline) {
        if (sort == DiarySort.DATE) groupDiary(done)
        else groupByRating(done.filter { year == null || (it.precision != Precision.UNKNOWN && it.date.year == year) }, headline?.id)
    }
    Box(Modifier.fillMaxSize()) {
        Page(
            "Diary",
            actions = {
                Box {
                    IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort") }
                    DropdownMenu(sortMenu, onDismissRequest = { sortMenu = false }) {
                        listOf(DiarySort.DATE to "By date watched", DiarySort.RATING to "By rating").forEach { (o, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                trailingIcon = { if (sort == o) Icon(Icons.Rounded.Check, null) },
                                onClick = {
                                    sort = o
                                    prefs.edit().putString("sort", o.name).apply()
                                    sortMenu = false
                                },
                            )
                        }
                    }
                }
                IconButton(onClick = onPast) { Icon(Icons.Rounded.History, "Add past watches") }
            },
        ) { pad ->
            LazyColumn(
                Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item { UpdateCard() }
                if (diary.isEmpty()) {
                    item {
                        Empty(
                            Icons.Rounded.AutoStories,
                            "Your diary is empty",
                            "Log what you watch, talk through what you thought, and keep it for later.",
                            "Log a watch",
                            onLog,
                            secondary = "Add films you've already seen",
                            onSecondary = onPast,
                        )
                    }
                } else if (sort == DiarySort.RATING) {
                    // A ranking: one year at a time, or everything.
                    item(key = "years") {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip(year == null, { year = null }) { Text("All time") }
                            years.forEach { y -> Chip(year == y, { year = if (year == y) null else y }) { Text(y.toString()) } }
                        }
                    }
                    items(groups, key = { "r:" + it.first }) { (label, list) ->
                        Group(label) {
                            list.forEach { w ->
                                val t = Store.title(w.titleId) ?: return@forEach
                                item { DiaryRow(t, w, showTier = false) { nav.open(Route.TitlePage(t.id)) } }
                            }
                        }
                    }
                } else {
                    item { YearCard() }
                    if (watching.isNotEmpty()) {
                        item(key = "watching") {
                            Group("Watching") {
                                watching.forEach { w ->
                                    val t = Store.title(w.titleId) ?: return@forEach
                                    item { DiaryRow(t, w) { nav.open(Route.TitlePage(t.id)) } }
                                }
                            }
                        }
                    }
                    items(groups, key = { it.first }) { (label, list) ->
                        Group(label) {
                            list.forEach { w ->
                                val t = Store.title(w.titleId) ?: return@forEach
                                item { DiaryRow(t, w) { nav.open(Route.TitlePage(t.id)) } }
                            }
                        }
                    }
                }
            }
        }
        if (diary.isNotEmpty()) {
            ExtendedFloatingActionButton(
                onClick = onLog,
                icon = { Icon(Icons.Rounded.Edit, null) },
                text = { Text("Log") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }
}

/**
 * The diary as a ranking: grouped by verdict (All-time first), then by headline score, highest first, then most
 * recent. Watches without a verdict come last.
 */
internal fun groupByRating(list: List<Watch>, headline: String?): List<Pair<String, List<Watch>>> {
    fun score(w: Watch) = headline?.let { w.scores[it] } ?: -1f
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
    val rewatch = Store.isRewatch(w)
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
            val score = Store.settings.headlineOf(w)?.let(Scores::text)
            val verdict = listOfNotNull(
                w.tier?.label?.takeIf { showTier },
                score?.let { if (showTier && w.tier != null) it else "${Store.settings.headline?.label} $it" },
            ).joinToString(" · ")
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
