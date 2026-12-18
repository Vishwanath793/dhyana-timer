package com.dhyana.timer

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Bells and beeps are synthesised on the fly, so the app ships no audio files. */
object Synth {
    const val SR = 22050

    private class Spec(val f: Double, val ratios: DoubleArray, val amps: DoubleArray, val len: Double)

    private fun spec(t: BellTone) = when (t) {
        BellTone.BOWL -> Spec(220.0, doubleArrayOf(1.0, 2.71, 5.15, 8.43), doubleArrayOf(1.0, 0.55, 0.3, 0.12), 7.0)
        BellTone.TEMPLE -> Spec(392.0, doubleArrayOf(1.0, 2.0, 2.92, 4.16, 5.43), doubleArrayOf(1.0, 0.6, 0.45, 0.25, 0.15), 5.0)
        else -> Spec(784.0, doubleArrayOf(1.0, 2.76, 5.4), doubleArrayOf(1.0, 0.35, 0.15), 3.5)
    }

    /** One bell strike (or [count] strikes 3 s apart). [short] trims the tail for interval bells. */
    fun bell(tone: BellTone, count: Int = 1, short: Boolean = false): ShortArray {
        if (tone == BellTone.BEEP) return beeps(count)
        val sp = spec(tone)
        val one = if (short) min(sp.len, 3.5) else sp.len
        val gap = 3.0
        val n = (((count - 1) * gap + one) * SR).toInt()
        val oneN = (one * SR).toInt()
        val buf = FloatArray(n)
        val decay = 3.2 / one
        val releaseN = 0.08 * SR
        for (r in 0 until count) {
            val off = (r * gap * SR).toInt()
            for (i in 0 until oneN) {
                val idx = off + i
                if (idx >= n) break
                val t = i.toDouble() / SR
                var v = 0.0
                for (k in sp.ratios.indices) {
                    val fk = sp.f * sp.ratios[k]
                    val e = exp(-t * decay * (1 + k * 0.9))
                    // a slightly detuned twin gives the gentle "wah-wah" beating of a real bowl
                    v += sp.amps[k] * e * (sin(2 * PI * fk * t) + 0.35 * sin(2 * PI * (fk + 1.2 + k * 0.4) * t))
                }
                val attack = min(1.0, t / 0.006)
                val release = min(1.0, (oneN - i) / releaseN)
                buf[idx] += (v * attack * release).toFloat()
            }
        }
        return normalize(buf)
    }

    /** [groups] groups of three short beeps. */
    fun beeps(groups: Int): ShortArray {
        val beep = 0.15
        val g = 0.12
        val gg = 0.6
        val groupLen = 3 * beep + 2 * g
        val total = groups * groupLen + (groups - 1) * gg + 0.05
        val buf = FloatArray((total * SR).toInt())
        val beepN = (beep * SR).toInt()
        for (gi in 0 until groups) {
            for (b in 0 until 3) {
                val start = ((gi * (groupLen + gg) + b * (beep + g)) * SR).toInt()
                for (i in 0 until beepN) {
                    val idx = start + i
                    if (idx >= buf.size) break
                    val t = i.toDouble() / SR
                    val env = min(1.0, i / (0.005 * SR)) * min(1.0, (beepN - i) / (0.012 * SR))
                    buf[idx] += ((sin(2 * PI * 1046.5 * t) + 0.2 * sin(2 * PI * 2093.0 * t)) * env).toFloat()
                }
            }
        }
        return normalize(buf)
    }

    private fun normalize(buf: FloatArray, peak: Double = 0.85): ShortArray {
        var m = 1e-6f
        for (x in buf) m = max(m, abs(x))
        val gain = peak * 32767 / m
        return ShortArray(buf.size) { (buf[it] * gain).toInt().coerceIn(-32768, 32767).toShort() }
    }
}
