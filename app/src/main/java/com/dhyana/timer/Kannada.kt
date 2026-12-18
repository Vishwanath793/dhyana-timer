package com.dhyana.timer

/** Kannada text for the end-of-session announcement. */
object Kannada {
    /**
     * "nimma ekagrateya prayatna tumba chennagi madidiri, eega nimma {min} nimishagala
     *  deerghavada ekagrate muktaayagolisabahudu"
     * {min} is replaced with the session length in Kannada words (e.g. 30 → ಮೂವತ್ತು).
     */
    const val DEFAULT_MESSAGE =
        "ನಿಮ್ಮ ಏಕಾಗ್ರತೆಯ ಪ್ರಯತ್ನ ತುಂಬಾ ಚೆನ್ನಾಗಿ ಮಾಡಿದಿರಿ. " +
            "ಈಗ ನಿಮ್ಮ {min} ನಿಮಿಷಗಳ ದೀರ್ಘವಾದ ಏಕಾಗ್ರತೆ ಮುಕ್ತಾಯಗೊಳಿಸಬಹುದು."

    private val ones = arrayOf(
        "", "ಒಂದು", "ಎರಡು", "ಮೂರು", "ನಾಲ್ಕು", "ಐದು", "ಆರು", "ಏಳು", "ಎಂಟು", "ಒಂಬತ್ತು",
    )
    private val teens = arrayOf(
        "ಹತ್ತು", "ಹನ್ನೊಂದು", "ಹನ್ನೆರಡು", "ಹದಿಮೂರು", "ಹದಿನಾಲ್ಕು",
        "ಹದಿನೈದು", "ಹದಿನಾರು", "ಹದಿನೇಳು", "ಹದಿನೆಂಟು", "ಹತ್ತೊಂಬತ್ತು",
    )
    private val tens = arrayOf(
        "", "", "ಇಪ್ಪತ್ತು", "ಮೂವತ್ತು", "ನಲವತ್ತು", "ಐವತ್ತು", "ಅರವತ್ತು", "ಎಪ್ಪತ್ತು", "ಎಂಬತ್ತು", "ತೊಂಬತ್ತು",
    )
    /** Ones digit as it joins onto a tens word: ಇಪ್ಪತ್ತ + ೈದು = ಇಪ್ಪತ್ತೈದು, ಇಪ್ಪತ್ತ + ಮೂರು = ಇಪ್ಪತ್ತಮೂರು. */
    private val joinedOnes = arrayOf(
        "", "ೊಂದು", "ೆರಡು", "ಮೂರು", "ನಾಲ್ಕು", "ೈದು", "ಾರು", "ೇಳು", "ೆಂಟು", "ೊಂಬತ್ತು",
    )

    fun number(n: Int): String = when {
        n <= 0 -> n.toString()
        n < 10 -> ones[n]
        n < 20 -> teens[n - 10]
        n < 100 -> {
            val t = n / 10
            val o = n % 10
            if (o == 0) tens[t] else tens[t].dropLast(1) + joinedOnes[o]
        }
        n == 100 -> "ನೂರು"
        n < 200 -> "ನೂರ " + number(n - 100)
        else -> n.toString()
    }

    fun message(template: String, minutes: Int): String =
        template.replace("{min}", number(minutes))
}
