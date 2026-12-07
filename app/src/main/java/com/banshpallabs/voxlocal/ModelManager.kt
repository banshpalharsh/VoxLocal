package com.banshpallabs.voxlocal

import android.content.Context
import android.net.Uri
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

enum class ModelKind { VITS, KOKORO, KITTEN, POCKET }

data class InstalledModel(
    val id: String,
    val displayName: String,
    val kind: ModelKind,
    val root: File,
    val model: String,
    val tokens: String,
    val voices: String,
    val lexicon: String,
    val dataDir: String,
    val sizeBytes: Long,
    /** Pocket TTS file paths (lmFlow, lmMain, encoder, decoder, textConditioner, vocabJson, tokenScoresJson). */
    val pocket: Map<String, String> = emptyMap(),
    /** Sample voices shipped inside a cloning pack (reference .wav files). */
    val sampleVoices: List<File> = emptyList(),
) {
    val canClone get() = kind == ModelKind.POCKET
}

class ModelManager(private val context: Context) {

    private val modelsDir = File(context.filesDir, "models").apply { mkdirs() }

    fun installed(): List<InstalledModel> =
        modelsDir.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
            ?.mapNotNull { runCatching { detect(it) }.getOrNull() }
            ?.sortedBy { it.displayName.lowercase() }
            ?: emptyList()

    fun delete(id: String) {
        File(modelsDir, id).deleteRecursively()
    }

    /** Downloads a .tar.bz2 voice pack and installs it. [onProgress] gets 0..1, or -1 if size unknown. */
    fun download(id: String, url: String, isCancelled: () -> Boolean, onProgress: (Float) -> Unit) {
        val tmp = File(context.cacheDir, "$id.download")
        try {
            val conn = openFollowingRedirects(url)
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(256 * 1024)
                    var done = 0L
                    var lastReport = 0L
                    while (true) {
                        if (isCancelled()) throw IOException("Download cancelled")
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done - lastReport > 512 * 1024) {
                            lastReport = done
                            onProgress(if (total > 0) done.toFloat() / total * 0.9f else -1f)
                        }
                    }
                }
            }
            conn.disconnect()
            onProgress(0.92f)
            install(id, tmp.inputStream())
            onProgress(1f)
        } finally {
            tmp.delete()
        }
    }

    /** HTTPS only, follows GitHub's redirect to its asset CDN. */
    private fun openFollowingRedirects(url: String): HttpURLConnection {
        var target = URL(url)
        repeat(7) {
            if (target.protocol != "https") throw IOException("Refusing non-HTTPS URL")
            val conn = (target.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "VoxLocal/1.0")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location") ?: throw IOException("Redirect without Location")
                conn.disconnect()
                target = URL(target, loc)
                return@repeat
            }
            if (code == 404) throw IOException("This voice pack isn't published (HTTP 404)")
            if (code != 200) throw IOException("Download failed: HTTP $code")
            return conn
        }
        throw IOException("Too many redirects")
    }

    /** Installs a voice pack picked from storage (fully offline setup). Returns the new model id. */
    fun importFromUri(uri: Uri, displayName: String?): String {
        val base = (displayName ?: "imported")
            .substringBefore(".tar").substringBefore(".tgz")
            .replace(Regex("[^A-Za-z0-9_.-]"), "_")
            .ifBlank { "imported" }
        val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open file")
        install(base, stream)
        return base
    }

    private fun install(id: String, raw: InputStream) {
        val staging = File(modelsDir, ".staging-$id")
        staging.deleteRecursively()
        staging.mkdirs()
        try {
            extractTar(decompress(raw), staging)
            detect(staging) // throws if this isn't a usable TTS pack
            val final = File(modelsDir, id)
            final.deleteRecursively()
            if (!staging.renameTo(final)) throw IOException("Could not move model into place")
        } catch (t: Throwable) {
            staging.deleteRecursively()
            throw t
        }
    }

    private fun decompress(raw: InputStream): InputStream {
        val bin = BufferedInputStream(raw, 64 * 1024)
        bin.mark(4)
        val b0 = bin.read()
        val b1 = bin.read()
        val b2 = bin.read()
        bin.reset()
        return when {
            b0 == 'B'.code && b1 == 'Z'.code && b2 == 'h'.code -> BZip2CompressorInputStream(bin, true)
            b0 == 0x1f && b1 == 0x8b -> GzipCompressorInputStream(bin, true)
            else -> bin // plain .tar
        }
    }

    /** Tar extraction with path-traversal (zip-slip) and link protection. */
    private fun extractTar(input: InputStream, dest: File) {
        val destPath = dest.canonicalPath + File.separator
        TarArchiveInputStream(input).use { tar ->
            var entry = tar.nextEntry
            while (entry != null) {
                val out = File(dest, entry.name).canonicalFile
                val inside = (out.path + File.separator).startsWith(destPath)
                when {
                    !inside -> Unit // skip ../ escapes
                    entry.isSymbolicLink || entry.isLink -> Unit // never follow links from archives
                    entry.isDirectory -> out.mkdirs()
                    entry.isFile -> {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { tar.copyTo(it, 256 * 1024) }
                    }
                }
                entry = tar.nextEntry
            }
        }
    }

    private fun isRoot(dir: File) =
        File(dir, "tokens.txt").isFile || File(dir, "vocab.json").isFile

    private fun findRoot(dir: File, depth: Int = 0): File? {
        if (isRoot(dir)) return dir
        if (depth >= 3) return null
        dir.listFiles { f -> f.isDirectory }?.forEach { sub -> findRoot(sub, depth + 1)?.let { return it } }
        return null
    }

    private fun detect(installDir: File): InstalledModel {
        val root = findRoot(installDir) ?: throw IOException("Not a sherpa-onnx TTS pack (no tokens.txt)")
        detectPocket(installDir, root)?.let { return it }
        val onnx = root.listFiles { f -> f.isFile && f.name.endsWith(".onnx") }?.sortedBy { it.name }
            ?: emptyList()
        if (onnx.isEmpty()) throw IOException("No .onnx model in pack")
        // Prefer int8 / fp16 builds if a pack ships several.
        val model = onnx.firstOrNull { it.name.contains("int8") } ?: onnx.firstOrNull { it.name.contains("fp16") } ?: onnx.first()
        val voices = File(root, "voices.bin")
        val espeak = File(root, "espeak-ng-data")
        val folder = root.name.lowercase()
        val kind = when {
            voices.isFile && folder.contains("kitten") -> ModelKind.KITTEN
            voices.isFile -> ModelKind.KOKORO
            else -> ModelKind.VITS
        }
        val lexicon = when (kind) {
            ModelKind.KOKORO -> root.listFiles { f -> f.isFile && f.name.startsWith("lexicon") && f.name.endsWith(".txt") }
                ?.sortedBy { it.name }?.joinToString(",") { it.absolutePath } ?: ""
            ModelKind.VITS -> File(root, "lexicon.txt").takeIf { it.isFile }?.absolutePath ?: ""
            ModelKind.KITTEN, ModelKind.POCKET -> ""
        }
        val id = installDir.name
        val name = ModelCatalog.byId(id)?.name ?: root.name
        return InstalledModel(
            id = id,
            displayName = name,
            kind = kind,
            root = root,
            model = model.absolutePath,
            tokens = File(root, "tokens.txt").absolutePath,
            voices = if (voices.isFile) voices.absolutePath else "",
            lexicon = lexicon,
            dataDir = if (espeak.isDirectory) espeak.absolutePath else "",
            sizeBytes = installDir.walkTopDown().filter { it.isFile }.sumOf { it.length() },
        )
    }

    /** Pocket TTS (voice cloning) packs: lm_flow / lm_main / encoder / decoder / text_conditioner + vocab. */
    private fun detectPocket(installDir: File, root: File): InstalledModel? {
        val files = root.listFiles()?.filter { it.isFile } ?: return null
        fun pick(prefix: String): String? {
            val c = files.filter { it.name.startsWith(prefix) && it.name.endsWith(".onnx") }
            return (c.firstOrNull { it.name.contains("int8") } ?: c.firstOrNull())?.absolutePath
        }
        val lmMain = pick("lm_main") ?: return null
        val paths = mapOf(
            "lmFlow" to (pick("lm_flow") ?: throw IOException("Pocket pack is missing lm_flow")),
            "lmMain" to lmMain,
            "encoder" to (pick("encoder") ?: throw IOException("Pocket pack is missing encoder")),
            "decoder" to (pick("decoder") ?: throw IOException("Pocket pack is missing decoder")),
            "textConditioner" to (pick("text_conditioner") ?: throw IOException("Pocket pack is missing text_conditioner")),
            "vocabJson" to File(root, "vocab.json").absolutePath,
            "tokenScoresJson" to File(root, "token_scores.json").absolutePath,
        )
        val wavs = root.walkTopDown().filter { it.isFile && it.extension.equals("wav", true) }.sortedBy { it.name }.toList()
        val id = installDir.name
        return InstalledModel(
            id = id,
            displayName = ModelCatalog.byId(id)?.name ?: root.name,
            kind = ModelKind.POCKET,
            root = root,
            model = lmMain,
            tokens = "",
            voices = "",
            lexicon = "",
            dataDir = "",
            sizeBytes = installDir.walkTopDown().filter { it.isFile }.sumOf { it.length() },
            pocket = paths,
            sampleVoices = wavs,
        )
    }
}
