package org.castoff.control.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.castoff.control.fcast.FCastClient

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "castoff_settings")

@Serializable
data class TvHost(val address: String, val port: Int) {
    val isConfigured: Boolean get() = address.isNotBlank()
}

/** How many distinct endpoints [withHostRecorded] keeps before dropping the oldest. */
const val MAX_HOST_HISTORY = 10

/**
 * Returns [history] with [newest] moved to the front, removing any existing
 * entry for the same address/port first so each endpoint appears once, and
 * capped to [maxEntries] so the list can't grow without bound.
 */
fun withHostRecorded(history: List<TvHost>, newest: TvHost, maxEntries: Int = MAX_HOST_HISTORY): List<TvHost> =
    (listOf(newest) + history.filterNot { it.address == newest.address && it.port == newest.port })
        .take(maxEntries)

/**
 * Persists the user-configured castoff daemon host/port and the history of
 * previously connected endpoints (SharedPreferences-equivalent via DataStore).
 */
class HostSettings(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    val hostFlow: Flow<TvHost> = context.dataStore.data.map { prefs ->
        TvHost(
            address = prefs[ADDRESS_KEY] ?: "",
            port = prefs[PORT_KEY] ?: FCastClient.DEFAULT_PORT,
        )
    }

    /** Every distinct endpoint ever successfully connected to, most recent first. */
    val historyFlow: Flow<List<TvHost>> = context.dataStore.data.map { prefs ->
        decodeHistory(prefs[HISTORY_KEY])
    }

    suspend fun current(): TvHost = hostFlow.first()

    suspend fun save(address: String, port: Int) {
        context.dataStore.edit { prefs ->
            prefs[ADDRESS_KEY] = address.trim()
            prefs[PORT_KEY] = port
        }
    }

    /** Records a successful connection to [host] in [historyFlow], most recent first. */
    suspend fun recordConnected(host: TvHost) {
        if (!host.isConfigured) return
        context.dataStore.edit { prefs ->
            val updated = withHostRecorded(decodeHistory(prefs[HISTORY_KEY]), host)
            prefs[HISTORY_KEY] = json.encodeToString(ListSerializer(TvHost.serializer()), updated)
        }
    }

    private fun decodeHistory(raw: String?): List<TvHost> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString(ListSerializer(TvHost.serializer()), raw) }
            .getOrDefault(emptyList())
    }

    private companion object {
        val ADDRESS_KEY = stringPreferencesKey("tv_host_address")
        val PORT_KEY = intPreferencesKey("tv_host_port")
        val HISTORY_KEY = stringPreferencesKey("tv_host_history")
    }
}
