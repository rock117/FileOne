package com.example.fileone.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.fileone.domain.model.SortDirection
import com.example.fileone.domain.model.SortField
import com.example.fileone.domain.model.SortOrder
import com.example.fileone.domain.model.ViewMode
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK, BLACK }

enum class AccentColor { VIOLET, BLUE, GREEN, ORANGE, PINK }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val accent: AccentColor = AccentColor.VIOLET,
    val showHidden: Boolean = false,
    val defaultSort: SortOrder = SortOrder(SortField.NAME, SortDirection.ASC),
    val defaultViewMode: ViewMode = ViewMode.LIST,
    val trashRetentionDays: Int = 30,
)

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[KEY_THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColor = prefs[KEY_DYNAMIC] ?: false,
            accent = prefs[KEY_ACCENT]?.let { runCatching { AccentColor.valueOf(it) }.getOrNull() }
                ?: AccentColor.VIOLET,
            showHidden = prefs[KEY_HIDDEN] ?: false,
            defaultSort = SortOrder(
                field = prefs[KEY_SORT_FIELD]?.let { runCatching { SortField.valueOf(it) }.getOrNull() }
                    ?: SortField.NAME,
                direction = prefs[KEY_SORT_DIR]?.let { runCatching { SortDirection.valueOf(it) }.getOrNull() }
                    ?: SortDirection.ASC,
            ),
            defaultViewMode = prefs[KEY_VIEW]?.let { runCatching { ViewMode.valueOf(it) }.getOrNull() }
                ?: ViewMode.LIST,
            trashRetentionDays = prefs[KEY_RETENTION] ?: 30,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setThemeMode(mode: ThemeMode) = edit { it[KEY_THEME] = mode.name }

    suspend fun setDynamicColor(enabled: Boolean) = edit { it[KEY_DYNAMIC] = enabled }

    suspend fun setAccent(accent: AccentColor) = edit { it[KEY_ACCENT] = accent.name }

    suspend fun setShowHidden(show: Boolean) = edit { it[KEY_HIDDEN] = show }

    suspend fun setDefaultSort(order: SortOrder) = edit {
        it[KEY_SORT_FIELD] = order.field.name
        it[KEY_SORT_DIR] = order.direction.name
    }

    suspend fun setDefaultViewMode(mode: ViewMode) = edit { it[KEY_VIEW] = mode.name }

    suspend fun setTrashRetentionDays(days: Int) = edit { it[KEY_RETENTION] = days }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.settingsDataStore.edit { block(it) }
    }

    private companion object {
        val KEY_THEME = stringPreferencesKey("theme_mode")
        val KEY_DYNAMIC = booleanPreferencesKey("dynamic_color")
        val KEY_ACCENT = stringPreferencesKey("accent")
        val KEY_HIDDEN = booleanPreferencesKey("show_hidden")
        val KEY_SORT_FIELD = stringPreferencesKey("sort_field")
        val KEY_SORT_DIR = stringPreferencesKey("sort_direction")
        val KEY_VIEW = stringPreferencesKey("view_mode")
        val KEY_RETENTION = intPreferencesKey("trash_retention_days")
    }
}
