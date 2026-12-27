package org.castoff.control.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.castoff.control.settings.TvHost

/** The app's top-level destinations, reachable from the bottom navigation bar. */
enum class AppTab(val label: String) {
    CONTROL("Control"),
    WALLPAPERS("Wallpapers"),
    SETTINGS("Settings"),
}

/**
 * The app's navigation shell: a connection indicator hoisted into a shared top
 * bar above every [AppTab] -- so it's structurally present on every screen
 * rather than duplicated per screen -- and a bottom navigation bar switching
 * between [ControlScreen] (queue + playback, pinned controls),
 * [WallpapersScreen] (stored-image thumbnail grid and wallpaper tagging), and
 * [SettingsScreen] (Castoff Server host/port).
 */
@Composable
fun CastoffApp(
    state: ControlUiState,
    connection: ConnectionStatus,
    onConnect: () -> Unit,
    onHostAddressChange: (String) -> Unit,
    onHostPortChange: (String) -> Unit,
    onSaveHost: () -> Unit,
    hostHistory: List<TvHost>,
    onSelectHost: (TvHost) -> Unit,
    onPlayPauseToggle: () -> Unit,
    onStop: () -> Unit,
    onQueueJumpBackward: () -> Unit,
    onQueueJumpForward: () -> Unit,
    onClearQueue: () -> Unit,
    onQueueItemClick: (Int) -> Unit,
    onSeek: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onVolumeChangeFinished: () -> Unit,
    wallpapersState: WallpapersUiState,
    onWallpapersRefresh: () -> Unit,
    onToggleWallpaper: (String) -> Unit,
    idleSettingsState: IdleSettingsUiState,
    onToggleClockFormat: () -> Unit,
    onPictureDurationSelect: (Int) -> Unit,
    onToggleZoomToFill: () -> Unit,
    onDeleteWallpaper: (String) -> Unit,
    onDeleteAllWallpapers: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableStateOf(AppTab.CONTROL) }

    Scaffold(
        topBar = {
            Column(
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            ) {
                Text(text = "Castoff Control", style = MaterialTheme.typography.headlineSmall)
                ConnectionRow(connection = connection, onConnect = onConnect)
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == AppTab.CONTROL,
                    onClick = { selectedTab = AppTab.CONTROL },
                    icon = { Icon(imageVector = Icons.Filled.PlayArrow, contentDescription = null) },
                    label = { Text(AppTab.CONTROL.label) },
                )
                NavigationBarItem(
                    selected = selectedTab == AppTab.WALLPAPERS,
                    onClick = { selectedTab = AppTab.WALLPAPERS },
                    icon = { Icon(imageVector = Icons.Filled.Wallpaper, contentDescription = null) },
                    label = { Text(AppTab.WALLPAPERS.label) },
                )
                NavigationBarItem(
                    selected = selectedTab == AppTab.SETTINGS,
                    onClick = { selectedTab = AppTab.SETTINGS },
                    icon = { Icon(imageVector = Icons.Filled.Settings, contentDescription = null) },
                    label = { Text(AppTab.SETTINGS.label) },
                )
            }
        },
    ) { contentPadding ->
        when (selectedTab) {
            AppTab.CONTROL -> ControlScreen(
                state = state,
                connection = connection,
                onPlayPauseToggle = onPlayPauseToggle,
                onStop = onStop,
                onQueueJumpBackward = onQueueJumpBackward,
                onQueueJumpForward = onQueueJumpForward,
                onClearQueue = onClearQueue,
                onQueueItemClick = onQueueItemClick,
                onSeek = onSeek,
                onSeekFinished = onSeekFinished,
                onVolumeChange = onVolumeChange,
                onVolumeChangeFinished = onVolumeChangeFinished,
                modifier = Modifier.padding(contentPadding),
            )

            AppTab.WALLPAPERS -> WallpapersScreen(
                state = wallpapersState,
                onRefresh = onWallpapersRefresh,
                onToggleWallpaper = onToggleWallpaper,
                onDelete = onDeleteWallpaper,
                onDeleteAll = onDeleteAllWallpapers,
                modifier = Modifier.padding(contentPadding),
            )

            AppTab.SETTINGS -> SettingsScreen(
                state = state,
                onHostAddressChange = onHostAddressChange,
                onHostPortChange = onHostPortChange,
                onSaveHost = onSaveHost,
                hostHistory = hostHistory,
                onSelectHost = onSelectHost,
                idleSettingsState = idleSettingsState,
                onToggleClockFormat = onToggleClockFormat,
                onPictureDurationSelect = onPictureDurationSelect,
                onToggleZoomToFill = onToggleZoomToFill,
                modifier = Modifier.padding(contentPadding),
            )
        }
    }
}
