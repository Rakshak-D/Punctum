package io.activitytape.widget.domain

import kotlin.math.pow

const val DAY_MINUTES = 1440
const val WATCH_MINUTES = 180
/** Notes in one watch's scale, low to high. Eight watches of eight notes: a comb of sixty-four tines. */
const val TINES = 8

/**
 * One of the eight watches of the Indian day (a pahar, three hours). Hindustani music gives ragas to the hours, and teachers do
 * not all agree on which; this is one common reading. [scale] is the raga's rising notes in just intonation, from Sa.
 */
enum class Watch(val raga: String, val phrase: String, val scale: FloatArray, /** What the drone answers Sa with. */ val drone: Float) {
    MIDNIGHT("Malkauns", "after midnight", n(S, KG, SM, KD, KN), SM),
    BEFORE_DAWN("Lalit", "before dawn", n(S, KR, G, SM, TM, D, N), SM),
    EARLY("Bhairav", "early in the morning", n(S, KR, G, SM, P, KD, N), P),
    MORNING("Todi", "in the morning", n(S, KR, KG, TM, P, KD, N), P),
    MIDDAY("Brindavani Sarang", "after midday", n(S, R, SM, P, N), P),
    AFTERNOON("Multani", "late in the afternoon", n(S, KG, TM, P, N), P),
    EVENING("Yaman", "in the evening", n(S, R, G, TM, P, D, N), P),
    NIGHT("Bageshree", "late at night", n(S, KG, SM, D, KN), SM);

    val from: Int get() = ordinal * 3
    val hours: String get() = "%02d–%02d".format(java.util.Locale.ENGLISH, from, from + 3)

    companion object {
        /** Sa. Middle C sharp, where many voices and most small combs are comfortable. */
        const val SA = 277.18f
        fun of(minute: Int): Watch = entries[(minute / WATCH_MINUTES).coerceIn(0, 7)]
        /** Which of the watch's eight tines a minute plucks. */
        fun tine(minute: Int): Int = (minute % WATCH_MINUTES) * TINES / WATCH_MINUTES
        /** The pitch of a minute in hertz. Later in the watch is higher in its scale. */
        fun pitch(minute: Int): Float { val s = of(minute).scale; val t = tine(minute); return SA * s[t % s.size] * 2f.pow(t / s.size) }
    }
}

private const val S = 1f
private const val KR = 16f / 15; private const val R = 9f / 8
private const val KG = 6f / 5; private const val G = 5f / 4
private const val SM = 4f / 3; private const val TM = 45f / 32
private const val P = 3f / 2
private const val KD = 8f / 5; private const val D = 5f / 3
private const val KN = 9f / 5; private const val N = 15f / 8
private fun n(vararg v: Float) = v
