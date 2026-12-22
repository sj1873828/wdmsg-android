package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.AppConfig
import com.example.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("wdmsg_prefs", Context.MODE_PRIVATE)

    private val _configFlow = MutableStateFlow(loadConfig())
    val configFlow: StateFlow<AppConfig> = _configFlow.asStateFlow()

    private val _currentUserFlow = MutableStateFlow(loadUser())
    val currentUserFlow: StateFlow<User?> = _currentUserFlow.asStateFlow()

    private val _isDarkThemeFlow = MutableStateFlow(prefs.getBoolean(KEY_THEME_DARK, true))
    val isDarkThemeFlow: StateFlow<Boolean> = _isDarkThemeFlow.asStateFlow()

    fun loadConfig(): AppConfig {
        return AppConfig(
            webDavBaseUrl = prefs.getString(KEY_WEBDAV_URL, "http://192.168.1.116/dav/wdmsg/")
                ?: "http://192.168.1.116/dav/wdmsg/",
            webDavUsername = prefs.getString(KEY_WEBDAV_USER, "") ?: "",
            webDavPassword = prefs.getString(KEY_WEBDAV_PASS, "") ?: "",
            proxyUrl = prefs.getString(KEY_PROXY_URL, "http://192.168.1.116:94/get?url=")
                ?: "http://192.168.1.116:94/get?url=",
            rawProxyUrl = prefs.getString(KEY_RAW_PROXY_URL, "http://192.168.1.116:94/raw?url=")
                ?: "http://192.168.1.116:94/raw?url=",
            mqttBrokerUrl = prefs.getString(KEY_MQTT_URL, "ws://192.168.1.116:9001")
                ?: "ws://192.168.1.116:9001",
            mqttUsername = prefs.getString(KEY_MQTT_USER, "") ?: "",
            mqttPassword = prefs.getString(KEY_MQTT_PASS, "") ?: "",
            mqttTopic = prefs.getString(KEY_MQTT_TOPIC, "publico/chat_privado/wdmsg")
                ?: "publico/chat_privado/wdmsg",
            mqttRemoteEnabled = prefs.getBoolean(KEY_MQTT_REMOTE_ENABLED, false),
            mqttRemoteBrokerUrl = prefs.getString(KEY_MQTT_REMOTE_URL, "wss://192.168.1.116:9002")
                ?: "wss://192.168.1.116:9002",
            mqttRemoteUsername = prefs.getString(KEY_MQTT_REMOTE_USER, "") ?: "",
            mqttRemotePassword = prefs.getString(KEY_MQTT_REMOTE_PASS, "") ?: "",
            mqttRemoteUseAuth = prefs.getBoolean(KEY_MQTT_REMOTE_USE_AUTH, false),
            ytSource = prefs.getString(KEY_YT_SOURCE, "invidious") ?: "invidious",
            invidiousInstance = prefs.getString(KEY_INVIDIOUS_INSTANCE, "https://inv.nadeko.net")
                ?: "https://inv.nadeko.net",
            ntfyEnabled = prefs.getBoolean(KEY_NTFY_ENABLED, false),
            ntfyUrl = prefs.getString(KEY_NTFY_URL, "https://ntfy.sh") ?: "https://ntfy.sh",
            ntfyTopic = prefs.getString(KEY_NTFY_TOPIC, "wdmsg_alerts") ?: "wdmsg_alerts",
            ntfyUsername = prefs.getString(KEY_NTFY_USER, "") ?: "",
            ntfyPassword = prefs.getString(KEY_NTFY_PASS, "") ?: ""
        )
    }

    fun saveConfig(config: AppConfig) {
        prefs.edit()
            .putString(KEY_WEBDAV_URL, config.webDavBaseUrl)
            .putString(KEY_WEBDAV_USER, config.webDavUsername)
            .putString(KEY_WEBDAV_PASS, config.webDavPassword)
            .putString(KEY_PROXY_URL, config.proxyUrl)
            .putString(KEY_RAW_PROXY_URL, config.rawProxyUrl)
            .putString(KEY_MQTT_URL, config.mqttBrokerUrl)
            .putString(KEY_MQTT_USER, config.mqttUsername)
            .putString(KEY_MQTT_PASS, config.mqttPassword)
            .putString(KEY_MQTT_TOPIC, config.mqttTopic)
            .putBoolean(KEY_MQTT_REMOTE_ENABLED, config.mqttRemoteEnabled)
            .putString(KEY_MQTT_REMOTE_URL, config.mqttRemoteBrokerUrl)
            .putString(KEY_MQTT_REMOTE_USER, config.mqttRemoteUsername)
            .putString(KEY_MQTT_REMOTE_PASS, config.mqttRemotePassword)
            .putBoolean(KEY_MQTT_REMOTE_USE_AUTH, config.mqttRemoteUseAuth)
            .putString(KEY_YT_SOURCE, config.ytSource)
            .putString(KEY_INVIDIOUS_INSTANCE, config.invidiousInstance)
            .putBoolean(KEY_NTFY_ENABLED, config.ntfyEnabled)
            .putString(KEY_NTFY_URL, config.ntfyUrl)
            .putString(KEY_NTFY_TOPIC, config.ntfyTopic)
            .putString(KEY_NTFY_USER, config.ntfyUsername)
            .putString(KEY_NTFY_PASS, config.ntfyPassword)
            .apply()
        _configFlow.value = config
    }

    fun resetConfigToDefaults() {
        val defaultConfig = AppConfig()
        saveConfig(defaultConfig)
    }

    fun loadUser(): User? {
        val userJson = prefs.getString(KEY_USER_JSON, null) ?: return null
        return try {
            val obj = JSONObject(userJson)
            User(
                username = obj.optString("username", ""),
                password = obj.optString("password", ""),
                profileImage = obj.optString("profileImage", ""),
                createdAt = obj.optString("createdAt", ""),
                lastSeen = obj.optString("lastSeen", "")
            )
        } catch (_: Exception) {
            null
        }
    }

    fun saveUser(user: User?) {
        if (user == null) {
            prefs.edit().remove(KEY_USER_JSON).apply()
        } else {
            val obj = JSONObject().apply {
                put("username", user.username)
                put("password", user.password)
                put("profileImage", user.profileImage ?: "")
                put("createdAt", user.createdAt ?: "")
                put("lastSeen", user.lastSeen ?: "")
            }
            prefs.edit().putString(KEY_USER_JSON, obj.toString()).apply()
        }
        _currentUserFlow.value = user
    }

    fun setDarkTheme(isDark: Boolean) {
        prefs.edit().putBoolean(KEY_THEME_DARK, isDark).apply()
        _isDarkThemeFlow.value = isDark
    }

    private val avatarCache = mutableMapOf<String, String>()

    fun getAvatarUrl(username: String): String? {
        val cached = avatarCache[username]
        if (!cached.isNullOrEmpty()) return cached
        val stored = prefs.getString("avatar_$username", null)
        if (!stored.isNullOrEmpty()) {
            avatarCache[username] = stored
            return stored
        }
        return null
    }

    fun saveAvatarUrl(username: String, avatarUrl: String) {
        if (username.isBlank()) return
        avatarCache[username] = avatarUrl
        prefs.edit().putString("avatar_$username", avatarUrl).apply()
    }

    fun saveAvatarUrls(users: List<User>) {
        val editor = prefs.edit()
        users.forEach { user ->
            val img = user.profileImage
            if (!img.isNullOrEmpty()) {
                avatarCache[user.username] = img
                editor.putString("avatar_${user.username}", img)
            }
        }
        editor.apply()
    }

    companion object {
        private const val KEY_WEBDAV_URL = "cfg_webdav_url"
        private const val KEY_WEBDAV_USER = "cfg_webdav_user"
        private const val KEY_WEBDAV_PASS = "cfg_webdav_pass"
        private const val KEY_PROXY_URL = "cfg_proxy_url"
        private const val KEY_RAW_PROXY_URL = "cfg_raw_proxy_url"
        private const val KEY_MQTT_URL = "cfg_mqtt_url"
        private const val KEY_MQTT_USER = "cfg_mqtt_user"
        private const val KEY_MQTT_PASS = "cfg_mqtt_pass"
        private const val KEY_MQTT_TOPIC = "cfg_mqtt_topic"
        private const val KEY_MQTT_REMOTE_ENABLED = "cfg_mqtt_remote_enabled"
        private const val KEY_MQTT_REMOTE_URL = "cfg_mqtt_remote_url"
        private const val KEY_MQTT_REMOTE_USER = "cfg_mqtt_remote_user"
        private const val KEY_MQTT_REMOTE_PASS = "cfg_mqtt_remote_pass"
        private const val KEY_MQTT_REMOTE_USE_AUTH = "cfg_mqtt_remote_use_auth"
        private const val KEY_YT_SOURCE = "cfg_yt_source"
        private const val KEY_INVIDIOUS_INSTANCE = "cfg_invidious_instance"
        private const val KEY_NTFY_ENABLED = "cfg_ntfy_enabled"
        private const val KEY_NTFY_URL = "cfg_ntfy_url"
        private const val KEY_NTFY_TOPIC = "cfg_ntfy_topic"
        private const val KEY_NTFY_USER = "cfg_ntfy_user"
        private const val KEY_NTFY_PASS = "cfg_ntfy_pass"
        private const val KEY_USER_JSON = "auth_user_json"
        private const val KEY_THEME_DARK = "app_theme_dark"

        @Volatile
        private var INSTANCE: SettingsRepository? = null

        fun getInstance(context: Context): SettingsRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SettingsRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
