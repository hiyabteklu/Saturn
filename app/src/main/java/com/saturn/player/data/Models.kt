package com.saturn.player.data

data class Track(
    val id: Long,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String = "",
    val folderPath: String = "",
    val durationMs: Long = 0L,
    val trackNumber: Int = 0,
    val year: Int = 0,
    val mimeType: String = "",
    val sampleRate: Int = 0,
    val bitDepth: Int = 0,
    val artUri: String? = null,
    val dateAdded: Long = 0L,
    val dateModified: Long = 0L,
    val isFavourite: Boolean = false,
    val playCount: Int = 0
) {
    val displayArtist: String get() = artist.ifBlank { "Unknown Artist" }
    val displayAlbum: String get() = album.ifBlank { "Unknown Album" }
    val formatLabel: String
        get() {
            val ext = when {
                mimeType.contains("flac", true) -> "FLAC"
                mimeType.contains("wav", true) -> "WAV"
                mimeType.contains("opus", true) -> "OPUS"
                mimeType.contains("ogg", true) -> "OGG"
                mimeType.contains("mp4", true) || mimeType.contains("aac", true) -> "AAC"
                mimeType.contains("mpeg", true) -> "MP3"
                else -> uri.substringAfterLast('.', "AUDIO").uppercase().take(5)
            }
            val sr = if (sampleRate > 0) "${sampleRate / 1000.0}".removeSuffix(".0") + " kHz" else ""
            val bd = if (bitDepth > 0) "$bitDepth-bit" else ""
            return listOf(ext, listOf(sr, bd).filter { it.isNotEmpty() }.joinToString(" / "))
                .filter { it.isNotEmpty() }
                .joinToString(" ")
        }
}

data class PlaylistSummary(
    val id: Long,
    val name: String,
    val trackCount: Int
)

enum class RepeatMode {
    OFF, ALL, ONE
}

enum class AudioOutputType {
    SPEAKER, WIRED, BLUETOOTH
}

enum class OutputClass(val id: Int, val label: String) {
    PHONE_SPEAKER(0, "Phone Speaker"),
    WIRED_IN_EAR(1, "Wired Earphones"),
    WIRED_OVER_EAR(2, "Wired Headphones"),
    WIRELESS_EARBUDS(3, "Wireless Earbuds"),
    BLUETOOTH_HEADPHONES(4, "Bluetooth Headphones"),
    BLUETOOTH_SPEAKER(5, "BT Speaker / Car"),
    USB_DAC(6, "USB DAC");

    companion object {
        fun fromId(id: Int): OutputClass = entries.firstOrNull { it.id == id } ?: WIRED_IN_EAR
    }
}

data class EqSlotState(
    val bandCount: Int = 10,          // 5, 10, 15, 20, or 31
    val x2Range: Boolean = false,     // false = +-10 dB, true = +-20 dB
    val presetIndex: Int = 0,         // index into PresetStore.EQ_PRESETS_10 (or -1 for custom)
    val gainsDb: List<Float> = List(10) { 0f }
)

enum class ThemeMode {
    NAVY, AMOLED_ABYSS, SILVER_MIST
}

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.NAVY,
    val reduceTransparency: Boolean = false,
    val reduceMotion: Boolean = false,
    val replayGainMode: Int = 0, // 0=Off, 1=Track, 2=Album
    val crossfadeSeconds: Float = 0f,
    val gaplessEnabled: Boolean = true,
    val bitPerfectEnabled: Boolean = false,
    val autoOutputPreset: Boolean = true,
    val defaultSleepMinutes: Int = 30,
    val onboardingDone: Boolean = false,
    val developerMode: Boolean = false
)

data class ResumeState(
    val queueUris: List<String> = emptyList(),
    val currentIndex: Int = 0,
    val positionMs: Long = 0L
)
