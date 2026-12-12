package br.com.borges.financeiro.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import br.com.borges.financeiro.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

private val Context.dataStore by preferencesDataStore(name = "session")

/** Estado persistente: credencial do app, cursores de sincronização e preferências. */
data class SessionState(
    val server: String,
    val token: String?,
    val userName: String?,
    val lastSync: Long,
    val lastSyncError: String?,
    val settings: Map<String, String>,
    val biometricLock: Boolean,
    val theme: String,
) {
    val loggedIn get() = !token.isNullOrBlank()
    val debtors: List<String>
        get() = (settings["debtor_names"] ?: "Familia")
            .split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val splitFamily get() = settings["split_familia_analytics"] == "true"
}

class SessionStore(private val context: Context) {
    private object K {
        val server = stringPreferencesKey("server")
        val token = stringPreferencesKey("token")
        val userName = stringPreferencesKey("user_name")
        val cursors = stringPreferencesKey("cursors")
        val tomb = longPreferencesKey("tomb_cursor")
        val offset = longPreferencesKey("server_offset")
        val lastSync = longPreferencesKey("last_sync")
        val lastSyncError = stringPreferencesKey("last_sync_error")
        val settings = stringPreferencesKey("settings")
        val biometric = booleanPreferencesKey("biometric_lock")
        val theme = stringPreferencesKey("theme")
        val notifiedDay = intPreferencesKey("notified_day")
    }

    private val json = Json { ignoreUnknownKeys = true }

    val state: Flow<SessionState> = context.dataStore.data.map { p -> p.toState() }

    private fun Preferences.toState() = SessionState(
        server = this[K.server] ?: BuildConfig.DEFAULT_SERVER,
        token = this[K.token],
        userName = this[K.userName],
        lastSync = this[K.lastSync] ?: 0L,
        lastSyncError = this[K.lastSyncError],
        settings = this[K.settings]?.let { decodeMap(it) } ?: emptyMap(),
        biometricLock = this[K.biometric] ?: false,
        theme = this[K.theme] ?: "system",
    )

    suspend fun current(): SessionState = state.first()

    suspend fun login(server: String, token: String, userName: String) = context.dataStore.edit {
        it[K.server] = server.trimEnd('/')
        it[K.token] = token
        it[K.userName] = userName
    }

    /** Sai da conta e apaga os cursores (o banco local é limpo pelo chamador). */
    suspend fun logout() = context.dataStore.edit {
        it.remove(K.token); it.remove(K.userName); it.remove(K.cursors); it.remove(K.tomb)
        it.remove(K.lastSync); it.remove(K.settings); it.remove(K.lastSyncError)
    }

    suspend fun resetCursors() = context.dataStore.edit { it.remove(K.cursors); it.remove(K.tomb) }

    suspend fun cursors(): MutableMap<String, String> =
        context.dataStore.data.first()[K.cursors]?.let { decodeMap(it).toMutableMap() } ?: mutableMapOf()

    suspend fun tombCursor(): Long = context.dataStore.data.first()[K.tomb] ?: 0L

    suspend fun saveCursors(c: Map<String, String>, tomb: Long) = context.dataStore.edit {
        it[K.cursors] = encodeMap(c); it[K.tomb] = tomb
    }

    suspend fun serverOffset(): Long = context.dataStore.data.first()[K.offset] ?: 0L
    suspend fun setServerOffset(v: Long) = context.dataStore.edit { it[K.offset] = v }

    suspend fun syncFinished(error: String?) = context.dataStore.edit {
        if (error == null) { it[K.lastSync] = System.currentTimeMillis(); it.remove(K.lastSyncError) }
        else it[K.lastSyncError] = error
    }

    suspend fun saveSettings(s: Map<String, String>) = context.dataStore.edit { it[K.settings] = encodeMap(s) }
    suspend fun setBiometric(v: Boolean) = context.dataStore.edit { it[K.biometric] = v }
    suspend fun setTheme(v: String) = context.dataStore.edit { it[K.theme] = v }
    suspend fun setServer(v: String) = context.dataStore.edit { it[K.server] = v.trimEnd('/') }

    suspend fun notifiedDay(): Int = context.dataStore.data.first()[K.notifiedDay] ?: 0
    suspend fun setNotifiedDay(d: Int) = context.dataStore.edit { it[K.notifiedDay] = d }

    private fun encodeMap(m: Map<String, String>) = JsonObject(m.mapValues { JsonPrimitive(it.value) }).toString()
    private fun decodeMap(s: String): Map<String, String> = runCatching {
        json.parseToJsonElement(s).jsonObject.mapValues { (it.value as? JsonPrimitive)?.contentOrNull ?: "" }
    }.getOrDefault(emptyMap())
}
