@file:OptIn(ExperimentalMaterial3Api::class)

package com.banshpallabs.voxlocal

import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

// ---------------------------------------------------------------- theme

/**
 * Two calm palettes. Low saturation, no pure white or pure black, soft blue + soft teal accents.
 * Follows the phone's light/dark setting.
 */
@androidx.compose.runtime.Immutable
private data class Palette(
    val bg: Color, val surface1: Color, val surface2: Color, val line: Color,
    val text: Color, val muted: Color, val accent: Color, val onAccent: Color,
    val mint: Color, val selected: Color, val highlight: Color, val danger: Color, val dark: Boolean,
)

private val NightPalette = Palette(
    bg = Color(0xFF0F1115), surface1 = Color(0xFF161A20), surface2 = Color(0xFF1F242C), line = Color(0xFF2B313B),
    text = Color(0xFFE4E7ED), muted = Color(0xFF98A1B0), accent = Color(0xFF8FB3FF), onAccent = Color(0xFF0C1A33),
    mint = Color(0xFF7DD3C0), selected = Color(0xFF1D2A40), highlight = Color(0xFF162133), danger = Color(0xFFF28B82),
    dark = true,
)

private val DayPalette = Palette(
    bg = Color(0xFFF5F6F8), surface1 = Color(0xFFFFFFFF), surface2 = Color(0xFFEDF0F4), line = Color(0xFFDCE1E8),
    text = Color(0xFF1C2029), muted = Color(0xFF5E6777), accent = Color(0xFF3B63C8), onAccent = Color(0xFFFFFFFF),
    mint = Color(0xFF1A8A76), selected = Color(0xFFE2E9FA), highlight = Color(0xFFEBF1FC), danger = Color(0xFFC0392B),
    dark = false,
)

private val LocalPalette = androidx.compose.runtime.staticCompositionLocalOf { NightPalette }

private val Bg: Color @Composable get() = LocalPalette.current.bg
private val Surface1: Color @Composable get() = LocalPalette.current.surface1
private val Surface2: Color @Composable get() = LocalPalette.current.surface2
private val Accent: Color @Composable get() = LocalPalette.current.accent
private val OnAccent: Color @Composable get() = LocalPalette.current.onAccent
private val Mint: Color @Composable get() = LocalPalette.current.mint
private val TextHi: Color @Composable get() = LocalPalette.current.text
private val Muted: Color @Composable get() = LocalPalette.current.muted
private val Line: Color @Composable get() = LocalPalette.current.line
private val Selected: Color @Composable get() = LocalPalette.current.selected
private val Highlight: Color @Composable get() = LocalPalette.current.highlight
private val Danger: Color @Composable get() = LocalPalette.current.danger

private fun schemeFor(p: Palette): ColorScheme {
    val base = if (p.dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = p.accent, onPrimary = p.onAccent,
        primaryContainer = p.selected, onPrimaryContainer = p.text,
        secondary = p.mint, onSecondary = p.onAccent,
        secondaryContainer = p.selected, onSecondaryContainer = p.text,
        background = p.bg, onBackground = p.text,
        surface = p.surface1, onSurface = p.text,
        surfaceVariant = p.surface2, onSurfaceVariant = p.muted,
        surfaceContainer = p.surface1, surfaceContainerHigh = p.surface2, surfaceContainerHighest = p.surface2,
        surfaceContainerLow = p.surface1, surfaceContainerLowest = p.bg,
        outline = p.line, outlineVariant = p.line, error = p.danger,
    )
}

@Composable
private fun VoxTheme(content: @Composable () -> Unit) {
    val p = if (androidx.compose.foundation.isSystemInDarkTheme()) NightPalette else DayPalette
    androidx.compose.runtime.CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = schemeFor(p), content = content)
    }
}

private fun icon(name: String, path: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(path), fill = SolidColor(Color.Black))
        .build()

private val PauseIcon = icon("Pause", "M6,19h4V5H6v14zM14,5v14h4V5h-4z")
private val DownloadIcon = icon("Download", "M19,9h-4V3H9v6H5l7,7 7,-7zM5,18v2h14v-2H5z")
private val MicIcon = icon("Mic", "M12,14c1.66,0 2.99,-1.34 2.99,-3L15,5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v6c0,1.66 1.34,3 3,3zM17.3,11c0,3 -2.54,5.1 -5.3,5.1S6.7,14 6.7,11L5,11c0,3.41 2.72,6.23 6,6.72L11,21h2v-3.28c3.28,-0.48 6,-3.3 6,-6.72h-1.7z")
private val StopIcon = icon("Stop", "M6,6h12v12H6z")
private val WaveIcon = icon("Wave", "M7,18h2V6H7v12zM11,22h2V2h-2v20zM3,14h2v-4H3v4zM15,18h2V6h-2v12zM19,10v4h2v-4h-2z")

// ---------------------------------------------------------------- activity

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) vm.receiveShared(intent)
        Ads.gatherConsent(this)
        setContent {
            VoxTheme { App(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        vm.receiveShared(intent)
    }

    override fun onResume() {
        super.onResume()
        // Picks up voices installed in the phone's TTS settings while we were away.
        if (vm.systemReady) vm.refreshSystemVoices()
    }
}

// ---------------------------------------------------------------- shell

@Composable
private fun App(vm: MainViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var about by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }
    Scaffold(
        containerColor = Bg,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { Header { about = true } },
        bottomBar = {
            NavigationBar(containerColor = Surface1) {
                val colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = OnAccent, indicatorColor = Accent,
                    unselectedIconColor = Muted, selectedTextColor = TextHi, unselectedTextColor = Muted,
                )
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Default.Home, null) }, label = { Text("Create") }, colors = colors)
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(WaveIcon, null) }, label = { Text("Voices") }, colors = colors)
                NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Default.List, null) }, label = { Text("Library") }, colors = colors)
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> CreateScreen(vm) { tab = 1 }
                1 -> VoicesScreen(vm)
                else -> LibraryScreen(vm)
            }
        }
    }
    if (about) AboutSheet { about = false }
}

private const val SUPPORT_EMAIL = "harshapps.dev@gmail.com"

/** In-app reporting for AI-generated audio (Google Play AI-Generated Content policy). */
private fun reportAudio(ctx: android.content.Context, n: Note) {
    val body = "What's wrong with this audio?\n\n\n---\nVoice: ${n.voice}\nText: ${n.text.take(500)}\nApp: ${BuildConfig.VERSION_NAME}"
    val i = Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:$SUPPORT_EMAIL"))
        .putExtra(Intent.EXTRA_SUBJECT, "VoxLocal: report generated audio")
        .putExtra(Intent.EXTRA_TEXT, body)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(i) }
}

private const val PRIVACY_URL = "https://banshpalharsh.github.io/voxlocal/privacy-policy.html"
private const val SOURCE_URL = "https://github.com/banshpalharsh/VoxLocal"

private fun openUrl(ctx: android.content.Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
private fun AboutSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Surface1) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("VoxLocal", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextHi)
            Text("Version ${BuildConfig.VERSION_NAME} · by Banshpal Labs", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                "Your text and voice notes are made and stored on this phone. Ads are shown by Google AdMob to keep the app free.",
                color = Muted, fontSize = 13.sp,
            )
            Spacer(Modifier.height(6.dp))
            AboutRow("Rate VoxLocal on Google Play") {
                val id = ctx.packageName.removeSuffix(".test")
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure { openUrl(ctx, "https://play.google.com/store/apps/details?id=$id") }
            }
            AboutRow("Privacy policy") { openUrl(ctx, PRIVACY_URL) }
            if (Ads.privacyOptionsRequired) {
                AboutRow("Privacy & ad settings") { (ctx as? android.app.Activity)?.let { Ads.showPrivacyOptions(it) } }
            }
            AboutRow("Source code on GitHub") { openUrl(ctx, SOURCE_URL) }
            Spacer(Modifier.height(6.dp))
            Text(
                "Speech engine: sherpa-onnx (Apache-2.0). Voices: Kokoro, KittenTTS, Piper, each under its own license.",
                color = Muted, fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun AboutRow(text: String, onClick: () -> Unit) {
    Surface(onClick = onClick, color = Surface2, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(text, color = TextHi, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp))
    }
}

@Composable
private fun Header(onAbout: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Bg).statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(Accent, Mint))),
            contentAlignment = Alignment.Center,
        ) { Icon(WaveIcon, null, tint = OnAccent, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.width(12.dp))
        Column {
            Text("VoxLocal", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextHi)
            Text("Text → voice notes · 100% on-device", fontSize = 12.sp, color = Muted)
        }
        Spacer(Modifier.weight(1f))
        IconButton(onAbout) { Icon(Icons.Default.Info, "About", tint = Muted) }
    }
}

// ---------------------------------------------------------------- building blocks

@Composable
private fun Section(title: String? = null, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Surface1),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, Line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (title != null) Text(title, fontWeight = FontWeight.SemiBold, color = TextHi, fontSize = 15.sp)
            content()
        }
    }
}

@Composable
private fun Picker(label: String, value: String, options: List<VoiceOption>, enabled: Boolean = true, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Surface(
        onClick = { if (enabled) open = true },
        shape = RoundedCornerShape(14.dp),
        color = Surface2,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 11.sp, color = Muted)
                Text(value, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Default.ArrowDropDown, null, tint = Muted)
        }
    }
    if (open) {
        PickerSheet(label, value, options, onDismiss = { open = false }) { id ->
            open = false
            onPick(id)
        }
    }
}

/** Bottom-sheet list with a search box for long lists (phone voices, 100+ speakers). */
@Composable
private fun PickerSheet(title: String, selected: String, options: List<VoiceOption>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val searchable = options.size > 8
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = searchable)
    var query by remember { mutableStateOf("") }
    val shown = if (query.isBlank()) options else options.filter { it.label.contains(query.trim(), ignoreCase = true) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Surface1) {
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding()) {
            Text(title, color = TextHi, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Spacer(Modifier.height(8.dp))
            if (searchable) {
                SearchField(query, { query = it }, "Search ${options.size} options")
                Spacer(Modifier.height(8.dp))
            }
            LazyColumn(Modifier.heightIn(max = 560.dp)) {
                items(shown, key = { it.id }) { o ->
                    val isSel = o.label == selected
                    Surface(
                        onClick = { onPick(o.id) },
                        color = if (isSel) Selected else Color.Transparent,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(o.label, color = TextHi, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            if (isSel) Icon(Icons.Default.Check, null, tint = Mint, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                if (shown.isEmpty()) {
                    item { Text("Nothing matches \"$query\"", color = Muted, modifier = Modifier.padding(12.dp)) }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, hint: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        placeholder = { Text(hint, color = Muted) },
        leadingIcon = { Icon(Icons.Default.Search, null, tint = Muted) },
        trailingIcon = {
            if (value.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Default.Close, "Clear", tint = Muted) }
        },
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Accent, unfocusedBorderColor = Line,
            focusedContainerColor = Surface2, unfocusedContainerColor = Surface2,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, fmt: (Float) -> String, onChange: (Float) -> Unit, onDone: () -> Unit) {
    Column {
        Row {
            Text(label, color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(fmt(value), color = TextHi, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, onValueChangeFinished = onDone)
    }
}

@Composable
private fun ChipRow(options: List<Pair<String, Boolean>>, onClick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, (label, selected) ->
            FilterChip(
                selected = selected,
                onClick = { onClick(i) },
                label = { Text(label, fontSize = 13.sp) },
                shape = RoundedCornerShape(10.dp),
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = Surface2, labelColor = Muted,
                    selectedContainerColor = Accent, selectedLabelColor = OnAccent,
                ),
            )
        }
    }
}

private fun formatDur(s: Double): String {
    val t = s.roundToInt()
    return "%d:%02d".format(t / 60, t % 60)
}

// ---------------------------------------------------------------- create

@Composable
private fun CreateScreen(vm: MainViewModel, openVoices: () -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val isSystem = vm.engineId == SYSTEM_ENGINE
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Section {
            OutlinedTextField(
                value = vm.text,
                onValueChange = vm::updateText,
                placeholder = { Text("Type or paste what you want to say…", color = Muted) },
                minLines = 6,
                maxLines = 14,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Accent, unfocusedBorderColor = Line,
                    focusedContainerColor = Surface2, unfocusedContainerColor = Surface2,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val words = vm.text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
                // ~150 words per minute at 1.0x
                val secs = (words / 2.5f / vm.speed).roundToInt()
                Text(
                    if (words == 0) "0 words" else "$words words · about ${formatDur(secs.toDouble())}",
                    color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f),
                )
                TextButton({ clipboard.getText()?.text?.let { vm.updateText(it) } }) { Text("Paste") }
                TextButton({ vm.updateText("") }, enabled = vm.text.isNotEmpty()) { Text("Clear") }
            }
        }

        Section("Voice") {
            val engines = vm.engineOptions()
            Picker("Voice source", engines.firstOrNull { it.id == vm.engineId }?.label ?: "Phone voices", engines, !vm.busy) {
                vm.selectEngine(it)
            }
            if (isSystem) {
                val langs = vm.systemLanguages()
                if (langs.size > 1) {
                    Picker(
                        "Language (${langs.size} available offline)",
                        vm.systemLanguage ?: "All languages",
                        listOf(VoiceOption("", "All languages")) + langs.map { VoiceOption(it, it) },
                    ) { vm.selectSystemLanguage(it.ifEmpty { null }) }
                }
                val shown = vm.filteredSystemVoices()
                val current = vm.systemVoices.firstOrNull { it.id == vm.systemVoice }
                fun sysLabel(v: SysVoice) = if (vm.systemLanguage == null) "${v.language} · ${v.label}" else v.label
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Picker(
                            "Phone voice (${shown.size})",
                            current?.let { sysLabel(it) } ?: "Default voice",
                            listOf(VoiceOption("", "Default voice")) + shown.map { VoiceOption(it.id, sysLabel(it)) },
                        ) { vm.selectSystemVoice(it) }
                    }
                    IconButton({ vm.refreshSystemVoices() }) { Icon(Icons.Default.Refresh, "Refresh", tint = Muted) }
                }
                Text(
                    "Android doesn't say if a phone voice is male or female. Use Preview to hear it.",
                    color = Muted, fontSize = 11.sp,
                )
                TextButton({ openTtsSettings(ctx) }) { Text("Add phone voices (Hindi, Marathi, accents…)") }
                if (vm.installed.isEmpty()) {
                    Surface(onClick = openVoices, shape = RoundedCornerShape(14.dp), color = Highlight) {
                        Text(
                            "Want far more natural voices? Download a free neural voice pack in the Voices tab. It runs fully offline.",
                            color = TextHi, fontSize = 13.sp, modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            } else if (vm.speakers.size > 1) {
                if (vm.hasGenderInfo()) {
                    val f = vm.speakers.count { it.gender == Gender.FEMALE }
                    val m = vm.speakers.count { it.gender == Gender.MALE }
                    val opts = listOf(null to "All ${vm.speakers.size}", Gender.FEMALE to "Female $f", Gender.MALE to "Male $m")
                        .filter { it.first == null || (if (it.first == Gender.FEMALE) f else m) > 0 }
                    ChipRow(opts.map { it.second to (vm.speakerGender == it.first) }) { i -> vm.filterSpeakersBy(opts[i].first) }
                }
                val shown = vm.filteredSpeakers()
                val cur = vm.speakers.getOrNull(vm.speakerIndex)
                if (shown.size <= 120) {
                    Picker(
                        "Speaker (${shown.size})",
                        cur?.label ?: "Speaker ${vm.speakerIndex}",
                        shown.map { VoiceOption(it.id.toString(), it.label) },
                    ) { vm.selectSpeaker(it.toInt()) }
                } else {
                    LabeledSlider(
                        "Speaker (of ${vm.speakers.size})", vm.speakerIndex.toFloat(), 0f..(vm.speakers.size - 1).toFloat(),
                        { "#${it.roundToInt()}" }, { vm.selectSpeaker(it.roundToInt()) }, {},
                    )
                    Text("This pack doesn't label its speakers. Slide and tap Preview to find one you like.", color = Muted, fontSize = 11.sp)
                }
            } else if (vm.speakers.size == 1) {
                Text(vm.speakers[0].label, color = Muted, fontSize = 13.sp)
            }
            if (vm.cloneModel?.id == vm.engineId) {
                if (vm.myVoices.isEmpty()) {
                    Surface(onClick = openVoices, shape = RoundedCornerShape(14.dp), color = Highlight) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(MicIcon, null, tint = Accent)
                            Spacer(Modifier.width(10.dp))
                            Text("Record your voice first (10 seconds). Tap here.", color = TextHi, fontSize = 13.sp)
                        }
                    }
                }
                Text("English text only. Only use voices you have permission to use.", color = Muted, fontSize = 11.sp)
            }
            OutlinedButton(
                onClick = vm::preview,
                enabled = !vm.busy || vm.previewing,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(if (vm.previewing) PauseIcon else Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (vm.previewing) "Stop preview" else "Preview this voice")
            }
            LabeledSlider("Speed", vm.speed, 0.5f..2.0f, { "%.2fx".format(it) }, { vm.speed = it }, vm::persistSliders)
            if (isSystem) {
                LabeledSlider("Pitch", vm.pitch, 0.5f..2.0f, { "%.2f".format(it) }, { vm.pitch = it }, vm::persistSliders)
            }
        }

        Button(
            onClick = vm::generate,
            enabled = !vm.busy && vm.text.isNotBlank(),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            if (vm.busy) {
                CircularProgressIndicator(Modifier.size(18.dp), color = OnAccent, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(vm.busyLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Icon(WaveIcon, null)
                Spacer(Modifier.width(10.dp))
                Text("Generate voice note", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        }

        vm.lastNote?.let { n -> NoteCard(vm, n, highlight = true) }
        Spacer(Modifier.height(8.dp))
    }
}

private fun openTtsSettings(ctx: android.content.Context) {
    val tries = listOf(
        Intent("com.android.settings.TTS_SETTINGS"),
        Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
    )
    for (i in tries) {
        if (runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}

// ---------------------------------------------------------------- note card

@Composable
private fun NoteCard(vm: MainViewModel, n: Note, highlight: Boolean = false) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val isPlaying = vm.playing == n.base
    Card(
        colors = CardDefaults.cardColors(containerColor = if (highlight) Highlight else Surface1),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, if (highlight) Accent.copy(alpha = 0.5f) else Line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledIconButton(
                onClick = { vm.togglePlay(n) },
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = if (isPlaying) Mint else Accent),
                modifier = Modifier.size(48.dp),
            ) {
                Icon(if (isPlaying) PauseIcon else Icons.Default.PlayArrow, null, tint = OnAccent)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(n.text, color = TextHi, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                Spacer(Modifier.height(2.dp))
                Text(
                    "${formatDur(n.durationSec)} · ${n.voice} · " +
                        DateUtils.getRelativeTimeSpanString(n.createdAt),
                    color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton({ ctx.startActivity(vm.notesRepo.shareIntent(n, asWav = false)) }) {
                Icon(Icons.Default.Share, "Share", tint = TextHi)
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "More", tint = Muted) }
                DropdownMenu(menu, { menu = false }, Modifier.background(Surface2)) {
                    DropdownMenuItem(
                        text = { Text("Share as WAV", color = TextHi) },
                        leadingIcon = { Icon(Icons.Default.Share, null, tint = Muted) },
                        onClick = { menu = false; ctx.startActivity(vm.notesRepo.shareIntent(n, asWav = true)) },
                    )
                    DropdownMenuItem(
                        text = { Text("Save M4A to Music", color = TextHi) },
                        leadingIcon = { Icon(DownloadIcon, null, tint = Muted) },
                        onClick = { menu = false; vm.export(n, asWav = false) },
                    )
                    DropdownMenuItem(
                        text = { Text("Save WAV to Music", color = TextHi) },
                        leadingIcon = { Icon(DownloadIcon, null, tint = Muted) },
                        onClick = { menu = false; vm.export(n, asWav = true) },
                    )
                    DropdownMenuItem(
                        text = { Text("Use this text again", color = TextHi) },
                        leadingIcon = { Icon(Icons.Default.Refresh, null, tint = Muted) },
                        onClick = { menu = false; vm.updateText(n.text) },
                    )
                    DropdownMenuItem(
                        text = { Text("Report this audio", color = TextHi) },
                        leadingIcon = { Icon(Icons.Default.Warning, null, tint = Muted) },
                        onClick = { menu = false; reportAudio(ctx, n) },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = Danger) },
                        leadingIcon = { Icon(Icons.Default.Delete, null, tint = Danger) },
                        onClick = { menu = false; vm.deleteNote(n) },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- library

@Composable
private fun LibraryScreen(vm: MainViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()
    val shown = if (q.isEmpty()) vm.notes else vm.notes.filter { it.text.contains(q, true) || it.voice.contains(q, true) }
    Column(Modifier.fillMaxSize()) {
        if (vm.notes.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                Text("No voice notes yet.\nGenerate one on the Create tab.", color = Muted, fontSize = 14.sp)
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { Spacer(Modifier.height(4.dp)) }
                if (vm.notes.size > 4) {
                    item { SearchField(query, { query = it }, "Search ${vm.notes.size} notes by text or voice") }
                }
                items(shown, key = { it.base }) { n -> NoteCard(vm, n) }
                if (shown.isEmpty()) item { Text("No notes match \"$q\".", color = Muted, modifier = Modifier.padding(8.dp)) }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
        BannerAd()
    }
}

// ---------------------------------------------------------------- voices

@Composable
private fun VoicesScreen(vm: MainViewModel) {
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.importModel(it) }
    }
    var customUrl by rememberSaveable { mutableStateOf("") }
    var genderIdx by rememberSaveable { mutableIntStateOf(0) }   // 0 all, 1 female, 2 male
    var langIdx by rememberSaveable { mutableIntStateOf(0) }     // 0 all, else ModelCatalog.languages[i-1]
    val installedIds = vm.installed.map { it.id }.toSet()
    val genderFilter = when (genderIdx) { 1 -> Gender.FEMALE; 2 -> Gender.MALE; else -> null }
    val langFilter = ModelCatalog.languages.getOrNull(langIdx - 1)
    var query by rememberSaveable { mutableStateOf("") }
    var rewardFor by remember { mutableStateOf<CatalogEntry?>(null) }
    val q = query.trim()
    fun matches(vararg fields: String?) = q.isEmpty() || fields.any { it?.contains(q, ignoreCase = true) == true }
    var recordOpen by remember { mutableStateOf(false) }
    val available = ModelCatalog.entries.filter { it.id !in installedIds && it.id != ModelCatalog.CLONE_ID }
    val shown = available.filter { e ->
        (genderFilter == null || e.hasGender(genderFilter)) &&
            (langFilter == null || e.language.split(" + ").contains(langFilter)) &&
            matches(e.name, e.language, e.description, e.genderSummary, e.quality.label)
    }
    val installedShown = vm.installed.filter { m ->
        val e = ModelCatalog.byId(m.id)
        matches(m.displayName, e?.language, e?.description, e?.genderSummary)
    }
    // Big packs: offer an optional short video first (rewarded ad). Small packs download directly.
    fun startDownload(e: CatalogEntry) {
        if (e.sizeMb >= 90 && Ads.ready) rewardFor = e else vm.download(e)
    }
    rewardFor?.let { e ->
        AlertDialog(
            onDismissRequest = { rewardFor = null },
            containerColor = Surface1,
            title = { Text("Download ${e.name}", color = TextHi) },
            text = {
                Text(
                    "${e.name} is a ${e.sizeMb} MB voice pack. Watch one short video to unlock the free download. After that it works offline forever.",
                    color = Muted,
                )
            },
            confirmButton = {
                Button({ rewardFor = null; Ads.watchRewarded { vm.download(e) } }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                    Text("Watch & download")
                }
            },
            dismissButton = { TextButton({ rewardFor = null }) { Text("Not now") } },
        )
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Spacer(Modifier.height(4.dp))
            SearchField(query, { query = it }, "Search voices: Hindi, female, Kokoro…")
            Spacer(Modifier.height(6.dp))
            Text(
                "Voices are downloaded once, then everything runs on your phone. Your text never leaves the device.",
                color = Muted, fontSize = 12.sp,
            )
        }
        if (matches("my voice", "clone", "record", "own voice", "pocket")) {
            item { MyVoiceCard(vm, onRecord = { recordOpen = true }, onDownload = { startDownload(it) }) }
        }
        if (installedShown.isNotEmpty()) {
            item { SectionLabel("Installed") }
            items(installedShown.filter { !it.canClone }, key = { "i-" + it.id }) { m ->
                Section {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            val e = ModelCatalog.byId(m.id)
                            Text(m.displayName, color = TextHi, fontWeight = FontWeight.SemiBold)
                            Text(
                                listOfNotNull(
                                    e?.language,
                                    e?.genderSummary?.takeIf { it.isNotEmpty() },
                                    "${m.sizeBytes / (1024 * 1024)} MB",
                                ).joinToString(" · "),
                                color = Muted, fontSize = 12.sp,
                            )
                        }
                        OutlinedButton({ vm.selectEngine(m.id) }, enabled = !vm.busy) { Text(if (vm.engineId == m.id) "In use" else "Use") }
                        IconButton({ vm.deleteModel(m.id) }, enabled = !vm.busy) {
                            Icon(Icons.Default.Delete, "Delete", tint = Muted)
                        }
                    }
                }
            }
        }

        if (available.isNotEmpty()) {
            item { SectionLabel("Download voice packs") }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChipRow(listOf("All", "Female", "Male").mapIndexed { i, l -> l to (genderIdx == i) }) { genderIdx = it }
                    ChipRow((listOf("All languages") + ModelCatalog.languages).mapIndexed { i, l -> l to (langIdx == i) }) { langIdx = it }
                }
            }
            if (shown.isEmpty()) {
                item { Text(if (q.isNotEmpty()) "No voice packs match \"$q\"." else "No voice packs match these filters.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(4.dp)) }
            }
        }
        items(shown, key = { "c-" + it.id }) { e ->
            val progress = vm.downloads[e.id]
            Section {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(e.name, color = TextHi, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                e.language, color = Mint, fontSize = 11.sp,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp))
                                    .background(Mint.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Text(e.description, color = Muted, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Tag(e.quality.label, Accent)
                            if (e.genderSummary.isNotEmpty()) Tag(e.genderSummary, TextHi)
                            if (e.sizeMb > 0) Tag("${e.sizeMb} MB", Muted)
                        }
                    }
                    if (progress == null) {
                        FilledIconButton({ startDownload(e) }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = Accent)) {
                            Icon(DownloadIcon, "Download", tint = OnAccent)
                        }
                    } else {
                        TextButton({ vm.cancelDownload(e.id) }) { Text("Cancel") }
                    }
                }
                if (progress != null) {
                    if (progress < 0f) {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = Mint)
                    } else {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = Mint)
                        Text(if (progress >= 0.9f) "Installing…" else "${(progress / 0.9f * 100).roundToInt()}%", color = Muted, fontSize = 11.sp)
                    }
                }
            }
        }

        item { SectionLabel("Fully offline / advanced") }
        item {
            Section {
                Text(
                    "Already have a sherpa-onnx TTS pack (.tar.bz2) on your phone? Import it without internet.",
                    color = Muted, fontSize = 13.sp,
                )
                OutlinedButton({ importer.launch(arrayOf("*/*")) }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Import voice pack from storage")
                }
                OutlinedTextField(
                    value = customUrl, onValueChange = { customUrl = it },
                    singleLine = true,
                    label = { Text("Or paste a .tar.bz2 link") },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = Line),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton({ vm.downloadCustom(customUrl); customUrl = "" }, enabled = customUrl.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Text("Download from link")
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
    if (recordOpen) RecordSheet(vm) { recordOpen = false }
}

@Composable
private fun Tag(text: String, color: Color) {
    Text(
        text, color = color, fontSize = 11.sp, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun SectionLabel(t: String) {
    Text(t.uppercase(), color = Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
}

// ---------------------------------------------------------------- my voice

@Composable
private fun MyVoiceCard(vm: MainViewModel, onRecord: () -> Unit, onDownload: (CatalogEntry) -> Unit) {
    val entry = ModelCatalog.byId(ModelCatalog.CLONE_ID)
    val model = vm.cloneModel
    Card(
        colors = CardDefaults.cardColors(containerColor = Highlight),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, Accent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(Accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Icon(MicIcon, null, tint = Accent, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("My Voice", color = TextHi, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text("Hear any text in your own voice", color = Muted, fontSize = 12.sp)
                }
                Tag("Beta", Mint)
            }
            Text(
                "Record about 10 seconds once. The voice model runs on this phone and your recording never leaves it. English text only.",
                color = Muted, fontSize = 12.sp,
            )
            vm.myVoices.forEach { v ->
                val isPlaying = vm.playing == "mv-" + v.id
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ vm.togglePlayMyVoice(v) }) {
                        Icon(if (isPlaying) PauseIcon else Icons.Default.PlayArrow, "Play", tint = Accent)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(v.name, color = TextHi, fontSize = 14.sp)
                        Text("${"%.0f".format(v.durationSec)} s recording", color = Muted, fontSize = 11.sp)
                    }
                    IconButton({ vm.deleteMyVoice(v) }) { Icon(Icons.Default.Delete, "Delete", tint = Muted) }
                }
            }
            if (model == null && entry != null) {
                val progress = vm.downloads[entry.id]
                if (progress == null) {
                    Button(
                        { onDownload(entry) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Accent),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(DownloadIcon, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (entry.sizeMb > 0) "Get voice cloning (${entry.sizeMb} MB)" else "Get voice cloning")
                    }
                } else {
                    if (progress < 0f) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Mint)
                    else LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = Mint)
                    TextButton({ vm.cancelDownload(entry.id) }) { Text("Cancel download") }
                }
            }
            OutlinedButton(onRecord, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Icon(MicIcon, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (vm.myVoices.isEmpty()) "Record my voice" else "Record another voice")
            }
            if (model != null && vm.myVoices.isNotEmpty() && vm.engineId != model.id) {
                TextButton({ vm.selectEngine(model.id) }) { Text("Use My Voice on the Create tab") }
            }
        }
    }
}

@Composable
private fun RecordSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.startRecording() else vm.message = "Microphone permission is needed to record your voice"
    }
    fun startOrAsk() {
        val ok = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (ok) vm.startRecording() else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
    }
    ModalBottomSheet(
        onDismissRequest = {
            if (vm.recording) vm.finishRecording()
            vm.discardTake()
            onDismiss()
        },
        sheetState = state,
        containerColor = Surface1,
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Record your voice", color = TextHi, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            val take = vm.pendingTake
            val report = vm.pendingReport
            when {
                !vm.cloneConsent -> {
                    var agreed by remember { mutableStateOf(false) }
                    Text(
                        "VoxLocal makes a copy of a voice from a short recording. Please use it responsibly.",
                        color = Muted, fontSize = 14.sp,
                    )
                    Row(verticalAlignment = Alignment.Top) {
                        Checkbox(agreed, { agreed = it }, colors = CheckboxDefaults.colors(checkedColor = Accent))
                        Text(
                            "This is my own voice, or I have the speaker's clear permission. I won't use it to impersonate anyone or to deceive people.",
                            color = TextHi, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                    Button(
                        { vm.giveCloneConsent() }, enabled = agreed,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Accent),
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    ) { Text("Continue") }
                }
                take == null || report == null -> {
                    Text("Read this aloud at your normal pace:", color = Muted, fontSize = 13.sp)
                    Surface(color = Surface2, shape = RoundedCornerShape(16.dp)) {
                        Text(READING_TEXT, color = TextHi, fontSize = 18.sp, lineHeight = 27.sp, modifier = Modifier.padding(16.dp))
                    }
                    Text("Quiet room · phone 15–20 cm from your mouth · no music in the background", color = Muted, fontSize = 12.sp)
                    LinearProgressIndicator(
                        progress = { vm.recordLevel },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = if (vm.recordLevel > 0.95f) Danger else Mint,
                        trackColor = Surface2,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (vm.recording) "Recording… ${formatDur(vm.recordSeconds.toDouble())}" else "Tap the mic and start reading",
                            color = TextHi, fontSize = 14.sp, modifier = Modifier.weight(1f),
                        )
                        FilledIconButton(
                            onClick = { if (vm.recording) vm.finishRecording() else startOrAsk() },
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = if (vm.recording) Danger else Accent),
                            modifier = Modifier.size(64.dp),
                        ) {
                            Icon(if (vm.recording) StopIcon else MicIcon, if (vm.recording) "Stop" else "Record", tint = OnAccent, modifier = Modifier.size(28.dp))
                        }
                    }
                    if (vm.recording && vm.recordSeconds >= 8f) {
                        Text("That's enough, tap stop when you finish the sentence.", color = Mint, fontSize = 12.sp)
                    }
                }
                else -> {
                    var name by remember { mutableStateOf(if (vm.myVoices.isEmpty()) "My voice" else "My voice ${vm.myVoices.size + 1}") }
                    val color = when (report.verdict) {
                        Verdict.GOOD -> Mint
                        Verdict.OK -> Color(0xFFE5B567)
                        Verdict.BAD -> Danger
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Tag(report.verdict.label, color)
                        Spacer(Modifier.width(8.dp))
                        Text("${"%.1f".format(take.durationSec)} s recorded", color = Muted, fontSize = 12.sp)
                    }
                    report.notes.forEach { Text("• $it", color = TextHi, fontSize = 13.sp) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ vm.playTake() }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                            Icon(if (vm.playing == "__take__") PauseIcon else Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Listen")
                        }
                        OutlinedButton({ vm.discardTake() }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                            Text("Retake")
                        }
                    }
                    if (report.verdict != Verdict.BAD) {
                        OutlinedTextField(
                            value = name, onValueChange = { name = it.take(30) }, singleLine = true,
                            label = { Text("Name this voice") },
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = Line),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            { vm.saveTake(name); onDismiss() },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent),
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                        ) { Text("Save voice", fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}
