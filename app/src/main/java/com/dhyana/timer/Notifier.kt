package com.dhyana.timer

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import java.text.DateFormat
import java.util.Date

/** One notification per timer, each with its own countdown and buttons. */
object Notifier {
    const val CH_SESSION = "session"
    const val CH_CHIME = "chime"
    const val CH_DONE = "done"
    const val ID_CHIME = 2

    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    fun ensureChannels(ctx: Context) {
        val nm = nm(ctx)
        nm.createNotificationChannel(
            NotificationChannel(CH_SESSION, "Meditation in progress", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false); setSound(null, null); enableVibration(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_CHIME, "Bell playing", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false); setSound(null, null); enableVibration(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_DONE, "Session complete", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null); enableVibration(false) // the app plays its own bell / voice
            },
        )
    }

    fun openAppPi(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun canPost(ctx: Context) =
        Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun action(ctx: Context, title: String, act: String, t: TimerState, slot: Int) =
        Notification.Action.Builder(Icon.createWithResource(ctx, R.drawable.ic_stat), title, TimerEngine.controlPi(ctx, act, t, slot)).build()

    fun timer(ctx: Context, t: TimerState) {
        if (!canPost(ctx)) return
        ensureChannels(ctx)
        val now = System.currentTimeMillis()
        val b = Notification.Builder(ctx, CH_SESSION)
            .setSmallIcon(R.drawable.ic_stat)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPi(ctx))
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setSortKey(t.id.toString())
        if (t.status == TimerState.PAUSED) {
            b.setContentTitle("Paused · ${t.minutes} min timer")
                .setContentText("${formatClock(t.remaining(now))} left")
                .setShowWhen(false)
                .addAction(action(ctx, "Resume", TimerEngine.ACTION_RESUME, t, 1))
        } else {
            val preparing = t.lastFired < 0 && now < t.startAt
            b.setContentTitle(if (preparing) "Get ready · ${t.minutes} min timer" else "${t.minutes} min timer")
                .setContentText(if (preparing) "Settle in. The countdown begins soon." else "Bell at ${clockTime(t.endAt)}")
                .setWhen(if (preparing) t.startAt else t.endAt)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .addAction(action(ctx, "Pause", TimerEngine.ACTION_PAUSE, t, 0))
        }
        b.addAction(action(ctx, "End", TimerEngine.ACTION_STOP, t, 2))
        runCatching { nm(ctx).notify(t.notifId, b.build()) }
    }

    fun done(ctx: Context, t: TimerState) {
        if (!canPost(ctx)) return
        ensureChannels(ctx)
        val text = Kannada.message(SettingsStore.load(ctx).message, t.minutes)
        val n = Notification.Builder(ctx, CH_DONE)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("${t.minutes} min timer complete 🙏")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openAppPi(ctx))
            .build()
        runCatching { nm(ctx).notify(t.notifId, n) }
    }

    fun chime(ctx: Context): Notification {
        ensureChannels(ctx)
        return Notification.Builder(ctx, CH_CHIME)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Dhyana Timer")
            .setContentText("Playing bell")
            .setContentIntent(openAppPi(ctx))
            .build()
    }

    fun cancel(ctx: Context, t: TimerState) = nm(ctx).cancel(t.notifId)
}

fun formatClock(ms: Long): String {
    val total = (ms + 999) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

/** Wall-clock time in the phone's format, e.g. "7:45 PM". */
fun clockTime(ms: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))
