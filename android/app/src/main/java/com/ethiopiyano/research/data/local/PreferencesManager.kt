package com.ethiopiyano.research.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ethiopiyano_prefs")

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

data class UserSession(
    val accessToken: String?,
    val refreshToken: String?,
    val userId: String?,
    val userName: String?,
    val userEmail: String?
) {
    val isLoggedIn: Boolean get() = !accessToken.isNullOrBlank() && !userId.isNullOrBlank()
}

class PreferencesManager(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCESS_TOKEN = stringPreferencesKey("supabase_access_token")
        val REFRESH_TOKEN = stringPreferencesKey("supabase_refresh_token")
        val USER_ID = stringPreferencesKey("user_id")
        val USER_NAME = stringPreferencesKey("user_name")
        val USER_EMAIL = stringPreferencesKey("user_email")
        val AUTO_SYNC = booleanPreferencesKey("auto_sync")
    }

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.SYSTEM)
    }

    val autoSyncEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.AUTO_SYNC] ?: true
    }

    val session: Flow<UserSession> = context.dataStore.data.map { prefs ->
        UserSession(
            accessToken = prefs[Keys.ACCESS_TOKEN],
            refreshToken = prefs[Keys.REFRESH_TOKEN],
            userId = prefs[Keys.USER_ID],
            userName = prefs[Keys.USER_NAME],
            userEmail = prefs[Keys.USER_EMAIL]
        )
    }

    suspend fun getSession(): UserSession = session.first()

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAutoSync(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SYNC] = enabled }
    }

    suspend fun saveAuth(
        accessToken: String,
        refreshToken: String?,
        userId: String,
        name: String?,
        email: String?
    ) {
        context.dataStore.edit {
            it[Keys.ACCESS_TOKEN] = accessToken
            if (refreshToken != null) it[Keys.REFRESH_TOKEN] = refreshToken
            it[Keys.USER_ID] = userId
            if (name != null) it[Keys.USER_NAME] = name
            if (email != null) it[Keys.USER_EMAIL] = email
        }
    }

    suspend fun clearAuth() {
        context.dataStore.edit {
            it.remove(Keys.ACCESS_TOKEN)
            it.remove(Keys.REFRESH_TOKEN)
            it.remove(Keys.USER_ID)
            it.remove(Keys.USER_NAME)
            it.remove(Keys.USER_EMAIL)
        }
    }
}
