@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.mise

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TitleScreen(id: String) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val t = Store.title(id)
    if (t == null) {
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    val watches = Store.watchesOf(id)
    var story by remember { mutableStateOf<Watch?>(null) }
    var deleteWatch by remember { mutableStateOf<Watch?>(null) }
    var deleteTitle by remember { mutableStateOf(false) }
    var noteDialog by remember { mutableStateOf(false) }

    // Scores and trailer: from the phone's cache straight away, refreshed from Wikidata when missing or a month old.
    var extras by remember(t.qid) { mutableStateOf(if (t.qid.isBlank()) null else Extras.cached(ctx, t.qid)) }
    LaunchedEffect(t.qid) {
        if (t.qid.isBlank() || !Extras.stale(extras)) return@LaunchedEffect
        runCatching { Extras.fetch(ctx, t) }.onSuccess { extras = it }
    }
    // Titles saved before 0.4.1 kept only three sentences of the lead, often without a set-up line: fetch the
    // whole lead once so a premise can be found.
    LaunchedEffect(t.id) {
        if (t.qid.isBlank() || Wiki.premise(t.overview).isNotBlank() || !refreshedThisRun.add(t.id)) return@LaunchedEffect
        withContext(Dispatchers.IO) { runCatching { Wiki.refresh(t) }.getOrNull() }?.let { Store.putTitle(it) }
    }
    val ex = extras

    LazyColumn(Modifier.fillMaxSize()) {
        item { Hero(t, ex, onDelete = { deleteTitle = true }) }

        // Actions, overview, note.
        item {
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // Stacked so the labels never wrap, even with large text.
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { nav.open(Route.Log(t.id)) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (watches.isEmpty()) "Log a watch" else "Log again", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                Store.setWatchlist(t.id, !t.onWatchlist)
                                nav.toast(if (t.onWatchlist) "Removed from watchlist" else "Added to watchlist")
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Icon(if (t.onWatchlist) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (t.onWatchlist) "On watchlist" else "Watchlist", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (ex != null && ex.trailer.isNotBlank()) {
                            FilledTonalButton(
                                onClick = { openUrl(ctx, "https://www.youtube.com/watch?v=${ex.trailer}") },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Trailer", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                // One sentence of set-up, never the plot: watch it the way the director meant.
                val premise = remember(t.overview) { Wiki.premise(t.overview) }
                if (premise.isNotBlank()) {
                    Text(premise, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (t.onWatchlist || t.note.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable { noteDialog = true },
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.AutoMirrored.Rounded.StickyNote2, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(16.dp))
                            Text(
                                t.note.ifBlank { "Why is it on your list? Who said to watch it?" },
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (t.note.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }

        // Your watches. Shows: grouped by what they cover ("Season 2", "Whole show"), anything in progress first.
        if (watches.isNotEmpty()) {
            item { SectionTitle(if (watches.size == 1) "Your watch" else "Your watches · ${watches.size}") }
            val groups: List<Pair<String?, List<Watch>>> = if (t.kind == Kind.TV) {
                (watches.filter { it.watching } + watches.filter { !it.watching })
                    .groupBy { Fmt.scope(it, withEpisodes = false).ifBlank { "Other" } }.toList()
            } else {
                listOf(null to watches)
            }
            groups.forEach { (label, list) ->
                if (label != null && groups.size > 1) {
                    item(key = "h:$label") {
                        Text(
                            label,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 2.dp),
                        )
                    }
                }
                items(list, key = { it.id }) { w ->
                    WatchCard(
                        t, w,
                        onEdit = { nav.open(Route.Log(t.id, w.id)) },
                        onFinish = { nav.open(Route.Log(t.id, w.id, finish = true)) },
                        onStory = { story = w },
                        onDelete = { deleteWatch = w },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }
        }

        item { Spacer(Modifier.height(32.dp)) }
        item { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
    }

    story?.let { w -> StorySheet(t, w) { story = null } }
    if (noteDialog) {
        var text by remember { mutableStateOf(t.note) }
        AlertDialog(
            onDismissRequest = { noteDialog = false },
            title = { Text("Note") },
            text = {
                OutlinedTextField(
                    text, { text = it },
                    placeholder = { Text("Rohan said the ending is insane") },
                    minLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = { TextButton(onClick = { Store.setNote(t.id, text.trim()); noteDialog = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { noteDialog = false }) { Text("Cancel") } },
        )
    }
    deleteWatch?.let { w ->
        AlertDialog(
            onDismissRequest = { deleteWatch = null },
            title = { Text("Delete this watch?") },
            text = { Text("Your thoughts from " + (if (w.dated) Fmt.longDay(w.date) else "this watch") + if (w.memos.isNotEmpty()) " and its voice memos will be gone." else " will be gone.") },
            confirmButton = { TextButton(onClick = { Store.deleteWatch(w.id); deleteWatch = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleteWatch = null }) { Text("Cancel") } },
        )
    }
    if (deleteTitle) {
        AlertDialog(
            onDismissRequest = { deleteTitle = false },
            title = { Text("Remove ${t.name}?") },
            text = { Text(if (watches.isEmpty()) "It comes off your watchlist." else "Every watch of it, with its thoughts and voice memos, will be deleted.") },
            confirmButton = { TextButton(onClick = { deleteTitle = false; Store.deleteTitle(t.id); nav.back() }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { deleteTitle = false }) { Text("Cancel") } },
        )
    }
}

private val refreshedThisRun = mutableSetOf<String>()

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 32.dp, end = 24.dp, top = 28.dp, bottom = 8.dp),
    )
}

/** Poster, title and facts over a blurred wash of the poster, with the top bar on it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hero(t: Title, ex: TitleExtras?, onDelete: () -> Unit) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    val surface = MaterialTheme.colorScheme.surface
    Box(Modifier.fillMaxWidth()) {
        PosterGlow(t, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to surface.copy(alpha = 0.3f), 0.45f to surface.copy(alpha = 0.15f), 1f to surface)))
        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledIconButton(
                    onClick = { nav.back() },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = surface.copy(alpha = 0.7f), contentColor = MaterialTheme.colorScheme.onSurface),
                ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                Spacer(Modifier.weight(1f))
                Box {
                    FilledIconButton(
                        onClick = { menu = true },
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = surface.copy(alpha = 0.7f), contentColor = MaterialTheme.colorScheme.onSurface),
                    ) { Icon(Icons.Rounded.MoreVert, "More") }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        if (t.qid.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("Refresh details") },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                                onClick = {
                                    menu = false
                                    scope.launch {
                                        val r = withContext(Dispatchers.IO) { runCatching { Wiki.refresh(t) } }
                                        r.onSuccess { n -> if (n != null) { Store.putTitle(n); nav.toast("Details updated") } }
                                            .onFailure { nav.toast(describeLookup(it)) }
                                    }
                                },
                            )
                        }
                        if (t.wiki.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("Open on Wikipedia") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                                onClick = { menu = false; openUrl(ctx, "https://en.wikipedia.org/wiki/" + Uri.encode(t.wiki.replace(' ', '_'))) },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Remove from Mise") },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                            onClick = { menu = false; onDelete() },
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp), verticalAlignment = Alignment.Bottom) {
                Surface(shape = RoundedCornerShape(14.dp), shadowElevation = 8.dp) { Poster(t, 128.dp, corner = 14.dp) }
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(t.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    val meta = Fmt.meta(t)
                    if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (t.genres.isNotEmpty()) {
                        Text(t.genres.take(3).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (ex != null && ex.scores.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                            ex.scores.forEach { ScorePill(it) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScorePill(s: Score) {
    Row(
        Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(s.source, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Text(s.value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatchCard(
    t: Title,
    w: Watch,
    onEdit: () -> Unit,
    onFinish: () -> Unit,
    onStory: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    Surface(color = scheme.surfaceContainer, shape = RoundedCornerShape(24.dp), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 16.dp).animateContentSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (w.watching) "Watching since " + (if (w.dated) Fmt.day(w.date) else Fmt.watched(w, long = false)) else Fmt.watched(w),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val sub = listOfNotNull(
                        Fmt.scope(w).takeIf { t.kind == Kind.TV && it.isNotBlank() },
                        "Rewatch".takeIf { Store.isRewatch(w) },
                    ).joinToString(" · ")
                    if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
                IconButton(onClick = onStory) { Icon(Icons.Rounded.Share, "Share to story") }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Edit") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; onEdit() })
                        DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            Column(Modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (w.watching) {
                    FilledTonalButton(onClick = onFinish, modifier = Modifier.padding(top = 4.dp)) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Finished it")
                    }
                }
                if (w.tier != null || w.scores.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        w.tier?.let { Pill(it.label, strong = true) }
                        Axis.entries.forEach { a -> w.scores[a]?.let { Pill("${a.label} ${Fmt.score(it)}") } }
                    }
                }
                if (w.mood.isNotBlank()) Labeled("State of mind", w.mood)
                if (w.thoughts.isNotBlank()) {
                    Column(Modifier.clickable { expanded = !expanded }) {
                        Text("Thoughts", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                        Text(
                            w.thoughts,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = if (expanded) Int.MAX_VALUE else 6,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (w.memos.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { w.memos.forEach { MemoRow(it) } }
                }
                if (w.setup.isNotEmpty()) {
                    Text(
                        w.setup.sortedBy { it.ordinal }.joinToString(" · ") { it.label },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (w.line.isNotBlank()) Labeled("On the story", "“${w.line}”")
                if (!w.watching && w.tier == null && w.scores.isEmpty() && w.mood.isBlank() && w.thoughts.isBlank() && w.memos.isEmpty()) {
                    TextButton(onClick = onEdit, contentPadding = PaddingValues(0.dp)) { Text("Add your thoughts") }
                }
            }
        }
    }
}

@Composable
private fun Labeled(label: String, text: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun Pill(text: String, strong: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.clip(CircleShape).background(if (strong) scheme.primaryContainer else scheme.surfaceContainerHighest)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (strong) scheme.onPrimaryContainer else scheme.onSurface)
    }
}

/** Play / pause a memo, with a wavy progress line while it plays. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MemoRow(m: Memo, onDelete: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    val ctx = LocalContext.current
    val exists = remember(m.file) { Store.memoFile(ctx, m).exists() }
    val playing = Player.playing == m.file
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { Player.toggle(ctx, m) }, enabled = exists) {
            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play")
        }
        Column(Modifier.weight(1f)) {
            if (playing) {
                LinearWavyProgressIndicator(progress = { Player.progress }, modifier = Modifier.fillMaxWidth().padding(end = 12.dp))
            } else {
                Text(
                    if (exists) "Voice memo · ${Fmt.duration(m.durationMs)}" else "Voice memo · on another phone",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (exists) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
        if (onDelete != null) IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, "Delete memo") }
    }
}
