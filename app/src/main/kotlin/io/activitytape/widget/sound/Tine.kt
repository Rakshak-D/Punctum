package io.activitytape.widget.sound

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * The sound of one steel tine, worked out rather than recorded. A tine is a bar held at one end, and such a bar rings at 1,
 * 6.27 and 17.55 times its lowest note. The high ones die almost at once and leave the "tink"; the box under the comb adds a
 * soft octave. Each partial is a two-term resonator, so a whole note costs a few multiplications per sample.
 */
internal object Tine {
    /** ratio, loudness, seconds until it is a thousandth as loud (for a note near middle C). */
    private val PARTIALS = arrayOf(floatArrayOf(1f, 1f, 2.6f), floatArrayOf(2.001f, 0.16f, 1.5f), floatArrayOf(6.267f, 0.20f, 0.38f), floatArrayOf(17.55f, 0.05f, 0.07f))

    fun wave(hertz: Float, rate: Int): FloatArray {
        // Short tines stop sooner than long ones.
        val length = (440f / hertz).pow(0.45f).coerceIn(0.5f, 1.7f)
        val out = FloatArray((rate * 2.6f * length).toInt())
        for ((ratio, loud, seconds) in PARTIALS) {
            val f = hertz * ratio
            if (f > rate * 0.42f) continue
            val w = 2 * PI * f / rate; val r = exp(ln(0.001) / (seconds * length * rate))
            val a = 2 * r * cos(w); val b = r * r
            var y1 = 0.0; var y2 = -sin(w) * loud / r        // starts the resonator as a sine from silence
            for (i in out.indices) { val y = a * y1 - b * y2; y2 = y1; y1 = y; out[i] += y.toFloat() }
        }
        val rise = (rate * 0.0012f).toInt().coerceAtLeast(1)     // a pin lets go quickly, but not in one sample
        for (i in 0 until min(rise, out.size)) out[i] *= i.toFloat() / rise
        val tail = (rate * 0.02f).toInt()
        for (i in 0 until min(tail, out.size)) out[out.size - 1 - i] *= i.toFloat() / tail
        return out
    }
    private operator fun FloatArray.component1() = this[0]
    private operator fun FloatArray.component2() = this[1]
    private operator fun FloatArray.component3() = this[2]
}

/** Adds up whatever is ringing. One thread owns it. */
internal class Comb(val rate: Int) {
    private class Voice(val wave: FloatArray, val gain: Float, var at: Int)
    private val voices = ArrayList<Voice>()
    private val waves = HashMap<Int, FloatArray>()

    fun prepare(hertz: Float): FloatArray = waves.getOrPut((hertz * 100).toInt()) { Tine.wave(hertz, rate) }

    /** Plucks a tine [delay] samples from now. */
    fun pluck(hertz: Float, gain: Float, delay: Int = 0) {
        if (voices.size >= MOST) voices.removeAt(0)
        voices += Voice(prepare(hertz), gain, -delay)
    }

    val ringing: Boolean get() = voices.isNotEmpty()
    fun silence() = voices.clear()

    fun fill(out: ShortArray, frames: Int) {
        val sum = FloatArray(frames)
        val all = voices.iterator()
        while (all.hasNext()) {
            val v = all.next()
            for (i in 0 until frames) { val k = v.at + i; if (k >= v.wave.size) break; if (k >= 0) sum[i] += v.wave[k] * v.gain }
            v.at += frames
            if (v.at >= v.wave.size) all.remove()
        }
        // A soft ceiling: a crowded minute gets denser, never harsh.
        for (i in 0 until frames) out[i] = (tanh(sum[i] * LEVEL) * 30_000f).toInt().toShort()
    }

    private companion object { const val MOST = 40; const val LEVEL = 0.42f }
}
