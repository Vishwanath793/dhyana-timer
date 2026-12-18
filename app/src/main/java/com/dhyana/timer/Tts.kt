package com.dhyana.timer

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Kannada speech through the phone's own text-to-speech engine (offline voices preferred). */
object Tts {
    const val GOOGLE = "com.google.android.tts"
    val KANNADA: Locale = Locale("kn", "IN")
    private const val LAST = "last"

    data class VoiceOption(val name: String, val label: String, val offline: Boolean)

    data class Info(
        val engineFound: Boolean,
        val engine: String?,
        val kannadaSupported: Boolean,
        val needsDownload: Boolean,
        val voices: List<VoiceOption>,
    ) {
        val hasOffline get() = voices.any { it.offline }
    }

    /** Blocking. Never call on the main thread. */
    private fun init(ctx: Context, engine: String?): TextToSpeech? {
        val latch = CountDownLatch(1)
        val ok = AtomicBoolean(false)
        val listener = TextToSpeech.OnInitListener { status ->
            ok.set(status == TextToSpeech.SUCCESS); latch.countDown()
        }
        val tts = try {
            if (engine == null) TextToSpeech(ctx.applicationContext, listener)
            else TextToSpeech(ctx.applicationContext, listener, engine)
        } catch (e: Exception) {
            return null
        }
        latch.await(10, TimeUnit.SECONDS)
        if (!ok.get()) {
            tts.shutdown(); return null
        }
        return tts
    }

    private fun supports(tts: TextToSpeech) =
        runCatching { tts.isLanguageAvailable(KANNADA) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)

    /** Prefer Google's engine (it has Kannada voices), otherwise whichever engine speaks Kannada. */
    private fun open(ctx: Context): Pair<TextToSpeech, String?>? {
        val g = init(ctx, GOOGLE)
        if (g != null && supports(g)) return g to GOOGLE
        val d = init(ctx, null)
        if (d != null && supports(d)) {
            g?.shutdown(); return d to d.defaultEngine
        }
        if (g != null) {
            d?.shutdown(); return g to GOOGLE
        }
        return d?.let { it to it.defaultEngine }
    }

    private fun Voice.isOffline() =
        !isNetworkConnectionRequired && !features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)

    private fun kannadaVoices(tts: TextToSpeech): List<Voice> =
        runCatching { tts.voices.orEmpty().filter { it.locale.language == "kn" } }.getOrDefault(emptyList())
            .sortedWith(compareByDescending<Voice> { it.isOffline() }.thenByDescending { it.quality }.thenBy { it.name })

    fun probe(ctx: Context): Info {
        val (tts, engine) = open(ctx) ?: return Info(false, null, false, false, emptyList())
        try {
            val avail = runCatching { tts.isLanguageAvailable(KANNADA) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            var offlineN = 0
            var onlineN = 0
            val voices = kannadaVoices(tts).map { v ->
                val off = v.isOffline()
                val label = if (off) "Offline voice ${++offlineN}" else "Online voice ${++onlineN}"
                VoiceOption(v.name, label, off)
            }
            return Info(
                engineFound = true,
                engine = engine,
                kannadaSupported = avail >= TextToSpeech.LANG_AVAILABLE,
                needsDownload = avail == TextToSpeech.LANG_MISSING_DATA || (voices.isNotEmpty() && voices.none { it.offline }),
                voices = voices,
            )
        } finally {
            tts.shutdown()
        }
    }

    /** Speaks [text] in Kannada, blocking until done. Returns false if nothing could be spoken. */
    fun speak(ctx: Context, st: Settings, text: String, attrs: AudioAttributes): Boolean {
        val (tts, _) = open(ctx) ?: return false
        try {
            if (!supports(tts)) return false
            tts.setLanguage(KANNADA)
            val voices = kannadaVoices(tts)
            val chosen = voices.firstOrNull { it.name == st.voiceName } ?: voices.firstOrNull { it.isOffline() }
            if (chosen != null) tts.setVoice(chosen)
            tts.setSpeechRate(st.speechRate)
            tts.setPitch(st.pitch)
            tts.setAudioAttributes(attrs)

            val done = CountDownLatch(1)
            val failed = AtomicBoolean(false)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    if (utteranceId == LAST) done.countDown()
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    failed.set(true); done.countDown()
                }
                override fun onError(utteranceId: String?, errorCode: Int) {
                    failed.set(true); done.countDown()
                }
            })
            val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, st.volume) }
            val n = st.voiceRepeat.coerceIn(1, 3)
            for (i in 0 until n) {
                if (i > 0) tts.playSilentUtterance(1500, TextToSpeech.QUEUE_ADD, "gap$i")
                val id = if (i == n - 1) LAST else "u$i"
                if (tts.speak(text, TextToSpeech.QUEUE_ADD, params, id) != TextToSpeech.SUCCESS) return false
            }
            if (!done.await(120, TimeUnit.SECONDS)) return false
            return !failed.get()
        } finally {
            tts.shutdown()
        }
    }
}
