package com.avatarping.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.avatarping.core.model.AppLanguage
import com.avatarping.core.model.AppSettings
import com.avatarping.core.model.RoutingMode
import com.avatarping.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.avatarPingDataStore by preferencesDataStore(name = "avatarping_settings")

class SettingsDataStore(private val context: Context) : SettingsRepository {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val AUTO_CONNECT = booleanPreferencesKey("auto_connect")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val START_ON_BOOT = booleanPreferencesKey("start_on_boot")
        val PRIMARY_DNS = stringPreferencesKey("primary_dns")
        val SECONDARY_DNS = stringPreferencesKey("secondary_dns")
        val ENABLE_IPV6 = booleanPreferencesKey("enable_ipv6")
        val ENABLE_SNIFFING = booleanPreferencesKey("enable_sniffing")
        val ENABLE_FRAGMENTATION = booleanPreferencesKey("enable_fragmentation")
        val ROUTING_MODE = stringPreferencesKey("routing_mode")
        val SELECTED_APPS = stringSetPreferencesKey("selected_app_packages")
        val TEST_URL = stringPreferencesKey("connectivity_test_url")
        val SOCKS_PORT = intPreferencesKey("socks_port")
        val HTTP_PORT = intPreferencesKey("http_port")
        val MTU = intPreferencesKey("mtu")
        val KILL_SWITCH = booleanPreferencesKey("kill_switch_enabled")
        val SELECTED_SERVER_ID = stringPreferencesKey("selected_server_id")
    }

    override val settings: Flow<AppSettings> = context.avatarPingDataStore.data.map(::mapPrefs)

    override suspend fun getCurrentSettings(): AppSettings = settings.first()

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.avatarPingDataStore.edit { prefs ->
            val updated = transform(mapPrefs(prefs))
            prefs[Keys.LANGUAGE] = updated.language.name
            prefs[Keys.DARK_THEME] = updated.darkTheme
            prefs[Keys.AUTO_CONNECT] = updated.autoConnect
            prefs[Keys.AUTO_RECONNECT] = updated.autoReconnect
            prefs[Keys.START_ON_BOOT] = updated.startOnBoot
            prefs[Keys.PRIMARY_DNS] = updated.primaryDns
            prefs[Keys.SECONDARY_DNS] = updated.secondaryDns
            prefs[Keys.ENABLE_IPV6] = updated.enableIpv6
            prefs[Keys.ENABLE_SNIFFING] = updated.enableSniffing
            prefs[Keys.ENABLE_FRAGMENTATION] = updated.enableFragmentation
            prefs[Keys.ROUTING_MODE] = updated.routingMode.name
            prefs[Keys.SELECTED_APPS] = updated.selectedAppPackages
            prefs[Keys.TEST_URL] = updated.connectivityTestUrl
            prefs[Keys.SOCKS_PORT] = updated.socksPort
            prefs[Keys.HTTP_PORT] = updated.httpPort
            prefs[Keys.MTU] = updated.mtu
            prefs[Keys.KILL_SWITCH] = updated.killSwitchEnabled
            if (updated.selectedServerId != null) {
                prefs[Keys.SELECTED_SERVER_ID] = updated.selectedServerId!!
            } else {
                prefs.remove(Keys.SELECTED_SERVER_ID)
            }
        }
    }

    private fun mapPrefs(prefs: Preferences): AppSettings {
        val lang = prefs[Keys.LANGUAGE]?.let {
            runCatching { AppLanguage.valueOf(it) }.getOrNull()
        } ?: AppLanguage.PERSIAN
        val mode = prefs[Keys.ROUTING_MODE]?.let {
            runCatching { RoutingMode.valueOf(it) }.getOrNull()
        } ?: RoutingMode.GLOBAL
        return AppSettings(
            language = lang,
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            autoConnect = prefs[Keys.AUTO_CONNECT] ?: false,
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            startOnBoot = prefs[Keys.START_ON_BOOT] ?: false,
            primaryDns = prefs[Keys.PRIMARY_DNS] ?: "1.1.1.1",
            secondaryDns = prefs[Keys.SECONDARY_DNS] ?: "8.8.8.8",
            enableIpv6 = prefs[Keys.ENABLE_IPV6] ?: false,
            enableSniffing = prefs[Keys.ENABLE_SNIFFING] ?: true,
            enableFragmentation = prefs[Keys.ENABLE_FRAGMENTATION] ?: false,
            routingMode = mode,
            selectedAppPackages = prefs[Keys.SELECTED_APPS] ?: emptySet(),
            connectivityTestUrl = prefs[Keys.TEST_URL] ?: "https://www.gstatic.com/generate_204",
            socksPort = prefs[Keys.SOCKS_PORT] ?: 10808,
            httpPort = prefs[Keys.HTTP_PORT] ?: 10809,
            mtu = prefs[Keys.MTU] ?: 1500,
            killSwitchEnabled = prefs[Keys.KILL_SWITCH] ?: false,
            selectedServerId = prefs[Keys.SELECTED_SERVER_ID]
        )
    }
}
