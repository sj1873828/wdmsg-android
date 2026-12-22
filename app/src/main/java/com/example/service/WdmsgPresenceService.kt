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
import android.graphics.drawable.BitmapDrawable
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
import com.example.data.MqttIncomingEvent
import com.example.data.MqttManager
import com.example.data.SettingsRepository
import com.example.data.WebDavClient
import com.example.model.ChatMessage
import com.example.model.User
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.json.JSONObject

class WdmsgPresenceService : Service() {
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var mqttManager: MqttManager
    private lateinit var webDavClient: WebDavClient

    private var backgroundJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository.getInstance(this)
        mqttManager = MqttManager.getInstance(settingsRepository)
        webDavClient = WebDavClient(this, settingsRepository)

        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val user = settingsRepository.currentUserFlow.value
        if (user != null) {
            // Dismiss legacy ongoing presence notification if any was left
            try {
                val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                notificationManager.cancel(1001)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    notificationManager.deleteNotificationChannel("wdmsg_presence_channel")
                }
            } catch (_: Exception) {}

            // Connect MQTT if not connected
            mqttManager.connect(user.username)
            listenForIncomingMessages(user)
        } else {
            stopSelf()
        }
        return START_STICKY
    }

    private fun listenForIncomingMessages(currentUser: User) {
        scope.launch {
            mqttManager.eventsFlow.collect { event: MqttIncomingEvent ->
                handleMqttEvent(event, currentUser)
            }
        }
    }

    private fun handleMqttEvent(event: MqttIncomingEvent, currentUser: User) {
        val config = settingsRepository.configFlow.value
        val chatPrefix = "${config.mqttTopic}/"
        if (!event.topic.startsWith(chatPrefix)) return

        val subTarget = event.topic.removePrefix(chatPrefix).trim('/')
        
        // Strictly ignore presence, typing, status, user queries, edits, deletions, receipts
        if (subTarget.isEmpty() ||
            subTarget.startsWith("presence") ||
            subTarget.startsWith("typing") ||
            subTarget.startsWith("status") ||
            subTarget.startsWith("query") ||
            subTarget.startsWith("user") ||
            subTarget.contains("/presence") ||
            subTarget.contains("/typing") ||
            subTarget.contains("/status") ||
            subTarget.endsWith("/edit") ||
            subTarget.endsWith("/delete") ||
            subTarget.endsWith("/seen") ||
            subTarget.endsWith("/listened")
        ) {
            return
        }

        try {
            val json = JSONObject(event.payload)
            val sender = json.optString("username", json.optString("user", ""))
            if (sender.isEmpty() || sender == currentUser.username) return

            // Reject presence / typing payloads that don't represent actual chat messages
            if (json.has("presence") || json.has("isOnline") || json.has("isTyping") || json.has("action") || json.has("status")) {
                if (!json.has("message") && !json.has("media")) {
                    return
                }
            }

            val messageText = json.optString("message", "").trim()
            val mediaObj = json.optJSONObject("media")
            val mediaType = mediaObj?.optString("type", "") ?: ""
            val mediaUrl = mediaObj?.optString("url", "") ?: ""

            // Must have real content to trigger a notification
            if (messageText.isEmpty() && mediaType.isEmpty() && mediaUrl.isEmpty()) {
                return
            }

            val isChannel = !subTarget.contains("_")
            val targetType = if (isChannel) "channel" else "chat"
            val title = if (isChannel) "#$subTarget • $sender" else sender

            val displayBody = when {
                messageText.isNotEmpty() -> messageText
                mediaType == "voice" -> "🎙️ Nota de voz"
                mediaType == "image" -> "📷 Imagen"
                mediaType == "video" -> "🎥 Video"
                mediaType == "gif" -> "👾 GIF"
                mediaType == "file" -> "📎 Archivo adjunto"
                else -> return // If none matched, do not notify
            }

            val avatarFromPayload = json.optString("avatar", "")
            val senderAvatarUrl = if (avatarFromPayload.isNotEmpty()) {
                settingsRepository.saveAvatarUrl(sender, avatarFromPayload)
                avatarFromPayload
            } else {
                settingsRepository.getAvatarUrl(sender) ?: ""
            }

            // Only show notification if not currently active or in background
            if (activeChatTarget != subTarget || !isAppInForeground) {
                showIncomingMessageNotification(
                    target = subTarget,
                    targetType = targetType,
                    sender = sender,
                    senderAvatarUrl = senderAvatarUrl,
                    title = title,
                    body = displayBody
                )
            }
        } catch (e: Exception) {
            Log.e("WdmsgPresenceService", "Error handling incoming notification", e)
        }
    }

    private fun showIncomingMessageNotification(
        target: String,
        targetType: String,
        sender: String,
        senderAvatarUrl: String,
        title: String,
        body: String
    ) {
        scope.launch {
            val avatarBitmap = loadSenderAvatarBitmap(sender, senderAvatarUrl)

            val openIntent = PendingIntent.getActivity(
                this@WdmsgPresenceService,
                target.hashCode(),
                Intent(this@WdmsgPresenceService, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(EXTRA_OPEN_TARGET, target)
                    putExtra(EXTRA_OPEN_TYPE, targetType)
                    putExtra(EXTRA_SENDER, sender)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            // Direct Reply RemoteInput
            val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
                .setLabel("Escribe una respuesta...")
                .build()

            val replyIntent = Intent(this@WdmsgPresenceService, DirectReplyReceiver::class.java).apply {
                action = ACTION_DIRECT_REPLY
                putExtra(EXTRA_TARGET, target)
                putExtra(EXTRA_TYPE, targetType)
                putExtra(EXTRA_NOTIFICATION_ID, target.hashCode())
                putExtra(EXTRA_SENDER, sender)
            }

            val replyPendingIntent = PendingIntent.getBroadcast(
                this@WdmsgPresenceService,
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

            val notification = NotificationCompat.Builder(this@WdmsgPresenceService, CHANNEL_ID_MESSAGES)
                .setSmallIcon(R.drawable.ic_stat_wdmsg)
                .setLargeIcon(avatarBitmap)
                .setStyle(messagingStyle)
                .setContentTitle(title)
                .setContentText(body)
                .setContentIntent(openIntent)
                .addAction(replyAction)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setSound(soundUri)
                .setVibrate(vibrationPattern)
                .setLights(0xFF1E88E5.toInt(), 500, 1000)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .build()

            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.notify(target.hashCode(), notification)
        }
    }

    private suspend fun loadSenderAvatarBitmap(sender: String, avatarUrl: String): Bitmap {
        if (avatarUrl.isNotBlank()) {
            try {
                val imageLoader = Coil.imageLoader(this)
                val request = ImageRequest.Builder(this)
                    .data(avatarUrl)
                    .size(192, 192)
                    .transformations(CircleCropTransformation())
                    .allowHardware(false)
                    .build()
                val result = imageLoader.execute(request)
                val drawable = result.drawable
                if (drawable is BitmapDrawable && drawable.bitmap != null) {
                    return drawable.bitmap
                } else if (drawable != null) {
                    val bmp = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    drawable.setBounds(0, 0, canvas.width, canvas.height)
                    drawable.draw(canvas)
                    return bmp
                }
            } catch (e: Exception) {
                Log.w("WdmsgPresenceService", "Could not load avatar for $sender: ${e.message}")
            }
        }
        return createLetterAvatarBitmap(sender)
    }

    private fun createLetterAvatarBitmap(name: String): Bitmap {
        val size = 192
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val colors = intArrayOf(
            0xFF1E88E5.toInt(), // Blue
            0xFF43A047.toInt(), // Green
            0xFFFB8C00.toInt(), // Orange
            0xFF8E24AA.toInt(), // Purple
            0xFF00ACC1.toInt(), // Cyan
            0xFFE53935.toInt(), // Red
            0xFF3949AB.toInt(), // Indigo
            0xFF00897B.toInt()  // Teal
        )
        val colorIndex = kotlin.math.abs(name.hashCode()) % colors.size
        val bgColor = colors[colorIndex]

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            style = Paint.Style.FILL
        }
        val radius = size / 2f
        canvas.drawCircle(radius, radius, radius, paint)

        val letter = name.trim().take(1).uppercase().ifEmpty { "?" }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = size * 0.45f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        val yPos = radius - ((textPaint.descent() + textPaint.ascent()) / 2)
        canvas.drawText(letter, radius, yPos, textPaint)
        return bitmap
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            // Remove legacy presence channel if present
            try {
                notificationManager.deleteNotificationChannel("wdmsg_presence_channel")
            } catch (_: Exception) {}

            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val audioAttributes = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
                .build()

            val messagesChannel = NotificationChannel(
                CHANNEL_ID_MESSAGES,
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
        scope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID_MESSAGES = "wdmsg_messages_channel"

        const val ACTION_DIRECT_REPLY = "com.aistudio.wdmsg.ACTION_DIRECT_REPLY"
        const val KEY_TEXT_REPLY = "key_text_reply"
        const val EXTRA_TARGET = "extra_target"
        const val EXTRA_TYPE = "extra_type"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_SENDER = "extra_sender"
        const val EXTRA_OPEN_TARGET = "extra_open_target"
        const val EXTRA_OPEN_TYPE = "extra_open_type"

        @Volatile
        var isAppInForeground: Boolean = true
        @Volatile
        var activeChatTarget: String? = null

        fun start(context: Context) {
            val intent = Intent(context, WdmsgPresenceService::class.java)
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.e("WdmsgPresenceService", "Failed to start service", e)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, WdmsgPresenceService::class.java)
            context.stopService(intent)
        }
    }
}
