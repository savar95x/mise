@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.UUID

/** Settings → Scores: which scores you rate, in what order, plus your own. */
@Composable
fun ScoresScreen() {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val axes = Store.settings.axes
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<AxisDef?>(null) }
    fun save(list: List<AxisDef>) = Store.updateSettings(ctx) { it.copy(axes = list) }

    Page("Scores", onBack = { nav.back() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                "Rated 1 to 10 when you log. The first one is always shown; the others are a tap away. Tap a name to rename it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Group {
                axes.forEachIndexed { i, a ->
                    item {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(a.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).clickable { renaming = a }.padding(vertical = 12.dp))
                            IconButton(onClick = { save(axes.toMutableList().apply { add(i - 1, removeAt(i)) }) }, enabled = i > 0) {
                                Icon(Icons.Rounded.KeyboardArrowUp, "Move up")
                            }
                            IconButton(onClick = { save(axes.toMutableList().apply { add(i + 1, removeAt(i)) }) }, enabled = i < axes.lastIndex) {
                                Icon(Icons.Rounded.KeyboardArrowDown, "Move down")
                            }
                            if (a.custom) {
                                IconButton(onClick = { save(axes - a) }) { Icon(Icons.Rounded.Delete, "Delete") }
                            }
                            Switch(a.on, { on -> save(axes.map { if (it.id == a.id) it.copy(on = on) else it }) }, modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }
            }
            TextButton(onClick = { adding = true }) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add a score")
            }
        }
    }
    if (adding) {
        TextDialog("Add a score", "Name", "Rewatchability", onDismiss = { adding = false }) { name ->
            save(axes + AxisDef("c:" + UUID.randomUUID().toString().take(8), name, on = true, custom = true))
            adding = false
        }
    }
    renaming?.let { a ->
        TextDialog("Rename", "Name", "", initial = a.label, onDismiss = { renaming = null }) { name ->
            save(axes.map { if (it.id == a.id) it.copy(label = name) else it })
            renaming = null
        }
    }
}

/** Settings → How you watch: the options in each part, and your saved setups. */
@Composable
fun WatchingScreen() {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val st = Store.settings
    var adding by remember { mutableStateOf<Dimension?>(null) }

    Page("How you watch", onBack = { nav.back() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            if (st.presets.isNotEmpty()) {
                Group("Saved setups") {
                    st.presets.forEach { p ->
                        item {
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.name, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        st.dimensions.mapNotNull { p.values[it.id]?.let(Opts::label) }.joinToString(" · "),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { Store.updateSettings(ctx) { it.copy(presets = it.presets - p) } }) { Icon(Icons.Rounded.Delete, "Delete") }
                            }
                        }
                    }
                }
            } else {
                Text(
                    "Save a setup from a log (How you watched → Save as setup) to pick it in one tap next time.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            st.dimensions.forEach { d ->
                Column {
                    Text(d.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
                    FlowRow(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        d.options.forEach { o ->
                            InputChip(
                                selected = false,
                                onClick = { },
                                label = { Text(Opts.label(o)) },
                                trailingIcon = {
                                    Icon(
                                        Icons.Rounded.Close, "Remove ${Opts.label(o)}",
                                        Modifier.size(18.dp).clickable {
                                            Store.updateSettings(ctx) { s -> s.copy(options = s.options + (d.id to (d.options - o))) }
                                        },
                                    )
                                },
                            )
                        }
                        AssistChip(onClick = { adding = d }, label = { Text("Add") }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) })
                    }
                }
            }
            TextButton(onClick = { Store.updateSettings(ctx) { it.copy(options = emptyMap()) } }, modifier = Modifier.padding(start = 4.dp)) {
                Text("Reset options to defaults")
            }
        }
    }
    adding?.let { d ->
        TextDialog("Add to ${d.label}", d.label, "", onDismiss = { adding = null }) { typed ->
            val v = Opts.key(typed.trim())
            Store.updateSettings(ctx) { s -> s.copy(options = s.options + (d.id to (d.options.filter { it != v } + v))) }
            adding = null
        }
    }
}
