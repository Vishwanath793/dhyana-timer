package com.dhyana.timer

import android.content.Context

enum class EndSound(val label: String, val usesTts: Boolean) {
    BELL_VOICE("Bell + Kannada voice", true),
    VOICE("Kannada voice only", true),
    BEEP_VOICE("Beep + Kannada voice", true),
    MY_VOICE("My recorded voice", false),
    BELL("Bell only", false),
    BEEP("Beep only", false),
}

enum class BellTone(val label: String) {
    BOWL("Singing bowl"),
    TEMPLE("Temple bell"),
    CHIME("Soft chime"),
    BEEP("Digital beep"),
}

enum class AppTheme(val label: String) {
    NIGHT("Night (AMOLED black)"),
    MIDNIGHT("Midnight blue"),
    FOREST("Forest"),
    DAWN("Dawn (light)"),
}

val DEFAULT_PRESETS = listOf(5, 10, 15, 20, 30)
const val MAX_PRESETS = 15

fun parsePresets(s: String): List<Int> =
    s.split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..180 }.distinct().sorted()

data class Settings(
    val durationMin: Int = 10,
    /** Quick-time buttons on the main screen (minutes). The user can add and remove them. */
    val presets: List<Int> = DEFAULT_PRESETS,    // Ending
    val endSound: EndSound = EndSound.BELL_VOICE,
    val message: String = Kannada.DEFAULT_MESSAGE,
    val voiceName: String = "",          // "" = automatic (best offline Kannada voice)
    val speechRate: Float = 0.9f,
    val pitch: Float = 1.0f,
    val voiceRepeat: Int = 1,
    // Sound
    val bellTone: BellTone = BellTone.BOWL,
    val bellRepeat: Int = 1,
    val volume: Float = 0.8f,
    val alarmChannel: Boolean = true,    // play even when the phone is on silent
    val vibrate: Boolean = true,
    // During the session
    val prepSec: Int = 0,
    val startBell: Boolean = true,
    val intervalMin: Int = 0,
    val keepScreenOn: Boolean = false,
    val dnd: Boolean = false,
    // Focus notes spoken during the timer
    val focusNotes: Boolean = true,
    /** Notes are spoken only for timers longer than this many minutes. */
    val focusAfterMin: Int = 5,
    /** 3 → a note at 33% and 66% of the timer. */
    val focusParts: Int = 3,
    val focusNoteList: List<String> = FocusNotes.DEFAULTS,
    val focusOrder: NoteOrder = NoteOrder.IN_TURN,
    val focusBell: Boolean = true,
    // Look
    val theme: AppTheme = AppTheme.NIGHT,
)

inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
    name?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default

object SettingsStore {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(ctx: Context): Settings {
        val p = prefs(ctx)
        val d = Settings()
        return Settings(
            durationMin = p.getInt("durationMin", d.durationMin),
            presets = p.getString("presets", null)?.let { parsePresets(it) } ?: d.presets,            endSound = enumOr(p.getString("endSound", null), d.endSound),
            message = p.getString("message", null)?.takeIf { it.isNotBlank() } ?: d.message,
            voiceName = p.getString("voiceName", d.voiceName) ?: "",
            speechRate = p.getFloat("speechRate", d.speechRate),
            pitch = p.getFloat("pitch", d.pitch),
            voiceRepeat = p.getInt("voiceRepeat", d.voiceRepeat),
            bellTone = enumOr(p.getString("bellTone", null), d.bellTone),
            bellRepeat = p.getInt("bellRepeat", d.bellRepeat),
            volume = p.getFloat("volume", d.volume),
            alarmChannel = p.getBoolean("alarmChannel", d.alarmChannel),
            vibrate = p.getBoolean("vibrate", d.vibrate),
            prepSec = p.getInt("prepSec", d.prepSec),
            startBell = p.getBoolean("startBell", d.startBell),
            intervalMin = p.getInt("intervalMin", d.intervalMin),
            keepScreenOn = p.getBoolean("keepScreenOn", d.keepScreenOn),
            dnd = p.getBoolean("dnd", d.dnd),
            focusNotes = p.getBoolean("focusNotes", d.focusNotes),
            focusAfterMin = p.getInt("focusAfterMin", d.focusAfterMin),
            focusParts = p.getInt("focusParts", d.focusParts).coerceIn(2, 5),
            focusNoteList = FocusNotes.decode(p.getString("focusNoteList", null)) ?: d.focusNoteList,
            focusOrder = enumOr(p.getString("focusOrder", null), d.focusOrder),
            focusBell = p.getBoolean("focusBell", d.focusBell),
            theme = enumOr(p.getString("theme", null), d.theme),
        )
    }

    fun save(ctx: Context, s: Settings) {
        prefs(ctx).edit()
            .putInt("durationMin", s.durationMin)
            .putString("presets", s.presets.joinToString(","))            .putString("endSound", s.endSound.name)
            .putString("message", s.message)
            .putString("voiceName", s.voiceName)
            .putFloat("speechRate", s.speechRate)
            .putFloat("pitch", s.pitch)
            .putInt("voiceRepeat", s.voiceRepeat)
            .putString("bellTone", s.bellTone.name)
            .putInt("bellRepeat", s.bellRepeat)
            .putFloat("volume", s.volume)
            .putBoolean("alarmChannel", s.alarmChannel)
            .putBoolean("vibrate", s.vibrate)
            .putInt("prepSec", s.prepSec)
            .putBoolean("startBell", s.startBell)
            .putInt("intervalMin", s.intervalMin)
            .putBoolean("keepScreenOn", s.keepScreenOn)
            .putBoolean("dnd", s.dnd)
            .putBoolean("focusNotes", s.focusNotes)
            .putInt("focusAfterMin", s.focusAfterMin)
            .putInt("focusParts", s.focusParts)
            .putString("focusNoteList", FocusNotes.encode(s.focusNoteList))
            .putString("focusOrder", s.focusOrder.name)
            .putBoolean("focusBell", s.focusBell)
            .putString("theme", s.theme.name)
            .apply()
        DhyanaWidget.refresh(ctx)
    }
}
