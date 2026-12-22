package com.example.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.graphics.drawable.IconCompat
import coil.Coil
import coil.request.ImageRequest
import coil.transform.CircleCropTransformation
import com.example.MainActivity
import com.example.R
import com.example.data.MqttManager
import com.example.data.SettingsRepository
import com.example.data.WebDavClient
import com.example.model.AppConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Servicio en segundo plano ligero para UnifiedPush / ntfy.
 * Al estar la app en segundo plano, la conexión MQTT pesada se cierra por completo para ahorrar batería.
 * Este servicio escucha un stream SSE / HTTP chunked de ntfy (o sondeo largo), que gasta órdenes de
 * magnitud menos batería que un socket MQTT completo con keep-alives constantes.
 * Al llegar una notificación push, despierta un fetch breve o conecta brevemente MQTT para recibir
 * el mensaje y desconectarse de inmediato.
 */
class NtfyPushService : Service() {
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private lateinit var settingsRepository: SettingsRepository
    private var streamJob: Job? = null

    private val okHttpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS) // SSE stream infinito
        .connectTimeout(15, TimeUnit.SECONDS)
        .build()

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository.getInstance(this)
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val config = settingsRepository.configFlow.value
        if (config.ntfyEnabled && config.ntfyTopic.isNotBlank()) {
            restartStream(config)
        } else {
            stopStream()
            stopSelf()
        }
        return START_STICKY
    }

    private fun restartStream(config: AppConfig) {
        streamJob?.cancel()
        streamJob = scope.launch {
            while (isActive) {
                try {
                    listenToNtfyStream(config)
                } catch (e: Exception) {
                    Log.w("NtfyPushService", "Stream disconnected, retrying in 10s: ${e.message}")
                    delay(10000)
                }
            }
        }
    }

    private fun stopStream() {
        streamJob?.cancel()
        streamJob = null
    }

    private fun listenToNtfyStream(config: AppConfig) {
        val baseUrl = config.ntfyUrl.trim().trimEnd('/')
        val topic = config.ntfyTopic.trim().trimStart('/')
        val streamUrl = "$baseUrl/$topic/json"

        val requestBuilder = Request.Builder()
            .url(streamUrl)
            .get()

        if (config.ntfyUsername.isNotBlank() && config.ntfyPassword.isNotBlank()) {
            val auth = Credentials.basic(config.ntfyUsername, config.ntfyPassword)
            requestBuilder.header("Authorization", auth)
        }

        val request = requestBuilder.build()
        val response: Response = okHttpClient.newCall(request).execute()

        if (!response.isSuccessful) {
            Log.e("NtfyPushService", "Failed to connect to ntfy: HTTP ${response.code}")
            response.close()
            return
        }

        val inputStream = response.body?.byteStream() ?: return
        val reader = BufferedReader(InputStreamReader(inputStream))

        try {
            var line: String? = reader.readLine()
            while (scope.isActive && line != null) {
                val currentLine = line?.trim() ?: ""
                if (currentLine.isNotEmpty()) {
                    try {
                        val json = JSONObject(currentLine)
                        val event = json.optString("event", "")
                        if (event == "message") {
                            val messageBody = json.optString("message", "")
                            val title = json.optString("title", "wdmsg")
                            handleIncomingNtfyAlert(title, messageBody)
                        }
                    } catch (jsonErr: Exception) {
                        Log.e("NtfyPushService", "Error parsing ntfy message json: $currentLine", jsonErr)
                    }
                }
                line = reader.readLine()
            }
        } finally {
            try {
                reader.close()
                inputStream.close()
                response.close()
            } catch (_: Exception) {}
        }
    }

    private fun handleIncomingNtfyAlert(title: String, body: String) {
        // Al recibir el push de ntfy mientras la app está en segundo plano:
        // 1. Despierta una sincronización / comprobación rápida con MQTT o WebDAV
        // 2. Muestra notificación nativa enriquecida
        val currentUser = settingsRepository.currentUserFlow.value
        val currentUsername = currentUser?.username ?: ""

        // Extraer emisor o target si viene formateado como "Remitente: mensaje" o json
        var sender = ""
        var actualMessage = body

        if (body.startsWith("{") && body.endsWith("}")) {
            try {
                val bJson = JSONObject(body)
                sender = bJson.optString("sender", bJson.optString("user", ""))
                actualMessage = bJson.optString("message", actualMessage)
            } catch (_: Exception) {}
        } else if (body.contains(": ")) {
            val parts = body.split(": ", limit = 2)
            sender = parts[0].trim()
            actualMessage = parts[1].trim()
        }

        if (sender.isEmpty()) {
            sender = if (title.contains(" • ")) title.substringAfter(" • ") else title
        }

        if (sender.equals(currentUsername, ignoreCase = true)) {
            // Ignorar mensajes propios emitidos por nosotros
            return
        }

        // Si la app está en primer plano, no necesitamos duplicar la notificación
        if (WdmsgPresenceService.isAppInForeground) {
            return
        }

        // Si el usuario tiene chat activo abierto con ese emisor y la app está en foreground, ignorar
        if (WdmsgPresenceService.activeChatTarget == sender && WdmsgPresenceService.isAppInForeground) {
            return
        }

        // Despertar un fetch corto de MQTT o sincronización si es necesario
        wakeUpShortMqttSync(currentUsername)

        // Mostrar notificación
        scope.launch {
            showNotification(sender = sender, title = title, body = actualMessage)
        }
    }

    private fun wakeUpShortMqttSync(username: String) {
        if (username.isBlank()) return
        scope.launch {
            try {
                val mqtt = MqttManager.getInstance(settingsRepository)
                if (!mqtt.isConnectedFlow.value) {
                    Log.d("NtfyPushService", "Waking up short MQTT session for background sync...")
                    mqtt.connect(username)
                    delay(5000) // Conexión corta de 5 segundos para recibir paquetes pendientes
                    if (!WdmsgPresenceService.isAppInForeground) {
                        Log.d("NtfyPushService", "Disconnecting MQTT after short background fetch.")
                        mqtt.disconnect()
                    }
                }
            } catch (e: Exception) {
                Log.e("NtfyPushService", "Error during short background MQTT sync", e)
            }
        }
    }

    private suspend fun showNotification(sender: String, title: String, body: String) {
        val target = sender.ifEmpty { "general" }
        val targetType = if (target == "general" || target.startsWith("#")) "channel" else "chat"

        val avatarUrl = settingsRepository.getAvatarUrl(sender) ?: ""
        val avatarBitmap = loadSenderAvatarBitmap(sender, avatarUrl)

        val openIntent = PendingIntent.getActivity(
            this,
            target.hashCode(),
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(WdmsgPresenceService.EXTRA_OPEN_TARGET, target)
                putExtra(WdmsgPresenceService.EXTRA_OPEN_TYPE, targetType)
                putExtra(WdmsgPresenceService.EXTRA_SENDER, sender)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Direct Reply RemoteInput
        val remoteInput = RemoteInput.Builder(WdmsgPresenceService.KEY_TEXT_REPLY)
            .setLabel("Escribe una respuesta...")
            .build()

        val replyIntent = Intent(this, DirectReplyReceiver::class.java).apply {
            action = WdmsgPresenceService.ACTION_DIRECT_REPLY
            putExtra(WdmsgPresenceService.EXTRA_TARGET, target)
            putExtra(WdmsgPresenceService.EXTRA_TYPE, targetType)
            putExtra(WdmsgPresenceService.EXTRA_NOTIFICATION_ID, target.hashCode())
            putExtra(WdmsgPresenceService.EXTRA_SENDER, sender)
        }

        val replyPendingIntent = PendingIntent.getBroadcast(
            this,
            target.hashCode(),
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            "Responder",
            replyPendingIntent
        )
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(true)
            .build()

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val vibrationPattern = longArrayOf(0, 250, 150, 250)

        val isChannel = targetType == "channel"
        val personIcon = IconCompat.createWithBitmap(avatarBitmap)
        val senderPerson = Person.Builder()
            .setName(sender)
            .setIcon(personIcon)
            .setKey(sender)
            .build()

        val currentUser = settingsRepository.currentUserFlow.value
        val mePerson = Person.Builder()
            .setName(currentUser?.username ?: "Yo")
            .setKey(currentUser?.username ?: "me")
            .build()

        val messagingStyle = NotificationCompat.MessagingStyle(mePerson)
            .setConversationTitle(if (isChannel) "#$target" else null)
            .setGroupConversation(isChannel)
            .addMessage(
                NotificationCompat.MessagingStyle.Message(
                    body,
                    System.currentTimeMillis(),
                    senderPerson
                )
            )

        val notification = NotificationCompat.Builder(this, WdmsgPresenceService.CHANNEL_ID_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_wdmsg)
            .setStyle(messagingStyle)
            .setContentTitle(if (isChannel) "#$target • $sender" else sender)
            .setContentText(body)
            .setLargeIcon(avatarBitmap)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSound(soundUri)
            .setVibrate(vibrationPattern)
            .addAction(replyAction)
            .build()

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(target.hashCode(), notification)
    }

    private suspend fun loadSenderAvatarBitmap(sender: String, avatarUrl: String): Bitmap {
        if (avatarUrl.isNotEmpty()) {
            try {
                val request = ImageRequest.Builder(this)
                    .data(avatarUrl)
                    .size(128, 128)
                    .transformations(CircleCropTransformation())
                    .allowHardware(false)
                    .build()

                val result = Coil.imageLoader(this).execute(request)
                val drawable = result.drawable
                if (drawable is android.graphics.drawable.BitmapDrawable && drawable.bitmap != null) {
                    return drawable.bitmap
                }
            } catch (e: Exception) {
                Log.w("NtfyPushService", "Could not load avatar bitmap for $sender", e)
            }
        }
        return createFallbackInitialsAvatar(sender)
    }

    private fun createFallbackInitialsAvatar(name: String): Bitmap {
        val size = 128
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgPaint = Paint().apply {
            isAntiAlias = true
            color = Color.parseColor("#2E82FF")
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, bgPaint)

        val textPaint = Paint().apply {
            isAntiAlias = true
            color = Color.WHITE
            textSize = 54f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }

        val initial = name.trim().take(1).uppercase().ifEmpty { "?" }
        val yPos = (canvas.height / 2f) - ((textPaint.descent() + textPaint.ascent()) / 2f)
        canvas.drawText(initial, size / 2f, yPos, textPaint)

        return bitmap
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val audioAttributes = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
                .build()

            val messagesChannel = NotificationChannel(
                WdmsgPresenceService.CHANNEL_ID_MESSAGES,
                "Mensajes y Chats",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notificaciones de nuevos mensajes con sonido y respuesta rápida"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 250, 150, 250)
                setShowBadge(true)
                enableLights(true)
                lightColor = 0xFF1E88E5.toInt()
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                setSound(soundUri, audioAttributes)
            }

            notificationManager.createNotificationChannel(messagesChannel)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopStream()
        scope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun start(context: Context) {
            val intent = Intent(context, NtfyPushService::class.java)
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.e("NtfyPushService", "Failed to start NtfyPushService", e)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, NtfyPushService::class.java)
            context.stopService(intent)
        }
    }
}
