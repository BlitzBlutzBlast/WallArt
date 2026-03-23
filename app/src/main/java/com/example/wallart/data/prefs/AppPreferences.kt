package com.example.wallart.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "wallart_prefs")

@Singleton
class AppPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val store = context.dataStore

    // ── Readers ──────────────────────────────────────────────────────────────

    val intervalMinutes: Flow<Int> = store.data.map { it[Keys.INTERVAL_MINUTES] ?: DEFAULT_INTERVAL }

    val overlayEnabled: Flow<Boolean> = store.data.map { it[Keys.OVERLAY_ENABLED] ?: false }

    val autoDim: Flow<Boolean> = store.data.map { it[Keys.AUTO_DIM] ?: true }

    /** "AIC" | "MET" | "BOTH" */
    val source: Flow<String> = store.data.map { it[Keys.SOURCE] ?: "AIC" }

    // ── Writers ───────────────────────────────────────────────────────────────

    suspend fun setIntervalMinutes(minutes: Int) {
        store.edit { it[Keys.INTERVAL_MINUTES] = minutes }
    }

    suspend fun setOverlayEnabled(enabled: Boolean) {
        store.edit { it[Keys.OVERLAY_ENABLED] = enabled }
    }

    suspend fun setAutoDim(enabled: Boolean) {
        store.edit { it[Keys.AUTO_DIM] = enabled }
    }

    suspend fun setSource(value: String) {
        store.edit { it[Keys.SOURCE] = value }
    }

    // ── Keys ──────────────────────────────────────────────────────────────────

    private object Keys {
        val INTERVAL_MINUTES = intPreferencesKey("interval_minutes")
        val OVERLAY_ENABLED  = booleanPreferencesKey("overlay_enabled")
        val AUTO_DIM         = booleanPreferencesKey("auto_dim")
        val SOURCE           = stringPreferencesKey("source")
    }

    companion object {
        const val DEFAULT_INTERVAL = 10
        val INTERVAL_OPTIONS = listOf(5, 10, 20, 30)
    }
}
