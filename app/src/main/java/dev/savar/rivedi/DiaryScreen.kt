@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ViewHeadline
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.unit.sp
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
enum class DiarySort(val label: String) { DATE("Date watched"), RATING("Rating") }

/** Diary layouts: rows with posters, a dense list like a paper diary, or a wall of posters. */
enum class DiaryView(val label: String) { LIST("List"), COMPACT("Compact"), POSTERS("Posters") }

@Composable
fun DiaryScreen(onLog: () -> Unit, onPast: () -> Unit) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("diary", android.content.Context.MODE_PRIVATE) }
    var sort by remember { mutableStateOf(DiarySort.entries.firstOrNull { it.name == prefs.getString("sort", null) } ?: DiarySort.DATE) }
    var view by remember { mutableStateOf(DiaryView.entries.firstOrNull { it.name == prefs.getString("view", null) } ?: DiaryView.LIST) }
    var year by rememberSaveable { mutableStateOf<Int?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    val diary = Store.diary()
    val watching = diary.filter { it.watching }
    val done = diary.filter { !it.watching }
    val years = remember(done) { done.filter { it.precision != Precision.UNKNOWN }.map { it.date.year }.distinct().sortedDescending() }
    val headline = Store.settings.headline
    // Date order leads with your latest watch, larger; the months below carry on without it.
    val latest = done.firstOrNull()?.takeIf { sort == DiarySort.DATE && view == DiaryView.LIST }
    val groups = remember(done, sort, year, headline, latest) {
        if (sort == DiarySort.DATE) groupDiary(if (latest != null) done - latest else done)
        else groupByRating(done.filter { year == null || (it.precision != Precision.UNKNOWN && it.date.year == year) }, headline?.id)
    }
    Box(Modifier.fillMaxSize()) {
        Page(
            "Diary",
            actions = {
                IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort and view") }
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
                    items(groups, key = { "r:" + it.first }) { (label, list) -> DiaryGroup(label, list, view, showTier = false) }
                } else {
                    item(key = "year") { YearLine() }
                    latest?.let { w -> Store.title(w.titleId)?.let { t -> item(key = "latest") { LatestCard(t, w) { nav.open(Route.TitlePage(t.id)) } } } }
                    if (watching.isNotEmpty()) item(key = "watching") { DiaryGroup("Watching", watching, view) }
                    items(groups, key = { it.first }) { (label, list) -> DiaryGroup(label, list, view) }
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
    if (sortMenu) {
        DiaryOptions(sort, view, onDismiss = { sortMenu = false }) { so, v ->
            sort = so
            view = v
            prefs.edit().putString("sort", so.name).putString("view", v.name).apply()
        }
    }
}

/**
 * Your latest watch, given room: a bigger poster, when, the verdict and score, and where and with whom. Same
 * tonal card as the rows below, so it leads without shouting.
 */
@Composable
private fun LatestCard(t: Title, w: Watch, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onClick, color = scheme.surfaceContainer, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Poster(t, 84.dp, corner = 12.dp, showName = false)
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    listOfNotNull("Last watched", Fmt.day(w.date).takeIf { w.dated }).joinToString(" · ").uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.2.sp,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Text(t.name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val verdict = verdictLine(w, showTier = true)
                if (verdict.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(verdict, style = MaterialTheme.typography.titleSmall, color = scheme.primary)
                }
                val how = Story.howLine(listOf("screen", "company").mapNotNull { d -> w.context[d]?.let { d to it } })
                if (how.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(how, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
            }
            if (w.memos.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.Mic, "Voice memo", tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** One heading's worth of the diary, in the chosen layout. */
@Composable
private fun DiaryGroup(label: String, list: List<Watch>, view: DiaryView, showTier: Boolean = true) {
    val nav = LocalNav.current
    val rows = list.mapNotNull { w -> Store.title(w.titleId)?.let { it to w } }
    when (view) {
        DiaryView.LIST -> Group(label) { rows.forEach { (t, w) -> item { DiaryRow(t, w, showTier) { nav.open(Route.TitlePage(t.id)) } } } }
        DiaryView.COMPACT -> Group(label) { rows.forEach { (t, w) -> item { CompactRow(t, w, showTier) { nav.open(Route.TitlePage(t.id)) } } } }
        DiaryView.POSTERS -> Column {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                rows.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { (t, w) -> PosterCell(t, w, showTier, Modifier.weight(1f)) { nav.open(Route.TitlePage(t.id)) } }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** "Good · 7", or "Engagement 7" where the heading already gives the verdict. */
@Composable
private fun verdictLine(w: Watch, showTier: Boolean): String {
    val score = Store.settings.headlineOf(w)?.let(Scores::text)
    return listOfNotNull(
        w.tier?.label?.takeIf { showTier },
        score?.let { if (showTier && w.tier != null) it else "${Store.settings.headline?.label} $it" },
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
            t.name + if (Store.isRewatch(w)) " ↺" else "",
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

/** View as a segmented row, order as radio rows: the same sheet as the watchlist's. */
@Composable
private fun DiaryOptions(sort: DiarySort, view: DiaryView, onDismiss: () -> Unit, onChange: (DiarySort, DiaryView) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("View", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                DiaryView.entries.forEachIndexed { i, v ->
                    SegmentedButton(
                        selected = view == v,
                        onClick = { onChange(sort, v) },
                        shape = SegmentedButtonDefaults.itemShape(i, DiaryView.entries.size),
                        icon = {
                            Icon(
                                when (v) {
                                    DiaryView.LIST -> Icons.AutoMirrored.Rounded.ViewList
                                    DiaryView.COMPACT -> Icons.Rounded.ViewHeadline
                                    DiaryView.POSTERS -> Icons.Rounded.Apps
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
            DiarySort.entries.forEach { o ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .selectable(selected = sort == o, role = Role.RadioButton) { onChange(o, view) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = sort == o, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Text(o.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 10.dp))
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

/**
 * This year in one quiet line under the title ("6 films · 1 all-time in 2026"): the entries are the point, so the
 * count stays small, and parts that are zero are left out. The stats screen will hang off this later.
 */
@Composable
private fun YearLine() {
    val year = LocalDate.now().year
    val films = Store.countThisYear(Kind.MOVIE, year)
    val shows = Store.countThisYear(Kind.TV, year)
    val allTime = Store.diary().count { it.precision != Precision.UNKNOWN && it.date.year == year && it.tier == Tier.ALL_TIME }
    val parts = listOfNotNull(
        "$films ${if (films == 1) "film" else "films"}".takeIf { films > 0 },
        "$shows ${if (shows == 1) "show" else "shows"}".takeIf { shows > 0 },
        "$allTime all-time".takeIf { allTime > 0 },
    )
    if (parts.isEmpty()) return
    Text(
        parts.joinToString(" · ") + " in $year",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp),
    )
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
