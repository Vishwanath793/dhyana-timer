package com.dhyana.timer

import android.content.Context
import org.json.JSONArray

enum class NoteOrder(val label: String) {
    IN_TURN("One after another"),
    RANDOM("Random"),
}

/**
 * Short spoken notes that gently pull the mind back to focus during a timer.
 * They are spoken at even points of the timer: with "every 33%" a 30 min timer
 * hears a note at 10 min and at 20 min.
 */
object FocusNotes {
    /** Kannada defaults. {left} = minutes still to go, {min} = length of the timer. */
    val DEFAULTS = listOf(
        // If the mind has wandered, slowly bring your attention back to the breath.
        "ಮನಸ್ಸು ಅಲೆದಾಡಿದ್ದರೆ, ನಿಧಾನವಾಗಿ ಮತ್ತೆ ಉಸಿರಿನ ಕಡೆ ಗಮನ ತನ್ನಿ.",
        // You are doing well. Continue your concentration for {left} more minutes.
        "ಚೆನ್ನಾಗಿ ಮಾಡುತ್ತಿದ್ದೀರಿ. ಇನ್ನೂ {left} ನಿಮಿಷ ಏಕಾಗ್ರತೆ ಮುಂದುವರಿಸಿ.",
        // Relax the body. Keep the back straight and the shoulders light.
        "ದೇಹವನ್ನು ಸಡಿಲಗೊಳಿಸಿ. ಬೆನ್ನು ನೇರವಾಗಿರಲಿ, ಭುಜಗಳು ಹಗುರವಾಗಿರಲಿ.",
        // Be in this moment. Notice the breath coming in and going out.
        "ಈ ಕ್ಷಣದಲ್ಲಿ ಇರಿ. ಒಳಗೆ ಬರುವ ಉಸಿರು, ಹೊರಗೆ ಹೋಗುವ ಉಸಿರು ಗಮನಿಸಿ.",
        // Let thoughts come and go. Bring your attention back to your focus.
        "ಆಲೋಚನೆಗಳು ಬಂದರೆ ಬರಲಿ, ಹೋಗಲಿ. ಗಮನವನ್ನು ಮತ್ತೆ ಏಕಾಗ್ರತೆಗೆ ತನ್ನಿ.",
    )

    const val MAX_NOTES = 20

    /** Choices for "how often": 2 → halfway, 3 → every 33%, 4 → every 25%, 5 → every 20%. */
    val PARTS = listOf(2, 3, 4, 5)

    fun usable(st: Settings) = st.focusNoteList.filter { it.isNotBlank() }

    /** How many parts a new timer of [minutes] is split into (0 = no notes). */
    fun partsFor(st: Settings, minutes: Int): Int =
        if (st.focusNotes && minutes > st.focusAfterMin && usable(st).isNotEmpty()) st.focusParts else 0

    /** Offsets (ms into the countdown) at which notes are spoken, rounded to whole seconds. */
    fun offsets(totalMs: Long, parts: Int): List<Long> =
        if (parts < 2) emptyList() else (1 until parts).map { totalMs * it / parts / 1000 * 1000 }

    /** Whole minutes still to go at [offsetMs], for the {left} placeholder. */
    fun minutesLeft(totalMs: Long, offsetMs: Long): Int =
        ((totalMs - offsetMs + 30_000) / 60_000).toInt().coerceAtLeast(1)

    fun text(template: String, minutes: Int, left: Int): String =
        template.replace("{left}", Kannada.number(left)).replace("{min}", Kannada.number(minutes))

    /** Picks the next note to speak and remembers it, so the next timer hears a different one. */
    fun pick(ctx: Context, st: Settings): String? {
        val notes = usable(st)
        if (notes.isEmpty()) return null
        val p = ctx.getSharedPreferences("focus", Context.MODE_PRIVATE)
        val last = p.getInt("last", -1)
        val i = when (st.focusOrder) {
            NoteOrder.IN_TURN -> (last + 1).mod(notes.size)
            NoteOrder.RANDOM -> if (notes.size == 1) 0 else {
                var r: Int
                do { r = notes.indices.random() } while (r == last)
                r
            }
        }
        p.edit().putInt("last", i).apply()
        return notes[i]
    }

    /** Human description of when notes fall, e.g. "at 10 and 20 min". */
    fun describe(minutes: Int, parts: Int): String {
        val offs = offsets(minutes * 60_000L, parts).map { formatOffset(it) }
        return when (offs.size) {
            0 -> ""
            1 -> "at ${offs[0]}"
            else -> "at " + offs.dropLast(1).joinToString(", ") + " and " + offs.last()
        } + " min"
    }

    private fun formatOffset(ms: Long): String {
        val s = ms / 1000
        return if (s % 60 == 0L) "${s / 60}" else "%d:%02d".format(s / 60, s % 60)
    }

    fun encode(list: List<String>): String = JSONArray(list).toString()

    fun decode(raw: String?): List<String>? = raw?.let {
        runCatching { val a = JSONArray(it); (0 until a.length()).map { i -> a.getString(i) } }.getOrNull()
    }
}
