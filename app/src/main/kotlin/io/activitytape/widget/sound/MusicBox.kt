package io.activitytape.widget.sound

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.SystemClock
import io.activitytape.widget.domain.Score
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Plays scores and single plucks. Nothing sounds unless a person plays the day or turns the disc, and a phone on silent stays
 * silent: the music then runs on its own clock, so the disc still turns and the holes can still be felt.
 */
class MusicBox(context: Context) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)
    private val lock = Any()

    private class Request(val score: Score?, val hertz: Float, val gain: Float)
    private val requests = ConcurrentLinkedQueue<Request>()
    private var worker: Thread? = null
    @Volatile private var track: AudioTrack? = null
    @Volatile private var startFrame = -1L
    @Volatile private var startedAt = 0L
    /** Asked to sound, but the first sample has not been written yet. */
    @Volatile private var waiting = false
    @Volatile private var playing: Score? = null
    @Volatile private var halted = false
    private var focus: AudioFocusRequest? = null
    private var unplugged: BroadcastReceiver? = null

    /** Whether the phone would let this be heard: not on silent or vibrate, or with headphones in. */
    fun audible(): Boolean = audio.ringerMode == AudioManager.RINGER_MODE_NORMAL ||
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in PRIVATE_OUTPUTS }

    /** One hole passing the comb under a finger. */
    fun pluck(hertz: Float, gain: Float = 0.8f) {
        if (requests.size > 12) return
        requests += Request(null, hertz, gain); wake()
    }

    /** Starts [score]. With [aloud] false only the clock runs. */
    fun play(score: Score, aloud: Boolean) {
        stop()
        playing = score; startedAt = SystemClock.uptimeMillis(); startFrame = -1; waiting = aloud
        if (!aloud) return
        val f = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(ATTRIBUTES)
            .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stop() }.build()
        if (audio.requestAudioFocus(f) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) focus = f
        unplugged = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = stop() }
            .also { app.registerReceiver(it, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)) }
        requests += Request(score, 0f, 0f); wake()
    }

    /** Milliseconds into the score, or -1 when nothing is playing. Follows what is heard, not what has been queued. */
    fun position(): Int {
        val score = playing ?: return -1
        if (waiting) return 0
        val t = track; val from = startFrame
        val ms = if (t != null && from >= 0) runCatching { ((t.playbackHeadPosition.toLong() and 0xFFFFFFFFL) - from) * 1000 / RATE }.getOrDefault(0L).coerceAtLeast(0L)
        else SystemClock.uptimeMillis() - startedAt
        if (ms >= score.lengthMs) { stop(); return -1 }
        return ms.toInt()
    }

    fun stop() {
        playing = null; startFrame = -1; waiting = false; requests.clear(); halted = true
        focus?.let { audio.abandonAudioFocusRequest(it) }; focus = null
        unplugged?.let { runCatching { app.unregisterReceiver(it) } }; unplugged = null
    }

    private fun wake() = synchronized(lock) {
        if (worker == null) worker = Thread(::run, "Punctum comb").also { it.priority = Thread.MAX_PRIORITY; it.start() }
    }

    private fun open(): AudioTrack? = try {
        val least = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        AudioTrack.Builder().setAudioAttributes(ATTRIBUTES)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(least, BLOCK * 4)).setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build().takeIf { it.state == AudioTrack.STATE_INITIALIZED }
    } catch (_: Exception) { null }                              // A device without audio output still turns the disc.

    private fun run() {
        val out = open()
        if (out == null) { synchronized(lock) { worker = null }; requests.clear(); startedAt = SystemClock.uptimeMillis(); waiting = false; return }
        val comb = Comb(RATE); val block = ShortArray(BLOCK)
        var written = 0L; var idle = 0; var score: Score? = null; var next = 0; var origin = 0L
        halted = false
        try {
            out.play(); track = out
            while (true) {
                if (halted) { halted = false; score = null; comb.silence() }
                while (true) {
                    val r = requests.poll() ?: break
                    if (r.score != null) {
                        r.score.notes.forEach { comb.prepare(it.hertz) }
                        score = r.score; next = 0; origin = written; startFrame = written; waiting = false
                    } else comb.pluck(r.hertz, r.gain)
                }
                score?.let { s ->
                    while (next < s.notes.size) {
                        val note = s.notes[next]; val due = origin + note.atMs.toLong() * RATE / 1000 - written
                        if (due >= BLOCK) break
                        comb.pluck(note.hertz, note.gain, due.toInt().coerceAtLeast(0)); next++
                    }
                    if (next == s.notes.size && !comb.ringing) score = null
                }
                idle = if (comb.ringing || score != null || requests.isNotEmpty()) 0 else idle + BLOCK
                if (idle > RATE) {
                    // Leave only if nothing arrived while deciding to.
                    synchronized(lock) { if (requests.isEmpty()) { worker = null; track = null; return } }
                    idle = 0
                }
                comb.fill(block, BLOCK)
                val n = out.write(block, 0, BLOCK, AudioTrack.WRITE_BLOCKING)
                if (n < 0) { synchronized(lock) { worker = null; track = null }; return }
                written += n
            }
        } catch (_: IllegalStateException) {
            synchronized(lock) { worker = null; track = null }
        } finally {
            runCatching { out.stop() }; out.release()
        }
    }

    private companion object {
        const val RATE = 44_100
        const val BLOCK = 512
        val ATTRIBUTES: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        val PRIVATE_OUTPUTS = setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_USB_HEADSET)
    }
}
