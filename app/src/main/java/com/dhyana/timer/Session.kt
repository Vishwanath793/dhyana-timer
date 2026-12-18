package com.dhyana.timer

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** One countdown. Several can run at the same time. */
data class TimerState(
    val id: Long,
    val status: Int,
    val minutes: Int,
    val totalMs: Long,
    /** Wall-clock time the countdown itself begins (after any preparation time). */
    val startAt: Long,
    val pausedElapsed: Long = 0,
    val intervalMs: Long = 0,
    /** Whether an event fires at offset 0 (start bell, or end of preparation). */
    val startEvent: Boolean = false,
    val startBell: Boolean = false,
    /** Offset (ms into the countdown) of the last bell already handled. */
    val lastFired: Long = 0,
    /** Focus notes: the timer is split into this many parts and a note is spoken at each mark (0 = none). */
    val noteParts: Int = 0,
) {
    val noteOffsets: List<Long> get() = FocusNotes.offsets(totalMs, noteParts)

    /** Offset of the next focus note still to come, or null. */
    fun nextNote(now: Long): Long? {
        val from = maxOf(lastFired, elapsed(now))
        return noteOffsets.firstOrNull { it > from }
    }

    /** Milliseconds since the countdown began; negative while preparing. */
    fun elapsed(now: Long) = when (status) {
        PAUSED -> pausedElapsed
        DONE -> totalMs
        else -> now - startAt
    }
    fun remaining(now: Long) = (totalMs - elapsed(now)).coerceIn(0, totalMs)
    val endAt get() = startAt + totalMs
    val active get() = status == RUNNING || status == PAUSED

    /** Stable notification id for this timer. */
    val notifId get() = 1000 + (id % 1_000_000).toInt()

    companion object {
        const val RUNNING = 1
        const val PAUSED = 2
        const val DONE = 3
    }
}

object TimerStore {
    fun prefs(ctx: Context) = ctx.getSharedPreferences("timers", Context.MODE_PRIVATE)

    fun load(ctx: Context): List<TimerState> {
        val raw = prefs(ctx).getString("list", null) ?: return emptyList()
        return runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                TimerState(
                    id = o.getLong("id"),
                    status = o.getInt("status"),
                    minutes = o.getInt("minutes"),
                    totalMs = o.getLong("totalMs"),
                    startAt = o.getLong("startAt"),
                    pausedElapsed = o.optLong("pausedElapsed"),
                    intervalMs = o.optLong("intervalMs"),
                    startEvent = o.optBoolean("startEvent"),
                    startBell = o.optBoolean("startBell"),
                    lastFired = o.optLong("lastFired"),
                    noteParts = o.optInt("noteParts"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(ctx: Context, list: List<TimerState>) {
        val a = JSONArray()
        list.forEach { t ->
            a.put(
                JSONObject()
                    .put("id", t.id).put("status", t.status).put("minutes", t.minutes)
                    .put("totalMs", t.totalMs).put("startAt", t.startAt)
                    .put("pausedElapsed", t.pausedElapsed).put("intervalMs", t.intervalMs)
                    .put("startEvent", t.startEvent).put("startBell", t.startBell)
                    .put("lastFired", t.lastFired).put("noteParts", t.noteParts),
            )
        }
        prefs(ctx).edit().putString("list", a.toString()).apply()
        DhyanaWidget.refresh(ctx)
    }
}

/**
 * Battery design: nothing ticks in the background. However many timers are running, exactly
 * one system alarm is pending: the next bell of any timer. When it fires, a short-lived service
 * plays the sound and the next alarm is set. The on-screen countdown only runs while visible,
 * and the notification countdowns are drawn by Android itself.
 */
object TimerEngine {
    const val KIND_START = 1
    const val KIND_INTERVAL = 2
    const val KIND_END = 3
    const val KIND_TEST = 4
    const val KIND_PREVIEW_BELL = 5
    const val KIND_NOTE = 6

    const val MAX_TIMERS = 5

    const val ACTION_FIRE = "com.dhyana.timer.FIRE"
    const val ACTION_PAUSE = "com.dhyana.timer.PAUSE"
    const val ACTION_RESUME = "com.dhyana.timer.RESUME"
    const val ACTION_STOP = "com.dhyana.timer.STOP"
    const val EXTRA_TIMER = "tid"

    fun canStartMore(list: List<TimerState>) = list.count { it.active } < MAX_TIMERS

    /** Starts a new countdown of [minutes] alongside any already running. */
    fun start(ctx: Context, st: Settings, minutes: Int = st.durationMin) {
        val list = TimerStore.load(ctx)
        if (!canStartMore(list)) return
        val now = System.currentTimeMillis()
        val prepMs = st.prepSec * 1000L
        val t = TimerState(
            id = maxOf(now, (list.maxOfOrNull { it.id } ?: 0) + 1),
            status = TimerState.RUNNING,
            minutes = minutes,
            totalMs = minutes * 60_000L,
            startAt = now + prepMs,
            intervalMs = st.intervalMin * 60_000L,
            startEvent = st.startBell || prepMs > 0,
            startBell = st.startBell,
            lastFired = if (prepMs > 0) -prepMs else 0L,
            noteParts = FocusNotes.partsFor(st, minutes),
        )
        val all = list + t
        TimerStore.save(ctx, all)
        if (st.dnd) Dnd.enter(ctx)
        if (prepMs == 0L && st.startBell) ChimeService.play(ctx, KIND_START, minutes)
        reschedule(ctx, all)
        Notifier.timer(ctx, t)
    }

    private fun change(ctx: Context, id: Long, f: (TimerState) -> TimerState?) {
        val list = TimerStore.load(ctx)
        val old = list.firstOrNull { it.id == id } ?: return
        val new = f(old)
        val all = if (new == null) list.filter { it.id != id } else list.map { if (it.id == id) new else it }
        TimerStore.save(ctx, all)
        reschedule(ctx, all)
        if (new == null) Notifier.cancel(ctx, old) else Notifier.timer(ctx, new)
        if (all.none { it.active }) Dnd.exit(ctx)
    }

    fun pause(ctx: Context, id: Long) = change(ctx, id) {
        if (it.status != TimerState.RUNNING) it
        else it.copy(status = TimerState.PAUSED, pausedElapsed = System.currentTimeMillis() - it.startAt)
    }

    fun resume(ctx: Context, id: Long) = change(ctx, id) {
        if (it.status != TimerState.PAUSED) it
        else it.copy(status = TimerState.RUNNING, startAt = System.currentTimeMillis() - it.pausedElapsed)
    }

    /** Ends a timer early (no bell, not counted in statistics). */
    fun stop(ctx: Context, id: Long) = change(ctx, id) { null }

    /** Clears a finished timer from the screen. */
    fun dismiss(ctx: Context, id: Long) = change(ctx, id) { if (it.status == TimerState.DONE) null else it }

    /** Called by [AlarmReceiver]: plays every bell that is due, then sets the next alarm. */
    fun onFire(ctx: Context) {
        val now = System.currentTimeMillis()
        val list = TimerStore.load(ctx).toMutableList()
        for (i in list.indices) {
            var t = list[i]
            if (t.status != TimerState.RUNNING) continue
            var changed = false
            while (true) {
                val off = nextOffset(t, t.lastFired)
                val at = t.startAt + off
                if (at > now + 1500) break
                t = t.copy(lastFired = off)
                changed = true
                if (off >= t.totalMs) {
                    t = t.copy(status = TimerState.DONE)
                    Stats.add(ctx, t.minutes)
                    ChimeService.play(ctx, KIND_END, t.minutes)
                    break
                }
                // a bell that is long overdue (phone was off) is skipped rather than played late
                if (now - at < 30_000) {
                    if (off == 0L) {
                        if (t.startBell) ChimeService.play(ctx, KIND_START, t.minutes)
                    } else if (off in t.noteOffsets) {
                        // a focus note replaces an interval bell that falls at the same moment
                        ChimeService.play(ctx, KIND_NOTE, t.minutes, left = FocusNotes.minutesLeft(t.totalMs, off))
                    } else {
                        ChimeService.play(ctx, KIND_INTERVAL, t.minutes)
                    }
                }
            }
            if (changed) {
                list[i] = t
                if (t.status == TimerState.DONE) Notifier.done(ctx, t) else Notifier.timer(ctx, t)
            }
        }
        TimerStore.save(ctx, list)
        if (list.none { it.active }) Dnd.exit(ctx)
        reschedule(ctx, list)
    }

    /** The first bell of [t] strictly after [after] ms into its countdown. */
    private fun nextOffset(t: TimerState, after: Long): Long {
        var best = t.totalMs
        if (t.startEvent && after < 0) best = 0L
        if (t.intervalMs > 0) {
            val k = if (after < 0) 1 else after / t.intervalMs + 1
            val x = k * t.intervalMs
            if (x in (after + 1) until best) best = x
        }
        t.noteOffsets.firstOrNull { it > after }?.let { if (it < best) best = it }
        return best
    }

    /** Points the single alarm at the earliest pending bell of any running timer. */
    private fun reschedule(ctx: Context, list: List<TimerState>) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = firePi(ctx)
        val at = list.filter { it.status == TimerState.RUNNING }
            .minOfOrNull { it.startAt + nextOffset(it, it.lastFired) }
        if (at == null) {
            am.cancel(pi); return
        }
        val canExact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        try {
            if (canExact) am.setAlarmClock(AlarmManager.AlarmClockInfo(at, Notifier.openAppPi(ctx)), pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun firePi(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 100, Intent(ctx, AlarmReceiver::class.java).setAction(ACTION_FIRE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Notification button for one timer. */
    fun controlPi(ctx: Context, action: String, t: TimerState, slot: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, t.notifId * 4 + slot,
            Intent(ctx, AlarmReceiver::class.java).setAction(action).putExtra(EXTRA_TIMER, t.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra(TimerEngine.EXTRA_TIMER, 0)
        when (intent.action) {
            TimerEngine.ACTION_FIRE -> TimerEngine.onFire(ctx)
            TimerEngine.ACTION_PAUSE -> TimerEngine.pause(ctx, id)
            TimerEngine.ACTION_RESUME -> TimerEngine.resume(ctx, id)
            TimerEngine.ACTION_STOP -> TimerEngine.stop(ctx, id)
        }
    }
}

object Stats {
    data class Summary(val sessions: Int, val totalMin: Int, val todayMin: Int, val streak: Int)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("stats", Context.MODE_PRIVATE)

    fun add(ctx: Context, minutes: Int) {
        val p = prefs(ctx)
        val today = LocalDate.now().toEpochDay()
        val last = p.getLong("lastDay", Long.MIN_VALUE)
        val streak = when (last) {
            today -> p.getInt("streak", 1)
            today - 1 -> p.getInt("streak", 0) + 1
            else -> 1
        }
        val todayMin = if (p.getLong("todayDay", Long.MIN_VALUE) == today) p.getInt("todayMin", 0) + minutes else minutes
        p.edit()
            .putInt("sessions", p.getInt("sessions", 0) + 1)
            .putInt("totalMin", p.getInt("totalMin", 0) + minutes)
            .putLong("lastDay", today).putInt("streak", streak)
            .putLong("todayDay", today).putInt("todayMin", todayMin)
            .apply()
    }

    fun load(ctx: Context): Summary {
        val p = prefs(ctx)
        val today = LocalDate.now().toEpochDay()
        val last = p.getLong("lastDay", Long.MIN_VALUE)
        return Summary(
            sessions = p.getInt("sessions", 0),
            totalMin = p.getInt("totalMin", 0),
            todayMin = if (p.getLong("todayDay", Long.MIN_VALUE) == today) p.getInt("todayMin", 0) else 0,
            streak = if (last >= today - 1) p.getInt("streak", 0) else 0,
        )
    }

    fun reset(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        DhyanaWidget.refresh(ctx)
    }
}

/** Optional Do Not Disturb while any timer runs; restores the previous mode afterwards. */
object Dnd {
    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("dnd", Context.MODE_PRIVATE)

    fun granted(ctx: Context) = nm(ctx).isNotificationPolicyAccessGranted

    fun enter(ctx: Context) {
        if (!granted(ctx)) return
        val p = prefs(ctx)
        if (p.getBoolean("active", false)) return
        val nm = nm(ctx)
        p.edit().putInt("prev", nm.currentInterruptionFilter).putBoolean("active", true).apply()
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
    }

    fun exit(ctx: Context) {
        val p = prefs(ctx)
        if (!p.getBoolean("active", false)) return
        if (granted(ctx)) {
            nm(ctx).setInterruptionFilter(p.getInt("prev", NotificationManager.INTERRUPTION_FILTER_ALL))
        }
        p.edit().putBoolean("active", false).apply()
    }
}
