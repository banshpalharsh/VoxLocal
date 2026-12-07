package com.banshpallabs.voxlocal

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKittenModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsPocketModelConfig
import com.k2fsa.sherpa.onnx.GenerationConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/** Neural TTS via sherpa-onnx + ONNX Runtime, on the phone CPU. */
class SherpaEngine {
    private val lock = Mutex()
    private var loadedId: String? = null
    private var tts: OfflineTts? = null

    private fun threads() = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

    private fun load(m: InstalledModel): OfflineTts {
        if (loadedId == m.id) tts?.let { return it }
        tts?.release()
        tts = null
        loadedId = null

        val modelConfig = when (m.kind) {
            ModelKind.VITS -> OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = m.model, lexicon = m.lexicon, tokens = m.tokens, dataDir = m.dataDir,
                ),
                numThreads = threads(), debug = false, provider = "cpu",
            )
            ModelKind.KOKORO -> OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(
                    model = m.model, voices = m.voices, tokens = m.tokens, dataDir = m.dataDir, lexicon = m.lexicon,
                ),
                numThreads = threads(), debug = false, provider = "cpu",
            )
            ModelKind.POCKET -> OfflineTtsModelConfig(
                pocket = OfflineTtsPocketModelConfig(
                    lmFlow = m.pocket.getValue("lmFlow"),
                    lmMain = m.pocket.getValue("lmMain"),
                    encoder = m.pocket.getValue("encoder"),
                    decoder = m.pocket.getValue("decoder"),
                    textConditioner = m.pocket.getValue("textConditioner"),
                    vocabJson = m.pocket.getValue("vocabJson"),
                    tokenScoresJson = m.pocket.getValue("tokenScoresJson"),
                ),
                numThreads = threads(), debug = false, provider = "cpu",
            )
            ModelKind.KITTEN -> OfflineTtsModelConfig(
                kitten = OfflineTtsKittenModelConfig(
                    model = m.model, voices = m.voices, tokens = m.tokens, dataDir = m.dataDir,
                ),
                numThreads = threads(), debug = false, provider = "cpu",
            )
        }
        val t = OfflineTts(config = OfflineTtsConfig(model = modelConfig))
        tts = t
        loadedId = m.id
        return t
    }

    suspend fun speakerCount(m: InstalledModel): Int = lock.withLock { load(m).numSpeakers() }

    suspend fun synthesize(m: InstalledModel, text: String, speakerId: Int, speed: Float): Pcm = lock.withLock {
        val t = load(m)
        val sid = speakerId.coerceIn(0, (t.numSpeakers() - 1).coerceAtLeast(0))
        val audio = t.generate(text = text, sid = sid, speed = speed)
        if (audio.samples.isEmpty()) throw IOException("Model returned no audio (unsupported characters for this voice?)")
        Pcm(AudioUtils.floatToPcm16(audio.samples), audio.sampleRate)
    }

    /** Zero-shot cloning: speaks [text] in the voice heard in [reference] (a few seconds of clean speech). */
    suspend fun synthesizeCloned(m: InstalledModel, text: String, reference: Pcm, speed: Float): Pcm = lock.withLock {
        val t = load(m)
        val ref = FloatArray(reference.samples.size) { reference.samples[it] / 32768f }
        val cfg = GenerationConfig(speed = speed, referenceAudio = ref, referenceSampleRate = reference.sampleRate)
        val audio = t.generateWithConfig(text = text, config = cfg)
        if (audio.samples.isEmpty()) throw IOException("No audio produced. Try a clearer recording or plain English text.")
        Pcm(AudioUtils.floatToPcm16(audio.samples), audio.sampleRate)
    }

    suspend fun releaseLocked() = lock.withLock { release() }

    fun release() {
        tts?.release()
        tts = null
        loadedId = null
    }
}

/** The phone's own TTS engine (Google / Samsung etc.), restricted to voices installed for offline use. */
class SystemEngine(private val context: Context) {
    private var tts: TextToSpeech? = null
    private val pending = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val lock = Mutex()

    suspend fun init(): Boolean {
        if (tts != null) return true
        val ok = suspendCancellableCoroutine { cont ->
            var engine: TextToSpeech? = null
            engine = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts = engine
                    cont.resume(true)
                } else {
                    cont.resume(false)
                }
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {}
            override fun onDone(utteranceId: String) { pending.remove(utteranceId)?.complete(true) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) { pending.remove(utteranceId)?.complete(false) }
            override fun onError(utteranceId: String, errorCode: Int) { pending.remove(utteranceId)?.complete(false) }
        })
        return ok
    }

    fun offlineVoices(): List<Voice> {
        val all = runCatching { tts?.voices?.toList() }.getOrNull() ?: emptyList()
        return all
            .filter { !it.isNetworkConnectionRequired }
            .filter { v -> v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true }
            .sortedWith(compareBy({ it.locale.displayName }, { it.name }))
    }

    suspend fun synthesize(text: String, voiceName: String?, rate: Float, pitch: Float, workDir: File): Pcm = lock.withLock {
        val engine = tts ?: throw IOException("Phone TTS engine not ready")
        if (voiceName.isNullOrBlank()) {
            engine.defaultVoice?.let { engine.voice = it }
        } else {
            engine.voices?.firstOrNull { it.name == voiceName }?.let { engine.voice = it }
        }
        engine.setSpeechRate(rate)
        engine.setPitch(pitch)

        val maxLen = (TextToSpeech.getMaxSpeechInputLength() - 100).coerceIn(500, 3500)
        val parts = TextChunker.split(text, maxLen).map { chunk ->
            val id = UUID.randomUUID().toString()
            val f = File(workDir, "sys-$id.wav")
            val done = CompletableDeferred<Boolean>()
            pending[id] = done
            val rc = engine.synthesizeToFile(chunk, Bundle(), f, id)
            if (rc != TextToSpeech.SUCCESS) {
                pending.remove(id)
                throw IOException("Phone TTS refused the text")
            }
            val ok = withTimeout(120_000) { done.await() }
            try {
                if (!ok || !f.isFile || f.length() < 64) throw IOException("Phone TTS failed (is this voice downloaded?)")
                AudioUtils.readWav(f)
            } finally {
                f.delete()
            }
        }
        AudioUtils.concat(parts)
    }

    fun shutdown() {
        tts?.shutdown()
        tts = null
    }
}

object TextChunker {
    /** Splits on sentence / clause boundaries so no chunk exceeds [max] characters. */
    fun split(text: String, max: Int): List<String> {
        val clean = text.trim()
        if (clean.length <= max) return listOf(clean)
        val out = mutableListOf<String>()
        var rest = clean
        while (rest.length > max) {
            val window = rest.substring(0, max)
            var cut = listOf(". ", "! ", "? ", "। ", "\n", "; ", ", ")
                .map { window.lastIndexOf(it) }
                .filter { it > max / 3 }
                .maxOrNull()?.plus(1)
            if (cut == null) cut = window.lastIndexOf(' ').takeIf { it > 0 } ?: max
            out += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotBlank()) out += rest
        return out.filter { it.isNotBlank() }
    }
}
