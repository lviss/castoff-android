package org.castoff.control.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.castoff.control.settings.TvHost

/**
 * The fixed set of idle-screen picture durations offered on the settings
 * screen -- the daemon itself accepts any `pictureDurationSecs` value (see
 * `SetIdleSettingsMessage` in daemon/src/fcast.rs), but the app only ever
 * sends one of these.
 */
enum class PictureDurationOption(val seconds: Int, val label: String) {
    TEN_SECONDS(10, "10 sec"),
    THIRTY_SECONDS(30, "30 sec"),
    ONE_MINUTE(60, "1 min"),
    FIVE_MINUTES(300, "5 min"),
    TEN_MINUTES(600, "10 min"),
    THIRTY_MINUTES(1800, "30 min"),
}

/**
 * UI-only snapshot of the idle-screen settings shown on [SettingsScreen];
 * owned/updated by the caller. Mirrors the daemon's `IdleSettings`
 * (daemon/src/settings.rs) defaults until the real values arrive via
 * `RequestIdleSettings`.
 */
data class IdleSettingsUiState(
    val twentyFourHourClock: Boolean = true,
    val pictureDurationSecs: Int = PictureDurationOption.ONE_MINUTE.seconds,
    /**
     * Whether the fields above reflect a daemon-confirmed value rather than
     * just the struct's local defaults. The controls below stay disabled
     * until this is true, since `SetIdleSettings` always sends both fields
     * together -- sending a change before the real value of the other field
     * is known would silently overwrite it with a guessed default.
     */
    val isLoaded: Boolean = false,
    /** Feedback from a failed `RequestIdleSettings`/`SetIdleSettings`. */
    val statusMessage: String? = null,
)

/**
 * The Settings tab: the TV box host/port fields and Save button, moved as-is
 * off the main Control screen onto their own destination -- no behavior
 * change to how they work, just where they live. [hostHistory] additionally
 * lists every endpoint ever successfully connected to, most recent first, so
 * one can be tapped to switch back to it via [onSelectHost].
 *
 * [connection]'s failure reason and manual Connect action live here rather
 * than in the shared top bar ([ConnectionRow]) -- that row stays a single
 * line on every screen, and the detail only a reconnect attempt would show is
 * read here, next to the fields it's about.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: ControlUiState,
    connection: ConnectionStatus,
    onConnect: () -> Unit,
    onHostAddressChange: (String) -> Unit,
    onHostPortChange: (String) -> Unit,
    onSaveHost: () -> Unit,
    hostHistory: List<TvHost>,
    onSelectHost: (TvHost) -> Unit,
    idleSettingsState: IdleSettingsUiState,
    onToggleClockFormat: () -> Unit,
    onPictureDurationSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = "TV box", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = state.hostAddress,
            onValueChange = onHostAddressChange,
            label = { Text("Host or IP") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = state.hostPort,
            onValueChange = onHostPortChange,
            label = { Text("Port") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = onSaveHost, modifier = Modifier.fillMaxWidth()) {
            Text("Save")
        }
        state.settingsStatusMessage?.let { message ->
            Text(text = message, style = MaterialTheme.typography.bodySmall)
        }
        connection.detail?.let { detail ->
            Text(text = detail, style = MaterialTheme.typography.bodySmall)
        }
        if (connection.canConnect) {
            Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) {
                Text("Connect")
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        Text(text = "Idle screen", style = MaterialTheme.typography.titleMedium)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "24-hour clock")
            Switch(
                checked = idleSettingsState.twentyFourHourClock,
                onCheckedChange = { onToggleClockFormat() },
                enabled = idleSettingsState.isLoaded,
            )
        }
        Text(text = "Picture duration", style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PictureDurationOption.entries.forEach { option ->
                FilterChip(
                    selected = option.seconds == idleSettingsState.pictureDurationSecs,
                    onClick = { onPictureDurationSelect(option.seconds) },
                    label = { Text(option.label) },
                    enabled = idleSettingsState.isLoaded,
                )
            }
        }
        idleSettingsState.statusMessage?.let { message ->
            Text(text = message, style = MaterialTheme.typography.bodySmall)
        }

        if (hostHistory.isNotEmpty()) {
            Text(text = "Previously connected", style = MaterialTheme.typography.titleMedium)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                hostHistory.forEach { host ->
                    Text(
                        text = "${host.address}:${host.port}",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectHost(host) }
                            .padding(vertical = 8.dp),
                    )
                }
            }
        }
    }
}
