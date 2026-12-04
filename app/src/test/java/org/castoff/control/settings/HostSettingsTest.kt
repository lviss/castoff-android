package org.castoff.control.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [withHostRecorded] is the pure history-list logic behind
 * [HostSettings.recordConnected] (DataStore access itself needs an Android
 * [android.content.Context] so isn't exercised by a plain unit test) --
 * pinning its ordering/dedupe/cap behavior here instead.
 */
class HostSettingsTest {

    @Test
    fun `a new host is added to the front of an empty history`() {
        val result = withHostRecorded(history = emptyList(), newest = TvHost("10.0.0.1", 46899))

        assertEquals(listOf(TvHost("10.0.0.1", 46899)), result)
    }

    @Test
    fun `a new host is prepended ahead of existing entries`() {
        val existing = listOf(TvHost("10.0.0.2", 46899))

        val result = withHostRecorded(history = existing, newest = TvHost("10.0.0.1", 46899))

        assertEquals(listOf(TvHost("10.0.0.1", 46899), TvHost("10.0.0.2", 46899)), result)
    }

    @Test
    fun `reconnecting to an already-known host moves it to the front instead of duplicating it`() {
        val existing = listOf(
            TvHost("10.0.0.1", 46899),
            TvHost("10.0.0.2", 46899),
            TvHost("10.0.0.3", 46899),
        )

        val result = withHostRecorded(history = existing, newest = TvHost("10.0.0.2", 46899))

        assertEquals(
            listOf(TvHost("10.0.0.2", 46899), TvHost("10.0.0.1", 46899), TvHost("10.0.0.3", 46899)),
            result,
        )
    }

    @Test
    fun `the same address on a different port is a distinct entry`() {
        val existing = listOf(TvHost("10.0.0.1", 46899))

        val result = withHostRecorded(history = existing, newest = TvHost("10.0.0.1", 9999))

        assertEquals(listOf(TvHost("10.0.0.1", 9999), TvHost("10.0.0.1", 46899)), result)
    }

    @Test
    fun `history is capped to maxEntries, dropping the oldest`() {
        val existing = listOf(
            TvHost("10.0.0.1", 46899),
            TvHost("10.0.0.2", 46899),
            TvHost("10.0.0.3", 46899),
        )

        val result = withHostRecorded(history = existing, newest = TvHost("10.0.0.4", 46899), maxEntries = 3)

        assertEquals(
            listOf(TvHost("10.0.0.4", 46899), TvHost("10.0.0.1", 46899), TvHost("10.0.0.2", 46899)),
            result,
        )
    }
}
