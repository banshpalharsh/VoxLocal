package dev.banshpal.voxlocal

/**
 * Downloadable voice packs. All are official sherpa-onnx conversions hosted on GitHub
 * (k2-fsa/sherpa-onnx, release "tts-models"). Once downloaded they run 100% on-device.
 * CI (scripts/check-model-urls.sh) checks every URL below on each build.
 */
data class CatalogEntry(
    val id: String,
    val name: String,
    val language: String,
    val description: String,
    val url: String,
)

object ModelCatalog {
    private const val BASE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/"

    val entries = listOf(
        CatalogEntry(
            "kitten-nano-en-v0_2-fp16", "Kitten Nano", "English",
            "Tiny and fast. 8 voices (male/female). Good first download.",
            BASE + "kitten-nano-en-v0_2-fp16.tar.bz2",
        ),
        CatalogEntry(
            "kokoro-int8-en-v0_19", "Kokoro (int8)", "English (US/UK)",
            "Most natural sounding. 11 voices. Larger download, slower on old phones.",
            BASE + "kokoro-int8-en-v0_19.tar.bz2",
        ),
        CatalogEntry(
            "kokoro-int8-multi-lang-v1_1", "Kokoro Multi-lang (int8)", "English + Chinese",
            "103 voices. Big download.",
            BASE + "kokoro-int8-multi-lang-v1_1.tar.bz2",
        ),
        CatalogEntry(
            "vits-piper-en_US-amy-low", "Piper Amy", "English (US)",
            "Single female voice, light and quick.",
            BASE + "vits-piper-en_US-amy-low.tar.bz2",
        ),
        CatalogEntry(
            "vits-piper-en_US-lessac-medium", "Piper Lessac", "English (US)",
            "Clear single voice, medium quality.",
            BASE + "vits-piper-en_US-lessac-medium.tar.bz2",
        ),
        CatalogEntry(
            "vits-piper-en_US-libritts_r-medium", "Piper LibriTTS-R", "English (US)",
            "904 different speakers in one pack.",
            BASE + "vits-piper-en_US-libritts_r-medium.tar.bz2",
        ),
        CatalogEntry(
            "vits-piper-hi_IN-pratham-medium", "Piper Pratham", "Hindi",
            "Hindi male voice.",
            BASE + "vits-piper-hi_IN-pratham-medium.tar.bz2",
        ),
        CatalogEntry(
            "vits-piper-hi_IN-priyamvada-medium", "Piper Priyamvada", "Hindi",
            "Hindi female voice.",
            BASE + "vits-piper-hi_IN-priyamvada-medium.tar.bz2",
        ),
    )

    fun byId(id: String) = entries.firstOrNull { it.id == id }

    /** Human names for speaker IDs of known multi-speaker packs. */
    fun speakerNames(modelFolder: String, count: Int): List<String> {
        val f = modelFolder.lowercase()
        val known: List<String>? = when {
            f.contains("kokoro") && f.contains("v0_19") -> listOf(
                "af (US female)", "af_bella (US female)", "af_nicole (US female)", "af_sarah (US female)",
                "af_sky (US female)", "am_adam (US male)", "am_michael (US male)", "bf_emma (UK female)",
                "bf_isabella (UK female)", "bm_george (UK male)", "bm_lewis (UK male)",
            )
            f.contains("kitten") -> listOf(
                "Voice 2 (male)", "Voice 2 (female)", "Voice 3 (male)", "Voice 3 (female)",
                "Voice 4 (male)", "Voice 4 (female)", "Voice 5 (male)", "Voice 5 (female)",
            )
            else -> null
        }
        return List(count.coerceAtLeast(1)) { i -> known?.getOrNull(i) ?: "Speaker $i" }
    }
}
