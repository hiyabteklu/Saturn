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
    // Appearance
    val themeMode: ThemeMode = ThemeMode.NAVY,
    val reduceTransparency: Boolean = false,
    val reduceMotion: Boolean = false,
    val splashAnimationEnabled: Boolean = true,
    val nowPlayingBgStyle: Int = 0,          // 0=Art blur, 1=Ambient, 2=Solid
    val spectrumStyle: Int = 0,              // 0=Bars, 1=Mirrored, 2=Waveform, 3=Scope, 4=VU
    val navBassPulseEnabled: Boolean = true,
    val fontScale: Float = 1.0f,             // 0.85..1.25
    val hapticsEnabled: Boolean = true,
    val appLanguage: String = "system",      // system | en | am

    // Playback
    val fadeOnPauseResume: Boolean = true,
    val resumeThresholdMinutes: Int = 10,    // 0=off, 1, 5, 10, 30
    val manualCrossfadeEnabled: Boolean = false,
    val crossfadeSeconds: Float = 0f,
    val gaplessEnabled: Boolean = true,
    val gapSeconds: Float = 0f,
    val replayGainMode: Int = 0,             // 0=Off, 1=Track, 2=Album
    val replayGainPreampDb: Float = 0f,
    val pitchCorrectionEnabled: Boolean = true,
    val defaultFfRewSeconds: Int = 10,       // 5, 10, 15, 30, 60
    val stopAfterCurrent: Boolean = false,
    val skipSilenceEnabled: Boolean = false,
    val defaultSleepMinutes: Int = 30,
    val openPlayerOnLaunch: Boolean = false,

    // Sound & Output
    val bitPerfectEnabled: Boolean = false,
    val autoOutputPreset: Boolean = false,
    val nativeSampleRateEnabled: Boolean = true,
    val dsdTargetRateHz: Int = 88200,        // 44100, 88200, 176400, 352800
    val safeStartVolume: Float = 0.2f,
    val tuneGuardEnabled: Boolean = true,

    // Library
    val minTrackLengthSec: Int = 10,
    val hideShortFiles: Boolean = true,
    val librarySortDefault: Int = 0,         // 0=Title, 1=Artist, 2=Album, 3=Date Added, 4=Duration
    val groupByAlbumArtist: Boolean = true,
    val excludedFolders: String = "",

    // Tags & Lyrics
    val tagCharset: String = "UTF-8",
    val artFromTagEnabled: Boolean = true,
    val lyricSourcesMode: Int = 0,           // 0=Embedded + .lrc, 1=.lrc only, 2=Embedded only
    val lyricFontSizeSp: Int = 16,
    val keepScreenOnLyrics: Boolean = false,

    // Headset & Bluetooth
    val autoStartHeadset: Boolean = false,
    val autoStartBluetooth: Boolean = false,
    val ignoreFirstBtPlay: Boolean = true,
    val pauseOnUnplug: Boolean = true,
    val resumeAfterCall: Boolean = true,
    val headsetSinglePress: Int = 0,         // 0=Play/Pause
    val headsetDoublePress: Int = 1,         // 1=Next
    val headsetTriplePress: Int = 2,         // 2=Previous
    val shakeGestureEnabled: Boolean = false,
    val shakeSensitivity: Float = 0.5f,
    val shakeAction: Int = 1,                // 0=Play/Pause, 1=Next, 2=Previous

    // Storage & Transfer
    val wifiTransferPort: Int = 8800,
    val wifiTransferPin: String = "",
    val wifiAutoStopMin: Int = 10,
    val playlistAutoBackupEnabled: Boolean = true,
    val playlistBackupKeepCount: Int = 5,

    // Notifications & Widget
    val notificationStyle: Int = 0,          // 0=Media3 Compact, 1=Expanded
    val lockScreenControls: Boolean = true,
    val widgetStyle: Int = 0,                // 0=Glass Navy, 1=Abyss Solid, 2=Minimal
    val widgetOpacity: Float = 0.92f,

    // Advanced / Onboarding
    val bufferMultiplier: Int = 2,           // 1, 2, 4, 8
    val debugLoggingEnabled: Boolean = false,
    val onboardingDone: Boolean = false,
    val developerMode: Boolean = false
)

data class ResumeState(
    val queueUris: List<String> = emptyList(),
    val currentIndex: Int = 0,
    val positionMs: Long = 0L
)

