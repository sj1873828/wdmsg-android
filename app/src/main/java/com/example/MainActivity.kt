package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.ChatTarget
import com.example.service.WdmsgPresenceService
import com.example.ui.MainViewModel
import com.example.ui.ScreenDestination
import com.example.ui.components.ImageViewerDialog
import com.example.ui.components.VideoPlayerOverlay
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ConversationScreen
import com.example.ui.screens.InboxScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    private var mainViewModel: MainViewModel? = null

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Permission granted/denied handled gracefully */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            val vm: MainViewModel = viewModel()
            mainViewModel = vm

            val isDarkTheme by vm.isDarkThemeFlow.collectAsState()
            val currentScreen by vm.currentScreen.collectAsState()
            val videoRequest by vm.videoPlaybackRequest.collectAsState()
            val fullScreenImage by vm.fullScreenImageUrl.collectAsState()
            val config by vm.configFlow.collectAsState()
            val messages by vm.currentMessages.collectAsState()
            val cachedUsers by vm.cachedUsers.collectAsState()
            val videoEmbedCache by vm.videoEmbedCache.collectAsState()
            val currentUser by vm.currentUserFlow.collectAsState()
            val activeChatTarget by vm.activeChatTarget.collectAsState()
            val audioPlaybackState by vm.audioPlaybackState.collectAsState()

            LaunchedEffect(intent) {
                handleIncomingIntent(intent, vm)
            }

            LaunchedEffect(vm) {
                vm.closeAppAfterShare.collect {
                    finish()
                }
            }

            MyApplicationTheme(darkTheme = isDarkTheme) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    when (val screen = currentScreen) {
                        is ScreenDestination.Auth -> {
                            AuthScreen(
                                viewModel = vm,
                                onNavigateToSettings = { vm.navigateTo(ScreenDestination.Settings) }
                            )
                        }
                        is ScreenDestination.Inbox -> {
                            InboxScreen(
                                viewModel = vm,
                                onNavigateToSettings = { vm.navigateTo(ScreenDestination.Settings) },
                                onNavigateToProfile = { vm.navigateTo(ScreenDestination.Profile) }
                            )
                        }
                        is ScreenDestination.Conversation -> {
                            ConversationScreen(
                                target = screen.target,
                                viewModel = vm,
                                onBack = { vm.closeConversation() }
                            )
                        }
                        is ScreenDestination.Settings -> {
                            SettingsScreen(
                                viewModel = vm,
                                onBack = {
                                    if (vm.currentUserFlow.value != null) {
                                        vm.navigateTo(ScreenDestination.Inbox)
                                    } else {
                                        vm.navigateTo(ScreenDestination.Auth)
                                    }
                                }
                            )
                        }
                        is ScreenDestination.Profile -> {
                            ProfileScreen(
                                viewModel = vm,
                                onBack = { vm.navigateTo(ScreenDestination.Inbox) }
                            )
                        }
                    }

                    // Full-screen TikTok-style swipeable feed for videos & timeline messages
                    videoRequest?.let { req ->
                        VideoPlayerOverlay(
                            request = req,
                            config = config,
                            messages = messages,
                            cachedUsers = cachedUsers,
                            videoEmbedCache = videoEmbedCache,
                            currentUser = currentUser,
                            activeChatTitle = activeChatTarget?.title,
                            audioPlaybackState = audioPlaybackState,
                            onResolveEmbed = { url -> vm.resolveVideoEmbed(url) },
                            onResolveTikTokDirect = { url -> vm.resolveTikTokDirectForEmbed(url) },
                            onPlayAudio = { msg -> vm.globalAudioPlayer.playMessage(msg) },
                            onSeekAudio = { fraction -> vm.globalAudioPlayer.seekTo(fraction) },
                            onReplyMessage = { msg ->
                                vm.setReplyingTo(msg)
                                vm.closeVideoFullScreen()
                            },
                            onDismiss = { vm.closeVideoFullScreen() }
                        )
                    }

                    // Full-screen Image Viewer
                    fullScreenImage?.let { imgUrl ->
                        ImageViewerDialog(
                            imageUrl = imgUrl,
                            onDismiss = { vm.closeImageFullScreen() }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        mainViewModel?.let { vm ->
            handleIncomingIntent(intent, vm)
        }
    }

    private fun handleIncomingIntent(intent: Intent?, vm: MainViewModel) {
        if (intent == null) return

        // 1. Handle Share Intents from any external app (TikTok, X, YouTube, web browsers, etc.)
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            if (intent.getBooleanExtra(EXTRA_SHARE_CONSUMED, false)) return
            intent.putExtra(EXTRA_SHARE_CONSUMED, true)

            var sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                ?: ""
            val sharedSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
                ?: intent.getStringExtra(Intent.EXTRA_TITLE)

            val uris = mutableListOf<Uri>()
            if (intent.action == Intent.ACTION_SEND) {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let {
                    uris.add(it)
                }
            } else if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let {
                    uris.addAll(it)
                }
            }

            // Fallback to ClipData if EXTRA_TEXT or EXTRA_STREAM wasn't populated
            val clipData = intent.clipData
            if (clipData != null) {
                for (i in 0 until clipData.itemCount) {
                    val item = clipData.getItemAt(i)
                    if (uris.isEmpty() && item.uri != null) {
                        uris.add(item.uri)
                    }
                    if (sharedText.isBlank() && !item.text.isNullOrBlank()) {
                        sharedText = item.text.toString()
                    }
                }
            }

            if (sharedText.isNotBlank() || !sharedSubject.isNullOrBlank() || uris.isNotEmpty()) {
                vm.receiveExternalShare(
                    text = sharedText,
                    subject = sharedSubject,
                    uris = uris.distinct(),
                    fallbackMimeType = intent.type
                )
            }
            return
        }

        // 2. Handle Notification deep-link
        handleNotificationIntent(intent, vm)
    }

    private fun handleNotificationIntent(intent: Intent?, vm: MainViewModel) {
        if (intent == null) return
        val targetId = intent.getStringExtra(WdmsgPresenceService.EXTRA_OPEN_TARGET) ?: return
        val targetType = intent.getStringExtra(WdmsgPresenceService.EXTRA_OPEN_TYPE) ?: "chat"
        val sender = intent.getStringExtra(WdmsgPresenceService.EXTRA_SENDER) ?: ""

        val isChannel = targetType == "channel"
        val curUser = vm.currentUserFlow.value?.username ?: ""
        val otherUser = if (!isChannel) {
            if (targetId.contains("_")) {
                targetId.split("_").firstOrNull { it != curUser } ?: sender.ifEmpty { targetId }
            } else {
                sender.ifEmpty { targetId }
            }
        } else null

        val otherUserObj = vm.cachedUsers.value.find { it.username == otherUser }
        val title = if (isChannel) {
            if (targetId == "general") "Canal General" else "#$targetId"
        } else {
            otherUser ?: sender.ifEmpty { targetId }
        }

        val target = ChatTarget(
            id = targetId,
            type = targetType,
            title = title,
            avatarUrl = otherUserObj?.profileImage,
            otherUser = otherUser
        )

        // Dismiss notification on click
        try {
            val notificationManager = getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            notificationManager.cancel(targetId.hashCode())
        } catch (e: Exception) {
            android.util.Log.e("MainActivity", "Error cancelling notification", e)
        }

        vm.openConversation(target)
    }

    companion object {
        private const val EXTRA_SHARE_CONSUMED = "wdmsg_share_consumed"
    }
}
