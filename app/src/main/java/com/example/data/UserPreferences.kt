package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "shengxia_settings")

enum class RecordingMode(val label: String, val shortLabel: String) {
    ROLLING_BUFFER("Highlight Buffer", "Buffer"),
    ALL_DAY("All-Day Memory", "All-Day")
}

enum class AppLanguage(val code: String) {
    SYSTEM("system"),
    ZH("zh"),
    EN("en");

    fun resolveIsChinese(): Boolean = when (this) {
        ZH -> true
        EN -> false
        SYSTEM -> Locale.getDefault().language.lowercase(Locale.US).startsWith("zh")
    }
}

data class RecorderSettings(
    val mode: RecordingMode = RecordingMode.ROLLING_BUFFER,
    val rollingWindowMinutes: Int = 30,
    val segmentDurationMinutes: Int = 5,
    val allDayRetentionDays: Int = 7,
    val vadThresholdDb: Int = -36,
    val vadPowerSaverEnabled: Boolean = true,
    val gpsTrailEnabled: Boolean = true,
    val gpsIntervalSeconds: Int = 120,
    val useWakeLock: Boolean = true,
    val analyzeOnlyWhenCharging: Boolean = true,
    val lanServerPort: Int = 8765,
    val callFolderUri: String = "",
    val darkTheme: Boolean = true,
    val language: AppLanguage = AppLanguage.SYSTEM
)

class UserPreferences(private val context: Context) {

    private object Keys {
        val MODE = stringPreferencesKey("recording_mode")
        val ROLLING_WINDOW_MIN = intPreferencesKey("rolling_window_minutes")
        val SEGMENT_DURATION_MIN = intPreferencesKey("segment_duration_minutes")
        val ALL_DAY_RETENTION_DAYS = intPreferencesKey("all_day_retention_days")
        val VAD_THRESHOLD_DB = intPreferencesKey("vad_threshold_db")
        val VAD_POWER_SAVER = booleanPreferencesKey("vad_power_saver_enabled")
        val GPS_TRAIL_ENABLED = booleanPreferencesKey("gps_trail_enabled")
        val GPS_INTERVAL_SEC = intPreferencesKey("gps_interval_seconds")
        val USE_WAKE_LOCK = booleanPreferencesKey("use_wake_lock")
        val ANALYZE_ONLY_CHARGING = booleanPreferencesKey("analyze_only_charging")
        val LAN_SERVER_PORT = intPreferencesKey("lan_server_port")
        val CALL_FOLDER_URI = stringPreferencesKey("call_folder_uri")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val LANGUAGE = stringPreferencesKey("app_language")
    }

    val settingsFlow: Flow<RecorderSettings> = context.dataStore.data.map { prefs ->
        val modeName = prefs[Keys.MODE] ?: RecordingMode.ROLLING_BUFFER.name
        val mode = runCatching { RecordingMode.valueOf(modeName) }.getOrDefault(RecordingMode.ROLLING_BUFFER)
        val langName = prefs[Keys.LANGUAGE] ?: AppLanguage.SYSTEM.name
        val language = runCatching { AppLanguage.valueOf(langName) }.getOrDefault(AppLanguage.SYSTEM)
        RecorderSettings(
            mode = mode,
            rollingWindowMinutes = prefs[Keys.ROLLING_WINDOW_MIN] ?: 30,
            segmentDurationMinutes = prefs[Keys.SEGMENT_DURATION_MIN] ?: 5,
            allDayRetentionDays = prefs[Keys.ALL_DAY_RETENTION_DAYS] ?: 7,
            vadThresholdDb = prefs[Keys.VAD_THRESHOLD_DB] ?: -36,
            vadPowerSaverEnabled = prefs[Keys.VAD_POWER_SAVER] ?: true,
            gpsTrailEnabled = prefs[Keys.GPS_TRAIL_ENABLED] ?: true,
            gpsIntervalSeconds = prefs[Keys.GPS_INTERVAL_SEC] ?: 120,
            useWakeLock = prefs[Keys.USE_WAKE_LOCK] ?: true,
            analyzeOnlyWhenCharging = prefs[Keys.ANALYZE_ONLY_CHARGING] ?: true,
            lanServerPort = prefs[Keys.LAN_SERVER_PORT] ?: 8765,
            callFolderUri = prefs[Keys.CALL_FOLDER_URI] ?: "",
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            language = language
        )
    }

    suspend fun setMode(mode: RecordingMode) {
        context.dataStore.edit { it[Keys.MODE] = mode.name }
    }

    suspend fun setRollingWindowMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.ROLLING_WINDOW_MIN] = minutes }
    }

    suspend fun setSegmentDurationMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.SEGMENT_DURATION_MIN] = minutes }
    }

    suspend fun setAllDayRetentionDays(days: Int) {
        context.dataStore.edit { it[Keys.ALL_DAY_RETENTION_DAYS] = days }
    }

    suspend fun setVadThresholdDb(db: Int) {
        context.dataStore.edit { it[Keys.VAD_THRESHOLD_DB] = db }
    }

    suspend fun setVadPowerSaverEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VAD_POWER_SAVER] = enabled }
    }

    suspend fun setGpsTrailEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.GPS_TRAIL_ENABLED] = enabled }
    }

    suspend fun setGpsIntervalSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.GPS_INTERVAL_SEC] = seconds }
    }

    suspend fun setUseWakeLock(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_WAKE_LOCK] = enabled }
    }

    suspend fun setAnalyzeOnlyWhenCharging(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ANALYZE_ONLY_CHARGING] = enabled }
    }

    suspend fun setCallFolderUri(uri: String) {
        context.dataStore.edit { it[Keys.CALL_FOLDER_URI] = uri }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = language.name }
    }
}
