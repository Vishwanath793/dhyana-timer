package com.dhyana.timer

import android.Manifest
import android.app.AlarmManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dhyana.timer.ui.AppIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(s: Settings, update: (Settings) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val resumeTick = rememberResumeTick()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Customise", style = MaterialTheme.typography.titleLarge)
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ---------------------------------------------------------------- Ending
            Section("When the time is up") {
                Label("End sound")
                Chips(EndSound.entries, s.endSound, { it.label }) { update(s.copy(endSound = it)) }

                if (s.endSound.usesTts) {
                    VoiceSection(s, update, resumeTick)
                    MessageEditor(s, update)
                }
                if (s.endSound == EndSound.MY_VOICE) MyVoiceRecorder()

                if (s.endSound.usesTts || s.endSound == EndSound.MY_VOICE) {
                    Label("Say it")
                    Chips(listOf(1, 2, 3), s.voiceRepeat, { if (it == 1) "Once" else "$it times" }) { update(s.copy(voiceRepeat = it)) }
                }
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = { ChimeService.play(ctx, TimerEngine.KIND_TEST, s.durationMin) },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(8.dp))
                    Text("Test the ending (${s.durationMin} min)")
                }
            }

            // ---------------------------------------------------------------- Sound
            Section("Bell & sound") {
                Label("Bell tone")
                Chips(BellTone.entries, s.bellTone, { it.label }) { update(s.copy(bellTone = it)) }
                TextButton(onClick = { ChimeService.play(ctx, TimerEngine.KIND_PREVIEW_BELL, s.durationMin) }) {
                    Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Hear this bell")
                }
                Label("Strikes at the end")
                Chips(listOf(1, 2, 3), s.bellRepeat, { "$it" }) { update(s.copy(bellRepeat = it)) }
                SliderRow("Volume", s.volume, 0.1f..1f, "${(s.volume * 100).roundToInt()}%") { update(s.copy(volume = it)) }
                SwitchRow(
                    "Ring even on silent",
                    "Uses the alarm volume, so the bell is heard when the phone is on silent or vibrate.",
                    s.alarmChannel,
                ) { update(s.copy(alarmChannel = it)) }
                SwitchRow("Vibrate at the end", null, s.vibrate) { update(s.copy(vibrate = it)) }
            }

            // ---------------------------------------------------------------- Session
            Section("During meditation") {
                Label("Preparation time (to settle before the timer starts)")
                Chips(listOf(0, 5, 10, 15, 30, 60), s.prepSec, { if (it == 0) "Off" else "${it}s" }) { update(s.copy(prepSec = it)) }
                SwitchRow("Starting bell", "Rings once when the meditation begins.", s.startBell) { update(s.copy(startBell = it)) }
                Label("Interval bell (soft bell during the session)")
                Chips(listOf(0, 1, 2, 3, 5, 10, 15), s.intervalMin, { if (it == 0) "Off" else "$it min" }) { update(s.copy(intervalMin = it)) }
                SwitchRow(
                    "Keep screen on",
                    "Off saves battery. You can lock the phone; the bell still rings.",
                    s.keepScreenOn,
                ) { update(s.copy(keepScreenOn = it)) }
                DndRow(s, update, resumeTick)
            }

            // ---------------------------------------------------------------- Focus notes
            Section("Focus notes") { FocusNotesSection(s, update) }

            // ---------------------------------------------------------------- Look
            Section("Appearance") {
                Label("Theme")
                Chips(AppTheme.entries, s.theme, { it.label }) { update(s.copy(theme = it)) }
                Hint("Night (AMOLED black) uses the least battery on OLED screens.")
            }

            // ---------------------------------------------------------------- Battery
            Section("Battery") { BatterySection(resumeTick) }

            // ---------------------------------------------------------------- Stats
            Section("Statistics") {
                var confirm by remember { mutableStateOf(false) }
                if (!confirm) {
                    OutlinedButton(onClick = { confirm = true }) { Text("Reset statistics") }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Clear all history?", Modifier.weight(1f))
                        TextButton(onClick = { confirm = false }) { Text("Cancel") }
                        TextButton(onClick = { Stats.reset(ctx); confirm = false }) { Text("Reset") }
                    }
                }
            }
        }
    }
}

// ============================================================================ Voice

@Composable
private fun VoiceSection(s: Settings, update: (Settings) -> Unit, resumeTick: Int) {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf<Tts.Info?>(null) }
    LaunchedEffect(resumeTick) { info = withContext(Dispatchers.IO) { Tts.probe(ctx) } }

    Label("Kannada voice")
    val i = info
    when {
        i == null -> Hint("Checking voices on this phone…")
        !i.engineFound -> {
            Status(false, "No text-to-speech engine found.")
            FilledTonalButton(onClick = { openStore(ctx, Tts.GOOGLE) }) { Text("Install Google Speech Services") }
        }
        !i.kannadaSupported || i.needsDownload -> {
            Status(false, if (i.kannadaSupported) "Kannada voice needs to be downloaded for offline use." else "Kannada voice is not installed.")
            Hint("Download it once (Wi-Fi), then it works offline. In the screen that opens choose Kannada (ಕನ್ನಡ).")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { installVoiceData(ctx, i.engine) }) { Text("Download Kannada voice") }
                TextButton(onClick = { openTtsSettings(ctx) }) { Text("Voice settings") }
            }
            if (i.engine != Tts.GOOGLE) {
                TextButton(onClick = { openStore(ctx, Tts.GOOGLE) }) { Text("Get Google Speech Services") }
            }
        }
        else -> Status(true, "Kannada voice ready (offline)")
    }

    if (i != null && i.voices.isNotEmpty()) {
        Column {
            VoiceChoice("Automatic (best offline voice)", null, s.voiceName.isEmpty()) { update(s.copy(voiceName = "")) }
            i.voices.forEach { v ->
                VoiceChoice(v.label, v.name, s.voiceName == v.name) { update(s.copy(voiceName = v.name)) }
            }
        }
        Hint("Tip: try each voice with \"Test the ending\" and keep the one that sounds most natural.")
    }
    SliderRow("Speaking speed", s.speechRate, 0.5f..1.5f, "%.2f×".format(s.speechRate)) { update(s.copy(speechRate = it)) }
    SliderRow("Voice pitch", s.pitch, 0.7f..1.3f, "%.2f".format(s.pitch)) { update(s.copy(pitch = it)) }
}

@Composable
private fun VoiceChoice(title: String, sub: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .selectable(selected, onClick = onClick, role = Role.RadioButton).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(horizontal = 8.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MessageEditor(s: Settings, update: (Settings) -> Unit) {
    Label("Announcement text")
    OutlinedTextField(
        value = s.message,
        onValueChange = { update(s.copy(message = it)) },
        modifier = Modifier.fillMaxWidth(),
        minLines = 3,
        shape = RoundedCornerShape(14.dp),
    )
    Hint("Write {min} where the number of minutes should be spoken. For ${s.durationMin} min it is read as \"${Kannada.number(s.durationMin)}\".")
    if (s.message != Kannada.DEFAULT_MESSAGE) {
        TextButton(onClick = { update(s.copy(message = Kannada.DEFAULT_MESSAGE)) }) { Text("Reset to original text") }
    }
}

// ============================================================================ Focus notes

@Composable
private fun FocusNotesSection(s: Settings, update: (Settings) -> Unit) {
    val ctx = LocalContext.current
    // index being edited; -1 = adding a new note; null = no dialog
    var editing by remember { mutableStateOf<Int?>(null) }

    SwitchRow(
        "Speak a focus note during the timer",
        "A gentle reminder in Kannada to bring the mind back to focus.",
        s.focusNotes,
    ) { update(s.copy(focusNotes = it)) }
    if (!s.focusNotes) return

    Label("How often")
    Chips(FocusNotes.PARTS, s.focusParts, { "Every ${100 / it}%" }) { update(s.copy(focusParts = it)) }
    val ex = if (s.durationMin > s.focusAfterMin) s.durationMin else 30
    Hint("A $ex min timer hears ${s.focusParts - 1} note${if (s.focusParts > 2) "s" else ""}, ${FocusNotes.describe(ex, s.focusParts)}.")

    Label("Only for timers longer than")
    Chips(listOf(0, 5, 10, 15, 20, 30), s.focusAfterMin, { if (it == 0) "Any length" else "$it min" }) {
        update(s.copy(focusAfterMin = it))
    }

    Label("Which note")
    Chips(NoteOrder.entries, s.focusOrder, { it.label }) { update(s.copy(focusOrder = it)) }
    SwitchRow("Soft bell before each note", null, s.focusBell) { update(s.copy(focusBell = it)) }

    Label("Your notes")
    val list = s.focusNoteList
    if (list.none { it.isNotBlank() }) {
        Status(false, "No notes. Add one, or nothing will be spoken.")
    }
    list.forEachIndexed { i, note ->
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    note,
                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                        .clickable(onClickLabel = "Edit note") { editing = i }
                        .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
                IconButton(onClick = {
                    ChimeService.play(ctx, TimerEngine.KIND_NOTE, s.durationMin,
                        left = FocusNotes.minutesLeft(s.durationMin * 60_000L, s.durationMin * 60_000L / 3), text = note)
                }) { Icon(Icons.Filled.PlayArrow, "Hear this note") }
                IconButton(onClick = { update(s.copy(focusNoteList = list.filterIndexed { j, _ -> j != i })) }) {
                    Icon(Icons.Filled.Delete, "Delete note", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (list.size < FocusNotes.MAX_NOTES) {
            FilledTonalButton(onClick = { editing = -1 }) {
                Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("Add a note")
            }
        }
        Spacer(Modifier.weight(1f))
        if (list != FocusNotes.DEFAULTS) {
            TextButton(onClick = { update(s.copy(focusNoteList = FocusNotes.DEFAULTS)) }) { Text("Reset to default notes") }
        }
    }
    Hint("Tap a note to change it. Write {left} for the minutes still to go and {min} for the timer's length; they are spoken in Kannada.")

    editing?.let { idx ->
        NoteDialog(
            initial = if (idx >= 0) list.getOrElse(idx) { "" } else "",
            isNew = idx < 0,
            onSave = { text ->
                val t = text.trim()
                val newList = when {
                    t.isEmpty() -> list
                    idx < 0 -> list + t
                    else -> list.mapIndexed { j, old -> if (j == idx) t else old }
                }
                update(s.copy(focusNoteList = newList))
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun NoteDialog(initial: String, isNew: Boolean, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "New focus note" else "Edit focus note") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    placeholder = { Text("ಉದಾ: ಉಸಿರಿನ ಕಡೆ ಗಮನ ಕೊಡಿ.") },
                )
                Spacer(Modifier.height(8.dp))
                Hint("Write in Kannada for the Kannada voice. {left} = minutes to go, {min} = timer length.")
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }, enabled = text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ============================================================================ My voice

@Composable
private fun MyVoiceRecorder() {
    val ctx = LocalContext.current
    val file = remember { File(ctx.filesDir, MY_VOICE_FILE) }
    val tmp = remember { File(ctx.filesDir, "$MY_VOICE_FILE.tmp") }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var has by remember { mutableStateOf(file.exists() && file.length() > 0) }
    var error by remember { mutableStateOf<String?>(null) }

    fun stopRec() {
        val r = recorder ?: return
        recorder = null
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        if (ok && tmp.exists()) {
            file.delete(); tmp.renameTo(file); has = true
        } else {
            tmp.delete(); error = "Recording was too short. Try again."
        }
    }

    fun startRec() {
        error = null
        player?.release(); player = null
        try {
            @Suppress("DEPRECATION")
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(96_000)
            r.setAudioSamplingRate(44_100)
            r.setMaxDuration(30_000)
            r.setOutputFile(tmp.absolutePath)
            r.setOnInfoListener { _, what, _ -> if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) stopRec() }
            r.prepare()
            r.start()
            recorder = r
        } catch (e: Exception) {
            error = "Could not start recording."
        }
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRec() else error = "Microphone permission is needed to record."
    }

    DisposableEffect(Unit) {
        onDispose {
            recorder?.let { runCatching { it.stop() }; it.release() }
            player?.release()
        }
    }

    Label("My recorded voice")
    Hint("Record yourself (or someone you like) saying the ending message, in your own Kannada. Up to 30 seconds.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (recorder == null) {
            Button(onClick = {
                if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRec()
                else micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }) {
                Icon(AppIcons.Mic, null); Spacer(Modifier.width(6.dp)); Text(if (has) "Re-record" else "Record")
            }
        } else {
            Button(
                onClick = { stopRec() },
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) {
                Icon(AppIcons.Stop, null); Spacer(Modifier.width(6.dp)); Text("Stop")
            }
        }
        if (has && recorder == null) {
            FilledTonalButton(onClick = {
                player?.release()
                player = runCatching {
                    MediaPlayer().apply { setDataSource(file.absolutePath); prepare(); start() }
                }.getOrNull()
            }) { Icon(Icons.Filled.PlayArrow, null) }
            IconButton(onClick = { player?.release(); player = null; file.delete(); has = false }) {
                Icon(Icons.Filled.Delete, "Delete recording")
            }
        }
    }
    when {
        recorder != null -> Status(true, "Recording… speak now")
        error != null -> Status(false, error!!)
        has -> Status(true, "Recording saved")
        else -> Status(false, "No recording yet. The Kannada text voice is used until you record one.")
    }
}

// ============================================================================ DND & battery

@Composable
private fun DndRow(s: Settings, update: (Settings) -> Unit, resumeTick: Int) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(Dnd.granted(ctx)) }
    LaunchedEffect(resumeTick) { granted = Dnd.granted(ctx) }
    SwitchRow(
        "Do Not Disturb while meditating",
        if (s.dnd && !granted) "Allow access on the next screen, then come back." else "Silences calls and notifications; restored afterwards.",
        s.dnd,
    ) {
        update(s.copy(dnd = it))
        if (it && !granted) startSafely(ctx, Intent(AndroidSettings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
    }
}

@Composable
private fun BatterySection(resumeTick: Int) {
    val ctx = LocalContext.current
    Hint(
        "This app does no work in the background. Android's alarm clock wakes it only when a bell is due, " +
            "for a few seconds. The countdown on screen runs only while you are looking at it.",
    )
    if (Build.VERSION.SDK_INT in 31..32) {
        var exact by remember { mutableStateOf(true) }
        LaunchedEffect(resumeTick) { exact = ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms() }
        if (!exact) {
            Status(false, "Allow \"Alarms & reminders\" so the bell rings exactly on time.")
            FilledTonalButton(onClick = {
                startSafely(ctx, Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")))
            }) { Text("Allow exact alarms") }
        }
    }
    Hint("Some phones (Xiaomi, Oppo, Vivo, Realme) close apps aggressively. If a bell is ever missed, set this app's battery mode to \"No restrictions\".")
    TextButton(onClick = {
        startSafely(ctx, Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
    }) { Text("Open app battery settings") }
}

// ============================================================================ Building blocks

@Composable
private fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return tick
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun Label(text: String) =
    Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Status(ok: Boolean, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(8.dp).clip(CircleShape)
                .then(Modifier.padding(0.dp)),
        ) {
            androidx.compose.foundation.Canvas(Modifier.size(8.dp)) {
                drawCircle(if (ok) Color(0xFF5BC489) else Color(0xFFE5A04B))
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            FilterChip(
                selected = o == selected,
                onClick = { onSelect(o) },
                label = { Text(label(o)) },
                shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
    }
}

@Composable
private fun SwitchRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .selectable(checked, onClick = { onChange(!checked) }, role = Role.Switch)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

// ============================================================================ Intents

private fun startSafely(ctx: Context, intent: Intent): Boolean = try {
    ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
} catch (e: ActivityNotFoundException) {
    false
} catch (e: SecurityException) {
    false
}

private fun openTtsSettings(ctx: Context) {
    if (!startSafely(ctx, Intent("com.android.settings.TTS_SETTINGS"))) {
        startSafely(ctx, Intent(AndroidSettings.ACTION_SETTINGS))
    }
}

private fun installVoiceData(ctx: Context, engine: String?) {
    val i = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
    if (engine != null) i.setPackage(engine)
    if (!startSafely(ctx, i)) openTtsSettings(ctx)
}

private fun openStore(ctx: Context, pkg: String) {
    if (!startSafely(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))) {
        startSafely(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")))
    }
}
