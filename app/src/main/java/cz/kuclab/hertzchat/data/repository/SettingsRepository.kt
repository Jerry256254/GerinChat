package cz.kuclab.hertzchat.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Context.settingsDataStore by preferencesDataStore(name = "hertzchat_settings")

private val KEY_DISCOVERABLE = booleanPreferencesKey("discoverable")
private val KEY_MEDIA_QUALITY = stringPreferencesKey("media_quality") // ORIGINAL | HIGH | BALANCED
private val KEY_NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
private val KEY_AUTO_ACCEPT_REQUESTS = booleanPreferencesKey("auto_accept_requests")
private val KEY_FRIEND_REQUESTS_ENABLED = booleanPreferencesKey("friend_requests_enabled")
private val KEY_LANGUAGE_CODE = stringPreferencesKey("language_code")
private val KEY_PUSH_WAKE_ENABLED = booleanPreferencesKey("push_wake_enabled")
private val KEY_NTFY_SERVER_URL = stringPreferencesKey("ntfy_server_url")
private val KEY_PUSH_TOPIC = stringPreferencesKey("push_topic")
private val KEY_PUSH_LAST_SEEN_ID = stringPreferencesKey("push_last_seen_id")
private val KEY_SPAWN_SCREEN = stringPreferencesKey("spawn_screen")

data class AppSettings(
    val discoverable: Boolean = true,
    /** New installs favor predictable send time; existing explicit choices remain untouched. */
    val mediaQuality: String = "BALANCED",
    val notificationsEnabled: Boolean = true,
    val autoAcceptFriendRequests: Boolean = false,
    /** New installs keep the existing behavior; turning this off ignores new stranger requests. */
    val friendRequestsEnabled: Boolean = true,
    val languageCode: String = cz.kuclab.hertzchat.locale.LANGUAGE_SYSTEM,
    /** Google-free empty wake-up pings; enabled automatically, never message content. */
    val pushWakeEnabled: Boolean = true,
    /** Existing custom values remain honored, but no server setup UI is required or shown. */
    val ntfyServerUrl: String = cz.kuclab.hertzchat.p2p.NtfyPing.DEFAULT_SERVER,
    /** Cold-start screen. New installs open Gerin chat. */
    val spawnScreen: String = cz.kuclab.hertzchat.ui.navigation.SpawnScreen.DEFAULT,
)

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {

    private val pushTopicMutex = Mutex()

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            discoverable = prefs[KEY_DISCOVERABLE] ?: true,
            mediaQuality = prefs[KEY_MEDIA_QUALITY] ?: "BALANCED",
            notificationsEnabled = prefs[KEY_NOTIFICATIONS_ENABLED] ?: true,
            autoAcceptFriendRequests = prefs[KEY_AUTO_ACCEPT_REQUESTS] ?: false,
            friendRequestsEnabled = prefs[KEY_FRIEND_REQUESTS_ENABLED] ?: true,
            languageCode = prefs[KEY_LANGUAGE_CODE] ?: cz.kuclab.hertzchat.locale.LANGUAGE_SYSTEM,
            pushWakeEnabled = prefs[KEY_PUSH_WAKE_ENABLED] ?: true,
            ntfyServerUrl = prefs[KEY_NTFY_SERVER_URL] ?: cz.kuclab.hertzchat.p2p.NtfyPing.DEFAULT_SERVER,
            spawnScreen = cz.kuclab.hertzchat.ui.navigation.SpawnScreen.sanitize(prefs[KEY_SPAWN_SCREEN]),
        )
    }

    suspend fun setDiscoverable(value: Boolean) = context.settingsDataStore.edit { it[KEY_DISCOVERABLE] = value }
    suspend fun setMediaQuality(value: String) = context.settingsDataStore.edit { it[KEY_MEDIA_QUALITY] = value }
    suspend fun setNotificationsEnabled(value: Boolean) = context.settingsDataStore.edit { it[KEY_NOTIFICATIONS_ENABLED] = value }
    suspend fun setAutoAcceptFriendRequests(value: Boolean) = context.settingsDataStore.edit { it[KEY_AUTO_ACCEPT_REQUESTS] = value }
    suspend fun setFriendRequestsEnabled(value: Boolean) = context.settingsDataStore.edit { it[KEY_FRIEND_REQUESTS_ENABLED] = value }
    suspend fun setLanguageCode(value: String) = context.settingsDataStore.edit { it[KEY_LANGUAGE_CODE] = value }
    suspend fun setPushWakeEnabled(value: Boolean) = context.settingsDataStore.edit { it[KEY_PUSH_WAKE_ENABLED] = value }
    suspend fun setSpawnScreen(value: String) = context.settingsDataStore.edit {
        it[KEY_SPAWN_SCREEN] = cz.kuclab.hertzchat.ui.navigation.SpawnScreen.sanitize(value)
    }

    /** Random inbound ntfy topic, generated once and shared with contacts over P2P. */
    suspend fun pushTopic(): String = pushTopicMutex.withLock {
        context.settingsDataStore.data.map { it[KEY_PUSH_TOPIC] }.firstOrNull()?.let { return@withLock it }
        val fresh = cz.kuclab.hertzchat.p2p.NtfyPing.newTopic()
        context.settingsDataStore.edit { it[KEY_PUSH_TOPIC] = fresh }
        context.settingsDataStore.data.map { it[KEY_PUSH_TOPIC] }.firstOrNull() ?: fresh
    }

    suspend fun pushLastSeenId(): String? = context.settingsDataStore.data.map { it[KEY_PUSH_LAST_SEEN_ID] }.firstOrNull()
    suspend fun setPushLastSeenId(value: String) = context.settingsDataStore.edit { it[KEY_PUSH_LAST_SEEN_ID] = value }
}
