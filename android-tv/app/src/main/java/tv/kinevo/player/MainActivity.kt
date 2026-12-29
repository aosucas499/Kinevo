package tv.kinevo.player

import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.kinevo.player.engine.KinevoMpvEngine
import tv.kinevo.player.metadata.MediaMetadata
import tv.kinevo.player.metadata.MediaMetadataRepository
import tv.kinevo.player.metadata.NfoParser
import tv.kinevo.player.network.BrowserEntry
import tv.kinevo.player.network.CloseableByteReader
import tv.kinevo.player.network.DiscoveredHost
import tv.kinevo.player.network.LanScanner
import tv.kinevo.player.network.LocalRangeProxy
import tv.kinevo.player.network.MediaFormats
import tv.kinevo.player.network.NetworkServer
import tv.kinevo.player.network.NfsBrowserClient
import tv.kinevo.player.network.PlaybackProgress
import tv.kinevo.player.network.SmbBrowserClient
import tv.kinevo.player.network.SourceProtocol
import tv.kinevo.player.network.TrackInfo
import tv.kinevo.player.network.UsbBrowserClient
import tv.kinevo.player.network.UsbVolume
import tv.kinevo.player.storage.KinevoStore
import tv.kinevo.player.ui.AddServerScreen
import tv.kinevo.player.ui.AmberCinema
import tv.kinevo.player.ui.BrowserScreen
import tv.kinevo.player.ui.HomeScreen
import tv.kinevo.player.ui.ScannerScreen
import tv.kinevo.player.ui.SettingsScreen
import tv.kinevo.player.ui.SurfaceDark
import tv.kinevo.player.ui.TextMuted
import tv.kinevo.player.ui.TvActionButton
import tv.kinevo.player.ui.TvCardRow
import tv.kinevo.player.ui.TvSeekBar
import java.io.ByteArrayOutputStream
import java.io.File

private enum class TvScreen { HOME, SCANNER, ADD_SERVER, SETTINGS, BROWSER, PLAYER }
private enum class PlayerPanel { NONE, VIDEO, AUDIO, SUBS }

private data class ActiveSource(
    val id: String,
    val title: String,
    val protocol: SourceProtocol,
    val rootPath: String,
    val server: NetworkServer? = null
)

private data class ShuffleItem(
    val entry: BrowserEntry,
    val siblings: List<BrowserEntry>
)

class MainActivity : ComponentActivity(), SurfaceHolder.Callback {

    private lateinit var store: KinevoStore
    private lateinit var metadataRepo: MediaMetadataRepository

    private var currentScreen by mutableStateOf(TvScreen.HOME)
    private var appVersion by mutableStateOf("1.6.2")
    private var hasStorageAccess by mutableStateOf(true)
    private var storageNotice by mutableStateOf<String?>(null)
    private var usbVolumes by mutableStateOf<List<UsbVolume>>(emptyList())
    private var servers by mutableStateOf<List<NetworkServer>>(emptyList())
    private var videoOnlyFilter by mutableStateOf(false)
    private var listViewMode by mutableStateOf(false)
    private var autoFetchMetadata by mutableStateOf(true)
    private var cacheSummary by mutableStateOf("")
    private var metadataMap by mutableStateOf<Map<String, MediaMetadata>>(emptyMap())
    private var folderCoversVersion by mutableIntStateOf(0)

    private var scannerRunning by mutableStateOf(false)
    private var discoveredHosts by mutableStateOf<List<DiscoveredHost>>(emptyList())
    private var prefillHost by mutableStateOf("")
    private var prefillProtocol by mutableStateOf(SourceProtocol.SMB)

    private var activeSource by mutableStateOf<ActiveSource?>(null)
    private var currentPath by mutableStateOf("")
    private var browserLoading by mutableStateOf(false)
    private var browserError by mutableStateOf<String?>(null)
    private var browserSiblings by mutableStateOf<List<BrowserEntry>>(emptyList())
    private var resumeCandidate by mutableStateOf<Pair<BrowserEntry, PlaybackProgress>?>(null)

    private var editTargetEntry by mutableStateOf<BrowserEntry?>(null)
    private var editCandidates by mutableStateOf<List<MediaMetadata>>(emptyList())
    private var editSearching by mutableStateOf(false)
    private var editSearched by mutableStateOf(false)
    private var editSearchError by mutableStateOf<String?>(null)

    private var shuffleQueue by mutableStateOf<List<ShuffleItem>>(emptyList())
    private var shuffleIndex by mutableIntStateOf(0)
    private var shuffleSource by mutableStateOf<ActiveSource?>(null)
    private var shuffleScanning by mutableStateOf(false)
    private var shuffleMessage by mutableStateOf<String?>(null)
    private var activePlaybackSiblings by mutableStateOf<List<BrowserEntry>>(emptyList())
    private var hasSeenVideoLoaded by mutableStateOf(false)

    private var playingTitle by mutableStateOf("")
    private var playingSourceLabel by mutableStateOf("")
    private var playingProgressKey by mutableStateOf("")
    private var playingUri by mutableStateOf<String?>(null)
    private var pendingSubs by mutableStateOf<List<String>>(emptyList())
    private var attachedSubUris by mutableStateOf<List<String>>(emptyList())
    private var activeSubText by mutableStateOf("")
    private var pendingStartSec by mutableDoubleStateOf(0.0)
    private var playerTime by mutableDoubleStateOf(0.0)
    private var playerDuration by mutableDoubleStateOf(0.0)
    private var playerPaused by mutableStateOf(false)
    private var playerDiag by mutableStateOf("")
    private var playerError by mutableStateOf<String?>(null)
    private var hwdecMode by mutableStateOf(KinevoMpvEngine.HWDEC_EMBED)
    private var earcPassthrough by mutableStateOf(false)
    private var osdVisible by mutableStateOf(true)
    private var osdTouchAt by mutableLongStateOf(0L)
    private var isScrubbing by mutableStateOf(false)
    private var quickBarVisible by mutableStateOf(false)
    private var quickSeekLabel by mutableStateOf("")
    private var quickBarToken by mutableLongStateOf(0L)
    private var playerPanel by mutableStateOf(PlayerPanel.NONE)
    private var audioTracks by mutableStateOf<List<TrackInfo>>(emptyList())
    private var subTracks by mutableStateOf<List<TrackInfo>>(emptyList())
    private var subDelayMs by mutableIntStateOf(0)
    private var audioDelayMs by mutableIntStateOf(0)
    private var surfaceReady by mutableStateOf(false)
    private var navigateUpAction: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        store = KinevoStore(this)
        metadataRepo = MediaMetadataRepository(this)
        KinevoMpvEngine.init(this)
        LocalRangeProxy.ensureStarted()

        appVersion = runCatching {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.6.2"
        }.getOrDefault("1.6.2")

        refreshStorageState()
        servers = store.loadServers()
        videoOnlyFilter = store.isVideoOnlyFilter()
        listViewMode = store.isListViewMode()
        autoFetchMetadata = store.isAutoFetchMetadata()
        cacheSummary = metadataRepo.cacheSizeSummary()

        // Soporte si el usuario abre un vídeo directamente desde otro lugar
        intent?.data?.let { uri ->
            startPlayback(
                title = uri.lastPathSegment ?: "Vídeo",
                sourceLabel = "Directo",
                progressKey = uri.toString(),
                uri = uri.toString(),
                subUris = emptyList(),
                startAt = 0.0
            )
        }

        setContent {
            val scope = rememberCoroutineScope()

            fun loadDirectory(source: ActiveSource, path: String) {
                activeSource = source
                currentPath = path
                currentScreen = TvScreen.BROWSER
                browserLoading = true
                browserError = null
                shuffleMessage = null
                browserSiblings = emptyList()
                store.saveLastPath(source.id, path)

                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) {
                            when (source.protocol) {
                                SourceProtocol.USB -> UsbBrowserClient.listDirectory(path)
                                SourceProtocol.SMB -> SmbBrowserClient.listDirectory(source.server!!, path)
                                SourceProtocol.NFS -> NfsBrowserClient.listDirectory(source.server!!, path)
                            }
                        }
                    }
                    result.onSuccess { list ->
                        browserSiblings = list
                        browserLoading = false
                    }.onFailure { err ->
                        browserError = err.message ?: "Error de conexión"
                        browserLoading = false
                    }
                }
            }

            fun navigateUpInBrowser() {
                val active = activeSource ?: return
                val parent = computeParentPath(active, currentPath)
                if (parent == null) {
                    currentScreen = TvScreen.HOME
                } else {
                    loadDirectory(active, parent)
                }
            }
            navigateUpAction = { navigateUpInBrowser() }

            fun openVideoEntry(
                source: ActiveSource,
                entry: BrowserEntry,
                startAt: Double,
                keepShuffle: Boolean = false,
                folderSiblings: List<BrowserEntry> = browserSiblings
            ) {
                if (!keepShuffle) {
                    shuffleQueue = emptyList()
                    shuffleIndex = 0
                    shuffleSource = null
                }
                activePlaybackSiblings = folderSiblings
                val matchingSubs = MediaFormats.findMatchingSubtitles(entry.name, folderSiblings)
                val progressKey = "${source.id}:${entry.path}"
                LocalRangeProxy.clearAll()

                val videoUri: String
                val subUris: List<String>
                val label: String

                when (source.protocol) {
                    SourceProtocol.USB -> {
                        videoUri = entry.path
                        subUris = matchingSubs.map { it.path }
                        label = "USB directo"
                    }
                    SourceProtocol.SMB -> {
                        val srv = source.server ?: return
                        videoUri = LocalRangeProxy.register(SmbBrowserClient.createStreamSource(srv, entry))
                        subUris = matchingSubs.map { sub ->
                            LocalRangeProxy.register(SmbBrowserClient.createStreamSource(srv, sub))
                        }
                        label = "SMBv2/v3 · Range"
                    }
                    SourceProtocol.NFS -> {
                        val srv = source.server ?: return
                        videoUri = LocalRangeProxy.register(NfsBrowserClient.createStreamSource(srv, entry))
                        subUris = matchingSubs.map { sub ->
                            LocalRangeProxy.register(NfsBrowserClient.createStreamSource(srv, sub))
                        }
                        label = "NFSv3 · Range"
                    }
                }

                startPlayback(
                    title = entry.name,
                    sourceLabel = label,
                    progressKey = progressKey,
                    uri = videoUri,
                    subUris = subUris,
                    startAt = startAt
                )
            }

            fun startShuffleFolder() {
                val active = activeSource ?: return
                if (shuffleScanning) return
                val snapshotPath = currentPath
                val snapshotSiblings = browserSiblings
                val hasSubdirs = snapshotSiblings.any { it.isDirectory }
                shuffleMessage = null

                if (!hasSubdirs) {
                    val directVideos = snapshotSiblings
                        .filter { it.isVideo }
                        .map { ShuffleItem(entry = it, siblings = snapshotSiblings) }
                    if (directVideos.isEmpty()) {
                        shuffleMessage = "No se encontraron vídeos en esta carpeta."
                        return
                    }
                    val shuffled = directVideos.shuffled()
                    shuffleSource = active
                    shuffleQueue = shuffled
                    shuffleIndex = 0
                    openVideoEntry(
                        source = active,
                        entry = shuffled.first().entry,
                        startAt = 0.0,
                        keepShuffle = true,
                        folderSiblings = shuffled.first().siblings
                    )
                    return
                }

                shuffleScanning = true
                shuffleMessage = "Buscando vídeos en esta carpeta y sus subcarpetas…"
                scope.launch {
                    val collected = withContext(Dispatchers.IO) {
                        collectVideosRecursively(active, snapshotPath, snapshotSiblings)
                    }
                    shuffleScanning = false
                    if (collected.isEmpty()) {
                        shuffleMessage = "No se encontraron vídeos en esta carpeta ni en sus subcarpetas."
                        return@launch
                    }
                    shuffleMessage = null
                    val shuffled = collected.shuffled()
                    shuffleSource = active
                    shuffleQueue = shuffled
                    shuffleIndex = 0
                    openVideoEntry(
                        source = active,
                        entry = shuffled.first().entry,
                        startAt = 0.0,
                        keepShuffle = true,
                        folderSiblings = shuffled.first().siblings
                    )
                }
            }

            fun playNextInShuffle() {
                val src = shuffleSource ?: activeSource ?: return
                if (shuffleQueue.isEmpty()) {
                    exitPlayer()
                    return
                }
                if (playingProgressKey.isNotBlank()) {
                    store.saveProgress(playingProgressKey, KinevoMpvEngine.getTimePos(), KinevoMpvEngine.getDuration())
                }
                val lastPlayedPath = shuffleQueue.getOrNull(shuffleIndex)?.entry?.path
                val nextIdx = shuffleIndex + 1
                if (nextIdx in shuffleQueue.indices) {
                    shuffleIndex = nextIdx
                } else {
                    // Reproducción continua: volver a mezclar sin repetir el vídeo recién terminado
                    val nextCycle = shuffleQueue.shuffled().toMutableList()
                    if (nextCycle.size >= 2 && nextCycle.first().entry.path == lastPlayedPath) {
                        val swapWith = (1 until nextCycle.size).random()
                        val first = nextCycle[0]
                        nextCycle[0] = nextCycle[swapWith]
                        nextCycle[swapWith] = first
                    }
                    shuffleQueue = nextCycle
                    shuffleIndex = 0
                }
                val nextItem = shuffleQueue[shuffleIndex]
                openVideoEntry(
                    source = src,
                    entry = nextItem.entry,
                    startAt = 0.0,
                    keepShuffle = true,
                    folderSiblings = nextItem.siblings
                )
            }

            fun syncCurrentFolderCovers(mapSnapshot: Map<String, MediaMetadata>) {
                val src = activeSource ?: return
                val posterPaths = browserSiblings
                    .filter { it.isVideo }
                    .mapNotNull { entry -> mapSnapshot[entry.path]?.posterPath?.takeIf { it.isNotBlank() } }
                if (posterPaths.isNotEmpty()) {
                    metadataRepo.recordFolderCovers(src.id, currentPath, posterPaths)
                    folderCoversVersion++
                }
            }

            fun dismissMetadataEditor() {
                editTargetEntry = null
                editCandidates = emptyList()
                editSearching = false
                editSearched = false
                editSearchError = null
            }

            fun openMetadataEditor(entry: BrowserEntry) {
                editTargetEntry = entry
                editCandidates = emptyList()
                editSearching = false
                editSearched = false
                editSearchError = null
            }

            fun searchMetadataCandidates(query: String) {
                val trimmed = query.trim()
                if (trimmed.length < 2) return
                editSearching = true
                editSearched = true
                editSearchError = null
                scope.launch {
                    val result = metadataRepo.searchCandidates(trimmed)
                    editCandidates = result.items
                    editSearchError = result.error
                    editSearching = false
                }
            }

            fun applyManualMetadata(candidate: MediaMetadata) {
                val target = editTargetEntry ?: return
                scope.launch {
                    val saved = metadataRepo.applyManualOverride(target.name, candidate)
                    val updatedMap = metadataMap + (target.path to saved)
                    metadataMap = updatedMap
                    syncCurrentFolderCovers(updatedMap)
                    folderCoversVersion++
                    cacheSummary = metadataRepo.cacheSizeSummary()
                    dismissMetadataEditor()
                }
            }

            fun resetManualMetadata() {
                val target = editTargetEntry ?: return
                metadataRepo.clearManualOverride(target.name)
                val cachedAuto = metadataRepo.getCached(target.name)
                val updatedMap = if (cachedAuto != null) {
                    metadataMap + (target.path to cachedAuto)
                } else {
                    metadataMap - target.path
                }
                metadataMap = updatedMap
                folderCoversVersion++
                cacheSummary = metadataRepo.cacheSizeSummary()
                dismissMetadataEditor()
                if (autoFetchMetadata) {
                    scope.launch {
                        val fetched = metadataRepo.fetchMetadataForFile(target.name, allowOnline = true)
                        if (fetched != null) {
                            val nextMap = metadataMap + (target.path to fetched)
                            metadataMap = nextMap
                            syncCurrentFolderCovers(nextMap)
                        }
                    }
                }
            }

            // Sondeo ligero de tiempo, carga diferida de subtítulos, diagnóstico y avance en cola aleatoria
            LaunchedEffect(currentScreen) {
                var ticks = 0
                while (currentScreen == TvScreen.PLAYER) {
                    playerTime = KinevoMpvEngine.getTimePos()
                    playerDuration = KinevoMpvEngine.getDuration()
                    playerPaused = KinevoMpvEngine.isPaused()
                    playerDiag = KinevoMpvEngine.getDiagnostics()
                    playerError = LocalRangeProxy.lastError
                    if (KinevoMpvEngine.isFileLoaded()) {
                        hasSeenVideoLoaded = true
                    }
                    if (hasSeenVideoLoaded && KinevoMpvEngine.isPlaybackFinished() && shuffleQueue.isNotEmpty()) {
                        hasSeenVideoLoaded = false
                        playNextInShuffle()
                        delay(800L)
                        continue
                    }
                    if (pendingSubs.isNotEmpty() && (KinevoMpvEngine.isFileLoaded() || ticks >= 12)) {
                        pendingSubs.forEachIndexed { idx, subUri ->
                            KinevoMpvEngine.addSubtitle(subUri, select = idx == 0)
                        }
                        pendingSubs = emptyList()
                        subTracks = KinevoMpvEngine.listTracks("sub")
                    }
                    ticks++
                    if (ticks % 5 == 0 && playingProgressKey.isNotBlank()) {
                        store.saveProgress(playingProgressKey, playerTime, playerDuration)
                    }
                    if (osdVisible && !playerPaused && !isScrubbing && playerPanel == PlayerPanel.NONE &&
                        System.currentTimeMillis() - osdTouchAt > 5000L
                    ) {
                        osdVisible = false
                    }
                    delay(1000L)
                }
            }

            // En HW Embed (mediacodec_embed), libmpv no dibuja subtítulos en el Surface de hardware:
            // extraemos el texto activo de sub-text y lo pintamos nítido encima con Compose.
            LaunchedEffect(currentScreen, hwdecMode) {
                while (currentScreen == TvScreen.PLAYER && hwdecMode == KinevoMpvEngine.HWDEC_EMBED) {
                    activeSubText = KinevoMpvEngine.getActiveSubtitleText()
                    delay(120L)
                }
                activeSubText = ""
            }

            LaunchedEffect(quickBarToken) {
                if (quickBarToken > 0L) {
                    quickBarVisible = true
                    delay(2500L)
                    quickBarVisible = false
                }
            }

            // Carga progresiva: 1) caché permanente, 2) .nfo/póster locales, 3) búsqueda gratuita sin clave
            LaunchedEffect(currentScreen, browserSiblings, autoFetchMetadata) {
                if (currentScreen != TvScreen.BROWSER) return@LaunchedEffect
                val src = activeSource
                val videos = browserSiblings.filter { it.isVideo }
                if (videos.isEmpty()) {
                    metadataMap = emptyMap()
                    return@LaunchedEffect
                }
                val initial = buildMap<String, MediaMetadata> {
                    videos.forEach { entry ->
                        metadataRepo.getCached(entry.name)?.let { put(entry.path, it) }
                    }
                }
                metadataMap = initial
                syncCurrentFolderCovers(initial)

                videos.forEach { entry ->
                    if (metadataRepo.hasManualOverride(entry.name)) return@forEach
                    val existing = metadataMap[entry.path]
                    val nfoEntry = MediaFormats.findMatchingNfo(entry.name, browserSiblings, videos.size)
                    val posterEntry = MediaFormats.findMatchingPoster(entry.name, browserSiblings, videos.size)

                    if ((nfoEntry != null || posterEntry != null) && existing?.source != "Local" && src != null) {
                        val localResult = withContext(Dispatchers.IO) {
                            val nfoBytes = nfoEntry?.let { readSidecarBytes(src, it, 256 * 1024) }
                            val posterBytes = posterEntry?.let { readSidecarBytes(src, it, 4 * 1024 * 1024) }
                            val parsedNfo = nfoBytes?.let { NfoParser.parse(it) }
                            Triple(parsedNfo, posterBytes, nfoBytes != null || posterBytes != null)
                        }
                        if (localResult.third) {
                            val saved = metadataRepo.saveLocalMetadata(
                                fileName = entry.name,
                                nfo = localResult.first,
                                localPosterBytes = localResult.second,
                                allowOnlineFallback = autoFetchMetadata
                            )
                            if (saved != null) {
                                val nextMap = metadataMap + (entry.path to saved)
                                metadataMap = nextMap
                                syncCurrentFolderCovers(nextMap)
                                return@forEach
                            }
                        }
                    }

                    if (autoFetchMetadata && metadataRepo.needsUpgrade(existing)) {
                        val fetched = metadataRepo.fetchMetadataForFile(entry.name, allowOnline = true)
                        if (fetched != null) {
                            val nextMap = metadataMap + (entry.path to fetched)
                            metadataMap = nextMap
                            syncCurrentFolderCovers(nextMap)
                        }
                    }
                }
            }

            when (currentScreen) {
                TvScreen.HOME -> HomeScreen(
                    appVersion = appVersion,
                    hasStorageAccess = hasStorageAccess,
                    storageNotice = storageNotice,
                    usbVolumes = usbVolumes,
                    servers = servers,
                    onRequestStorageAccess = { requestAllFilesAccess() },
                    onRefreshUsb = { refreshStorageState() },
                    onOpenUsb = { vol ->
                        val src = ActiveSource(vol.id, vol.label, SourceProtocol.USB, vol.path)
                        val remembered = store.getLastPath(vol.id, vol.path)
                        val startDir = if (File(remembered).exists()) remembered else vol.path
                        loadDirectory(src, startDir)
                    },
                    onOpenServer = { srv ->
                        val src = ActiveSource(srv.id, srv.name, srv.protocol, "", srv)
                        val remembered = store.getLastPath(srv.id, "")
                        loadDirectory(src, remembered)
                    },
                    onDeleteServer = { srv ->
                        servers = store.deleteServer(srv.id)
                    },
                    onScanLan = {
                        currentScreen = TvScreen.SCANNER
                        scannerRunning = true
                        discoveredHosts = emptyList()
                        scope.launch {
                            discoveredHosts = LanScanner.scan()
                            scannerRunning = false
                        }
                    },
                    onAddServer = {
                        prefillHost = ""
                        prefillProtocol = SourceProtocol.SMB
                        currentScreen = TvScreen.ADD_SERVER
                    },
                    onOpenSettings = {
                        cacheSummary = metadataRepo.cacheSizeSummary()
                        currentScreen = TvScreen.SETTINGS
                    }
                )

                TvScreen.SCANNER -> ScannerScreen(
                    scanning = scannerRunning,
                    hosts = discoveredHosts,
                    onRescan = {
                        if (!scannerRunning) {
                            scannerRunning = true
                            scope.launch {
                                discoveredHosts = LanScanner.scan()
                                scannerRunning = false
                            }
                        }
                    },
                    onPickHost = { ip, proto ->
                        prefillHost = ip
                        prefillProtocol = proto
                        currentScreen = TvScreen.ADD_SERVER
                    },
                    onBack = { currentScreen = TvScreen.HOME }
                )

                TvScreen.ADD_SERVER -> AddServerScreen(
                    initialHost = prefillHost,
                    initialProtocol = prefillProtocol,
                    onSave = { srv ->
                        servers = store.upsertServer(srv)
                        val src = ActiveSource(srv.id, srv.name, srv.protocol, "", srv)
                        loadDirectory(src, "")
                    },
                    onCancel = { currentScreen = TvScreen.HOME }
                )

                TvScreen.SETTINGS -> SettingsScreen(
                    autoFetchMetadata = autoFetchMetadata,
                    cacheSummary = cacheSummary,
                    onSave = { autoFetch ->
                        autoFetchMetadata = autoFetch
                        store.setAutoFetchMetadata(autoFetch)
                        currentScreen = TvScreen.HOME
                    },
                    onClearCache = {
                        metadataRepo.clearCache()
                        metadataMap = emptyMap()
                        folderCoversVersion++
                        cacheSummary = metadataRepo.cacheSizeSummary()
                    },
                    onBack = { currentScreen = TvScreen.HOME }
                )

                TvScreen.BROWSER -> {
                    val src = activeSource
                    val visibleEntries = if (videoOnlyFilter) {
                        browserSiblings.filter { it.isVideo }
                    } else {
                        browserSiblings.filter { it.isDirectory || it.isVideo }
                    }
                    BrowserScreen(
                        sourceTitle = src?.title.orEmpty(),
                        protocolLabel = when (src?.protocol) {
                            SourceProtocol.USB -> "USB directo"
                            SourceProtocol.NFS -> "NFSv3"
                            else -> "SMBv2/v3"
                        },
                        currentPath = currentPath,
                        loading = browserLoading,
                        errorMsg = browserError,
                        videoOnly = videoOnlyFilter,
                        listView = listViewMode,
                        entries = visibleEntries,
                        allSiblings = browserSiblings,
                        metadataMap = metadataMap,
                        posterRevision = folderCoversVersion,
                        folderCoversLookup = { dir ->
                            if (src == null) emptyList() else metadataRepo.getFolderCovers(src.id, dir.path)
                        },
                        loadPosterBitmap = { path -> metadataRepo.loadPosterBitmap(path) },
                        loadRemotePreview = { url -> metadataRepo.loadRemotePreviewBitmap(url) },
                        progressLookup = { entry ->
                            if (src == null) null else store.getProgress("${src.id}:${entry.path}")
                        },
                        resumeCandidate = resumeCandidate,
                        editingEntry = editTargetEntry,
                        editCandidates = editCandidates,
                        editSearching = editSearching,
                        editSearched = editSearched,
                        editSearchError = editSearchError,
                        shuffleScanning = shuffleScanning,
                        shuffleMessage = shuffleMessage,
                        onToggleVideoOnly = {
                            val next = !videoOnlyFilter
                            videoOnlyFilter = next
                            store.setVideoOnlyFilter(next)
                        },
                        onToggleListView = {
                            val next = !listViewMode
                            listViewMode = next
                            store.setListViewMode(next)
                        },
                        onShuffleFolder = { startShuffleFolder() },
                        onEditEntry = { entry -> openMetadataEditor(entry) },
                        onSearchCandidates = { q -> searchMetadataCandidates(q) },
                        onPickCandidate = { cand -> applyManualMetadata(cand) },
                        onResetOverride = { resetManualMetadata() },
                        onDismissEdit = { dismissMetadataEditor() },
                        onBackToSources = {
                            resumeCandidate = null
                            dismissMetadataEditor()
                            currentScreen = TvScreen.HOME
                        },
                        onGoUp = {
                            val active = activeSource ?: return@BrowserScreen
                            dismissMetadataEditor()
                            val parent = computeParentPath(active, currentPath)
                            if (parent == null) {
                                currentScreen = TvScreen.HOME
                            } else {
                                loadDirectory(active, parent)
                            }
                        },
                        onRefresh = {
                            val active = activeSource ?: return@BrowserScreen
                            loadDirectory(active, currentPath)
                        },
                        onSelectEntry = { entry ->
                            val active = activeSource ?: return@BrowserScreen
                            if (entry.isDirectory) {
                                loadDirectory(active, entry.path)
                            } else {
                                val saved = store.getProgress("${active.id}:${entry.path}")
                                if (saved != null) {
                                    resumeCandidate = entry to saved
                                } else {
                                    openVideoEntry(active, entry, 0.0)
                                }
                            }
                        },
                        onConfirmResume = { shouldResume ->
                            val active = activeSource ?: return@BrowserScreen
                            val pair = resumeCandidate ?: return@BrowserScreen
                            resumeCandidate = null
                            openVideoEntry(active, pair.first, if (shouldResume) pair.second.positionSec else 0.0)
                        },
                        onDismissResume = { resumeCandidate = null }
                    )
                }

                TvScreen.PLAYER -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            SurfaceView(ctx).apply {
                                holder.setFormat(PixelFormat.RGBA_8888)
                                setZOrderOnTop(false)
                                holder.addCallback(this@MainActivity)
                            }
                        }
                    )

                    if (hwdecMode == KinevoMpvEngine.HWDEC_EMBED && activeSubText.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(
                                    start = 56.dp,
                                    end = 56.dp,
                                    bottom = if (osdVisible || quickBarVisible) 148.dp else 44.dp
                                )
                                .background(Color(0xA6000000), RoundedCornerShape(6.dp))
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = activeSubText,
                                color = Color.White,
                                fontSize = 24.sp,
                                lineHeight = 30.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                style = TextStyle(
                                    shadow = Shadow(
                                        color = Color.Black,
                                        offset = Offset(1f, 2f),
                                        blurRadius = 4f
                                    )
                                )
                            )
                        }
                    }

                    if (!osdVisible && quickBarVisible) {
                        val quickPct = if (playerDuration > 0.0) (playerTime / playerDuration).toFloat().coerceIn(0f, 1f) else 0f
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))
                                )
                                .padding(horizontal = 36.dp, vertical = 22.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = quickSeekLabel,
                                    color = AmberCinema,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    text = "${MediaFormats.formatTime(playerTime)} / ${MediaFormats.formatTime(playerDuration)}",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { quickPct },
                                modifier = Modifier.fillMaxWidth().height(5.dp),
                                color = AmberCinema,
                                trackColor = Color(0x33FFFFFF)
                            )
                        }
                    }

                    if (osdVisible) {
                        val seekBarFocus = remember { FocusRequester() }
                        LaunchedEffect(osdVisible, playerPanel) {
                            if (osdVisible && playerPanel == PlayerPanel.NONE) {
                                delay(60L)
                                runCatching { seekBarFocus.requestFocus() }
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xC0000000), Color.Transparent, Color(0xD9000000))
                                    )
                                )
                                .padding(horizontal = 36.dp, vertical = 26.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    val statusParts = buildList {
                                        add(playingSourceLabel)
                                        if (shuffleQueue.isNotEmpty()) {
                                            add("Aleatorio · ${shuffleIndex + 1} / ${shuffleQueue.size} · continuo")
                                        }
                                        if (playerDiag.isNotBlank()) add(playerDiag)
                                    }
                                    Text(
                                        text = statusParts.joinToString(" · "),
                                        color = AmberCinema,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = playingTitle,
                                        color = Color.White,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!playerError.isNullOrBlank()) {
                                        Text(
                                            text = playerError.orEmpty(),
                                            color = Color(0xFFF87171),
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (shuffleQueue.isNotEmpty()) {
                                        TvActionButton(
                                            text = "Siguiente",
                                            primary = true,
                                            onClick = { playNextInShuffle() }
                                        )
                                    }
                                    TvActionButton(
                                        text = "Cerrar",
                                        onClick = { exitPlayer() }
                                    )
                                }
                            }

                            Column {
                                TvSeekBar(
                                    positionSec = playerTime,
                                    durationSec = playerDuration,
                                    focusRequester = seekBarFocus,
                                    onInteract = { osdTouchAt = System.currentTimeMillis() },
                                    onScrubbingChange = { active -> isScrubbing = active },
                                    onCommitSeek = { targetSec ->
                                        playerTime = targetSec
                                        KinevoMpvEngine.seekAbsolute(targetSec)
                                        osdTouchAt = System.currentTimeMillis()
                                    },
                                    onTogglePause = {
                                        KinevoMpvEngine.togglePause()
                                        osdTouchAt = System.currentTimeMillis()
                                    }
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${MediaFormats.formatTime(playerTime)} / ${MediaFormats.formatTime(playerDuration)}",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TvActionButton(text = "-30s", onClick = { touchOsd(); KinevoMpvEngine.seekBy(-30) })
                                        TvActionButton(text = "-10s", onClick = { touchOsd(); KinevoMpvEngine.seekBy(-10) })
                                        TvActionButton(
                                            text = if (playerPaused) "Reanudar" else "Pausa",
                                            primary = true,
                                            onClick = { touchOsd(); KinevoMpvEngine.togglePause() }
                                        )
                                        TvActionButton(text = "+10s", onClick = { touchOsd(); KinevoMpvEngine.seekBy(10) })
                                        TvActionButton(text = "+30s", onClick = { touchOsd(); KinevoMpvEngine.seekBy(30) })
                                        TvActionButton(text = "Vídeo", onClick = {
                                            touchOsd()
                                            hwdecMode = KinevoMpvEngine.getDecoderMode()
                                            playerPanel = if (playerPanel == PlayerPanel.VIDEO) PlayerPanel.NONE else PlayerPanel.VIDEO
                                        })
                                        TvActionButton(text = "Audio", onClick = {
                                            touchOsd()
                                            audioTracks = KinevoMpvEngine.listTracks("audio")
                                            audioDelayMs = KinevoMpvEngine.getAudioDelayMs()
                                            earcPassthrough = KinevoMpvEngine.isEarcPassthrough()
                                            playerPanel = if (playerPanel == PlayerPanel.AUDIO) PlayerPanel.NONE else PlayerPanel.AUDIO
                                        })
                                        TvActionButton(text = "Subtítulos", onClick = {
                                            touchOsd()
                                            subTracks = KinevoMpvEngine.listTracks("sub")
                                            subDelayMs = KinevoMpvEngine.getSubDelayMs()
                                            playerPanel = if (playerPanel == PlayerPanel.SUBS) PlayerPanel.NONE else PlayerPanel.SUBS
                                        })
                                    }
                                }
                            }
                        }
                    }

                    if (playerPanel != PlayerPanel.NONE) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(24.dp)
                                .fillMaxWidth(0.38f),
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceDark
                        ) {
                            Column(modifier = Modifier.padding(20.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        when (playerPanel) {
                                            PlayerPanel.VIDEO -> "Decodificación de vídeo"
                                            PlayerPanel.AUDIO -> "Pistas de audio"
                                            else -> "Subtítulos"
                                        },
                                        color = Color.White,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    TvActionButton(text = "Cerrar", onClick = { playerPanel = PlayerPanel.NONE })
                                }
                                Spacer(Modifier.height(12.dp))
                                when (playerPanel) {
                                    PlayerPanel.VIDEO -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TvCardRow(
                                            title = "HW Copy",
                                            subtitle = "mediacodec-copy + vo=gpu · Alternativa para ASS complejos",
                                            badge = if (hwdecMode == KinevoMpvEngine.HWDEC_COPY) "ACTIVO" else "",
                                            onClick = { switchDecoderMode(KinevoMpvEngine.HWDEC_COPY) }
                                        )
                                        TvCardRow(
                                            title = "HW Embed (predeterminado)",
                                            subtitle = "mediacodec_embed · Recomendado para TCL C725",
                                            badge = if (hwdecMode == KinevoMpvEngine.HWDEC_EMBED) "ACTIVO" else "",
                                            onClick = { switchDecoderMode(KinevoMpvEngine.HWDEC_EMBED) }
                                        )
                                        TvCardRow(
                                            title = "Software (CPU)",
                                            subtitle = "Compatibilidad máxima para códecs antiguos o Hi10p",
                                            badge = if (hwdecMode == KinevoMpvEngine.HWDEC_SOFTWARE) "ACTIVO" else "",
                                            onClick = { switchDecoderMode(KinevoMpvEngine.HWDEC_SOFTWARE) }
                                        )
                                    }

                                    PlayerPanel.SUBS -> {
                                        val selectedSub = subTracks.firstOrNull { it.selected }
                                        val isBitmapSub = selectedSub != null && (
                                            selectedSub.codec.contains("pgs", ignoreCase = true) ||
                                                selectedSub.codec.contains("dvd", ignoreCase = true) ||
                                                selectedSub.codec.contains("vob", ignoreCase = true) ||
                                                selectedSub.codec.contains("dvb", ignoreCase = true)
                                            )
                                        val folderSubs = activePlaybackSiblings.filter { it.isSubtitle }

                                        if (hwdecMode == KinevoMpvEngine.HWDEC_EMBED) {
                                            Text(
                                                text = if (isBitmapSub) {
                                                    "Subtítulo de imagen (${selectedSub?.codec}): usa HW Copy o Software en Vídeo para verlo."
                                                } else {
                                                    "HW Embed activo: los subtítulos de texto (SRT/ASS/VTT) se muestran en pantalla automáticamente."
                                                },
                                                color = if (isBitmapSub) Color(0xFFFBBF24) else TextMuted,
                                                fontSize = 12.sp
                                            )
                                            Spacer(Modifier.height(8.dp))
                                        }

                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TvActionButton(text = "-100 ms", onClick = {
                                                subDelayMs -= 100
                                                KinevoMpvEngine.setSubDelayMs(subDelayMs)
                                            })
                                            Text(
                                                "${subDelayMs} ms",
                                                color = AmberCinema,
                                                fontFamily = FontFamily.Monospace,
                                                modifier = Modifier.align(Alignment.CenterVertically)
                                            )
                                            TvActionButton(text = "+100 ms", onClick = {
                                                subDelayMs += 100
                                                KinevoMpvEngine.setSubDelayMs(subDelayMs)
                                            })
                                        }
                                        Spacer(Modifier.height(12.dp))
                                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            item {
                                                TvCardRow(
                                                    title = "Desactivar subtítulos",
                                                    subtitle = "",
                                                    badge = if (selectedSub == null) "ACTIVA" else "",
                                                    onClick = {
                                                        KinevoMpvEngine.selectSubtitleTrack(null)
                                                        activeSubText = ""
                                                        playerPanel = PlayerPanel.NONE
                                                    }
                                                )
                                            }
                                            items(subTracks, key = { "sub-${it.id}" }) { t ->
                                                val label = t.title.ifBlank { "Pista ${t.id}" }
                                                TvCardRow(
                                                    title = label,
                                                    subtitle = "${t.lang.ifBlank { "und" }} · ${t.codec}",
                                                    badge = if (t.selected) "ACTIVA" else "",
                                                    onClick = {
                                                        KinevoMpvEngine.selectSubtitleTrack(t.id)
                                                        subTracks = KinevoMpvEngine.listTracks("sub")
                                                        playerPanel = PlayerPanel.NONE
                                                    }
                                                )
                                            }
                                            if (subTracks.isEmpty()) {
                                                item {
                                                    Text(
                                                        "No se detectaron pistas de subtítulos integradas en este archivo.",
                                                        color = TextMuted,
                                                        fontSize = 13.sp
                                                    )
                                                }
                                            }
                                            if (folderSubs.isNotEmpty()) {
                                                item {
                                                    Spacer(Modifier.height(6.dp))
                                                    Text(
                                                        "Archivos de subtítulos en esta carpeta",
                                                        color = AmberCinema,
                                                        fontSize = 12.sp,
                                                        fontFamily = FontFamily.Monospace
                                                    )
                                                }
                                                items(folderSubs, key = { "fsub-${it.path}" }) { sub ->
                                                    TvCardRow(
                                                        title = sub.name,
                                                        subtitle = "Cargar subtítulo externo",
                                                        onClick = {
                                                            val src = shuffleSource ?: activeSource
                                                            val subUri = when (src?.protocol) {
                                                                SourceProtocol.USB -> sub.path
                                                                SourceProtocol.SMB -> src.server?.let { srv ->
                                                                    LocalRangeProxy.register(SmbBrowserClient.createStreamSource(srv, sub))
                                                                }
                                                                SourceProtocol.NFS -> src.server?.let { srv ->
                                                                    LocalRangeProxy.register(NfsBrowserClient.createStreamSource(srv, sub))
                                                                }
                                                                null -> null
                                                            }
                                                            if (subUri != null) {
                                                                KinevoMpvEngine.addSubtitle(subUri, select = true)
                                                                attachedSubUris = (attachedSubUris + subUri).distinct()
                                                                subTracks = KinevoMpvEngine.listTracks("sub")
                                                                playerPanel = PlayerPanel.NONE
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    else -> {
                                        TvCardRow(
                                            title = if (earcPassthrough) "Salida: HDMI eARC Passthrough" else "Salida: PCM universal (TV)",
                                            subtitle = if (earcPassthrough) "Envía AC3/EAC3/DTS directo al receptor" else "Compatible con altavoces TCL C725 y barras ARC",
                                            badge = if (earcPassthrough) "eARC" else "PCM",
                                            onClick = {
                                                earcPassthrough = !earcPassthrough
                                                KinevoMpvEngine.setEarcPassthrough(earcPassthrough)
                                            }
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TvActionButton(text = "-50 ms", onClick = {
                                                audioDelayMs -= 50
                                                KinevoMpvEngine.setAudioDelayMs(audioDelayMs)
                                            })
                                            Text(
                                                "${audioDelayMs} ms",
                                                color = AmberCinema,
                                                fontFamily = FontFamily.Monospace,
                                                modifier = Modifier.align(Alignment.CenterVertically)
                                            )
                                            TvActionButton(text = "+50 ms", onClick = {
                                                audioDelayMs += 50
                                                KinevoMpvEngine.setAudioDelayMs(audioDelayMs)
                                            })
                                        }
                                        Spacer(Modifier.height(12.dp))
                                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            items(audioTracks, key = { "aud-${it.id}" }) { t ->
                                                val label = t.title.ifBlank { "Pista ${t.id}" }
                                                TvCardRow(
                                                    title = label,
                                                    subtitle = "${t.lang.ifBlank { "und" }} · ${t.codec}",
                                                    badge = if (t.selected) "ACTIVA" else "",
                                                    onClick = { KinevoMpvEngine.selectAudioTrack(t.id); playerPanel = PlayerPanel.NONE }
                                                )
                                            }
                                            if (audioTracks.isEmpty()) {
                                                item {
                                                    Text("No se detectaron pistas adicionales.", color = TextMuted, fontSize = 13.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStorageState()
    }

    private fun refreshStorageState() {
        hasStorageAccess = UsbBrowserClient.hasAllFilesAccess()
        if (hasStorageAccess) {
            storageNotice = null
        }
        usbVolumes = UsbBrowserClient.listVolumes(this)
    }

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val appIntent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            }
            val generalIntent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            val launched = when {
                appIntent.resolveActivity(packageManager) != null ->
                    runCatching { startActivity(appIntent) }.isSuccess
                generalIntent.resolveActivity(packageManager) != null ->
                    runCatching { startActivity(generalIntent) }.isSuccess
                else -> false
            }
            storageNotice = if (launched) {
                null
            } else {
                "En TCL C725 abre Ajustes → Aplicaciones → Kinevo → Permisos y activa el acceso a archivos."
            }
        }
    }

    private fun computeParentPath(source: ActiveSource, path: String): String? {
        return when (source.protocol) {
            SourceProtocol.USB -> {
                if (path == source.rootPath || path == "/") null
                else File(path).parentFile?.absolutePath ?: source.rootPath
            }
            SourceProtocol.SMB -> {
                val clean = path.trim('\\', '/')
                if (clean.isEmpty()) null
                else clean.substringBeforeLast('\\', "")
            }
            SourceProtocol.NFS -> {
                val clean = path.trimEnd('/')
                if (clean.isEmpty() || clean == "/") null
                else clean.substringBeforeLast('/', "/")
            }
        }
    }

    private fun startPlayback(
        title: String,
        sourceLabel: String,
        progressKey: String,
        uri: String,
        subUris: List<String>,
        startAt: Double
    ) {
        playingTitle = title
        playingSourceLabel = sourceLabel
        playingProgressKey = progressKey
        playingUri = uri
        pendingSubs = subUris
        attachedSubUris = subUris
        activeSubText = ""
        pendingStartSec = startAt
        playerTime = startAt
        playerDuration = 0.0
        playerPaused = false
        playerDiag = ""
        playerError = null
        playerPanel = PlayerPanel.NONE
        hasSeenVideoLoaded = false
        touchOsd()
        currentScreen = TvScreen.PLAYER

        if (surfaceReady) {
            loadCurrentIntoMpv()
        }
    }

    private fun switchDecoderMode(mode: String) {
        val currentPos = KinevoMpvEngine.getTimePos()
        hwdecMode = mode
        activeSubText = ""
        KinevoMpvEngine.setDecoderMode(mode)
        playerPanel = PlayerPanel.NONE
        touchOsd()
        if (playingUri != null) {
            pendingStartSec = currentPos
            pendingSubs = attachedSubUris
            loadCurrentIntoMpv()
        }
    }

    private fun loadCurrentIntoMpv() {
        val uri = playingUri ?: return
        KinevoMpvEngine.loadFile(uri, pendingStartSec)
    }

    private fun exitPlayer() {
        if (playingProgressKey.isNotBlank()) {
            store.saveProgress(playingProgressKey, KinevoMpvEngine.getTimePos(), KinevoMpvEngine.getDuration())
        }
        KinevoMpvEngine.stopPlayback()
        LocalRangeProxy.clearAll()
        playerPanel = PlayerPanel.NONE
        playingUri = null
        pendingSubs = emptyList()
        attachedSubUris = emptyList()
        activeSubText = ""
        playerDiag = ""
        playerError = null
        shuffleQueue = emptyList()
        shuffleIndex = 0
        shuffleSource = null
        shuffleScanning = false
        shuffleMessage = null
        activePlaybackSiblings = emptyList()
        hasSeenVideoLoaded = false
        currentScreen = if (activeSource != null) TvScreen.BROWSER else TvScreen.HOME
    }

    private fun quickSeek(seconds: Int) {
        KinevoMpvEngine.seekBy(seconds)
        val next = (playerTime + seconds).let {
            if (playerDuration > 0.0) it.coerceIn(0.0, playerDuration) else it.coerceAtLeast(0.0)
        }
        playerTime = next
        quickSeekLabel = if (seconds >= 0) "+${seconds} s" else "${seconds} s"
        quickBarToken = System.currentTimeMillis()
    }

    private fun touchOsd() {
        osdVisible = true
        quickBarVisible = false
        osdTouchAt = System.currentTimeMillis()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val frame = holder.surfaceFrame
        KinevoMpvEngine.attachSurface(holder.surface, frame.width(), frame.height())
        surfaceReady = true
        if (currentScreen == TvScreen.PLAYER && playingUri != null) {
            loadCurrentIntoMpv()
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        KinevoMpvEngine.updateSurfaceSize(width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
        KinevoMpvEngine.detachSurface()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (currentScreen == TvScreen.PLAYER) {
            return when (keyCode) {
                KeyEvent.KEYCODE_BACK -> {
                    if (playerPanel != PlayerPanel.NONE) {
                        playerPanel = PlayerPanel.NONE
                        touchOsd()
                    } else {
                        exitPlayer()
                    }
                    true
                }
                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    quickSeek(-10)
                    true
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    quickSeek(10)
                    true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    touchOsd()
                    KinevoMpvEngine.togglePause()
                    true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (playerPanel == PlayerPanel.NONE && !osdVisible) {
                        quickSeek(-10)
                        true
                    } else {
                        osdTouchAt = System.currentTimeMillis()
                        super.onKeyDown(keyCode, event)
                    }
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (playerPanel == PlayerPanel.NONE && !osdVisible) {
                        quickSeek(10)
                        true
                    } else {
                        osdTouchAt = System.currentTimeMillis()
                        super.onKeyDown(keyCode, event)
                    }
                }
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER -> {
                    if (playerPanel == PlayerPanel.NONE && !osdVisible) {
                        touchOsd()
                        true
                    } else {
                        osdTouchAt = System.currentTimeMillis()
                        super.onKeyDown(keyCode, event)
                    }
                }
                else -> {
                    osdTouchAt = System.currentTimeMillis()
                    super.onKeyDown(keyCode, event)
                }
            }
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            when (currentScreen) {
                TvScreen.BROWSER -> {
                    if (editTargetEntry != null) {
                        editTargetEntry = null
                        editCandidates = emptyList()
                        editSearching = false
                        editSearched = false
                        editSearchError = null
                        return true
                    }
                    if (resumeCandidate != null) {
                        resumeCandidate = null
                        return true
                    }
                    navigateUpAction?.invoke() ?: run { currentScreen = TvScreen.HOME }
                    return true
                }
                TvScreen.SETTINGS -> {
                    currentScreen = TvScreen.HOME
                    return true
                }
                TvScreen.SCANNER, TvScreen.ADD_SERVER -> {
                    currentScreen = TvScreen.HOME
                    return true
                }
                else -> Unit
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun readSidecarBytes(source: ActiveSource, entry: BrowserEntry, maxBytes: Int): ByteArray? {
        if (entry.sizeBytes > maxBytes.toLong()) return null
        return runCatching {
            when (source.protocol) {
                SourceProtocol.USB -> {
                    val file = File(entry.path)
                    if (!file.exists() || !file.isFile || file.length() > maxBytes.toLong()) return null
                    file.inputStream().use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            total += read
                            if (total > maxBytes) return null
                            out.write(buf, 0, read)
                        }
                        if (total == 0) null else out.toByteArray()
                    }
                }
                SourceProtocol.SMB -> {
                    val srv = source.server ?: return null
                    SmbBrowserClient.createStreamSource(srv, entry).use { src ->
                        if (src.length > maxBytes.toLong()) return null
                        val limit = if (src.length > 0L) src.length else maxBytes.toLong()
                        src.openRange(0L, limit).use { reader -> readUpTo(reader, maxBytes) }
                    }
                }
                SourceProtocol.NFS -> {
                    val srv = source.server ?: return null
                    NfsBrowserClient.createStreamSource(srv, entry).use { src ->
                        if (src.length > maxBytes.toLong()) return null
                        val limit = if (src.length > 0L) src.length else maxBytes.toLong()
                        src.openRange(0L, limit).use { reader -> readUpTo(reader, maxBytes) }
                    }
                }
            }
        }.getOrNull()
    }

    private fun readUpTo(reader: CloseableByteReader, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = reader.read(buf, 0, buf.size)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return if (total == 0) null else out.toByteArray()
    }

    private fun collectVideosRecursively(
        source: ActiveSource,
        startPath: String,
        initialSiblings: List<BrowserEntry>
    ): List<ShuffleItem> {
        val maxDepth = 6
        val maxDirs = 60
        val maxVideos = 500
        val skipNames = setOf("@eadir", "\$recycle.bin", "system volume information", ".trash", ".thumbnails")

        val results = mutableListOf<ShuffleItem>()
        val visited = mutableSetOf<String>()
        val queue = ArrayDeque<Pair<String, Int>>()
        queue.addLast(startPath to 0)
        visited.add(startPath)

        var dirsScanned = 0
        while (queue.isNotEmpty() && dirsScanned < maxDirs && results.size < maxVideos) {
            val (dirPath, depth) = queue.removeFirst()
            val entries = if (depth == 0 && dirPath == startPath) {
                initialSiblings
            } else {
                runCatching {
                    when (source.protocol) {
                        SourceProtocol.USB -> UsbBrowserClient.listDirectory(dirPath)
                        SourceProtocol.SMB -> source.server?.let { SmbBrowserClient.listDirectory(it, dirPath) }.orEmpty()
                        SourceProtocol.NFS -> source.server?.let { NfsBrowserClient.listDirectory(it, dirPath) }.orEmpty()
                    }
                }.getOrDefault(emptyList())
            }
            dirsScanned++

            entries.forEach { entry ->
                if (entry.isVideo && results.size < maxVideos) {
                    results.add(ShuffleItem(entry = entry, siblings = entries))
                } else if (entry.isDirectory && depth < maxDepth) {
                    val lower = entry.name.trim().lowercase()
                    if (!lower.startsWith(".") && lower !in skipNames && visited.add(entry.path)) {
                        queue.addLast(entry.path to (depth + 1))
                    }
                }
            }
        }
        return results
    }

    override fun onDestroy() {
        if (playingProgressKey.isNotBlank()) {
            store.saveProgress(playingProgressKey, KinevoMpvEngine.getTimePos(), KinevoMpvEngine.getDuration())
        }
        LocalRangeProxy.clearAll()
        KinevoMpvEngine.release()
        super.onDestroy()
    }
}
