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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.saturn.player.data.Track
import com.saturn.player.ui.GuardAmber
import com.saturn.player.ui.PlayerViewModel
import com.saturn.player.ui.components.ChromeInsets
import com.saturn.player.ui.components.DrawerAction
import com.saturn.player.ui.components.GlassInfoDialog
import com.saturn.player.ui.components.GlassNavBar
import com.saturn.player.ui.components.GlassNavRail
import com.saturn.player.ui.components.LocalChromeInsets
import com.saturn.player.ui.components.MiniPlayer
import com.saturn.player.ui.components.MiniPlayerSoundPopover
import com.saturn.player.ui.components.MoreSheetDialog
import com.saturn.player.ui.components.QuitConfirmDialog
import com.saturn.player.ui.components.SaturnBackground
import com.saturn.player.ui.components.SaturnDrawerContent
import com.saturn.player.ui.components.SaturnTab
import com.saturn.player.ui.components.saturnClickable
import com.saturn.player.ui.screens.CarModeScreen
import com.saturn.player.ui.screens.DeveloperScreen
import com.saturn.player.ui.screens.GroupDetailScreen
import com.saturn.player.ui.screens.HomeScreen
import com.saturn.player.ui.screens.LibraryScreen
import com.saturn.player.ui.screens.NowPlayingScreen
import com.saturn.player.ui.screens.OnboardingScreen
import com.saturn.player.ui.screens.SettingsCategory
import com.saturn.player.ui.screens.SettingsScreen
import com.saturn.player.ui.screens.SoundScreen
import com.saturn.player.ui.screens.SplashScreen
import com.saturn.player.ui.theme.Motion
import com.saturn.player.ui.theme.SaturnTheme
import com.saturn.player.ui.theme.SaturnTokens
import com.saturn.player.ui.theme.SaturnType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: PlayerViewModel by viewModels()
    @Volatile
    private var keepSystemSplash = true

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        splash.setKeepOnScreenCondition { keepSystemSplash }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Release system splash immediately after first frame (< 250 ms) so animated in-app splash takes over with no flash
        window.decorView.post { keepSystemSplash = false }
        setContent {
            SaturnApp(viewModel = viewModel, activity = this)
        }
    }
}

@Composable
private fun SaturnApp(viewModel: PlayerViewModel, activity: ComponentActivity) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val serviceConnected by viewModel.serviceConnected.collectAsStateWithLifecycle()
    val allTracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val recentlyAdded by viewModel.recentlyAdded.collectAsStateWithLifecycle()
    val mostPlayed by viewModel.mostPlayed.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val currentTrack by viewModel.currentTrack.collectAsStateWithLifecycle()
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val queueIndex by viewModel.queueIndex.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val repeatMode by viewModel.repeatMode.collectAsStateWithLifecycle()
    val shuffleEnabled by viewModel.shuffleEnabled.collectAsStateWithLifecycle()
    val activeOutput by viewModel.activeOutput.collectAsStateWithLifecycle()
    val activeOutputClass by viewModel.activeOutputClass.collectAsStateWithLifecycle()
    val eqSlots by viewModel.eqSlots.collectAsStateWithLifecycle()
    val activeEqSlot by viewModel.activeEqSlot.collectAsStateWithLifecycle()
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val sleepRemaining by viewModel.sleepRemainingSec.collectAsStateWithLifecycle()
    val abLoop by viewModel.abLoop.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val selectedEqBand by viewModel.selectedEqBand.collectAsStateWithLifecycle()
    val eqVersion by viewModel.eqVersion.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playbackSpeed.collectAsStateWithLifecycle()
    val outputGain by viewModel.outputGain.collectAsStateWithLifecycle()
    val irLoaded by viewModel.convolverIrLoaded.collectAsStateWithLifecycle()
    val activePresetId by viewModel.activePresetId.collectAsStateWithLifecycle()
    val userPresets by viewModel.userPresets.collectAsStateWithLifecycle()
    val outputPresetMap by viewModel.outputPresetMap.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val dsp by viewModel.dspParams.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val reactedTrackIds by viewModel.reactedTrackIds.collectAsStateWithLifecycle()
    val guardHint by viewModel.guardHint.collectAsStateWithLifecycle()

    val signatureActive = dsp.powerEnabled || dsp.spatialSuiteEnabled || dsp.crystalEnabled
    val totalDurationMs = remember(allTracks) { allTracks.sumOf { it.durationMs.coerceAtLeast(0L) } }
    val favouriteCount = remember(allTracks) { allTracks.count { it.isFavourite } }

    var showSplash by remember { mutableStateOf(true) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showSoundPopover by remember { mutableStateOf(false) }
    var showQuitConfirm by remember { mutableStateOf(false) }
    var infoDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    var libraryTabRequest by remember { mutableIntStateOf(0) }
    var settingsInitialCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    var settingsHighlightTitle by remember { mutableStateOf<String?>(null) }
    var selectedDrawerAction by remember { mutableStateOf<DrawerAction?>(DrawerAction.SONGS) }

    // Auto-dismiss soft-amber toast after 3 s
    LaunchedEffect(lastError) {
        if (lastError != null) {
            delay(Motion.TOAST_MS)
            viewModel.clearError()
        }
    }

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
        val drawerState = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        val backEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backEntry?.destination?.route ?: SaturnTab.HOME.route

        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        fun navigateTab(tab: SaturnTab) {
            navController.navigate(tab.route) {
                popUpTo(SaturnTab.HOME.route) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }

        fun handleDrawerAction(action: DrawerAction) {
            selectedDrawerAction = action
            scope.launch { drawerState.close() }
            when (action) {
                DrawerAction.SONGS, DrawerAction.GENRES, DrawerAction.FAVOURITES,
                DrawerAction.RECENTLY_ADDED, DrawerAction.RECENTLY_PLAYED, DrawerAction.MOST_PLAYED -> {
                    libraryTabRequest = 0
                    navigateTab(SaturnTab.LIBRARY)
                }
                DrawerAction.ALBUMS -> {
                    libraryTabRequest = 1
                    navigateTab(SaturnTab.LIBRARY)
                }
                DrawerAction.ARTISTS -> {
                    libraryTabRequest = 2
                    navigateTab(SaturnTab.LIBRARY)
                }
                DrawerAction.FOLDERS -> {
                    libraryTabRequest = 3
                    navigateTab(SaturnTab.LIBRARY)
                }
                DrawerAction.PLAYLISTS -> {
                    libraryTabRequest = 4
                    navigateTab(SaturnTab.LIBRARY)
                }
                DrawerAction.EQUALIZER, DrawerAction.SIGNATURE, DrawerAction.EFFECTS -> {
                    navigateTab(SaturnTab.SOUND)
                }
                DrawerAction.OUTPUT_PROFILES -> {
                    settingsInitialCategory = SettingsCategory.SOUND_OUTPUT
                    navController.navigate("settings") { launchSingleTop = true }
                }
                DrawerAction.SLEEP_TIMER -> {
                    navigateTab(SaturnTab.NOW_PLAYING)
                }
                DrawerAction.WIFI_TRANSFER -> {
                    infoDialog = "Wi-Fi Transfer" to
                        "Embedded HTTP upload server will listen on port ${settings.wifiTransferPort} (auto-stop ${settings.wifiAutoStopMin} min). Configure port and PIN in Settings > Storage & Transfer."
                }
                DrawerAction.SCAN_LIBRARY -> {
                    viewModel.rescanLibrary()
                }
                DrawerAction.BACKUP_RESTORE -> {
                    settingsInitialCategory = SettingsCategory.STORAGE_TRANSFER
                    navController.navigate("settings") { launchSingleTop = true }
                }
                DrawerAction.SETTINGS -> {
                    settingsInitialCategory = null
                    navController.navigate("settings") { launchSingleTop = true }
                }
                DrawerAction.ABOUT -> {
                    settingsInitialCategory = SettingsCategory.ABOUT
                    navController.navigate("settings") { launchSingleTop = true }
                }
                DrawerAction.QUIT -> {
                    showQuitConfirm = true
                }
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isTablet = maxWidth >= 840.dp
            val showChrome = settings.onboardingDone && currentRoute != "car_mode" && currentRoute != "onboarding"
            val showMiniPlayer = showChrome && currentTrack != null && currentRoute != SaturnTab.NOW_PLAYING.route && currentRoute != "developer"
            val navH = if (showChrome && !isTablet) 74.dp else 0.dp
            val miniH = if (showMiniPlayer) 66.dp else 0.dp
            val bottomChromePad = navBottom + navH + miniH + (if (showChrome) 12.dp else 0.dp)
            val chromeInsets = ChromeInsets(
                navBarHeight = navH,
                miniPlayerHeight = miniH,
                systemBottom = navBottom,
                bottomTotal = bottomChromePad
            )
            val screenPadding = PaddingValues(top = statusTop, bottom = bottomChromePad)
            val isNowPlayingRoute = currentRoute == SaturnTab.NOW_PLAYING.route

            CompositionLocalProvider(LocalChromeInsets provides chromeInsets) {
                SaturnBackground(
                    artworkUri = currentTrack?.artUri,
                    showBlurredArt = isNowPlayingRoute && settings.nowPlayingBgStyle == 0
                ) {
                    if (!settings.onboardingDone) {
                        OnboardingScreen(
                            onGrantPermissions = { permLauncher.launch(requiredPermissions) },
                            onContinueWithout = { viewModel.updateSettings { it.copy(onboardingDone = true) } }
                        )
                    } else {
                        ModalNavigationDrawer(
                            drawerState = drawerState,
                            scrimColor = SaturnTokens.Abyss.copy(alpha = 0.56f),
                            gesturesEnabled = showChrome && currentRoute != "developer",
                            drawerContent = {
                                SaturnDrawerContent(
                                    selectedAction = selectedDrawerAction,
                                    trackCount = allTracks.size,
                                    totalDurationMs = totalDurationMs,
                                    playlistCount = playlists.size,
                                    favouriteCount = favouriteCount,
                                    wifiAddress = null,
                                    bassPulse = viewModel::readBassPulse,
                                    contentPadding = PaddingValues(top = statusTop, bottom = navBottom),
                                    onSelect = ::handleDrawerAction
                                )
                            }
                        ) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                if (isTablet && showChrome) {
                                    GlassNavRail(
                                        currentRoute = currentRoute,
                                        signatureActive = signatureActive,
                                        scanning = scanning,
                                        onNavigate = ::navigateTab,
                                        onOpenMore = { showMoreSheet = true },
                                        onOpenDrawer = { scope.launch { drawerState.open() } },
                                        contentPadding = PaddingValues(top = statusTop, bottom = navBottom)
                                    )
                                }

                                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                                    val reduceM = SaturnTheme.reduceMotion
                                    NavHost(
                                        navController = navController,
                                        startDestination = SaturnTab.HOME.route,
                                        enterTransition = {
                                            if (reduceM) fadeIn(tween(0))
                                            else fadeIn(Motion.FadeInSpec) + slideInHorizontally(Motion.SlideInSpec) { (it * 0.12f).toInt() }
                                        },
                                        exitTransition = {
                                            if (reduceM) fadeOut(tween(0))
                                            else fadeOut(Motion.FadeOutSpec) + slideOutHorizontally(Motion.SlideOutSpec) { -(it * 0.04f).toInt() }
                                        },
                                        popEnterTransition = {
                                            if (reduceM) fadeIn(tween(0))
                                            else fadeIn(Motion.FadeInSpec) + slideInHorizontally(Motion.SlideInSpec) { -(it * 0.08f).toInt() }
                                        },
                                        popExitTransition = {
                                            if (reduceM) fadeOut(tween(0))
                                            else fadeOut(Motion.FadeOutSpec) + slideOutHorizontally(Motion.SlideOutSpec) { (it * 0.12f).toInt() }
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
                                            onOpenNowPlaying = { navigateTab(SaturnTab.NOW_PLAYING) },
                                            onOpenPlaylist = { pl -> navController.navigate("playlist/${pl.id}") },
                                            onOpenLibrary = { navigateTab(SaturnTab.LIBRARY) },
                                            onRescan = { viewModel.rescanLibrary() },
                                            onOpenDrawer = { scope.launch { drawerState.open() } },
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
                                            initialTab = libraryTabRequest,
                                            onOpenDrawer = { scope.launch { drawerState.open() } },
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
                                            reactedTrackIds = reactedTrackIds,
                                            guardHint = guardHint,
                                            energy = viewModel::readBassPulse,
                                            readSpectrum = viewModel::readSpectrumBins,
                                            onTogglePlayPause = { viewModel.togglePlayPause() },
                                            onNext = { viewModel.skipNext() },
                                            onPrevious = { viewModel.skipPrevious() },
                                            onSeekMs = { viewModel.seekToMs(it) },
                                            onToggleShuffle = { viewModel.toggleShuffle() },
                                            onCycleRepeat = { viewModel.cycleRepeatMode() },
                                            onToggleFavourite = { viewModel.toggleFavourite(it) },
                                            onToggleReaction = { viewModel.toggleReaction(it) },
                                            onDismissGuardHint = { viewModel.dismissGuardHint() },
                                            onApplyGuardFix = { viewModel.applyGuardFix() },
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
                                            guardHint = guardHint,
                                            onDismissGuardHint = { viewModel.dismissGuardHint() },
                                            onApplyGuardFix = { viewModel.applyGuardFix() },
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

                                    composable("settings") {
                                        SettingsScreen(
                                            settings = settings,
                                            dsp = dsp,
                                            telemetry = telemetry,
                                            activeOutputClass = activeOutputClass,
                                            outputPresetMap = outputPresetMap,
                                            userPresets = userPresets,
                                            initialCategory = settingsInitialCategory,
                                            initialHighlightTitle = settingsHighlightTitle,
                                            onUpdateSettings = { viewModel.updateSettings(it) },
                                            onSetParam = { p, v -> viewModel.setParam(p, v) },
                                            onSelectOutputClass = { viewModel.setOutputClass(it) },
                                            onApplySignature = { viewModel.applySignaturePreset(activeOutputClass) },
                                            onSetOutputPreset = { o, id -> viewModel.setPresetForOutput(o, id) },
                                            onRescanLibrary = { viewModel.rescanLibrary() },
                                            onResetAllSettings = { viewModel.resetAllSettings() },
                                            onOpenDeveloperWorkbench = { navController.navigate("developer") },
                                            onReplayTour = { navController.navigate("onboarding") },
                                            onOpenTuneGuardSetting = {
                                                settingsInitialCategory = SettingsCategory.SOUND_OUTPUT
                                                settingsHighlightTitle = "Tune Guard"
                                            },
                                            onOpenDrawer = { scope.launch { drawerState.open() } },
                                            contentPadding = screenPadding
                                        )
                                    }

                                    composable("onboarding") {
                                        OnboardingScreen(
                                            isReplay = true,
                                            onGrantPermissions = { navController.popBackStack() },
                                            onContinueWithout = { navController.popBackStack() }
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

                                // Soft bottom gradient scrim so scrolled list text never peeks behind floating bars
                                if (showChrome) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .height(navBottom + navH + miniH + 48.dp)
                                            .background(
                                                Brush.verticalGradient(
                                                    colors = listOf(Color.Transparent, SaturnTheme.palette.base.copy(alpha = 0.90f), SaturnTheme.palette.base)
                                                )
                                            )
                                    )
                                }

                                // Bottom-anchored soft-amber toast above mini player & nav (auto-dismisses after 3 s)
                                val err = lastError
                                if (err != null) {
                                    val toastShape = RoundedCornerShape(16.dp)
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(
                                                bottom = bottomChromePad + 8.dp,
                                                start = 20.dp,
                                                end = 20.dp
                                            )
                                            .fillMaxWidth()
                                            .clip(toastShape)
                                            .background(SaturnTheme.palette.surfaceRaised.copy(alpha = 0.96f))
                                            .border(1.dp, GuardAmber.copy(alpha = 0.45f), toastShape)
                                            .saturnClickable(shape = toastShape) { viewModel.clearError() }
                                            .padding(horizontal = 14.dp, vertical = 11.dp)
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(err, fontSize = 13.sp, color = GuardAmber, modifier = Modifier.weight(1f))
                                            Text("Dismiss", fontSize = 12.sp, color = SaturnTheme.palette.textPrimary)
                                        }
                                    }
                                }

                                // Floating MiniPlayer + GlassNavBar (phone) or MiniPlayer only (tablet uses GlassNavRail)
                                if (showChrome) {
                                    Column(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .padding(bottom = navBottom + 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                                onOpenNowPlaying = { navigateTab(SaturnTab.NOW_PLAYING) },
                                                onNext = { viewModel.skipNext() },
                                                onPrevious = { viewModel.skipPrevious() },
                                                onLongPressSound = { showSoundPopover = true }
                                            )
                                        }
                                        if (!isTablet) {
                                            GlassNavBar(
                                                currentRoute = currentRoute,
                                                onNavigate = ::navigateTab,
                                                onOpenMore = { showMoreSheet = true },
                                                isPlaying = isPlaying,
                                                bassPulse = viewModel::readBassPulse,
                                                bassPulseEnabled = settings.navBassPulseEnabled,
                                                signatureActive = signatureActive,
                                                scanning = scanning
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Animated launch splash overlay (respects Setting + Reduce motion; skippable by tap)
                if (showSplash && settings.splashAnimationEnabled) {
                    SplashScreen(
                        ready = serviceConnected,
                        onFinished = { showSplash = false }
                    )
                }
            }
            }
        }

        if (showMoreSheet) {
            MoreSheetDialog(
                onDismiss = { showMoreSheet = false },
                onSelect = ::handleDrawerAction
            )
        }

        if (showSoundPopover) {
            MiniPlayerSoundPopover(
                outputClass = activeOutputClass,
                signatureActive = signatureActive,
                abBypass = dsp.abBypassSignature,
                onToggleAb = { viewModel.toggleAbBypass() },
                onApplySignature = { viewModel.applySignaturePreset(activeOutputClass) },
                onOpenSound = { navigateTab(SaturnTab.SOUND) },
                onDismiss = { showSoundPopover = false }
            )
        }

        if (showQuitConfirm) {
            QuitConfirmDialog(
                onCancel = { showQuitConfirm = false },
                onConfirmQuit = {
                    showQuitConfirm = false
                    viewModel.stopAndQuit(activity)
                }
            )
        }

        infoDialog?.let { (title, body) ->
            GlassInfoDialog(
                title = title,
                body = body,
                onDismiss = { infoDialog = null },
                actionLabel = "Settings",
                onAction = {
                    settingsInitialCategory = SettingsCategory.STORAGE_TRANSFER
                    navController.navigate("settings") { launchSingleTop = true }
                }
            )
        }
    }
}
