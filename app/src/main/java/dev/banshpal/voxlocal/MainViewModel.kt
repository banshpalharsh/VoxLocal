package dev.banshpal.voxlocal

import android.app.Application
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val SYSTEM_ENGINE = "__system__"

data class VoiceOption(val id: String, val label: String)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val prefs = ctx.getSharedPreferences("vox", 0)
    val models = ModelManager(ctx)
    val notesRepo = NotesRepo(ctx)
    private val sherpa = SherpaEngine()
    private val system = SystemEngine(ctx)

    // ------------------------------------------------------------ UI state
    var text by mutableStateOf(prefs.getString("draft", "") ?: "")
        private set
    var engineId by mutableStateOf(prefs.getString("engine", SYSTEM_ENGINE) ?: SYSTEM_ENGINE)
        private set
    var speakerIndex by mutableStateOf(prefs.getInt("speaker", 0))
        private set
    var systemVoice by mutableStateOf(prefs.getString("sysVoice", null))
        private set
    var speed by mutableStateOf(prefs.getFloat("speed", 1.0f))
    var pitch by mutableStateOf(prefs.getFloat("pitch", 1.0f))

    var busy by mutableStateOf(false)
        private set
    var busyLabel by mutableStateOf("")
        private set
    var message by mutableStateOf<String?>(null)
    var lastNote by mutableStateOf<Note?>(null)
        private set
    var playing by mutableStateOf<String?>(null)
        private set

    val installed = mutableStateListOf<InstalledModel>()
    val notes = mutableStateListOf<Note>()
    val systemVoices = mutableStateListOf<VoiceOption>()
    val speakers = mutableStateListOf<String>()
    val downloads = mutableStateMapOf<String, Float>()
    private val downloadJobs = HashMap<String, Job>()
    private val cancelled: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    var systemReady by mutableStateOf(false)
        private set

    private var player: MediaPlayer? = null

    init {
        refreshModels()
        refreshNotes()
        viewModelScope.launch {
            systemReady = system.init()
            refreshSystemVoices()
            refreshSpeakers()
        }
    }

    // ------------------------------------------------------------ inputs
    fun updateText(t: String) {
        text = t
        prefs.edit().putString("draft", t).apply()
    }

    fun receiveShared(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let { updateText(it) }
        }
    }

    fun selectEngine(id: String) {
        engineId = id
        speakerIndex = 0
        prefs.edit().putString("engine", id).putInt("speaker", 0).apply()
        refreshSpeakers()
    }

    fun selectSpeaker(i: Int) {
        speakerIndex = i
        prefs.edit().putInt("speaker", i).apply()
    }

    fun selectSystemVoice(name: String) {
        systemVoice = name
        prefs.edit().putString("sysVoice", name).apply()
    }

    fun persistSliders() {
        prefs.edit().putFloat("speed", speed).putFloat("pitch", pitch).apply()
    }

    fun engineOptions(): List<VoiceOption> =
        listOf(VoiceOption(SYSTEM_ENGINE, "Phone voices (built-in, offline)")) +
            installed.map { VoiceOption(it.id, "${it.displayName} · neural") }

    private fun currentModel(): InstalledModel? = installed.firstOrNull { it.id == engineId }

    // ------------------------------------------------------------ refreshers
    fun refreshModels() {
        installed.clear()
        installed.addAll(models.installed())
        if (engineId != SYSTEM_ENGINE && installed.none { it.id == engineId }) selectEngine(SYSTEM_ENGINE)
    }

    fun refreshNotes() {
        notes.clear()
        notes.addAll(notesRepo.list())
    }

    fun refreshSystemVoices() {
        systemVoices.clear()
        systemVoices.addAll(
            system.offlineVoices().map { v ->
                val quality = if (v.quality >= 400) " · HQ" else ""
                VoiceOption(v.name, "${v.locale.displayName} — ${v.name}$quality")
            }
        )
    }

    private fun refreshSpeakers() {
        val m = currentModel()
        speakers.clear()
        if (m == null) return
        viewModelScope.launch {
            busy = true; busyLabel = "Loading ${m.displayName}…"
            try {
                val n = withContext(Dispatchers.Default) { sherpa.speakerCount(m) }
                speakers.clear()
                speakers.addAll(ModelCatalog.speakerNames(m.root.name, n))
                if (speakerIndex >= speakers.size) selectSpeaker(0)
            } catch (t: Throwable) {
                message = "Couldn't load voice: ${t.message}"
            } finally {
                busy = false
            }
        }
    }

    // ------------------------------------------------------------ generate
    fun generate() {
        val input = text.trim()
        if (input.isEmpty() || busy) return
        stopPlayback()
        viewModelScope.launch {
            busy = true
            busyLabel = "Generating voice note on-device…"
            val started = System.currentTimeMillis()
            try {
                val m = currentModel()
                val (pcm, label) = withContext(Dispatchers.Default) {
                    if (m == null) {
                        val p = system.synthesize(input, systemVoice, speed, pitch, ctx.cacheDir)
                        p to "Phone · ${systemVoices.firstOrNull { it.id == systemVoice }?.label ?: "default voice"}"
                    } else {
                        val p = sherpa.synthesize(m, input, speakerIndex, speed)
                        p to "${m.displayName} · ${speakers.getOrNull(speakerIndex) ?: "Speaker $speakerIndex"}"
                    }
                }
                val note = withContext(Dispatchers.IO) { notesRepo.save(AudioUtils.padTail(pcm), input, label) }
                lastNote = note
                refreshNotes()
                val secs = (System.currentTimeMillis() - started) / 1000.0
                message = "Done in %.1fs — %.1fs of audio".format(secs, note.durationSec)
                togglePlay(note)
            } catch (t: Throwable) {
                message = "Failed: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                busy = false
            }
        }
    }

    // ------------------------------------------------------------ playback
    fun togglePlay(n: Note) {
        if (playing == n.base) { stopPlayback(); return }
        stopPlayback()
        val f = if (n.m4a.isFile) n.m4a else n.wav
        runCatching {
            player = MediaPlayer().apply {
                setDataSource(f.path)
                setOnCompletionListener { stopPlayback() }
                prepare()
                start()
            }
            playing = n.base
        }.onFailure { message = "Can't play: ${it.message}" }
    }

    fun stopPlayback() {
        player?.runCatching { stop() }
        player?.release()
        player = null
        playing = null
    }

    // ------------------------------------------------------------ notes
    fun deleteNote(n: Note) {
        if (playing == n.base) stopPlayback()
        notesRepo.delete(n)
        if (lastNote?.base == n.base) lastNote = null
        refreshNotes()
    }

    fun export(n: Note, asWav: Boolean) {
        viewModelScope.launch {
            message = runCatching { withContext(Dispatchers.IO) { notesRepo.exportToMusic(n, asWav) } }
                .fold({ "Saved to $it" }, { "Save failed: ${it.message}" })
        }
    }

    // ------------------------------------------------------------ voice packs
    fun download(entry: CatalogEntry) {
        if (downloads.containsKey(entry.id)) return
        downloads[entry.id] = 0f
        cancelled.remove(entry.id)
        downloadJobs[entry.id] = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    models.download(entry.id, entry.url, { entry.id in cancelled }) { p ->
                        viewModelScope.launch { if (downloads.containsKey(entry.id)) downloads[entry.id] = p }
                    }
                }
                refreshModels()
                message = "${entry.name} installed — pick it on the Create tab"
            } catch (t: Throwable) {
                message = "${entry.name}: ${t.message}"
            } finally {
                downloads.remove(entry.id)
                downloadJobs.remove(entry.id)
            }
        }
    }

    fun cancelDownload(id: String) {
        cancelled.add(id)
    }

    fun deleteModel(id: String) {
        if (busy) return
        if (engineId == id) selectEngine(SYSTEM_ENGINE)
        viewModelScope.launch {
            withContext(Dispatchers.Default) { sherpa.releaseLocked() }
            withContext(Dispatchers.IO) { models.delete(id) }
            refreshModels()
        }
    }

    fun importModel(uri: Uri) {
        if (busy) return
        viewModelScope.launch {
            busy = true; busyLabel = "Importing voice pack…"
            try {
                val name = withContext(Dispatchers.IO) {
                    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                }
                val id = withContext(Dispatchers.IO) { models.importFromUri(uri, name) }
                refreshModels()
                message = "Imported $id"
            } catch (t: Throwable) {
                message = "Import failed: ${t.message}"
            } finally {
                busy = false
            }
        }
    }

    fun downloadCustom(url: String) {
        val u = url.trim()
        if (!u.startsWith("https://")) { message = "Use an https:// link to a .tar.bz2 voice pack"; return }
        val id = u.substringAfterLast('/').substringBefore(".tar").replace(Regex("[^A-Za-z0-9_.-]"), "_")
        download(CatalogEntry(id, id, "Custom", "", u))
    }

    override fun onCleared() {
        stopPlayback()
        sherpa.release()
        system.shutdown()
    }
}
