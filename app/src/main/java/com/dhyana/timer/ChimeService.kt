package com.dhyana.timer

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.min

const val MY_VOICE_FILE = "my_voice.m4a"

/**
 * Lives only while a bell or announcement is playing (a few seconds), then stops itself.
 * It holds a wake lock just for that time.
 */
class ChimeService : Service() {
    private val exec = Executors.newSingleThreadExecutor()
    private val pending = AtomicInteger(0)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        val n = Notifier.chime(this)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(Notifier.ID_CHIME, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(Notifier.ID_CHIME, n)
        }
        val kind = intent?.getIntExtra(EXTRA_KIND, 0) ?: 0
        val minutes = intent?.getIntExtra(EXTRA_MIN, 0) ?: 0
        val left = intent?.getIntExtra(EXTRA_LEFT, 0) ?: 0
        val text = intent?.getStringExtra(EXTRA_TEXT)
        pending.incrementAndGet()
        exec.execute {
            runPlayer(this, kind, minutes, left, text)
            if (pending.decrementAndGet() == 0) {
                main.post {
                    if (pending.get() == 0) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf(lastStartId)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        exec.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_MIN = "min"
        private const val EXTRA_LEFT = "left"
        private const val EXTRA_TEXT = "text"

        /**
         * [left] = minutes still to go (focus notes); [text] = a specific note to speak
         * (preview), otherwise the next note in the list is used.
         */
        fun play(ctx: Context, kind: Int, minutes: Int, left: Int = 0, text: String? = null) {
            val i = Intent(ctx, ChimeService::class.java).putExtra(EXTRA_KIND, kind).putExtra(EXTRA_MIN, minutes)
                .putExtra(EXTRA_LEFT, left).putExtra(EXTRA_TEXT, text)
            try {
                ctx.startForegroundService(i)
            } catch (e: Exception) {
                // Background start refused (rare): play directly while the process is alive.
                Log.w("Dhyana", "service start refused, playing inline", e)
                Thread { runPlayer(ctx.applicationContext, kind, minutes, left, text) }.start()
            }
        }

        fun runPlayer(ctx: Context, kind: Int, minutes: Int, left: Int = 0, text: String? = null) {
            val pm = ctx.getSystemService(PowerManager::class.java)
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dhyana:chime")
            wl.acquire(3 * 60_000L)
            try {
                Player(ctx, SettingsStore.load(ctx)).play(kind, minutes, left, text)
            } catch (e: InterruptedException) {
                // service stopped
            } catch (t: Throwable) {
                Log.e("Dhyana", "playback failed", t)
            } finally {
                if (wl.isHeld) wl.release()
            }
        }
    }
}

class Player(private val ctx: Context, private val st: Settings) {
    private val am = ctx.getSystemService(AudioManager::class.java)
    private val usage = if (st.alarmChannel) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION
    private val toneAttrs = AudioAttributes.Builder().setUsage(usage)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val speechAttrs = AudioAttributes.Builder().setUsage(usage)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    fun play(kind: Int, minutes: Int, left: Int = 0, text: String? = null) {
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(toneAttrs).build()
        am.requestAudioFocus(focus)
        try {
            when (kind) {
                TimerEngine.KIND_START, TimerEngine.KIND_PREVIEW_BELL -> playPcm(Synth.bell(st.bellTone, 1))
                TimerEngine.KIND_INTERVAL -> playPcm(Synth.bell(st.bellTone, 1, short = true))
                TimerEngine.KIND_END -> end(minutes, vibrate = st.vibrate)
                TimerEngine.KIND_TEST -> end(minutes, vibrate = false)
                TimerEngine.KIND_NOTE -> note(minutes, left, text)
            }
        } finally {
            am.abandonAudioFocusRequest(focus)
        }
    }

    /** A focus note: an optional soft bell, then the note spoken once in Kannada. */
    private fun note(minutes: Int, left: Int, given: String?) {
        val soft = { Synth.bell(st.bellTone, 1, short = true) }
        val template = given ?: FocusNotes.pick(ctx, st)
        if (template == null) { playPcm(soft()); return }
        val text = FocusNotes.text(template, minutes, left)
        val once = st.copy(voiceRepeat = 1)
        if (st.focusBell) {
            val pcm = soft()
            val t = Thread { playPcm(pcm) }.also { it.start() }
            Thread.sleep(min(durationMs(pcm), 1800L))
            Tts.speak(ctx, once, text, speechAttrs)
            t.join(10_000)
        } else if (!Tts.speak(ctx, once, text, speechAttrs)) {
            playPcm(soft()) // no Kannada voice: at least mark the moment
        }
    }

    private fun end(minutes: Int, vibrate: Boolean) {
        if (vibrate) vibrate()
        val text = Kannada.message(st.message, minutes)
        val n = st.bellRepeat.coerceIn(1, 3)
        val bell = { Synth.bell(st.bellTone, n) }
        when (st.endSound) {
            EndSound.BELL -> playPcm(bell())
            EndSound.BEEP -> playPcm(Synth.beeps(n))
            EndSound.VOICE -> if (!speak(text)) playPcm(bell())
            EndSound.BEEP_VOICE -> {
                playPcm(Synth.beeps(n)); Thread.sleep(400)
                speak(text)
            }
            EndSound.BELL_VOICE -> {
                // let the bell ring out underneath the voice
                val pcm = bell()
                val t = Thread { playPcm(pcm) }.also { it.start() }
                Thread.sleep(min(durationMs(pcm), 2500L + (n - 1) * 3000L))
                speak(text)
                t.join(15_000)
            }
            EndSound.MY_VOICE -> if (!playMyVoice()) {
                if (!speak(text)) playPcm(bell())
            }
        }
    }

    private fun speak(text: String) = Tts.speak(ctx, st, text, speechAttrs)

    private fun durationMs(pcm: ShortArray) = pcm.size * 1000L / Synth.SR

    private fun playPcm(pcm: ShortArray) {
        val fmt = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(Synth.SR)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val minBuf = AudioTrack.getMinBufferSize(Synth.SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(toneAttrs)
            .setAudioFormat(fmt)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(max(minBuf * 4, 16384))
            .build()
        try {
            track.setVolume(st.volume)
            track.play()
            var off = 0
            while (off < pcm.size) {
                val w = track.write(pcm, off, min(4096, pcm.size - off))
                if (w <= 0) break
                off += w
            }
            val deadline = SystemClock.elapsedRealtime() + 3000
            while (track.playbackHeadPosition < pcm.size && SystemClock.elapsedRealtime() < deadline) Thread.sleep(40)
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }

    private fun playMyVoice(): Boolean {
        val f = File(ctx.filesDir, MY_VOICE_FILE)
        if (!f.exists() || f.length() == 0L) return false
        val times = st.voiceRepeat.coerceIn(1, 3)
        for (i in 0 until times) {
            if (i > 0) Thread.sleep(1500)
            val done = CountDownLatch(1)
            val mp = MediaPlayer()
            try {
                mp.setAudioAttributes(speechAttrs)
                mp.setDataSource(f.absolutePath)
                mp.prepare()
                mp.setVolume(st.volume, st.volume)
                mp.setOnCompletionListener { done.countDown() }
                mp.setOnErrorListener { _, _, _ -> done.countDown(); true }
                mp.start()
                done.await(mp.duration.toLong() + 3000, TimeUnit.MILLISECONDS)
            } catch (e: InterruptedException) {
                throw e
            } catch (e: Exception) {
                Log.w("Dhyana", "my voice playback failed", e)
                return false
            } finally {
                mp.release()
            }
        }
        return true
    }

    private fun vibrate() {
        val v: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
            ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            ctx.getSystemService(Vibrator::class.java)
        }
        runCatching { v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 350, 200, 350, 200, 600), -1)) }
    }
}
