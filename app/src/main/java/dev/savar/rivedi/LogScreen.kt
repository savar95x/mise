@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.border
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.UUID

/**
 * Log (or edit) one watch. The heart of it is "Talk about it": one tap records a voice memo and, on Android 13+,
 * writes what you say into Thoughts as you speak. Everything else is optional.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LogScreen(titleId: String, watchId: String?, finish: Boolean = false, previewRecording: Boolean = false) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val t = Store.title(titleId)
    if (t == null) {
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    val existing = remember { watchId?.let { Store.watch(it) } }
    var draft by remember {
        mutableStateOf(
            existing?.let { if (finish) it.copy(watching = false, day = LocalDate.now().toEpochDay(), precision = Precision.DAY) else it }
                ?: Watch(titleId = titleId),
        )
    }
    // Lines you kept with this watch (0.40: a field of the log, not a tab). Saved onto the title, tied to this watch.
    val linesBefore = remember { t.lines.filter { it.watchId.isNotBlank() && it.watchId == draft.id } }
    val lines = remember { mutableStateListOf<Line>().apply { addAll(linesBefore); if (isEmpty()) add(Line(text = "", watchId = draft.id)) } }
    val recordedHere = remember { mutableStateListOf<Memo>() }
    val removed = remember { mutableStateListOf<Memo>() }
    var datePicker by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val settings = Store.settings
    var savePreset by remember { mutableStateOf(false) }
    var addOption by remember { mutableStateOf<Dimension?>(null) }
    // "From memory" follows the date (a year, or more than two weeks ago) until you flip it yourself.
    var backfillSet by remember { mutableStateOf(existing != null) }
    val dirty = draft != (existing ?: Watch(id = draft.id, titleId = titleId, day = draft.day, createdAt = draft.createdAt, updatedAt = draft.updatedAt)) ||
        recordedHere.isNotEmpty() || removed.isNotEmpty() ||
        lines.filter { it.text.isNotBlank() } != linesBefore

    // ---------- voice ----------
    val recorder = remember { Recorder() }
    var transcriber by remember { mutableStateOf<Transcriber?>(null) }
    var partial by remember { mutableStateOf(if (previewRecording) "and the organ in the docking scene" else "") }
    var voiceNote by remember { mutableStateOf<String?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var transcribing by remember { mutableStateOf<String?>(null) } // memo file being transcribed
    val recording = recorder.recording || previewRecording

    /** A line said aloud ("quote, …") lands in the first empty line field, or a new one. */
    fun addSpokenLine(text: String) {
        val tx = text.trim().trim('"', '“', '”').trim().replaceFirstChar { it.uppercase() }
        if (tx.isEmpty()) return
        val i = lines.indexOfFirst { it.text.isBlank() }
        if (i >= 0) lines[i] = lines[i].copy(text = tx) else lines += Line(text = tx, watchId = draft.id)
    }

    fun appendThought(seg: String) {
        // Saying "quote" first keeps the rest as a line instead of a thought ("quote, do not go gentle…").
        SPOKEN_LINE.find(seg)?.let { m -> addSpokenLine(m.groupValues[1].replace(END_QUOTE, "")); return }
        val s = seg.trim().replaceFirstChar { it.uppercase() }
        if (s.isEmpty()) return
        val cur = draft.thoughts.trimEnd()
        val joined = when {
            cur.isEmpty() -> s
            cur.endsWith('.') || cur.endsWith('!') || cur.endsWith('?') -> "$cur $s"
            else -> "$cur. $s"
        }
        draft = draft.copy(thoughts = joined)
    }

    fun newTranscriber(onDone: () -> Unit = {}): Transcriber = Transcriber(
        ctx, Store.settings.speechLang,
        onPartial = { partial = it },
        onSegment = { appendThought(it) },
        onDone = { err ->
            if (err != null) voiceNote = err
            transcriber = null
            onDone()
        },
    )

    fun startRecording() {
        Player.stop()
        voiceNote = null
        val f = File(Store.memoDir(ctx), UUID.randomUUID().toString() + "." + Recorder.extension)
        val tr = if (Transcriber.supported(ctx)) newTranscriber() else null
        val live = tr?.start() == true
        transcriber = if (live) tr else null
        if (!live) voiceNote = "Live transcript isn't available on this phone. Your memo is still saved."
        if (!recorder.start(f) { b, n -> tr?.feed(b, n) }) {
            tr?.destroy()
            transcriber = null
            voiceNote = "Couldn't open the microphone"
            return
        }
        file = f
    }

    fun stopRecording() {
        val f = file ?: return
        file = null
        scope.launch {
            val ms = withContext(Dispatchers.IO) { recorder.stop() }
            transcriber?.finish()
            if (ms != null && ms >= 700) {
                val m = Memo(f.name, ms, System.currentTimeMillis())
                recordedHere += m
                draft = draft.copy(memos = draft.memos + m)
            } else {
                f.delete()
                if (ms == null) voiceNote = "Recording failed"
            }
        }
    }

    fun transcribe(m: Memo) {
        if (transcribing != null || recording) return
        val tr = newTranscriber { transcribing = null }
        if (!tr.start()) { voiceNote = "Transcription isn't available on this phone"; return }
        transcriber = tr
        transcribing = m.file
        scope.launch(Dispatchers.IO) {
            runCatching { Pcm.decode(Store.memoFile(ctx, m)) { b, n -> tr.feedWaiting(b, n) } }
            tr.finish()
        }
    }

    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startRecording() else voiceNote = "Rivedi needs the microphone to record"
    }

    DisposableEffect(Unit) {
        onDispose {
            if (recorder.recording) {
                val f = file
                Thread { recorder.stop(); if (f != null && f.name !in draft.memos.map { it.file }) f.delete() }.start()
            }
            transcriber?.destroy()
            Player.stop()
        }
    }

    fun close(save: Boolean) {
        if (recorder.recording) stopRecording()
        if (save) {
            removed.forEach { Store.memoFile(ctx, it).delete() }
            Drive.forget(removed.map { it.file })
            Store.saveWatch(draft)
            val kept = lines.filter { it.text.isNotBlank() }.map { it.copy(text = it.text.trim(), who = it.who.trim(), watchId = draft.id) }
            linesBefore.filter { b -> kept.none { it.id == b.id } }.forEach { Store.deleteLine(titleId, it.id) }
            kept.filter { it !in linesBefore }.forEach { Store.saveLine(titleId, it) }
            Drive.syncSoon(ctx)
            if (existing == null && !draft.watching) nav.storyFor = draft.id
            nav.afterSave(titleId)
            // No banner: the entry is right there on the page you land on (and a new log opens its story card).
        } else {
            recordedHere.forEach { Store.memoFile(ctx, it).delete() }
            nav.back()
        }
    }

    BackHandler { if (dirty) discard = true else close(false) }

    Page(
        if (existing == null) "Log" else "Edit",
        onBack = { if (dirty) discard = true else close(false) },
        actions = { TextButton(onClick = { close(true) }, enabled = !recording) { Text("Save") } },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // What and when.
            Group {
                item {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Poster(t, 44.dp, corner = 8.dp, showName = false)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(Fmt.meta(t, short = true), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                item { NavRow(Icons.Rounded.CalendarMonth, if (draft.watching) "Started" else "Watched", Fmt.watched(draft)) { datePicker = true } }
                if (!draft.watching) {
                    item {
                        // Kept apart in analysis: scores given from memory aren't the same as scores given that night.
                        SwitchRow("From memory", draft.backfill, icon = Icons.Rounded.History) { on ->
                            backfillSet = true
                            draft = draft.copy(backfill = on)
                        }
                    }
                }
                if (t.kind == Kind.TV) {
                    item {
                        Pad {
                            Text("Seasons", style = MaterialTheme.typography.bodyLarge)
                            Spacer(Modifier.height(8.dp))
                            // Wikidata's season count when known; otherwise one more than the highest picked, so
                            // there's always a next one to tap.
                            val count = maxOf(t.seasons ?: ((draft.seasons.maxOrNull() ?: 0) + 1), draft.seasons.maxOrNull() ?: 0, 1)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Chip(draft.whole, { draft = draft.copy(whole = !draft.whole, seasons = emptyList()) }) { Text("Whole show") }
                                (1..count).forEach { n ->
                                    Chip(n in draft.seasons, {
                                        val next = if (n in draft.seasons) draft.seasons - n else (draft.seasons + n).sorted()
                                        draft = draft.copy(seasons = next, whole = false)
                                    }) { Text("$n") }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(
                                draft.episodes, { draft = draft.copy(episodes = it) },
                                label = { Text("Episodes · optional") },
                                placeholder = { Text("Ep 1–4, the finale…") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    item {
                        SwitchRow(
                            "Still watching",
                            draft.watching,
                            icon = Icons.Rounded.PlayCircle,
                        ) { on ->
                            // Turning it off means you just finished: that's today.
                            draft = if (on) draft.copy(watching = true) else draft.copy(watching = false, day = LocalDate.now().toEpochDay(), precision = Precision.DAY)
                        }
                    }
                }
            }

            // Three layers (0.40). Quick: what, when, the score and your voice, about ten seconds. Optional: thoughts,
            // state of mind, a line. Advanced (Settings, off by default): the other scores and how you watched.

            // The score: the headline alone, unless Advanced is on (then the others, as chips you tap to rate).
            // Scores already given stay out whatever the setting, so nothing saved goes missing while editing.
            val axes = (settings.logAxes + settings.axes.filter { it.id in draft.scores }).distinctBy { it.id }
            if (axes.isNotEmpty()) {
                // Open from the start: whatever you've rated, the headline, and Engagement (asked while it's fresh).
                // Memorable waits for a few days later; coming back then (the card's link), it's open too.
                val later = existing != null && draft.dated && java.time.temporal.ChronoUnit.DAYS.between(draft.date, LocalDate.now()) >= 2
                var opened by remember {
                    mutableStateOf(
                        draft.scores.keys + axes.first().id + listOfNotNull(
                            axes.firstOrNull { it.id == "engagement" }?.id,
                            axes.firstOrNull { it.id == "memorable" && later }?.id,
                        ),
                    )
                }
                Section(if (axes.size == 1) "Score" else "Scores") {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        axes.filter { it.id in opened }.forEach { a ->
                            // Your other films on this same score, built once per score while the screen is open.
                            val ladder = remember(a.id) { Ladder.of(a.id, Store.watches, Store.titles, except = draft.id) }
                            SlideRating(a.label, draft.scores[a.id], ladder = ladder) { v ->
                                draft = draft.copy(scores = if (v == null) draft.scores - a.id else draft.scores + (a.id to v))
                            }
                        }
                        val more = axes.filter { it.id !in opened }
                        if (more.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                more.forEach { a ->
                                    AssistChip(onClick = { opened = opened + a.id }, label = { Text(a.label) }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) })
                                }
                            }
                        }
                    }
                }
            }

            // Talk about it.
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp).animateContentSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        when {
                            recorder.paused -> "Paused"
                            recording -> "Listening…"
                            else -> "Talk about it"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (recording) {
                        Text(Fmt.duration(recorder.elapsedMs), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(16.dp))
                    val pulse by animateFloatAsState(if (recording && !recorder.paused) 1f + recorder.level * 0.35f else 1f, label = "pulse")
                    // While recording, pause sits to the left of stop (0.37): gaps while you think no longer mean a
                    // stack of short memos. An empty slot on the right keeps stop centred.
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                        androidx.compose.animation.AnimatedVisibility(recording && !previewRecording, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                            FilledTonalIconButton(
                                onClick = { if (recorder.paused) recorder.resume() else recorder.pause() },
                                modifier = Modifier.size(56.dp),
                            ) {
                                Icon(
                                    if (recorder.paused) Icons.Rounded.Mic else Icons.Rounded.Pause,
                                    if (recorder.paused) "Resume" else "Pause",
                                    Modifier.size(26.dp),
                                )
                            }
                        }
                    }
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(104.dp)) {
                        if (recording && !recorder.paused) {
                            Box(Modifier.size(80.dp).scale(pulse * 1.18f).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)))
                        }
                        FilledIconButton(
                            onClick = {
                                when {
                                    recording -> stopRecording()
                                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> startRecording()
                                    else -> mic.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            enabled = transcribing == null,
                            modifier = Modifier.size(80.dp),
                            colors = if (recording) IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
                            else IconButtonDefaults.filledIconButtonColors(),
                        ) {
                            Icon(if (recording) Icons.Rounded.Stop else Icons.Rounded.Mic, if (recording) "Stop" else "Record", Modifier.size(36.dp))
                        }
                    }
                    Spacer(Modifier.size(56.dp))
                    }
                    if (partial.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Text(partial, style = MaterialTheme.typography.bodyLarge, fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    voiceNote?.let {
                        Spacer(Modifier.height(12.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (draft.memos.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            draft.memos.forEachIndexed { i, m ->
                                MemoRow(
                                    m,
                                    number = if (draft.memos.size > 1) i + 1 else null,
                                    onDelete = if (recording) null else ({
                                        Player.stop()
                                        draft = draft.copy(memos = draft.memos - m)
                                        if (recordedHere.remove(m)) Store.memoFile(ctx, m).delete() else removed += m
                                    }),
                                    trailing = {
                                        if (Transcriber.supported(ctx) && !recording) {
                                            if (transcribing == m.file) {
                                                LoadingIndicator(Modifier.size(40.dp))
                                            } else {
                                                IconButton(onClick = { transcribe(m) }, enabled = transcribing == null) {
                                                    Icon(Icons.Rounded.Subtitles, "Transcribe into Thoughts")
                                                }
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Optional: all of it can wait, or never come.
            Section("If you like") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        draft.thoughts, { draft = draft.copy(thoughts = it) },
                        label = { Text("Thoughts") },
                        placeholder = { Text("Speak above, or type") },
                        minLines = 4,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        draft.mood, { draft = draft.copy(mood = it) },
                        label = { Text("State of mind") },
                        placeholder = { Text("Wiped out after a long week, wanted something huge") },
                        minLines = 2,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // Lines you liked. Saying "quote" while you record fills one in too.
                    lines.forEachIndexed { i, l ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                l.text, { lines[i] = l.copy(text = it) },
                                label = { Text("A line you liked") },
                                placeholder = { Text("Type it, or say \"quote\" and the line") },
                                leadingIcon = { Icon(Icons.Rounded.FormatQuote, null) },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = QuoteFont),
                                minLines = 1,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (l.text.isNotBlank() || l.who.isNotBlank()) {
                                OutlinedTextField(
                                    l.who, { lines[i] = l.copy(who = it) },
                                    label = { Text("Who said it · optional") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    if (lines.none { it.text.isBlank() }) {
                        AssistChip(
                            onClick = { lines += Line(text = "", watchId = draft.id) },
                            label = { Text("Another line") },
                            leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) },
                        )
                    }
                    // The reasoning behind the number (0.37, the owner's ask): what earned it, what held it back.
                    OutlinedTextField(
                        draft.why, { draft = draft.copy(why = it) },
                        label = { Text("Why this score") },
                        placeholder = { Text("What earned it, what held it back") },
                        minLines = 2,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        draft.line, { draft = draft.copy(line = it.take(120)) },
                        label = { Text("A line for your story") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Advanced (off by default): going in, how you watched, what it asks of you. A watch that already has
            // any of these shows them anyway, so editing never hides what you saved.
            val hasAdvanced = draft.wanted.isNotBlank() || draft.energy.isNotBlank() || draft.context.isNotEmpty() ||
                draft.effort.isNotBlank() || draft.bestWith.isNotBlank()
            if (settings.advanced || hasAdvanced) {
                Section("Going in") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Pick("Wanted", Watching.WANTED, draft.wanted) { draft = draft.copy(wanted = it) }
                        Pick("Energy", Watching.ENERGY, draft.energy) { draft = draft.copy(energy = it) }
                    }
                }

                // How you watched: a saved setup in one tap, or each part on its own. Your own options via "+".
                Section("How you watched") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (settings.presets.isNotEmpty() || draft.context.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                settings.presets.forEach { p ->
                                    Chip(draft.context == p.values, { draft = draft.copy(context = p.values) }) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Rounded.Bookmark, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(p.name)
                                        }
                                    }
                                }
                                if (draft.context.isNotEmpty() && settings.presets.none { it.values == draft.context }) {
                                    AssistChip(onClick = { savePreset = true }, label = { Text("Save as setup") }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) })
                                }
                            }
                        }
                        settings.dimensions.forEach { d ->
                            Pick(d.label, d.options, draft.context[d.id].orEmpty(), onAdd = { addOption = d }) { v ->
                                draft = draft.copy(context = if (v.isBlank()) draft.context - d.id else draft.context + (d.id to v))
                            }
                        }
                    }
                }

                // What the film asks of you: notes to your future self.
                Section("What it asks of you") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Pick("Effort", Watching.EFFORT, draft.effort) { draft = draft.copy(effort = it) }
                        Pick("Best with", Watching.BEST_WITH, draft.bestWith) { draft = draft.copy(bestWith = it) }
                    }
                }
            }

            Button(onClick = { close(true) }, enabled = !recording, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text(if (existing == null) "Save to diary" else "Save")
            }
        }
    }

    if (datePicker) {
        WhenSheet(draft, onDismiss = { datePicker = false }) { day, precision ->
            draft = draft.copy(day = day, precision = precision).let {
                if (backfillSet) it else it.copy(backfill = Watch.looksBackfilled(day, precision, System.currentTimeMillis()))
            }
            datePicker = false
        }
    }
    if (savePreset) {
        TextDialog("Save this setup", "Name", "My room", onDismiss = { savePreset = false }) { name ->
            Store.updateSettings(ctx) { st -> st.copy(presets = st.presets.filter { it.name != name } + Preset(name, draft.context)) }
            savePreset = false
        }
    }
    addOption?.let { d ->
        TextDialog("Add to ${d.label}", d.label, "", onDismiss = { addOption = null }) { typed ->
            val v = Opts.key(typed.trim())
            Store.updateSettings(ctx) { st ->
                val cur = st.dimensions.first { it.id == d.id }.options
                st.copy(options = st.options + (d.id to (cur.filter { it != v } + v)))
            }
            draft = draft.copy(context = draft.context + (d.id to v))
            addOption = null
        }
    }
    if (discard) {
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text("Discard this log?") },
            text = { Text(if (recordedHere.isNotEmpty()) "The voice memos you just recorded will be deleted too." else "Your changes won't be saved.") },
            confirmButton = { TextButton(onClick = { discard = false; close(false) }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
        Box(Modifier.padding(horizontal = 4.dp)) { content() }
    }
}

/**
 * 1.0 to 10.0, kept in tenths. The slider snaps to halves for the rough place; − and + move a tenth. Haptics: a
 * light tick per tenth, firmer at each half, firmest at each whole number. Blank until you touch it (the track stays
 * faint and the value reads "–"); × clears it. Under it, the films you rated nearest on this same score, so a 7.8
 * means the same thing next month as it does today.
 */
/** Scores start at 1.0 (10 tenths) when you rate; older data may hold lower ones and still reads fine. */
private const val MIN = 10

@Composable
private fun SlideRating(label: String, value: Int?, ladder: Ladder? = null, onChange: (Int?) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    fun set(t: Int) {
        val v = t.coerceIn(MIN, 100)
        if (v != value) {
            haptics.performHapticFeedback(
                when {
                    v % 10 == 0 -> HapticFeedbackType.LongPress
                    v % 5 == 0 -> HapticFeedbackType.SegmentTick
                    else -> HapticFeedbackType.SegmentFrequentTick
                },
            )
        }
        onChange(v)
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp).heightIn(min = 40.dp)) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
            }
            if (value != null) {
                IconButton(onClick = { set(value - 1) }, enabled = value > MIN, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.Remove, "Less", Modifier.size(18.dp)) }
            }
            Text(
                value?.let(Scores::text) ?: "–",
                style = MaterialTheme.typography.titleMedium,
                color = if (value == null) scheme.onSurfaceVariant else scheme.primary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.width(44.dp),
            )
            if (value != null) {
                IconButton(onClick = { set(value + 1) }, enabled = value < 100, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.Add, "More", Modifier.size(18.dp)) }
                IconButton(onClick = { onChange(null) }, modifier = Modifier.size(40.dp)) { Icon(Icons.Rounded.Close, "Clear", Modifier.size(18.dp)) }
            } else {
                Spacer(Modifier.width(40.dp))
            }
        }
        Slider(
            // Halves: 0, 0.5 … 10 is 21 stops. A value nudged to a tenth sits between two of them until dragged.
            value = (value ?: MIN).toFloat(),
            onValueChange = { v -> set(Math.round(v / 5f) * 5) },
            valueRange = MIN.toFloat()..100f,
            steps = 17, // 1, 1.5 … 10
            colors = if (value == null) {
                SliderDefaults.colors(
                    thumbColor = scheme.outline,
                    activeTrackColor = scheme.surfaceContainerHighest,
                    inactiveTrackColor = scheme.surfaceContainerHighest,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                )
            } else {
                SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent)
            },
        )
        val near = if (value != null && ladder != null) ladder.near(value) else emptyList()
        if (near.isNotEmpty()) {
            Text(
                near.joinToString("  ·  ") { "${it.name} ${Scores.text(it.score)}" },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/** One choice from a few, as chips; tap the chosen one again to clear. [onAdd] shows a "+" chip for your own. */
@Composable
private fun Pick(label: String, options: List<String>, value: String, onAdd: (() -> Unit)? = null, onPick: (String) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // A value no longer in the list (renamed or removed) still shows, so it can be seen and cleared.
            (options + listOfNotNull(value.takeIf { it.isNotBlank() && it !in options })).forEach { o ->
                Chip(value == o, { onPick(if (value == o) "" else o) }) { Text(Opts.label(o)) }
            }
            if (onAdd != null) {
                AssistChip(onClick = onAdd, label = { Icon(Icons.Rounded.Add, "Add your own", Modifier.size(18.dp)) })
            }
        }
    }
}

/** When it was watched: an exact day, just the year, or not known. */
@Composable
private fun WhenSheet(w: Watch, onDismiss: () -> Unit, onPick: (day: Long, precision: Precision) -> Unit) {
    val today = LocalDate.now()
    var mode by remember { mutableStateOf(w.precision) }
    var year by remember { mutableIntStateOf(w.year ?: today.year) }
    var picked by remember { mutableStateOf(if (w.dated) LocalDate.ofEpochDay(w.day) else today) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("When did you watch it?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp, bottom = 16.dp))
            Segmented(
                Precision.entries, mode,
                {
                    when (it) {
                        Precision.DAY -> "Date"
                        Precision.YEAR -> "Year"
                        Precision.UNKNOWN -> "Don't know"
                    }
                },
            ) { mode = it }
            Spacer(Modifier.height(8.dp))
            when (mode) {
                Precision.DAY -> MonthCalendar(picked, today) { picked = it }
                Precision.YEAR -> {
                    val years = (today.year downTo 1930).toList()
                    val list = rememberLazyListState(initialFirstVisibleItemIndex = (years.indexOf(year) - 2).coerceAtLeast(0))
                    LazyColumn(Modifier.fillMaxWidth().height(320.dp), state = list) {
                        items(years) { y ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).selectable(selected = y == year, role = Role.RadioButton) { year = y }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = y == year, onClick = null)
                                Spacer(Modifier.width(16.dp))
                                Text(y.toString(), style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
                Precision.UNKNOWN -> Text(
                    "It goes under Earlier in your diary and isn't counted in any year. You can add the date later.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 24.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    when (mode) {
                        Precision.DAY -> onPick(picked.toEpochDay(), Precision.DAY)
                        Precision.YEAR -> onPick(LocalDate.of(year, 1, 1).toEpochDay(), Precision.YEAR)
                        Precision.UNKNOWN -> onPick(0, Precision.UNKNOWN)
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text("Done") }
        }
    }
}

/**
 * A month calendar that fits any width (0.36: Material's DatePicker has a fixed minimum width, so on the owner's
 * phone its Saturday column was cut off, and it sat in its own grey box). Seven equal columns of round days, the
 * week starting where the phone's locale starts it; the chosen day filled, today ringed, days after today greyed
 * out. ‹ › step months (no further than this month); tap the month's name to jump to another year. Always six
 * rows tall, so the sheet never changes height between months.
 */
@Composable
internal fun MonthCalendar(selected: LocalDate, today: LocalDate, onSelect: (LocalDate) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val locale = java.util.Locale.getDefault()
    val thisMonth = java.time.YearMonth.from(today)
    var shown by remember { mutableStateOf(java.time.YearMonth.from(selected)) }
    var years by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { years = !years }) {
                Text(
                    shown.month.getDisplayName(java.time.format.TextStyle.FULL, locale) + " " + shown.year,
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                )
                Icon(
                    if (years) Icons.Rounded.ArrowDropUp else Icons.Rounded.ArrowDropDown,
                    if (years) "Back to days" else "Pick a year",
                    tint = scheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.weight(1f))
            if (!years) {
                IconButton(onClick = { shown = shown.minusMonths(1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous month") }
                IconButton(onClick = { shown = shown.plusMonths(1) }, enabled = shown < thisMonth) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next month")
                }
            }
        }
        val first = java.time.temporal.WeekFields.of(locale).firstDayOfWeek
        // 6 rows of 7, plus the weekday row: the same height whether the grid or the years show.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cell = maxWidth / 7
            val height = cell * 6 + 32.dp
            if (years) {
                val all = (today.year downTo 1930).toList()
                val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState(initialFirstVisibleItemIndex = (all.indexOf(shown.year) - 4).coerceAtLeast(0))
                androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                    columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(4),
                    state = grid,
                    modifier = Modifier.fillMaxWidth().height(height),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(all.size) { i ->
                        val y = all[i]
                        val on = y == shown.year
                        Surface(
                            onClick = {
                                shown = java.time.YearMonth.of(y, shown.monthValue).let { if (it > thisMonth) thisMonth else it }
                                years = false
                            },
                            shape = CircleShape,
                            color = if (on) scheme.primary else Color.Transparent,
                            contentColor = if (on) scheme.onPrimary else scheme.onSurface,
                            modifier = Modifier.height(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) { Text(y.toString(), style = MaterialTheme.typography.bodyLarge) }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth().height(height)) {
                    Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                        repeat(7) { i ->
                            Text(
                                first.plus(i.toLong()).getDisplayName(java.time.format.TextStyle.NARROW, locale),
                                style = MaterialTheme.typography.labelLarge,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    val lead = (shown.atDay(1).dayOfWeek.value - first.value + 7) % 7
                    val days = shown.lengthOfMonth()
                    repeat(6) { row ->
                        Row(Modifier.fillMaxWidth().height(cell)) {
                            repeat(7) { col ->
                                val n = row * 7 + col - lead + 1
                                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                    if (n in 1..days) {
                                        val d = shown.atDay(n)
                                        val on = d == selected
                                        val future = d > today
                                        Box(
                                            Modifier.size(minOf(cell - 6.dp, 44.dp)).clip(CircleShape)
                                                .background(if (on) scheme.primary else Color.Transparent)
                                                .then(if (d == today && !on) Modifier.border(1.dp, scheme.primary, CircleShape) else Modifier)
                                                .clickable(enabled = !future) { onSelect(d) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                n.toString(),
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = when {
                                                    on -> scheme.onPrimary
                                                    future -> scheme.onSurface.copy(alpha = 0.3f)
                                                    else -> scheme.onSurface
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A one-field dialog: a name for a setup, a new option, a new score. */
@Composable
fun TextDialog(title: String, label: String, placeholder: String, initial: String = "", onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                text, { text = it.take(40) },
                label = { Text(label) },
                placeholder = { if (placeholder.isNotBlank()) Text(placeholder) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text.trim()) }, enabled = text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A transcript segment that starts with "quote" is a line, not a thought ("Quote: I'm the one who knocks"). */
internal val SPOKEN_LINE = Regex("""^\W*quote\b[\s,:.\-]*(.+)$""", RegexOption.IGNORE_CASE)
internal val END_QUOTE = Regex("""[\s,.]*\b(end quote|unquote)\W*$""", RegexOption.IGNORE_CASE)
