package com.saturn.player

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.saturn.player.data.Track
import com.saturn.player.ui.PlayerViewModel
import com.saturn.player.ui.components.GlassNavBar
import com.saturn.player.ui.components.GlassPanel
import com.saturn.player.ui.components.MiniPlayer
import com.saturn.player.ui.components.SaturnBackground
import com.saturn.player.ui.components.SaturnTab
import com.saturn.player.ui.screens.CarModeScreen
import com.saturn.player.ui.screens.DeveloperScreen
import com.saturn.player.ui.screens.GroupDetailScreen
import com.saturn.player.ui.screens.HomeScreen
import com.saturn.player.ui.screens.LibraryScreen
import com.saturn.player.ui.screens.NowPlayingScreen
import com.saturn.player.ui.screens.OnboardingScreen
import com.saturn.player.ui.screens.SettingsScreen
import com.saturn.player.ui.screens.SoundScreen
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnType

class MainActivity : ComponentActivity() {
    private val viewModel: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SaturnApp(viewModel = viewModel, activity = this)
        }
    }
}

@Composable
private fun SaturnApp(viewModel: PlayerViewModel, activity: ComponentActivity) {
    val settings by viewModel.settings.collectAsState()
    val allTracks by viewModel.allTracks.collectAsState()
    val recentlyAdded by viewModel.recentlyAdded.collectAsState()
    val mostPlayed by viewModel.mostPlayed.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val currentTrack by viewModel.currentTrack.collectAsState()
    val queue by viewModel.queue.collectAsState()
    val queueIndex by viewModel.queueIndex.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val repeatMode by viewModel.repeatMode.collectAsState()
    val shuffleEnabled by viewModel.shuffleEnabled.collectAsState()
    val activeOutput by viewModel.activeOutput.collectAsState()
    val activeOutputClass by viewModel.activeOutputClass.collectAsState()
    val eqSlots by viewModel.eqSlots.collectAsState()
    val activeEqSlot by viewModel.activeEqSlot.collectAsState()
    val lyrics by viewModel.lyrics.collectAsState()
    val sleepRemaining by viewModel.sleepRemainingSec.collectAsState()
    val abLoop by viewModel.abLoop.collectAsState()
    val scanning by viewModel.scanning.collectAsState()
    val selectedEqBand by viewModel.selectedEqBand.collectAsState()
    val eqVersion by viewModel.eqVersion.collectAsState()
    val playbackSpeed by viewModel.playbackSpeed.collectAsState()
    val outputGain by viewModel.outputGain.collectAsState()
    val irLoaded by viewModel.convolverIrLoaded.collectAsState()
    val activePresetId by viewModel.activePresetId.collectAsState()
    val userPresets by viewModel.userPresets.collectAsState()
    val outputPresetMap by viewModel.outputPresetMap.collectAsState()
    val telemetry by viewModel.telemetry.collectAsState()
    val dsp by viewModel.dspParams.collectAsState()
    val lastError by viewModel.lastError.collectAsState()

    val requiredPermissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }.toTypedArray()
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.updateSettings { it.copy(onboardingDone = true) }
        viewModel.rescanLibrary()
    }

    val irPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching { activity.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            viewModel.loadConvolverIr(uri)
        }
    }

    val debugAudioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.openDebugAudio(uri)
    }

    val m3uImportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Imported"
            viewModel.importM3u(name, uri)
        }
    }

    var pendingExportTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    val m3uExportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl")
    ) { uri: Uri? ->
        if (uri != null && pendingExportTracks.isNotEmpty()) {
            viewModel.exportM3u(pendingExportTracks, uri)
            pendingExportTracks = emptyList()
        }
    }

    // Trigger incremental scan once if permissions are already granted
    LaunchedEffect(settings.onboardingDone) {
        val audioPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        val granted = ContextCompat.checkSelfPermission(activity, audioPerm) == PackageManager.PERMISSION_GRANTED
        if (settings.onboardingDone && granted) {
            viewModel.rescanLibrary()
        }
    }

    SaturnTheme(
        themeMode = settings.themeMode,
        reduceTransparency = settings.reduceTransparency,
        reduceMotion = settings.reduceMotion
    ) {
        val navController = rememberNavController()
        val backEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backEntry?.destination?.route ?: SaturnTab.HOME.route

        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val showChrome = settings.onboardingDone && currentRoute != "car_mode" && currentRoute != "onboarding"
        val showMiniPlayer = showChrome && currentTrack != null && currentRoute != SaturnTab.NOW_PLAYING.route && currentRoute != "developer"
        val bottomChromePad = navBottom + (if (showChrome) 88.dp else 0.dp) + (if (showMiniPlayer) 68.dp else 0.dp)
        val screenPadding = PaddingValues(top = statusTop, bottom = bottomChromePad)

        val isNowPlayingRoute = currentRoute == SaturnTab.NOW_PLAYING.route

        SaturnBackground(
            artworkUri = currentTrack?.artUri,
            showBlurredArt = isNowPlayingRoute
        ) {
            if (!settings.onboardingDone) {
                OnboardingScreen(
                    onGrantPermissions = { permLauncher.launch(requiredPermissions) },
                    onContinueWithout = { viewModel.updateSettings { it.copy(onboardingDone = true) } }
                )
            } else {
                val shiftMs = if (SaturnTheme.reduceMotion) 0 else 220
                NavHost(
                    navController = navController,
                    startDestination = SaturnTab.HOME.route,
                    enterTransition = {
                        fadeIn(tween(shiftMs)) + slideInVertically(tween(shiftMs)) { (it * 0.02f).toInt().coerceAtMost(24) }
                    },
                    exitTransition = {
                        fadeOut(tween(shiftMs)) + slideOutVertically(tween(shiftMs)) { -(it * 0.015f).toInt().coerceAtMost(18) }
                    }
                ) {
                    composable(SaturnTab.HOME.route) {
                        HomeScreen(
                            currentTrack = currentTrack,
                            isPlaying = isPlaying,
                            recentlyAdded = recentlyAdded,
                            mostPlayed = mostPlayed,
                            playlists = playlists,
                            totalTracks = allTracks.size,
                            scanning = scanning,
                            onPlayTrack = { t, list -> viewModel.playTracks(list, list.indexOfFirst { it.id == t.id }.coerceAtLeast(0)) },
                            onTogglePlayPause = { viewModel.togglePlayPause() },
                            onOpenNowPlaying = { navController.navigate(SaturnTab.NOW_PLAYING.route) { launchSingleTop = true } },
                            onOpenPlaylist = { pl -> navController.navigate("playlist/${pl.id}") },
                            onOpenLibrary = { navController.navigate(SaturnTab.LIBRARY.route) { launchSingleTop = true } },
                            onRescan = { viewModel.rescanLibrary() },
                            contentPadding = screenPadding
                        )
                    }

                    composable(SaturnTab.LIBRARY.route) {
                        LibraryScreen(
                            tracks = allTracks,
                            playlists = playlists,
                            currentTrack = currentTrack,
                            isPlaying = isPlaying,
                            onPlayTrack = { t, list -> viewModel.playTracks(list, list.indexOfFirst { it.id == t.id }.coerceAtLeast(0)) },
                            onEnqueue = { viewModel.enqueueTrack(it) },
                            onOpenGroup = { type, key, title ->
                                navController.navigate("group/$type/${Uri.encode(key)}/${Uri.encode(title)}")
                            },
                            onOpenPlaylist = { pl -> navController.navigate("playlist/${pl.id}") },
                            onCreatePlaylist = { viewModel.createPlaylist(it) },
                            onRequestImportM3u = { m3uImportPicker.launch(arrayOf("*/*")) },
                            onRescan = { viewModel.rescanLibrary() },
                            contentPadding = screenPadding
                        )
                    }

                    composable(
                        route = "group/{type}/{key}/{title}",
                        arguments = listOf(
                            navArgument("type") { type = NavType.StringType },
                            navArgument("key") { type = NavType.StringType },
                            navArgument("title") { type = NavType.StringType }
                        )
                    ) { entry ->
                        val type = entry.arguments?.getString("type").orEmpty()
                        val key = Uri.decode(entry.arguments?.getString("key").orEmpty())
                        val title = Uri.decode(entry.arguments?.getString("title").orEmpty())
                        val items = remember(allTracks, type, key) {
                            when (type) {
                                "album" -> allTracks.filter { it.displayAlbum == key }.sortedBy { it.trackNumber }
                                "artist" -> allTracks.filter { it.displayArtist == key }
                                else -> allTracks.filter { it.folderPath.ifBlank { "Device" } == key }
                            }
                        }
                        GroupDetailScreen(
                            title = title,
                            subtitle = "${items.size} tracks",
                            tracks = items,
                            currentTrack = currentTrack,
                            isPlaying = isPlaying,
                            isPlaylist = false,
                            onBack = { navController.popBackStack() },
                            onPlayTrack = { t, list -> viewModel.playTracks(list, list.indexOfFirst { it.id == t.id }.coerceAtLeast(0)) },
                            onShufflePlay = { list -> if (list.isNotEmpty()) viewModel.playTracks(list.shuffled(), 0) },
                            contentPadding = screenPadding
                        )
                    }

                    composable(
                        route = "playlist/{id}",
                        arguments = listOf(navArgument("id") { type = NavType.LongType })
                    ) { entry ->
                        val pid = entry.arguments?.getLong("id") ?: 0L
                        val pl = playlists.firstOrNull { it.id == pid }
                        val plTracks by viewModel.observePlaylistTracks(pid).collectAsState(initial = emptyList())
                        GroupDetailScreen(
                            title = pl?.name ?: "Playlist",
                            subtitle = "${plTracks.size} tracks",
                            tracks = plTracks,
                            currentTrack = currentTrack,
                            isPlaying = isPlaying,
                            isPlaylist = true,
                            onBack = { navController.popBackStack() },
                            onPlayTrack = { t, list -> viewModel.playTracks(list, list.indexOfFirst { it.id == t.id }.coerceAtLeast(0)) },
                            onShufflePlay = { list -> if (list.isNotEmpty()) viewModel.playTracks(list.shuffled(), 0) },
                            onExportM3u = { list ->
                                pendingExportTracks = list
                                m3uExportPicker.launch("${(pl?.name ?: "playlist").replace(' ', '_')}.m3u8")
                            },
                            onDeletePlaylist = {
                                viewModel.deletePlaylist(pid)
                                navController.popBackStack()
                            },
                            onRemoveFromPlaylist = { t -> viewModel.removeTrackFromPlaylist(pid, t.id) },
                            onMoveTrack = { from, to ->
                                val ids = plTracks.map { it.id }.toMutableList()
                                if (from in ids.indices && to in ids.indices) {
                                    val moved = ids.removeAt(from)
                                    ids.add(to, moved)
                                    viewModel.reorderPlaylist(pid, ids)
                                }
                            },
                            contentPadding = screenPadding
                        )
                    }

                    composable(SaturnTab.NOW_PLAYING.route) {
                        NowPlayingScreen(
                            track = currentTrack,
                            isPlaying = isPlaying,
                            telemetry = telemetry,
                            queue = queue,
                            queueIndex = queueIndex,
                            lyrics = lyrics,
                            repeatMode = repeatMode,
                            shuffleEnabled = shuffleEnabled,
                            playbackSpeed = playbackSpeed,
                            sleepRemainingSec = sleepRemaining,
                            abLoop = abLoop,
                            dsp = dsp,
                            defaultSleepMinutes = settings.defaultSleepMinutes,
                            readSpectrum = viewModel::readSpectrumBins,
                            onTogglePlayPause = { viewModel.togglePlayPause() },
                            onNext = { viewModel.skipNext() },
                            onPrevious = { viewModel.skipPrevious() },
                            onSeekMs = { viewModel.seekToMs(it) },
                            onToggleShuffle = { viewModel.toggleShuffle() },
                            onCycleRepeat = { viewModel.cycleRepeatMode() },
                            onToggleFavourite = { viewModel.toggleFavourite(it) },
                            onJumpQueue = { viewModel.jumpToQueueIndex(it) },
                            onRemoveQueue = { viewModel.removeFromQueue(it) },
                            onSetSpeed = { viewModel.setPlaybackSpeed(it) },
                            onToggleSleep = { min -> if (min <= 0) viewModel.cancelSleepTimer() else viewModel.startSleepTimer(min) },
                            onToggleABLoop = {
                                val pos = telemetry.positionSec
                                when {
                                    abLoop.first < 0.0 -> viewModel.setABLoop(pos, -1.0)
                                    abLoop.second < 0.0 && pos > abLoop.first + 0.5 -> viewModel.setABLoop(abLoop.first, pos)
                                    else -> viewModel.clearABLoop()
                                }
                            },
                            onSetParam = { p, v -> viewModel.setParam(p, v) },
                            onOpenCarMode = { navController.navigate("car_mode") },
                            contentPadding = screenPadding
                        )
                    }

                    composable(SaturnTab.SOUND.route) {
                        SoundScreen(
                            dsp = dsp,
                            outputGain = outputGain,
                            eqSlots = eqSlots,
                            activeEqSlot = activeEqSlot,
                            selectedEqBand = selectedEqBand,
                            eqVersion = eqVersion,
                            telemetry = telemetry,
                            activeOutput = activeOutput,
                            activeOutputClass = activeOutputClass,
                            activePresetId = activePresetId,
                            userPresets = userPresets,
                            irLoaded = irLoaded,
                            readSpectrum = viewModel::readSpectrumBins,
                            sampleEqCurve = viewModel::sampleEqCurve,
                            onSetParam = { p, v -> viewModel.setParam(p, v) },
                            onSetGain = { viewModel.setOutputGain(it) },
                            onApplySignature = { viewModel.applySignaturePreset(it) },
                            onSelectOutputClass = { viewModel.setOutputClass(it) },
                            onToggleAbBypass = { viewModel.toggleAbBypass() },
                            onSelectEqSlot = { viewModel.selectEqSlot(it) },
                            onSetEqLayout = { viewModel.setEqSlotLayout(it) },
                            onSetEqX2 = { viewModel.setEqSlotX2(it) },
                            onApplyEqPreset = { viewModel.applyAuthoredEqPreset(it) },
                            onSetEqSlotBand = { i, db -> viewModel.setEqSlotBand(i, db) },
                            onSelectEqBand = { viewModel.selectEqBand(it) },
                            onSetEqBand = { i, f, db, q -> viewModel.setEqBand(i, f, db, q) },
                            onResetEqFlat = { viewModel.resetEqFlat() },
                            onApplyPreset = { viewModel.applyPreset(it) },
                            onSavePreset = { viewModel.saveCurrentPreset(it) },
                            onDeletePreset = { viewModel.deleteUserPreset(it) },
                            onPickIr = { irPicker.launch(arrayOf("audio/*")) },
                            onClearIr = { viewModel.clearConvolverIr() },
                            contentPadding = screenPadding
                        )
                    }

                    composable(SaturnTab.SETTINGS.route) {
                        SettingsScreen(
                            settings = settings,
                            outputPresetMap = outputPresetMap,
                            userPresets = userPresets,
                            onUpdateSettings = { viewModel.updateSettings(it) },
                            onSetOutputPreset = { o, id -> viewModel.setPresetForOutput(o, id) },
                            onRescanLibrary = { viewModel.rescanLibrary() },
                            onOpenDeveloperWorkbench = { navController.navigate("developer") },
                            contentPadding = screenPadding
                        )
                    }

                    composable("car_mode") {
                        CarModeScreen(
                            track = currentTrack,
                            isPlaying = isPlaying,
                            onTogglePlayPause = { viewModel.togglePlayPause() },
                            onNext = { viewModel.skipNext() },
                            onPrevious = { viewModel.skipPrevious() },
                            onExit = { navController.popBackStack() },
                            contentPadding = PaddingValues(top = statusTop, bottom = navBottom)
                        )
                    }

                    composable("developer") {
                        DeveloperScreen(
                            telemetry = telemetry,
                            dsp = dsp,
                            outputGain = outputGain,
                            readSpectrum = viewModel::readSpectrumBins,
                            onSetTone = { on, hz -> viewModel.setDebugTone(on, hz) },
                            onPickDebugAudio = { debugAudioPicker.launch(arrayOf("audio/*")) },
                            onSetParam = { p, v -> viewModel.setParam(p, v) },
                            onSetGain = { viewModel.setOutputGain(it) },
                            onBack = { navController.popBackStack() },
                            contentPadding = PaddingValues(top = statusTop, bottom = navBottom)
                        )
                    }
                }

                // Error toast glass banner
                val err = lastError
                if (err != null) {
                    GlassPanel(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = statusTop + 12.dp, start = 20.dp, end = 20.dp)
                            .clickable { viewModel.clearError() },
                        cornerRadius = 16.dp,
                        selected = true
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(err, style = SaturnType.Caption, color = SaturnTheme.palette.danger, modifier = Modifier.weight(1f))
                            Text("DISMISS", style = SaturnType.LabelCaps, color = SaturnTheme.palette.textPrimary)
                        }
                    }
                }

                // Floating MiniPlayer + GlassNavBar
                if (showChrome) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(bottom = navBottom + 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val tr = currentTrack
                        if (showMiniPlayer && tr != null) {
                            val prog = if (telemetry.durationSec > 0.01) {
                                (telemetry.positionSec / telemetry.durationSec).toFloat().coerceIn(0f, 1f)
                            } else 0f
                            MiniPlayer(
                                track = tr,
                                isPlaying = isPlaying,
                                progress = prog,
                                onTogglePlay = { viewModel.togglePlayPause() },
                                onOpenNowPlaying = {
                                    navController.navigate(SaturnTab.NOW_PLAYING.route) { launchSingleTop = true }
                                }
                            )
                        }
                        GlassNavBar(
                            currentRoute = currentRoute,
                            onNavigate = { tab ->
                                navController.navigate(tab.route) {
                                    popUpTo(SaturnTab.HOME.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
