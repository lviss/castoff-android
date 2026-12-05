package org.castoff.control.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.castoff.control.settings.TvHost

/**
 * The Settings tab: the TV box host/port fields and Save button, moved as-is
 * off the main Control screen onto their own destination -- no behavior
 * change to how they work, just where they live. [hostHistory] additionally
 * lists every endpoint ever successfully connected to, most recent first, so
 * one can be tapped to switch back to it via [onSelectHost].
 */
@Composable
fun SettingsScreen(
    state: ControlUiState,
    onHostAddressChange: (String) -> Unit,
    onHostPortChange: (String) -> Unit,
    onSaveHost: () -> Unit,
    hostHistory: List<TvHost>,
    onSelectHost: (TvHost) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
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
        if (hostHistory.isNotEmpty()) {
            Text(text = "Previously connected", style = MaterialTheme.typography.titleMedium)
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(hostHistory) { host ->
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
