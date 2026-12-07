package com.banshpallabs.voxlocal

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min
import kotlin.math.roundToInt

/** Mono 16-bit PCM in memory. */
class Pcm(val samples: ShortArray, val sampleRate: Int) {
    val durationSec: Double get() = if (sampleRate == 0) 0.0 else samples.size.toDouble() / sampleRate
}

object AudioUtils {

    fun floatToPcm16(f: FloatArray): ShortArray {
        val out = ShortArray(f.size)
        for (i in f.indices) {
            val v = (f[i].coerceIn(-1f, 1f) * 32767f).roundToInt()
            out[i] = v.toShort()
        }
        return out
    }

    /** Adds [ms] of silence at the end (sounds less abrupt in chat apps). */
    fun padTail(p: Pcm, ms: Int = 250): Pcm {
        val extra = p.sampleRate * ms / 1000
        return Pcm(p.samples.copyOf(p.samples.size + extra), p.sampleRate)
    }

    fun concat(parts: List<Pcm>): Pcm {
        require(parts.isNotEmpty())
        val sr = parts.first().sampleRate
        val total = parts.sumOf { it.samples.size }
        val out = ShortArray(total)
        var pos = 0
        for (p in parts) {
            require(p.sampleRate == sr) { "Sample rate mismatch between chunks" }
            System.arraycopy(p.samples, 0, out, pos, p.samples.size)
            pos += p.samples.size
        }
        return Pcm(out, sr)
    }

    // ---------------------------------------------------------------- WAV

    fun writeWav(file: File, pcm: Pcm) {
        val dataBytes = pcm.samples.size * 2
        DataOutputStream(FileOutputStream(file).buffered()).use { o ->
            fun le32(v: Int) { o.writeByte(v); o.writeByte(v ushr 8); o.writeByte(v ushr 16); o.writeByte(v ushr 24) }
            fun le16(v: Int) { o.writeByte(v); o.writeByte(v ushr 8) }
            o.writeBytes("RIFF"); le32(36 + dataBytes); o.writeBytes("WAVE")
            o.writeBytes("fmt "); le32(16); le16(1); le16(1)
            le32(pcm.sampleRate); le32(pcm.sampleRate * 2); le16(2); le16(16)
            o.writeBytes("data"); le32(dataBytes)
            val bb = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
            bb.asShortBuffer().put(pcm.samples)
            o.write(bb.array())
        }
    }

    /** Reads a 16-bit PCM WAV (any channel count, downmixed to mono). Walks RIFF chunks properly. */
    fun readWav(file: File): Pcm {
        RandomAccessFile(file, "r").use { raf ->
            val all = ByteArray(raf.length().toInt())
            raf.readFully(all)
            val bb = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN)
            if (all.size < 12 || String(all, 0, 4) != "RIFF" || String(all, 8, 4) != "WAVE") {
                throw IOException("Not a WAV file")
            }
            var pos = 12
            var channels = 1
            var sampleRate = 0
            var bits = 16
            var dataOff = -1
            var dataLen = 0
            while (pos + 8 <= all.size) {
                val id = String(all, pos, 4)
                val len = bb.getInt(pos + 4)
                val body = pos + 8
                when (id) {
                    "fmt " -> {
                        channels = bb.getShort(body + 2).toInt()
                        sampleRate = bb.getInt(body + 4)
                        bits = bb.getShort(body + 14).toInt()
                    }
                    "data" -> {
                        dataOff = body
                        // Some engines write 0 / garbage length while streaming; clamp to file size.
                        dataLen = if (len <= 0 || body + len > all.size) all.size - body else len
                    }
                }
                if (dataOff >= 0) break
                pos = body + len + (len and 1)
            }
            if (dataOff < 0 || sampleRate == 0) throw IOException("WAV has no data/fmt chunk")
            if (bits != 16) throw IOException("Unsupported WAV bit depth: $bits")
            val frames = dataLen / (2 * channels)
            val out = ShortArray(frames)
            for (i in 0 until frames) {
                var acc = 0
                for (c in 0 until channels) acc += bb.getShort(dataOff + (i * channels + c) * 2)
                out[i] = (acc / channels).toShort()
            }
            return Pcm(out, sampleRate)
        }
    }

    // ---------------------------------------------------------------- AAC / M4A

    /** Encodes mono PCM into an AAC-LC .m4a (what WhatsApp/Telegram/Gmail all accept). */
    fun encodeM4a(pcm: Pcm, out: File, bitRate: Int = 64_000) {
        val mime = MediaFormat.MIMETYPE_AUDIO_AAC
        val format = MediaFormat.createAudioFormat(mime, pcm.sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }
        val bytes = ByteArray(pcm.samples.size * 2)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm.samples)

        val codec = MediaCodec.createEncoderByType(mime)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        if (out.exists()) out.delete()
        val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var muxing = false
        var inOff = 0
        var inputDone = false
        var outputDone = false
        val info = MediaCodec.BufferInfo()
        try {
            while (!outputDone) {
                if (!inputDone) {
                    val idx = codec.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val buf = codec.getInputBuffer(idx)!!
                        buf.clear()
                        val n = min(buf.remaining(), bytes.size - inOff) and 0x7FFFFFFE.toInt()
                        val ptsUs = (inOff / 2).toLong() * 1_000_000L / pcm.sampleRate
                        if (n <= 0) {
                            codec.queueInputBuffer(idx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            buf.put(bytes, inOff, n)
                            codec.queueInputBuffer(idx, 0, n, ptsUs, 0)
                            inOff += n
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxing = true
                } else if (o >= 0) {
                    val ob = codec.getOutputBuffer(o)!!
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && muxing) {
                        ob.position(info.offset)
                        ob.limit(info.offset + info.size)
                        muxer.writeSampleData(track, ob, info)
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            if (muxing) runCatching { muxer.stop() }
            muxer.release()
        }
    }
}
