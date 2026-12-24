package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.PingMode
import com.example.data.network.RealDelayTester
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "config_yab_prefs")

data class UserSettings(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val pingTimeoutMs: Int = 5000,
    val pingMode: PingMode = PingMode.REAL_DELAY,
    val realDelayTestUrl: String = RealDelayTester.DEFAULT_TEST_URL,
    val autoUpdateOnStart: Boolean = false,
    val hideFailedConfigs: Boolean = false,
    val maxConfigsPerFeed: Int = 150
)

class UserPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PING_TIMEOUT_MS = intPreferencesKey("ping_timeout_ms")
        val PING_MODE = stringPreferencesKey("ping_mode")
        val REAL_DELAY_TEST_URL = stringPreferencesKey("real_delay_test_url")
        val AUTO_UPDATE = booleanPreferencesKey("auto_update_on_start")
        val HIDE_FAILED = booleanPreferencesKey("hide_failed_configs")
        val MAX_PER_FEED = intPreferencesKey("max_configs_per_feed")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: AppThemeMode.DARK.name
        val theme = runCatching { AppThemeMode.valueOf(themeStr) }.getOrDefault(AppThemeMode.DARK)
        val pingMode = PingMode.fromKey(prefs[Keys.PING_MODE])
        val testUrl = prefs[Keys.REAL_DELAY_TEST_URL]?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            ?: RealDelayTester.DEFAULT_TEST_URL
        UserSettings(
            themeMode = theme,
            pingTimeoutMs = prefs[Keys.PING_TIMEOUT_MS] ?: 5000,
            pingMode = pingMode,
            realDelayTestUrl = testUrl,
            autoUpdateOnStart = prefs[Keys.AUTO_UPDATE] ?: false,
            hideFailedConfigs = prefs[Keys.HIDE_FAILED] ?: false,
            maxConfigsPerFeed = prefs[Keys.MAX_PER_FEED] ?: 150
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setPingTimeoutMs(timeoutMs: Int) {
        context.dataStore.edit { it[Keys.PING_TIMEOUT_MS] = timeoutMs.coerceIn(1500, 12000) }
    }

    suspend fun setPingMode(mode: PingMode) {
        context.dataStore.edit { it[Keys.PING_MODE] = mode.storageKey }
    }

    suspend fun setRealDelayTestUrl(url: String) {
        val clean = url.trim()
        if (clean.startsWith("https://") || clean.startsWith("http://")) {
            context.dataStore.edit { it[Keys.REAL_DELAY_TEST_URL] = clean }
        }
    }

    suspend fun setAutoUpdateOnStart(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_UPDATE] = enabled }
    }

    suspend fun setHideFailedConfigs(hide: Boolean) {
        context.dataStore.edit { it[Keys.HIDE_FAILED] = hide }
    }

    suspend fun setMaxConfigsPerFeed(max: Int) {
        context.dataStore.edit { it[Keys.MAX_PER_FEED] = max.coerceIn(30, 500) }
    }
}
