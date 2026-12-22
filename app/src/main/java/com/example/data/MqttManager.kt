package com.example.data

import android.util.Log
import com.example.model.ActiveMqttServer
import com.example.model.AppConfig
import com.example.model.MqttRedundancyStatus
import com.example.model.PresenceInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.eclipse.paho.client.mqttv3.IMqttActionListener
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.IMqttToken
import org.eclipse.paho.client.mqttv3.MqttAsyncClient
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

data class MqttIncomingEvent(
    val topic: String,
    val payload: String
)

data class TypingEvent(
    val username: String,
    val target: String,
    val isTyping: Boolean,
    val action: String = "typing",
    val timestamp: Long = System.currentTimeMillis()
)

class MqttManager(
    private val settingsRepository: SettingsRepository
) {
    private val scope = CoroutineScope(Dispatchers.IO + Job())

    private var localClient: MqttAsyncClient? = null
    private var remoteClient: MqttAsyncClient? = null

    private var heartbeatJob: Job? = null
    private var localProbeJob: Job? = null
    private val pendingMessages = ConcurrentLinkedQueue<Pair<String, String>>()
    private val typingExpiryJobs = ConcurrentHashMap<String, Job>()

    private val _redundancyStatusFlow = MutableStateFlow(MqttRedundancyStatus())
    val redundancyStatusFlow: StateFlow<MqttRedundancyStatus> = _redundancyStatusFlow.asStateFlow()

    private val _isConnectedFlow = MutableStateFlow(false)
    val isConnectedFlow: StateFlow<Boolean> = _isConnectedFlow.asStateFlow()

    private val _eventsFlow = MutableSharedFlow<MqttIncomingEvent>(extraBufferCapacity = 64)
    val eventsFlow: SharedFlow<MqttIncomingEvent> = _eventsFlow.asSharedFlow()

    private val _presenceMapFlow = MutableStateFlow<Map<String, PresenceInfo>>(emptyMap())
    val presenceMapFlow: StateFlow<Map<String, PresenceInfo>> = _presenceMapFlow.asStateFlow()

    private val _typingMapFlow = MutableStateFlow<Map<String, TypingEvent>>(emptyMap())
    val typingMapFlow: StateFlow<Map<String, TypingEvent>> = _typingMapFlow.asStateFlow()

    private var activeUsername: String? = null
    var onHeartbeatListener: ((String) -> Unit)? = null

    fun connect(username: String, forceReconnect: Boolean = false) {
        if (!forceReconnect && activeUsername == username && (_isConnectedFlow.value && getActiveClient()?.isConnected == true)) {
            return
        }
        activeUsername = username
        disconnect()

        // Reset stale online flags from any prior session; active MQTT peers will reply to queryPresence
        val cleared = _presenceMapFlow.value.mapValues { (_, info) ->
            info.copy(isOnline = false, status = "offline")
        }
        _presenceMapFlow.value = cleared

        val config = settingsRepository.configFlow.value
        updateStatus(config)

        // Always prioritize Local connection first
        connectLocal(config, username)
    }

    private fun updateStatus(config: AppConfig) {
        val isLocalUp = localClient?.isConnected == true
        val isRemoteUp = remoteClient?.isConnected == true

        val active = when {
            isLocalUp -> ActiveMqttServer.LOCAL
            isRemoteUp -> ActiveMqttServer.REMOTE
            else -> ActiveMqttServer.NONE
        }

        val statusMsg = when (active) {
            ActiveMqttServer.LOCAL -> "Conectado a Red Local (Prioritario)"
            ActiveMqttServer.REMOTE -> "Conectado a Servidor Remoto Seguro (Cifrado)"
            ActiveMqttServer.NONE -> if (config.mqttRemoteEnabled) "Intentando reconectar..." else "Desconectado"
        }

        _isConnectedFlow.value = active != ActiveMqttServer.NONE
        _redundancyStatusFlow.value = MqttRedundancyStatus(
            localOnline = isLocalUp,
            remoteOnline = isRemoteUp,
            activeServer = active,
            localBrokerUrl = config.mqttBrokerUrl,
            remoteBrokerUrl = config.mqttRemoteBrokerUrl,
            remoteEnabled = config.mqttRemoteEnabled,
            statusMessage = statusMsg
        )
    }

    private fun connectLocal(config: AppConfig, username: String) {
        val brokerUri = config.mqttBrokerUrl.trim()
        if (brokerUri.isBlank()) {
            maybeFallbackToRemote(config, username)
            return
        }

        val clientId = "wdm_loc_${username}_${UUID.randomUUID().toString().take(5)}"
        try {
            val client = MqttAsyncClient(brokerUri, clientId, MemoryPersistence())
            localClient = client

            val options = buildConnectOptions(
                config = config,
                username = config.mqttUsername,
                password = config.mqttPassword,
                lwtUsername = username,
                timeoutSec = 6
            )

            client.setCallback(object : MqttCallbackExtended {
                override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                    Log.d("MqttManager", "Local MQTT connected: $serverURI")
                    localProbeJob?.cancel()
                    localProbeJob = null

                    // If remote was active, we gracefully disconnect remote to avoid duplicate bandwidth
                    disconnectRemote()

                    updateStatus(config)
                    subscribeToTopics(client, config, username)
                    publishPresence(username, true)
                    queryPresence(username)
                    startHeartbeat(username)
                    flushPendingMessages()
                }

                override fun connectionLost(cause: Throwable?) {
                    Log.w("MqttManager", "Local MQTT connection lost", cause)
                    updateStatus(config)
                    // Seamless failover to remote if enabled
                    maybeFallbackToRemote(config, username)
                }

                override fun messageArrived(topic: String?, message: MqttMessage?) {
                    if (topic == null || message == null) return
                    val payload = String(message.payload)
                    handleIncomingMessage(topic, payload, message.isRetained)
                }

                override fun deliveryComplete(token: IMqttDeliveryToken?) {}
            })

            client.connect(options, null, object : IMqttActionListener {
                override fun onSuccess(asyncActionToken: IMqttToken?) {
                    Log.d("MqttManager", "Local MQTT connect success")
                    updateStatus(config)
                }

                override fun onFailure(asyncActionToken: IMqttToken?, exception: Throwable?) {
                    Log.w("MqttManager", "Local MQTT connect failed: ${exception?.message}")
                    updateStatus(config)
                    maybeFallbackToRemote(config, username)
                }
            })
        } catch (e: Exception) {
            Log.e("MqttManager", "Error initializing local MQTT client", e)
            updateStatus(config)
            maybeFallbackToRemote(config, username)
        }
    }

    private fun maybeFallbackToRemote(config: AppConfig, username: String) {
        if (!config.mqttRemoteEnabled || config.mqttRemoteBrokerUrl.isBlank()) {
            // No remote configured, keep retrying local in background
            startLocalProbe(config, username)
            return
        }

        if (remoteClient?.isConnected == true) {
            updateStatus(config)
            startLocalProbe(config, username)
            return
        }

        connectRemote(config, username)
    }

    private fun connectRemote(config: AppConfig, username: String) {
        val brokerUri = config.mqttRemoteBrokerUrl.trim()
        val clientId = "wdm_rem_${username}_${UUID.randomUUID().toString().take(5)}"

        try {
            val client = MqttAsyncClient(brokerUri, clientId, MemoryPersistence())
            remoteClient = client

            val authUser = if (config.mqttRemoteUseAuth) config.mqttRemoteUsername else ""
            val authPass = if (config.mqttRemoteUseAuth) config.mqttRemotePassword else ""

            val options = buildConnectOptions(
                config = config,
                username = authUser,
                password = authPass,
                lwtUsername = username,
                timeoutSec = 10
            )

            client.setCallback(object : MqttCallbackExtended {
                override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                    Log.d("MqttManager", "Remote MQTT connected: $serverURI")
                    updateStatus(config)
                    subscribeToTopics(client, config, username)
                    publishPresence(username, true)
                    queryPresence(username)
                    startHeartbeat(username)
                    flushPendingMessages()

                    // Start probing local to switch back when user returns to local network/VPN
                    startLocalProbe(config, username)
                }

                override fun connectionLost(cause: Throwable?) {
                    Log.w("MqttManager", "Remote MQTT connection lost", cause)
                    updateStatus(config)
                    startLocalProbe(config, username)
                }

                override fun messageArrived(topic: String?, message: MqttMessage?) {
                    if (topic == null || message == null) return
                    val payload = String(message.payload)
                    handleIncomingMessage(topic, payload, message.isRetained)
                }

                override fun deliveryComplete(token: IMqttDeliveryToken?) {}
            })

            client.connect(options, null, object : IMqttActionListener {
                override fun onSuccess(asyncActionToken: IMqttToken?) {
                    Log.d("MqttManager", "Remote MQTT connect success")
                    updateStatus(config)
                    startLocalProbe(config, username)
                }

                override fun onFailure(asyncActionToken: IMqttToken?, exception: Throwable?) {
                    Log.w("MqttManager", "Remote MQTT connect failed: ${exception?.message}")
                    updateStatus(config)
                    startLocalProbe(config, username)
                }
            })
        } catch (e: Exception) {
            Log.e("MqttManager", "Error initializing remote MQTT client", e)
            updateStatus(config)
            startLocalProbe(config, username)
        }
    }

    private fun startLocalProbe(config: AppConfig, username: String) {
        if (localProbeJob?.isActive == true) return
        localProbeJob = scope.launch {
            while (isActive) {
                delay(12000)
                if (localClient?.isConnected == true) {
                    updateStatus(config)
                    break
                }
                // Try to reconnect local
                try {
                    disconnectLocal()
                    val brokerUri = config.mqttBrokerUrl.trim()
                    if (brokerUri.isNotBlank()) {
                        val clientId = "wdm_loc_${username}_${UUID.randomUUID().toString().take(5)}"
                        val client = MqttAsyncClient(brokerUri, clientId, MemoryPersistence())
                        localClient = client

                        val options = buildConnectOptions(
                            config = config,
                            username = config.mqttUsername,
                            password = config.mqttPassword,
                            lwtUsername = username,
                            timeoutSec = 5
                        )

                        client.setCallback(object : MqttCallbackExtended {
                            override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                                Log.d("MqttManager", "Local MQTT reconnected via probe: $serverURI")
                                localProbeJob?.cancel()
                                localProbeJob = null
                                disconnectRemote()
                                updateStatus(config)
                                subscribeToTopics(client, config, username)
                                publishPresence(username, true)
                                queryPresence(username)
                                startHeartbeat(username)
                                flushPendingMessages()
                            }

                            override fun connectionLost(cause: Throwable?) {
                                updateStatus(config)
                                maybeFallbackToRemote(config, username)
                            }

                            override fun messageArrived(topic: String?, message: MqttMessage?) {
                                if (topic == null || message == null) return
                                val payload = String(message.payload)
                                handleIncomingMessage(topic, payload, message.isRetained)
                            }

                            override fun deliveryComplete(token: IMqttDeliveryToken?) {}
                        })

                        client.connect(options, null, object : IMqttActionListener {
                            override fun onSuccess(asyncActionToken: IMqttToken?) {
                                updateStatus(config)
                            }

                            override fun onFailure(asyncActionToken: IMqttToken?, exception: Throwable?) {
                                updateStatus(config)
                            }
                        })
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private fun primaryPresenceTopic(config: AppConfig, username: String): String {
        val prefix = config.mqttTopic.trim().trimEnd('/')
        return if (prefix.isNotEmpty() && prefix != "presence") {
            "$prefix/presence/$username"
        } else {
            "presence/$username"
        }
    }

    private fun buildConnectOptions(
        config: AppConfig,
        username: String,
        password: String,
        lwtUsername: String,
        timeoutSec: Int
    ): MqttConnectOptions {
        return MqttConnectOptions().apply {
            isCleanSession = true
            connectionTimeout = timeoutSec
            keepAliveInterval = 45
            isAutomaticReconnect = true

            if (username.isNotBlank()) {
                userName = username.trim()
            }
            if (password.isNotEmpty()) {
                this.password = password.toCharArray()
            }

            val lwtTopic = primaryPresenceTopic(config, lwtUsername)
            val lwtPayload = JSONObject().apply {
                put("username", lwtUsername)
                put("user", lwtUsername)
                put("status", "offline")
                put("online", false)
                put("isOnline", false)
                put("s", 0)
                put("last_seen", System.currentTimeMillis())
            }.toString().toByteArray()
            setWill(lwtTopic, lwtPayload, 0, true)
        }
    }

    fun getActiveClient(): MqttAsyncClient? {
        return if (localClient?.isConnected == true) {
            localClient
        } else if (remoteClient?.isConnected == true) {
            remoteClient
        } else {
            null
        }
    }

    private fun subscribeToTopics(targetClient: MqttAsyncClient, config: AppConfig, currentUsername: String) {
        val prefix = config.mqttTopic.trim().trimEnd('/')
        val topicList = mutableListOf(
            "presence/#",
            "typing/#",
            "status/#",
            "+/presence/#",
            "+/typing/#"
        )
        if (prefix.isNotEmpty()) {
            topicList.add("$prefix/#")
            topicList.add("$prefix/presence/#")
            topicList.add("$prefix/typing/#")
            topicList.add("$prefix/status/#")
        }
        val distinctTopics = topicList.distinct().toTypedArray()
        val qos = IntArray(distinctTopics.size) { 0 }
        try {
            targetClient.subscribe(distinctTopics, qos)
        } catch (e: Exception) {
            Log.e("MqttManager", "Subscribe error", e)
        }
    }

    private fun startHeartbeat(username: String) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            var tickCount = 0
            while (isActive) {
                delay(30000)
                tickCount++
                if (getActiveClient()?.isConnected == true) {
                    publishPresence(username, true)
                    if (tickCount % 2 == 0) {
                        queryPresence(username)
                    }
                }
            }
        }
    }

    private fun buildPresencePayload(username: String, isOnline: Boolean, now: Long): String {
        val isoUtc = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date(now))

        return JSONObject().apply {
            put("username", username)
            put("user", username)
            put("status", if (isOnline) "online" else "offline")
            put("online", isOnline)
            put("isOnline", isOnline)
            put("s", if (isOnline) 1 else 0)
            put("last_seen", now)
            put("lastSeen", isoUtc)
            put("timestamp", now)
            put("platform", "android")
        }.toString()
    }

    fun publishPresence(username: String, isOnline: Boolean) {
        val now = System.currentTimeMillis()
        val payload = buildPresencePayload(username, isOnline, now)
        val config = settingsRepository.configFlow.value
        val primaryTopic = primaryPresenceTopic(config, username)

        // Retain ONLY on the topic protected by LWT so disconnects automatically clear it
        publish(primaryTopic, payload, qos = 0, retained = true)

        val fallbackTopic = "presence/$username"
        if (primaryTopic != fallbackTopic) {
            publish(fallbackTopic, payload, qos = 0, retained = false)
        }

        val currentMap = _presenceMapFlow.value.toMutableMap()
        currentMap[username] = PresenceInfo(
            username = username,
            isOnline = isOnline,
            status = if (isOnline) "online" else "offline",
            lastSeen = now
        )
        _presenceMapFlow.value = currentMap
    }

    fun queryPresence(username: String) {
        publish("presence/query", username, qos = 0, retained = false)
        val prefix = settingsRepository.configFlow.value.mqttTopic.trim().trimEnd('/')
        if (prefix.isNotEmpty() && prefix != "presence") {
            publish("$prefix/presence/query", username, qos = 0, retained = false)
        }
    }

    fun publishTyping(username: String, target: String, isTyping: Boolean, action: String = "typing") {
        val payload = JSONObject().apply {
            put("username", username)
            put("user", username)
            put("target", target)
            put("typing", if (isTyping) 1 else 0)
            put("isTyping", isTyping)
            put("action", if (isTyping) action else "idle")
            put("status", if (isTyping) action else "idle")
        }.toString()

        publish("typing/$username", payload, qos = 0, retained = false)
        val prefix = settingsRepository.configFlow.value.mqttTopic.trim().trimEnd('/')
        if (prefix.isNotEmpty() && prefix != "typing") {
            publish("$prefix/typing/$username", payload, qos = 0, retained = false)
        }
    }

    fun buildTopic(sub: String): String {
        val prefix = settingsRepository.configFlow.value.mqttTopic.trim().trim('/')
        val cleanSub = sub.trim().trim('/')
        return if (prefix.isEmpty()) cleanSub else "$prefix/$cleanSub"
    }

    fun publishChatMessage(target: String, messageJson: String) {
        val topic = buildTopic(target)
        publishReliable(topic, messageJson, qos = 1, retained = false)
    }

    suspend fun publishChatMessageSync(target: String, messageJson: String) {
        val topic = buildTopic(target)
        val active = getActiveClient()
        if (active?.isConnected != true) {
            activeUsername?.let { u -> connect(u) }
            var attempts = 0
            while (getActiveClient()?.isConnected != true && attempts < 13) {
                delay(200)
                attempts++
            }
        }
        val client = getActiveClient()
        if (client?.isConnected == true) {
            try {
                val msg = MqttMessage(messageJson.toByteArray()).apply {
                    qos = 1
                    isRetained = false
                }
                client.publish(topic, msg).waitForCompletion(1500)
            } catch (e: Exception) {
                Log.w("MqttManager", "Sync publish failed, queueing for $topic: ${e.message}")
                pendingMessages.offer(Pair(topic, messageJson))
            }
        } else {
            pendingMessages.offer(Pair(topic, messageJson))
        }
    }

    fun publishEdit(target: String, id: String, newText: String) {
        val topic = buildTopic("$target/edit")
        val payload = JSONObject().apply {
            put("id", id)
            put("newText", newText)
        }.toString()
        publishReliable(topic, payload, qos = 1, retained = false)
    }

    fun publishDelete(target: String, id: String) {
        val topic = buildTopic("$target/delete")
        val payload = JSONObject().apply {
            put("id", id)
        }.toString()
        publishReliable(topic, payload, qos = 1, retained = false)
    }

    fun publishSeen(target: String, postId: String, username: String) {
        val topic = buildTopic("$target/seen")
        val payload = JSONObject().apply {
            put("postId", postId)
            put("username", username)
        }.toString()
        publish(topic, payload, qos = 0, retained = false)
    }

    fun publishListened(target: String, postId: String, username: String) {
        val topic = buildTopic("$target/listened")
        val payload = JSONObject().apply {
            put("postId", postId)
            put("username", username)
        }.toString()
        publish(topic, payload, qos = 0, retained = false)
    }

    private fun publishReliable(topic: String, payload: String, qos: Int = 1, retained: Boolean = false) {
        scope.launch {
            val active = getActiveClient()
            if (active?.isConnected != true) {
                activeUsername?.let { u ->
                    connect(u)
                }
                var attempts = 0
                while (getActiveClient()?.isConnected != true && attempts < 15) {
                    delay(200)
                    attempts++
                }
            }

            val client = getActiveClient()
            if (client?.isConnected == true) {
                publish(topic, payload, qos = qos, retained = retained)
            } else {
                Log.w("MqttManager", "Not connected, queueing message for topic $topic")
                pendingMessages.offer(Pair(topic, payload))
            }
        }
    }

    private fun publish(topic: String, payload: String, qos: Int = 0, retained: Boolean = false) {
        try {
            val client = getActiveClient()
            if (client?.isConnected == true) {
                val msg = MqttMessage(payload.toByteArray()).apply {
                    this.qos = qos
                    isRetained = retained
                }
                client.publish(topic, msg)
            }
        } catch (e: Exception) {
            Log.e("MqttManager", "Error publishing to $topic", e)
        }
    }

    private fun flushPendingMessages() {
        while (!pendingMessages.isEmpty()) {
            val pending = pendingMessages.poll() ?: break
            publish(pending.first, pending.second, qos = 1, retained = false)
        }
    }

    private fun handleIncomingMessage(topic: String, payload: String, isRetained: Boolean) {
        scope.launch {
            if (!isRetained) {
                _eventsFlow.emit(MqttIncomingEvent(topic, payload))
            }

            val currentU = activeUsername ?: ""

            if (topic == "presence/query" || topic.endsWith("/presence/query")) {
                if (!isRetained) {
                    val requester = payload.trim()
                    if (requester.isNotEmpty() && requester != currentU) {
                        publishPresence(currentU, true)
                    }
                }
                return@launch
            }

            val isPresenceTopic = topic.contains("/presence/") || topic.startsWith("presence/") ||
                    topic.contains("/status/") || topic.startsWith("status/")

            if (isPresenceTopic) {
                val userFromTopic = when {
                    topic.contains("/presence/") -> topic.substringAfterLast("/presence/")
                    topic.startsWith("presence/") -> topic.removePrefix("presence/")
                    topic.contains("/status/") -> topic.substringAfterLast("/status/")
                    topic.startsWith("status/") -> topic.removePrefix("status/")
                    else -> ""
                }
                if (userFromTopic == "query") return@launch

                val now = System.currentTimeMillis()
                var isOnline = false
                var parsedLastSeen = 0L
                var status = "offline"
                var targetUser = userFromTopic

                try {
                    val j = JSONObject(payload)
                    if (j.has("username") && j.optString("username").isNotEmpty()) {
                        targetUser = j.optString("username")
                    } else if (j.has("user") && j.optString("user").isNotEmpty()) {
                        targetUser = j.optString("user")
                    }

                    status = j.optString("status", "")
                    val isOnlineFlag = j.optBoolean("online", false) || j.optBoolean("isOnline", false)
                    val sInt = j.optInt("s", -1)

                    if (isOnlineFlag || status.equals("online", ignoreCase = true) || sInt == 1 || status == "1") {
                        isOnline = true
                        status = "online"
                    } else {
                        isOnline = false
                        status = "offline"
                    }

                    parsedLastSeen = parsePresenceTimestamp(j)
                } catch (_: Exception) {
                    val raw = payload.trim().lowercase()
                    isOnline = raw == "online" || raw == "1" || raw == "true"
                    status = if (isOnline) "online" else "offline"
                }

                if (targetUser.isNotEmpty()) {
                    // Reject stale retained "online" ghost messages from brokers where LWT didn't clear
                    if (isRetained && isOnline) {
                        val ageMs = if (parsedLastSeen > 0L) now - parsedLastSeen else Long.MAX_VALUE
                        if (parsedLastSeen <= 0L || ageMs > 90_000L || ageMs < -60_000L) {
                            isOnline = false
                            status = "offline"
                        }
                    }

                    val effectiveLastSeen = if (!isRetained) {
                        now
                    } else {
                        parsedLastSeen
                    }

                    val current = _presenceMapFlow.value.toMutableMap()
                    val existing = current[targetUser]
                    // Do not let an older retained message on a secondary topic overwrite a verified live online peer
                    if (isRetained && !isOnline && existing != null && existing.isOnline && (now - existing.lastSeen) < 90_000L) {
                        return@launch
                    }
                    // Keep the newest known lastSeen when going offline if retained payload lacked one
                    val finalLastSeen = if (effectiveLastSeen > 0L) effectiveLastSeen else (existing?.lastSeen ?: 0L)
                    current[targetUser] = PresenceInfo(targetUser, isOnline, status, finalLastSeen)
                    _presenceMapFlow.value = current
                }
                return@launch
            }

            val isTypingTopic = topic.contains("/typing/") || topic.startsWith("typing/")
            if (isTypingTopic) {
                if (isRetained) return@launch
                val userFromTopic = when {
                    topic.contains("/typing/") -> topic.substringAfterLast("/typing/")
                    topic.startsWith("typing/") -> topic.removePrefix("typing/")
                    else -> ""
                }
                var typingUser = userFromTopic
                try {
                    val j = JSONObject(payload)
                    if (j.has("username") && j.optString("username").isNotEmpty()) {
                        typingUser = j.optString("username")
                    } else if (j.has("user") && j.optString("user").isNotEmpty()) {
                        typingUser = j.optString("user")
                    }
                    val target = j.optString("target", "")
                    val action = j.optString("action", j.optString("status", "typing"))
                    val isTyping = (j.optInt("typing", 0) == 1 || j.optBoolean("typing", false) || j.optBoolean("isTyping", false) ||
                            (action.isNotEmpty() && action != "idle" && action != "0" && action != "offline")) && action != "idle"

                    if (typingUser.isNotEmpty() && typingUser != currentU) {
                        val now = System.currentTimeMillis()
                        val typingMap = _typingMapFlow.value.toMutableMap()
                        if (isTyping) {
                            val event = TypingEvent(typingUser, target, true, action, now)
                            typingMap[typingUser] = event
                            _typingMapFlow.value = typingMap

                            typingExpiryJobs[typingUser]?.cancel()
                            typingExpiryJobs[typingUser] = scope.launch {
                                delay(4000)
                                val current = _typingMapFlow.value.toMutableMap()
                                val existing = current[typingUser]
                                if (existing != null && System.currentTimeMillis() - existing.timestamp >= 3800) {
                                    current.remove(typingUser)
                                    _typingMapFlow.value = current
                                }
                            }
                        } else {
                            typingExpiryJobs.remove(typingUser)?.cancel()
                            typingMap.remove(typingUser)
                            _typingMapFlow.value = typingMap
                        }

                        // Active typing proves the peer is currently connected over MQTT
                        val currentPresence = _presenceMapFlow.value.toMutableMap()
                        currentPresence[typingUser] = PresenceInfo(typingUser, true, "online", now)
                        _presenceMapFlow.value = currentPresence
                    }
                } catch (_: Exception) {}
                return@launch
            }
        }
    }

    private fun parsePresenceTimestamp(j: JSONObject): Long {
        val keys = arrayOf("last_seen", "timestamp", "t", "lastSeen")
        for (k in keys) {
            if (!j.has(k) || j.isNull(k)) continue
            val rawVal = j.opt(k)
            when (rawVal) {
                is Number -> {
                    val v = rawVal.toLong()
                    if (v > 0L) return if (v < 10_000_000_000L) v * 1000L else v
                }
                is String -> {
                    val clean = rawVal.trim()
                    clean.toLongOrNull()?.let { num ->
                        if (num > 0L) return if (num < 10_000_000_000L) num * 1000L else num
                    }
                    val parsed = parseIsoTimestamp(clean)
                    if (parsed > 0L) return parsed
                }
            }
        }
        return 0L
    }

    private fun parseIsoTimestamp(iso: String): Long {
        if (iso.isBlank()) return 0L
        val patterns = arrayOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX"
        )
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US).apply {
                    if (p.contains("'Z'")) timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(iso)
                if (parsed != null && parsed.time > 0L) return parsed.time
            } catch (_: Exception) {}
        }
        return 0L
    }

    private fun disconnectLocal() {
        try {
            localClient?.disconnect()
            localClient?.close()
        } catch (_: Exception) {}
        localClient = null
    }

    private fun disconnectRemote() {
        try {
            remoteClient?.disconnect()
            remoteClient?.close()
        } catch (_: Exception) {}
        remoteClient = null
    }

    fun disconnect() {
        heartbeatJob?.cancel()
        heartbeatJob = null
        localProbeJob?.cancel()
        localProbeJob = null

        val prevLocal = localClient
        val prevRemote = remoteClient
        val prevUser = activeUsername
        val config = settingsRepository.configFlow.value

        localClient = null
        remoteClient = null

        // Immediately reflect locally that we are disconnected & clear live online markers
        _presenceMapFlow.value = _presenceMapFlow.value.mapValues { (_, info) ->
            info.copy(isOnline = false, status = "offline")
        }
        _isConnectedFlow.value = false
        updateStatus(config)

        if (prevLocal != null || prevRemote != null) {
            scope.launch {
                val now = System.currentTimeMillis()
                val offlinePayload = if (!prevUser.isNullOrBlank()) buildPresencePayload(prevUser, false, now) else null
                val primaryTopic = if (!prevUser.isNullOrBlank()) primaryPresenceTopic(config, prevUser) else null
                val fallbackTopic = if (!prevUser.isNullOrBlank()) "presence/$prevUser" else null

                listOfNotNull(prevLocal, prevRemote).forEach { client ->
                    try {
                        if (client.isConnected && offlinePayload != null && primaryTopic != null) {
                            val msg1 = MqttMessage(offlinePayload.toByteArray()).apply {
                                qos = 0
                                isRetained = true
                            }
                            runCatching { client.publish(primaryTopic, msg1).waitForCompletion(400) }
                            if (fallbackTopic != null && fallbackTopic != primaryTopic) {
                                val msg2 = MqttMessage(offlinePayload.toByteArray()).apply {
                                    qos = 0
                                    isRetained = false
                                }
                                runCatching { client.publish(fallbackTopic, msg2).waitForCompletion(250) }
                            }
                        }
                    } catch (_: Exception) {}
                    try {
                        if (client.isConnected) {
                            client.disconnect(300).waitForCompletion(500)
                        }
                    } catch (_: Exception) {}
                    try {
                        client.close()
                    } catch (_: Exception) {}
                }
            }
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: MqttManager? = null

        fun getInstance(settingsRepository: SettingsRepository): MqttManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: MqttManager(settingsRepository).also { INSTANCE = it }
            }
        }
    }
}
