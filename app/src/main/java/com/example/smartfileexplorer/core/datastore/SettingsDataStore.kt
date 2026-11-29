package com.example.smartfileexplorer.core.datastore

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
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "smart_explorer_settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class FileViewMode { LIST, GRID }
enum class FileSortOption { NAME_ASC, NAME_DESC, DATE_DESC, SIZE_DESC, TYPE_ASC }
enum class AnalysisQuality(val label: String, val maxSeconds: Int, val hopSize: Int) {
    FAST("Fast (60s window)", 60, 512),
    BALANCED("Balanced (120s window)", 120, 256),
    HIGH_PRECISION("High Precision (Full / 240s)", 240, 256)
}

@Serializable
data class CustomTempoRange(
    val id: String,
    val label: String,
    val minBpm: Int,
    val maxBpm: Int
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val defaultFileView: FileViewMode = FileViewMode.LIST,
    val defaultSortOption: FileSortOption = FileSortOption.NAME_ASC,
    val analysisQuality: AnalysisQuality = AnalysisQuality.BALANCED,
    val minBpmRange: Int = 40,
    val maxBpmRange: Int = 240,
    val analysisConcurrency: Int = 2,
    val showWaveform: Boolean = true,
    val autoAnalyzeNewTracks: Boolean = false,
    val pauseOnAudioFocusLoss: Boolean = true,
    val pauseOnHeadphoneDisconnect: Boolean = true,
    val customTempoRanges: List<CustomTempoRange> = emptyList()
)

class SettingsDataStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val FILE_VIEW = stringPreferencesKey("file_view")
        val SORT_OPTION = stringPreferencesKey("sort_option")
        val ANALYSIS_QUALITY = stringPreferencesKey("analysis_quality")
        val MIN_BPM = intPreferencesKey("min_bpm")
        val MAX_BPM = intPreferencesKey("max_bpm")
        val CONCURRENCY = intPreferencesKey("analysis_concurrency")
        val SHOW_WAVEFORM = booleanPreferencesKey("show_waveform")
        val AUTO_ANALYZE = booleanPreferencesKey("auto_analyze_new_tracks")
        val PAUSE_FOCUS = booleanPreferencesKey("pause_audio_focus")
        val PAUSE_HEADSET = booleanPreferencesKey("pause_headset")
        val CUSTOM_RANGES = stringPreferencesKey("custom_tempo_ranges")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val customRanges = prefs[Keys.CUSTOM_RANGES]?.let { raw ->
            runCatching { json.decodeFromString<List<CustomTempoRange>>(raw) }.getOrDefault(emptyList())
        } ?: emptyList()

        AppSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            defaultFileView = prefs[Keys.FILE_VIEW]?.let { runCatching { FileViewMode.valueOf(it) }.getOrNull() } ?: FileViewMode.LIST,
            defaultSortOption = prefs[Keys.SORT_OPTION]?.let { runCatching { FileSortOption.valueOf(it) }.getOrNull() } ?: FileSortOption.NAME_ASC,
            analysisQuality = prefs[Keys.ANALYSIS_QUALITY]?.let { runCatching { AnalysisQuality.valueOf(it) }.getOrNull() } ?: AnalysisQuality.BALANCED,
            minBpmRange = (prefs[Keys.MIN_BPM] ?: 40).coerceIn(40, 120),
            maxBpmRange = (prefs[Keys.MAX_BPM] ?: 240).coerceIn(140, 240),
            analysisConcurrency = (prefs[Keys.CONCURRENCY] ?: 2).coerceIn(1, 3),
            showWaveform = prefs[Keys.SHOW_WAVEFORM] ?: true,
            autoAnalyzeNewTracks = prefs[Keys.AUTO_ANALYZE] ?: false,
            pauseOnAudioFocusLoss = prefs[Keys.PAUSE_FOCUS] ?: true,
            pauseOnHeadphoneDisconnect = prefs[Keys.PAUSE_HEADSET] ?: true,
            customTempoRanges = customRanges
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    suspend fun setDynamicColor(enabled: Boolean) = context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    suspend fun setDefaultFileView(mode: FileViewMode) = context.dataStore.edit { it[Keys.FILE_VIEW] = mode.name }
    suspend fun setDefaultSortOption(option: FileSortOption) = context.dataStore.edit { it[Keys.SORT_OPTION] = option.name }
    suspend fun setAnalysisQuality(quality: AnalysisQuality) = context.dataStore.edit { it[Keys.ANALYSIS_QUALITY] = quality.name }
    suspend fun setBpmRange(min: Int, max: Int) = context.dataStore.edit {
        it[Keys.MIN_BPM] = min.coerceIn(40, 120)
        it[Keys.MAX_BPM] = max.coerceIn(140, 240)
    }
    suspend fun setAnalysisConcurrency(count: Int) = context.dataStore.edit { it[Keys.CONCURRENCY] = count.coerceIn(1, 3) }
    suspend fun setShowWaveform(show: Boolean) = context.dataStore.edit { it[Keys.SHOW_WAVEFORM] = show }
    suspend fun setAutoAnalyzeNewTracks(enabled: Boolean) = context.dataStore.edit { it[Keys.AUTO_ANALYZE] = enabled }
    suspend fun setPauseOnAudioFocusLoss(enabled: Boolean) = context.dataStore.edit { it[Keys.PAUSE_FOCUS] = enabled }
    suspend fun setPauseOnHeadphoneDisconnect(enabled: Boolean) = context.dataStore.edit { it[Keys.PAUSE_HEADSET] = enabled }
    suspend fun addCustomTempoRange(range: CustomTempoRange) = context.dataStore.edit { prefs ->
        val existing = prefs[Keys.CUSTOM_RANGES]?.let { raw ->
            runCatching { json.decodeFromString<List<CustomTempoRange>>(raw) }.getOrDefault(emptyList())
        } ?: emptyList()
        val updated = (existing.filterNot { it.id == range.id } + range).sortedBy { it.minBpm }
        prefs[Keys.CUSTOM_RANGES] = json.encodeToString(updated)
    }
    suspend fun removeCustomTempoRange(id: String) = context.dataStore.edit { prefs ->
        val existing = prefs[Keys.CUSTOM_RANGES]?.let { raw ->
            runCatching { json.decodeFromString<List<CustomTempoRange>>(raw) }.getOrDefault(emptyList())
        } ?: emptyList()
        prefs[Keys.CUSTOM_RANGES] = json.encodeToString(existing.filterNot { it.id == id })
    }
}
