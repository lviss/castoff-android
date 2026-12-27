package org.castoff.control

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.castoff.control.fcast.FCastClient
import org.castoff.control.fcast.FCastStatusListener
import org.castoff.control.fcast.IdleSettingsUpdateMessage
import org.castoff.control.fcast.PlaybackAnchor
import org.castoff.control.fcast.PlaybackDisplay
import org.castoff.control.fcast.PlaybackReport
import org.castoff.control.fcast.PlaybackState
import org.castoff.control.fcast.QueueStateMessage
import org.castoff.control.fcast.StatusEvent
import org.castoff.control.fcast.interpolatePosition
import org.castoff.control.fcast.playbackDisplayFor
import org.castoff.control.settings.HostSettings
import org.castoff.control.ui.CastoffApp
import org.castoff.control.ui.ConnectionStatus
import org.castoff.control.ui.ControlUiState
import org.castoff.control.ui.IdleSettingsUiState
import org.castoff.control.ui.QueueItemUi
import org.castoff.control.ui.WallpaperImageUi
import org.castoff.control.ui.WallpapersUiState
import org.castoff.control.ui.theme.CastoffControlTheme
import org.castoff.control.upload.ImageUploadClient

/** How often the displayed position ticks between daemon-pushed `PlaybackUpdate`s. */
private const val POSITION_TICK_INTERVAL_MS = 200L

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val hostSettings = HostSettings(applicationContext)

        setContent {
            CastoffControlTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val scope = rememberCoroutineScope()
                    var uiState by remember {
                        mutableStateOf(
                            ControlUiState(
                                hostAddress = "",
                                hostPort = FCastClient.DEFAULT_PORT.toString(),
                                isPlaying = false,
                                volume = 0.5f,
                                playbackStatusMessage = null,
                                settingsStatusMessage = null,
                            )
                        )
                    }

                    // The persisted host the status connection follows. A new
                    // emission (i.e. every Save) restarts the connection below.
                    val savedHost by hostSettings.hostFlow.collectAsState(initial = null)

                    // Every distinct endpoint ever successfully connected to, most
                    // recent first, shown on the Settings screen for quick switching.
                    val hostHistory by hostSettings.historyFlow.collectAsState(initial = emptyList())

                    LaunchedEffect(Unit) {
                        val saved = hostSettings.current()
                        uiState = uiState.copy(
                            hostAddress = saved.address,
                            hostPort = saved.port.toString(),
                        )
                    }

                    // What the status link is doing, so the screen can always say.
                    // Starts out "connecting" rather than "not connected" because
                    // the persisted host has not been read yet.
                    var connection by remember { mutableStateOf(ConnectionStatus.connecting("", 0)) }

                    // Bumped to force a fresh connection: the manual Connect
                    // button, and every return to the foreground (see below).
                    var reconnectToken by remember { mutableIntStateOf(0) }

                    // Anchor for interpolating the displayed position between pushed
                    // updates; null while not playing *or* while the link is down (see
                    // PlaybackAnchor's doc and the Disconnected branch below).
                    var anchor by remember { mutableStateOf<PlaybackAnchor?>(null) }

                    fun currentPlaybackDisplay() = PlaybackDisplay(
                        anchor = anchor,
                        isPlaying = uiState.isPlaying,
                        positionSeconds = uiState.positionSeconds,
                        durationSeconds = uiState.durationSeconds,
                    )

                    // Applies a display computed by playbackDisplayFor to both pieces of
                    // playback state, keeping anchor and uiState's fields in sync.
                    fun applyPlaybackDisplay(display: PlaybackDisplay) {
                        anchor = display.anchor
                        uiState = uiState.copy(
                            isPlaying = display.isPlaying,
                            positionSeconds = display.positionSeconds,
                            durationSeconds = display.durationSeconds,
                        )
                    }

                    // A link that is not up (a fresh attempt, or one that dropped)
                    // cannot speak for current playback: stop ticking and stop
                    // claiming playback is in progress, while keeping the last known
                    // position/duration frozen so they can still be shown as
                    // "(last known)". Every such reset goes through here so the
                    // sites can't drift apart again.
                    fun resetLivePlayback() {
                        anchor = null
                        uiState = uiState.copy(isPlaying = false, hasPlaybackReport = false)
                    }

                    // The queue, like playback state, cannot be trusted to still be
                    // current once the link drops or the host changes -- a fresh
                    // connection reloads it via RequestQueue rather than keeping the
                    // previous link's list on screen.
                    var lastQueueGenerationTime by remember { mutableStateOf<Long?>(null) }
                    fun resetQueue() {
                        lastQueueGenerationTime = null
                        uiState = uiState.copy(queueItems = emptyList(), queueCurrentIndex = null)
                    }

                    // `QueueState` can arrive from either the status connection's
                    // unprompted pushes or a command connection's RequestQueue/jump
                    // reply, with no ordering guarantee between the two. Drop any
                    // reply older than what's already applied so a slow reply can't
                    // clobber a push that raced ahead of it.
                    fun applyQueueState(state: QueueStateMessage) {
                        val last = lastQueueGenerationTime
                        if (last != null && state.generationTime <= last) return
                        lastQueueGenerationTime = state.generationTime
                        uiState = uiState.copy(
                            queueItems = state.items.map {
                                QueueItemUi(
                                    url = it.url,
                                    title = it.title,
                                    durationSecs = it.durationSecs,
                                    thumbnailUrl = ImageUploadClient.resolveThumbnailUrl(
                                        uiState.hostAddress,
                                        it.thumbnail,
                                    ),
                                )
                            },
                            queueCurrentIndex = state.currentIndex,
                        )
                    }

                    // The idle-screen settings (clock format, picture rotation interval,
                    // zoom-to-fill), separate from uiState since they're settings-screen-only
                    // and have nothing to do with playback/queue. Both the RequestIdleSettings
                    // reply and the SetIdleSettings reply carry a generationTime, so staleness
                    // *within* one connection is guarded the same way as the queue's
                    // applyQueueState. idleSettingsConnectionId, bumped by resetIdleSettings(),
                    // additionally guards staleness *across* a reset/reconnect the same way
                    // wallpapersRequestId does, since generationTime only orders replies from
                    // the same daemon connection. Writes are serialized through
                    // idleSettingsWriteJob so all-field SetIdleSettings requests reach the
                    // daemon in tap order rather than racing each other's TCP connections.
                    var idleSettingsState by remember { mutableStateOf(IdleSettingsUiState()) }
                    var lastIdleSettingsGenerationTime by remember { mutableStateOf<Long?>(null) }
                    var idleSettingsWriteJob by remember { mutableStateOf<Job?>(null) }
                    var idleSettingsConnectionId by remember { mutableLongStateOf(0L) }
                    fun resetIdleSettings() {
                        idleSettingsConnectionId++
                        lastIdleSettingsGenerationTime = null
                        idleSettingsState = IdleSettingsUiState()
                    }
                    fun applyIdleSettings(update: IdleSettingsUpdateMessage) {
                        val last = lastIdleSettingsGenerationTime
                        if (last != null && update.generationTime <= last) return
                        lastIdleSettingsGenerationTime = update.generationTime
                        idleSettingsState = idleSettingsState.copy(
                            twentyFourHourClock = update.twentyFourHourClock,
                            pictureDurationSecs = update.pictureDurationSecs,
                            zoomToFill = update.zoomToFill,
                            isLoaded = true,
                            statusMessage = null,
                        )
                    }

                    // The wallpapers screen's own state, separate from uiState since it
                    // has nothing to do with playback/queue. The daemon never pushes a
                    // change to this list (no upload/tag notification extension exists),
                    // so it's refreshed explicitly: once per status-connection Connected
                    // event (mirroring the queue's initial RequestQueue fetch) and on the
                    // screen's own manual refresh action.
                    var wallpapersState by remember { mutableStateOf(WallpapersUiState()) }

                    // GET /images replies have no server-assigned ordering (unlike
                    // QueueState's generationTime), and refreshWallpapers() can be
                    // triggered concurrently (the Connected handler plus manual
                    // refresh taps) or repeatedly (refresh mashing), so a local
                    // request counter stands in for the queue's generationTime: only
                    // the reply matching the latest issued request is applied.
                    // Bumping it on reset also drops any reply still in flight from
                    // before a disconnect/host change, since `scope` outlives the
                    // connection effect that calls resetWallpapers(). onToggleWallpaper,
                    // onDeleteWallpaper, and onDeleteAllWallpapers each bump it and check
                    // it too, since their replies also write wallpapersState: the bump
                    // keeps an earlier refresh from clobbering the toggle/delete, and the
                    // check keeps a toggle/delete's own reply from landing on state a
                    // later reset/refresh has replaced.
                    var wallpapersRequestId by remember { mutableStateOf(0L) }

                    fun resetWallpapers() {
                        wallpapersRequestId++
                        wallpapersState = WallpapersUiState()
                    }

                    fun refreshWallpapers() {
                        val address = uiState.hostAddress
                        if (address.isBlank()) return
                        val requestId = ++wallpapersRequestId
                        wallpapersState = wallpapersState.copy(isLoading = true)
                        scope.launch {
                            val result = ImageUploadClient(address).list()
                            if (requestId != wallpapersRequestId) return@launch
                            wallpapersState = result.fold(
                                onSuccess = { images ->
                                    WallpapersUiState(
                                        images = images.map { image ->
                                            WallpaperImageUi(
                                                id = image.id,
                                                url = ImageUploadClient(address).imageUrl(image.id),
                                                wallpaper = image.wallpaper,
                                            )
                                        },
                                    )
                                },
                                onFailure = { e ->
                                    wallpapersState.copy(isLoading = false, statusMessage = "Error: ${e.message}")
                                },
                            )
                        }
                    }

                    // Persistent status connection. Restarts on a new saved host
                    // (every Save) and on reconnectToken (manual Connect, or a return
                    // to the foreground). Each restart begins from "we know nothing
                    // about playback yet" rather than showing the previous link's
                    // state, because the daemon does not send its current status on
                    // connect -- see FCastStatusListener's doc.
                    LaunchedEffect(savedHost, reconnectToken) {
                        val host = savedHost
                        if (host == null || !host.isConfigured) {
                            connection = ConnectionStatus.notConfigured
                            resetLivePlayback()
                            resetQueue()
                            resetWallpapers()
                            resetIdleSettings()
                            uiState = uiState.copy(
                                positionSeconds = null,
                                durationSeconds = null,
                            )
                            return@LaunchedEffect
                        }

                        resetLivePlayback()
                        resetQueue()
                        resetWallpapers()
                        resetIdleSettings()
                        connection = ConnectionStatus.connecting(host.address, host.port)

                        FCastStatusListener(host.address, host.port).events().collect { event ->
                            when (event) {
                                StatusEvent.Connecting -> {
                                    resetLivePlayback()
                                    resetQueue()
                                    resetWallpapers()
                                    resetIdleSettings()
                                    connection = ConnectionStatus.connecting(host.address, host.port)
                                }

                                StatusEvent.Connected -> {
                                    connection = ConnectionStatus.connected(host.address, host.port)
                                    scope.launch { hostSettings.recordConnected(host) }
                                    // The status connection stays read-only apart from its
                                    // heartbeat (see FCastStatusListener's doc), so the
                                    // initial queue -- unlike playback, which the daemon
                                    // never reports until its next change -- is fetched
                                    // once via RequestQueue on a short-lived command
                                    // connection instead.
                                    launch {
                                        FCastClient(host.address, host.port).requestQueue()
                                            .onSuccess { applyQueueState(it) }
                                    }
                                    // Same reasoning as the queue above: RequestIdleSettings
                                    // fetches the current idle-screen settings once per
                                    // connection rather than waiting for an unprompted push.
                                    launch {
                                        val connectionId = idleSettingsConnectionId
                                        val result = FCastClient(host.address, host.port).requestIdleSettings()
                                        if (connectionId != idleSettingsConnectionId) return@launch
                                        result.onSuccess { applyIdleSettings(it) }
                                            .onFailure { e ->
                                                idleSettingsState = idleSettingsState.copy(statusMessage = "Error: ${e.message}")
                                            }
                                    }
                                    refreshWallpapers()
                                }

                                is StatusEvent.Disconnected -> {
                                    connection = ConnectionStatus.notConnected(
                                        host.address,
                                        host.port,
                                        event.reason,
                                    )
                                    resetLivePlayback()
                                    resetQueue()
                                    resetWallpapers()
                                    resetIdleSettings()
                                }

                                is StatusEvent.Playback -> {
                                    uiState = uiState.copy(hasPlaybackReport = true)
                                    applyPlaybackDisplay(
                                        playbackDisplayFor(
                                            state = PlaybackState.fromInt(event.update.state)
                                                ?: PlaybackState.IDLE,
                                            current = currentPlaybackDisplay(),
                                            report = PlaybackReport(
                                                timeSeconds = event.update.time,
                                                durationSeconds = event.update.duration,
                                                speed = event.update.speed,
                                            ),
                                        )
                                    )
                                }

                                is StatusEvent.Queue -> applyQueueState(event.state)
                            }
                        }
                    }

                    // Auto-connect on returning to the foreground. A socket the OS
                    // killed while the app was backgrounded can sit half-open, so the
                    // app's own "still connected" belief can't be trusted on resume:
                    // replace the link unconditionally instead of waiting out the
                    // listener's liveness timeout. Skipped on the first ON_START
                    // because the effect above already connects on composition.
                    val lifecycleOwner = LocalLifecycleOwner.current
                    var seenFirstStart by remember { mutableStateOf(false) }
                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_START) {
                                if (seenFirstStart) reconnectToken++ else seenFirstStart = true
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }

                    // Ticks the displayed position between pushed updates; restarts (or stops,
                    // when anchor is null) on every new anchor, i.e. on every pushed update.
                    LaunchedEffect(anchor) {
                        val currentAnchor = anchor ?: return@LaunchedEffect
                        while (isActive) {
                            uiState = uiState.copy(
                                positionSeconds = interpolatePosition(
                                    anchor = currentAnchor,
                                    nowElapsedRealtimeNanos = System.nanoTime(),
                                    durationSeconds = uiState.durationSeconds?.toDouble(),
                                ).toFloat(),
                            )
                            delay(POSITION_TICK_INTERVAL_MS)
                        }
                    }

                    fun clientOrNull(): FCastClient? {
                        val address = uiState.hostAddress
                        val port = uiState.hostPort.toIntOrNull()
                        if (address.isBlank() || port == null) {
                            uiState = uiState.copy(playbackStatusMessage = "Set a TV host and port first")
                            return null
                        }
                        return FCastClient(address, port)
                    }

                    CastoffApp(
                        state = uiState,
                        connection = connection,
                        onConnect = { reconnectToken++ },
                        onHostAddressChange = { uiState = uiState.copy(hostAddress = it) },
                        onHostPortChange = { uiState = uiState.copy(hostPort = it.filter(Char::isDigit)) },
                        onSaveHost = {
                            val port = uiState.hostPort.toIntOrNull() ?: FCastClient.DEFAULT_PORT
                            scope.launch {
                                hostSettings.save(uiState.hostAddress, port)
                                uiState = uiState.copy(settingsStatusMessage = "Saved")
                            }
                        },
                        hostHistory = hostHistory,
                        onSelectHost = { selected ->
                            uiState = uiState.copy(
                                hostAddress = selected.address,
                                hostPort = selected.port.toString(),
                            )
                            scope.launch {
                                hostSettings.save(selected.address, selected.port)
                                uiState = uiState.copy(settingsStatusMessage = "Saved")
                                reconnectToken++
                            }
                        },
                        onPlayPauseToggle = {
                            val client = clientOrNull() ?: return@CastoffApp
                            val nowPlaying = !uiState.isPlaying
                            scope.launch {
                                val result = if (nowPlaying) client.resume() else client.pause()
                                uiState = result.fold(
                                    onSuccess = {
                                        applyPlaybackDisplay(
                                            playbackDisplayFor(
                                                state = if (nowPlaying) PlaybackState.PLAYING else PlaybackState.PAUSED,
                                                current = currentPlaybackDisplay(),
                                            )
                                        )
                                        uiState.copy(playbackStatusMessage = null)
                                    },
                                    onFailure = { e -> uiState.copy(playbackStatusMessage = "Error: ${e.message}") },
                                )
                            }
                        },
                        onStop = {
                            val client = clientOrNull() ?: return@CastoffApp
                            scope.launch {
                                val result = client.stop()
                                uiState = result.fold(
                                    onSuccess = {
                                        applyPlaybackDisplay(
                                            playbackDisplayFor(
                                                state = PlaybackState.IDLE,
                                                current = currentPlaybackDisplay(),
                                            )
                                        )
                                        uiState.copy(playbackStatusMessage = null)
                                    },
                                    onFailure = { e -> uiState.copy(playbackStatusMessage = "Error: ${e.message}") },
                                )
                            }
                        },
                        onQueueJumpBackward = {
                            val client = clientOrNull() ?: return@CastoffApp
                            scope.launch {
                                val result = client.queueJumpBackward()
                                uiState = result.fold(
                                    onSuccess = { state ->
                                        applyQueueState(state)
                                        uiState.copy(playbackStatusMessage = null)
                                    },
                                    onFailure = { e -> uiState.copy(playbackStatusMessage = "Error: ${e.message}") },
                                )
                            }
                        },
                        onQueueJumpForward = {
                            val client = clientOrNull() ?: return@CastoffApp
                            scope.launch {
                                val result = client.queueJumpForward()
                                uiState = result.fold(
                                    onSuccess = { state ->
                                        applyQueueState(state)
                                        uiState.copy(playbackStatusMessage = null)
                                    },
                                    onFailure = { e -> uiState.copy(playbackStatusMessage = "Error: ${e.message}") },
                                )
                            }
                        },
                        onClearQueue = {
                            val client = clientOrNull() ?: return@CastoffApp
                            scope.launch {
                                val result = client.clearQueue()
                                uiState = result.fold(
                                    onSuccess = { state ->
                                        applyQueueState(state)
                                        uiState.copy(playbackStatusMessage = null)
                                    },
                                    onFailure = { e -> uiState.copy(playbackStatusMessage = "Error: ${e.message}") },
                                )
                            }
                        },
                        onQueueItemClick = { index ->
                            val client = clientOrNull() ?: return@CastoffApp
                            scope.launch {
                                val result = client.queueJumpToIndex(index)
                                uiState = result.fold(
                                    onSuccess = { state ->
                                        applyQueueState(state)
                                        uiState.copy(playbackStatusMessage = null)
                                    },
                                    onFailure = { e -> uiState.copy(playbackStatusMessage = "Error: ${e.message}") },
                                )
                            }
                        },
                        onSeek = { uiState = uiState.copy(seekPositionSeconds = it) },
                        onSeekFinished = {
                            val target = uiState.seekPositionSeconds
                            uiState = uiState.copy(seekPositionSeconds = null)
                            val client = clientOrNull() ?: return@CastoffApp
                            if (target == null) return@CastoffApp
                            scope.launch {
                                val result = client.seek(target.toDouble())
                                uiState = result.fold(
                                    onSuccess = { uiState.copy(playbackStatusMessage = null) },
                                    onFailure = { e -> uiState.copy(playbackStatusMessage = "Error: ${e.message}") },
                                )
                            }
                        },
                        onVolumeChange = { uiState = uiState.copy(volume = it) },
                        onVolumeChangeFinished = {
                            val client = clientOrNull() ?: return@CastoffApp
                            val volume = uiState.volume
                            scope.launch {
                                val result = client.setVolume(volume.toDouble())
                                uiState = result.fold(
                                    onSuccess = { uiState.copy(playbackStatusMessage = null) },
                                    onFailure = { e -> uiState.copy(playbackStatusMessage = "Error: ${e.message}") },
                                )
                            }
                        },
                        wallpapersState = wallpapersState,
                        onWallpapersRefresh = { refreshWallpapers() },
                        onToggleWallpaper = { id ->
                            val client = clientOrNull() ?: return@CastoffApp
                            val current = wallpapersState.images.find { it.id == id }?.wallpaper ?: false
                            val requestId = ++wallpapersRequestId
                            scope.launch {
                                val result = client.setImageWallpaper(id, !current)
                                if (requestId != wallpapersRequestId) return@launch
                                wallpapersState = result.fold(
                                    onSuccess = { update ->
                                        wallpapersState.copy(
                                            images = wallpapersState.images.map { image ->
                                                if (image.id == update.id) image.copy(wallpaper = update.wallpaper) else image
                                            },
                                            statusMessage = null,
                                        )
                                    },
                                    onFailure = { e -> wallpapersState.copy(statusMessage = "Error: ${e.message}") },
                                )
                            }
                        },
                        idleSettingsState = idleSettingsState,
                        onToggleClockFormat = {
                            val client = clientOrNull() ?: return@CastoffApp
                            if (!idleSettingsState.isLoaded) return@CastoffApp
                            val connectionId = idleSettingsConnectionId
                            val previousValue = idleSettingsState.twentyFourHourClock
                            val target = !previousValue
                            idleSettingsState = idleSettingsState.copy(twentyFourHourClock = target, statusMessage = null)
                            val previousJob = idleSettingsWriteJob
                            idleSettingsWriteJob = scope.launch {
                                previousJob?.join()
                                val result = client.setIdleSettings(
                                    target,
                                    idleSettingsState.pictureDurationSecs,
                                    idleSettingsState.zoomToFill,
                                )
                                if (connectionId != idleSettingsConnectionId) return@launch
                                idleSettingsState = result.fold(
                                    onSuccess = { update ->
                                        applyIdleSettings(update)
                                        idleSettingsState.copy(statusMessage = null)
                                    },
                                    onFailure = { e ->
                                        idleSettingsState.copy(
                                            twentyFourHourClock = previousValue,
                                            statusMessage = "Error: ${e.message}",
                                        )
                                    },
                                )
                            }
                        },
                        onPictureDurationSelect = { seconds ->
                            val client = clientOrNull() ?: return@CastoffApp
                            if (!idleSettingsState.isLoaded) return@CastoffApp
                            val connectionId = idleSettingsConnectionId
                            val previousValue = idleSettingsState.pictureDurationSecs
                            idleSettingsState = idleSettingsState.copy(pictureDurationSecs = seconds, statusMessage = null)
                            val previousJob = idleSettingsWriteJob
                            idleSettingsWriteJob = scope.launch {
                                previousJob?.join()
                                val result = client.setIdleSettings(
                                    idleSettingsState.twentyFourHourClock,
                                    seconds,
                                    idleSettingsState.zoomToFill,
                                )
                                if (connectionId != idleSettingsConnectionId) return@launch
                                idleSettingsState = result.fold(
                                    onSuccess = { update ->
                                        applyIdleSettings(update)
                                        idleSettingsState.copy(statusMessage = null)
                                    },
                                    onFailure = { e ->
                                        idleSettingsState.copy(
                                            pictureDurationSecs = previousValue,
                                            statusMessage = "Error: ${e.message}",
                                        )
                                    },
                                )
                            }
                        },
                        onToggleZoomToFill = {
                            val client = clientOrNull() ?: return@CastoffApp
                            if (!idleSettingsState.isLoaded) return@CastoffApp
                            val connectionId = idleSettingsConnectionId
                            val previousValue = idleSettingsState.zoomToFill
                            val target = !previousValue
                            idleSettingsState = idleSettingsState.copy(zoomToFill = target, statusMessage = null)
                            val previousJob = idleSettingsWriteJob
                            idleSettingsWriteJob = scope.launch {
                                previousJob?.join()
                                val result = client.setIdleSettings(
                                    idleSettingsState.twentyFourHourClock,
                                    idleSettingsState.pictureDurationSecs,
                                    target,
                                )
                                if (connectionId != idleSettingsConnectionId) return@launch
                                idleSettingsState = result.fold(
                                    onSuccess = { update ->
                                        applyIdleSettings(update)
                                        idleSettingsState.copy(statusMessage = null)
                                    },
                                    onFailure = { e ->
                                        idleSettingsState.copy(
                                            zoomToFill = previousValue,
                                            statusMessage = "Error: ${e.message}",
                                        )
                                    },
                                )
                            }
                        },
                        onDeleteWallpaper = { id ->
                            val address = uiState.hostAddress
                            if (address.isBlank()) return@CastoffApp
                            val requestId = ++wallpapersRequestId
                            scope.launch {
                                val result = ImageUploadClient(address).delete(id)
                                if (requestId != wallpapersRequestId) return@launch
                                wallpapersState = result.fold(
                                    onSuccess = {
                                        wallpapersState.copy(
                                            images = wallpapersState.images.filterNot { it.id == id },
                                            statusMessage = null,
                                        )
                                    },
                                    onFailure = { e -> wallpapersState.copy(statusMessage = "Error: ${e.message}") },
                                )
                            }
                        },
                        onDeleteAllWallpapers = {
                            val address = uiState.hostAddress
                            if (address.isBlank()) return@CastoffApp
                            val requestId = ++wallpapersRequestId
                            scope.launch {
                                val result = ImageUploadClient(address).deleteAll()
                                if (requestId != wallpapersRequestId) return@launch
                                wallpapersState = result.fold(
                                    onSuccess = { wallpapersState.copy(images = emptyList(), statusMessage = null) },
                                    onFailure = { e -> wallpapersState.copy(statusMessage = "Error: ${e.message}") },
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}
