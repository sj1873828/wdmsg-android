package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.WdmsgApp
import com.example.data.MqttIncomingEvent
import com.example.data.MqttManager
import com.example.data.SettingsRepository
import com.example.data.TypingEvent
import com.example.data.WebDavClient
import com.example.media.AudioPlaybackState
import com.example.media.GlobalAudioPlayer
import com.example.media.VoiceRecorder
import com.example.model.AppConfig
import com.example.model.ChatMessage
import com.example.model.ChatTarget
import com.example.model.MediaAttachment
import com.example.model.PendingShareContent
import com.example.model.PendingShareMedia
import com.example.model.PresenceInfo
import com.example.model.ReplyInfo
import com.example.model.User
import com.example.model.VideoEmbedInfo
import com.example.model.VideoPlaybackRequest
import com.example.service.WdmsgPresenceService
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

sealed class ScreenDestination {
    data object Auth : ScreenDestination()
    data object Inbox : ScreenDestination()
    data class Conversation(val target: ChatTarget) : ScreenDestination()
    data object Settings : ScreenDestination()
    data object Profile : ScreenDestination()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as WdmsgApp
    val settingsRepository: SettingsRepository = app.settingsRepository
    val database = com.example.data.db.AppDatabase.getInstance(application)
    private val chatMessageDao = database.chatMessageDao()
    private val chatTargetDao = database.chatTargetDao()
    val webDavClient = WebDavClient(application, settingsRepository)
    val mqttManager: MqttManager = app.mqttManager
    val voiceRecorder = VoiceRecorder(application)
    val globalAudioPlayer = GlobalAudioPlayer(application, webDavClient)

    val currentUserFlow: StateFlow<User?> = settingsRepository.currentUserFlow
    val configFlow: StateFlow<AppConfig> = settingsRepository.configFlow
    val isDarkThemeFlow: StateFlow<Boolean> = settingsRepository.isDarkThemeFlow
    val isMqttConnectedFlow: StateFlow<Boolean> = mqttManager.isConnectedFlow
    val mqttRedundancyStatusFlow: StateFlow<com.example.model.MqttRedundancyStatus> = mqttManager.redundancyStatusFlow
    val presenceMapFlow: StateFlow<Map<String, PresenceInfo>> = mqttManager.presenceMapFlow
    val typingMapFlow: StateFlow<Map<String, TypingEvent>> = mqttManager.typingMapFlow
    val audioPlaybackState: StateFlow<AudioPlaybackState> = globalAudioPlayer.playbackState

    private val _currentScreen = MutableStateFlow<ScreenDestination>(
        if (settingsRepository.currentUserFlow.value != null) ScreenDestination.Inbox else ScreenDestination.Auth
    )
    val currentScreen: StateFlow<ScreenDestination> = _currentScreen.asStateFlow()

    private val _chatTargets = MutableStateFlow<List<ChatTarget>>(emptyList())
    val chatTargets: StateFlow<List<ChatTarget>> = _chatTargets.asStateFlow()

    private val _currentMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val currentMessages: StateFlow<List<ChatMessage>> = _currentMessages.asStateFlow()

    private val _activeChatTarget = MutableStateFlow<ChatTarget?>(null)
    val activeChatTarget: StateFlow<ChatTarget?> = _activeChatTarget.asStateFlow()

    private val _videoPlaybackRequest = MutableStateFlow<VideoPlaybackRequest?>(null)
    val videoPlaybackRequest: StateFlow<VideoPlaybackRequest?> = _videoPlaybackRequest.asStateFlow()

    private val _videoEmbedCache = MutableStateFlow<Map<String, VideoEmbedInfo>>(emptyMap())
    val videoEmbedCache: StateFlow<Map<String, VideoEmbedInfo>> = _videoEmbedCache.asStateFlow()

    fun resolveVideoEmbed(url: String) {
        val cacheKey = if (com.example.ui.components.isInstagramStoryUrl(url)) {
            com.example.ui.components.toOgInstagramStoryUrl(url)
        } else url
        if (_videoEmbedCache.value.containsKey(cacheKey)) return
        viewModelScope.launch(Dispatchers.IO) {
            val info = webDavClient.resolveVideoEmbedInfo(cacheKey)
            _videoEmbedCache.value = _videoEmbedCache.value + (cacheKey to info)
        }
    }

    fun resolveTikTokDirectForEmbed(url: String) {
        val existing = _videoEmbedCache.value[url]
        if (existing != null && !existing.directVideoUrl.isNullOrEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val info = existing ?: webDavClient.resolveTikTokMetadata(url)
            val direct = info.directVideoUrl ?: webDavClient.resolveTikTokDirectVideo(url)
            if (!direct.isNullOrEmpty()) {
                _videoEmbedCache.value = _videoEmbedCache.value + (url to info.copy(directVideoUrl = direct))
            } else if (existing == null) {
                _videoEmbedCache.value = _videoEmbedCache.value + (url to info)
            }
        }
    }

    private val _fullScreenImageUrl = MutableStateFlow<String?>(null)
    val fullScreenImageUrl: StateFlow<String?> = _fullScreenImageUrl.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _searchResults = MutableStateFlow<List<Pair<ChatTarget, ChatMessage>>>(emptyList())
    val searchResults: StateFlow<List<Pair<ChatTarget, ChatMessage>>> = _searchResults.asStateFlow()

    private val _cachedUsers = MutableStateFlow<List<User>>(emptyList())
    val cachedUsers: StateFlow<List<User>> = _cachedUsers.asStateFlow()

    private val _replyingTo = MutableStateFlow<ReplyInfo?>(null)
    val replyingTo: StateFlow<ReplyInfo?> = _replyingTo.asStateFlow()

    private val _availableGifs = MutableStateFlow<List<String>>(emptyList())
    val availableGifs: StateFlow<List<String>> = _availableGifs.asStateFlow()

    private val _uploadStatus = MutableStateFlow<String?>(null)
    val uploadStatus: StateFlow<String?> = _uploadStatus.asStateFlow()

    private val _pendingShare = MutableStateFlow<PendingShareContent?>(null)
    val pendingShare: StateFlow<PendingShareContent?> = _pendingShare.asStateFlow()

    private val _closeAppAfterShare = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val closeAppAfterShare: SharedFlow<Unit> = _closeAppAfterShare.asSharedFlow()

    private val _chatMessagesCache = java.util.concurrent.ConcurrentHashMap<String, MutableList<ChatMessage>>()
    private var typingJob: Job? = null
    private var lastTypingPublishTime = 0L
    private val pendingWebDavWriteJobs = mutableMapOf<String, Job>()

    private fun mergeMessages(local: List<ChatMessage>, remote: List<ChatMessage>): List<ChatMessage> {
        val map = LinkedHashMap<String, ChatMessage>()
        for (m in remote) {
            map[m.id] = m
        }
        for (m in local) {
            val existing = map[m.id]
            if (existing == null) {
                map[m.id] = m
            } else {
                val mergedSeen = (existing.seenBy + m.seenBy).distinct()
                val mergedListened = (existing.listenedBy + m.listenedBy).distinct()
                val isEdited = existing.edited || m.edited
                val text = if (m.edited) m.message else existing.message
                map[m.id] = existing.copy(
                    message = text,
                    edited = isEdited,
                    seenBy = mergedSeen,
                    listenedBy = mergedListened
                )
            }
        }
        return map.values.toList()
    }

    fun scheduleWebDavPersist(targetId: String, targetType: String, delayMs: Long = 3000L) {
        pendingWebDavWriteJobs[targetId]?.cancel()
        pendingWebDavWriteJobs[targetId] = viewModelScope.launch(Dispatchers.IO) {
            delay(delayMs)
            try {
                val cached = _chatMessagesCache[targetId]?.toList()
                val msgs = cached ?: if (_activeChatTarget.value?.id == targetId) _currentMessages.value else null
                if (msgs != null && msgs.isNotEmpty()) {
                    webDavClient.saveMessagesDirect(msgs, targetId, targetType)
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Error persisting to WebDAV for $targetId", e)
            }
        }
    }

    fun flushWebDavPersist(targetId: String, targetType: String) {
        pendingWebDavWriteJobs[targetId]?.cancel()
        val cached = _chatMessagesCache[targetId]?.toList()
        val msgs = cached ?: if (_activeChatTarget.value?.id == targetId) _currentMessages.value else null
        if (msgs != null && msgs.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    webDavClient.saveMessagesDirect(msgs, targetId, targetType)
                } catch (e: Exception) {
                    Log.e("MainViewModel", "Error flushing WebDAV for $targetId", e)
                }
            }
        }
    }

    init {
        viewModelScope.launch {
            mqttManager.eventsFlow.collect { event ->
                handleMqttEvent(event)
            }
        }

        globalAudioPlayer.setOnAudioListenedListener { msgId ->
            val user = currentUserFlow.value?.username ?: return@setOnAudioListenedListener
            val target = _activeChatTarget.value ?: return@setOnAudioListenedListener
            viewModelScope.launch {
                webDavClient.markAudioListened(msgId, user, target.id, target.type)
                mqttManager.publishListened(target.id, msgId, user)
            }
        }

        if (currentUserFlow.value != null) {
            onUserLoggedIn(currentUserFlow.value!!)
        }
    }

    fun onUserLoggedIn(user: User) {
        mqttManager.connect(user.username)
        WdmsgPresenceService.start(app)
        viewModelScope.launch {
            loadUsersAndInbox()
        }
        viewModelScope.launch(Dispatchers.IO) {
            webDavClient.initDirs()
            loadAvailableGifs()
        }
    }

    fun loadAvailableGifs() {
        viewModelScope.launch(Dispatchers.IO) {
            val gifs = webDavClient.listAvailableGifs()
            _availableGifs.value = gifs
        }
    }

    fun setReplyingTo(msg: ChatMessage) {
        val snippet = when {
            msg.message.isNotBlank() -> msg.message
            msg.media?.type == "voice" -> "🎙️ Nota de voz"
            msg.media?.type == "gif" || msg.media?.isGif == true -> "👾 GIF"
            msg.media?.type == "image" -> "📷 Imagen"
            msg.media?.type == "video" -> "🎥 Video"
            msg.media?.type == "file" -> "📎 Archivo: ${msg.media.name ?: "adjunto"}"
            else -> "Mensaje"
        }
        _replyingTo.value = ReplyInfo(
            id = msg.id,
            username = msg.username,
            text = snippet
        )
    }

    fun cancelReplyingTo() {
        _replyingTo.value = null
    }

    fun sendGif(gifUrlOrPath: String) {
        val filename = File(gifUrlOrPath).name
        val config = configFlow.value
        val serverUrl = if (gifUrlOrPath.startsWith("http://") || gifUrlOrPath.startsWith("https://")) {
            gifUrlOrPath
        } else if (gifUrlOrPath.startsWith("/data/") || gifUrlOrPath.startsWith("/")) {
            "${config.gifsPath.trimEnd('/')}/$filename"
        } else {
            "${config.gifsPath.trimEnd('/')}/$gifUrlOrPath"
        }
        sendMessage("", MediaAttachment(type = "gif", url = serverUrl, name = filename, isGif = true))
    }

    fun logout() {
        globalAudioPlayer.stop()
        currentUserFlow.value?.let { u ->
            mqttManager.publishPresence(u.username, false)
        }
        mqttManager.disconnect()
        WdmsgPresenceService.stop(app)
        settingsRepository.saveUser(null)
        _activeChatTarget.value = null
        _currentScreen.value = ScreenDestination.Auth
    }

    fun navigateTo(destination: ScreenDestination) {
        if (destination !is ScreenDestination.Conversation) {
            WdmsgPresenceService.activeChatTarget = null
        }
        _currentScreen.value = destination
    }

    fun openConversation(target: ChatTarget) {
        val prev = _activeChatTarget.value
        if (prev != null && prev.id != target.id) {
            flushWebDavPersist(prev.id, prev.type)
        }
        val cached = _chatMessagesCache[target.id]?.toList()
        if (cached != null && cached.isNotEmpty()) {
            _currentMessages.value = cached
            globalAudioPlayer.setPlaylist(cached)
        } else if (_activeChatTarget.value?.id != target.id) {
            _currentMessages.value = emptyList()
        }
        _activeChatTarget.value = target
        WdmsgPresenceService.activeChatTarget = target.id
        _currentScreen.value = ScreenDestination.Conversation(target)
        loadMessagesForTarget(target)
    }

    fun closeConversation() {
        val prev = _activeChatTarget.value
        if (prev != null) {
            flushWebDavPersist(prev.id, prev.type)
        }
        globalAudioPlayer.stop()
        publishTyping(false)
        _activeChatTarget.value = null
        WdmsgPresenceService.activeChatTarget = null
        _currentScreen.value = ScreenDestination.Inbox
    }

    fun receiveExternalShare(
        text: String,
        subject: String? = null,
        uris: List<Uri> = emptyList(),
        fallbackMimeType: String? = null
    ) {
        val cleanText = text.trim()
        val cleanSubject = subject?.trim()?.takeIf { it.isNotBlank() }
        if (cleanText.isBlank() && cleanSubject.isNullOrBlank() && uris.isEmpty()) return

        // Close any open overlays or active chat so the user immediately sees the chat list picker
        _videoPlaybackRequest.value = null
        _fullScreenImageUrl.value = null
        if (currentUserFlow.value != null && _currentScreen.value !is ScreenDestination.Inbox) {
            if (_activeChatTarget.value != null) {
                closeConversation()
            } else {
                navigateTo(ScreenDestination.Inbox)
            }
        }

        val normalizedText = com.example.ui.components.cleanExternalSharedText(cleanText, cleanSubject)

        _pendingShare.value = PendingShareContent(
            text = normalizedText,
            subject = cleanSubject,
            mediaItems = emptyList(),
            isLoadingMedia = uris.isNotEmpty()
        )

        if (currentUserFlow.value != null && _chatTargets.value.isEmpty()) {
            loadUsersAndInbox()
        }

        if (uris.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                val shareDir = File(app.cacheDir, "shared_pending").apply {
                    mkdirs()
                    listFiles()?.forEach { it.delete() }
                }
                val copied = mutableListOf<PendingShareMedia>()
                uris.forEachIndexed { idx, uri ->
                    try {
                        val cr = app.contentResolver
                        val mime = cr.getType(uri) ?: fallbackMimeType ?: "application/octet-stream"
                        var displayName = "shared_${System.currentTimeMillis()}_$idx"
                        cr.query(uri, null, null, null, null)?.use { cursor ->
                            val idxCol = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                            if (idxCol != -1 && cursor.moveToFirst()) {
                                cursor.getString(idxCol)?.takeIf { it.isNotBlank() }?.let {
                                    displayName = it
                                }
                            }
                        }
                        val safeName = displayName.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
                        val destFile = File(shareDir, "${idx}_$safeName")
                        cr.openInputStream(uri)?.use { input ->
                            destFile.outputStream().use { out ->
                                input.copyTo(out)
                            }
                        }
                        if (destFile.exists() && destFile.length() > 0L) {
                            copied.add(
                                PendingShareMedia(
                                    filePath = destFile.absolutePath,
                                    mimeType = mime,
                                    name = displayName
                                )
                            )
                        }
                    } catch (e: Exception) {
                        Log.e("MainViewModel", "Error reading shared URI: $uri", e)
                    }
                }

                val current = _pendingShare.value
                if (current != null) {
                    _pendingShare.value = current.copy(
                        mediaItems = copied,
                        isLoadingMedia = false
                    )
                }
            }
        }
    }

    fun updatePendingShareText(newText: String) {
        _pendingShare.value?.let { current ->
            _pendingShare.value = current.copy(text = newText)
        }
    }

    fun cancelPendingShare() {
        _pendingShare.value = null
        viewModelScope.launch(Dispatchers.IO) {
            File(app.cacheDir, "shared_pending").listFiles()?.forEach { it.delete() }
        }
    }

    fun sendPendingShareToTarget(target: ChatTarget, customText: String? = null) {
        val share = _pendingShare.value ?: return
        if (share.isLoadingMedia || share.isSending) return
        val curUser = currentUserFlow.value?.username ?: return
        val finalText = com.example.ui.components.cleanOutgoingMessageText((customText ?: share.text).trim())
        if (finalText.isBlank() && share.mediaItems.isEmpty()) return

        _pendingShare.value = share.copy(isSending = true, sendingToTitle = target.title)

        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Ensure existing history is loaded before saving so we never overwrite older WebDAV messages
                val existingRemote = try {
                    webDavClient.loadMessages(target.id, target.type)
                } catch (_: Exception) {
                    emptyList()
                }
                val list = _chatMessagesCache.getOrPut(target.id) { mutableListOf() }
                if (existingRemote.isNotEmpty()) {
                    synchronized(list) {
                        val merged = mergeMessages(list.toList(), existingRemote)
                        list.clear()
                        list.addAll(merged)
                    }
                }

                val messagesToSend = mutableListOf<ChatMessage>()
                val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
                val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }

                if (share.mediaItems.isEmpty()) {
                    val now = Date()
                    messagesToSend.add(
                        ChatMessage(
                            id = "msg_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
                            username = curUser,
                            message = finalText,
                            time = timeFormat.format(now),
                            timestamp = isoFormat.format(now),
                            media = null,
                            replyTo = null,
                            seenBy = listOf(curUser),
                            listenedBy = listOf(curUser)
                        )
                    )
                } else {
                    share.mediaItems.forEachIndexed { index, item ->
                        val file = File(item.filePath)
                        if (!file.exists()) return@forEachIndexed
                        val cleanMime = item.mimeType.lowercase()
                        val fname = item.name
                        val isGif = cleanMime == "image/gif" || fname.endsWith(".gif", ignoreCase = true)
                        val isAudio = cleanMime.startsWith("audio/") || listOf("mp3", "m4a", "ogg", "opus", "webm", "aac", "wav").any { fname.endsWith(".$it", ignoreCase = true) }
                        val isImage = !isGif && (cleanMime.startsWith("image/") || listOf("jpg", "jpeg", "png", "webp").any { fname.endsWith(".$it", ignoreCase = true) })
                        val isVideo = cleanMime.startsWith("video/") || listOf("mp4", "webm", "mkv", "mov").any { fname.endsWith(".$it", ignoreCase = true) }

                        val type = when {
                            isGif -> "gif"
                            isAudio -> "voice"
                            isImage -> "image"
                            isVideo -> "video"
                            else -> "file"
                        }
                        val ext = fname.substringAfterLast('.', if (isGif) "gif" else "bin")
                        val serverName = "att_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}.$ext"
                        val uploadedUrl = file.inputStream().use { stream ->
                            webDavClient.uploadFromStream(stream, serverName, cleanMime, isAudio)
                        }
                        file.delete()

                        if (uploadedUrl != null) {
                            val caption = if (index == 0) finalText else ""
                            val now = Date()
                            messagesToSend.add(
                                ChatMessage(
                                    id = "msg_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
                                    username = curUser,
                                    message = caption,
                                    time = timeFormat.format(now),
                                    timestamp = isoFormat.format(now),
                                    media = MediaAttachment(
                                        type = type,
                                        url = uploadedUrl,
                                        name = fname,
                                        size = null,
                                        isGif = isGif
                                    ),
                                    replyTo = null,
                                    seenBy = listOf(curUser),
                                    listenedBy = listOf(curUser)
                                )
                            )
                        }
                    }
                }

                val curUserAvatar = currentUserFlow.value?.profileImage ?: ""
                val config = configFlow.value

                messagesToSend.forEach { msg ->
                    synchronized(list) {
                        if (list.none { it.id == msg.id }) {
                            list.add(msg)
                        }
                    }
                    updateTargetPreviewInMemory(target.id, msg)

                    val msgJson = buildMessageJson(msg, curUserAvatar)
                    mqttManager.publishChatMessageSync(target.id, msgJson)

                    if (config.ntfyEnabled && config.ntfyTopic.isNotBlank()) {
                        sendNtfyPushAlert(
                            config = config,
                            sender = curUser,
                            target = target.id,
                            targetType = target.type,
                            messageText = msg.message.ifEmpty {
                                when (msg.media?.type) {
                                    "voice" -> "🎙️ Nota de voz"
                                    "image" -> "📷 Imagen"
                                    "video" -> "🎥 Video"
                                    "gif" -> "👾 GIF"
                                    else -> "📎 Archivo adjunto"
                                }
                            }
                        )
                    }
                }

                if (messagesToSend.isNotEmpty()) {
                    val snapshot = synchronized(list) { list.toList() }
                    webDavClient.saveMessagesDirect(snapshot, target.id, target.type)
                }

                File(app.cacheDir, "shared_pending").listFiles()?.forEach { it.delete() }
                _pendingShare.value = null

                withContext(Dispatchers.Main) {
                    Toast.makeText(app, "Enviado a ${target.title}", Toast.LENGTH_SHORT).show()
                }
                _closeAppAfterShare.emit(Unit)
            } catch (e: Exception) {
                Log.e("MainViewModel", "Error sending shared content", e)
                _pendingShare.value = _pendingShare.value?.copy(isSending = false, sendingToTitle = null)
                withContext(Dispatchers.Main) {
                    Toast.makeText(app, "Error al enviar compartido", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun loadUsersAndInbox() {
        val curUser = currentUserFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Pre-populate immediately from Room cache on cold start so share picker & inbox are instant
                if (_chatTargets.value.isEmpty()) {
                    val cachedDbTargets = try {
                        chatTargetDao.getAllTargetsFlow().firstOrNull()?.map { it.toDomain() } ?: emptyList()
                    } catch (_: Exception) { emptyList() }

                    if (cachedDbTargets.isNotEmpty()) {
                        _chatTargets.value = cachedDbTargets.sortedWith(
                            compareByDescending<ChatTarget> { it.id == "general" }
                                .thenByDescending { it.lastTimestamp }
                        )
                    } else {
                        _chatTargets.value = listOf(
                            ChatTarget(
                                id = "general",
                                type = "channel",
                                title = "Canal General",
                                lastMsg = "Canal público de wdmsg",
                                status = "online",
                                statusText = "canal principal"
                            )
                        )
                    }
                }

                val users = webDavClient.getUsers()
                val channels = try { webDavClient.listChannels() } catch (_: Exception) { listOf("general") }
                _cachedUsers.value = users
                settingsRepository.saveAvatarUrls(users)

                // Query presence for all known users
                mqttManager.publishPresence(curUser.username, true)
                users.forEach { u ->
                    if (u.username != curUser.username) {
                        mqttManager.queryPresence(u.username)
                    }
                }

                fun buildCurrentTargets(): List<ChatTarget> {
                    val list = mutableListOf<ChatTarget>()
                    val cachedGen = _chatMessagesCache["general"]?.lastOrNull()
                    val genUnread = _chatMessagesCache["general"]?.count { it.username != curUser.username && !it.seenBy.contains(curUser.username) } ?: 0
                    list.add(
                        ChatTarget(
                            id = "general",
                            type = "channel",
                            title = "Canal General",
                            avatarUrl = null,
                            otherUser = null,
                            lastMsg = cachedGen?.message ?: if (cachedGen?.media != null) "[${cachedGen.media.type}]" else "Canal público de wdmsg",
                            lastTime = cachedGen?.time ?: "",
                            lastTimestamp = parseTimestamp(cachedGen?.timestamp),
                            unreadCount = genUnread,
                            status = "online",
                            statusText = "canal principal"
                        )
                    )

                    for (ch in channels.filter { it != "general" }) {
                        val cachedCh = _chatMessagesCache[ch]?.lastOrNull()
                        val chUnread = _chatMessagesCache[ch]?.count { it.username != curUser.username && !it.seenBy.contains(curUser.username) } ?: 0
                        list.add(
                            ChatTarget(
                                id = ch,
                                type = "channel",
                                title = "#$ch",
                                avatarUrl = null,
                                otherUser = null,
                                lastMsg = cachedCh?.message ?: if (cachedCh?.media != null) "[${cachedCh.media.type}]" else "Canal público",
                                lastTime = cachedCh?.time ?: "",
                                lastTimestamp = parseTimestamp(cachedCh?.timestamp),
                                unreadCount = chUnread,
                                status = "online",
                                statusText = "canal público"
                            )
                        )
                    }

                    for (u in users.filter { it.username != curUser.username }) {
                        val chatId = listOf(curUser.username, u.username).sorted().joinToString("_")
                        val cachedChat = _chatMessagesCache[chatId]?.lastOrNull()
                        val unread = _chatMessagesCache[chatId]?.count { it.username != curUser.username && !it.seenBy.contains(curUser.username) } ?: 0
                        val presence = getUserPresence(u.username, u.lastSeen)

                        list.add(
                            ChatTarget(
                                id = chatId,
                                type = "chat",
                                title = u.username,
                                avatarUrl = u.profileImage,
                                otherUser = u.username,
                                lastMsg = cachedChat?.message ?: if (cachedChat?.media != null) "[${cachedChat.media.type}]" else "Toca para conversar",
                                lastTime = cachedChat?.time ?: "",
                                lastTimestamp = parseTimestamp(cachedChat?.timestamp),
                                unreadCount = unread,
                                status = presence.first,
                                statusText = presence.second
                            )
                        )
                    }

                    return list.sortedWith(
                        compareByDescending<ChatTarget> { it.id == "general" }
                            .thenByDescending { it.lastTimestamp }
                    )
                }

                // Immediately emit target list without waiting for sequential HTTP requests
                val initialTargets = buildCurrentTargets()
                _chatTargets.value = initialTargets
                try {
                    chatTargetDao.insertTargets(initialTargets.map { com.example.data.db.ChatTargetEntity.fromDomain(it) })
                } catch (_: Exception) {}

                // In background, load messages only for targets that aren't cached yet
                val targetsToFetch = mutableListOf<Pair<String, String>>()
                channels.forEach { ch ->
                    if (!_chatMessagesCache.containsKey(ch)) {
                        targetsToFetch.add(Pair(ch, "channel"))
                    }
                }
                for (u in users.filter { it.username != curUser.username }) {
                    val chatId = listOf(curUser.username, u.username).sorted().joinToString("_")
                    if (!_chatMessagesCache.containsKey(chatId)) {
                        targetsToFetch.add(Pair(chatId, "chat"))
                    }
                }

                if (targetsToFetch.isNotEmpty()) {
                    for ((id, type) in targetsToFetch) {
                        try {
                            val msgs = webDavClient.loadMessages(id, type)
                            if (msgs.isNotEmpty()) {
                                val list = _chatMessagesCache.getOrPut(id) { mutableListOf() }
                                synchronized(list) {
                                    val merged = mergeMessages(list.toList(), msgs)
                                    list.clear()
                                    list.addAll(merged)
                                }
                            }
                        } catch (_: Exception) {}
                    }
                    val refreshedTargets = buildCurrentTargets()
                    _chatTargets.value = refreshedTargets
                    try {
                        chatTargetDao.insertTargets(refreshedTargets.map { com.example.data.db.ChatTargetEntity.fromDomain(it) })
                    } catch (_: Exception) {}
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Error loading inbox", e)
            }
        }
    }

    fun loadMessagesForTarget(target: ChatTarget) {
        val cached = _chatMessagesCache[target.id]?.toList()
        if (cached != null && cached.isNotEmpty()) {
            _currentMessages.value = cached
            globalAudioPlayer.setPlaylist(cached)
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val msgs = webDavClient.loadMessages(target.id, target.type)
                val list = _chatMessagesCache.getOrPut(target.id) { mutableListOf() }
                val merged = mergeMessages(list.toList(), msgs)
                synchronized(list) {
                    list.clear()
                    list.addAll(merged)
                }
                if (_activeChatTarget.value?.id == target.id) {
                    _currentMessages.value = merged
                    globalAudioPlayer.setPlaylist(merged)
                }

                // Mark unread as seen via MQTT without hammering WebDAV
                val curUser = currentUserFlow.value?.username ?: return@launch
                var hasUnread = false
                val updated = merged.map { m ->
                    if (m.username != curUser && !m.seenBy.contains(curUser)) {
                        hasUnread = true
                        mqttManager.publishSeen(target.id, m.id, curUser)
                        m.copy(seenBy = m.seenBy + curUser)
                    } else m
                }
                if (hasUnread) {
                    synchronized(list) {
                        list.clear()
                        list.addAll(updated)
                    }
                    if (_activeChatTarget.value?.id == target.id) {
                        _currentMessages.value = updated
                    }
                    scheduleWebDavPersist(target.id, target.type, delayMs = 3000L)
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Error loading messages for ${target.id}", e)
            }
        }
    }

    fun sendMessage(text: String, media: MediaAttachment? = null) {
        val target = _activeChatTarget.value ?: return
        sendMessageToTarget(target, text, media)
    }

    fun sendMessageToTarget(target: ChatTarget, text: String, media: MediaAttachment? = null) {
        val curUser = currentUserFlow.value?.username ?: return
        if (text.isBlank() && media == null) return

        val currentReply = if (_activeChatTarget.value?.id == target.id) {
            _replyingTo.value.also { _replyingTo.value = null }
        } else null

        if (_activeChatTarget.value?.id == target.id) {
            publishTyping(false)
        }

        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val now = Date()

        val normalizedText = com.example.ui.components.cleanOutgoingMessageText(text.trim())

        val msg = ChatMessage(
            id = "msg_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
            username = curUser,
            message = normalizedText,
            time = timeFormat.format(now),
            timestamp = isoFormat.format(now),
            media = media,
            replyTo = currentReply,
            seenBy = listOf(curUser),
            listenedBy = listOf(curUser)
        )

        val list = _chatMessagesCache.getOrPut(target.id) { mutableListOf() }
        synchronized(list) {
            if (list.none { it.id == msg.id }) {
                list.add(msg)
            }
        }
        val updated = list.toList()
        if (_activeChatTarget.value?.id == target.id) {
            _currentMessages.value = updated
            globalAudioPlayer.setPlaylist(updated)
        }
        updateTargetPreviewInMemory(target.id, msg)

        val curUserAvatar = currentUserFlow.value?.profileImage ?: ""
        val msgJson = buildMessageJson(msg, curUserAvatar)

        // Instant delivery: Publish to MQTT first!
        viewModelScope.launch(Dispatchers.IO) {
            mqttManager.publishChatMessage(target.id, msgJson)

            // If ntfy is enabled, notify the recipient/channel via ntfy push
            val config = configFlow.value
            if (config.ntfyEnabled && config.ntfyTopic.isNotBlank()) {
                sendNtfyPushAlert(
                    config = config,
                    sender = curUser,
                    target = target.id,
                    targetType = target.type,
                    messageText = text.ifEmpty {
                        when (media?.type) {
                            "voice" -> "🎙️ Nota de voz"
                            "image" -> "📷 Imagen"
                            "video" -> "🎥 Video"
                            "gif" -> "👾 GIF"
                            else -> "📎 Archivo adjunto"
                        }
                    }
                )
            }
        }
        // Delayed single WebDAV persist to eliminate constant WebDAV access
        scheduleWebDavPersist(target.id, target.type, delayMs = 3000L)
    }

    private fun buildMessageJson(msg: ChatMessage, curUserAvatar: String): String {
        val currentReply = msg.replyTo
        val media = msg.media
        return JSONObject().apply {
            put("id", msg.id)
            put("username", msg.username)
            put("message", msg.message)
            put("time", msg.time)
            put("timestamp", msg.timestamp)
            put("edited", msg.edited)
            if (curUserAvatar.isNotEmpty()) put("avatar", curUserAvatar)
            if (currentReply != null) {
                put("replyTo", JSONObject().apply {
                    put("id", currentReply.id)
                    put("username", currentReply.username)
                    put("text", currentReply.text)
                })
            }
            if (media != null) {
                put("media", JSONObject().apply {
                    put("type", media.type)
                    put("url", media.url)
                    media.name?.let { put("name", it) }
                    media.size?.let { put("size", it) }
                    media.duration?.let { put("duration", it) }
                    media.isGif?.let { put("isGif", it) }
                })
            }
        }.toString()
    }

    private fun sendNtfyPushAlert(
        config: AppConfig,
        sender: String,
        target: String,
        targetType: String,
        messageText: String
    ) {
        try {
            val baseUrl = config.ntfyUrl.trim().trimEnd('/')
            val topic = config.ntfyTopic.trim().trimStart('/')
            val pushUrl = "$baseUrl/$topic"

            val title = if (targetType == "channel") "#$target • $sender" else sender
            val payload = "$sender: $messageText"

            val mediaType = "text/plain; charset=utf-8".toMediaType()
            val requestBody = payload.toRequestBody(mediaType)

            val reqBuilder = okhttp3.Request.Builder()
                .url(pushUrl)
                .post(requestBody)
                .header("Title", title)
                .header("Priority", "high")
                .header("Tags", "speech_balloon")

            if (config.ntfyUsername.isNotBlank() && config.ntfyPassword.isNotBlank()) {
                reqBuilder.header("Authorization", okhttp3.Credentials.basic(config.ntfyUsername, config.ntfyPassword))
            }

            val client = okhttp3.OkHttpClient.Builder()
                .connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
                .build()

            client.newCall(reqBuilder.build()).execute().close()
        } catch (e: Exception) {
            Log.w("MainViewModel", "Could not send ntfy push alert: ${e.message}")
        }
    }

    fun editMessage(msgId: String, newText: String) {
        val target = _activeChatTarget.value ?: return
        val normalizedText = com.example.ui.components.cleanOutgoingMessageText(newText)
        val list = _chatMessagesCache[target.id]
        if (list != null) {
            synchronized(list) {
                val idx = list.indexOfFirst { it.id == msgId }
                if (idx != -1) {
                    list[idx] = list[idx].copy(message = normalizedText, edited = true)
                }
            }
        }
        val updated = _currentMessages.value.map { m ->
            if (m.id == msgId) m.copy(message = normalizedText, edited = true) else m
        }
        _currentMessages.value = updated

        viewModelScope.launch(Dispatchers.IO) {
            mqttManager.publishEdit(target.id, msgId, normalizedText)
        }
        scheduleWebDavPersist(target.id, target.type, delayMs = 3000L)
    }

    fun deleteMessage(msgId: String) {
        val target = _activeChatTarget.value ?: return
        val list = _chatMessagesCache[target.id]
        if (list != null) {
            synchronized(list) {
                list.removeAll { it.id == msgId }
            }
        }
        val updated = _currentMessages.value.filter { it.id != msgId }
        _currentMessages.value = updated
        globalAudioPlayer.setPlaylist(updated)

        viewModelScope.launch(Dispatchers.IO) {
            mqttManager.publishDelete(target.id, msgId)
        }
        scheduleWebDavPersist(target.id, target.type, delayMs = 3000L)
    }

    fun uploadAndSendMedia(uri: Uri, mimeType: String?, filename: String?) {
        val target = _activeChatTarget.value ?: return
        val cleanMime = (mimeType ?: "application/octet-stream").lowercase()
        val fname = filename ?: "attachment_${System.currentTimeMillis()}"

        val isAudio = cleanMime.startsWith("audio/") || listOf("mp3", "m4a", "ogg", "opus", "webm", "aac", "wav").any { fname.endsWith(".$it", ignoreCase = true) }
        val isImage = cleanMime.startsWith("image/") || listOf("jpg", "jpeg", "png", "webp", "gif").any { fname.endsWith(".$it", ignoreCase = true) }
        val isVideo = cleanMime.startsWith("video/") || listOf("mp4", "webm", "mkv", "mov").any { fname.endsWith(".$it", ignoreCase = true) }

        val type = when {
            isAudio -> "voice"
            isImage -> "image"
            isVideo -> "video"
            else -> "file"
        }

        val action = if (isAudio) "sending_audio" else "sending_file"
        _uploadStatus.value = if (isAudio) "Enviando audio..." else "Enviando archivo..."
        publishTyping(true, action = action)

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val inputStream = app.contentResolver.openInputStream(uri) ?: return@launch
                val ext = fname.substringAfterLast('.', if (type == "voice") "ogg" else "bin")
                val serverName = "att_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}.$ext"
                val uploadedUrl = webDavClient.uploadFromStream(inputStream, serverName, cleanMime, isAudio)

                if (uploadedUrl != null) {
                    val media = MediaAttachment(
                        type = type,
                        url = uploadedUrl,
                        name = fname,
                        size = null
                    )
                    sendMessage("", media)
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Error uploading file", e)
            } finally {
                _uploadStatus.value = null
                publishTyping(false, action = "idle")
            }
        }
    }

    fun sendVoiceNote(file: File) {
        val target = _activeChatTarget.value ?: return
        _uploadStatus.value = "Enviando audio..."
        publishTyping(true, action = "sending_audio")

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val ext = file.extension.lowercase().ifBlank { "ogg" }
                val isOpusOgg = ext == "ogg" || ext == "opus"
                val finalExt = if (isOpusOgg) "ogg" else ext
                val mimeType = if (isOpusOgg) "audio/ogg" else "audio/mp4"

                val serverName = "voice_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}.$finalExt"
                val cacheDir = File(app.cacheDir, "audio_cache").apply { mkdirs() }
                val cachedFile = File(cacheDir, serverName)
                file.copyTo(cachedFile, overwrite = true)

                val uploadedUrl = webDavClient.uploadBytes(cachedFile.readBytes(), serverName, mimeType, true)
                file.delete()
                if (uploadedUrl != null) {
                    val media = MediaAttachment(
                        type = "voice",
                        url = uploadedUrl,
                        name = serverName
                    )
                    sendMessage("", media)
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Error uploading voice note", e)
            } finally {
                _uploadStatus.value = null
                publishTyping(false, action = "idle")
            }
        }
    }

    fun onTypingChanged(text: String) {
        val curUser = currentUserFlow.value?.username ?: return
        val target = _activeChatTarget.value?.id ?: return
        val isTyping = text.isNotBlank()

        if (!isTyping) {
            typingJob?.cancel()
            lastTypingPublishTime = 0L
            mqttManager.publishTyping(curUser, target, false, action = "idle")
            return
        }

        val now = System.currentTimeMillis()
        if (now - lastTypingPublishTime > 2500L) {
            lastTypingPublishTime = now
            mqttManager.publishTyping(curUser, target, true, action = "typing")
        }

        typingJob?.cancel()
        typingJob = viewModelScope.launch {
            delay(3000)
            mqttManager.publishTyping(curUser, target, false, action = "idle")
            lastTypingPublishTime = 0L
        }
    }

    fun publishTyping(isTyping: Boolean, action: String = "typing") {
        val curUser = currentUserFlow.value?.username ?: return
        val target = _activeChatTarget.value?.id ?: return
        typingJob?.cancel()
        lastTypingPublishTime = if (isTyping) System.currentTimeMillis() else 0L
        mqttManager.publishTyping(curUser, target, isTyping, action = action)
    }

    private fun handleMqttEvent(event: MqttIncomingEvent) {
        val target = _activeChatTarget.value
        val config = configFlow.value
        val rawTopic = event.topic.trim().trim('/')
        val cleanPrefix = config.mqttTopic.trim().trim('/')

        val subTopic = when {
            cleanPrefix.isNotEmpty() && rawTopic.startsWith(cleanPrefix) -> {
                rawTopic.removePrefix(cleanPrefix).trim('/')
            }
            rawTopic.startsWith("wdmsg/") -> {
                rawTopic.removePrefix("wdmsg/").trim('/')
            }
            rawTopic.contains("/wdmsg/") -> {
                rawTopic.substringAfter("/wdmsg/").trim('/')
            }
            else -> rawTopic
        }

        if (subTopic.isEmpty() || subTopic.startsWith("presence") || subTopic.startsWith("typing") || subTopic.startsWith("status")) {
            return
        }

        val cleanTargetId = subTopic
            .removeSuffix("/seen")
            .removeSuffix("/listened")
            .removeSuffix("/edit")
            .removeSuffix("/delete")
            .trim('/')

        try {
            if (subTopic.endsWith("/seen")) {
                val j = JSONObject(event.payload)
                val postId = j.optString("postId")
                val username = j.optString("username")
                val list = _chatMessagesCache[cleanTargetId]
                if (list != null) {
                    synchronized(list) {
                        val idx = list.indexOfFirst { it.id == postId }
                        if (idx != -1 && !list[idx].seenBy.contains(username)) {
                            list[idx] = list[idx].copy(seenBy = list[idx].seenBy + username)
                        }
                    }
                }
                if (target != null && (target.id == cleanTargetId || target.id == subTopic)) {
                    _currentMessages.value = _currentMessages.value.map { m ->
                        if (m.id == postId && !m.seenBy.contains(username)) {
                            m.copy(seenBy = m.seenBy + username)
                        } else m
                    }
                }
                return
            }

            if (subTopic.endsWith("/listened")) {
                val j = JSONObject(event.payload)
                val postId = j.optString("postId")
                val username = j.optString("username")
                val list = _chatMessagesCache[cleanTargetId]
                if (list != null) {
                    synchronized(list) {
                        val idx = list.indexOfFirst { it.id == postId }
                        if (idx != -1 && !list[idx].listenedBy.contains(username)) {
                            list[idx] = list[idx].copy(listenedBy = list[idx].listenedBy + username)
                        }
                    }
                }
                if (target != null && (target.id == cleanTargetId || target.id == subTopic)) {
                    _currentMessages.value = _currentMessages.value.map { m ->
                        if (m.id == postId && !m.listenedBy.contains(username)) {
                            m.copy(listenedBy = m.listenedBy + username)
                        } else m
                    }
                }
                return
            }

            if (subTopic.endsWith("/edit")) {
                val j = JSONObject(event.payload)
                val id = j.optString("id")
                val newText = j.optString("newText")
                val list = _chatMessagesCache[cleanTargetId]
                if (list != null) {
                    synchronized(list) {
                        val idx = list.indexOfFirst { it.id == id }
                        if (idx != -1) {
                            list[idx] = list[idx].copy(message = newText, edited = true)
                        }
                    }
                }
                if (target != null && (target.id == cleanTargetId || target.id == subTopic)) {
                    _currentMessages.value = _currentMessages.value.map { m ->
                        if (m.id == id) m.copy(message = newText, edited = true) else m
                    }
                }
                return
            }

            if (subTopic.endsWith("/delete")) {
                val j = JSONObject(event.payload)
                val id = j.optString("id")
                val list = _chatMessagesCache[cleanTargetId]
                if (list != null) {
                    synchronized(list) {
                        list.removeAll { it.id == id }
                    }
                }
                if (target != null && (target.id == cleanTargetId || target.id == subTopic)) {
                    _currentMessages.value = _currentMessages.value.filter { it.id != id }
                    globalAudioPlayer.setPlaylist(_currentMessages.value)
                }
                return
            }

            // Normal incoming message payload
            val j = JSONObject(event.payload)
            val msgId = j.optString("id")
            if (msgId.isNotEmpty()) {
                var media: MediaAttachment? = null
                if (j.has("media") && !j.isNull("media")) {
                    val mObj = j.getJSONObject("media")
                    media = MediaAttachment(
                        type = mObj.optString("type"),
                        url = mObj.optString("url"),
                        name = mObj.optString("name", null),
                        size = if (mObj.has("size")) mObj.optLong("size") else null,
                        duration = if (mObj.has("duration")) mObj.optInt("duration") else null,
                        isGif = mObj.optBoolean("isGif", mObj.optString("type") == "gif" || mObj.optString("url").contains("/gifs/"))
                    )
                }
                var replyTo: ReplyInfo? = null
                if (j.has("replyTo") && !j.isNull("replyTo")) {
                    val rObj = j.getJSONObject("replyTo")
                    replyTo = ReplyInfo(
                        id = rObj.optString("id", ""),
                        username = rObj.optString("username", ""),
                        text = rObj.optString("text", "")
                    )
                }
                val msg = ChatMessage(
                    id = msgId,
                    username = j.optString("username"),
                    message = j.optString("message"),
                    time = j.optString("time"),
                    timestamp = j.optString("timestamp"),
                    media = media,
                    replyTo = replyTo
                )

                // Always cache message in memory for target
                val list = _chatMessagesCache.getOrPut(cleanTargetId) { mutableListOf() }
                var isNew = false
                synchronized(list) {
                    if (list.none { it.id == msgId }) {
                        list.add(msg)
                        isNew = true
                    }
                }

                if (target != null && (cleanTargetId == target.id || subTopic == target.id)) {
                    if (_currentMessages.value.none { it.id == msgId }) {
                        _currentMessages.value = _currentMessages.value + msg
                        globalAudioPlayer.setPlaylist(_currentMessages.value)

                        // Auto mark seen
                        val curUser = currentUserFlow.value?.username
                        if (curUser != null && msg.username != curUser) {
                            mqttManager.publishSeen(target.id, msg.id, curUser)
                        }
                    }
                }

                // Instantly update target preview in memory without hammering WebDAV
                updateTargetPreviewInMemory(cleanTargetId, msg)
            }
        } catch (e: Exception) {
            Log.e("MainViewModel", "Error parsing MQTT payload", e)
        }
    }

    private fun updateTargetPreviewInMemory(targetId: String, msg: ChatMessage) {
        val curUser = currentUserFlow.value?.username ?: ""
        val previewText = when {
            msg.message.isNotBlank() -> msg.message
            msg.media?.type == "voice" -> "🎙️ Nota de voz"
            msg.media?.type == "gif" || msg.media?.isGif == true -> "👾 GIF"
            msg.media?.type == "image" -> "📷 Foto"
            msg.media?.type == "video" -> "🎥 Video"
            msg.media?.type == "file" -> "📎 ${msg.media.name ?: "Archivo"}"
            else -> "Mensaje"
        }
        val isCurrentActive = _activeChatTarget.value?.id == targetId
        val msgTs = parseTimestamp(msg.timestamp)

        val currentList = _chatTargets.value.toMutableList()
        val index = currentList.indexOfFirst { it.id == targetId }
        if (index != -1) {
            val old = currentList[index]
            val newUnread = if (isCurrentActive || msg.username == curUser) 0 else old.unreadCount + 1
            currentList[index] = old.copy(
                lastMsg = previewText,
                lastTime = msg.time,
                lastTimestamp = msgTs,
                unreadCount = newUnread
            )
        } else {
            val isChannel = !targetId.contains("_")
            val otherUser = if (!isChannel) {
                targetId.split("_").firstOrNull { it != curUser } ?: msg.username
            } else null
            val title = if (isChannel) {
                if (targetId == "general") "Canal General" else "#$targetId"
            } else (otherUser ?: targetId)
            val otherUserObj = _cachedUsers.value.find { it.username == otherUser }
            val newTarget = ChatTarget(
                id = targetId,
                type = if (isChannel) "channel" else "chat",
                title = title,
                lastMsg = previewText,
                lastTime = msg.time,
                lastTimestamp = msgTs,
                unreadCount = if (isCurrentActive || msg.username == curUser) 0 else 1,
                avatarUrl = otherUserObj?.profileImage,
                otherUser = otherUser
            )
            currentList.add(newTarget)
        }

        currentList.sortWith(
            compareByDescending<ChatTarget> { it.id == "general" }
                .thenByDescending { it.lastTimestamp }
        )
        _chatTargets.value = currentList
    }

    fun playVideoFullScreen(request: VideoPlaybackRequest) {
        viewModelScope.launch {
            if (request.type == "tiktok" && request.directVideoUrl.isNullOrEmpty()) {
                val direct = webDavClient.resolveTikTokDirectVideo(request.url)
                _videoPlaybackRequest.value = request.copy(directVideoUrl = direct)
            } else if (request.type == "twitter" && request.directVideoUrl.isNullOrEmpty()) {
                val meta = webDavClient.resolveTwitterMetadata(request.url)
                _videoPlaybackRequest.value = request.copy(
                    directVideoUrl = meta.directVideoUrl,
                    videoId = meta.videoId ?: request.videoId,
                    title = meta.title.ifBlank { request.title },
                    author = meta.author ?: request.author
                )
            } else if (request.type == "instagram_story") {
                val normalizedUrl = com.example.ui.components.toOgInstagramStoryUrl(request.url)
                _videoPlaybackRequest.value = request.copy(url = normalizedUrl)
                resolveVideoEmbed(normalizedUrl)
            } else {
                _videoPlaybackRequest.value = request
            }
        }
    }

    fun closeVideoFullScreen() {
        _videoPlaybackRequest.value = null
    }

    fun viewImageFullScreen(url: String) {
        _fullScreenImageUrl.value = url
    }

    fun closeImageFullScreen() {
        _fullScreenImageUrl.value = null
    }

    fun performSearch(query: String) {
        _searchQuery.value = query
        if (query.isBlank()) {
            _isSearching.value = false
            _searchResults.value = emptyList()
            return
        }

        _isSearching.value = true
        val curUser = currentUserFlow.value ?: return

        viewModelScope.launch(Dispatchers.IO) {
            val q = query.lowercase().trim()
            val results = mutableListOf<Pair<ChatTarget, ChatMessage>>()

            for (target in _chatTargets.value) {
                val msgs = webDavClient.loadMessages(target.id, target.type)
                msgs.forEach { m ->
                    if (m.message.lowercase().contains(q)) {
                        results.add(target to m)
                    }
                }
            }

            results.sortByDescending { parseTimestamp(it.second.timestamp) }
            _searchResults.value = results
        }
    }

    fun clearSearch() {
        _searchQuery.value = ""
        _isSearching.value = false
        _searchResults.value = emptyList()
    }

    fun createNewChannel(name: String, onComplete: (Boolean) -> Unit) {
        viewModelScope.launch {
            val success = webDavClient.createChannel(name)
            if (success) {
                loadUsersAndInbox()
            }
            onComplete(success)
        }
    }

    fun getUserPresenceInfo(
        username: String,
        lastSeenIso: String? = null,
        presenceInfo: PresenceInfo? = null,
        isMqttConnected: Boolean = isMqttConnectedFlow.value,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<String, String> {
        return getUserPresence(username, lastSeenIso, presenceInfo, isMqttConnected, nowMs)
    }

    private fun getUserPresence(
        username: String,
        lastSeenIso: String?,
        presenceInfo: PresenceInfo? = null,
        isMqttConnected: Boolean = isMqttConnectedFlow.value,
        now: Long = System.currentTimeMillis()
    ): Pair<String, String> {
        val presences = presenceMapFlow.value
        val info = presenceInfo
            ?: presences[username]
            ?: presences.entries.firstOrNull { it.key.equals(username, ignoreCase = true) }?.value

        // Strict MQTT-only online check: requires active local MQTT link, live online flag, and fresh heartbeat/query
        if (isMqttConnected && info?.isOnline == true && info.lastSeen > 0L) {
            val ageMs = now - info.lastSeen
            if (ageMs <= 105_000L) {
                return "online" to "en línea"
            }
        }

        val webDavTs = parseTimestamp(lastSeenIso)
        val mqttTs = info?.lastSeen ?: 0L
        val lastTs = maxOf(mqttTs, webDavTs)

        if (lastTs > 0L) {
            val diffMs = (now - lastTs).coerceAtLeast(0L)
            val diffM = diffMs / 60_000L
            val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
            val lastDate = Date(lastTs)

            return when {
                diffM < 60L -> {
                    val m = diffM.toInt().coerceAtLeast(1)
                    "recent" to if (m == 1) "hace 1 min" else "hace $m min"
                }
                isSameDay(lastTs, now) -> {
                    "offline" to "hoy a las ${timeFormat.format(lastDate)}"
                }
                isYesterday(lastTs, now) -> {
                    "offline" to "ayer a las ${timeFormat.format(lastDate)}"
                }
                else -> {
                    val dateFormat = SimpleDateFormat("dd MMM", Locale.getDefault())
                    "offline" to "el ${dateFormat.format(lastDate)} a las ${timeFormat.format(lastDate)}"
                }
            }
        }
        return "offline" to "desconectado"
    }

    private fun isSameDay(t1: Long, t2: Long): Boolean {
        val cal1 = java.util.Calendar.getInstance().apply { timeInMillis = t1 }
        val cal2 = java.util.Calendar.getInstance().apply { timeInMillis = t2 }
        return cal1.get(java.util.Calendar.YEAR) == cal2.get(java.util.Calendar.YEAR) &&
                cal1.get(java.util.Calendar.DAY_OF_YEAR) == cal2.get(java.util.Calendar.DAY_OF_YEAR)
    }

    private fun isYesterday(t1: Long, t2: Long): Boolean {
        val cal1 = java.util.Calendar.getInstance().apply { timeInMillis = t1 }
        val cal2 = java.util.Calendar.getInstance().apply { timeInMillis = t2 }
        cal2.add(java.util.Calendar.DAY_OF_YEAR, -1)
        return cal1.get(java.util.Calendar.YEAR) == cal2.get(java.util.Calendar.YEAR) &&
                cal1.get(java.util.Calendar.DAY_OF_YEAR) == cal2.get(java.util.Calendar.DAY_OF_YEAR)
    }

    private fun parseTimestamp(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        val clean = iso.trim()

        // Check if pure numeric (epoch ms or epoch seconds)
        clean.toLongOrNull()?.let { num ->
            return if (num < 10_000_000_000L) num * 1000L else num
        }

        // Try standard ISO-8601 with UTC timezone
        val patterns = arrayOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy-MM-dd"
        )

        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US)
                if (p.contains("'Z'")) {
                    sdf.timeZone = java.util.TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(clean)
                if (parsed != null && parsed.time > 0) {
                    return parsed.time
                }
            } catch (_: Exception) {}
        }
        return 0L
    }

    override fun onCleared() {
        super.onCleared()
        val prev = _activeChatTarget.value
        if (prev != null) {
            flushWebDavPersist(prev.id, prev.type)
        }
        globalAudioPlayer.stop()
        WdmsgPresenceService.activeChatTarget = null
    }
}
