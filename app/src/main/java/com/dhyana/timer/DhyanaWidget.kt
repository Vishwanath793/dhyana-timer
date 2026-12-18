package com.dhyana.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.ZoneId

/**
 * Home-screen widget: "beep and go". Set a time with − / + (or tap a quick time) and the session
 * starts at once, with the bell and voice set in the app. While a session runs it shows the
 * countdown with Pause and End.
 *
 * It picks one of three layouts to fill the space it is given: small (2x2), medium (4x2) and
 * large (4x3 and up).
 *
 * Battery: the widget never ticks. The countdown is a Chronometer drawn by the launcher, and the
 * widget is redrawn only when a timer, the settings or the statistics change (plus once after
 * midnight, on a non-waking alarm, so "today" resets).
 */
class DhyanaWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = refresh(ctx)

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: Bundle) =
        refresh(ctx)

    override fun onDisabled(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java).cancel(midnightPi(ctx))
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            ACTION_START -> {
                val st = SettingsStore.load(ctx)
                val minutes = intent.getIntExtra(EXTRA_MINUTES, st.durationMin)
                if (minutes in 1..180) {
                    // clear finished sessions first, like "Sit again" in the app
                    TimerStore.load(ctx).filter { it.status == TimerState.DONE }.forEach { TimerEngine.dismiss(ctx, it.id) }
                    TimerEngine.start(ctx, st, minutes)
                }
            }
            ACTION_ADJUST -> {
                val st = SettingsStore.load(ctx)
                val m = adjust(st.durationMin, intent.getIntExtra(EXTRA_OP, 0))
                if (m != st.durationMin) SettingsStore.save(ctx, st.copy(durationMin = m)) // redraws the widget
            }
            else -> super.onReceive(ctx, intent)
        }
    }

    companion object {
        private const val ACTION_START = "com.dhyana.timer.WIDGET_START"
        private const val ACTION_ADJUST = "com.dhyana.timer.WIDGET_ADJUST"
        private const val EXTRA_MINUTES = "min"
        private const val EXTRA_OP = "op"

        // − / + on the small and medium widget move along these steps
        private const val OP_DOWN = -100
        private const val OP_UP = 100
        private val STEPS = (1..10) + (15..60 step 5) + (75..180 step 15)

        private val PRESET_IDS = intArrayOf(
            R.id.w_p1, R.id.w_p2, R.id.w_p3, R.id.w_p4, R.id.w_p5,
            R.id.w_p6, R.id.w_p7, R.id.w_p8, R.id.w_p9, R.id.w_p10,
        )

        /** Rows for the other running timers on the large widget: row, label, countdown, paused text. */
        private val ROWS = arrayOf(
            intArrayOf(R.id.w_r1, R.id.w_r1_l, R.id.w_r1_c, R.id.w_r1_p),
            intArrayOf(R.id.w_r2, R.id.w_r2_l, R.id.w_r2_c, R.id.w_r2_p),
            intArrayOf(R.id.w_r3, R.id.w_r3_l, R.id.w_r3_c, R.id.w_r3_p),
            intArrayOf(R.id.w_r4, R.id.w_r4_l, R.id.w_r4_c, R.id.w_r4_p),
        )

        /** New session length after a − / + tap. [op] is a fine step (±1, ±5) or [OP_DOWN] / [OP_UP]. */
        private fun adjust(m: Int, op: Int): Int = when (op) {
            OP_UP -> STEPS.firstOrNull { it > m } ?: 180
            OP_DOWN -> STEPS.lastOrNull { it < m } ?: 1
            else -> m + op
        }.coerceIn(1, 180)

        private enum class Size(val layout: Int) {
            SMALL(R.layout.widget_small), MEDIUM(R.layout.widget_medium), LARGE(R.layout.widget_large)
        }

        private class Colors(val bg: Int, val accent: Int, val onAccent: Int, val text: Int, val muted: Int, val light: Boolean)

        /** Same palette as the app (ui/Theme.kt). */
        private fun colorsFor(t: AppTheme) = when (t) {
            AppTheme.NIGHT -> Colors(0xFF0F0F12.toInt(), 0xFFE8B86D.toInt(), 0xFF2A1C05.toInt(), 0xFFEDE6DA.toInt(), 0xFFA39C91.toInt(), false)
            AppTheme.MIDNIGHT -> Colors(0xFF111833.toInt(), 0xFFA9B9FF.toInt(), 0xFF0F1A4A.toInt(), 0xFFE6E9F7.toInt(), 0xFF9AA2C4.toInt(), false)
            AppTheme.FOREST -> Colors(0xFF0F1F17.toInt(), 0xFF93D6AC.toInt(), 0xFF07301A.toInt(), 0xFFE3F0E7.toInt(), 0xFF98B3A2.toInt(), false)
            AppTheme.DAWN -> Colors(0xFFFBF6EE.toInt(), 0xFFB0621C.toInt(), 0xFFFFFFFF.toInt(), 0xFF2E241B.toInt(), 0xFF7A6B5B.toInt(), true)
        }

        /** Redraws every placed widget. Cheap; does nothing if none is on the home screen. */
        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx) ?: return
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, DhyanaWidget::class.java))
            if (ids.isEmpty()) return
            if (Build.VERSION.SDK_INT >= 31) {
                // the launcher picks the biggest layout that fits, and switches as the widget is resized
                val views = RemoteViews(
                    mapOf(
                        SizeF(110f, 110f) to build(ctx, Size.SMALL),
                        SizeF(250f, 140f) to build(ctx, Size.MEDIUM),
                        SizeF(250f, 280f) to build(ctx, Size.LARGE),
                    ),
                )
                mgr.updateAppWidget(ids, views)
            } else {
                ids.forEach { id -> mgr.updateAppWidget(id, build(ctx, sizeFor(mgr.getAppWidgetOptions(id)))) }
            }
            scheduleMidnight(ctx)
        }

        /** Android 8–11: pick the layout from the widget's portrait size. */
        private fun sizeFor(o: Bundle): Size {
            val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 140)
            return when {
                w < 250 || h < 140 -> Size.SMALL
                h >= 280 -> Size.LARGE
                else -> Size.MEDIUM
            }
        }

        private fun build(ctx: Context, size: Size): RemoteViews {
            val st = SettingsStore.load(ctx)
            val c = colorsFor(st.theme)
            val v = RemoteViews(ctx.packageName, size.layout)
            val pill = if (c.light) R.drawable.widget_pill_light else R.drawable.widget_pill_dark

            v.setInt(R.id.w_bg, "setColorFilter", c.bg)
            v.setInt(R.id.w_lotus, "setColorFilter", c.accent)
            v.setTextColor(R.id.w_title, c.text)
            v.setTextColor(R.id.w_info, c.muted)
            v.setOnClickPendingIntent(R.id.w_header, Notifier.openAppPi(ctx))

            fun soft(id: Int) {
                v.setInt(id, "setBackgroundResource", pill)
                v.setTextColor(id, c.text)
            }
            fun main(id: Int) {
                // accent tint needs Android 12+; older phones keep the layout's default
                if (Build.VERSION.SDK_INT >= 31) {
                    v.setColorStateList(id, "setBackgroundTintList", ColorStateList.valueOf(c.accent))
                    v.setTextColor(id, c.onAccent)
                }
            }

            val now = System.currentTimeMillis()
            val active = TimerStore.load(ctx).filter { it.active }
            val t = active.minByOrNull { it.remaining(now) }

            if (t == null) {
                v.setViewVisibility(R.id.w_idle, View.VISIBLE)
                v.setViewVisibility(R.id.w_running, View.GONE)
                v.setTextViewText(R.id.w_title, "ಧ್ಯಾನ")
                v.setTextViewText(R.id.w_info, if (size == Size.SMALL) "ಧ್ಯಾನ" else statsLine(ctx))

                // the chosen time; tap it to set an exact time in the app
                v.setTextViewText(R.id.w_time, minutesText(st.durationMin))
                v.setTextColor(R.id.w_time, c.text)
                v.setOnClickPendingIntent(R.id.w_time, Notifier.openAppPi(ctx))

                listOf(
                    R.id.w_minus to OP_DOWN, R.id.w_plus to OP_UP,
                    R.id.w_minus5 to -5, R.id.w_minus1 to -1, R.id.w_plus1 to 1, R.id.w_plus5 to 5,
                ).forEach { (id, op) ->
                    soft(id)
                    v.setOnClickPendingIntent(id, adjustPi(ctx, op))
                }

                main(R.id.w_begin)
                v.setOnClickPendingIntent(R.id.w_begin, startPi(ctx, null))

                // the large widget shows two rows of quick times, the others one
                val all = st.presets.ifEmpty { DEFAULT_PRESETS }
                val presets = all.take(if (size == Size.LARGE) PRESET_IDS.size else 5)
                v.setViewVisibility(R.id.w_prow2, if (size == Size.LARGE && all.size > 5) View.VISIBLE else View.GONE)
                PRESET_IDS.forEachIndexed { i, id ->
                    val m = presets.getOrNull(i)
                    if (m == null) {
                        v.setViewVisibility(id, View.GONE)
                    } else {
                        v.setViewVisibility(id, View.VISIBLE)
                        v.setTextViewText(id, "$m min")
                        soft(id)
                        v.setOnClickPendingIntent(id, startPi(ctx, m))
                    }
                }
                return v
            }

            v.setViewVisibility(R.id.w_idle, View.GONE)
            v.setViewVisibility(R.id.w_running, View.VISIBLE)
            v.setTextViewText(R.id.w_title, "ಧ್ಯಾನ · ${t.minutes} min")
            val more = if (active.size > 1) " · +${active.size - 1}" else ""
            val preparing = t.status == TimerState.RUNNING && t.lastFired < 0 && now < t.startAt

            if (t.status == TimerState.PAUSED) {
                v.setTextViewText(R.id.w_info, "Paused$more")
                v.setViewVisibility(R.id.w_chrono, View.GONE)
                v.setViewVisibility(R.id.w_paused, View.VISIBLE)
                v.setTextViewText(R.id.w_paused, formatClock(t.remaining(now)))
                v.setTextColor(R.id.w_paused, c.muted)
                v.setTextViewText(R.id.w_pause, "Resume")
                v.setOnClickPendingIntent(R.id.w_pause, TimerEngine.controlPi(ctx, TimerEngine.ACTION_RESUME, t, 1))
            } else {
                // count down to the start of the session while getting ready, then to the bell
                val target = if (preparing) t.startAt else t.endAt
                v.setTextViewText(R.id.w_info, (if (preparing) "Get ready" else "Bell at ${clockTime(t.endAt)}") + more)
                v.setViewVisibility(R.id.w_paused, View.GONE)
                v.setViewVisibility(R.id.w_chrono, View.VISIBLE)
                v.setChronometer(R.id.w_chrono, SystemClock.elapsedRealtime() + (target - now), null, true)
                v.setChronometerCountDown(R.id.w_chrono, true)
                v.setTextColor(R.id.w_chrono, c.text)
                v.setTextViewText(R.id.w_pause, "Pause")
                v.setOnClickPendingIntent(R.id.w_pause, TimerEngine.controlPi(ctx, TimerEngine.ACTION_PAUSE, t, 0))
            }
            // next focus note (if any) and how many more timers run
            val note = t.nextNote(now)
            v.setTextColor(R.id.w_extra, c.muted)
            v.setTextViewText(
                R.id.w_extra,
                when {
                    t.status == TimerState.PAUSED -> "Paused · ${t.minutes} min timer"
                    note != null -> "Next focus note at ${clockTime(t.startAt + note)}"
                    else -> "${t.minutes} min timer"
                },
            )

            // the other running timers, each with its own live countdown
            val others = active.filter { it.id != t.id }.sortedBy { it.remaining(now) }.take(ROWS.size)
            ROWS.forEachIndexed { i, ids ->
                val o = others.getOrNull(i)
                if (o == null) {
                    v.setViewVisibility(ids[0], View.GONE)
                    return@forEachIndexed
                }
                v.setViewVisibility(ids[0], View.VISIBLE)
                v.setInt(ids[0], "setBackgroundResource", pill)
                v.setOnClickPendingIntent(ids[0], Notifier.openAppPi(ctx))
                v.setTextColor(ids[1], c.text)
                v.setTextColor(ids[2], c.accent)
                v.setTextColor(ids[3], c.muted)
                v.setTextViewText(ids[1], "${o.minutes} min")
                if (o.status == TimerState.PAUSED) {
                    v.setViewVisibility(ids[2], View.GONE)
                    v.setViewVisibility(ids[3], View.VISIBLE)
                    v.setTextViewText(ids[3], "Paused · ${formatClock(o.remaining(now))}")
                } else {
                    val prep = o.lastFired < 0 && now < o.startAt
                    val target = if (prep) o.startAt else o.endAt
                    v.setViewVisibility(ids[3], View.GONE)
                    v.setViewVisibility(ids[2], View.VISIBLE)
                    v.setChronometer(ids[2], SystemClock.elapsedRealtime() + (target - now), null, true)
                    v.setChronometerCountDown(ids[2], true)
                }
            }
            main(R.id.w_pause)
            soft(R.id.w_end)
            v.setOnClickPendingIntent(R.id.w_end, TimerEngine.controlPi(ctx, TimerEngine.ACTION_STOP, t, 2))
            return v
        }

        /** "20 min" with a smaller "min". */
        private fun minutesText(m: Int): CharSequence {
            val s = SpannableString("$m min")
            s.setSpan(RelativeSizeSpan(0.45f), "$m".length, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            return s
        }

        private fun statsLine(ctx: Context): String {
            val s = Stats.load(ctx)
            val parts = buildList {
                if (s.todayMin > 0) add("${s.todayMin} min today")
                if (s.streak > 1) add("🔥 ${s.streak} days")
            }
            return if (parts.isEmpty()) "Set a time and sit" else parts.joinToString(" · ")
        }

        /** Starts a session of [minutes], or of the time set on the widget when null. */
        private fun startPi(ctx: Context, minutes: Int?): PendingIntent {
            val i = Intent(ctx, DhyanaWidget::class.java).setAction(ACTION_START)
            if (minutes != null) i.putExtra(EXTRA_MINUTES, minutes)
            return PendingIntent.getBroadcast(
                ctx, 5000 + (minutes ?: 0), i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun adjustPi(ctx: Context, op: Int): PendingIntent = PendingIntent.getBroadcast(
            ctx, 6000 + op,
            Intent(ctx, DhyanaWidget::class.java).setAction(ACTION_ADJUST).putExtra(EXTRA_OP, op),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun midnightPi(ctx: Context): PendingIntent {
            val ids = AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, DhyanaWidget::class.java))
            return PendingIntent.getBroadcast(
                ctx, 4999,
                Intent(ctx, DhyanaWidget::class.java)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        /** Non-waking: runs the next time the phone is awake after midnight, so it costs no battery. */
        private fun scheduleMidnight(ctx: Context) {
            val zone = ZoneId.systemDefault()
            val at = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() + 60_000
            ctx.getSystemService(AlarmManager::class.java).set(AlarmManager.RTC, at, midnightPi(ctx))
        }
    }
}
