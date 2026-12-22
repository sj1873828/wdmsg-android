package com.example.model

data class ReplyInfo(
    val id: String = "",
    val username: String = "",
    val text: String = ""
)

data class User(
    val username: String = "",
    val password: String = "",
    val profileImage: String? = "",
    val createdAt: String? = "",
    var lastSeen: String? = "",
    val favoriteGifs: List<String> = emptyList()
)

data class MediaAttachment(
    val type: String = "", // "voice", "image", "video", "file", "gif"
    val url: String = "",
    val name: String? = null,
    val size: Long? = null,
    val duration: Int? = null,
    val isGif: Boolean? = false
)

data class ChatMessage(
    val id: String = "",
    val username: String = "",
    val message: String = "",
    val time: String = "",
    val timestamp: String = "",
    val media: MediaAttachment? = null,
    val replyTo: ReplyInfo? = null,
    val seenBy: List<String> = emptyList(),
    val listenedBy: List<String> = emptyList(),
    val edited: Boolean = false
)

data class ChatTarget(
    val id: String,
    val type: String, // "channel" | "chat"
    val title: String,
    val avatarUrl: String? = null,
    val otherUser: String? = null,
    val lastMsg: String = "",
    val lastTime: String = "",
    val lastTimestamp: Long = 0L,
    val unreadCount: Int = 0,
    val status: String = "offline", // "online", "recent", "offline"
    val statusText: String = "desconectado"
)

data class AppConfig(
    val webDavBaseUrl: String = "http://192.168.1.116/dav/wdmsg/",
    val webDavUsername: String = "",
    val webDavPassword: String = "",
    val proxyUrl: String = "http://192.168.1.116:94/get?url=",
    val rawProxyUrl: String = "http://192.168.1.116:94/raw?url=",
    val mqttBrokerUrl: String = "ws://192.168.1.116:9001",
    val mqttUsername: String = "",
    val mqttPassword: String = "",
    val mqttTopic: String = "publico/chat_privado/wdmsg",
    val mqttRemoteEnabled: Boolean = false,
    val mqttRemoteBrokerUrl: String = "wss://192.168.1.116:9002",
    val mqttRemoteUsername: String = "",
    val mqttRemotePassword: String = "",
    val mqttRemoteUseAuth: Boolean = false,
    val ytSource: String = "invidious", // "invidious" or "youtube"
    val invidiousInstance: String = "https://inv.nadeko.net",
    val ntfyEnabled: Boolean = false,
    val ntfyUrl: String = "https://ntfy.sh",
    val ntfyTopic: String = "wdmsg_alerts",
    val ntfyUsername: String = "",
    val ntfyPassword: String = ""
) {
    val usersFile: String
        get() = "${webDavBaseUrl.trimEnd('/')}/users/usuarios.json"
    val channelsPath: String
        get() = "${webDavBaseUrl.trimEnd('/')}/channels/"
    val chatsPath: String
        get() = "${webDavBaseUrl.trimEnd('/')}/chats/"
    val historialPath: String
        get() = "${webDavBaseUrl.trimEnd('/')}/historial/"
    val mediaPath: String
        get() = "${webDavBaseUrl.trimEnd('/')}/images/"
    val audioPath: String
        get() = "${webDavBaseUrl.trimEnd('/')}/audio/"
    val gifsPath: String
        get() = "${webDavBaseUrl.trimEnd('/')}/gifs/"
}

enum class ActiveMqttServer {
    NONE,
    LOCAL,
    REMOTE
}

data class MqttRedundancyStatus(
    val localOnline: Boolean = false,
    val remoteOnline: Boolean = false,
    val activeServer: ActiveMqttServer = ActiveMqttServer.NONE,
    val localBrokerUrl: String = "",
    val remoteBrokerUrl: String = "",
    val remoteEnabled: Boolean = false,
    val statusMessage: String = "Desconectado"
)

data class PresenceInfo(
    val username: String,
    val isOnline: Boolean,
    val status: String,
    val lastSeen: Long
)

data class VideoPlaybackRequest(
    val type: String, // "youtube", "tiktok", "twitter", "instagram_story", "direct"
    val url: String,
    val directVideoUrl: String? = null,
    val videoId: String? = null,
    val title: String? = null,
    val author: String? = null,
    val messageId: String? = null
)

data class VideoEmbedInfo(
    val type: String, // "youtube", "tiktok", "twitter", "instagram_story", "generic"
    val url: String,
    val title: String = "",
    val description: String? = null,
    val thumbnailUrl: String? = null,
    val directVideoUrl: String? = null,
    val videoId: String? = null,
    val author: String? = null
)

data class PendingShareMedia(
    val filePath: String,
    val mimeType: String,
    val name: String
)

data class PendingShareContent(
    val text: String = "",
    val subject: String? = null,
    val mediaItems: List<PendingShareMedia> = emptyList(),
    val isLoadingMedia: Boolean = false,
    val isSending: Boolean = false,
    val sendingToTitle: String? = null
)
