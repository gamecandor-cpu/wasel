package com.wasel.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "wasel_prefs")

class UserPrefs(private val context: Context) {
    companion object {
        val KEY_USER_ID = stringPreferencesKey("user_id")
        val KEY_DISPLAY_NAME = stringPreferencesKey("display_name")
        val KEY_HANDLE = stringPreferencesKey("handle")
        val KEY_BIO = stringPreferencesKey("bio")
        val KEY_SERVER_URL = stringPreferencesKey("server_url")
        val KEY_FCM_TOKEN = stringPreferencesKey("fcm_token")
        val KEY_PROFILE_JSON = stringPreferencesKey("profile_json")
        const val DEFAULT_SERVER = "http://10.0.2.2:8080"
    }

    val userIdFlow: Flow<String> = context.dataStore.data.map { it[KEY_USER_ID] ?: "" }
    val displayNameFlow: Flow<String> = context.dataStore.data.map { it[KEY_DISPLAY_NAME] ?: "" }
    val handleFlow: Flow<String> = context.dataStore.data.map { it[KEY_HANDLE] ?: "" }
    val serverUrlFlow: Flow<String> = context.dataStore.data.map { it[KEY_SERVER_URL] ?: DEFAULT_SERVER }
    val fcmTokenFlow: Flow<String> = context.dataStore.data.map { it[KEY_FCM_TOKEN] ?: "" }
    val profileJsonFlow: Flow<String> = context.dataStore.data.map { it[KEY_PROFILE_JSON] ?: "" }

    /** Converts a REST base URL (http/https) to the matching WebSocket URL. */
    fun toWsUrl(restUrl: String): String {
        val base = restUrl.trim().removeSuffix("/")
        val scheme = if (base.startsWith("https://")) "wss" else "ws"
        val host = base.removePrefix("https://").removePrefix("http://")
        return "$scheme://$host/ws"
    }

    suspend fun saveProfile(
        userId: String,
        name: String,
        handle: String,
        bio: String,
        serverUrl: String,
        profileJson: String
    ) {
        context.dataStore.edit {
            it[KEY_USER_ID] = userId
            it[KEY_DISPLAY_NAME] = name
            it[KEY_HANDLE] = handle
            it[KEY_BIO] = bio
            it[KEY_SERVER_URL] = serverUrl
            it[KEY_PROFILE_JSON] = profileJson
        }
    }

    suspend fun saveServerUrl(url: String) {
        context.dataStore.edit { it[KEY_SERVER_URL] = url }
    }

    suspend fun saveFcmToken(token: String) {
        context.dataStore.edit { it[KEY_FCM_TOKEN] = token }
    }

    suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }
}
