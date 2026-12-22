package com.example.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.example.R
import com.example.data.MqttManager
import com.example.data.SettingsRepository
import com.example.data.WebDavClient
import com.example.model.ChatMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class DirectReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != WdmsgPresenceService.ACTION_DIRECT_REPLY) return

        val remoteInput = RemoteInput.getResultsFromIntent(intent) ?: return
        val replyText = remoteInput.getCharSequence(WdmsgPresenceService.KEY_TEXT_REPLY)?.toString()?.trim()
        if (replyText.isNullOrEmpty()) return

        val target = intent.getStringExtra(WdmsgPresenceService.EXTRA_TARGET) ?: return
        val type = intent.getStringExtra(WdmsgPresenceService.EXTRA_TYPE) ?: "chat"
        val notificationId = intent.getIntExtra(WdmsgPresenceService.EXTRA_NOTIFICATION_ID, target.hashCode())
        val sender = intent.getStringExtra(WdmsgPresenceService.EXTRA_SENDER) ?: ""

        val settingsRepo = SettingsRepository.getInstance(context)
        val currentUser = settingsRepo.currentUserFlow.value ?: return
        val webDavClient = WebDavClient(context, settingsRepo)
        val mqttManager = MqttManager.getInstance(settingsRepo)

        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        val now = Date()

        val newMsg = ChatMessage(
            id = "msg_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
            username = currentUser.username,
            message = replyText,
            time = timeFormat.format(now),
            timestamp = isoFormat.format(now),
            seenBy = listOf(currentUser.username),
            listenedBy = listOf(currentUser.username)
        )

        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Publish via MQTT immediately for instant delivery
                val msgJson = JSONObject().apply {
                    put("id", newMsg.id)
                    put("username", newMsg.username)
                    put("message", newMsg.message)
                    put("time", newMsg.time)
                    put("timestamp", newMsg.timestamp)
                    put("edited", false)
                    val av = currentUser.profileImage ?: ""
                    if (av.isNotEmpty()) put("avatar", av)
                }.toString()
                mqttManager.publishChatMessage(target, msgJson)

                // Save to WebDAV after delay to avoid blocking
                kotlinx.coroutines.delay(2000)
                webDavClient.saveMessage(newMsg, target, type)

                // Update notification indicating reply was sent
                val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val updatedNotification = NotificationCompat.Builder(context, WdmsgPresenceService.CHANNEL_ID_MESSAGES)
                    .setSmallIcon(R.drawable.ic_stat_wdmsg)
                    .setContentTitle(if (sender.isNotEmpty()) "Chat con $sender" else "wdmsg")
                    .setContentText("Tú: $replyText (Enviado)")
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setTimeoutAfter(3000)
                    .build()

                notificationManager.notify(notificationId, updatedNotification)
            } catch (e: Exception) {
                Log.e("DirectReplyReceiver", "Failed to send direct reply", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
