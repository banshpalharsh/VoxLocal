package com.banshpallabs.voxlocal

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

/** One offline voice from the phone's TTS engine. */
data class SysVoice(val id: String, val language: String, val langCode: String, val label: String)

private const val PREVIEW_ID = "__preview__"

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val prefs = ctx.getSharedPreferences("vox", 0)
    val models = ModelManager(ctx)
    val notesRepo = NotesRepo(ctx)
    private val sherpa = SherpaEngine()
    private val system = SystemEngine(ctx)
    private val myVoicesRepo = MyVoicesRepo(ctx)
    private val recorder = VoiceRecorder()

    // ------------------------------------------------------------ My Voice (cloning) state
    val myVoices = mutableStateListOf<MyVoice>()
    /** Reference .wav for each speaker index when the Pocket (cloning) engine is selected. */
    private val pocketRefs = mutableListOf<java.io.File>()
    var cloneConsent by mutableStateOf(prefs.getBoolean("cloneConsent", false))
        private set
    var recording by mutableStateOf(false)
        private set
    var recordLevel by mutableStateOf(0f)
        private set
    var recordSeconds by mutableStateOf(0f)
        private set
    var pendingTake by mutableStateOf<Pcm?>(null)
        private set
    var pendingReport by mutableStateOf<QualityReport?>(null)
        private set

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
    val systemVoices = mutableStateListOf<SysVoice>()
    val speakers = mutableStateListOf<SpeakerInfo>()

    /** null = all. Filters the speaker picker on the Create tab. */
    var speakerGender by mutableStateOf<Gender?>(null)
        private set
    /** null = all languages. Filters the phone voice picker. */
    var systemLanguage by mutableStateOf(prefs.getString("sysLang", null))
        private set
    val downloads = mutableStateMapOf<String, Float>()
    private val downloadJobs = HashMap<String, Job>()
    private val cancelled: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    var systemReady by mutableStateOf(false)
        private set

    private var player: MediaPlayer? = null

    init {
        refreshModels()
        refreshNotes()
        refreshMyVoices()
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

    fun selectSystemLanguage(lang: String?) {
        systemLanguage = lang
        prefs.edit().putString("sysLang", lang).apply()
        // Keep the chosen voice only if it still matches the filter.
        if (lang != null && systemVoices.firstOrNull { it.id == systemVoice }?.language != lang) {
            systemVoices.firstOrNull { it.language == lang }?.let { selectSystemVoice(it.id) }
        }
    }

    fun filteredSystemVoices(): List<SysVoice> =
        systemLanguage?.let { l -> systemVoices.filter { it.language == l } } ?: systemVoices

    fun systemLanguages(): List<String> = systemVoices.map { it.language }.distinct().sorted()

    fun filteredSpeakers(): List<SpeakerInfo> =
        speakerGender?.let { g -> speakers.filter { it.gender == g } } ?: speakers

    fun filterSpeakersBy(g: Gender?) {
        speakerGender = g
        val shown = filteredSpeakers()
        if (shown.none { it.id == speakerIndex }) shown.firstOrNull()?.let { selectSpeaker(it.id) }
    }

    fun hasGenderInfo(): Boolean = speakers.any { it.gender != Gender.UNKNOWN }

    fun persistSliders() {
        prefs.edit().putFloat("speed", speed).putFloat("pitch", pitch).apply()
    }

    fun engineOptions(): List<VoiceOption> =
        listOf(VoiceOption(SYSTEM_ENGINE, "Phone voices (built-in)")) +
            installed.map { m ->
                val e = ModelCatalog.byId(m.id)
                VoiceOption(m.id, listOfNotNull(m.displayName, e?.language, e?.genderSummary?.ifEmpty { null }).joinToString(" · "))
            }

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
                val lang = v.locale.displayName
                // Google names voices like "en-in-x-ene-local": show the short code, not the raw id.
                val code = Regex("-x-([a-z0-9]+)").find(v.name)?.groupValues?.get(1)?.uppercase()
                val name = code?.let { "Voice $it" } ?: v.name
                val hq = if (v.quality >= 400) " · HQ" else ""
                SysVoice(v.name, lang, v.locale.language, "$name$hq")
            }
        )
        if (systemLanguage != null && systemVoices.none { it.language == systemLanguage }) systemLanguage = null
    }

    private fun refreshSpeakers() {
        val m = currentModel()
        speakers.clear()
        if (m == null) return
        if (m.kind == ModelKind.POCKET) {
            // Cloning engine: "speakers" are the user's recordings plus samples shipped in the pack.
            pocketRefs.clear()
            myVoices.forEach { v ->
                speakers += SpeakerInfo(pocketRefs.size, v.name, Gender.UNKNOWN, "Your voice")
                pocketRefs += v.wav
            }
            m.sampleVoices.forEach { f ->
                val nice = f.nameWithoutExtension.replace('_', ' ').replace('-', ' ').replaceFirstChar { it.uppercase() }
                speakers += SpeakerInfo(pocketRefs.size, "Sample: $nice", Gender.UNKNOWN, "")
                pocketRefs += f
            }
            if (speakerIndex >= speakers.size) selectSpeaker(0)
            return
        }
        viewModelScope.launch {
            busy = true; busyLabel = "Loading ${m.displayName}…"
            try {
                val n = withContext(Dispatchers.Default) { sherpa.speakerCount(m) }
                speakers.clear()
                speakers.addAll(ModelCatalog.speakers(m.id, m.root.name, n))
                if (speakerGender != null && speakers.none { it.gender == speakerGender }) speakerGender = null
                // Keep the user's male/female choice when switching packs.
                if (speakerGender != null && speakers.getOrNull(speakerIndex)?.gender != speakerGender) {
                    speakers.firstOrNull { it.gender == speakerGender }?.let { selectSpeaker(it.id) }
                }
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
                        val v = systemVoices.firstOrNull { it.id == systemVoice }
                        p to (v?.let { "Phone · ${it.language} ${it.label}" } ?: "Phone · default voice")
                    } else {
                        val p = if (m.kind == ModelKind.POCKET) {
                            sherpa.synthesizeCloned(m, input, cloneReference(), speed)
                        } else {
                            sherpa.synthesize(m, input, speakerIndex, speed)
                        }
                        p to "${m.displayName} · ${speakers.getOrNull(speakerIndex)?.name ?: "Speaker $speakerIndex"}"
                    }
                }
                val note = withContext(Dispatchers.IO) { notesRepo.save(AudioUtils.padTail(pcm), input, label) }
                lastNote = note
                refreshNotes()
                val secs = (System.currentTimeMillis() - started) / 1000.0
                message = "Done in %.1fs — %.1fs of audio".format(secs, note.durationSec)
                // Every 2nd note may show an ad first; the note plays when it closes.
                Ads.afterVoiceNote { togglePlay(note) }
            } catch (t: Throwable) {
                message = "Failed: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                busy = false
            }
        }
    }

    // ------------------------------------------------------------ My Voice

    private fun cloneReference(): Pcm {
        val f = pocketRefs.getOrNull(speakerIndex)
            ?: throw java.io.IOException("Record your voice first: Voices tab → My Voice")
        return AudioUtils.readWav(f)
    }

    val cloneModel: InstalledModel? get() = installed.firstOrNull { it.kind == ModelKind.POCKET }

    fun refreshMyVoices() {
        myVoices.clear()
        myVoices.addAll(myVoicesRepo.list())
        if (currentModel()?.kind == ModelKind.POCKET) refreshSpeakers()
    }

    fun giveCloneConsent() {
        cloneConsent = true
        prefs.edit().putBoolean("cloneConsent", true).apply()
    }

    fun startRecording() {
        if (recording) return
        stopPlayback()
        pendingTake = null
        pendingReport = null
        try {
            recorder.start()
        } catch (t: Throwable) {
            message = t.message ?: "Couldn't start the microphone"
            return
        }
        recording = true
        viewModelScope.launch {
            while (recorder.isRunning) {
                recordLevel = recorder.level
                recordSeconds = recorder.samplesSoFar() / recorder.sampleRate.toFloat()
                kotlinx.coroutines.delay(80)
            }
            finishRecording() // also hit when the 25 s limit is reached
        }
    }

    fun finishRecording() {
        if (!recording) return
        recording = false
        recordLevel = 0f
        val take = VoiceQuality.clean(recorder.stop())
        pendingTake = take
        pendingReport = VoiceQuality.check(take)
    }

    fun playTake() {
        val t = pendingTake ?: return
        if (playing == "__take__") { stopPlayback(); return }
        stopPlayback()
        val f = java.io.File(ctx.cacheDir, "take.wav")
        AudioUtils.writeWav(f, t)
        playFile(f, "__take__")
    }

    fun discardTake() {
        if (playing == "__take__") stopPlayback()
        pendingTake = null
        pendingReport = null
    }

    fun saveTake(name: String) {
        val t = pendingTake ?: return
        if (playing == "__take__") stopPlayback()
        val v = myVoicesRepo.save(name.trim().ifBlank { "My voice" }, t)
        pendingTake = null
        pendingReport = null
        refreshMyVoices()
        // Jump straight to the new voice if the cloning engine is installed.
        cloneModel?.let { m ->
            selectEngine(m.id)
            speakers.indexOfFirst { it.name == v.name && it.accent == "Your voice" }.takeIf { it >= 0 }?.let { selectSpeaker(it) }
        }
        message = "Saved \"${v.name}\". Type something on Create to hear it."
    }

    fun deleteMyVoice(v: MyVoice) {
        if (playing == "mv-" + v.id) stopPlayback()
        myVoicesRepo.delete(v)
        refreshMyVoices()
    }

    fun togglePlayMyVoice(v: MyVoice) {
        if (playing == "mv-" + v.id) { stopPlayback(); return }
        stopPlayback()
        playFile(v.wav, "mv-" + v.id)
    }

    // ------------------------------------------------------------ preview

    /** Speaks a short sample with the current voice settings. Nothing is saved to the library. */
    fun preview() {
        if (busy) return
        if (playing == PREVIEW_ID) { stopPlayback(); return }
        stopPlayback()
        viewModelScope.launch {
            busy = true
            busyLabel = "Preparing preview…"
            try {
                val m = currentModel()
                val pcm = withContext(Dispatchers.Default) {
                    if (m == null) {
                        val lang = systemVoices.firstOrNull { it.id == systemVoice }?.langCode
                            ?: java.util.Locale.getDefault().language
                        system.synthesize(ModelCatalog.sampleText(lang), systemVoice, speed, pitch, ctx.cacheDir)
                    } else {
                        val spk = speakers.getOrNull(speakerIndex)
                        val lang = if (spk?.accent == "Chinese") "Chinese" else ModelCatalog.byId(m.id)?.language ?: "English"
                        if (m.kind == ModelKind.POCKET) {
                            sherpa.synthesizeCloned(m, ModelCatalog.sampleText("English"), cloneReference(), speed)
                        } else {
                            sherpa.synthesize(m, ModelCatalog.sampleText(lang), speakerIndex, speed)
                        }
                    }
                }
                val f = java.io.File(ctx.cacheDir, "preview.wav")
                withContext(Dispatchers.IO) { AudioUtils.writeWav(f, pcm) }
                playFile(f, PREVIEW_ID)
            } catch (t: Throwable) {
                message = "Preview failed: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                busy = false
            }
        }
    }

    val previewing: Boolean get() = playing == PREVIEW_ID

    // ------------------------------------------------------------ playback
    fun togglePlay(n: Note) {
        if (playing == n.base) { stopPlayback(); return }
        stopPlayback()
        playFile(if (n.m4a.isFile) n.m4a else n.wav, n.base)
    }

    private fun playFile(f: java.io.File, id: String) {
        runCatching {
            player = MediaPlayer().apply {
                setDataSource(f.path)
                setOnCompletionListener { stopPlayback() }
                prepare()
                start()
            }
            playing = id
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
        if (recording) runCatching { recorder.stop() }
        stopPlayback()
        sherpa.release()
        system.shutdown()
    }
}
