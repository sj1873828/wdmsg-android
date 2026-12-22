package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import java.io.File
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import android.view.ViewGroup
import android.widget.VideoView
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.repeatCount
import com.example.model.ChatMessage
import com.example.model.ChatTarget
import com.example.model.ReplyInfo
import com.example.model.User
import com.example.model.VideoEmbedInfo
import com.example.model.VideoPlaybackRequest
import com.example.ui.MainViewModel
import androidx.compose.ui.platform.testTag
import com.example.ui.components.AudioWaveformPill
import com.example.ui.components.VoiceRecordingBar
import com.example.ui.components.extractInstagramStoryInfo
import com.example.ui.components.extractYouTubeId
import com.example.ui.components.isInstagramStoryUrl
import com.example.ui.components.toOgInstagramStoryUrl
import com.example.ui.theme.WdAccentBlue
import com.example.ui.theme.WdDangerRed
import com.example.ui.theme.WdOnlineGreen
import com.example.ui.theme.WdRecentYellow
import kotlinx.coroutines.launch

@Composable
fun ConversationScreen(
    target: ChatTarget,
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messages by viewModel.currentMessages.collectAsState()
    val currentUser by viewModel.currentUserFlow.collectAsState()
    val audioPlaybackState by viewModel.audioPlaybackState.collectAsState()
    val typingMap by viewModel.typingMapFlow.collectAsState()
    val presenceMap by viewModel.presenceMapFlow.collectAsState()
    val isMqttConnected by viewModel.isMqttConnectedFlow.collectAsState()
    val cachedUsers by viewModel.cachedUsers.collectAsState()
    val replyingTo by viewModel.replyingTo.collectAsState()
    val availableGifs by viewModel.availableGifs.collectAsState()
    val uploadStatus by viewModel.uploadStatus.collectAsState()

    val isRecording by viewModel.voiceRecorder.isRecordingFlow.collectAsState()
    val recordingAmplitudes by viewModel.voiceRecorder.amplitudesFlow.collectAsState()
    val recordingDurationSec by viewModel.voiceRecorder.recordingDurationSecFlow.collectAsState()
    val videoEmbedCache by viewModel.videoEmbedCache.collectAsState()
    val config by viewModel.configFlow.collectAsState()

    val authUser = if (config.webDavUsername.trim().isNotEmpty()) config.webDavUsername.trim() else currentUser?.username?.trim() ?: ""
    val authPass = if (config.webDavPassword.isNotEmpty()) config.webDavPassword else currentUser?.password ?: ""
    val authHeader = remember(authUser, authPass) {
        if (authUser.isNotEmpty() && authPass.isNotEmpty()) okhttp3.Credentials.basic(authUser, authPass) else null
    }

    var textInput by remember { mutableStateOf("") }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var editText by remember { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }
    var showGifPicker by remember { mutableStateOf(false) }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            viewModel.publishTyping(true, action = "recording_audio")
        } else {
            viewModel.publishTyping(false, action = "idle")
        }
    }

    var tick by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30000)
            tick = System.currentTimeMillis()
        }
    }

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (messages.size - 1).coerceAtLeast(0)
    )

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val contentResolver = context.contentResolver
            val mime = contentResolver.getType(uri)
            var filename = "attachment_${System.currentTimeMillis()}"
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1 && cursor.moveToFirst()) {
                    filename = cursor.getString(nameIndex)
                }
            }
            viewModel.uploadAndSendMedia(uri, mime, filename)
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.voiceRecorder.start()
        }
    }

    LaunchedEffect(target.id) {
        if (messages.isNotEmpty()) {
            listState.scrollToItem(messages.size - 1)
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.scrollToItem(messages.size - 1)
        }
    }

    // Determine target presence and typing status
    val otherUserObj = cachedUsers.find { it.username == target.otherUser }
    val otherTypingEvent = if (target.otherUser != null) {
        typingMap[target.otherUser]
    } else {
        typingMap.values.find { it.target == target.id && it.isTyping && it.username != currentUser?.username }
    }
    val isOtherTyping = otherTypingEvent?.isTyping == true
    val typingAction = otherTypingEvent?.action ?: "typing"

    val livePresence = if (target.otherUser != null) {
        presenceMap[target.otherUser]
            ?: presenceMap.entries.firstOrNull { it.key.equals(target.otherUser, ignoreCase = true) }?.value
    } else null
    val presenceInfo = if (target.otherUser != null) {
        viewModel.getUserPresenceInfo(
            username = target.otherUser,
            lastSeenIso = otherUserObj?.lastSeen,
            presenceInfo = livePresence,
            isMqttConnected = isMqttConnected,
            nowMs = maxOf(tick, System.currentTimeMillis())
        )
    } else {
        Pair("online", if (target.id == "general") "canal principal" else "canal público")
    }

    val statusSubtitle = when {
        isOtherTyping && (typingAction == "recording_audio" || typingAction == "recording") -> "🎙️ grabando audio..."
        isOtherTyping && (typingAction == "sending_audio" || typingAction == "uploading_audio") -> "🎙️ enviando audio..."
        isOtherTyping && (typingAction == "sending_file" || typingAction == "uploading_file" || typingAction == "uploading") -> "📎 enviando archivo..."
        isOtherTyping -> "escribiendo..."
        target.type == "channel" -> presenceInfo.second
        presenceInfo.first == "online" -> "● en línea"
        presenceInfo.second == "desconectado" -> "desconectado"
        else -> "últ. vez ${presenceInfo.second}"
    }

    val ringColor = when {
        target.type == "channel" -> WdAccentBlue
        isOtherTyping || presenceInfo.first == "online" -> WdOnlineGreen
        presenceInfo.first == "recent" -> WdRecentYellow
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    }

    // GIF list to show in quick picker: user's favoriteGifs first, then all server GIFs
    val userFavGifs = currentUser?.favoriteGifs ?: emptyList()
    val gifDisplayList = remember(userFavGifs, availableGifs) {
        val list = mutableListOf<String>()
        userFavGifs.forEach { if (!list.contains(it)) list.add(it) }
        availableGifs.forEach { if (!list.contains(it)) list.add(it) }
        list
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding()
    ) {
        // Chat Navigation Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Volver",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            // Avatar with online/typing ring
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .border(2.dp, ringColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (!target.avatarUrl.isNullOrEmpty()) {
                    AsyncImage(
                        model = target.avatarUrl,
                        contentDescription = target.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(if (target.id == "general") WdAccentBlue else MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (target.id == "general") "#" else target.title.take(1).uppercase(),
                            color = if (target.id == "general") Color.White else WdAccentBlue,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = target.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = statusSubtitle,
                    fontSize = 11.5.sp,
                    color = when {
                        isOtherTyping -> WdAccentBlue
                        statusSubtitle.contains("en línea") -> WdOnlineGreen
                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    },
                    fontWeight = if (isOtherTyping || statusSubtitle.contains("en línea")) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (isOtherTyping) FontStyle.Italic else FontStyle.Normal
                )
            }

            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Opciones",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Recargar mensajes") },
                        onClick = {
                            showMenu = false
                            viewModel.loadMessagesForTarget(target)
                        }
                    )
                }
            }
        }

        // Top Floating Audio Player Bar (when audio is playing)
        AnimatedVisibility(visible = audioPlaybackState.currentMsgId != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Nota de voz • ${audioPlaybackState.currentMsgUsername ?: "audio"}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Text(
                        text = "${audioPlaybackState.currentTimeStr} / ${audioPlaybackState.durationTimeStr}",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                    LinearProgressIndicator(
                        progress = { audioPlaybackState.progressPct },
                        color = WdAccentBlue,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                            .height(3.dp)
                    )
                }

                IconButton(
                    onClick = { viewModel.globalAudioPlayer.playPrevious() },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Anterior", modifier = Modifier.size(16.dp))
                }

                IconButton(
                    onClick = { viewModel.globalAudioPlayer.togglePlay() },
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(WdAccentBlue)
                ) {
                    Icon(
                        imageVector = if (audioPlaybackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = { viewModel.globalAudioPlayer.playNext() },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Siguiente", modifier = Modifier.size(16.dp))
                }

                IconButton(
                    onClick = { viewModel.globalAudioPlayer.stop() },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar", modifier = Modifier.size(16.dp))
                }
            }
        }

        // Messages Feed
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { Spacer(modifier = Modifier.height(10.dp)) }

            itemsIndexed(messages, key = { _, m -> m.id }) { index, msg ->
                val isOwn = msg.username == currentUser?.username
                val firstUrl = Regex("""https?://[^\s<]+""").find(msg.message)?.value
                val embedLookupUrl = firstUrl?.let { if (isInstagramStoryUrl(it)) toOgInstagramStoryUrl(it) else it }
                val embedInfo = embedLookupUrl?.let { videoEmbedCache[it] } ?: firstUrl?.let { videoEmbedCache[it] }

                MessageBubble(
                    message = msg,
                    isOwn = isOwn,
                    cachedUsers = cachedUsers,
                    playbackState = audioPlaybackState,
                    videoEmbedInfo = embedInfo,
                    authHeader = authHeader,
                    onResolveEmbed = { url -> viewModel.resolveVideoEmbed(url) },
                    onPlayAudio = { viewModel.globalAudioPlayer.playMessage(msg) },
                    onSeekAudio = { fraction -> viewModel.globalAudioPlayer.seekTo(fraction) },
                    onPlayVideo = { req -> viewModel.playVideoFullScreen(req) },
                    onViewImage = { url -> viewModel.viewImageFullScreen(url) },
                    onReply = { viewModel.setReplyingTo(msg) },
                    onScrollToReplied = { replyId ->
                        val targetIdx = messages.indexOfFirst { it.id == replyId }
                        if (targetIdx != -1) {
                            scope.launch { listState.animateScrollToItem(targetIdx) }
                        }
                    },
                    onEdit = {
                        editingMessage = msg
                        editText = msg.message
                    },
                    onDelete = { viewModel.deleteMessage(msg.id) }
                )
            }

            item { Spacer(modifier = Modifier.height(10.dp)) }
        }

        // Voice Recording Bar (when active)
        if (isRecording) {
            VoiceRecordingBar(
                amplitudes = recordingAmplitudes,
                durationSeconds = recordingDurationSec,
                onCancel = { viewModel.voiceRecorder.cancel() },
                onSend = {
                    val file = viewModel.voiceRecorder.stop()
                    if (file != null) {
                        viewModel.sendVoiceNote(file)
                    }
                },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        // Replying Preview Bar (when replying to another message)
        if (replyingTo != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(36.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(WdAccentBlue)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Respondiendo a @${replyingTo?.username}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = WdAccentBlue
                    )
                    Text(
                        text = replyingTo?.text ?: "",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { viewModel.cancelReplyingTo() },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cancelar respuesta",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
            }
        }

        // Quick GIF Selector Panel (when GIF button clicked)
        AnimatedVisibility(visible = showGifPicker && gifDisplayList.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline)
                    .padding(vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "GIFs del Servidor",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = WdAccentBlue
                    )
                    IconButton(
                        onClick = { showGifPicker = false },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", modifier = Modifier.size(14.dp))
                    }
                }

                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(gifDisplayList) { gifItem ->
                        val gifModel: Any = if (gifItem.startsWith("/")) File(gifItem) else gifItem
                        val pickerRequest = remember(gifItem) {
                            ImageRequest.Builder(context)
                                .data(gifModel)
                                .repeatCount(-1)
                                .crossfade(false)
                                .build()
                        }
                        Box(
                            modifier = Modifier
                                .size(74.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                                .clickable {
                                    showGifPicker = false
                                    viewModel.sendGif(gifItem)
                                }
                        ) {
                            AsyncImage(
                                model = pickerRequest,
                                contentDescription = "GIF",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }

        // Upload Status Bar Indicator (e.g. "Enviando archivo...", "Enviando audio...")
        AnimatedVisibility(
            visible = uploadStatus != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WdAccentBlue.copy(alpha = 0.12f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = WdAccentBlue
                )
                Text(
                    text = uploadStatus ?: "",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = WdAccentBlue
                )
            }
        }

        // Bottom Composer Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Attachment Button (+)
            IconButton(
                onClick = { filePickerLauncher.launch("*/*") },
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(WdAccentBlue)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Adjuntar archivo", tint = Color.White)
            }

            // GIF Picker Toggle Button
            IconButton(
                onClick = {
                    showGifPicker = !showGifPicker
                    if (showGifPicker && availableGifs.isEmpty()) {
                        viewModel.loadAvailableGifs()
                    }
                },
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(if (showGifPicker) WdAccentBlue else MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Icon(
                    imageVector = Icons.Default.Gif,
                    contentDescription = "Insertar GIF",
                    tint = if (showGifPicker) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Input Pill
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(26.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(26.dp))
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = {
                        textInput = it
                        viewModel.onTypingChanged(it)
                    },
                    placeholder = { Text("Escribe un mensaje...", fontSize = 14.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier.weight(1f),
                    maxLines = 4
                )

                IconButton(
                    onClick = {
                        recordAudioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Grabar audio",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
            }

            // Send Button (➤)
            IconButton(
                onClick = {
                    if (textInput.isNotBlank()) {
                        viewModel.sendMessage(textInput)
                        textInput = ""
                    }
                },
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(WdAccentBlue)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Enviar",
                    tint = Color.White
                )
            }
        }

        // Edit Message Modal
        if (editingMessage != null) {
            AlertDialog(
                onDismissRequest = { editingMessage = null },
                title = { Text("Editar Mensaje", fontWeight = FontWeight.Bold) },
                text = {
                    OutlinedTextField(
                        value = editText,
                        onValueChange = { editText = it },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val id = editingMessage?.id ?: return@Button
                            if (editText.isNotBlank()) {
                                viewModel.editMessage(id, editText)
                                editingMessage = null
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = WdAccentBlue)
                    ) {
                        Text("Guardar", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { editingMessage = null }) {
                        Text("Cancelar")
                    }
                }
            )
        }
    }
}

@Composable
fun MessageBubble(
    message: ChatMessage,
    isOwn: Boolean,
    cachedUsers: List<User>,
    playbackState: com.example.media.AudioPlaybackState,
    videoEmbedInfo: VideoEmbedInfo? = null,
    authHeader: String? = null,
    onResolveEmbed: (String) -> Unit = {},
    onPlayAudio: () -> Unit,
    onSeekAudio: (Float) -> Unit,
    onPlayVideo: (VideoPlaybackRequest) -> Unit,
    onViewImage: (String) -> Unit,
    onReply: () -> Unit,
    onScrollToReplied: (String) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val triggerThresholdPx = with(density) { 54.dp.toPx() }

    val bubbleShape = if (isOwn) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp)
    } else {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp)
    }

    Box(
        modifier = Modifier.fillMaxWidth()
    ) {
        // Floating Reply indicator shown while swiping left or right
        if (kotlin.math.abs(offsetX.value) > 4f) {
            val swipeProgress = (kotlin.math.abs(offsetX.value) / triggerThresholdPx).coerceIn(0f, 1.25f)
            val isThresholdReached = swipeProgress >= 1f
            val alignSide = if (offsetX.value > 0) Alignment.CenterStart else Alignment.CenterEnd

            Box(
                modifier = Modifier
                    .align(alignSide)
                    .padding(horizontal = 14.dp)
                    .size(34.dp)
                    .graphicsLayer {
                        scaleX = (0.5f + 0.6f * swipeProgress.coerceIn(0f, 1f))
                        scaleY = (0.5f + 0.6f * swipeProgress.coerceIn(0f, 1f))
                        alpha = (swipeProgress * 1.2f).coerceIn(0f, 1f)
                    }
                    .clip(CircleShape)
                    .background(if (isThresholdReached) WdAccentBlue else MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Reply,
                    contentDescription = "Responder",
                    tint = if (isThresholdReached) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Message Content Row with horizontal drag gesture
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (isOwn) 54.dp else 2.dp,
                    end = if (isOwn) 2.dp else 54.dp
                )
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .draggable(
                    state = rememberDraggableState { delta ->
                        val current = offsetX.value
                        val damped = current + delta * 0.65f
                        coroutineScope.launch {
                            offsetX.snapTo(damped.coerceIn(-170f, 170f))
                        }
                    },
                    orientation = Orientation.Horizontal,
                    onDragStopped = {
                        if (kotlin.math.abs(offsetX.value) >= triggerThresholdPx) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onReply()
                        }
                        coroutineScope.launch {
                            offsetX.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                        }
                    }
                ),
            horizontalArrangement = if (isOwn) Arrangement.End else Arrangement.Start
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .clip(bubbleShape)
                    .background(
                        if (isOwn) WdAccentBlue.copy(alpha = 0.13f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (isOwn) WdAccentBlue.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                        shape = bubbleShape
                    )
                    .padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
            // Card Header: Author badge, time, actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isOwn) WdAccentBlue else MaterialTheme.colorScheme.primary)
                    )
                    Text(
                        text = message.username,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isOwn) WdAccentBlue else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = message.time,
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                    if (message.edited) {
                        Text(
                            text = "(editado)",
                            fontSize = 9.5.sp,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                        )
                    }

                    // Reply action for everyone
                    IconButton(onClick = onReply, modifier = Modifier.size(24.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Reply,
                            contentDescription = "Responder",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    if (isOwn) {
                        IconButton(onClick = onEdit, modifier = Modifier.size(24.dp)) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Editar",
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Eliminar",
                                tint = WdDangerRed.copy(alpha = 0.8f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            // Quoted Reply Box (if this message is replying to another message)
            if (message.replyTo != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        .clickable { onScrollToReplied(message.replyTo.id) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(WdAccentBlue)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "@${message.replyTo.username}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = WdAccentBlue
                        )
                        Text(
                            text = message.replyTo.text,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Media Embeds & Attachments
            if (message.media != null) {
                when {
                    message.media.type == "voice" -> {
                        AudioWaveformPill(
                            message = message,
                            playbackState = playbackState,
                            isCurrentUser = isOwn,
                            onPlayToggle = onPlayAudio,
                            onSeek = onSeekAudio
                        )
                    }
                    message.media.type == "gif" || message.media.isGif == true -> {
                        val gifUrl = message.media.url
                        val isVideoFormat = gifUrl.let { url ->
                            url.endsWith(".mp4", ignoreCase = true) ||
                            url.endsWith(".webm", ignoreCase = true) ||
                            url.endsWith(".mov", ignoreCase = true) ||
                            url.endsWith(".m4v", ignoreCase = true) ||
                            url.contains("/gifs/")
                        }

                        if (isVideoFormat) {
                            val videoUri = Uri.parse(gifUrl)
                            LoopingVideoGif(
                                videoUri = videoUri,
                                authHeader = authHeader,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 120.dp, max = 220.dp)
                                    .clip(RoundedCornerShape(14.dp)),
                                onClick = {
                                    onPlayVideo(
                                        VideoPlaybackRequest(
                                            type = "direct",
                                            url = gifUrl,
                                            directVideoUrl = gifUrl,
                                            title = message.media.name ?: "GIF / Video",
                                            messageId = message.id
                                        )
                                    )
                                }
                            )
                        } else {
                            val gifRequest = remember(gifUrl) {
                                ImageRequest.Builder(context)
                                    .data(gifUrl)
                                    .repeatCount(-1)
                                    .crossfade(false)
                                    .build()
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { onViewImage(gifUrl) }
                            ) {
                                AsyncImage(
                                    model = gifRequest,
                                    contentDescription = "GIF",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 120.dp, max = 240.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                )
                            }
                        }
                    }
                    message.media.type == "image" -> {
                        AsyncImage(
                            model = message.media.url,
                            contentDescription = "Imagen",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp, max = 280.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onViewImage(message.media.url) }
                        )
                    }
                    message.media.type == "video" -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black)
                                .clickable {
                                    onPlayVideo(
                                        VideoPlaybackRequest(
                                            type = "direct",
                                            url = message.media.url,
                                            directVideoUrl = message.media.url,
                                            title = message.media.name ?: "Video",
                                            messageId = message.id
                                        )
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(WdAccentBlue),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }
                    }
                    message.media.type == "file" -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(WdAccentBlue),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.AttachFile, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = message.media.name ?: "Archivo",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Adjunto",
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                }
            }

            // Text Body & URL Video / Image / GIF / OpenGraph previews
            if (message.message.isNotBlank()) {
                val urls = Regex("""https?://[^\s<]+""").findAll(message.message).map { it.value }.toList()

                if (urls.isEmpty()) {
                    Text(
                        text = message.message,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    com.example.ui.components.ClickableUrlText(
                        text = message.message,
                        style = androidx.compose.ui.text.TextStyle(
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        onUrlClick = { clickedUrl ->
                            val targetOpenUrl = if (isInstagramStoryUrl(clickedUrl)) {
                                toOgInstagramStoryUrl(clickedUrl)
                            } else clickedUrl
                            try {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetOpenUrl)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            } catch (_: Exception) {
                                Toast.makeText(context, "No se pudo abrir el enlace", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }

                if (urls.isNotEmpty()) {
                    val firstUrl = urls[0]
                    val cleanUrl = firstUrl.split("?").firstOrNull() ?: firstUrl
                    val isDirectImage = cleanUrl.endsWith(".jpg", ignoreCase = true) ||
                            cleanUrl.endsWith(".jpeg", ignoreCase = true) ||
                            cleanUrl.endsWith(".png", ignoreCase = true) ||
                            cleanUrl.endsWith(".webp", ignoreCase = true) ||
                            cleanUrl.endsWith(".bmp", ignoreCase = true) ||
                            cleanUrl.endsWith(".svg", ignoreCase = true)
                    val isDirectGifOrVideo = cleanUrl.endsWith(".gif", ignoreCase = true) ||
                            cleanUrl.endsWith(".mp4", ignoreCase = true) ||
                            cleanUrl.endsWith(".webm", ignoreCase = true) ||
                            cleanUrl.endsWith(".mov", ignoreCase = true) ||
                            cleanUrl.endsWith(".m4v", ignoreCase = true) ||
                            cleanUrl.contains("/gifs/")

                    val ytId = extractYouTubeId(firstUrl)
                    val isTikTok = firstUrl.contains("tiktok.com")
                    val isTwitter = firstUrl.contains("twitter.com") || firstUrl.contains("x.com") || firstUrl.contains("fixupx.com") || firstUrl.contains("fxtwitter.com")
                    val isInstagramStory = isInstagramStoryUrl(firstUrl)
                    val normalizedStoryUrl = if (isInstagramStory) toOgInstagramStoryUrl(firstUrl) else firstUrl

                    LaunchedEffect(firstUrl) {
                        if (!isDirectImage && !isDirectGifOrVideo) {
                            onResolveEmbed(normalizedStoryUrl)
                        }
                    }

                    if (isDirectGifOrVideo) {
                        val isVideo = cleanUrl.endsWith(".mp4", ignoreCase = true) ||
                                cleanUrl.endsWith(".webm", ignoreCase = true) ||
                                cleanUrl.endsWith(".mov", ignoreCase = true) ||
                                cleanUrl.endsWith(".m4v", ignoreCase = true) ||
                                cleanUrl.contains("/gifs/")

                        if (isVideo) {
                            val videoUri = Uri.parse(firstUrl)
                            LoopingVideoGif(
                                videoUri = videoUri,
                                authHeader = authHeader,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 120.dp, max = 220.dp)
                                    .clip(RoundedCornerShape(14.dp)),
                                onClick = {
                                    onPlayVideo(
                                        VideoPlaybackRequest(
                                            type = "direct",
                                            url = firstUrl,
                                            directVideoUrl = firstUrl,
                                            title = "GIF / Video",
                                            messageId = message.id
                                        )
                                    )
                                }
                            )
                        } else {
                            val gifRequest = remember(firstUrl) {
                                ImageRequest.Builder(context)
                                    .data(firstUrl)
                                    .repeatCount(-1)
                                    .crossfade(false)
                                    .build()
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { onViewImage(firstUrl) }
                            ) {
                                AsyncImage(
                                    model = gifRequest,
                                    contentDescription = "GIF",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 120.dp, max = 240.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                )
                            }
                        }
                    } else if (isDirectImage) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onViewImage(firstUrl) }
                        ) {
                            AsyncImage(
                                model = firstUrl,
                                contentDescription = "Imagen",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 120.dp, max = 280.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                        }
                    } else if (ytId.isNotEmpty()) {
                        val thumbUrl = videoEmbedInfo?.thumbnailUrl ?: "https://img.youtube.com/vi/$ytId/hqdefault.jpg"
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black)
                                .clickable {
                                    onPlayVideo(
                                        VideoPlaybackRequest(
                                            type = "youtube",
                                            url = firstUrl,
                                            videoId = ytId,
                                            title = videoEmbedInfo?.title ?: "YouTube Video",
                                            messageId = message.id
                                        )
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = thumbUrl,
                                contentDescription = "YouTube Thumbnail",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(WdAccentBlue.copy(alpha = 0.9f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }
                    } else if (isTikTok) {
                        val thumbUrl = videoEmbedInfo?.thumbnailUrl
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 10f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF121212))
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                                .clickable {
                                    onPlayVideo(
                                        VideoPlaybackRequest(
                                            type = "tiktok",
                                            url = firstUrl,
                                            directVideoUrl = videoEmbedInfo?.directVideoUrl,
                                            title = videoEmbedInfo?.title ?: "TikTok Video",
                                            author = videoEmbedInfo?.author,
                                            messageId = message.id
                                        )
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (!thumbUrl.isNullOrEmpty()) {
                                AsyncImage(
                                    model = thumbUrl,
                                    contentDescription = "TikTok Thumbnail",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                            }

                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.75f))
                                    .border(1.5.dp, Color.White, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Play TikTok", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }
                    } else if (isTwitter) {
                        val thumbUrl = videoEmbedInfo?.thumbnailUrl
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black)
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                                .clickable {
                                    onPlayVideo(
                                        VideoPlaybackRequest(
                                            type = "twitter",
                                            url = firstUrl,
                                            videoId = videoEmbedInfo?.videoId,
                                            title = videoEmbedInfo?.title ?: "Video de 𝕏",
                                            author = videoEmbedInfo?.author,
                                            directVideoUrl = videoEmbedInfo?.directVideoUrl,
                                            messageId = message.id
                                        )
                                    )
                                }
                        ) {
                            Column {
                                if (!thumbUrl.isNullOrEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .background(Color.Black),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AsyncImage(
                                            model = thumbUrl,
                                            contentDescription = "Twitter Thumbnail",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.7f))
                                                .border(1.5.dp, Color.White, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(28.dp))
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "𝕏 • ${videoEmbedInfo?.author ?: "Video"}",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Ver",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = WdAccentBlue
                                    )
                                }
                            }
                        }
                    } else if (isInstagramStory) {
                        val thumbUrl = videoEmbedInfo?.thumbnailUrl
                        val (parsedAuthor, parsedStoryId) = extractInstagramStoryInfo(normalizedStoryUrl)
                        val displayAuthor = videoEmbedInfo?.author ?: parsedAuthor
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(9f / 12f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF14101A))
                                .border(1.dp, Color(0xFFE1306C).copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .clickable {
                                    onPlayVideo(
                                        VideoPlaybackRequest(
                                            type = "instagram_story",
                                            url = normalizedStoryUrl,
                                            videoId = videoEmbedInfo?.videoId ?: parsedStoryId,
                                            title = videoEmbedInfo?.title?.takeIf { it.isNotBlank() }
                                                ?: if (!displayAuthor.isNullOrBlank()) "Story de @$displayAuthor" else "Story de Instagram",
                                            author = displayAuthor,
                                            directVideoUrl = videoEmbedInfo?.directVideoUrl,
                                            messageId = message.id
                                        )
                                    )
                                }
                                .testTag("instagram_story_preview_${message.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!thumbUrl.isNullOrEmpty()) {
                                AsyncImage(
                                    model = thumbUrl,
                                    contentDescription = "Instagram Story Thumbnail",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.32f))
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.72f))
                                    .border(1.5.dp, Color(0xFFE1306C), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Ver Story",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .background(Color.Black.copy(alpha = 0.72f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (!displayAuthor.isNullOrBlank()) "IG Story • @$displayAuthor" else "Instagram Story",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "Ver",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    color = Color(0xFFE1306C)
                                )
                            }
                        }
                    } else {
                        // Generic Web Preview Card (Open Graph via Proxy)
                        val host = try { Uri.parse(firstUrl).host?.removePrefix("www.") ?: firstUrl } catch (_: Exception) { firstUrl }
                        val title = videoEmbedInfo?.title?.takeIf { it.isNotBlank() } ?: host
                        val desc = videoEmbedInfo?.description?.takeIf { it.isNotBlank() }
                        val img = videoEmbedInfo?.thumbnailUrl?.takeIf { it.isNotBlank() }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                                .clickable {
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(firstUrl)).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "No se pudo abrir el enlace", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                .padding(14.dp)
                        ) {
                            Column {
                                if (!img.isNullOrEmpty()) {
                                    AsyncImage(
                                        model = img,
                                        contentDescription = title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 220.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                }

                                Text(
                                    text = title,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    lineHeight = 20.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                if (!desc.isNullOrEmpty()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = desc,
                                        fontSize = 12.5.sp,
                                        lineHeight = 17.sp,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Language,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    )
                                    Text(
                                        text = host,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Seen Avatars Footer
            if (message.seenBy.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    message.seenBy.forEach { username ->
                        val userObj = cachedUsers.find { it.username == username }
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(WdAccentBlue)
                                .border(1.dp, MaterialTheme.colorScheme.surface, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!userObj?.profileImage.isNullOrEmpty()) {
                                AsyncImage(
                                    model = userObj?.profileImage,
                                    contentDescription = username,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = username.take(1).uppercase(),
                                    color = Color.White,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
}

@Composable
fun LoopingVideoGif(
    videoUri: Uri,
    authHeader: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    Box(
        modifier = modifier
            .background(Color.Black)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    tag = videoUri.toString()
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setOnPreparedListener { mp ->
                        mp.isLooping = true
                        mp.setVolume(0f, 0f)
                        start()
                    }
                    setOnErrorListener { _, _, _ -> true }
                    if (authHeader != null && videoUri.scheme?.startsWith("http") == true) {
                        setVideoURI(videoUri, mapOf("Authorization" to authHeader))
                    } else {
                        setVideoURI(videoUri)
                    }
                }
            },
            update = { view ->
                if (view.tag != videoUri.toString()) {
                    view.tag = videoUri.toString()
                    if (authHeader != null && videoUri.scheme?.startsWith("http") == true) {
                        view.setVideoURI(videoUri, mapOf("Authorization" to authHeader))
                    } else {
                        view.setVideoURI(videoUri)
                    }
                    view.start()
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}
