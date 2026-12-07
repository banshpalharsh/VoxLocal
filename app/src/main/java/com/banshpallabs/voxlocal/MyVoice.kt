package com.banshpallabs.voxlocal

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/** A voice the user recorded for cloning. Stored only on the device. */
data class MyVoice(val id: String, val name: String, val wav: File, val durationSec: Double)

class MyVoicesRepo(context: Context) {
    private val dir = File(context.filesDir, "myvoices").apply { mkdirs() }

    fun list(): List<MyVoice> =
        dir.listFiles { f -> f.extension == "wav" }?.mapNotNull { wav ->
            runCatching {
                val meta = File(dir, wav.nameWithoutExtension + ".json")
                val o = if (meta.isFile) JSONObject(meta.readText()) else JSONObject()
                MyVoice(wav.nameWithoutExtension, o.optString("name", "My voice"), wav, o.optDouble("duration", 0.0))
            }.getOrNull()
        }?.sortedBy { it.name.lowercase() } ?: emptyList()

    fun save(name: String, pcm: Pcm): MyVoice {
        val id = "voice_" + System.currentTimeMillis()
        val wav = File(dir, "$id.wav")
        AudioUtils.writeWav(wav, pcm)
        File(dir, "$id.json").writeText(JSONObject().put("name", name).put("duration", pcm.durationSec).toString())
        return MyVoice(id, name, wav, pcm.durationSec)
    }

    fun delete(v: MyVoice) {
        v.wav.delete()
        File(dir, v.id + ".json").delete()
    }
}

/** Guided text: short, covers most English sounds, takes about 10 seconds at a normal pace. */
const val READING_TEXT =
    "Hello! I'm recording a short sample so this app can speak in my voice. " +
        "The quick brown fox jumps over the lazy dog, and the bright sun shines on a calm, blue sea."

enum class Verdict(val label: String) { GOOD("Sounds good"), OK("Usable"), BAD("Please retake") }

data class QualityReport(val verdict: Verdict, val notes: List<String>)

object VoiceQuality {
    /** Checks duration, clipping, loudness and background noise. Plain advice for each problem. */
    fun check(p: Pcm): QualityReport {
        val notes = mutableListOf<String>()
        var verdict = Verdict.GOOD
        fun worse(v: Verdict) { if (v.ordinal > verdict.ordinal) verdict = v }

        val secs = p.durationSec
        when {
            secs < 4 -> { worse(Verdict.BAD); notes += "Too short (${"%.1f".format(secs)} s). Read the whole text, about 8–12 seconds." }
            secs < 6 -> { worse(Verdict.OK); notes += "A bit short. 8–12 seconds gives a closer match." }
        }
        if (p.samples.isEmpty()) return QualityReport(Verdict.BAD, listOf("Nothing was recorded."))

        val clipped = p.samples.count { abs(it.toInt()) >= 32000 }.toDouble() / p.samples.size
        when {
            clipped > 0.005 -> { worse(Verdict.BAD); notes += "Too loud, the sound is distorting. Hold the phone a bit further away." }
            clipped > 0.0005 -> { worse(Verdict.OK); notes += "Slightly too loud in places." }
        }

        // 30 ms frames: quiet frames = background noise, loud frames = speech.
        val frame = max(1, p.sampleRate * 30 / 1000)
        val levels = (0 until p.samples.size / frame).map { f ->
            var sum = 0.0
            for (i in f * frame until (f + 1) * frame) { val v = p.samples[i] / 32768.0; sum += v * v }
            20 * log10(sqrt(sum / frame) + 1e-9)
        }.sorted()
        if (levels.isNotEmpty()) {
            val noise = levels[(levels.size * 0.10).toInt()]
            val speech = levels[((levels.size - 1) * 0.90).toInt()]
            val snr = speech - noise
            when {
                speech < -38 -> { worse(Verdict.BAD); notes += "Too quiet. Speak up or hold the phone closer (about 15–20 cm)." }
                speech < -30 -> { worse(Verdict.OK); notes += "A little quiet. Speak a bit louder." }
            }
            when {
                snr < 12 -> { worse(Verdict.BAD); notes += "Lots of background noise. Find a quieter room." }
                snr < 20 -> { worse(Verdict.OK); notes += "Some background noise. A quieter room will sound better." }
            }
            val silent = levels.count { it < noise + 6 }.toDouble() / levels.size
            if (silent > 0.6) { worse(Verdict.OK); notes += "Long pauses. Read at a steady, natural pace." }
        }
        if (notes.isEmpty()) notes += "Clear and well balanced."
        return QualityReport(verdict, notes)
    }

    /** Cuts leading/trailing silence and brings quiet recordings up to a sensible level. */
    fun clean(p: Pcm): Pcm {
        val s = p.samples
        if (s.isEmpty()) return p
        val peak = s.maxOf { abs(it.toInt()) }.coerceAtLeast(1)
        val gate = (peak * 0.05).toInt()
        val pad = p.sampleRate / 10
        val first = (s.indexOfFirst { abs(it.toInt()) > gate } - pad).coerceAtLeast(0)
        val last = (s.indexOfLast { abs(it.toInt()) > gate } + pad).coerceAtMost(s.size - 1)
        if (last <= first) return p
        val gain = if (peak < 16000) (29000.0 / peak).coerceAtMost(4.0) else 1.0
        val out = ShortArray(last - first + 1) { i -> (s[first + i] * gain).toInt().coerceIn(-32768, 32767).toShort() }
        return Pcm(out, p.sampleRate)
    }
}

/** Simple mono 24 kHz microphone recorder with a live level meter. */
class VoiceRecorder {
    val sampleRate = 24_000
    @Volatile var level = 0f
        private set
    @Volatile private var running = false
    private var thread: Thread? = null
    private val chunks = ArrayList<ShortArray>()

    @SuppressLint("MissingPermission") // caller checks RECORD_AUDIO first
    fun start(maxSeconds: Int = 25) {
        if (running) return
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(
            MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, max(minBuf, sampleRate / 5 * 2),
        )
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            throw IllegalStateException("Microphone is busy or unavailable")
        }
        synchronized(chunks) { chunks.clear() }
        running = true
        rec.startRecording()
        thread = Thread {
            val buf = ShortArray(sampleRate / 20)
            var total = 0
            try {
                while (running && total < maxSeconds * sampleRate) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n <= 0) continue
                    synchronized(chunks) { chunks += buf.copyOf(n) }
                    total += n
                    var peak = 0
                    for (i in 0 until n) peak = max(peak, abs(buf[i].toInt()))
                    level = (peak / 32768f).coerceIn(0f, 1f)
                }
            } finally {
                running = false
                level = 0f
                runCatching { rec.stop() }
                rec.release()
            }
        }.apply { name = "voice-recorder"; start() }
    }

    val isRunning get() = running

    /** Stops and returns everything recorded so far. */
    fun stop(): Pcm {
        running = false
        thread?.join(1500)
        thread = null
        val all = synchronized(chunks) { chunks.toList() }
        val out = ShortArray(all.sumOf { it.size })
        var pos = 0
        for (c in all) { System.arraycopy(c, 0, out, pos, c.size); pos += c.size }
        return Pcm(out, sampleRate)
    }

    fun samplesSoFar(): Int = synchronized(chunks) { chunks.sumOf { it.size } }
}
