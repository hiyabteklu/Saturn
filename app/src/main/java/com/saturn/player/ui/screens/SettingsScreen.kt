package com.saturn.player.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.saturn.player.BuildConfig
import com.saturn.player.NativeEngine.ParamId
import com.saturn.player.data.AppSettings
import com.saturn.player.data.AudioOutputType
import com.saturn.player.data.OutputClass
import com.saturn.player.data.ThemeMode
import com.saturn.player.prefs.PresetStore
import com.saturn.player.prefs.SoundPreset
import com.saturn.player.ui.DspParamSnapshot
import com.saturn.player.ui.EngineTelemetry
import com.saturn.player.ui.components.GlassChip
import com.saturn.player.ui.components.GlassIconButton
import com.saturn.player.ui.components.GlassPanel
import com.saturn.player.ui.components.SaturnHero
import com.saturn.player.ui.components.glass
import com.saturn.player.ui.components.saturnClickable
import com.saturn.player.ui.icons.SaturnIcons
import com.saturn.player.ui.theme.Motion
import com.saturn.player.ui.theme.SaturnShape
import com.saturn.player.ui.theme.SaturnSpace
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.nio.charset.Charset
import java.util.Locale

enum class SettingsCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val keywords: List<String>
) {
    PLAYBACK("Playback", "Fade, resume, crossfade, gapless, speed", SaturnIcons.Play,
        listOf("fade", "resume", "crossfade", "gapless", "gap", "replaygain", "preamp", "pitch", "balance", "mono", "rewind", "skip", "sleep", "silence", "launch")),
    SOUND_OUTPUT("Sound & Output", "Master DSP, Tune Guard, sample rate, limiter", SaturnIcons.Sliders,
        listOf("enhancement", "signature", "tune guard", "guard", "output", "high-res", "sample rate", "dsd", "bit-perfect", "limiter", "ceiling", "safe", "volume", "xruns", "cpu", "buffer")),
    LIBRARY("Library", "Folders, short files, sort, scan", SaturnIcons.Library,
        listOf("folders", "scan", "rescan", "short", "length", "sort", "album artist", "exclude")),
    TAGS_LYRICS("Tags & Lyrics", "Character set preview, art, lyrics size", SaturnIcons.Lyrics,
        listOf("charset", "tag", "unicode", "arabic", "greek", "turkish", "thai", "vietnamese", "art", "lyrics", "lrc", "font", "screen")),
    HEADSET_BT("Headset & Bluetooth", "Auto-start, buttons, shake gestures", SaturnIcons.Headphones,
        listOf("headset", "bluetooth", "unplug", "call", "button", "press", "shake", "gesture", "sensitivity")),
    APPEARANCE("Appearance", "Theme, splash, motion, visualizer, language", SaturnIcons.Palette,
        listOf("theme", "navy", "amoled", "silver mist", "transparency", "motion", "splash", "background", "spectrum", "bass", "pulse", "font", "haptics", "language", "amharic")),
    STORAGE_TRANSFER("Storage & Transfer", "Wi-Fi transfer, cache, backups", SaturnIcons.Wifi,
        listOf("wifi", "transfer", "port", "pin", "cache", "backup", "restore", "export", "import")),
    NOTIFICATIONS("Notifications & Widget", "Notification style, lock screen, widget", SaturnIcons.Bell,
        listOf("notification", "lock", "widget", "opacity", "style")),
    ADVANCED("Advanced & Developer", "Workbench, buffer multiplier, reset", SaturnIcons.Code,
        listOf("developer", "workbench", "buffer", "logging", "reset", "export", "import", "json")),
    ABOUT("About", "Version, engine specs, licences", SaturnIcons.Info,
        listOf("version", "about", "licence", "oboe", "media3", "saturn", "wisdom tower"))
}

private data class SettingSearchEntry(
    val category: SettingsCategory,
    val title: String,
    val description: String
)

private val SEARCH_INDEX = listOf(
    SettingSearchEntry(SettingsCategory.PLAYBACK, "Fade on pause / resume", "Smooth 180 ms fade without clicks"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "Resume threshold", "Remember position for long tracks"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "Manual crossfade", "Crossfade when skipping manually"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "Crossfade time", "Auto-advance overlap duration"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "Gapless playback", "No silence between album tracks"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "Gap time", "Silence inserted when gapless is off"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "ReplayGain mode", "Off, Track, or Album loudness"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "ReplayGain preamp", "Gain trim before DSP chain"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "Pitch correction", "Preserve pitch on speed change"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "Balance", "Stereo L/R constant-power balance"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "Mono output", "Sum stereo cleanly to both ears"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "FF / REW interval", "Skip step seconds"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "Stop after current", "Pause once track ends"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "Skip silence", "Trim silent intros/outros"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "Default sleep timer", "Preset minutes for sleep timer"),
    SettingSearchEntry(SettingsCategory.PLAYBACK, "Open player on launch", "Jump to Now Playing if active"),

    SettingSearchEntry(SettingsCategory.SOUND_OUTPUT, "Master enhancement", "Enable Saturn DSP chain"),
    SettingSearchEntry(SettingsCategory.SOUND_OUTPUT, "Tune Guard", "Quiet hints when boosts stack or clash"),
    SettingSearchEntry(SettingsCategory.SOUND_OUTPUT, "Output class", "Auto or manual device tuning"),
    SettingSearchEntry(SettingsCategory.SOUND_OUTPUT, "Native sample rate", "Match source rate when supported"),
    SettingSearchEntry(SettingsCategory.SOUND_OUTPUT, "DSD to PCM rate", "Target conversion rate"),
    SettingSearchEntry(SettingsCategory.SOUND_OUTPUT, "Bit-perfect mode", "Bypass enhancements when possible"),
    SettingSearchEntry(SettingsCategory.SOUND_OUTPUT, "Limiter ceiling", "Final lookahead safety ceiling"),
    SettingSearchEntry(SettingsCategory.SOUND_OUTPUT, "Safe start volume", "Low initial output gain"),
    SettingSearchEntry(SettingsCategory.SOUND_OUTPUT, "Auto-switch output preset", "Swap preset on route change"),

    SettingSearchEntry(SettingsCategory.LIBRARY, "Minimum track length", "Skip very short clips"),
    SettingSearchEntry(SettingsCategory.LIBRARY, "Hide short files", "Exclude notifications & ringtones"),
    SettingSearchEntry(SettingsCategory.LIBRARY, "Default sort order", "Title, Artist, Album, Added, Duration"),
    SettingSearchEntry(SettingsCategory.LIBRARY, "Group by album artist", "Keep compilations unified"),
    SettingSearchEntry(SettingsCategory.LIBRARY, "Rescan library", "Refresh MediaStore index"),

    SettingSearchEntry(SettingsCategory.TAGS_LYRICS, "Tag character set", "Non-Unicode tag decoding + preview"),
    SettingSearchEntry(SettingsCategory.TAGS_LYRICS, "Album art from tag", "Prefer embedded high-res covers"),
    SettingSearchEntry(SettingsCategory.TAGS_LYRICS, "Lyrics sources", "Embedded tags and .lrc files"),
    SettingSearchEntry(SettingsCategory.TAGS_LYRICS, "Lyric font size", "Text size in lyrics view"),
    SettingSearchEntry(SettingsCategory.TAGS_LYRICS, "Keep screen on for lyrics", "Prevent sleep while reading"),

    SettingSearchEntry(SettingsCategory.HEADSET_BT, "Auto-start on headset", "Play when wired headset connects"),
    SettingSearchEntry(SettingsCategory.HEADSET_BT, "Auto-start on Bluetooth", "Play when BT audio connects"),
    SettingSearchEntry(SettingsCategory.HEADSET_BT, "Ignore first BT Play", "Skip spurious AVRCP Play event"),
    SettingSearchEntry(SettingsCategory.HEADSET_BT, "Pause on unplug", "Stop when headphones disconnect"),
    SettingSearchEntry(SettingsCategory.HEADSET_BT, "Resume after call", "Continue after phone calls"),
    SettingSearchEntry(SettingsCategory.HEADSET_BT, "Headset button actions", "Single / double / triple press"),
    SettingSearchEntry(SettingsCategory.HEADSET_BT, "Shake gestures", "Shake device to skip or toggle"),

    SettingSearchEntry(SettingsCategory.APPEARANCE, "Theme", "Navy, AMOLED Abyss, Silver Mist"),
    SettingSearchEntry(SettingsCategory.APPEARANCE, "Reduce transparency", "Solid panels for battery & clarity"),
    SettingSearchEntry(SettingsCategory.APPEARANCE, "Reduce motion", "Disable drifts, sweeps, and springs"),
    SettingSearchEntry(SettingsCategory.APPEARANCE, "Splash animation", "Show animated Saturn intro"),
    SettingSearchEntry(SettingsCategory.APPEARANCE, "Now Playing background", "Art blur, ambient, or solid"),
    SettingSearchEntry(SettingsCategory.APPEARANCE, "Spectrum style", "Bars, Mirrored, Waveform, Scope, VU"),
    SettingSearchEntry(SettingsCategory.APPEARANCE, "Nav icon bass pulse", "Pulse center Saturn mark on bass"),
    SettingSearchEntry(SettingsCategory.APPEARANCE, "Font scale", "Scale UI text size"),
    SettingSearchEntry(SettingsCategory.APPEARANCE, "Haptics", "Subtle tick feedback on controls"),
    SettingSearchEntry(SettingsCategory.APPEARANCE, "Language", "System, English, Amharic"),

    SettingSearchEntry(SettingsCategory.STORAGE_TRANSFER, "Wi-Fi transfer port", "Local upload server port"),
    SettingSearchEntry(SettingsCategory.STORAGE_TRANSFER, "Wi-Fi auto-stop", "Idle shutdown timer"),
    SettingSearchEntry(SettingsCategory.STORAGE_TRANSFER, "Playlist auto-backup", "Keep recent JSON snapshots"),
    SettingSearchEntry(SettingsCategory.STORAGE_TRANSFER, "Backup keep count", "Number of snapshots retained"),

    SettingSearchEntry(SettingsCategory.NOTIFICATIONS, "Notification style", "Compact or expanded Media3"),
    SettingSearchEntry(SettingsCategory.NOTIFICATIONS, "Lock-screen controls", "Show playback controls"),
    SettingSearchEntry(SettingsCategory.NOTIFICATIONS, "Widget style", "Glass Navy, Abyss Solid, Minimal"),
    SettingSearchEntry(SettingsCategory.NOTIFICATIONS, "Widget opacity", "Adjust home widget alpha"),

    SettingSearchEntry(SettingsCategory.ADVANCED, "Developer mode", "Expose DSP workbench"),
    SettingSearchEntry(SettingsCategory.ADVANCED, "Audio buffer multiplier", "Oboe burst multiple"),
    SettingSearchEntry(SettingsCategory.ADVANCED, "Debug logging", "Enable verbose diagnostics"),
    SettingSearchEntry(SettingsCategory.ADVANCED, "Reset all settings", "Keep library, restore defaults")
)

private data class AboutSection(
    val key: String,
    val label: String,
    val title: String,
    val body: String,
    val specs: List<Pair<String, String>>
)

private fun buildAboutSections(): List<AboutSection> = listOf(
    AboutSection(
        key = "engine",
        label = "The engine",
        title = "Float32 from first sample to last",
        body = "Decoded audio is converted once to 32-bit floating point stereo and stays that way through every stage. Filter state is kept in 64-bit double precision, so low frequencies stay accurate and long filters do not drift. Every control is smoothed over 10 to 30 ms, which is why nothing clicks or zips when you move it.",
        specs = listOf(
            "Internal format" to "float32 interleaved stereo",
            "Filter state" to "64-bit double",
            "Parameter smoothing" to "10–30 ms",
            "Live parameters" to "77",
            "Output" to "low-latency native path"
        )
    ),
    AboutSection(
        key = "power",
        label = "Saturn Power",
        title = "Bass you can feel, not just hear",
        body = "Power reinforces the low end with harmonics the ear reads as deep bass, so weight survives on phone speakers and small earbuds. It follows the music dynamically, tightening on fast kicks and opening up on long notes.",
        specs = listOf(
            "Method" to "harmonic low-end reinforcement",
            "Behavior" to "dynamic, level-aware",
            "Safety" to "always feeds the final limiter"
        )
    ),
    AboutSection(
        key = "spatial",
        label = "Saturn Spatial Suite",
        title = "Width and depth, with a solid center",
        body = "Spatial works on mid and side content separately and on the timing and phase between channels, so the stage opens up without hollowing out vocals. It stays phase-coherent, which means it folds down to mono without surprises.",
        specs = listOf(
            "Processing" to "mid/side with timing and phase shaping",
            "Center image" to "preserved",
            "Mono compatibility" to "maintained"
        )
    ),
    AboutSection(
        key = "crystal",
        label = "Saturn Crystal",
        title = "The air that compression took away",
        body = "Crystal restores high-frequency detail by regenerating the harmonics above what the file still holds, kept inside a controlled band and level. Voices gain presence, cymbals regain shimmer, and sibilance is watched so it never turns sharp.",
        specs = listOf(
            "Method" to "band-limited harmonic regeneration",
            "Focus" to "presence and air",
            "Control" to "amount with built-in ceiling"
        )
    ),
    AboutSection(
        key = "eq",
        label = "Equalizer",
        title = "Four slots, one clean curve",
        body = "Each of the four slots is an independent EQ. Choose 5, 10, 15, 20 or 31 bands, set up to 20 dB of range, start from one of 28 presets or draw your own. Slots can be stacked or switched, and every move is smoothed.",
        specs = listOf(
            "Slots" to "4",
            "Band layouts" to "5 / 10 / 15 / 20 / 31",
            "Range" to "±20 dB",
            "Presets" to "28"
        )
    ),
    AboutSection(
        key = "room",
        label = "Room",
        title = "A space around the sound",
        body = "Convolution places the music inside a measured-style space, with early reflections first and a natural tail after. You decide the mix, from a hint of air to a full hall.",
        specs = listOf(
            "Method" to "convolution reverb",
            "Control" to "wet/dry mix",
            "Tail" to "natural decay"
        )
    ),
    AboutSection(
        key = "protection",
        label = "Level and protection",
        title = "Loud enough, never too loud",
        body = "Automatic gain control keeps loudness steady between songs. A lookahead limiter, always the last stage, sees peaks before they arrive and holds them under the ceiling. Starting volume is kept low on purpose, to protect your ears.",
        specs = listOf(
            "Final stage" to "lookahead limiter (-1.0 dBFS)",
            "Gain control" to "AGC (off by default)",
            "A/B comparison" to "loudness-matched (off by default)",
            "Default gain" to "1.0"
        )
    ),
    AboutSection(
        key = "playback",
        label = "Playback",
        title = "Built for a real library",
        body = "Playlists, lyrics, presets, a home-screen widget and offline playback all sit on the same engine. Nothing is sent anywhere. Your library and your settings stay on your device.",
        specs = listOf(
            "Library" to "on-device",
            "Playlists" to "yes, with M3U",
            "Lyrics" to "yes",
            "Widget" to "4×2"
        )
    ),
    AboutSection(
        key = "madeby",
        label = "Made by",
        title = "Wisdom Tower LAB",
        body = "Saturn is designed, written and tuned by Wisdom Tower LAB and its audio engineers. Every preset was auditioned on headphones, speakers and cheap earbuds before it shipped, because good sound should hold up everywhere.",
        specs = listOf(
            "Developer" to "Wisdom Tower LAB",
            "Version" to "${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"
        )
    )
)

/**
 * Searchable 10-category glass Settings screen (Batch U8 & U12):
 * - LazyColumn index & detail panes with stable keys and animateItemPlacement()
 * - 150 ms debounced search filtering off the main thread (Dispatchers.Default)
 * - Friendly 15 sp / 12 sp row rhythm & Tune Guard toggle
 * - Full rewritten About page with SaturnHero and verbatim Open Source Licences
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    dsp: DspParamSnapshot,
    telemetry: EngineTelemetry,
    activeOutputClass: OutputClass,
    outputPresetMap: Map<AudioOutputType, String>,
    userPresets: List<SoundPreset>,
    initialCategory: SettingsCategory? = null,
    initialHighlightTitle: String? = null,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSetParam: (ParamId, Float) -> Unit,
    onSelectOutputClass: (OutputClass) -> Unit,
    onApplySignature: () -> Unit,
    onSetOutputPreset: (AudioOutputType, String) -> Unit,
    onRescanLibrary: () -> Unit,
    onResetAllSettings: () -> Unit,
    onOpenDeveloperWorkbench: () -> Unit,
    onReplayTour: () -> Unit = {},
    onOpenTuneGuardSetting: () -> Unit = {},
    onWifiTransfer: () -> Unit = {},
    contentPadding: PaddingValues
) {
    val palette = SaturnTheme.palette
    var selectedCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    var searchQuery by remember { mutableStateOf("") }
    var highlightedTitle by remember(initialHighlightTitle) { mutableStateOf(initialHighlightTitle) }
    var showResetAllConfirm by remember { mutableStateOf(false) }
    var searchMatches by remember { mutableStateOf<List<SettingSearchEntry>>(emptyList()) }

    // 150 ms debounced search filtered on Dispatchers.Default
    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            searchMatches = emptyList()
            return@LaunchedEffect
        }
        delay(150L)
        searchMatches = withContext(Dispatchers.Default) {
            SEARCH_INDEX.filter {
                it.title.contains(q, true) ||
                    it.description.contains(q, true) ||
                    it.category.title.contains(q, true)
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isTablet = maxWidth >= 840.dp
        val activeCategory = selectedCategory ?: if (isTablet) SettingsCategory.PLAYBACK else null

        val indexPane: @Composable (Modifier) -> Unit = { mod ->
            LazyColumn(
                modifier = mod,
                contentPadding = PaddingValues(
                    top = contentPadding.calculateTopPadding() + SaturnSpace.md,
                    bottom = contentPadding.calculateBottomPadding() + SaturnSpace.xxl,
                    start = SaturnSpace.lg,
                    end = SaturnSpace.lg
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "header") {
                    Text("Settings", style = SaturnType.TitleLarge, color = palette.textPrimary)
                }

                item(key = "search") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glass(cornerRadius = 16.dp)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(SaturnIcons.Search, contentDescription = null, tint = palette.textTertiary, modifier = Modifier.size(18.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text("Search all settings", fontSize = 15.sp, color = palette.textTertiary)
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = SaturnType.Body.copy(fontSize = 15.sp, color = palette.textPrimary),
                                cursorBrush = SolidColor(palette.textPrimary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Icon(
                                SaturnIcons.Close,
                                contentDescription = "Clear search",
                                tint = palette.textSecondary,
                                modifier = Modifier
                                    .size(20.dp)
                                    .saturnClickable(shape = RoundedCornerShape(8.dp)) { searchQuery = "" }
                            )
                        }
                    }
                }

                if (searchQuery.isNotBlank()) {
                    if (searchMatches.isEmpty()) {
                        item(key = "empty_search") {
                            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                                Text("No settings match \"$searchQuery\".", fontSize = 14.sp, color = palette.textTertiary)
                            }
                        }
                    } else {
                        items(searchMatches, key = { "${it.category.name}_${it.title}" }) { entry ->
                            val rowShape = RoundedCornerShape(18.dp)
                            GlassPanel(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItemPlacement()
                                    .saturnClickable(shape = rowShape) {
                                        selectedCategory = entry.category
                                        highlightedTitle = entry.title
                                        searchQuery = ""
                                    },
                                cornerRadius = 18.dp,
                                contentPadding = 14.dp
                            ) {
                                Row(
                                    modifier = Modifier.heightIn(min = 44.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(entry.category.icon, contentDescription = null, tint = palette.textTitle, modifier = Modifier.size(18.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(entry.title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                                        Text("${entry.category.title} · ${entry.description}", fontSize = 12.sp, color = palette.textTertiary)
                                    }
                                    Icon(SaturnIcons.ChevronRight, contentDescription = null, tint = palette.textTertiary, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                } else {
                    item(key = "quick_actions") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                QuickSettingsCard(
                                    label = "Scan library",
                                    icon = SaturnIcons.Scan,
                                    onClick = onRescanLibrary,
                                    modifier = Modifier.weight(1f)
                                )
                                QuickSettingsCard(
                                    label = "Wi-Fi transfer",
                                    icon = SaturnIcons.Wifi,
                                    onClick = onWifiTransfer,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                QuickSettingsCard(
                                    label = "Backup",
                                    icon = SaturnIcons.Backup,
                                    onClick = {
                                        selectedCategory = SettingsCategory.STORAGE_TRANSFER
                                        highlightedTitle = "Playlist auto-backup"
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                QuickSettingsCard(
                                    label = "About",
                                    icon = SaturnIcons.Info,
                                    onClick = {
                                        selectedCategory = SettingsCategory.ABOUT
                                        highlightedTitle = null
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    items(SettingsCategory.entries, key = { it.name }) { cat ->
                        val isSel = isTablet && cat == activeCategory
                        val rowShape = RoundedCornerShape(20.dp)
                        GlassPanel(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItemPlacement()
                                .saturnClickable(shape = rowShape) {
                                    selectedCategory = cat
                                    highlightedTitle = null
                                },
                            cornerRadius = 20.dp,
                            selected = isSel,
                            glowActive = isSel,
                            contentPadding = 14.dp
                        ) {
                            Row(
                                modifier = Modifier.heightIn(min = 44.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(modifier = Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                                    Icon(cat.icon, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(20.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(cat.title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                                    Text(cat.subtitle, fontSize = 12.sp, color = palette.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(SaturnIcons.ChevronRight, contentDescription = null, tint = palette.textTertiary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        val detailPane: @Composable (SettingsCategory, Modifier, Boolean) -> Unit = { cat, mod, showBack ->
            SettingsCategoryPage(
                category = cat,
                settings = settings,
                dsp = dsp,
                telemetry = telemetry,
                activeOutputClass = activeOutputClass,
                outputPresetMap = outputPresetMap,
                userPresets = userPresets,
                highlightedTitle = highlightedTitle,
                showBack = showBack,
                onBack = { selectedCategory = null; highlightedTitle = null },
                onResetPage = { resetCategory(cat, onUpdateSettings, onSetParam) },
                onUpdateSettings = onUpdateSettings,
                onSetParam = onSetParam,
                onSelectOutputClass = onSelectOutputClass,
                onApplySignature = onApplySignature,
                onSetOutputPreset = onSetOutputPreset,
                onRescanLibrary = onRescanLibrary,
                onRequestResetAll = { showResetAllConfirm = true },
                onOpenDeveloperWorkbench = onOpenDeveloperWorkbench,
                onReplayTour = onReplayTour,
                onOpenTuneGuard = {
                    selectedCategory = SettingsCategory.SOUND_OUTPUT
                    highlightedTitle = "Tune Guard"
                    onOpenTuneGuardSetting()
                },
                contentPadding = contentPadding,
                modifier = mod
            )
        }

        if (isTablet) {
            Row(modifier = Modifier.fillMaxSize()) {
                indexPane(Modifier.width(340.dp).fillMaxHeight())
                detailPane(activeCategory ?: SettingsCategory.PLAYBACK, Modifier.weight(1f).fillMaxHeight(), false)
            }
        } else {
            val cat = selectedCategory
            if (cat == null) {
                indexPane(Modifier.fillMaxSize())
            } else {
                detailPane(cat, Modifier.fillMaxSize(), true)
            }
        }
    }

    if (showResetAllConfirm) {
        Dialog(
            onDismissRequest = { showResetAllConfirm = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showResetAllConfirm = false }
                    )
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                GlassPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    cornerRadius = SaturnShape.PanelRadius,
                    contentPadding = 20.dp
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Reset all settings", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                        Text(
                            "Restore every setting to its safe default? Your music library and playlists will be kept.",
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = palette.textSecondary
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            GlassChip("Cancel", selected = false, onClick = { showResetAllConfirm = false })
                            Spacer(Modifier.width(10.dp))
                            GlassChip("Reset", selected = true, onClick = {
                                onResetAllSettings()
                                showResetAllConfirm = false
                            })
                        }
                    }
                }
            }
        }
    }
}

private fun resetCategory(
    cat: SettingsCategory,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSetParam: (ParamId, Float) -> Unit
) {
    when (cat) {
        SettingsCategory.PLAYBACK -> {
            onUpdateSettings {
                it.copy(
                    fadeOnPauseResume = true, resumeThresholdMinutes = 10,
                    manualCrossfadeEnabled = false, crossfadeSeconds = 0f,
                    gaplessEnabled = true, gapSeconds = 0f, replayGainMode = 0,
                    replayGainPreampDb = 0f, pitchCorrectionEnabled = true,
                    defaultFfRewSeconds = 10, stopAfterCurrent = false,
                    skipSilenceEnabled = false, defaultSleepMinutes = 30,
                    openPlayerOnLaunch = false
                )
            }
            onSetParam(ParamId.BALANCE, 0f)
            onSetParam(ParamId.MONO_OUTPUT, 0f)
        }
        SettingsCategory.SOUND_OUTPUT -> {
            onUpdateSettings {
                it.copy(
                    bitPerfectEnabled = false, autoOutputPreset = false,
                    nativeSampleRateEnabled = true, dsdTargetRateHz = 88200,
                    safeStartVolume = 1.0f, tuneGuardEnabled = true
                )
            }
            onSetParam(ParamId.ENHANCEMENT_ENABLED, 1f)
            onSetParam(ParamId.LIMITER_CEILING_DB, -1.0f)
        }
        SettingsCategory.LIBRARY -> onUpdateSettings {
            it.copy(minTrackLengthSec = 10, hideShortFiles = true, librarySortDefault = 0, groupByAlbumArtist = true, excludedFolders = "")
        }
        SettingsCategory.TAGS_LYRICS -> onUpdateSettings {
            it.copy(tagCharset = "UTF-8", artFromTagEnabled = true, lyricSourcesMode = 0, lyricFontSizeSp = 16, keepScreenOnLyrics = false)
        }
        SettingsCategory.HEADSET_BT -> onUpdateSettings {
            it.copy(
                autoStartHeadset = false, autoStartBluetooth = false, ignoreFirstBtPlay = true,
                pauseOnUnplug = true, resumeAfterCall = true,
                headsetSinglePress = 0, headsetDoublePress = 1, headsetTriplePress = 2,
                shakeGestureEnabled = false, shakeSensitivity = 0.5f, shakeAction = 1
            )
        }
        SettingsCategory.APPEARANCE -> onUpdateSettings {
            it.copy(
                themeMode = ThemeMode.NAVY, reduceTransparency = false, reduceMotion = false,
                splashAnimationEnabled = true, nowPlayingBgStyle = 0, spectrumStyle = 0,
                navBassPulseEnabled = true, fontScale = 1.0f, hapticsEnabled = true, appLanguage = "system"
            )
        }
        SettingsCategory.STORAGE_TRANSFER -> onUpdateSettings {
            it.copy(wifiTransferPort = 8800, wifiTransferPin = "", wifiAutoStopMin = 10, playlistAutoBackupEnabled = true, playlistBackupKeepCount = 5)
        }
        SettingsCategory.NOTIFICATIONS -> onUpdateSettings {
            it.copy(notificationStyle = 0, lockScreenControls = true, widgetStyle = 0, widgetOpacity = 0.92f)
        }
        SettingsCategory.ADVANCED -> onUpdateSettings {
            it.copy(bufferMultiplier = 2, debugLoggingEnabled = false, developerMode = false)
        }
        SettingsCategory.ABOUT -> Unit
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SettingsCategoryPage(
    category: SettingsCategory,
    settings: AppSettings,
    dsp: DspParamSnapshot,
    telemetry: EngineTelemetry,
    activeOutputClass: OutputClass,
    outputPresetMap: Map<AudioOutputType, String>,
    userPresets: List<SoundPreset>,
    highlightedTitle: String?,
    showBack: Boolean,
    onBack: () -> Unit,
    onResetPage: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSetParam: (ParamId, Float) -> Unit,
    onSelectOutputClass: (OutputClass) -> Unit,
    onApplySignature: () -> Unit,
    onSetOutputPreset: (AudioOutputType, String) -> Unit,
    onRescanLibrary: () -> Unit,
    onRequestResetAll: () -> Unit,
    onOpenDeveloperWorkbench: () -> Unit,
    onReplayTour: () -> Unit,
    onOpenTuneGuard: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val palette = SaturnTheme.palette
    val allPresets = PresetStore.BUILT_IN_PRESETS + userPresets
    val aboutSections = remember { buildAboutSections() }
    val reduceMotion = SaturnTheme.reduceMotion
    fun hi(title: String) = highlightedTitle != null && title.contains(highlightedTitle, true)

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + SaturnSpace.md,
            bottom = contentPadding.calculateBottomPadding() + SaturnSpace.xxl,
            start = SaturnSpace.lg,
            end = SaturnSpace.lg
        ),
        verticalArrangement = Arrangement.spacedBy(SaturnSpace.md)
    ) {
        item(key = "cat_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (showBack) {
                    GlassIconButton(size = 44.dp, onClick = onBack, contentDescription = "Back to settings") {
                        Icon(SaturnIcons.Back, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(19.dp))
                    }
                }
                Text(
                    text = category.title,
                    style = SaturnType.Title,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (category != SettingsCategory.ABOUT) {
                    GlassChip(text = "Reset", selected = false, onClick = onResetPage)
                }
            }
        }

        if (category == SettingsCategory.ABOUT) {
            item(key = "about_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SaturnHero(
                        isPlaying = false,
                        staticOnly = true,
                        modifier = Modifier.width(210.dp)
                    )
                    Text("SATURN", style = SaturnType.TitleLarge, color = palette.textPrimary)
                    Text(
                        "Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                        style = SaturnType.NumeralSmall,
                        color = palette.textSecondary
                    )
                    Text(
                        "Saturn is a personal audio engine built by Wisdom Tower LAB. We wanted one place where precision, depth and clarity were the starting point, so every stage is built in house and tuned by ear by our audio engineers.",
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }

            itemsIndexed(aboutSections, key = { _, s -> "about_${s.key}" }) { index, section ->
                StaggeredAboutCard(
                    index = index,
                    reduceMotion = reduceMotion,
                    section = section,
                    showShortcuts = index == 0,
                    onReplayTour = onReplayTour,
                    onOpenTuneGuard = onOpenTuneGuard
                )
            }

            item(key = "about_credit") {
                Text(
                    text = "Developed by Wisdom Tower LAB and its audio engineers.",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
            }

            // Unchanged OPEN SOURCE LICENCES block (legal requirement)
            item(key = "about_licences") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("OPEN SOURCE LICENCES", style = SaturnType.LabelCaps, color = palette.textTertiary)
                    Text(
                        "Google Oboe (Apache 2.0) · AndroidX Media3 (Apache 2.0) · Jetpack Compose · Room · DataStore · Coil · Optional FFmpeg decoder under LGPL v2.1+.",
                        style = SaturnType.Caption,
                        color = palette.textTertiary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            item(key = "cat_body_${category.name}") {
                GlassPanel(modifier = Modifier.fillMaxWidth().animateItemPlacement()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        when (category) {
                            SettingsCategory.PLAYBACK -> {
                                SettingSectionHeader("Transitions")
                                SettingSwitch("Fade on pause / resume", "Gentle 180 ms ramp prevents clicks", settings.fadeOnPauseResume, { v -> onUpdateSettings { it.copy(fadeOnPauseResume = v) } }, hi("Fade"))
                                SettingChoice(
                                    title = "Resume threshold",
                                    subtitle = "Save track position if longer than threshold",
                                    options = listOf("Off", "1 min", "5 min", "10 min", "30 min"),
                                    selectedIndex = listOf(0, 1, 5, 10, 30).indexOf(settings.resumeThresholdMinutes).coerceAtLeast(0),
                                    onSelectIndex = { i -> onUpdateSettings { it.copy(resumeThresholdMinutes = listOf(0, 1, 5, 10, 30)[i]) } },
                                    highlighted = hi("Resume")
                                )
                                SettingSwitch("Manual crossfade", "Crossfade on next / previous skips", settings.manualCrossfadeEnabled, { v -> onUpdateSettings { it.copy(manualCrossfadeEnabled = v) } }, hi("Manual crossfade"))
                                SettingSlider("Crossfade time", "Long-press title to reset", settings.crossfadeSeconds, 0f..12f, 0f, String.format(Locale.US, "%.1f s", settings.crossfadeSeconds), {}, hi("Crossfade time"), formatLabel = { String.format(Locale.US, "%.1f s", it) }, onValueCommit = { s -> onUpdateSettings { it.copy(crossfadeSeconds = s) } })
                                SettingSwitch("Gapless playback", "Seamless album transitions", settings.gaplessEnabled, { v -> onUpdateSettings { it.copy(gaplessEnabled = v) } }, hi("Gapless"))
                                SettingSlider("Gap time", "Silence between tracks when gapless is off", settings.gapSeconds, 0f..10f, 0f, String.format(Locale.US, "%.1f s", settings.gapSeconds), {}, hi("Gap time"), formatLabel = { String.format(Locale.US, "%.1f s", it) }, onValueCommit = { s -> onUpdateSettings { it.copy(gapSeconds = s) } })

                                SettingSectionHeader("Gain & output")
                                SettingChoice(
                                    title = "ReplayGain mode",
                                    subtitle = "Normalize loudness across tracks or albums",
                                    options = listOf("Off", "Track", "Album"),
                                    selectedIndex = settings.replayGainMode.coerceIn(0, 2),
                                    onSelectIndex = { i -> onUpdateSettings { it.copy(replayGainMode = i) } },
                                    highlighted = hi("ReplayGain mode")
                                )
                                SettingSlider("ReplayGain preamp", "Preamp trim before DSP", settings.replayGainPreampDb, -12f..12f, 0f, String.format(Locale.US, "%+.1f dB", settings.replayGainPreampDb), {}, hi("preamp"), formatLabel = { String.format(Locale.US, "%+.1f dB", it) }, onValueCommit = { v -> onUpdateSettings { it.copy(replayGainPreampDb = v) } })
                                SettingSwitch("Pitch correction", "Use WSOLA when changing speed", settings.pitchCorrectionEnabled, { v -> onUpdateSettings { it.copy(pitchCorrectionEnabled = v) } }, hi("Pitch"))
                                SettingSlider("Balance", "Left / Right constant-power", dsp.balance, -100f..100f, 0f, if (dsp.balance == 0f) "Center" else String.format(Locale.US, "%+.0f", dsp.balance), { v -> onSetParam(ParamId.BALANCE, v) }, hi("Balance"), formatLabel = { if (kotlin.math.abs(it) < 0.5f) "Center" else String.format(Locale.US, "%+.0f", it) })
                                SettingSwitch("Mono output", "Sum stereo cleanly to both channels", dsp.monoOutput, { v -> onSetParam(ParamId.MONO_OUTPUT, if (v) 1f else 0f) }, hi("Mono"))

                                SettingSectionHeader("Controls")
                                SettingChoice(
                                    title = "FF / REW interval",
                                    subtitle = "Seek step for buttons & notifications",
                                    options = listOf("5 s", "10 s", "15 s", "30 s", "60 s"),
                                    selectedIndex = listOf(5, 10, 15, 30, 60).indexOf(settings.defaultFfRewSeconds).coerceAtLeast(1),
                                    onSelectIndex = { i -> onUpdateSettings { it.copy(defaultFfRewSeconds = listOf(5, 10, 15, 30, 60)[i]) } },
                                    highlighted = hi("interval")
                                )
                                SettingSwitch("Stop after current", "Pause when the current song ends", settings.stopAfterCurrent, { v -> onUpdateSettings { it.copy(stopAfterCurrent = v) } }, hi("Stop after"))
                                SettingSwitch("Skip silence", "Trim prolonged silence at edges", settings.skipSilenceEnabled, { v -> onUpdateSettings { it.copy(skipSilenceEnabled = v) } }, hi("Skip silence"))
                                SettingStepper("Default sleep timer", "Minutes used on quick toggle", settings.defaultSleepMinutes, 5..180, 5, "min", { m -> onUpdateSettings { it.copy(defaultSleepMinutes = m) } }, hi("sleep"))
                                SettingSwitch("Open player on launch", "Jump to Now Playing if a track is active", settings.openPlayerOnLaunch, { v -> onUpdateSettings { it.copy(openPlayerOnLaunch = v) } }, hi("Open player"))
                            }

                            SettingsCategory.SOUND_OUTPUT -> {
                                SettingSectionHeader("Engine")
                                SettingSwitch("Master enhancement", "Run Saturn DSP processing chain", dsp.enhancementEnabled, { v -> onSetParam(ParamId.ENHANCEMENT_ENABLED, if (v) 1f else 0f) }, hi("enhancement"))
                                SettingSwitch("Tune Guard", "Show quiet hints when boosts stack or clash", settings.tuneGuardEnabled, { v -> onUpdateSettings { it.copy(tuneGuardEnabled = v) } }, hi("Tune Guard"))
                                SettingAction("Signature tuning", "Apply defaults for ${activeOutputClass.label}", "Apply", onApplySignature, accent = true)
                                SettingChoice(
                                    title = "Output class",
                                    subtitle = "Tuning profile for active listening device",
                                    options = OutputClass.entries.map { it.label },
                                    selectedIndex = activeOutputClass.id.coerceIn(0, OutputClass.entries.lastIndex),
                                    onSelectIndex = { idx -> onSelectOutputClass(OutputClass.fromId(idx)) },
                                    highlighted = hi("Output class")
                                )
                                SettingSwitch("Native sample rate", "Match file rate on supported hardware", settings.nativeSampleRateEnabled, { v -> onUpdateSettings { it.copy(nativeSampleRateEnabled = v) } }, hi("Native"))
                                SettingChoice(
                                    title = "DSD to PCM rate",
                                    subtitle = "Decimation output rate for DSF / DFF",
                                    options = listOf("44.1 kHz", "88.2 kHz", "176.4 kHz", "352.8 kHz"),
                                    selectedIndex = listOf(44100, 88200, 176400, 352800).indexOf(settings.dsdTargetRateHz).coerceAtLeast(1),
                                    onSelectIndex = { i -> onUpdateSettings { it.copy(dsdTargetRateHz = listOf(44100, 88200, 176400, 352800)[i]) } },
                                    highlighted = hi("DSD")
                                )
                                SettingSwitch("Bit-perfect mode", "Bypass enhancements when possible", settings.bitPerfectEnabled, { v -> onUpdateSettings { it.copy(bitPerfectEnabled = v) } }, hi("Bit-perfect"))
                                SettingSlider("Limiter ceiling", "Final lookahead safety ceiling", dsp.limiterCeilingDb, -6f..-0.1f, -1.0f, String.format(Locale.US, "%.1f dB", dsp.limiterCeilingDb), { v -> onSetParam(ParamId.LIMITER_CEILING_DB, v) }, hi("ceiling"), formatLabel = { String.format(Locale.US, "%.1f dB", it) })
                                SettingSlider("Safe start volume", "Initial engine gain", settings.safeStartVolume, 0.05f..1.0f, 1.0f, "${(settings.safeStartVolume * 100).toInt()}%", {}, hi("Safe"), formatLabel = { "${(it * 100).toInt()}%" }, onValueCommit = { v -> onUpdateSettings { it.copy(safeStartVolume = v) } })

                                SettingSectionHeader("Route presets")
                                SettingSwitch("Auto-switch output preset", "Swap preset when headphones/BT connect", settings.autoOutputPreset, { v -> onUpdateSettings { it.copy(autoOutputPreset = v) } }, hi("Auto-switch"))
                                AudioOutputType.entries.forEach { route ->
                                    val curId = outputPresetMap[route] ?: allPresets.first().id
                                    val curIdx = allPresets.indexOfFirst { it.id == curId }.coerceAtLeast(0)
                                    SettingChoice(
                                        title = route.name.lowercase().replaceFirstChar { it.uppercase() },
                                        subtitle = "Default preset for ${route.name.lowercase()} output",
                                        options = allPresets.map { it.name },
                                        selectedIndex = curIdx,
                                        onSelectIndex = { idx -> onSetOutputPreset(route, allPresets[idx].id) }
                                    )
                                }

                                SettingSectionHeader("Active stream info")
                                val oi = telemetry.outputInfo
                                SettingInfo("Sample rate", "${oi.sampleRate} Hz")
                                SettingInfo("Buffer / burst", "${oi.bufferSizeFrames} / ${oi.framesPerBurst} frames")
                                SettingInfo("Mode", if (oi.exclusive) "Exclusive MMAP" else "Shared")
                                SettingInfo("Xruns / CPU", "${oi.xruns} · ${String.format(Locale.US, "%.1f%%", oi.perfLoad * 100f)}")
                            }

                            SettingsCategory.LIBRARY -> {
                                SettingSectionHeader("Scanning")
                                SettingAction("Rescan device music", "Index newly added or edited tracks", "Scan now", onRescanLibrary, accent = true, highlighted = hi("Rescan"))
                                SettingSwitch("Hide short files", "Filter out clips shorter than minimum length", settings.hideShortFiles, { v -> onUpdateSettings { it.copy(hideShortFiles = v) } }, hi("short"))
                                SettingStepper("Minimum track length", "Ignore audio clips below duration", settings.minTrackLengthSec, 0..120, 5, "sec", { s -> onUpdateSettings { it.copy(minTrackLengthSec = s) } }, hi("Minimum"))

                                SettingSectionHeader("Organization")
                                SettingChoice(
                                    title = "Default sort order",
                                    subtitle = "Initial ordering in Library > Tracks",
                                    options = listOf("Title", "Artist", "Album", "Date added", "Duration"),
                                    selectedIndex = settings.librarySortDefault.coerceIn(0, 4),
                                    onSelectIndex = { i -> onUpdateSettings { it.copy(librarySortDefault = i) } },
                                    highlighted = hi("sort")
                                )
                                SettingSwitch("Group by album artist", "Keep compilation albums together", settings.groupByAlbumArtist, { v -> onUpdateSettings { it.copy(groupByAlbumArtist = v) } }, hi("album artist"))
                                SettingInfo("Excluded folders", settings.excludedFolders.ifBlank { "None" })
                            }

                            SettingsCategory.TAGS_LYRICS -> {
                                SettingSectionHeader("Metadata")
                                val sampleBytes = byteArrayOf('S'.code.toByte(), 'a'.code.toByte(), 't'.code.toByte(), 'u'.code.toByte(), 'r'.code.toByte(), 'n'.code.toByte(), ' '.code.toByte(), 0xE9.toByte(), 't'.code.toByte(), 'u'.code.toByte(), 'd'.code.toByte(), 'e'.code.toByte())
                                SettingChoice(
                                    title = "Tag character set",
                                    subtitle = "Fallback decoding for non-Unicode ID3 tags",
                                    options = PresetStore.TAG_CHARSETS,
                                    selectedIndex = PresetStore.TAG_CHARSETS.indexOf(settings.tagCharset).coerceAtLeast(0),
                                    onSelectIndex = { idx -> onUpdateSettings { it.copy(tagCharset = PresetStore.TAG_CHARSETS[idx]) } },
                                    previewText = { cs ->
                                        runCatching { "Preview: " + String(sampleBytes, Charset.forName(cs)) }.getOrDefault("Preview unavailable")
                                    },
                                    highlighted = hi("charset")
                                )
                                SettingSwitch("Album art from tag", "Prefer embedded artwork over thumbnails", settings.artFromTagEnabled, { v -> onUpdateSettings { it.copy(artFromTagEnabled = v) } }, hi("art"))

                                SettingSectionHeader("Lyrics")
                                SettingChoice(
                                    title = "Lyrics sources",
                                    subtitle = "Lookup priority when loading lyrics",
                                    options = listOf("Embedded + .lrc", ".lrc files only", "Embedded only"),
                                    selectedIndex = settings.lyricSourcesMode.coerceIn(0, 2),
                                    onSelectIndex = { i -> onUpdateSettings { it.copy(lyricSourcesMode = i) } },
                                    highlighted = hi("sources")
                                )
                                SettingStepper("Lyric font size", "Text size in Now Playing lyrics view", settings.lyricFontSizeSp, 12..28, 2, "sp", { s -> onUpdateSettings { it.copy(lyricFontSizeSp = s) } }, hi("font size"))
                                SettingSwitch("Keep screen on for lyrics", "Prevent timeout while reading lyrics", settings.keepScreenOnLyrics, { v -> onUpdateSettings { it.copy(keepScreenOnLyrics = v) } }, hi("screen on"))
                            }

                            SettingsCategory.HEADSET_BT -> {
                                SettingSectionHeader("Auto-connect")
                                SettingSwitch("Auto-start on headset", "Resume when wired headset is plugged in", settings.autoStartHeadset, { v -> onUpdateSettings { it.copy(autoStartHeadset = v) } }, hi("headset"))
                                SettingSwitch("Auto-start on Bluetooth", "Resume when BT audio connects", settings.autoStartBluetooth, { v -> onUpdateSettings { it.copy(autoStartBluetooth = v) } }, hi("Auto-start on Bluetooth"))
                                SettingSwitch("Ignore first BT Play", "Skip spurious play command on connect", settings.ignoreFirstBtPlay, { v -> onUpdateSettings { it.copy(ignoreFirstBtPlay = v) } }, hi("Ignore"))
                                SettingSwitch("Pause on unplug", "Stop audio when output disconnects", settings.pauseOnUnplug, { v -> onUpdateSettings { it.copy(pauseOnUnplug = v) } }, hi("unplug"))
                                SettingSwitch("Resume after call", "Continue playback once calls end", settings.resumeAfterCall, { v -> onUpdateSettings { it.copy(resumeAfterCall = v) } }, hi("call"))

                                SettingSectionHeader("Buttons & gestures")
                                val btnActions = listOf("Play / Pause", "Next track", "Previous track", "Mute")
                                SettingChoice("Single press", "Wired/BT inline button action", btnActions, settings.headsetSinglePress.coerceIn(0, 3), { i -> onUpdateSettings { it.copy(headsetSinglePress = i) } }, highlighted = hi("button"))
                                SettingChoice("Double press", "Two quick presses", btnActions, settings.headsetDoublePress.coerceIn(0, 3), { i -> onUpdateSettings { it.copy(headsetDoublePress = i) } })
                                SettingChoice("Triple press", "Three quick presses", btnActions, settings.headsetTriplePress.coerceIn(0, 3), { i -> onUpdateSettings { it.copy(headsetTriplePress = i) } })
                                SettingSwitch("Shake gestures", "Control playback by shaking device", settings.shakeGestureEnabled, { v -> onUpdateSettings { it.copy(shakeGestureEnabled = v) } }, hi("Shake"))
                                SettingSlider("Shake sensitivity", "Lower value requires stronger shake", settings.shakeSensitivity, 0.1f..1f, 0.5f, "${(settings.shakeSensitivity * 100).toInt()}%", {}, formatLabel = { "${(it * 100).toInt()}%" }, onValueCommit = { v -> onUpdateSettings { it.copy(shakeSensitivity = v) } })
                                SettingChoice("Shake action", "Action triggered by shake", listOf("Play / Pause", "Next track", "Previous track"), settings.shakeAction.coerceIn(0, 2), { i -> onUpdateSettings { it.copy(shakeAction = i) } })
                            }

                            SettingsCategory.APPEARANCE -> {
                                SettingSectionHeader("Theme & glass")
                                SettingChoice(
                                    title = "Theme",
                                    subtitle = "Silver + Navy Glass palette variant",
                                    options = listOf("Navy", "AMOLED Abyss", "Silver Mist"),
                                    selectedIndex = settings.themeMode.ordinal,
                                    onSelectIndex = { i -> onUpdateSettings { it.copy(themeMode = ThemeMode.entries[i]) } },
                                    highlighted = hi("Theme")
                                )
                                SettingSwitch("Reduce transparency", "Solid panels for battery & clarity", settings.reduceTransparency, { v -> onUpdateSettings { it.copy(reduceTransparency = v) } }, hi("transparency"))
                                SettingSwitch("Reduce motion", "Pause drifts, sweeps, and springs", settings.reduceMotion, { v -> onUpdateSettings { it.copy(reduceMotion = v) } }, hi("motion"))
                                SettingSwitch("Splash animation", "Play animated Saturn intro at launch", settings.splashAnimationEnabled, { v -> onUpdateSettings { it.copy(splashAnimationEnabled = v) } }, hi("Splash"))

                                SettingSectionHeader("Now Playing & visuals")
                                SettingChoice(
                                    title = "Now Playing background",
                                    subtitle = "Backdrop rendering style",
                                    options = listOf("Art blur", "Ambient gradient", "Solid navy"),
                                    selectedIndex = settings.nowPlayingBgStyle.coerceIn(0, 2),
                                    onSelectIndex = { i -> onUpdateSettings { it.copy(nowPlayingBgStyle = i) } },
                                    highlighted = hi("background")
                                )
                                SettingChoice(
                                    title = "Spectrum style",
                                    subtitle = "Default real-time analyzer mode",
                                    options = listOf("Bars", "Mirrored", "Waveform", "Oscilloscope", "VU"),
                                    selectedIndex = settings.spectrumStyle.coerceIn(0, 4),
                                    onSelectIndex = { i -> onUpdateSettings { it.copy(spectrumStyle = i) } },
                                    highlighted = hi("Spectrum")
                                )
                                SettingSwitch("Nav icon bass pulse", "Pulse center Saturn mark on low frequencies", settings.navBassPulseEnabled, { v -> onUpdateSettings { it.copy(navBassPulseEnabled = v) } }, hi("pulse"))
                                SettingSlider("Font scale", "Adjust relative UI text size", settings.fontScale, 0.85f..1.25f, 1.0f, String.format(Locale.US, "%.0f%%", settings.fontScale * 100f), {}, hi("Font scale"), formatLabel = { String.format(Locale.US, "%.0f%%", it * 100f) }, onValueCommit = { v -> onUpdateSettings { it.copy(fontScale = v) } })
                                SettingSwitch("Haptics", "Light ticks on toggles and detents", settings.hapticsEnabled, { v -> onUpdateSettings { it.copy(hapticsEnabled = v) } }, hi("Haptics"))
                                SettingChoice(
                                    title = "Language",
                                    subtitle = "System fallback includes Ethiopic font support",
                                    options = listOf("System", "English", "Amharic (አማርኛ)"),
                                    selectedIndex = listOf("system", "en", "am").indexOf(settings.appLanguage).coerceAtLeast(0),
                                    onSelectIndex = { i -> onUpdateSettings { it.copy(appLanguage = listOf("system", "en", "am")[i]) } },
                                    highlighted = hi("Language")
                                )
                            }

                            SettingsCategory.STORAGE_TRANSFER -> {
                                SettingSectionHeader("Wi-Fi transfer")
                                SettingStepper("Wi-Fi transfer port", "Local HTTP upload port (default 8800)", settings.wifiTransferPort, 8000..9999, 10, "", { p -> onUpdateSettings { it.copy(wifiTransferPort = p) } }, hi("port"))
                                SettingStepper("Wi-Fi auto-stop", "Shut down idle transfer server", settings.wifiAutoStopMin, 5..60, 5, "min", { m -> onUpdateSettings { it.copy(wifiAutoStopMin = m) } }, hi("auto-stop"))
                                SettingInfo("Transfer PIN", settings.wifiTransferPin.ifBlank { "Off" }, "Optional 4-digit access PIN")

                                SettingSectionHeader("Backup & cache")
                                SettingSwitch("Playlist auto-backup", "Save snapshots after playlist changes", settings.playlistAutoBackupEnabled, { v -> onUpdateSettings { it.copy(playlistAutoBackupEnabled = v) } }, hi("backup"))
                                SettingStepper("Backup keep count", "Rolling snapshots stored", settings.playlistBackupKeepCount, 1..20, 1, "", { n -> onUpdateSettings { it.copy(playlistBackupKeepCount = n) } }, hi("keep"))
                                SettingInfo("Album art cache", "Managed automatically by Coil")
                            }

                            SettingsCategory.NOTIFICATIONS -> {
                                SettingSectionHeader("Media controls")
                                SettingChoice(
                                    title = "Notification style",
                                    subtitle = "Media3 playback notification layout",
                                    options = listOf("Media3 Compact", "Expanded"),
                                    selectedIndex = settings.notificationStyle.coerceIn(0, 1),
                                    onSelectIndex = { i -> onUpdateSettings { it.copy(notificationStyle = i) } },
                                    highlighted = hi("Notification")
                                )
                                SettingSwitch("Lock-screen controls", "Display controls on secure lock screen", settings.lockScreenControls, { v -> onUpdateSettings { it.copy(lockScreenControls = v) } }, hi("Lock-screen"))

                                SettingSectionHeader("Home widget")
                                SettingChoice(
                                    title = "Widget style",
                                    subtitle = "4x2 launcher widget surface",
                                    options = listOf("Glass Navy", "Abyss Solid", "Minimal"),
                                    selectedIndex = settings.widgetStyle.coerceIn(0, 2),
                                    onSelectIndex = { i -> onUpdateSettings { it.copy(widgetStyle = i) } },
                                    highlighted = hi("Widget style")
                                )
                                SettingSlider("Widget opacity", "Adjust widget background opacity", settings.widgetOpacity, 0.4f..1f, 0.92f, "${(settings.widgetOpacity * 100).toInt()}%", {}, hi("opacity"), formatLabel = { "${(it * 100).toInt()}%" }, onValueCommit = { v -> onUpdateSettings { it.copy(widgetOpacity = v) } })
                            }

                            SettingsCategory.ADVANCED -> {
                                SettingSectionHeader("Diagnostics")
                                SettingSwitch("Developer mode", "Expose raw DSP engine workbench", settings.developerMode, { v -> onUpdateSettings { it.copy(developerMode = v) } }, hi("Developer"))
                                if (settings.developerMode) {
                                    SettingAction("Developer workbench", "Open tone generator, spectrum, and raw telemetry", "Open", onOpenDeveloperWorkbench, accent = true)
                                }
                                SettingChoice(
                                    title = "Audio buffer multiplier",
                                    subtitle = "Multiply native burst frames for stability",
                                    options = listOf("1x (lowest latency)", "2x (balanced)", "4x (safe)", "8x (maximum)"),
                                    selectedIndex = listOf(1, 2, 4, 8).indexOf(settings.bufferMultiplier).coerceAtLeast(1),
                                    onSelectIndex = { i -> onUpdateSettings { it.copy(bufferMultiplier = listOf(1, 2, 4, 8)[i]) } },
                                    highlighted = hi("buffer")
                                )
                                SettingSwitch("Debug logging", "Enable verbose engine diagnostics", settings.debugLoggingEnabled, { v -> onUpdateSettings { it.copy(debugLoggingEnabled = v) } }, hi("logging"))

                                SettingSectionHeader("Data")
                                SettingAction("Reset all settings", "Restore defaults while keeping your music library", "Reset all", onRequestResetAll, highlighted = hi("Reset all"))
                            }

                            SettingsCategory.ABOUT -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StaggeredAboutCard(
    index: Int,
    reduceMotion: Boolean,
    section: AboutSection,
    showShortcuts: Boolean,
    onReplayTour: () -> Unit,
    onOpenTuneGuard: () -> Unit
) {
    val palette = SaturnTheme.palette
    val alpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val offsetY = remember { Animatable(if (reduceMotion) 0f else 18f) }

    LaunchedEffect(Unit) {
        if (reduceMotion) return@LaunchedEffect
        delay((index * 40L).coerceAtMost(240L))
        alpha.animateTo(1f, tween(220, easing = Motion.StandardEasing))
    }
    LaunchedEffect(Unit) {
        if (reduceMotion) return@LaunchedEffect
        delay((index * 40L).coerceAtMost(240L))
        offsetY.animateTo(0f, tween(240, easing = Motion.StandardEasing))
    }

    GlassPanel(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                this.alpha = alpha.value
                translationY = offsetY.value
            },
        cornerRadius = 20.dp,
        contentPadding = 16.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = section.label.uppercase(),
                style = SaturnType.LabelCaps,
                color = palette.textTertiary
            )
            Text(
                text = section.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
            Text(
                text = section.body,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = palette.textSecondary
            )
            Spacer(Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.outline.copy(alpha = 0.35f))
            )
            section.specs.forEach { (k, v) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(k, fontSize = 12.sp, color = palette.textTertiary)
                    Text(
                        v,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textTitle,
                        textAlign = TextAlign.End
                    )
                }
            }
            if (showShortcuts) {
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.outline.copy(alpha = 0.35f))
                )
                SettingAction(
                    title = "Replay the tour",
                    subtitle = "Walk through the 9-slide introduction again",
                    buttonText = "Open",
                    onClick = onReplayTour,
                    accent = true
                )
                SettingAction(
                    title = "Tune Guard",
                    subtitle = "Adjust gentle headroom and EQ safety hints",
                    buttonText = "Configure",
                    onClick = onOpenTuneGuard
                )
            }
        }
    }
}

@Composable
private fun QuickSettingsCard(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = SaturnTheme.palette
    val shape = RoundedCornerShape(16.dp)
    GlassPanel(
        modifier = modifier.saturnClickable(shape = shape, haptic = true, onClick = onClick),
        cornerRadius = 16.dp,
        contentPadding = 12.dp
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(18.dp))
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
