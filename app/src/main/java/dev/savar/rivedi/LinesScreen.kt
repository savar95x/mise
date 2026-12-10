package dev.savar.rivedi

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.random.Random

/**
 * The Watchlist tab (0.38): Explore folded into it, as two modes over the same titles. List is the watchlist as it
 * was (search, sort, views, pinning); Tonight is what Explore was (stage, moods, filters, Surprise me). Nothing
 * from either was dropped. The mode is remembered.
 */
@Composable
fun WatchlistTab(onAdd: () -> Unit, onPast: () -> Unit) {
    val ctx = LocalContext.current
    remember { WatchlistPrefs.load(ctx) }
    val header: @Composable () -> Unit = { ModeSwitch(WatchlistPrefs.mode) { WatchlistPrefs.setMode(ctx, it) } }
    when (WatchlistPrefs.mode) {
        WatchMode.LIST -> WatchlistScreen(onAdd = onAdd, onPast = onPast, header = header)
        WatchMode.TONIGHT -> ExploreScreen(onPast = onPast, header = header)
    }
}

/** Two soft pills, the chosen one filled: the list itself, or Tonight for choosing. */
@Composable
private fun ModeSwitch(mode: WatchMode, onMode: (WatchMode) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WatchMode.entries.forEach { m ->
            val on = m == mode
            Surface(
                onClick = { onMode(m) },
                shape = CircleShape,
                color = if (on) scheme.secondaryContainer else scheme.surfaceContainer,
                contentColor = if (on) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).height(42.dp),
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (m == WatchMode.LIST) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.Theaters, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(m.label, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** The lines tab's search, kept while the app is open. */
object LinesPrefs {
    var query by mutableStateOf("")
}

/**
 * Lines (0.38): a commonplace book of the lines you kept, across every film. One in the spotlight at the top
 * (shuffle for another), then all of them, newest first. Tap one for its film; hold for edit and delete.
 */
@Composable
fun LinesScreen(onPast: () -> Unit) {
    val nav = LocalNav.current
    val all = remember(Store.titles) { Store.lines() }
    val q = Query(LinesPrefs.query)
    val shown = remember(all, LinesPrefs.query) {
        if (q.blank) all else all.filter { (t, l) -> q.hits(haystack(listOf(l.text, l.who, l.note, t.name))) }
    }
    var pick by remember(all.size) { mutableStateOf(if (all.isEmpty()) 0 else Random.nextInt(all.size)) }
    var editing by remember { mutableStateOf<Pair<Title, Line>?>(null) }
    editing?.let { (t, l) -> LineDialog(t, l, onDismiss = { editing = null }) { Store.saveLine(t.id, it); editing = null } }
    val fab = rememberFabState()
    Box(Modifier.fillMaxSize().nestedScroll(fab.connection)) {
        Page("Lines", actions = { TabMenu(onPast) }) { pad ->
            LazyColumn(
                Modifier.fillMaxSize().padding(pad),
                state = rememberLazyListState(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp),
            ) {
                if (all.isEmpty()) {
                    item("empty") {
                        Empty(
                            Icons.Rounded.FormatQuote,
                            "No lines yet",
                            "Keep the lines that stayed with you. Pick a film, or open one and choose Add a line from its menu.",
                            "Add a line",
                            { nav.open(Route.PickForLine) },
                        )
                    }
                    return@LazyColumn
                }
                item("search") {
                    SearchField(
                        LinesPrefs.query, { LinesPrefs.query = it },
                        "Search ${all.size} " + if (all.size == 1) "line" else "lines",
                        Modifier.padding(top = 4.dp, bottom = 12.dp),
                    )
                }
                if (q.blank) {
                    val (t, l) = all[pick.coerceIn(0, all.lastIndex)]
                    item("spotlight") {
                        Spotlight(t, l, canShuffle = all.size > 1, onShuffle = {
                            var next = pick
                            while (next == pick) next = Random.nextInt(all.size)
                            pick = next
                        }) { nav.open(Route.TitlePage(t.id)) }
                    }
                    item("all") {
                        Text(
                            "All lines",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp),
                        )
                    }
                } else {
                    item("result") { ResultLine(shown.size, all.size, if (all.size == 1) "line" else "lines") }
                }
                shown.forEachIndexed { i, (t, l) ->
                    item(key = l.id) {
                        Box(Modifier.padding(bottom = if (i == shown.lastIndex) 0.dp else ListGap)) {
                            LineRow(
                                t, l, shape = groupShape(i, shown.size),
                                onOpen = { nav.open(Route.TitlePage(t.id)) },
                                onEdit = { editing = t to l },
                                onDelete = { Store.deleteLine(t.id, l.id) },
                            )
                        }
                    }
                }
            }
        }
        FoldingFab(
            expanded = fab.expanded,
            icon = Icons.Rounded.FormatQuote,
            text = "Add a line",
            onClick = { nav.open(Route.PickForLine) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

/** Quotes read in a serif: it sets them apart from the app's own words. */
private val QuoteFont = FontFamily.Serif

@Composable
private fun Spotlight(t: Title, l: Line, canShuffle: Boolean, onShuffle: () -> Unit, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, color = scheme.secondaryContainer, contentColor = scheme.onSecondaryContainer, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.FormatQuote, null, Modifier.size(32.dp), tint = scheme.primary)
                Spacer(Modifier.weight(1f))
                if (canShuffle) IconButton(onClick = onShuffle) { Icon(Icons.Rounded.Shuffle, "Another line") }
            }
            Text(
                l.text,
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = QuoteFont,
                fontStyle = FontStyle.Italic,
                modifier = Modifier.padding(end = 12.dp, top = 4.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(attribution(t, l), style = MaterialTheme.typography.labelLarge, color = scheme.onSecondaryContainer.copy(alpha = 0.75f))
        }
    }
}

/** "— Cooper · Interstellar (2014)", or just the film. */
private fun attribution(t: Title, l: Line): String =
    listOfNotNull(l.who.ifBlank { null }?.let { "— $it" }, t.name + (t.year?.let { " ($it)" } ?: "")).joinToString(" · ")

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LineRow(t: Title, l: Line, shape: androidx.compose.ui.graphics.Shape, onOpen: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = shape, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.combinedClickable(onClick = onOpen, onLongClick = { menu = true }).padding(horizontal = 20.dp, vertical = 16.dp)) {
                Text("“" + l.text + "”", style = MaterialTheme.typography.bodyLarge, fontFamily = QuoteFont)
                Spacer(Modifier.height(8.dp))
                Text(
                    attribution(t, l) + if (l.note.isNotBlank()) " · " + l.note else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Edit") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; onEdit() })
            DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menu = false; onDelete() })
        }
    }
}

/** Add or edit a line: the words, then who said it and where, both optional. */
@Composable
fun LineDialog(t: Title, line: Line?, onDismiss: () -> Unit, onSave: (Line) -> Unit) {
    var text by remember { mutableStateOf(line?.text.orEmpty()) }
    var who by remember { mutableStateOf(line?.who.orEmpty()) }
    var note by remember { mutableStateOf(line?.note.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (line == null) "A line from ${t.name}" else "Edit line") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    text, { text = it }, label = { Text("The line") }, minLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    who, { who = it.take(60) }, label = { Text("Who said it") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    note, { note = it.take(80) }, label = { Text("Where (optional)") }, placeholder = { Text("The docking scene") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val clean = text.trim().removeSurrounding("\"").removeSurrounding("“", "”").trim()
                    onSave((line ?: Line(text = clean)).copy(text = clean, who = who.trim(), note = note.trim()))
                },
                enabled = text.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Which film is the line from? Everything you've logged (most recent first), then your watchlist, with a search.
 * Picking one asks for the line; saving comes back here to Lines.
 */
@Composable
fun PickForLinePage() {
    val nav = LocalNav.current
    var query by remember { mutableStateOf("") }
    val titles = remember(Store.titles) {
        val logged = Store.diary().mapNotNull { Store.title(it.titleId) }.distinctBy { it.id }
        logged + Store.watchlist().filter { w -> logged.none { it.id == w.id } }
    }
    val shown = remember(titles, query) { Query(query).let { q -> if (q.blank) titles else titles.filter { q.hits(haystack(titleText(it))) } } }
    var chosen by remember { mutableStateOf<Title?>(null) }
    chosen?.let { t -> LineDialog(t, null, onDismiss = { chosen = null }) { Store.saveLine(t.id, it); chosen = null; nav.back() } }
    Page("Which film?", onBack = { nav.back() }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item("search") { SearchField(query, { query = it }, "Search your titles", Modifier.padding(top = 4.dp, bottom = 12.dp)) }
            shown.forEachIndexed { i, t ->
                item(key = t.id) {
                    Box(Modifier.padding(bottom = if (i == shown.lastIndex) 0.dp else ListGap)) {
                        Pill(onClick = { chosen = t }, shape = groupShape(i, shown.size)) {
                            Poster(t, 40.dp, corner = 6.dp, showName = false)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(t.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                YearLine(t)
                            }
                        }
                    }
                }
            }
        }
    }
}
