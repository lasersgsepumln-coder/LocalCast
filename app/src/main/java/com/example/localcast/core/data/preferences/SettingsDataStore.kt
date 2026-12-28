package com.example.localcast.core.data.preferences

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.localcast.core.model.AccentPreset
import com.example.localcast.core.model.AppSettings
import com.example.localcast.core.model.DeviceAvatar
import com.example.localcast.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.localCastDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "localcast_settings"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val AVATAR = stringPreferencesKey("avatar")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val NOTIFICATIONS = booleanPreferencesKey("notifications_enabled")
        val DESTINATION_URI = stringPreferencesKey("destination_tree_uri")
        val DESTINATION_LABEL = stringPreferencesKey("destination_display_name")
        val DISCOVERABLE = booleanPreferencesKey("is_discoverable")
        val AUTO_DISCOVERY = booleanPreferencesKey("auto_discovery")
        val WIFI_DIRECT = booleanPreferencesKey("wifi_direct_enabled")
        val DEFAULT_EPHEMERAL = booleanPreferencesKey("default_ephemeral")
        val REQUIRE_CONSENT = booleanPreferencesKey("require_transfer_consent")
    }

    private fun defaultDeviceName(): String {
        val model = Build.MODEL?.trim().orEmpty()
        return if (model.isNotEmpty()) model else "Android LocalCast"
    }

    val settingsFlow: Flow<AppSettings> = context.localCastDataStore.data.map { prefs ->
        AppSettings(
            deviceId = prefs[Keys.DEVICE_ID].orEmpty(),
            deviceName = prefs[Keys.DEVICE_NAME]?.takeIf { it.isNotBlank() } ?: defaultDeviceName(),
            avatar = DeviceAvatar.fromId(prefs[Keys.AVATAR]),
            themeMode = ThemeMode.fromId(prefs[Keys.THEME_MODE]),
            accentPreset = AccentPreset.fromId(prefs[Keys.ACCENT_PRESET]),
            notificationsEnabled = prefs[Keys.NOTIFICATIONS] ?: true,
            destinationTreeUri = prefs[Keys.DESTINATION_URI],
            destinationDisplayName = prefs[Keys.DESTINATION_LABEL] ?: "Descargas/LocalCast (interna)",
            isDiscoverable = prefs[Keys.DISCOVERABLE] ?: true,
            autoDiscovery = prefs[Keys.AUTO_DISCOVERY] ?: true,
            wifiDirectEnabled = prefs[Keys.WIFI_DIRECT] ?: false,
            defaultEphemeral = prefs[Keys.DEFAULT_EPHEMERAL] ?: false,
            requireTransferConsent = prefs[Keys.REQUIRE_CONSENT] ?: true,
        )
    }

    suspend fun ensureDeviceId(): AppSettings {
        val current = settingsFlow.first()
        if (current.deviceId.isBlank()) {
            val newId = UUID.randomUUID().toString()
            context.localCastDataStore.edit { prefs ->
                prefs[Keys.DEVICE_ID] = newId
                if (prefs[Keys.DEVICE_NAME].isNullOrBlank()) {
                    prefs[Keys.DEVICE_NAME] = defaultDeviceName()
                }
            }
            return current.copy(deviceId = newId, deviceName = current.deviceName.ifBlank { defaultDeviceName() })
        }
        return current
    }

    suspend fun updateDeviceName(name: String) {
        val clean = name.trim().take(36)
        if (clean.isEmpty()) return
        context.localCastDataStore.edit { it[Keys.DEVICE_NAME] = clean }
    }

    suspend fun updateAvatar(avatar: DeviceAvatar) {
        context.localCastDataStore.edit { it[Keys.AVATAR] = avatar.id }
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.localCastDataStore.edit { it[Keys.THEME_MODE] = mode.id }
    }

    suspend fun updateAccentPreset(preset: AccentPreset) {
        context.localCastDataStore.edit { it[Keys.ACCENT_PRESET] = preset.id }
    }

    suspend fun updateNotificationsEnabled(enabled: Boolean) {
        context.localCastDataStore.edit { it[Keys.NOTIFICATIONS] = enabled }
    }

    suspend fun updateDestinationFolder(treeUri: String?, displayName: String) {
        context.localCastDataStore.edit {
            if (treeUri == null) {
                it.remove(Keys.DESTINATION_URI)
            } else {
                it[Keys.DESTINATION_URI] = treeUri
            }
            it[Keys.DESTINATION_LABEL] = displayName
        }
    }

    suspend fun updateDiscoverable(enabled: Boolean) {
        context.localCastDataStore.edit { it[Keys.DISCOVERABLE] = enabled }
    }

    suspend fun updateAutoDiscovery(enabled: Boolean) {
        context.localCastDataStore.edit { it[Keys.AUTO_DISCOVERY] = enabled }
    }

    suspend fun updateWifiDirectEnabled(enabled: Boolean) {
        context.localCastDataStore.edit { it[Keys.WIFI_DIRECT] = enabled }
    }

    suspend fun updateDefaultEphemeral(enabled: Boolean) {
        context.localCastDataStore.edit { it[Keys.DEFAULT_EPHEMERAL] = enabled }
    }

    suspend fun updateRequireTransferConsent(enabled: Boolean) {
        context.localCastDataStore.edit { it[Keys.REQUIRE_CONSENT] = enabled }
    }
}
