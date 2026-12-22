package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.model.AppConfig
import com.example.model.ChatMessage
import com.example.model.MediaAttachment
import com.example.model.User
import com.example.model.VideoEmbedInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit

class WebDavClient(
    private val context: Context,
    private val settingsRepository: SettingsRepository
) {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor { chain ->
            val original = chain.request()
            val currentUser = settingsRepository.currentUserFlow.value
            val user = if (config.webDavUsername.trim().isNotEmpty()) config.webDavUsername.trim() else currentUser?.username?.trim() ?: ""
            val pass = if (config.webDavPassword.isNotEmpty()) config.webDavPassword else currentUser?.password ?: ""
            val reqBuilder = original.newBuilder()

            // Only add Basic Auth credentials to WebDAV server requests
            val reqUrl = original.url.toString()
            val webDavBase = config.webDavBaseUrl.trim()
            val isWebDav = try {
                val reqHost = original.url.host
                val baseHost = Uri.parse(webDavBase).host
                baseHost != null && (reqHost.equals(baseHost, ignoreCase = true) || reqUrl.startsWith(webDavBase))
            } catch (_: Exception) {
                reqUrl.startsWith(webDavBase)
            }

            if (isWebDav && user.isNotEmpty() && original.header("Authorization") == null) {
                reqBuilder.header("Authorization", Credentials.basic(user, pass))
            }
            chain.proceed(reqBuilder.build())
        }
        .build()

    val config: AppConfig
        get() = settingsRepository.configFlow.value

    suspend fun downloadBytes(url: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val target = buildUrl(url)
            val request = Request.Builder()
                .url(target)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.bytes() else null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun testConnection(targetUrl: String, username: String, password: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = if (targetUrl.startsWith("http://") || targetUrl.startsWith("https://")) targetUrl else "http://$targetUrl"
            val sep = if (cleanUrl.contains("?")) "&" else "?"
            val cacheBusted = "$cleanUrl${sep}_nc=${System.currentTimeMillis()}"
            val reqBuilder = Request.Builder()
                .url(cacheBusted)
                .header("Cache-Control", "no-cache, no-store")
                .get()
            if (username.trim().isNotEmpty()) {
                reqBuilder.header("Authorization", Credentials.basic(username.trim(), password))
            }
            client.newCall(reqBuilder.build()).execute().use { response ->
                if (response.isSuccessful || response.code in 200..399) {
                    Result.success("Conexión exitosa a WebDAV (HTTP ${response.code})")
                } else if (response.code == 401 || response.code == 403) {
                    Result.failure(Exception("Error de autenticación WebDAV (HTTP ${response.code}): Usuario o contraseña incorrectos"))
                } else {
                    Result.failure(Exception("Respuesta WebDAV: HTTP ${response.code}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(Exception("No se pudo conectar al servidor: ${e.localizedMessage ?: e.message}"))
        }
    }

    private fun buildUrl(pathOrUrl: String): String {
        return if (pathOrUrl.startsWith("http://") || pathOrUrl.startsWith("https://")) {
            pathOrUrl
        } else {
            val base = config.webDavBaseUrl.trimEnd('/')
            val cleanPath = pathOrUrl.trimStart('/')
            "$base/$cleanPath"
        }
    }

    suspend fun getRaw(url: String): String? = withContext(Dispatchers.IO) {
        try {
            val target = buildUrl(url)
            val sep = if (target.contains("?")) "&" else "?"
            val cacheBusted = "$target${sep}_nc=${System.currentTimeMillis()}"
            val request = Request.Builder()
                .url(cacheBusted)
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun putJSON(url: String, jsonString: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val target = buildUrl(url)
            val body = jsonString.toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(target)
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .put(body)
                .build()
            client.newCall(request).execute().use { it.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    private val verifiedDirs = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    suspend fun requestMethod(method: String, url: String, body: RequestBody? = null, headers: Map<String, String> = emptyMap()): Int = withContext(Dispatchers.IO) {
        try {
            val target = buildUrl(url)
            val reqBuilder = Request.Builder().url(target)
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            reqBuilder.method(method, body)
            client.newCall(reqBuilder.build()).execute().use { it.code }
        } catch (_: Exception) {
            500
        }
    }

    suspend fun ensureDir(path: String) = withContext(Dispatchers.IO) {
        try {
            val fullUrl = buildUrl(path)
            if (verifiedDirs.contains(fullUrl)) return@withContext

            val uri = Uri.parse(fullUrl)
            val pathSegments = uri.pathSegments ?: emptyList()
            var current = "/"
            for (segment in pathSegments) {
                current += "$segment/"
                val checkUrl = "${uri.scheme}://${uri.authority}$current"
                if (!verifiedDirs.contains(checkUrl)) {
                    val code = requestMethod("PROPFIND", checkUrl, null, mapOf("Depth" to "0"))
                    if (code == 404) {
                        requestMethod("MKCOL", checkUrl)
                    }
                    verifiedDirs.add(checkUrl)
                }
            }
            verifiedDirs.add(fullUrl)
        } catch (_: Exception) {}
    }

    suspend fun initDirs() {
        ensureDir(config.webDavBaseUrl)
        ensureDir("${config.webDavBaseUrl}users/")
        ensureDir(config.channelsPath)
        ensureDir(config.chatsPath)
        ensureDir(config.historialPath)
        ensureDir(config.mediaPath)
        ensureDir(config.audioPath)
        ensureDir(config.gifsPath)
    }

    // --- User & Auth Operations ---

    suspend fun getUsers(): List<User> = withContext(Dispatchers.IO) {
        val json = getRaw(config.usersFile) ?: return@withContext emptyList()
        val list = mutableListOf<User>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val favList = mutableListOf<String>()
                if (obj.has("favoriteGifs")) {
                    val fArr = obj.optJSONArray("favoriteGifs")
                    if (fArr != null) {
                        for (k in 0 until fArr.length()) {
                            favList.add(fArr.getString(k))
                        }
                    }
                }
                list.add(
                    User(
                        username = obj.optString("username", ""),
                        password = obj.optString("password", ""),
                        profileImage = obj.optString("profileImage", ""),
                        createdAt = obj.optString("createdAt", ""),
                        lastSeen = obj.optString("lastSeen", ""),
                        favoriteGifs = favList
                    )
                )
            }
        } catch (_: Exception) {}
        list
    }

    suspend fun saveUsers(users: List<User>): Boolean = withContext(Dispatchers.IO) {
        val arr = JSONArray()
        users.forEach { u ->
            val obj = JSONObject().apply {
                put("username", u.username)
                put("password", u.password)
                put("profileImage", u.profileImage ?: "")
                put("createdAt", u.createdAt ?: "")
                put("lastSeen", u.lastSeen ?: "")
                val favArr = JSONArray()
                u.favoriteGifs.forEach { favArr.put(it) }
                put("favoriteGifs", favArr)
            }
            arr.put(obj)
        }
        putJSON(config.usersFile, arr.toString(2))
    }

    suspend fun login(u: String, p: String): Result<User> = withContext(Dispatchers.IO) {
        val users = getUsers().toMutableList()
        val user = users.find { it.username.equals(u, ignoreCase = true) }
        if (user == null) {
            return@withContext Result.failure(Exception("El usuario no existe."))
        }
        if (user.password != p) {
            return@withContext Result.failure(Exception("Contraseña incorrecta."))
        }
        val nowIso = formatUtcIso(Date())
        user.lastSeen = nowIso
        saveUsers(users)
        settingsRepository.saveUser(user)
        Result.success(user)
    }

    suspend fun register(u: String, p: String, img: String): Result<User> = withContext(Dispatchers.IO) {
        initDirs()
        val users = getUsers().toMutableList()
        if (users.any { it.username.equals(u, ignoreCase = true) }) {
            return@withContext Result.failure(Exception("El usuario ya existe."))
        }
        val nowIso = formatUtcIso(Date())
        val newUser = User(
            username = u,
            password = p,
            profileImage = img,
            createdAt = nowIso,
            lastSeen = nowIso,
            favoriteGifs = emptyList()
        )
        users.add(newUser)
        saveUsers(users)
        settingsRepository.saveUser(newUser)
        Result.success(newUser)
    }

    suspend fun updateLastSeen(username: String) = withContext(Dispatchers.IO) {
        try {
            val users = getUsers().toMutableList()
            val user = users.find { it.username.equals(username, ignoreCase = true) }
            if (user != null) {
                user.lastSeen = formatUtcIso(Date())
                saveUsers(users)
            }
        } catch (_: Exception) {}
    }

    private fun formatUtcIso(date: Date): String {
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(date)
    }

    // --- Channels & Chats Operations ---

    fun getTargetFilePath(target: String, type: String): String {
        return if (type == "chat") {
            "${config.chatsPath}$target.json"
        } else {
            "${config.channelsPath}$target.json"
        }
    }

    suspend fun loadMessages(target: String, type: String): List<ChatMessage> = withContext(Dispatchers.IO) {
        val fileUrl = getTargetFilePath(target, type)
        val json = getRaw(fileUrl) ?: return@withContext emptyList()
        val list = mutableListOf<ChatMessage>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                var media: MediaAttachment? = null
                if (obj.has("media") && !obj.isNull("media")) {
                    val mObj = obj.getJSONObject("media")
                    media = MediaAttachment(
                        type = mObj.optString("type", ""),
                        url = mObj.optString("url", ""),
                        name = if (mObj.has("name")) mObj.optString("name") else null,
                        size = if (mObj.has("size")) mObj.optLong("size") else null,
                        duration = if (mObj.has("duration")) mObj.optInt("duration") else null,
                        isGif = mObj.optBoolean("isGif", mObj.optString("type") == "gif" || mObj.optString("url").contains("/gifs/"))
                    )
                }
                var replyTo: com.example.model.ReplyInfo? = null
                if (obj.has("replyTo") && !obj.isNull("replyTo")) {
                    val rObj = obj.getJSONObject("replyTo")
                    replyTo = com.example.model.ReplyInfo(
                        id = rObj.optString("id", ""),
                        username = rObj.optString("username", ""),
                        text = rObj.optString("text", "")
                    )
                }
                val seenList = mutableListOf<String>()
                if (obj.has("seenBy")) {
                    val sArr = obj.getJSONArray("seenBy")
                    for (j in 0 until sArr.length()) seenList.add(sArr.getString(j))
                }
                val listenedList = mutableListOf<String>()
                if (obj.has("listenedBy")) {
                    val lArr = obj.getJSONArray("listenedBy")
                    for (k in 0 until lArr.length()) listenedList.add(lArr.getString(k))
                }
                list.add(
                    ChatMessage(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        username = obj.optString("username", ""),
                        message = obj.optString("message", ""),
                        time = obj.optString("time", ""),
                        timestamp = obj.optString("timestamp", ""),
                        media = media,
                        replyTo = replyTo,
                        seenBy = seenList,
                        listenedBy = listenedList,
                        edited = obj.optBoolean("edited", false)
                    )
                )
            }
        } catch (_: Exception) {}
        list
    }

    suspend fun saveMessagesDirect(messages: List<ChatMessage>, target: String, type: String): Boolean = withContext(Dispatchers.IO) {
        val fileUrl = getTargetFilePath(target, type)
        val arr = serializeMessages(messages)
        val ok = putJSON(fileUrl, arr.toString(2))

        // Save last message to historial log by day
        val lastMsg = messages.lastOrNull()
        if (lastMsg != null) {
            try {
                val day = if (lastMsg.timestamp.length >= 10) lastMsg.timestamp.substring(0, 10) else "general"
                val histUrl = "${config.historialPath}${target}_log_$day.json"
                val histRaw = getRaw(histUrl)
                val histArr = if (histRaw != null) JSONArray(histRaw) else JSONArray()
                var alreadyHas = false
                for (i in 0 until histArr.length()) {
                    if (histArr.optJSONObject(i)?.optString("id") == lastMsg.id) {
                        alreadyHas = true
                        break
                    }
                }
                if (!alreadyHas) {
                    histArr.put(serializeMessage(lastMsg))
                    putJSON(histUrl, histArr.toString(2))
                }
            } catch (_: Exception) {}
        }
        ok
    }

    suspend fun saveMessage(msg: ChatMessage, target: String, type: String): Boolean = withContext(Dispatchers.IO) {
        val fileUrl = getTargetFilePath(target, type)
        val currentMsgs = loadMessages(target, type).toMutableList()
        currentMsgs.add(msg)
        val arr = serializeMessages(currentMsgs)
        val ok = putJSON(fileUrl, arr.toString(2))

        // Also save to historial log by day
        try {
            val day = if (msg.timestamp.length >= 10) msg.timestamp.substring(0, 10) else "general"
            val histUrl = "${config.historialPath}${target}_log_$day.json"
            val histRaw = getRaw(histUrl)
            val histArr = if (histRaw != null) JSONArray(histRaw) else JSONArray()
            histArr.put(serializeMessage(msg))
            putJSON(histUrl, histArr.toString(2))
        } catch (_: Exception) {}

        ok
    }

    suspend fun updateMessage(id: String, newText: String, target: String, type: String): Boolean = withContext(Dispatchers.IO) {
        val fileUrl = getTargetFilePath(target, type)
        val currentMsgs = loadMessages(target, type).toMutableList()
        var changed = false
        val updated = currentMsgs.map { m ->
            if (m.id == id) {
                changed = true
                m.copy(message = newText, edited = true)
            } else m
        }
        if (changed) {
            putJSON(fileUrl, serializeMessages(updated).toString(2))
        } else false
    }

    suspend fun deleteMessage(id: String, target: String, type: String): Boolean = withContext(Dispatchers.IO) {
        val fileUrl = getTargetFilePath(target, type)
        val currentMsgs = loadMessages(target, type).toMutableList()
        val filtered = currentMsgs.filter { it.id != id }
        if (filtered.size != currentMsgs.size) {
            putJSON(fileUrl, serializeMessages(filtered).toString(2))
        } else false
    }

    suspend fun markAsSeen(postId: String, username: String, target: String, type: String): Boolean = withContext(Dispatchers.IO) {
        val fileUrl = getTargetFilePath(target, type)
        val currentMsgs = loadMessages(target, type).toMutableList()
        var changed = false
        val updated = currentMsgs.map { m ->
            if (m.id == postId && !m.seenBy.contains(username)) {
                changed = true
                m.copy(seenBy = m.seenBy + username)
            } else m
        }
        if (changed) {
            putJSON(fileUrl, serializeMessages(updated).toString(2))
        } else false
    }

    suspend fun markAudioListened(postId: String, username: String, target: String, type: String): Boolean = withContext(Dispatchers.IO) {
        val fileUrl = getTargetFilePath(target, type)
        val currentMsgs = loadMessages(target, type).toMutableList()
        var changed = false
        val updated = currentMsgs.map { m ->
            if (m.id == postId && !m.listenedBy.contains(username)) {
                changed = true
                m.copy(listenedBy = m.listenedBy + username)
            } else m
        }
        if (changed) {
            putJSON(fileUrl, serializeMessages(updated).toString(2))
        } else false
    }

    suspend fun listChannels(): List<String> = withContext(Dispatchers.IO) {
        val channels = mutableListOf("general")
        try {
            val target = buildUrl(config.channelsPath)
            val request = Request.Builder()
                .url(target)
                .method("PROPFIND", null)
                .header("Depth", "1")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val xml = response.body?.string() ?: ""
                    // Extract filenames ending with .json
                    val regex = Regex("""([^/<>\s"]+)\.json""")
                    regex.findAll(xml).forEach { match ->
                        val name = match.groupValues[1]
                        if (name.isNotEmpty() && !name.contains(".") && !channels.contains(name)) {
                            channels.add(name)
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        channels
    }

    suspend fun createChannel(channelName: String): Boolean = withContext(Dispatchers.IO) {
        val clean = channelName.trim().removePrefix("#").removePrefix("@")
        if (clean.length < 2) return@withContext false
        val fileUrl = "${config.channelsPath}$clean.json"
        putJSON(fileUrl, "[]")
    }

    // --- Media Upload ---

    suspend fun uploadBytes(bytes: ByteArray, filename: String, mimeType: String, isAudio: Boolean): String? = withContext(Dispatchers.IO) {
        try {
            val folder = if (isAudio) config.audioPath else config.mediaPath
            ensureDir(folder)
            val targetUrl = "$folder$filename"
            val body = bytes.toRequestBody(mimeType.toMediaType())
            val request = Request.Builder()
                .url(targetUrl)
                .put(body)
                .build()
            client.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) targetUrl else null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun uploadFromStream(stream: InputStream, filename: String, mimeType: String, isAudio: Boolean): String? = withContext(Dispatchers.IO) {
        try {
            val bytes = stream.readBytes()
            uploadBytes(bytes, filename, mimeType, isAudio)
        } catch (_: Exception) {
            null
        }
    }

    // --- GIFs Operations ---

    suspend fun listAvailableGifs(): List<String> = withContext(Dispatchers.IO) {
        val gifs = mutableListOf<String>()
        val gifsCacheDir = File(context.cacheDir, "gifs").apply { mkdirs() }
        val mediaExts = listOf("gif", "mp4", "webm", "mov", "m4v", "ogv", "mkv", "avi", "webp", "png", "jpg", "jpeg")
        val remoteFiles = mutableListOf<Pair<String, String>>() // filename, fullUrl

        try {
            val target = buildUrl(config.gifsPath)
            val request = Request.Builder()
                .url(target)
                .method("PROPFIND", null)
                .header("Depth", "1")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val xml = response.body?.string() ?: ""
                    val hrefRegex = Regex("""<[^:>]*:?href[^>]*>([^<]+)</[^:>]*:?href>""", RegexOption.IGNORE_CASE)
                    hrefRegex.findAll(xml).forEach { match ->
                        var path = match.groupValues[1].trim()
                        try {
                            path = java.net.URLDecoder.decode(path, "UTF-8")
                        } catch (_: Exception) {}
                        val filename = path.split('/').filter { it.isNotBlank() }.lastOrNull() ?: ""
                        val ext = filename.substringAfterLast('.', "").lowercase()
                        if (filename.isNotEmpty() && mediaExts.contains(ext)) {
                            val fullUrl = if (path.startsWith("http://") || path.startsWith("https://")) {
                                path
                            } else {
                                "${config.gifsPath.trimEnd('/')}/$filename"
                            }
                            if (!remoteFiles.any { it.first == filename }) {
                                remoteFiles.add(filename to fullUrl)
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        // Download missing GIFs to local cache
        for ((filename, fullUrl) in remoteFiles) {
            val localFile = File(gifsCacheDir, filename)
            if (!localFile.exists() || localFile.length() == 0L) {
                try {
                    val downloadUrl = buildUrl(fullUrl)
                    val downloadReq = Request.Builder().url(downloadUrl).get().build()
                    client.newCall(downloadReq).execute().use { dlResp ->
                        if (dlResp.isSuccessful) {
                            val bytes = dlResp.body?.bytes()
                            if (bytes != null && bytes.isNotEmpty()) {
                                val tempFile = File(gifsCacheDir, "$filename.tmp")
                                tempFile.writeBytes(bytes)
                                tempFile.renameTo(localFile)
                            }
                        }
                    }
                } catch (_: Exception) {}
            }

            if (localFile.exists() && localFile.length() > 0L) {
                if (!gifs.contains(localFile.absolutePath)) {
                    gifs.add(localFile.absolutePath)
                }
            } else {
                if (!gifs.contains(fullUrl)) {
                    gifs.add(fullUrl)
                }
            }
        }

        // Include any locally cached gif files even if offline or not in propfind
        if (gifsCacheDir.exists()) {
            gifsCacheDir.listFiles()?.forEach { file ->
                if (file.isFile && file.length() > 0L && !file.name.endsWith(".tmp")) {
                    val ext = file.extension.lowercase()
                    if (mediaExts.contains(ext) && !gifs.contains(file.absolutePath)) {
                        gifs.add(file.absolutePath)
                    }
                }
            }
        }

        gifs
    }

    // --- JSON Serialization Helpers ---

    private fun serializeMessage(msg: ChatMessage): JSONObject {
        return JSONObject().apply {
            put("id", msg.id)
            put("username", msg.username)
            put("message", msg.message)
            put("time", msg.time)
            put("timestamp", msg.timestamp)
            put("edited", msg.edited)
            if (msg.replyTo != null) {
                put("replyTo", JSONObject().apply {
                    put("id", msg.replyTo.id)
                    put("username", msg.replyTo.username)
                    put("text", msg.replyTo.text)
                })
            }
            if (msg.media != null) {
                put("media", JSONObject().apply {
                    put("type", msg.media.type)
                    put("url", msg.media.url)
                    msg.media.name?.let { put("name", it) }
                    msg.media.size?.let { put("size", it) }
                    msg.media.duration?.let { put("duration", it) }
                    msg.media.isGif?.let { put("isGif", it) }
                })
            }
            val sArr = JSONArray()
            msg.seenBy.forEach { sArr.put(it) }
            put("seenBy", sArr)

            val lArr = JSONArray()
            msg.listenedBy.forEach { lArr.put(it) }
            put("listenedBy", lArr)
        }
    }

    private fun serializeMessages(list: List<ChatMessage>): JSONArray {
        val arr = JSONArray()
        list.forEach { arr.put(serializeMessage(it)) }
        return arr
    }

    // --- Video & Embed Resolvers ---

    suspend fun resolveTikTokMetadata(tiktokUrl: String): VideoEmbedInfo = withContext(Dispatchers.IO) {
        var thumb: String? = null
        var directVideo: String? = null
        var title = "TikTok Video"
        var author: String? = null

        // 1. Try TikTok official oEmbed API
        try {
            val oembedUrl = "https://www.tiktok.com/oembed?url=" + URLEncoder.encode(tiktokUrl, "UTF-8")
            val req = Request.Builder().url(oembedUrl).header("User-Agent", "Mozilla/5.0").build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string() ?: ""
                    val json = JSONObject(body)
                    thumb = json.optString("thumbnail_url").takeIf { it.isNotBlank() }
                    json.optString("title").takeIf { it.isNotBlank() }?.let { title = it }
                    json.optString("author_name").takeIf { it.isNotBlank() }?.let { author = it }
                }
            }
        } catch (_: Exception) {}

        // 2. Try TikWM API for thumbnail and direct MP4 play URL
        if (thumb.isNullOrEmpty() || directVideo.isNullOrEmpty()) {
            try {
                val tikwmApi = "https://www.tikwm.com/api/?url=" + URLEncoder.encode(tiktokUrl, "UTF-8") + "&hd=1"
                val req = Request.Builder().url(tikwmApi).header("User-Agent", "Mozilla/5.0").build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val raw = resp.body?.string() ?: ""
                        val json = JSONObject(raw)
                        if (json.optInt("code") == 0) {
                            val data = json.optJSONObject("data")
                            if (thumb.isNullOrEmpty()) {
                                thumb = data?.optString("cover")?.takeIf { it.isNotBlank() }
                                    ?: data?.optString("origin_cover")?.takeIf { it.isNotBlank() }
                            }
                            if (title == "TikTok Video") {
                                data?.optString("title")?.takeIf { it.isNotBlank() }?.let { title = it }
                            }
                            if (author.isNullOrEmpty()) {
                                data?.optJSONObject("author")?.optString("nickname")?.takeIf { it.isNotBlank() }?.let { author = it }
                            }
                            val play = data?.optString("hdplay")?.takeIf { it.isNotBlank() }
                                ?: data?.optString("play")?.takeIf { it.isNotBlank() }
                            if (!play.isNullOrEmpty()) {
                                directVideo = if (play.startsWith("/")) "https://www.tikwm.com$play" else play
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        // 3. Try Proxy fallback if still empty
        if (thumb.isNullOrEmpty() && config.proxyUrl.isNotBlank()) {
            try {
                val proxied = "${config.proxyUrl}${URLEncoder.encode("https://www.tiktok.com/oembed?url=$tiktokUrl", "UTF-8")}"
                val req = Request.Builder().url(proxied).build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val raw = resp.body?.string() ?: ""
                        val contentJson = if (raw.startsWith("{") && JSONObject(raw).has("contents")) {
                            JSONObject(raw).getString("contents")
                        } else raw
                        val json = JSONObject(contentJson)
                        thumb = json.optString("thumbnail_url").takeIf { it.isNotBlank() }
                    }
                }
            } catch (_: Exception) {}
        }

        VideoEmbedInfo(
            type = "tiktok",
            url = tiktokUrl,
            title = title,
            thumbnailUrl = thumb,
            directVideoUrl = directVideo,
            author = author
        )
    }

    suspend fun resolveTwitterMetadata(twitterUrl: String): VideoEmbedInfo = withContext(Dispatchers.IO) {
        var thumb: String? = null
        var directVideo: String? = null
        var title = "Video de 𝕏"
        var author: String? = null
        var tweetId: String? = null

        val match = Regex("""(?:twitter|x|fixupx|fxtwitter)\.com/(?:([^/?#]+)/status/|status/)(\d+)""").find(twitterUrl)
        if (match != null) {
            val user = match.groupValues.getOrNull(1)?.ifEmpty { null } ?: "i"
            tweetId = match.groupValues[2]

            // 1. Try FxTwitter API
            val endpoints = listOf(
                "https://api.fxtwitter.com/$user/status/$tweetId",
                "https://api.fxtwitter.com/i/status/$tweetId"
            )

            for (targetApi in endpoints) {
                if (!directVideo.isNullOrEmpty() && !thumb.isNullOrEmpty()) break
                try {
                    val req = Request.Builder()
                        .url(targetApi)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string() ?: ""
                            val obj = JSONObject(body)
                            val tweet = obj.optJSONObject("tweet")
                            if (tweet != null) {
                                tweet.optString("text").takeIf { it.isNotBlank() }?.let { title = it }
                                tweet.optJSONObject("author")?.optString("screen_name")?.let { author = it }

                                val media = tweet.optJSONObject("media")
                                val videos = media?.optJSONArray("videos")
                                if (videos != null && videos.length() > 0) {
                                    val v = videos.getJSONObject(0)
                                    directVideo = v.optString("url").takeIf { it.isNotBlank() }
                                    thumb = v.optString("thumbnail_url").takeIf { it.isNotBlank() }
                                }
                                if (thumb.isNullOrEmpty()) {
                                    val photos = media?.optJSONArray("photos")
                                    if (photos != null && photos.length() > 0) {
                                        thumb = photos.getJSONObject(0).optString("url").takeIf { it.isNotBlank() }
                                    }
                                }
                                if (thumb.isNullOrEmpty()) {
                                    thumb = tweet.optJSONObject("author")?.optString("avatar_url")
                                }
                            }
                        }
                    }
                } catch (_: Exception) {}
            }

            // 2. Try proxy fallback if still not found
            if (directVideo.isNullOrEmpty() && config.proxyUrl.isNotBlank()) {
                try {
                    val proxied = "${config.proxyUrl}${URLEncoder.encode("https://api.fxtwitter.com/$user/status/$tweetId", "UTF-8")}"
                    val req = Request.Builder().url(proxied).build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val raw = resp.body?.string() ?: ""
                            val contentJson = if (raw.startsWith("{") && JSONObject(raw).has("contents")) {
                                JSONObject(raw).getString("contents")
                            } else raw
                            val obj = JSONObject(contentJson)
                            val tweet = obj.optJSONObject("tweet")
                            val media = tweet?.optJSONObject("media")
                            val videos = media?.optJSONArray("videos")
                            if (videos != null && videos.length() > 0) {
                                val v = videos.getJSONObject(0)
                                directVideo = v.optString("url").takeIf { it.isNotBlank() }
                                thumb = v.optString("thumbnail_url").takeIf { it.isNotBlank() }
                            }
                        }
                    }
                } catch (_: Exception) {}
            }
        }

        // Fallback direct video URL via FixupX if direct video was not resolved but tweetId exists
        if (directVideo.isNullOrEmpty() && !tweetId.isNullOrEmpty()) {
            val userStr = match?.groupValues?.getOrNull(1)?.ifEmpty { null } ?: "i"
            directVideo = "https://d.fixupx.com/$userStr/status/$tweetId"
        }

        VideoEmbedInfo(
            type = "twitter",
            url = twitterUrl,
            title = title,
            thumbnailUrl = thumb,
            directVideoUrl = directVideo,
            videoId = tweetId,
            author = author
        )
    }

    suspend fun resolveInstagramStoryMetadata(rawUrl: String): VideoEmbedInfo = withContext(Dispatchers.IO) {
        val storyUrl = com.example.ui.components.toOgInstagramStoryUrl(rawUrl)
        val (storyAuthor, storyId) = com.example.ui.components.extractInstagramStoryInfo(storyUrl)
        var thumb: String? = null
        var directVideo: String? = null
        var title = if (!storyAuthor.isNullOrBlank()) "Story de @$storyAuthor" else "Story de Instagram"
        var description: String? = null

        val probeClient = client.newBuilder()
            .callTimeout(6, TimeUnit.SECONDS)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        val userAgents = listOf(
            "TelegramBot (like TwitterBot)",
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        )

        for (ua in userAgents) {
            if (!directVideo.isNullOrEmpty() && !thumb.isNullOrEmpty()) break
            try {
                val req = Request.Builder()
                    .url(storyUrl)
                    .header("User-Agent", ua)
                    .header("Accept", "text/html,application/xhtml+xml,video/*,image/*;q=0.9,*/*;q=0.8")
                    .build()
                probeClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val finalUrl = resp.request.url.toString()
                    val contentType = resp.header("Content-Type")?.lowercase() ?: ""

                    if (contentType.startsWith("video/") ||
                        finalUrl.substringBefore("?").matches(Regex(""".*\.(mp4|m4v|mov|webm)$""", RegexOption.IGNORE_CASE))
                    ) {
                        directVideo = finalUrl
                        return@use
                    }
                    if (contentType.startsWith("image/")) {
                        if (thumb.isNullOrEmpty()) thumb = finalUrl
                        return@use
                    }

                    val html = resp.body?.string() ?: ""
                    if (html.isNotBlank()) {
                        val parsed = parseHtmlMetaTags(html, storyUrl)
                        if (thumb.isNullOrEmpty()) thumb = parsed.thumbnailUrl
                        if (parsed.title.isNotBlank() && !parsed.title.equals("d.oginstagram.com", ignoreCase = true)) {
                            title = parsed.title
                        }
                        if (description.isNullOrEmpty()) description = parsed.description

                        if (directVideo.isNullOrEmpty()) {
                            val videoPatterns = listOf(
                                Regex("""<meta\b[^>]*?\b(?:property|name)\s*=\s*["'](?:og:video:secure_url|og:video:url|og:video|twitter:player:stream)["'][^>]*?\bcontent\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                                Regex("""<meta\b[^>]*?\bcontent\s*=\s*["']([^"']+)["'][^>]*?\b(?:property|name)\s*=\s*["'](?:og:video:secure_url|og:video:url|og:video|twitter:player:stream)["']""", RegexOption.IGNORE_CASE),
                                Regex("""<(?:video|source)\b[^>]*?\bsrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                            )
                            for (pat in videoPatterns) {
                                val candidate = pat.find(html)?.groupValues?.getOrNull(1)?.trim()
                                if (!candidate.isNullOrBlank()) {
                                    val resolved = when {
                                        candidate.startsWith("http://") || candidate.startsWith("https://") -> candidate
                                        candidate.startsWith("//") -> "https:$candidate"
                                        candidate.startsWith("/") -> "https://d.oginstagram.com$candidate"
                                        else -> try { java.net.URI(storyUrl).resolve(candidate).toString() } catch (_: Exception) { candidate }
                                    }
                                    if (!resolved.startsWith("blob:", ignoreCase = true)) {
                                        directVideo = resolved
                                        break
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("WebDavClient", "Failed probing Instagram story ($ua) for $storyUrl: ${e.message}")
            }
        }

        VideoEmbedInfo(
            type = "instagram_story",
            url = storyUrl,
            title = title,
            description = description,
            thumbnailUrl = thumb,
            directVideoUrl = directVideo,
            videoId = storyId,
            author = storyAuthor
        )
    }

    suspend fun resolveVideoEmbedInfo(url: String): VideoEmbedInfo = withContext(Dispatchers.IO) {
        val ytId = com.example.ui.components.extractYouTubeId(url)
        val isTikTok = url.contains("tiktok.com")
        val isTwitter = url.contains("twitter.com") || url.contains("x.com") || url.contains("fixupx.com") || url.contains("fxtwitter.com")
        val isInstagramStory = com.example.ui.components.isInstagramStoryUrl(url)

        if (ytId.isNotEmpty()) {
            VideoEmbedInfo(
                type = "youtube",
                url = url,
                title = "YouTube Video",
                thumbnailUrl = "https://img.youtube.com/vi/$ytId/hqdefault.jpg",
                videoId = ytId
            )
        } else if (isTikTok) {
            resolveTikTokMetadata(url)
        } else if (isTwitter) {
            resolveTwitterMetadata(url)
        } else if (isInstagramStory) {
            resolveInstagramStoryMetadata(url)
        } else {
            resolveGenericUrlMetadata(url)
        }
    }

    suspend fun resolveGenericUrlMetadata(url: String): VideoEmbedInfo = withContext(Dispatchers.IO) {
        val host = try { Uri.parse(url).host ?: url } catch (_: Exception) { url }

        // Fast check if URL is directly pointing to an image
        val isDirectImage = url.matches(Regex(""".*\.(jpg|jpeg|png|webp|gif)(\?.*)?$""", RegexOption.IGNORE_CASE))
        if (isDirectImage) {
            val fileName = url.substringAfterLast('/').substringBefore('?').takeIf { it.isNotBlank() } ?: "Imagen"
            return@withContext VideoEmbedInfo(
                type = "generic",
                url = url,
                title = fileName,
                description = null,
                thumbnailUrl = url
            )
        }

        var htmlContent: String? = null
        val proxy = config.proxyUrl.trim()

        // 1. Fetch HTML using the proxy (default http://192.168.1.116:94/get?url=) with 5s timeout
        if (proxy.isNotEmpty()) {
            try {
                val proxyFullUrl = "$proxy${URLEncoder.encode(url, "UTF-8")}"
                val timeoutClient = client.newBuilder()
                    .callTimeout(5, TimeUnit.SECONDS)
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(5, TimeUnit.SECONDS)
                    .build()
                val req = Request.Builder().url(proxyFullUrl).build()
                timeoutClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string() ?: ""
                        if (body.startsWith("{")) {
                            val json = JSONObject(body)
                            htmlContent = json.optString("contents")
                        } else {
                            htmlContent = body
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("WebDavClient", "Failed proxy fetch for $url: ${e.message}")
            }
        }

        // 2. Fallback to direct HTTP fetch with 5s timeout if proxy failed or returned empty
        if (htmlContent.isNullOrBlank()) {
            try {
                val directClient = client.newBuilder()
                    .callTimeout(5, TimeUnit.SECONDS)
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(5, TimeUnit.SECONDS)
                    .followRedirects(true)
                    .build()
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .build()
                directClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        htmlContent = resp.body?.string()
                    }
                }
            } catch (e: Exception) {
                Log.w("WebDavClient", "Direct fetch failed for $url: ${e.message}")
            }
        }

        if (!htmlContent.isNullOrBlank()) {
            try {
                return@withContext parseHtmlMetaTags(htmlContent!!, url)
            } catch (e: Exception) {
                Log.w("WebDavClient", "Error parsing HTML for $url: ${e.message}")
            }
        }

        VideoEmbedInfo(
            type = "generic",
            url = url,
            title = host,
            description = null,
            thumbnailUrl = null
        )
    }

    private fun parseHtmlMetaTags(html: String, targetUrl: String): VideoEmbedInfo {
        fun decode(str: String?): String? {
            if (str.isNullOrBlank()) return null
            return try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                    android.text.Html.fromHtml(str, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim()
                } else {
                    @Suppress("DEPRECATION")
                    android.text.Html.fromHtml(str).toString().trim()
                }
            } catch (_: Exception) {
                str.trim()
            }
        }

        fun getMeta(keyName: String, value: String): String? {
            val p1 = Regex("""<meta\b[^>]*?\b$keyName\s*=\s*["']${Regex.escape(value)}["'][^>]*?\bcontent\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
            val m1 = p1.find(html)
            if (m1 != null) return decode(m1.groupValues[1])

            val p2 = Regex("""<meta\b[^>]*?\bcontent\s*=\s*["']([^"']*)["'][^>]*?\b$keyName\s*=\s*["']${Regex.escape(value)}["']""", RegexOption.IGNORE_CASE)
            val m2 = p2.find(html)
            if (m2 != null) return decode(m2.groupValues[1])

            return null
        }

        fun getTitleTag(): String? {
            val p = Regex("""<title\b[^>]*>([^<]*)</title>""", RegexOption.IGNORE_CASE)
            val m = p.find(html)
            return m?.groupValues?.getOrNull(1)?.let { decode(it) }
        }

        fun resolveUrl(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val trimmed = raw.trim()
            return when {
                trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
                trimmed.startsWith("//") -> "https:$trimmed"
                trimmed.startsWith("/") -> {
                    try {
                        val u = java.net.URI(targetUrl)
                        val portStr = if (u.port > 0) ":${u.port}" else ""
                        "${u.scheme}://${u.host}$portStr$trimmed"
                    } catch (_: Exception) {
                        trimmed
                    }
                }
                else -> {
                    try {
                        java.net.URI(targetUrl).resolve(trimmed).toString()
                    } catch (_: Exception) {
                        trimmed
                    }
                }
            }
        }

        val ogTitle = getMeta("property", "og:title")
            ?: getMeta("name", "twitter:title")
            ?: getTitleTag()

        val ogDesc = getMeta("property", "og:description")
            ?: getMeta("name", "description")
            ?: getMeta("name", "twitter:description")

        val ogImgRaw = getMeta("property", "og:image")
            ?: getMeta("property", "og:image:url")
            ?: getMeta("name", "twitter:image")
            ?: getMeta("name", "twitter:image:src")

        val ogImg = resolveUrl(ogImgRaw)
        val host = try { Uri.parse(targetUrl).host ?: targetUrl } catch (_: Exception) { targetUrl }

        return VideoEmbedInfo(
            type = "generic",
            url = targetUrl,
            title = ogTitle?.takeIf { it.isNotBlank() } ?: host,
            description = ogDesc?.takeIf { it.isNotBlank() },
            thumbnailUrl = ogImg?.takeIf { it.isNotBlank() }
        )
    }

    suspend fun resolveTikTokDirectVideo(tiktokUrl: String): String? = withContext(Dispatchers.IO) {
        try {
            val tikwmApi = "https://www.tikwm.com/api/?url=" + URLEncoder.encode(tiktokUrl, "UTF-8") + "&hd=1"
            val directReq = Request.Builder().url(tikwmApi).header("User-Agent", "Mozilla/5.0").build()
            client.newCall(directReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val raw = resp.body?.string() ?: ""
                    val json = JSONObject(raw)
                    if (json.optInt("code") == 0) {
                        val data = json.optJSONObject("data")
                        val play = data?.optString("play") ?: data?.optString("hdplay")
                        if (!play.isNullOrEmpty()) {
                            return@withContext if (play.startsWith("/")) "https://www.tikwm.com$play" else play
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        // Try proxy fallback
        try {
            val proxiedUrl = "${config.proxyUrl}${URLEncoder.encode("https://www.tikwm.com/api/?url=$tiktokUrl&hd=1", "UTF-8")}"
            val req = Request.Builder().url(proxiedUrl).build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val raw = resp.body?.string() ?: ""
                    val contentJson = if (raw.startsWith("{") && JSONObject(raw).has("contents")) {
                        JSONObject(raw).getString("contents")
                    } else raw
                    val j = JSONObject(contentJson)
                    val data = j.optJSONObject("data")
                    val play = data?.optString("play") ?: data?.optString("hdplay")
                    if (!play.isNullOrEmpty()) {
                        return@withContext if (play.startsWith("/")) "https://www.tikwm.com$play" else play
                    }
                }
            }
        } catch (_: Exception) {}
        null
    }

    suspend fun resolveTwitterDirectVideo(twitterUrl: String): String? = withContext(Dispatchers.IO) {
        val info = resolveTwitterMetadata(twitterUrl)
        info.directVideoUrl
    }
}

