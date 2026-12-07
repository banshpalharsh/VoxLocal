package com.banshpallabs.voxlocal

/**
 * Downloadable voice packs. All are official sherpa-onnx conversions hosted on GitHub
 * (k2-fsa/sherpa-onnx, release "tts-models"). Once downloaded they run 100% on-device.
 * CI (scripts/check-model-urls.sh) checks every URL below on each build.
 */
enum class Gender(val label: String, val short: String) {
    FEMALE("Female", "F"), MALE("Male", "M"), UNKNOWN("Unknown", "?")
}

enum class Quality(val label: String) { FASTEST("Fastest"), BALANCED("Balanced"), BEST("Most natural") }

data class SpeakerInfo(val id: Int, val name: String, val gender: Gender, val accent: String) {
    val label: String
        get() = buildString {
            append(name)
            if (gender != Gender.UNKNOWN) append(" · ").append(gender.label)
            if (accent.isNotEmpty()) append(" · ").append(accent)
        }
}

data class CatalogEntry(
    val id: String,
    val name: String,
    val language: String,
    val description: String,
    val url: String,
    val sizeMb: Int = 0,
    val quality: Quality = Quality.BALANCED,
    val female: Int = 0,
    val male: Int = 0,
) {
    val voiceCount get() = female + male
    fun hasGender(g: Gender) = when (g) {
        Gender.FEMALE -> female > 0
        Gender.MALE -> male > 0
        Gender.UNKNOWN -> true
    }
    val genderSummary: String
        get() = when {
            voiceCount == 0 -> ""
            female > 0 && male > 0 -> "$voiceCount voices · ${female}F ${male}M"
            voiceCount == 1 -> if (female == 1) "Female" else "Male"
            female > 0 -> "$female female voices"
            else -> "$male male voices"
        }
}

object ModelCatalog {
    const val CLONE_ID = "sherpa-onnx-pocket-tts-int8-2026-01-26"
    private const val BASE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/"

    val entries = listOf(
        CatalogEntry(
            "kitten-nano-en-v0_2-fp16", "Kitten Nano", "English",
            "Tiny and fast. Good first download to test your phone.",
            BASE + "kitten-nano-en-v0_2-fp16.tar.bz2", 25, Quality.FASTEST, female = 4, male = 4,
        ),
        CatalogEntry(
            "kokoro-int8-en-v0_19", "Kokoro", "English",
            "US and UK accents. Slower on old phones.",
            BASE + "kokoro-int8-en-v0_19.tar.bz2", 98, Quality.BEST, female = 7, male = 4,
        ),
        CatalogEntry(
            "kokoro-int8-multi-lang-v1_1", "Kokoro Multi-lang", "English + Chinese",
            "3 English female voices plus 100 Chinese voices.",
            BASE + "kokoro-int8-multi-lang-v1_1.tar.bz2", 140, Quality.BEST, female = 58, male = 45,
        ),
        CatalogEntry(
            "sherpa-onnx-pocket-tts-int8-2026-01-26", "My Voice (Pocket TTS)", "English",
            "Clone your own voice from a 10-second recording. English text only.",
            BASE + "sherpa-onnx-pocket-tts-int8-2026-01-26.tar.bz2", 93, Quality.BEST,
        ),
        CatalogEntry(
            "vits-piper-en_US-amy-low", "Piper Amy", "English",
            "US accent, light and quick.",
            BASE + "vits-piper-en_US-amy-low.tar.bz2", 63, Quality.FASTEST, female = 1,
        ),
        CatalogEntry(
            "vits-piper-en_US-lessac-medium", "Piper Lessac", "English",
            "US accent, clear and steady. Good for long text.",
            BASE + "vits-piper-en_US-lessac-medium.tar.bz2", 64, Quality.BALANCED, female = 1,
        ),
        CatalogEntry(
            "vits-piper-en_US-libritts_r-medium", "Piper LibriTTS-R", "English",
            "904 different US speakers, male and female mixed (not labelled).",
            BASE + "vits-piper-en_US-libritts_r-medium.tar.bz2", 78, Quality.BALANCED,
        ),
        CatalogEntry(
            "vits-piper-hi_IN-pratham-medium", "Piper Pratham", "Hindi",
            "Natural Hindi, Devanagari text.",
            BASE + "vits-piper-hi_IN-pratham-medium.tar.bz2", 64, Quality.BALANCED, male = 1,
        ),
        CatalogEntry(
            "vits-piper-hi_IN-priyamvada-medium", "Piper Priyamvada", "Hindi",
            "Natural Hindi, Devanagari text.",
            BASE + "vits-piper-hi_IN-priyamvada-medium.tar.bz2", 64, Quality.BALANCED, female = 1,
        ),
    )

    val languages: List<String> = entries.flatMap { it.language.split(" + ") }.distinct()

    fun byId(id: String) = entries.firstOrNull { it.id == id }

    /** Speaker details for a pack. Unknown packs get numbered speakers with unknown gender. */
    fun speakers(modelId: String, modelFolder: String, count: Int): List<SpeakerInfo> {
        val f = modelFolder.lowercase()
        val n = count.coerceAtLeast(1)
        val entry = byId(modelId)
        return when {
            f.contains("kokoro") && f.contains("v0_19") -> List(n) { i ->
                kokoroV019.getOrNull(i)?.let { (name, g, a) -> SpeakerInfo(i, name, g, a) }
                    ?: SpeakerInfo(i, "Speaker $i", Gender.UNKNOWN, "")
            }
            f.contains("kokoro") && f.contains("v1_1") -> List(n) { i ->
                when {
                    i == 0 -> SpeakerInfo(0, "af_maple", Gender.FEMALE, "English US")
                    i == 1 -> SpeakerInfo(1, "af_sol", Gender.FEMALE, "English US")
                    i == 2 -> SpeakerInfo(2, "bf_vale", Gender.FEMALE, "English UK")
                    i <= 57 -> SpeakerInfo(i, "Chinese F%02d".format(i - 2), Gender.FEMALE, "Chinese")
                    else -> SpeakerInfo(i, "Chinese M%02d".format(i - 57), Gender.MALE, "Chinese")
                }
            }
            f.contains("kitten") -> List(n) { i ->
                if (i < 8) {
                    val g = if (i % 2 == 0) Gender.MALE else Gender.FEMALE
                    SpeakerInfo(i, "Voice ${i / 2 + 2}${g.short}", g, "English US")
                } else SpeakerInfo(i, "Speaker $i", Gender.UNKNOWN, "")
            }
            n == 1 && entry != null -> listOf(
                SpeakerInfo(
                    0, entry.name.removePrefix("Piper "),
                    when { entry.female == 1 -> Gender.FEMALE; entry.male == 1 -> Gender.MALE; else -> Gender.UNKNOWN },
                    entry.language,
                )
            )
            else -> List(n) { i -> SpeakerInfo(i, "Speaker $i", Gender.UNKNOWN, "") }
        }
    }

    private val kokoroV019 = listOf(
        Triple("Default", Gender.FEMALE, "English US"),
        Triple("Bella", Gender.FEMALE, "English US"),
        Triple("Nicole", Gender.FEMALE, "English US"),
        Triple("Sarah", Gender.FEMALE, "English US"),
        Triple("Sky", Gender.FEMALE, "English US"),
        Triple("Adam", Gender.MALE, "English US"),
        Triple("Michael", Gender.MALE, "English US"),
        Triple("Emma", Gender.FEMALE, "English UK"),
        Triple("Isabella", Gender.FEMALE, "English UK"),
        Triple("George", Gender.MALE, "English UK"),
        Triple("Lewis", Gender.MALE, "English UK"),
    )

    /** Short line used for the Preview button, in a language the voice can read. */
    fun sampleText(language: String): String = when {
        language.contains("Hindi", true) || language.startsWith("hi") -> "नमस्ते, मेरी आवाज़ कुछ ऐसी सुनाई देती है।"
        language.contains("Chinese", true) || language.startsWith("zh") -> "你好，这就是我的声音。"
        language.contains("Marathi", true) || language.startsWith("mr") -> "नमस्कार, माझा आवाज असा ऐकू येतो."
        else -> "Hi there, this is how my voice sounds in a voice note."
    }
}
