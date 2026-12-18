package com.dhyana.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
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
 * Home-screen widget: "beep and go". Set a time with âˆ’ / + (or tap a quick time) and the session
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
        ctx.getSystemService(AlarmManager::class.java).apply { cancel(midnightPi(ctx)); cancel(redrawPi(ctx)) }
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

        // âˆ’ / + on the small and medium widget move along these steps
        private const val OP_DOWN = -100
        private const val OP_UP = 100
        private val STEPS = (1..10) + (15..60 step 5) + (75..180 step 15)

        private val PRESET_IDS = intArrayOf(
            R.id.w_p1, R.id.w_p2, R.id.w_p3, R.id.w_p4, R.id.w_p5,
            R.id.w_p6, R.id.w_p7, R.id.w_p8, R.id.w_p9, R.id.w_p10,
        )

        /** New session length after a âˆ’ / + tap. [op] is a fine step (Â±1, Â±5) or [OP_DOWN] / [OP_UP]. */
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
            scheduleRedraw(ctx)
        }

        /** Android 8â€“11: pick the layout from the widget's portrait size. */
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

            if (active.isEmpty()) {
                v.setViewVisibility(R.id.w_idle, View.VISIBLE)
                v.setViewVisibility(R.id.w_running, View.GONE)
                v.setTextViewText(R.id.w_title, "à²§à³à²¯à²¾à²¨")
                v.setTextViewText(R.id.w_info, if (size == Size.SMALL) "à²§à³à²¯à²¾à²¨" else statsLine(ctx))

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
            v.setTextViewText(R.id.w_title, "ಧ್ಯಾನ")
            val sorted = active.sortedBy { it.remaining(now) }
            val maxTiles = when (size) { Size.SMALL -> 2; Size.MEDIUM -> 4; Size.LARGE -> 6 }
            val shown = sorted.take(maxTiles)
            val hidden = sorted.size - shown.size
            val single = sorted.size == 1
            val big = if (single) 360 else 180

            // rings: a single timer fills the space; several share it (three to a row on the large widget)
            v.removeAllViews(R.id.w_rings)
            if (size == Size.LARGE) v.removeAllViews(R.id.w_rings2)
            val perRow = if (size == Size.LARGE) 3 else maxTiles
            shown.forEachIndexed { i, o ->
                val tile = ringTile(ctx, o, now, c, big, single)
                val row = if (size == Size.LARGE && i >= perRow) R.id.w_rings2 else R.id.w_rings
                v.addView(row, tile)
            }
            if (size == Size.LARGE) v.setViewVisibility(R.id.w_rings2, if (shown.size > perRow) View.VISIBLE else View.GONE)

            val first = shown.first()
            val preparing = first.status == TimerState.RUNNING && first.lastFired < 0 && now < first.startAt
            val moreText = if (hidden > 0) " · +$hidden more" else ""
            val summary = if (single) {
                when {
                    first.status == TimerState.PAUSED -> "Paused$moreText"
                    preparing -> "Get ready$moreText"
                    else -> "Bell at ${clockTime(first.endAt)}$moreText"
                }
            } else {
                "${sorted.size} timers$moreText"
            }
            v.setTextViewText(R.id.w_info, summary)

            // Pause / End act on the one timer; with several, a tap on a ring pauses or resumes that timer
            v.setViewVisibility(R.id.w_buttons, if (single) View.VISIBLE else View.GONE)
            if (single) {
                if (first.status == TimerState.PAUSED) {
                    v.setTextViewText(R.id.w_pause, "Resume")
                    v.setOnClickPendingIntent(R.id.w_pause, TimerEngine.controlPi(ctx, TimerEngine.ACTION_RESUME, first, 1))
                } else {
                    v.setTextViewText(R.id.w_pause, "Pause")
                    v.setOnClickPendingIntent(R.id.w_pause, TimerEngine.controlPi(ctx, TimerEngine.ACTION_PAUSE, first, 0))
                }
                main(R.id.w_pause)
                soft(R.id.w_end)
                v.setOnClickPendingIntent(R.id.w_end, TimerEngine.controlPi(ctx, TimerEngine.ACTION_STOP, first, 2))
            }

            // the line under the rings (large widget): what comes next
            val note = if (single) first.nextNote(now) else null
            v.setTextColor(R.id.w_extra, c.muted)
            v.setTextViewText(
                R.id.w_extra,
                when {
                    !single -> "Tap a ring to pause or resume it"
                    first.status == TimerState.PAUSED -> "${first.minutes} min timer paused"
                    note != null -> "Next focus note at ${clockTime(first.startAt + note)}"
                    else -> "${first.minutes} min timer"
                },
            )
            return v
        }

        /** One ring tile: progress ring, live countdown inside it and the timer length underneath. */
        private fun ringTile(ctx: Context, t: TimerState, now: Long, c: Colors, px: Int, single: Boolean): RemoteViews {
            val tile = RemoteViews(ctx.packageName, R.layout.widget_ring_tile)
            val preparing = t.status == TimerState.RUNNING && t.lastFired < 0 && now < t.startAt
            val frac = when {
                preparing -> 1f
                else -> t.remaining(now).toFloat() / t.totalMs.coerceAtLeast(1)
            }
            val marks = t.noteOffsets.map { it.toFloat() / t.totalMs.coerceAtLeast(1) }
            tile.setImageViewBitmap(R.id.w_ring, ringBitmap(px, frac, marks, c, t.status == TimerState.PAUSED))
            tile.setTextColor(R.id.w_t_label, c.muted)
            tile.setTextColor(R.id.w_t_paused, c.muted)
            tile.setTextColor(R.id.w_t_chrono, c.text)
            tile.setTextViewText(R.id.w_t_label, if (preparing) "get ready" else if (t.status == TimerState.PAUSED) "paused" else "${t.minutes} min")
            if (t.status == TimerState.PAUSED) {
                tile.setViewVisibility(R.id.w_t_chrono, View.GONE)
                tile.setViewVisibility(R.id.w_t_paused, View.VISIBLE)
                tile.setTextViewText(R.id.w_t_paused, formatClock(t.remaining(now)))
            } else {
                val target = if (preparing) t.startAt else t.endAt
                tile.setViewVisibility(R.id.w_t_paused, View.GONE)
                tile.setViewVisibility(R.id.w_t_chrono, View.VISIBLE)
                tile.setChronometer(R.id.w_t_chrono, SystemClock.elapsedRealtime() + (target - now), null, true)
                tile.setChronometerCountDown(R.id.w_t_chrono, true)
            }
            tile.setOnClickPendingIntent(
                R.id.w_tile,
                when {
                    single -> Notifier.openAppPi(ctx)
                    t.status == TimerState.PAUSED -> TimerEngine.controlPi(ctx, TimerEngine.ACTION_RESUME, t, 1)
                    else -> TimerEngine.controlPi(ctx, TimerEngine.ACTION_PAUSE, t, 0)
                },
            )
            return tile
        }

        /** The ring empties clockwise from the top as time passes; dots mark the focus notes. */
        private fun ringBitmap(px: Int, remaining: Float, marks: List<Float>, c: Colors, paused: Boolean): Bitmap {
            val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val cv = Canvas(bmp)
            val w = px * 0.075f
            val r = RectF(w * 1.5f, w * 1.5f, px - w * 1.5f, px - w * 1.5f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = w; strokeCap = Paint.Cap.ROUND }
            p.color = (c.muted and 0x00FFFFFF) or 0x40000000
            cv.drawArc(r, 0f, 360f, false, p)
            p.color = if (paused) c.muted else c.accent
            if (remaining > 0.002f) cv.drawArc(r, -90f, 360f * remaining.coerceIn(0f, 1f), false, p)
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val rad = r.width() / 2
            marks.forEach { f ->
                val a = Math.toRadians(-90.0 + 360.0 * (1 - f))
                dot.color = if (1 - f < remaining) (c.text and 0x00FFFFFF) or 0xE6000000.toInt() else (c.text and 0x00FFFFFF) or 0x59000000
                cv.drawCircle(r.centerX() + rad * Math.cos(a).toFloat(), r.centerY() + rad * Math.sin(a).toFloat(), w * 0.42f, dot)
            }
            return bmp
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
                if (s.streak > 1) add("ðŸ”¥ ${s.streak} days")
            }
            return if (parts.isEmpty()) "Set a time and sit" else parts.joinToString(" Â· ")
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

        /**
         * The rings are pictures, so they are redrawn now and then while a timer runs: every 15 s for
         * short timers, 30 s for longer ones. The alarm is non-waking (it never wakes a sleeping phone)
         * and stops as soon as nothing is running. The countdown digits are drawn by the launcher.
         */
        private fun scheduleRedraw(ctx: Context) {
            val am = ctx.getSystemService(AlarmManager::class.java)
            val running = TimerStore.load(ctx).filter { it.status == TimerState.RUNNING }
            val pi = redrawPi(ctx)
            if (running.isEmpty()) { am.cancel(pi); return }
            val every = if (running.any { it.minutes <= 10 }) 15_000L else 30_000L
            am.set(AlarmManager.RTC, System.currentTimeMillis() + every, pi)
        }

        private fun redrawPi(ctx: Context): PendingIntent {
            val ids = AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, DhyanaWidget::class.java))
            return PendingIntent.getBroadcast(
                ctx, 4998,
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
