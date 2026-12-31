package app.pling

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val card = RoundedCornerShape(16.dp)

@Composable
private fun Title(text: String, sub: String? = null) = Column(Modifier.padding(bottom = 16.dp)) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
    if (sub != null) Muted(sub, Modifier.padding(top = 4.dp))
}

@Composable
private fun Section(text: String) =
    Text(text, Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)

@Composable
private fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().clip(card).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp),
    content = content,
)

@Composable
private fun Back(ui: MainActivity) =
    TextButton({ ui.screen = Screen.Home }, contentPadding = PaddingValues(0.dp)) { Text("Back", Modifier.widthIn(min = 58.dp)) }

private fun Context.appLabel(pkg: String): String = try {
    packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
} catch (e: android.content.pm.PackageManager.NameNotFoundException) {
    pkg
}

@Composable
private fun AppIcon(pkg: String) {
    val pm = LocalContext.current.packageManager
    val icon by produceState<ImageBitmap?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            try {
                pm.getApplicationIcon(pkg).toBitmap(120, 120).asImageBitmap()
            } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
                null
            }
        }
    }
    Box(Modifier.size(40.dp)) { icon?.let { Image(it, contentDescription = null, Modifier.fillMaxSize()) } }
}

@Composable
fun HomeScreen(ui: MainActivity, state: State) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp)) {
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Title("Pling", "Your own notification sound, tuned differently for each app.")
            }
            if (state.tunes.isEmpty()) item {
                Panel {
                    Text("Hear the idea", style = MaterialTheme.typography.titleMedium)
                    Muted("One chime, three apps. Tap each line.", Modifier.padding(top = 2.dp, bottom = 12.dp))
                    for ((name, shape) in listOf("Now" to Shape(), "Messages" to Shape(-5f, 0.8f), "Email" to Shape(5f, 1.25f))) {
                        Row(
                            Modifier.fillMaxWidth().clip(card).clickable(onClickLabel = "Play") { ui.hear(shape, null) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(name, Modifier.width(96.dp))
                            Trace(shape, Modifier.weight(1f).height(44.dp))
                        }
                    }
                }
            }
            items(state.tunes, key = { it.id }) { tune ->
                val label = remember(tune.pkg) { ctx.appLabel(tune.pkg) }
                Panel(Modifier.clip(card).clickable(onClickLabel = "Edit") { ui.screen = Screen.Edit(tune, isNew = false) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(tune.pkg)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            Muted(tune.shape.describe())
                        }
                        Trace(
                            tune.shape,
                            Modifier.size(92.dp, 48.dp).clip(card)
                                .clickable(onClickLabel = "Play", role = Role.Button) { ui.hear(tune.shape, tune.base) }
                                .semantics { contentDescription = "Hear the sound for $label" },
                        )
                    }
                    val lost = tune.spots.filter { it.changedBack }
                    val status = when {
                        tune.spots.isEmpty() -> "Not in use yet. Choose its notifications."
                        lost.isNotEmpty() -> "The sound for $label was changed. Tap to fix."
                        else -> null
                    }
                    if (status != null) {
                        OutlinedButton({ ui.screen = Screen.Place(tune.id) }, Modifier.fillMaxWidth().padding(top = 12.dp)) { Text(status) }
                    } else {
                        Muted("Rings for " + tune.spots.joinToString { it.name }, Modifier.padding(top = 10.dp))
                    }
                }
            }
        }
        Button({ ui.screen = Screen.Apps }, Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 52.dp)) { Text("Add an app") }
    }
}

private data class AppRow(val pkg: String, val label: String)

@Composable
fun AppsScreen(ui: MainActivity, state: State) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    val apps by produceState<List<AppRow>?>(null) {
        value = withContext(Dispatchers.IO) {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            ctx.packageManager.queryIntentActivities(launcher, 0)
                .distinctBy { it.activityInfo.packageName }
                .filter { it.activityInfo.packageName != ctx.packageName }
                .map { AppRow(it.activityInfo.packageName, ctx.appLabel(it.activityInfo.packageName)) }
                .sortedBy { it.label.lowercase() }
        }
    }
    val recent = remember(state.seen) { state.seen.sortedByDescending { it.at }.map { it.pkg }.distinct().take(5) }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp)) {
        Back(ui)
        Title("Pick an app")
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search apps") }, singleLine = true, shape = card)
        val all = apps
        if (all == null) {
            Muted("Looking through your apps…", Modifier.padding(top = 24.dp))
            return@Column
        }
        val matches = all.filter { it.label.contains(query.trim(), ignoreCase = true) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            val rang = if (query.isBlank()) recent.mapNotNull { p -> all.find { it.pkg == p } } else emptyList()
            if (rang.isNotEmpty()) {
                item { Section("Rang recently") }
                items(rang, key = { "r" + it.pkg }) { AppLine(it) { ui.startTune(it.pkg, it.label) } }
                item { Section("All apps") }
            }
            items(matches, key = { it.pkg }) { AppLine(it) { ui.startTune(it.pkg, it.label) } }
            if (matches.isEmpty()) item { Muted("No installed app is called that.", Modifier.padding(top = 24.dp)) }
        }
    }
}

@Composable
private fun AppLine(app: AppRow, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(card).clickable(onClick = onClick).padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    AppIcon(app.pkg)
    Text(app.label, Modifier.padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge)
}

@Composable
fun EditScreen(ui: MainActivity, state: State, edit: Screen.Edit) {
    val ctx = LocalContext.current
    val tune = edit.tune
    val shape = tune.shape
    val label = remember(tune.pkg) { ctx.appLabel(tune.pkg) }
    val ideas = remember(tune.id) { suggest(state.tunes.filter { it.id != tune.id }.map { it.shape }) }
    var fine by remember { mutableStateOf(!edit.isNew) }
    var saving by remember { mutableStateOf(false) }
    var stuck by remember { mutableStateOf(false) }
    fun set(s: Shape, base: String? = tune.base) { ui.screen = edit.copy(tune = tune.copy(shape = s, base = base)) }
    fun hear() = ui.hear((ui.screen as? Screen.Edit ?: edit).tune.shape, tune.base)

    // Saving can fail and leave us here; let the button work again.
    LaunchedEffect(saving) { if (saving) { delay(4000); saving = false } }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Back(ui)
            Title(label, shape.describe())
            Panel(
                Modifier.clip(card).clickable(onClickLabel = "Play", role = Role.Button) { hear() }
                    .semantics { contentDescription = "Hear this sound" },
            ) {
                Trace(shape, Modifier.fillMaxWidth().height(110.dp))
                Muted("Tap to hear", Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
            }

            Section("Easy to tell apart")
            for (idea in ideas) Row(
                Modifier.fillMaxWidth().clip(card)
                    .background(if (idea == shape) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background)
                    .selectable(idea == shape, role = Role.RadioButton) { set(idea); ui.hear(idea, tune.base) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(idea.describe(), Modifier.weight(1f))
                Trace(idea, Modifier.size(110.dp, 40.dp))
            }

            if (!fine) TextButton({ fine = true }, contentPadding = PaddingValues(0.dp)) { Text("Tune it yourself") } else {
                Section("Tune it yourself")
                Knob("Pitch", if (shape.pitch == 0f) "original" else "%+d semitones".format(shape.pitch.roundToInt()), shape.pitch, -12f..12f, 23, ::hear) {
                    set(shape.copy(pitch = it.roundToInt().toFloat()))
                }
                Knob("Speed", "%.2f×".format(shape.speed), shape.speed, 0.5f..2f, 29, ::hear) {
                    set(shape.copy(speed = (it * 20).roundToInt() / 20f))
                }
                Knob("Volume", "${(shape.volume * 100).roundToInt()}%", shape.volume, 0.2f..1f, 15, ::hear) {
                    set(shape.copy(volume = (it * 20).roundToInt() / 20f))
                }
                Text("Rings", Modifier.padding(top = 8.dp, bottom = 6.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("Once", "Twice", "Three times").forEachIndexed { i, text ->
                        SegmentedButton(
                            selected = shape.rings == i + 1,
                            onClick = { set(shape.copy(rings = i + 1)); hear() },
                            shape = SegmentedButtonDefaults.itemShape(i, 3),
                        ) { Text(text) }
                    }
                }
            }

            Section("Made from")
            val own = remember(state.seen) { ui.ownSound(state, tune.pkg) }
            val from = when (tune.base) {
                null -> "Your phone's notification sound"
                own -> "The sound $label came with"
                else -> "A sound you picked"
            }
            Text(from)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TextButton({ ui.pickBase(tune.base) }, contentPadding = PaddingValues(0.dp)) { Text("Pick another sound") }
                if (own != null && tune.base != own) {
                    TextButton({ set(shape, own); ui.hear(shape, own) }, contentPadding = PaddingValues(0.dp)) { Text("Use the one from $label") }
                }
            }

            if (!edit.isNew) {
                Section("Notifications")
                Text(if (tune.spots.isEmpty()) "Not in use yet" else tune.spots.joinToString { it.name })
                TextButton({ ui.screen = Screen.Place(tune.id) }, contentPadding = PaddingValues(0.dp)) { Text("Choose notifications") }
                TextButton({ ui.remove(tune) { stuck = true } }, contentPadding = PaddingValues(0.dp)) {
                    Text("Remove this sound", color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        Button(
            { saving = true; ui.save(edit) },
            Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 52.dp),
            enabled = !saving,
        ) { Text(if (saving) "Saving…" else if (edit.isNew) "Use this sound" else "Save") }
    }

    if (stuck) AlertDialog(
        onDismissRequest = { stuck = false },
        title = { Text("$label still uses this sound") },
        text = { Text("Pling couldn't change it back. Open Android's settings and pick another sound for $label, then remove this one.") },
        confirmButton = {
            TextButton({ stuck = false; ui.openChannelSettings(tune.pkg, tune.spots.firstOrNull()?.channelId) }) { Text("Open settings") }
        },
        dismissButton = { TextButton({ stuck = false; ui.forget(tune) }) { Text("Remove from list only") } },
    )
}

@Composable
private fun Knob(
    name: String, value: String, at: Float, range: ClosedFloatingPointRange<Float>, steps: Int,
    onDone: () -> Unit, onChange: (Float) -> Unit,
) = Column(Modifier.padding(top = 8.dp)) {
    Row {
        Text(name, Modifier.weight(1f))
        Muted(value)
    }
    Slider(at, onChange, Modifier.semantics { contentDescription = name }, valueRange = range, steps = steps, onValueChangeFinished = onDone)
}

class ChannelRow(val channel: NotificationChannel, val audible: Boolean)

private sealed interface Channels {
    data object Loading : Channels
    data object NoAccess : Channels
    data object NeedsLink : Channels
    class Ready(val rows: List<ChannelRow>) : Channels
}

@Composable
fun PlaceScreen(ui: MainActivity, state: State, tune: Tune) {
    val ctx = LocalContext.current
    val label = remember(tune.pkg) { ctx.appLabel(tune.pkg) }
    val lastRang = state.seen.firstOrNull { it.pkg == tune.pkg }?.channelId
    val channels by produceState<Channels>(Channels.Loading, tune.id, ui.refresh) {
        value = withContext(Dispatchers.IO) { loadChannels(ui, tune.pkg, lastRang) }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Back(ui)
            Title("Which notifications?", "Choose what should ring with the new sound for $label.")
            when (val c = channels) {
                Channels.Loading -> Muted("Asking Android…")
                Channels.NoAccess -> Panel {
                    Text("Let Pling set it for you", style = MaterialTheme.typography.titleMedium)
                    Muted(
                        "Notification access lets Pling see which app rang and change its sound. Pling never reads what a notification says, and it has no internet access.",
                        Modifier.padding(vertical = 10.dp),
                    )
                    Button(ui::askAccess) { Text("Allow notification access") }
                }
                Channels.NeedsLink -> Panel {
                    Text("Link any nearby device", style = MaterialTheme.typography.titleMedium)
                    Muted(
                        "Android only lets an app change another app's sound if it is linked to a device, like a watch app is. Pick anything in the list: earbuds, a TV, your Wi-Fi. Pling never connects to it. You do this once.",
                        Modifier.padding(vertical = 10.dp),
                    )
                    Button(ui::linkDevice) { Text("Choose a device") }
                }
                is Channels.Ready -> {
                    if (c.rows.isEmpty()) Muted("$label has no notification categories yet. Come back after it has sent its first notification.")
                    for (row in c.rows) ChannelLine(ui, tune, row, rangLast = row.channel.id == lastRang)
                }
            }

            Section("Or set it in Android")
            if (Build.MANUFACTURER.equals("samsung", ignoreCase = true)) {
                Muted("Samsung hides notification categories until you turn them on. Do this once: open the phone's Settings, then Notifications, then Advanced settings, and turn on “Manage notification categories for each app”.")
                Muted(
                    "Then open the settings for $label below, tap Notification categories, tap the category that rings, tap Sound, and pick “${tune.title}”.",
                    Modifier.padding(top = 8.dp),
                )
            } else {
                Muted("Open the settings for $label, tap the category that rings, tap Sound, and pick “${tune.title}”.")
            }
            TextButton({ ui.openChannelSettings(tune.pkg, lastRang) }, contentPadding = PaddingValues(0.dp)) { Text("Open Android's settings") }
            Spacer(Modifier.height(16.dp))
        }
        Button({ ui.screen = Screen.Home }, Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 52.dp)) { Text("Done") }
    }
}

@Composable
private fun ChannelLine(ui: MainActivity, tune: Tune, row: ChannelRow, rangLast: Boolean) {
    val spot = tune.spots.find { it.channelId == row.channel.id }
    val on = spot != null && !spot.changedBack
    val note = when {
        !row.audible -> "Silent in Android. Tap to change that."
        spot?.changedBack == true -> "This sound was changed. Tap to set it again."
        rangLast -> "Rang most recently"
        else -> null
    }
    Row(
        Modifier.fillMaxWidth().clip(card).toggleable(on, role = Role.Checkbox) {
            if (row.audible) ui.toggle(tune, row) else ui.openChannelSettings(tune.pkg, row.channel.id)
        }.heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(on, onCheckedChange = null, Modifier.padding(horizontal = 12.dp), enabled = row.audible)
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(row.channel.label())
            if (note != null) Muted(note)
        }
    }
}

private suspend fun loadChannels(ui: MainActivity, pkg: String, lastRang: String?): Channels {
    if (!ui.hasAccess) return Channels.NoAccess
    // Android binds the listener shortly after access is granted.
    repeat(30) { if (ChimeListener.instance == null) delay(100) }
    val listener = ChimeListener.instance ?: return Channels.NoAccess
    val found = try {
        listener.channelsOf(pkg)
    } catch (e: SecurityException) {
        return Channels.NeedsLink
    }
    // Also notices sounds the user set by hand in Android's settings.
    Store.update { s -> found.fold(s) { acc, c -> acc.observe(pkg, c.id, c.label(), c.sound?.toString()) } }
    return Channels.Ready(
        found.map { ChannelRow(it, it.importance >= NotificationManager.IMPORTANCE_DEFAULT) }
            .sortedWith(compareBy({ it.channel.id != lastRang }, { !it.audible }, { it.channel.label().lowercase() })),
    )
}
