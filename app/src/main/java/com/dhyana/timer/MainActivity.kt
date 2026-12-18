package com.dhyana.timer

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.dhyana.timer.ui.AppIcons
import com.dhyana.timer.ui.DhyanaTheme
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Notifier.ensureChannels(this)
        setContent { DhyanaApp(this) }
    }
}

@Composable
fun DhyanaApp(activity: ComponentActivity) {
    var settings by remember { mutableStateOf(SettingsStore.load(activity)) }
    val update: (Settings) -> Unit = { s -> settings = s; SettingsStore.save(activity, s) }
    val timers by rememberTimers(activity)
    var showSettings by rememberSaveable { mutableStateOf(false) }

    val light = settings.theme == AppTheme.DAWN
    LaunchedEffect(light) {
        val style = if (light) SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        else SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        activity.enableEdgeToEdge(style, style)
    }
    val keepOn = settings.keepScreenOn && timers.any { it.status == TimerState.RUNNING }
    DisposableEffect(keepOn) {
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (keepOn) activity.window.addFlags(flag) else activity.window.clearFlags(flag)
        onDispose { }
    }

    DhyanaTheme(settings.theme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                AnimatedContent(showSettings, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { inSettings ->
                    if (inSettings) {
                        BackHandler { showSettings = false }
                        SettingsScreen(settings, update) { showSettings = false }
                    } else {
                        TimerScreen(settings, update, timers) { showSettings = true }
                    }
                }
            }
        }
    }
}

/** All timers, kept in sync with changes made by alarms and notification buttons. */
@Composable
fun rememberTimers(ctx: Context): State<List<TimerState>> {
    val state = remember { mutableStateOf(TimerStore.load(ctx).sortedBy { it.id }) }
    DisposableEffect(Unit) {
        val prefs = TimerStore.prefs(ctx)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            state.value = TimerStore.load(ctx).sortedBy { it.id }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        state.value = TimerStore.load(ctx).sortedBy { it.id }
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return state
}

/**
 * Current time, refreshed only while the screen is visible and a timer runs: once per second
 * for one timer, a little more often when several timers tick out of step.
 */
@Composable
fun rememberTicker(running: List<TimerState>): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val owner = LocalLifecycleOwner.current
    val key = running.map { it.id to it.startAt }
    LaunchedEffect(key) {
        now = System.currentTimeMillis()
        if (running.isEmpty()) return@LaunchedEffect
        val phase = running.first().startAt % 1000
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(if (running.size == 1) Math.floorMod(phase - now, 1000L) + 15 else 250L)
            }
        }
    }
    return now
}

@Composable
fun TimerScreen(settings: Settings, update: (Settings) -> Unit, timers: List<TimerState>, openSettings: () -> Unit) {
    val ctx = LocalContext.current
    val now = rememberTicker(timers.filter { it.status == TimerState.RUNNING })
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var stats by remember { mutableStateOf(Stats.load(ctx)) }
    val doneCount = timers.count { it.status == TimerState.DONE }
    LaunchedEffect(doneCount) { stats = Stats.load(ctx) }
    var adding by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(timers.isEmpty()) { if (timers.isEmpty()) adding = false }
    val canAdd = TimerEngine.canStartMore(timers)

    val start: (Int) -> Unit = { minutes ->
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        TimerEngine.start(ctx, settings, minutes)
        adding = false
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Header
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.Lotus, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("ಧ್ಯಾನ", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("Meditation timer", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = openSettings) { Icon(Icons.Filled.Settings, "Settings") }
        }

        Spacer(Modifier.height(24.dp))

        when {
            timers.isEmpty() -> {
                TimerRing(1f, smooth = false) {
                    Text(formatClock(settings.durationMin * 60_000L), fontSize = if (settings.durationMin >= 60) 52.sp else 64.sp, fontWeight = FontWeight.Light)
                    Text("minutes", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(28.dp))
                DurationPicker(settings, update)
                Spacer(Modifier.height(18.dp))
                BeginButton("Begin") { start(settings.durationMin) }
                Spacer(Modifier.height(20.dp))
                SummaryCard(settings, openSettings)
            }
            timers.size == 1 -> {
                BigTimer(timers[0], now, settings, onAgain = { TimerEngine.dismiss(ctx, timers[0].id); start(timers[0].minutes) })
                Spacer(Modifier.height(20.dp))
                AddAnother(settings, update, adding, canAdd, onToggle = { adding = it }, onStart = start)
            }
            else -> {
                val activeN = timers.count { it.active }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (activeN == 1) "1 timer running" else "$activeN timers running",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (doneCount > 0) {
                        TextButton(onClick = { timers.filter { it.status == TimerState.DONE }.forEach { TimerEngine.dismiss(ctx, it.id) } }) {
                            Text("Clear finished")
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    timers.forEach { TimerCard(it, now) }
                }
                Spacer(Modifier.height(16.dp))
                AddAnother(settings, update, adding, canAdd, onToggle = { adding = it }, onStart = start)
            }
        }

        Spacer(Modifier.height(20.dp))
        StatsRow(stats)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun BeginButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().height(62.dp), shape = CircleShape) {
        Icon(Icons.Filled.PlayArrow, null, Modifier.size(28.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 19.sp, fontWeight = FontWeight.Medium)
    }
}

/** Quick-time buttons plus − / Custom / +. */
@Composable
fun DurationPicker(settings: Settings, update: (Settings) -> Unit) {
    var showCustom by remember { mutableStateOf(false) }
    PresetGrid(settings, update)
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = { update(settings.copy(durationMin = (settings.durationMin - 1).coerceAtLeast(1))) }) {
            Text("−", fontSize = 22.sp)
        }
        TextButton(onClick = { showCustom = true }) {
            Text(
                if (settings.durationMin in settings.presets) "Custom time" else "Custom · ${settings.durationMin} min",
                fontSize = 16.sp,
            )
        }
        FilledTonalIconButton(onClick = { update(settings.copy(durationMin = (settings.durationMin + 1).coerceAtMost(180))) }) {
            Text("+", fontSize = 22.sp)
        }
    }

    if (showCustom) {
        var saveAsButton by remember { mutableStateOf(false) }
        MinutesDialog(
            title = "Custom duration",
            initial = settings.durationMin,
            confirmLabel = "Set",
            extra = { m ->
                val canSave = m !in settings.presets && settings.presets.size < MAX_PRESETS
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = canSave) { saveAsButton = !saveAsButton },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = saveAsButton && canSave, onCheckedChange = null, enabled = canSave, modifier = Modifier.padding(8.dp))
                    Text(
                        if (m in settings.presets) "$m min is already a quick button" else "Also save as a quick button",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            onConfirm = { m ->
                val presets = if (saveAsButton && settings.presets.size < MAX_PRESETS) (settings.presets + m).distinct().sorted() else settings.presets
                update(settings.copy(durationMin = m, presets = presets))
                showCustom = false
            },
            onDismiss = { showCustom = false },
        )
    }
}

/** "Add another timer": a button that opens the duration picker for a timer running alongside the others. */
@Composable
private fun AddAnother(
    settings: Settings,
    update: (Settings) -> Unit,
    adding: Boolean,
    canAdd: Boolean,
    onToggle: (Boolean) -> Unit,
    onStart: (Int) -> Unit,
) {
    if (!canAdd) {
        Text(
            "Up to ${TimerEngine.MAX_TIMERS} timers can run at once.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    AnimatedVisibility(visible = !adding, enter = fadeIn(), exit = fadeOut()) {
        OutlinedButton(onClick = { onToggle(true) }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = CircleShape) {
            Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text("Add another timer", fontSize = 16.sp)
        }
    }
    AnimatedVisibility(visible = adding, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("New timer", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = { onToggle(false) }) { Icon(Icons.Filled.Close, "Cancel") }
                }
                Spacer(Modifier.height(8.dp))
                DurationPicker(settings, update)
                Spacer(Modifier.height(14.dp))
                BeginButton("Start ${settings.durationMin} min timer") { onStart(settings.durationMin) }
                Spacer(Modifier.height(6.dp))
                Text(
                    "It runs alongside the others and rings on its own.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** A single timer shown large, with its controls. */
@Composable
private fun BigTimer(t: TimerState, now: Long, settings: Settings, onAgain: () -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val running = t.status == TimerState.RUNNING
    val el = t.elapsed(now)
    when {
        t.status == TimerState.DONE -> TimerRing(0f, smooth = false) {
            Icon(AppIcons.Lotus, null, tint = cs.primary, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(8.dp))
            Text("ಮುಕ್ತಾಯ", style = MaterialTheme.typography.headlineSmall)
            Text("${t.minutes} min complete", style = MaterialTheme.typography.titleSmall, color = cs.onSurfaceVariant)
        }
        el < 0 -> TimerRing(1f, smooth = false) {
            Text("Get ready", style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant)
            Text(formatClock(-el), fontSize = 64.sp, fontWeight = FontWeight.Light)
            Text("settle in, close your eyes", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        else -> {
            val rem = t.remaining(now)
            val marks = t.noteOffsets.map { it.toFloat() / t.totalMs.coerceAtLeast(1) }
            TimerRing(rem.toFloat() / t.totalMs.coerceAtLeast(1), smooth = running, marks = marks) {
                Text(formatClock(rem), fontSize = if (rem >= 3_600_000) 52.sp else 64.sp, fontWeight = FontWeight.Light)
                Text(
                    if (running) "of ${t.minutes} min" else "Paused",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (running) cs.onSurfaceVariant else cs.primary,
                )
                val next = t.nextNote(now)
                if (running && next != null) {
                    Text(
                        "focus note at ${clockTime(t.startAt + next)}",
                        Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(28.dp))
    if (t.status == TimerState.DONE) {
        Card(colors = CardDefaults.cardColors(containerColor = cs.primaryContainer), shape = RoundedCornerShape(20.dp)) {
            Text(
                Kannada.message(settings.message, t.minutes),
                Modifier.padding(20.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = cs.onPrimaryContainer,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { TimerEngine.dismiss(ctx, t.id) }, Modifier.weight(1f).height(56.dp), shape = CircleShape) { Text("Done") }
            OutlinedButton(onClick = onAgain, Modifier.weight(1f).height(56.dp), shape = CircleShape) { Text("Sit again") }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (running) {
                FilledTonalButton(onClick = { TimerEngine.pause(ctx, t.id) }, Modifier.weight(1f).height(60.dp), shape = CircleShape) {
                    Icon(AppIcons.Pause, null); Spacer(Modifier.width(8.dp)); Text("Pause", fontSize = 17.sp)
                }
            } else {
                Button(onClick = { TimerEngine.resume(ctx, t.id) }, Modifier.weight(1f).height(60.dp), shape = CircleShape) {
                    Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text("Resume", fontSize = 17.sp)
                }
            }
            OutlinedButton(onClick = { TimerEngine.stop(ctx, t.id) }, Modifier.weight(1f).height(60.dp), shape = CircleShape) {
                Icon(AppIcons.Stop, null); Spacer(Modifier.width(8.dp)); Text("End", fontSize = 17.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "You can lock your phone. The bell will ring on time.",
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** One timer among several: small ring, time left, and its own buttons. */
@Composable
private fun TimerCard(t: TimerState, now: Long) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val done = t.status == TimerState.DONE
    val running = t.status == TimerState.RUNNING
    val el = t.elapsed(now)
    val rem = t.remaining(now)
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = if (done) cs.primaryContainer else cs.surfaceContainer),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TimerRing(
                progress = if (done) 0f else if (el < 0) 1f else rem.toFloat() / t.totalMs.coerceAtLeast(1),
                smooth = running && el >= 0,
                size = 64.dp,
                stroke = 5.dp,
            ) {
                if (done) Icon(AppIcons.Lotus, null, tint = cs.primary, modifier = Modifier.size(24.dp))
                else {
                    Text("${t.minutes}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("min", fontSize = 10.sp, color = cs.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                when {
                    done -> {
                        Text("ಮುಕ್ತಾಯ", style = MaterialTheme.typography.titleLarge, color = cs.onPrimaryContainer)
                        Text("${t.minutes} min complete", style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer)
                    }
                    el < 0 -> {
                        Text(formatClock(-el), fontSize = 30.sp, fontWeight = FontWeight.Light)
                        Text("Get ready", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    else -> {
                        Text(formatClock(rem), fontSize = 30.sp, fontWeight = FontWeight.Light)
                        Text(
                            if (running) "Bell at ${clockTime(t.endAt)}" else "Paused",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (running) cs.onSurfaceVariant else cs.primary,
                        )
                    }
                }
            }
            if (done) {
                TextButton(onClick = { TimerEngine.dismiss(ctx, t.id) }) { Text("Dismiss") }
            } else {
                if (running) {
                    FilledTonalIconButton(onClick = { TimerEngine.pause(ctx, t.id) }) { Icon(AppIcons.Pause, "Pause") }
                } else {
                    FilledTonalIconButton(onClick = { TimerEngine.resume(ctx, t.id) }) { Icon(Icons.Filled.PlayArrow, "Resume") }
                }
                IconButton(onClick = { TimerEngine.stop(ctx, t.id) }) { Icon(AppIcons.Stop, "End") }
            }
        }
    }
}

/** Pick a number of minutes (1–180) with a slider, −/+ and shortcuts. */
@Composable
fun MinutesDialog(
    title: String,
    initial: Int,
    confirmLabel: String,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: (Int) -> Boolean = { true },
    extra: @Composable (Int) -> Unit = {},
) {
    var v by remember { mutableIntStateOf(initial.coerceIn(1, 180)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(onClick = { v = (v - 1).coerceAtLeast(1) }) { Text("−", fontSize = 22.sp) }
                    Text("$v min", Modifier.padding(horizontal = 16.dp), fontSize = 40.sp, fontWeight = FontWeight.Light)
                    FilledTonalIconButton(onClick = { v = (v + 1).coerceAtMost(180) }) { Text("+", fontSize = 22.sp) }
                }
                Slider(value = v.toFloat(), onValueChange = { v = it.roundToInt() }, valueRange = 1f..180f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(25, 45, 60, 90).forEach { m ->
                        OutlinedButton(onClick = { v = m }, contentPadding = ButtonDefaults.TextButtonContentPadding) { Text("$m") }
                    }
                }
                extra(v)
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(v) }, enabled = confirmEnabled(v)) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * The quick-time buttons. Tap to choose a time, "+" to add a new button,
 * press and hold any button to enter edit mode, where tapping a button removes it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PresetGrid(settings: Settings, update: (Settings) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    val presets = settings.presets
    val haptics = LocalHapticFeedback.current

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 10.dp
        val cell = (maxWidth - gap * 4) / 5
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            maxItemsInEachRow = 5,
        ) {
            presets.forEach { m ->
                PresetButton(
                    minutes = m,
                    selected = !editing && settings.durationMin == m,
                    editing = editing,
                    modifier = Modifier.size(cell),
                    onClick = {
                        if (editing) update(settings.copy(presets = presets - m))
                        else update(settings.copy(durationMin = m))
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        editing = true
                    },
                )
            }
            if (!editing && presets.size < MAX_PRESETS) AddPresetButton(Modifier.size(cell)) { showAdd = true }
        }
    }

    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (editing) {
            Text(
                "Tap a button to remove it",
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            if (presets != DEFAULT_PRESETS) {
                TextButton(onClick = { update(settings.copy(presets = DEFAULT_PRESETS)) }) { Text("Reset") }
            }
            TextButton(onClick = { editing = false }) { Text("Done", fontWeight = FontWeight.SemiBold) }
        } else {
            Text(
                if (presets.isEmpty()) "Tap + to add your own quick times"
                else "Tap + to add · press and hold a button to remove",
                Modifier.weight(1f).padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }

    if (showAdd) {
        MinutesDialog(
            title = "Add a quick button",
            initial = settings.durationMin,
            confirmLabel = "Add",
            confirmEnabled = { it !in presets },
            extra = { m ->
                if (m in presets) {
                    Text(
                        "$m min is already a button",
                        Modifier.padding(top = 10.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            onConfirm = { m ->
                update(settings.copy(presets = (presets + m).distinct().sorted(), durationMin = m))
                showAdd = false
            },
            onDismiss = { showAdd = false },
        )
    }
}

@Composable
fun TimerRing(
    progress: Float,
    smooth: Boolean,
    size: Dp = 272.dp,
    stroke: Dp = 9.dp,
    /** Points (fraction of the timer that has passed, 0..1) where a focus note is spoken. */
    marks: List<Float> = emptyList(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val markColor = MaterialTheme.colorScheme.onSurface
    val p by animateFloatAsState(
        progress.coerceIn(0f, 1f),
        animationSpec = tween(if (smooth) 1000 else 450, easing = LinearEasing),
        label = "ring",
    )
    val track = MaterialTheme.colorScheme.surfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            val inset = w / 2 + w * 0.9f
            val arc = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(w))
            drawArc(accent, -90f, 360f * p, false, Offset(inset, inset), arc, style = Stroke(w, cap = StrokeCap.Round))
            if (p > 0.002f) {
                val a = Math.toRadians((-90.0 + 360.0 * p))
                val r = arc.width / 2
                drawCircle(accent, w * 0.95f, Offset(center.x + r * cos(a).toFloat(), center.y + r * sin(a).toFloat()))
            }
            // the ring empties clockwise from the top, so "f of the time passed" sits at 1 - f
            marks.forEach { f ->
                val a = Math.toRadians(-90.0 + 360.0 * (1 - f))
                val r = arc.width / 2
                drawCircle(
                    markColor.copy(alpha = if (1 - f < p) 0.9f else 0.35f), w * 0.42f,
                    Offset(center.x + r * cos(a).toFloat(), center.y + r * sin(a).toFloat()),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PresetButton(
    minutes: Int,
    selected: Boolean,
    editing: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val bg = if (selected) cs.primary else cs.surfaceVariant
    val fg = if (selected) cs.onPrimary else cs.onSurface
    Box(
        modifier
            .clip(CircleShape)
            .background(bg)
            .then(if (editing) Modifier.border(2.dp, cs.error, CircleShape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onClickLabel = if (editing) "Remove" else "Choose"),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$minutes", color = fg, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            if (editing) Text("✕", color = cs.error, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            else Text("min", color = fg.copy(alpha = 0.75f), fontSize = 11.sp)
        }
    }
}

@Composable
fun AddPresetButton(modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier.clip(CircleShape).border(1.5.dp, cs.primary.copy(alpha = 0.7f), CircleShape).clickable(onClickLabel = "Add a quick button", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("+", color = cs.primary, fontSize = 24.sp, fontWeight = FontWeight.Light)
            Text("add", color = cs.primary, fontSize = 11.sp)
        }
    }
}

@Composable
fun SummaryCard(s: Settings, openSettings: () -> Unit) {
    Card(
        onClick = openSettings,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            SummaryLine("At the end", s.endSound.label)
            SummaryLine("Bell", s.bellTone.label)
            SummaryLine("Preparation", if (s.prepSec == 0) "Off" else "${s.prepSec} s")
            SummaryLine("Interval bell", if (s.intervalMin == 0) "Off" else "Every ${s.intervalMin} min")
            Text(
                "Tap to customise",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun StatsRow(st: Stats.Summary) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile("Today", "${st.todayMin} min", Modifier.weight(1f))
        StatTile("Streak", "${st.streak} ${if (st.streak == 1) "day" else "days"}", Modifier.weight(1f))
        StatTile("Total", "${st.totalMin} min", Modifier.weight(1f))
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(vertical = 12.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
