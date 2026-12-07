package com.banshpallabs.voxlocal

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.IOException

data class Note(
    val base: String,
    val text: String,
    val voice: String,
    val createdAt: Long,
    val durationSec: Double,
    val m4a: File,
    val wav: File,
)

class NotesRepo(private val context: Context) {
    val dir = File(context.filesDir, "notes").apply { mkdirs() }

    fun list(): List<Note> =
        dir.listFiles { f -> f.name.endsWith(".json") }
            ?.mapNotNull { j ->
                runCatching {
                    val o = JSONObject(j.readText())
                    val base = j.name.removeSuffix(".json")
                    Note(
                        base = base,
                        text = o.optString("text"),
                        voice = o.optString("voice"),
                        createdAt = o.optLong("createdAt"),
                        durationSec = o.optDouble("duration", 0.0),
                        m4a = File(dir, "$base.m4a"),
                        wav = File(dir, "$base.wav"),
                    )
                }.getOrNull()
            }
            ?.filter { it.m4a.isFile || it.wav.isFile }
            ?.sortedByDescending { it.createdAt }
            ?: emptyList()

    fun save(pcm: Pcm, text: String, voice: String): Note {
        val now = System.currentTimeMillis()
        val base = "vox_$now"
        val wav = File(dir, "$base.wav")
        val m4a = File(dir, "$base.m4a")
        AudioUtils.writeWav(wav, pcm)
        runCatching { AudioUtils.encodeM4a(pcm, m4a) }.onFailure { m4a.delete() }
        File(dir, "$base.json").writeText(
            JSONObject()
                .put("text", text)
                .put("voice", voice)
                .put("createdAt", now)
                .put("duration", pcm.durationSec)
                .toString()
        )
        return Note(base, text, voice, now, pcm.durationSec, m4a, wav)
    }

    fun delete(n: Note) {
        n.m4a.delete(); n.wav.delete(); File(dir, "${n.base}.json").delete()
    }

    private fun pick(n: Note, preferWav: Boolean): File =
        if (preferWav || !n.m4a.isFile) n.wav else n.m4a

    fun shareIntent(n: Note, asWav: Boolean): Intent {
        val f = pick(n, asWav)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = if (f.extension == "wav") "audio/wav" else "audio/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Send voice note")
    }

    /** Copies into the public Music/VoxLocal folder (visible in file managers & music apps). */
    fun exportToMusic(n: Note, asWav: Boolean): String {
        val f = pick(n, asWav)
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, f.name)
            put(MediaStore.Audio.Media.MIME_TYPE, if (f.extension == "wav") "audio/x-wav" else "audio/mp4")
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/VoxLocal")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Could not create file in Music")
        try {
            resolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                ?: throw IOException("Could not write to Music")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
        return "Music/VoxLocal/${f.name}"
    }
}
