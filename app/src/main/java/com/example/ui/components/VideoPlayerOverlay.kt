package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.repeatCount
import com.example.media.AudioPlaybackState
import com.example.model.AppConfig
import com.example.model.ChatMessage
import com.example.model.User
import com.example.model.VideoEmbedInfo
import com.example.model.VideoPlaybackRequest
import com.example.ui.theme.WdAccentBlue
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import okhttp3.Credentials

private val URL_REGEX = Regex("""https?://[^\s<]+""")

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun VideoPlayerOverlay(
    request: VideoPlaybackRequest,
    config: AppConfig,
    messages: List<ChatMessage> = emptyList(),
    cachedUsers: List<User> = emptyList(),
    videoEmbedCache: Map<String, VideoEmbedInfo> = emptyMap(),
    currentUser: User? = null,
    activeChatTitle: String? = null,
    audioPlaybackState: AudioPlaybackState = AudioPlaybackState(),
    onResolveEmbed: (String) -> Unit = {},
    onResolveTikTokDirect: (String) -> Unit = {},
    onPlayAudio: (ChatMessage) -> Unit = {},
    onSeekAudio: (Float) -> Unit = {},
    onReplyMessage: (ChatMessage) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    val authUser = if (config.webDavUsername.trim().isNotEmpty()) config.webDavUsername.trim() else currentUser?.username?.trim() ?: ""
    val authPass = if (config.webDavPassword.isNotEmpty()) config.webDavPassword else currentUser?.password ?: ""
    val authHeader = remember(authUser, authPass) {
        if (authUser.isNotEmpty() && authPass.isNotEmpty()) Credentials.basic(authUser, authPass) else null
    }

    // Snapshot messages reversed (newest at index 0 -> swipe UP goes to penultimate, previous, etc.)
    val feedMessages = remember(request.messageId, request.url) {
        messages.reversed()
    }
    val initialIndex = remember(feedMessages, request.messageId) {
        if (request.messageId != null) {
            feedMessages.indexOfFirst { it.id == request.messageId }
        } else {
            -1
        }
    }

    var isMuted by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (feedMessages.isNotEmpty() && initialIndex >= 0) {
                val pagerState = rememberPagerState(
                    initialPage = initialIndex,
                    pageCount = { feedMessages.size }
                )

                // Pre-resolve embeds for current and adjacent pages
                LaunchedEffect(pagerState.currentPage, feedMessages) {
                    val indicesToWarm = listOf(
                        pagerState.currentPage,
                        pagerState.currentPage + 1,
                        pagerState.currentPage - 1
                    ).filter { it in feedMessages.indices }

                    for (idx in indicesToWarm) {
                        val m = feedMessages[idx]
                        val firstUrl = URL_REGEX.find(m.message)?.value
                        if (firstUrl != null) {
                            val cleanUrl = firstUrl.substringBefore("?")
                            val isDirectMedia = isDirectImageUrl(cleanUrl) || isVideoFileUrl(cleanUrl) || cleanUrl.endsWith(".gif", ignoreCase = true)
                            if (!isDirectMedia) {
                                onResolveEmbed(firstUrl)
                                if (firstUrl.contains("tiktok.com")) {
                                    onResolveTikTokDirect(firstUrl)
                                }
                            }
                        }
                    }
                }

                VerticalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    key = { index -> feedMessages[index].id },
                    modifier = Modifier.fillMaxSize()
                ) { pageIndex ->
                    val msg = feedMessages[pageIndex]
                    val isCurrentPage = pagerState.currentPage == pageIndex
                    val firstUrl = remember(msg.id, msg.message) {
                        URL_REGEX.find(msg.message)?.value
                    }
                    val normalizedCacheKey = remember(firstUrl) {
                        firstUrl?.let { if (isInstagramStoryUrl(it)) toOgInstagramStoryUrl(it) else it }
                    }
                    val embedInfo = normalizedCacheKey?.let { videoEmbedCache[it] } ?: firstUrl?.let { videoEmbedCache[it] }

                    // If this is the initially opened message and request already had directVideoUrl/videoId, merge it
                    val effectiveEmbedInfo = remember(embedInfo, msg.id, request) {
                        if (msg.id == request.messageId) {
                            VideoEmbedInfo(
                                type = embedInfo?.type ?: request.type,
                                url = embedInfo?.url ?: request.url,
                                title = embedInfo?.title?.takeIf { it.isNotBlank() } ?: (request.title ?: ""),
                                description = embedInfo?.description,
                                thumbnailUrl = embedInfo?.thumbnailUrl,
                                directVideoUrl = embedInfo?.directVideoUrl ?: request.directVideoUrl,
                                videoId = embedInfo?.videoId ?: request.videoId,
                                author = embedInfo?.author ?: request.author
                            )
                        } else {
                            embedInfo
                        }
                    }

                    TikTokFeedPage(
                        message = msg,
                        pageIndex = pageIndex,
                        totalPages = feedMessages.size,
                        isCurrentPage = isCurrentPage,
                        isMuted = isMuted,
                        onToggleMute = { isMuted = !isMuted },
                        config = config,
                        authHeader = authHeader,
                        cachedUsers = cachedUsers,
                        embedInfo = effectiveEmbedInfo,
                        audioPlaybackState = audioPlaybackState,
                        activeChatTitle = activeChatTitle,
                        onPlayAudio = { onPlayAudio(msg) },
                        onSeekAudio = onSeekAudio,
                        onReply = { onReplyMessage(msg) },
                        onOpenUrl = { url -> openExternalUrl(context, url) },
                        onDismiss = onDismiss
                    )
                }
            } else {
                // Fallback single video view if opened outside a timeline
                SingleVideoFallback(
                    request = request,
                    config = config,
                    authHeader = authHeader,
                    isMuted = isMuted,
                    onToggleMute = { isMuted = !isMuted },
                    onDismiss = onDismiss
                )
            }
        }
    }
}

@Composable
private fun TikTokFeedPage(
    message: ChatMessage,
    pageIndex: Int,
    totalPages: Int,
    isCurrentPage: Boolean,
    isMuted: Boolean,
    onToggleMute: () -> Unit,
    config: AppConfig,
    authHeader: String?,
    cachedUsers: List<User>,
    embedInfo: VideoEmbedInfo?,
    audioPlaybackState: AudioPlaybackState,
    activeChatTitle: String?,
    onPlayAudio: () -> Unit,
    onSeekAudio: (Float) -> Unit,
    onReply: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val firstUrl = remember(message.id, message.message) {
        URL_REGEX.find(message.message)?.value
    }
    val cleanUrl = remember(firstUrl) { firstUrl?.substringBefore("?") ?: "" }
    val authorUser = remember(cachedUsers, message.username) {
        cachedUsers.find { it.username == message.username }
    }

    val mediaType = message.media?.type
    val mediaUrl = message.media?.url ?: ""

    val isVideoAttachment = mediaType == "video"
    val isGifAttachment = mediaType == "gif" || message.media?.isGif == true
    val isGifVideoAttachment = isGifAttachment && isVideoFileUrl(mediaUrl)
    val isImageAttachment = mediaType == "image"
    val isVoiceAttachment = mediaType == "voice"
    val isFileAttachment = mediaType == "file"

    val ytId = remember(firstUrl) { if (firstUrl != null) extractYouTubeId(firstUrl) else "" }
    val isTikTok = remember(firstUrl) { firstUrl?.contains("tiktok.com") == true }
    val isTwitter = remember(firstUrl) {
        firstUrl != null && (firstUrl.contains("twitter.com") || firstUrl.contains("x.com") ||
            firstUrl.contains("fixupx.com") || firstUrl.contains("fxtwitter.com"))
    }
    val isInstagramStory = remember(firstUrl) {
        firstUrl != null && isInstagramStoryUrl(firstUrl)
    }
    val storyPlayUrl = remember(firstUrl) {
        if (firstUrl != null && isInstagramStoryUrl(firstUrl)) toOgInstagramStoryUrl(firstUrl) else (firstUrl ?: "")
    }
    val isDirectUrlVideo = remember(cleanUrl) {
        cleanUrl.isNotEmpty() && isVideoFileUrl(cleanUrl)
    }
    val isDirectUrlGif = remember(cleanUrl) {
        cleanUrl.isNotEmpty() && cleanUrl.endsWith(".gif", ignoreCase = true)
    }
    val isDirectUrlImage = remember(cleanUrl) {
        cleanUrl.isNotEmpty() && isDirectImageUrl(cleanUrl)
    }

    val hasVideoContent = isVideoAttachment || isGifVideoAttachment || isDirectUrlVideo ||
        ytId.isNotEmpty() || isTikTok || isTwitter || isInstagramStory

    val actionOpenUrl = when {
        isInstagramStory && storyPlayUrl.isNotEmpty() -> storyPlayUrl
        firstUrl != null -> firstUrl
        mediaUrl.isNotEmpty() -> mediaUrl
        else -> null
    }

    var currentVideoPos by remember(message.id) { mutableIntStateOf(0) }
    var totalVideoDur by remember(message.id) { mutableIntStateOf(0) }
    var seekRequestMs by remember(message.id) { mutableIntStateOf(-1) }
    var isVideoPlayingState by remember(message.id) { mutableStateOf(true) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1. CENTER CONTENT LAYER
        when {
            isVideoAttachment -> {
                TikTokNativeVideoPlayer(
                    videoUrl = mediaUrl,
                    isActive = isCurrentPage,
                    isMuted = isMuted,
                    isLooping = true,
                    config = config,
                    authHeader = authHeader,
                    seekRequestMs = seekRequestMs,
                    onSeekHandled = { seekRequestMs = -1 },
                    onProgress = { pos, dur, playing ->
                        currentVideoPos = pos
                        totalVideoDur = dur
                        isVideoPlayingState = playing
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            isGifVideoAttachment -> {
                TikTokNativeVideoPlayer(
                    videoUrl = mediaUrl,
                    isActive = isCurrentPage,
                    isMuted = true, // GIFs are silent by default
                    isLooping = true,
                    config = config,
                    authHeader = authHeader,
                    seekRequestMs = seekRequestMs,
                    onSeekHandled = { seekRequestMs = -1 },
                    onProgress = { pos, dur, playing ->
                        currentVideoPos = pos
                        totalVideoDur = dur
                        isVideoPlayingState = playing
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            isGifAttachment || isImageAttachment -> {
                FullscreenMediaImage(
                    url = mediaUrl,
                    isGif = isGifAttachment,
                    modifier = Modifier.fillMaxSize()
                )
            }
            isVoiceAttachment -> {
                FullscreenVoiceMessageCard(
                    message = message,
                    playbackState = audioPlaybackState,
                    onPlayToggle = onPlayAudio,
                    onSeek = onSeekAudio,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 100.dp)
                )
            }
            isFileAttachment -> {
                FullscreenFileMessageCard(
                    filename = message.media?.name ?: "Archivo adjunto",
                    fileUrl = mediaUrl,
                    onOpen = { onOpenUrl(mediaUrl) },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 100.dp)
                )
            }
            isDirectUrlVideo -> {
                TikTokNativeVideoPlayer(
                    videoUrl = firstUrl!!,
                    isActive = isCurrentPage,
                    isMuted = isMuted || cleanUrl.contains("/gifs/"),
                    isLooping = true,
                    config = config,
                    authHeader = authHeader,
                    seekRequestMs = seekRequestMs,
                    onSeekHandled = { seekRequestMs = -1 },
                    onProgress = { pos, dur, playing ->
                        currentVideoPos = pos
                        totalVideoDur = dur
                        isVideoPlayingState = playing
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            isDirectUrlGif || isDirectUrlImage -> {
                FullscreenMediaImage(
                    url = firstUrl!!,
                    isGif = isDirectUrlGif,
                    modifier = Modifier.fillMaxSize()
                )
            }
            ytId.isNotEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    if (isCurrentPage) {
                        YouTubePlayerView(
                            videoId = ytId,
                            config = config,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                        )
                    } else {
                        val thumb = embedInfo?.thumbnailUrl ?: "https://img.youtube.com/vi/$ytId/hqdefault.jpg"
                        AsyncImage(
                            model = thumb,
                            contentDescription = "YouTube Thumbnail",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                        )
                    }
                }
            }
            isTikTok -> {
                val direct = embedInfo?.directVideoUrl
                var nativeFailed by remember(message.id, direct) { mutableStateOf(false) }
                if (!direct.isNullOrEmpty() && !nativeFailed) {
                    TikTokNativeVideoPlayer(
                        videoUrl = direct,
                        isActive = isCurrentPage,
                        isMuted = isMuted,
                        isLooping = true,
                        config = config,
                        authHeader = authHeader,
                        seekRequestMs = seekRequestMs,
                        onSeekHandled = { seekRequestMs = -1 },
                        onProgress = { pos, dur, playing ->
                            currentVideoPos = pos
                            totalVideoDur = dur
                            isVideoPlayingState = playing
                        },
                        onError = { nativeFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCurrentPage) {
                            TikTokEmbedView(
                                tiktokUrl = firstUrl!!,
                                videoId = embedInfo?.videoId,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 80.dp, bottom = 120.dp)
                                    .fillMaxSize()
                            )
                        } else {
                            if (!embedInfo?.thumbnailUrl.isNullOrEmpty()) {
                                AsyncImage(
                                    model = embedInfo?.thumbnailUrl,
                                    contentDescription = "TikTok Thumbnail",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                CircularProgressIndicator(color = WdAccentBlue)
                            }
                        }
                    }
                }
            }
            isTwitter -> {
                val direct = embedInfo?.directVideoUrl
                var nativeFailed by remember(message.id, direct) { mutableStateOf(false) }
                if (!direct.isNullOrEmpty() && direct.contains(".mp4") && !nativeFailed) {
                    TikTokNativeVideoPlayer(
                        videoUrl = direct,
                        isActive = isCurrentPage,
                        isMuted = isMuted,
                        isLooping = true,
                        config = config,
                        authHeader = authHeader,
                        seekRequestMs = seekRequestMs,
                        onSeekHandled = { seekRequestMs = -1 },
                        onProgress = { pos, dur, playing ->
                            currentVideoPos = pos
                            totalVideoDur = dur
                            isVideoPlayingState = playing
                        },
                        onError = { nativeFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCurrentPage) {
                            TwitterEmbedView(
                                twitterUrl = firstUrl!!,
                                tweetId = embedInfo?.videoId,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 260.dp, max = 480.dp)
                            )
                        } else if (!embedInfo?.thumbnailUrl.isNullOrEmpty()) {
                            AsyncImage(
                                model = embedInfo?.thumbnailUrl,
                                contentDescription = "Twitter Thumbnail",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 420.dp)
                            )
                        }
                    }
                }
            }
            isInstagramStory -> {
                val direct = embedInfo?.directVideoUrl
                var nativeFailed by remember(message.id, direct) { mutableStateOf(false) }
                if (!direct.isNullOrEmpty() && !nativeFailed) {
                    TikTokNativeVideoPlayer(
                        videoUrl = direct,
                        isActive = isCurrentPage,
                        isMuted = isMuted,
                        isLooping = true,
                        config = config,
                        authHeader = authHeader,
                        seekRequestMs = seekRequestMs,
                        onSeekHandled = { seekRequestMs = -1 },
                        onProgress = { pos, dur, playing ->
                            currentVideoPos = pos
                            totalVideoDur = dur
                            isVideoPlayingState = playing
                        },
                        onError = { nativeFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCurrentPage) {
                            InstagramStoryWebView(
                                storyUrl = storyPlayUrl,
                                isMuted = isMuted,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (!embedInfo?.thumbnailUrl.isNullOrEmpty()) {
                            AsyncImage(
                                model = embedInfo?.thumbnailUrl,
                                contentDescription = "Instagram Story Thumbnail",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            CircularProgressIndicator(color = Color(0xFFE1306C))
                        }
                    }
                }
            }
            else -> {
                // Fullscreen Message & Hyperlink / OpenGraph Preview Card
                FullscreenTextAndLinkCard(
                    message = message,
                    firstUrl = firstUrl,
                    embedInfo = embedInfo,
                    onOpenUrl = onOpenUrl,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // 2. TOP & BOTTOM GRADIENT SCRIMS (for crisp TikTok legibility)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                    )
                )
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                    )
                )
        )

        // 3. TOP OVERLAY HEADER
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeChatTitle ?: "Timeline",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${pageIndex + 1} / $totalPages",
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (pageIndex < totalPages - 1) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Desliza hacia arriba",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 11.sp
                        )
                    }
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(42.dp)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Cerrar",
                    tint = Color.White
                )
            }
        }

        // 4. RIGHT-SIDE TIKTOK ACTION RAIL
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 12.dp, bottom = 58.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Author Avatar
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(WdAccentBlue)
                    .border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (!authorUser?.profileImage.isNullOrEmpty()) {
                    AsyncImage(
                        model = authorUser?.profileImage,
                        contentDescription = message.username,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = message.username.take(1).uppercase().ifEmpty { "?" },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                }
            }

            // Mute/Unmute Toggle for Video
            if (hasVideoContent && ytId.isEmpty()) {
                TikTokRailButton(
                    icon = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    label = if (isMuted) "Silencio" else "Sonido",
                    onClick = onToggleMute
                )
            }

            // Open External Hyperlink Button (when URL or media URL exists)
            if (actionOpenUrl != null) {
                TikTokRailButton(
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    label = "Abrir",
                    onClick = { onOpenUrl(actionOpenUrl) }
                )
            }

            // Quick Reply Button
            TikTokRailButton(
                icon = Icons.AutoMirrored.Filled.Reply,
                label = "Responder",
                onClick = onReply
            )
        }

        // 5. BOTTOM-LEFT AUTHOR & CAPTION OVERLAY
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 80.dp, bottom = 36.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "@${message.username}",
                    color = Color.White,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                if (message.time.isNotBlank()) {
                    Text(
                        text = "• ${message.time}",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp
                    )
                }
            }

            if (message.replyTo != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "↩ @${message.replyTo.username}: ${message.replyTo.text}",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Show caption text at bottom for media/video pages (plain text pages show it centered in FullscreenTextAndLinkCard)
            val isTextOrGenericCard = !isVideoAttachment && !isGifAttachment && !isImageAttachment &&
                !isVoiceAttachment && !isFileAttachment && !isDirectUrlVideo && !isDirectUrlGif &&
                !isDirectUrlImage && ytId.isEmpty() && !isTikTok && !isTwitter && !isInstagramStory

            if (!isTextOrGenericCard && message.message.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                ClickableUrlText(
                    text = message.message,
                    style = TextStyle(
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = 13.5.sp,
                        lineHeight = 18.sp
                    ),
                    maxLines = 4,
                    onUrlClick = onOpenUrl
                )
            } else if (!isTextOrGenericCard && !embedInfo?.title.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = embedInfo?.title ?: "",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 6. SLEEK TIKTOK BOTTOM PROGRESS BAR (when native video is playing)
        if (totalVideoDur > 0 && hasVideoContent && ytId.isEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 2.dp)
            ) {
                Slider(
                    value = (currentVideoPos.toFloat() / totalVideoDur.toFloat()).coerceIn(0f, 1f),
                    onValueChange = { fraction ->
                        seekRequestMs = (fraction * totalVideoDur).toInt()
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                )
            }
        }
    }
}

@Composable
private fun TikTokRailButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(23.dp)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun FullscreenMediaImage(
    url: String,
    isGif: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val request = remember(url, isGif) {
        ImageRequest.Builder(context)
            .data(url)
            .apply { if (isGif) repeatCount(-1) }
            .crossfade(!isGif)
            .build()
    }
    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = request,
            contentDescription = if (isGif) "GIF" else "Imagen",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun FullscreenTextAndLinkCard(
    message: ChatMessage,
    firstUrl: String?,
    embedInfo: VideoEmbedInfo?,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val urls = remember(message.message) {
        URL_REGEX.findAll(message.message).map { it.value }.toList()
    }

    Box(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0E1320), Color(0xFF070910), Color.Black)
                )
            )
            .padding(start = 20.dp, end = 76.dp, top = 96.dp, bottom = 110.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.Center
        ) {
            if (message.message.isNotBlank()) {
                val fontSize = if (message.message.length < 140) 21.sp else 16.5.sp
                val lineHeight = if (message.message.length < 140) 29.sp else 23.sp

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                        .padding(20.dp)
                ) {
                    ClickableUrlText(
                        text = message.message,
                        style = TextStyle(
                            color = Color.White,
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            fontWeight = FontWeight.Medium
                        ),
                        onUrlClick = onOpenUrl
                    )
                }
            }

            if (firstUrl != null) {
                Spacer(modifier = Modifier.height(14.dp))
                val host = remember(firstUrl) {
                    try { Uri.parse(firstUrl).host?.removePrefix("www.") ?: firstUrl } catch (_: Exception) { firstUrl }
                }
                val ogTitle = embedInfo?.title?.takeIf { it.isNotBlank() } ?: host
                val ogDesc = embedInfo?.description?.takeIf { it.isNotBlank() }
                val ogImg = embedInfo?.thumbnailUrl?.takeIf { it.isNotBlank() }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF161C2C))
                        .border(1.dp, WdAccentBlue.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                        .clickable { onOpenUrl(firstUrl) }
                        .padding(14.dp)
                ) {
                    if (!ogImg.isNullOrEmpty()) {
                        AsyncImage(
                            model = ogImg,
                            contentDescription = ogTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    Text(
                        text = ogTitle,
                        color = Color.White,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!ogDesc.isNullOrEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = ogDesc,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(WdAccentBlue.copy(alpha = 0.18f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = null,
                                tint = WdAccentBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = host,
                                color = Color(0xFF8EC5FF),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Abrir enlace",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Extra links if message contains more than 1 URL
            if (urls.size > 1) {
                Spacer(modifier = Modifier.height(10.dp))
                urls.drop(1).forEach { extraUrl ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable { onOpenUrl(extraUrl) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = extraUrl,
                            color = Color(0xFF7BB8FF),
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Abrir enlace",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FullscreenVoiceMessageCard(
    message: ChatMessage,
    playbackState: AudioPlaybackState,
    onPlayToggle: () -> Unit,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val isThisPlaying = playbackState.currentMsgId == message.id && playbackState.isPlaying
    val isThisCurrent = playbackState.currentMsgId == message.id

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF141824))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.GraphicEq,
                contentDescription = null,
                tint = WdAccentBlue,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Nota de voz de @${message.username}",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(20.dp))

            IconButton(
                onClick = onPlayToggle,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(WdAccentBlue)
            ) {
                Icon(
                    imageVector = if (isThisPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isThisPlaying) "Pausar" else "Reproducir",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }

            if (isThisCurrent && playbackState.durationMs > 0) {
                Spacer(modifier = Modifier.height(16.dp))
                Slider(
                    value = (playbackState.currentPositionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f),
                    onValueChange = onSeek,
                    colors = SliderDefaults.colors(
                        thumbColor = WdAccentBlue,
                        activeTrackColor = WdAccentBlue,
                        inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun FullscreenFileMessageCard(
    filename: String,
    fileUrl: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF141824))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                .clickable { onOpen() }
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(WdAccentBlue.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AttachFile,
                    contentDescription = null,
                    tint = WdAccentBlue,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = filename,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(WdAccentBlue)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Abrir archivo",
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun ClickableUrlText(
    text: String,
    style: TextStyle,
    maxLines: Int = Int.MAX_VALUE,
    onUrlClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val annotatedString: AnnotatedString = remember(text) {
        buildAnnotatedString {
            var lastIdx = 0
            URL_REGEX.findAll(text).forEach { match ->
                append(text.substring(lastIdx, match.range.first))
                pushStringAnnotation(tag = "URL", annotation = match.value)
                withStyle(
                    SpanStyle(
                        color = Color(0xFF5EB5FF),
                        textDecoration = TextDecoration.Underline,
                        fontWeight = FontWeight.SemiBold
                    )
                ) {
                    append(match.value)
                }
                pop()
                lastIdx = match.range.last + 1
            }
            if (lastIdx < text.length) {
                append(text.substring(lastIdx))
            }
        }
    }

    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    Text(
        text = annotatedString,
        style = style,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { textLayoutResult = it },
        modifier = modifier.pointerInput(annotatedString) {
            detectTapGestures { offset ->
                val layout = textLayoutResult ?: return@detectTapGestures
                val position = layout.getOffsetForPosition(offset)
                annotatedString.getStringAnnotations(tag = "URL", start = position, end = position)
                    .firstOrNull()?.let { annotation ->
                        onUrlClick(annotation.item)
                    }
            }
        }
    )
}

@Composable
fun TikTokNativeVideoPlayer(
    videoUrl: String,
    isActive: Boolean,
    isMuted: Boolean,
    isLooping: Boolean = true,
    config: AppConfig,
    authHeader: String?,
    seekRequestMs: Int = -1,
    onSeekHandled: () -> Unit = {},
    onProgress: (posMs: Int, durMs: Int, isPlaying: Boolean) -> Unit = { _, _, _ -> },
    onError: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var userPaused by remember(videoUrl) { mutableStateOf(false) }
    var isPrepared by remember(videoUrl) { mutableStateOf(false) }
    var isBuffering by remember(videoUrl) { mutableStateOf(true) }
    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var videoWidth by remember(videoUrl) { mutableIntStateOf(0) }
    var videoHeight by remember(videoUrl) { mutableIntStateOf(0) }

    fun applyTransformMatrix(tv: TextureView, vw: Int, vh: Int) {
        if (vw <= 0 || vh <= 0 || tv.width <= 0 || tv.height <= 0) return
        val viewWidth = tv.width.toFloat()
        val viewHeight = tv.height.toFloat()
        val viewRatio = viewWidth / viewHeight
        val videoRatio = vw.toFloat() / vh.toFloat()
        val scaleX: Float
        val scaleY: Float
        if (videoRatio > viewRatio) {
            scaleX = 1f
            scaleY = viewRatio / videoRatio
        } else {
            scaleX = videoRatio / viewRatio
            scaleY = 1f
        }
        val matrix = Matrix()
        matrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
        tv.setTransform(matrix)
    }

    // Apply mute changes immediately
    LaunchedEffect(isMuted, isPrepared) {
        mediaPlayerRef?.let { mp ->
            if (isPrepared) {
                val vol = if (isMuted) 0f else 1f
                runCatching { mp.setVolume(vol, vol) }
            }
        }
    }

    // Play/pause based on active page & user tap
    LaunchedEffect(isActive, userPaused, isPrepared) {
        val mp = mediaPlayerRef ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        runCatching {
            if (isActive && !userPaused) {
                if (!mp.isPlaying) mp.start()
            } else {
                if (mp.isPlaying) mp.pause()
                if (!isActive) {
                    userPaused = false
                }
            }
        }
    }

    // Handle external seek
    LaunchedEffect(seekRequestMs) {
        if (seekRequestMs >= 0 && isPrepared) {
            runCatching { mediaPlayerRef?.seekTo(seekRequestMs) }
            onSeekHandled()
        }
    }

    // Progress ticker while active
    LaunchedEffect(isActive, isPrepared) {
        while (isActive && isCoroutineActive()) {
            delay(200)
            val mp = mediaPlayerRef
            if (mp != null && isPrepared) {
                runCatching {
                    onProgress(mp.currentPosition, mp.duration, mp.isPlaying)
                }
            }
        }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .pointerInput(videoUrl) {
                detectTapGestures(
                    onTap = {
                        userPaused = !userPaused
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    textureViewRef = this
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                            val surface = Surface(st)
                            val mp = MediaPlayer()
                            mediaPlayerRef = mp
                            try {
                                val uri = Uri.parse(videoUrl)
                                val webDavHost = try { Uri.parse(config.webDavBaseUrl).host } catch (_: Exception) { null }
                                val isWebDav = authHeader != null && (
                                    (webDavHost != null && uri.host.equals(webDavHost, ignoreCase = true)) ||
                                        videoUrl.startsWith(config.webDavBaseUrl.trimEnd('/'))
                                    )
                                if (isWebDav && authHeader != null) {
                                    mp.setDataSource(ctx, uri, mapOf("Authorization" to authHeader))
                                } else {
                                    mp.setDataSource(ctx, uri)
                                }
                                mp.setSurface(surface)
                                mp.isLooping = isLooping
                                mp.setOnPreparedListener { preparedMp ->
                                    isBuffering = false
                                    isPrepared = true
                                    videoWidth = preparedMp.videoWidth
                                    videoHeight = preparedMp.videoHeight
                                    applyTransformMatrix(this@apply, videoWidth, videoHeight)
                                    val vol = if (isMuted) 0f else 1f
                                    preparedMp.setVolume(vol, vol)
                                    if (isActive && !userPaused) {
                                        preparedMp.start()
                                    }
                                }
                                mp.setOnVideoSizeChangedListener { _, w, h ->
                                    videoWidth = w
                                    videoHeight = h
                                    applyTransformMatrix(this@apply, w, h)
                                }
                                mp.setOnInfoListener { _, what, _ ->
                                    if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) isBuffering = true
                                    if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END || what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                                        isBuffering = false
                                    }
                                    false
                                }
                                mp.setOnErrorListener { _, _, _ ->
                                    isBuffering = false
                                    onError?.invoke()
                                    true
                                }
                                mp.prepareAsync()
                            } catch (_: Exception) {
                                isBuffering = false
                                onError?.invoke()
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                            applyTransformMatrix(this@apply, videoWidth, videoHeight)
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            runCatching {
                                mediaPlayerRef?.stop()
                                mediaPlayerRef?.release()
                            }
                            mediaPlayerRef = null
                            isPrepared = false
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (isBuffering) {
            CircularProgressIndicator(color = WdAccentBlue)
        }

        // Centered Play indicator when paused by user tap (TikTok style)
        AnimatedVisibility(
            visible = userPaused && isPrepared,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Reproducir",
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(44.dp)
                )
            }
        }
    }

    DisposableEffect(videoUrl) {
        onDispose {
            runCatching {
                mediaPlayerRef?.stop()
                mediaPlayerRef?.release()
            }
            mediaPlayerRef = null
        }
    }
}

private suspend fun isCoroutineActive(): Boolean = kotlinx.coroutines.currentCoroutineContext().isActive

@Composable
private fun SingleVideoFallback(
    request: VideoPlaybackRequest,
    config: AppConfig,
    authHeader: String?,
    isMuted: Boolean,
    onToggleMute: () -> Unit,
    onDismiss: () -> Unit
) {
    var currentPos by remember { mutableIntStateOf(0) }
    var dur by remember { mutableIntStateOf(0) }
    var seekMs by remember { mutableIntStateOf(-1) }

    Box(modifier = Modifier.fillMaxSize()) {
        when (request.type) {
            "youtube" -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    YouTubePlayerView(
                        videoId = request.videoId ?: extractYouTubeId(request.url),
                        config = config,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                    )
                }
            }
            "tiktok" -> {
                if (!request.directVideoUrl.isNullOrEmpty()) {
                    TikTokNativeVideoPlayer(
                        videoUrl = request.directVideoUrl,
                        isActive = true,
                        isMuted = isMuted,
                        isLooping = true,
                        config = config,
                        authHeader = authHeader,
                        seekRequestMs = seekMs,
                        onSeekHandled = { seekMs = -1 },
                        onProgress = { p, d, _ -> currentPos = p; dur = d },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    TikTokEmbedView(
                        tiktokUrl = request.url,
                        videoId = request.videoId,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            "twitter" -> {
                var nativeFailed by remember { mutableStateOf(false) }
                val direct = request.directVideoUrl
                if (!direct.isNullOrEmpty() && direct.contains(".mp4") && !nativeFailed) {
                    TikTokNativeVideoPlayer(
                        videoUrl = direct,
                        isActive = true,
                        isMuted = isMuted,
                        isLooping = true,
                        config = config,
                        authHeader = authHeader,
                        seekRequestMs = seekMs,
                        onSeekHandled = { seekMs = -1 },
                        onProgress = { p, d, _ -> currentPos = p; dur = d },
                        onError = { nativeFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    TwitterEmbedView(
                        twitterUrl = request.url,
                        tweetId = request.videoId,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            "instagram_story" -> {
                var nativeFailed by remember(request.url, request.directVideoUrl) { mutableStateOf(false) }
                val direct = request.directVideoUrl
                if (!direct.isNullOrEmpty() && !nativeFailed) {
                    TikTokNativeVideoPlayer(
                        videoUrl = direct,
                        isActive = true,
                        isMuted = isMuted,
                        isLooping = true,
                        config = config,
                        authHeader = authHeader,
                        seekRequestMs = seekMs,
                        onSeekHandled = { seekMs = -1 },
                        onProgress = { p, d, _ -> currentPos = p; dur = d },
                        onError = { nativeFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    InstagramStoryWebView(
                        storyUrl = toOgInstagramStoryUrl(request.url),
                        isMuted = isMuted,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            else -> {
                if (!request.directVideoUrl.isNullOrEmpty()) {
                    TikTokNativeVideoPlayer(
                        videoUrl = request.directVideoUrl,
                        isActive = true,
                        isMuted = isMuted,
                        isLooping = true,
                        config = config,
                        authHeader = authHeader,
                        seekRequestMs = seekMs,
                        onSeekHandled = { seekMs = -1 },
                        onProgress = { p, d, _ -> currentPos = p; dur = d },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    WebViewEmbedPlayer(
                        embedUrl = request.url,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = request.title ?: "Reproductor de Video",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(42.dp)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color.White)
            }
        }

        if (dur > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Slider(
                    value = (currentPos.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
                    onValueChange = { seekMs = (it * dur).toInt() },
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private fun openExternalUrl(context: Context, url: String) {
    try {
        val targetUrl = if (isInstagramStoryUrl(url)) toOgInstagramStoryUrl(url) else url
        val clean = if (targetUrl.startsWith("http://") || targetUrl.startsWith("https://")) targetUrl else "https://$targetUrl"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "No se pudo abrir el enlace", Toast.LENGTH_SHORT).show()
    }
}

private fun isVideoFileUrl(url: String): Boolean {
    val clean = url.substringBefore("?")
    return clean.endsWith(".mp4", ignoreCase = true) ||
        clean.endsWith(".webm", ignoreCase = true) ||
        clean.endsWith(".mov", ignoreCase = true) ||
        clean.endsWith(".m4v", ignoreCase = true) ||
        clean.contains("/gifs/")
}

private fun isDirectImageUrl(url: String): Boolean {
    val clean = url.substringBefore("?")
    return clean.endsWith(".jpg", ignoreCase = true) ||
        clean.endsWith(".jpeg", ignoreCase = true) ||
        clean.endsWith(".png", ignoreCase = true) ||
        clean.endsWith(".webp", ignoreCase = true) ||
        clean.endsWith(".bmp", ignoreCase = true) ||
        clean.endsWith(".svg", ignoreCase = true)
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubePlayerView(
    videoId: String,
    config: AppConfig,
    modifier: Modifier = Modifier
) {
    val embedUrl = if (config.ytSource == "youtube") {
        "https://www.youtube-nocookie.com/embed/$videoId?autoplay=1&playsinline=1&fs=1"
    } else {
        val instance = config.invidiousInstance.trimEnd('/')
        "$instance/embed/$videoId?autoplay=1&playsinline=1"
    }

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.BLACK)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    useWideViewPort = true
                    loadWithOverviewMode = true
                }
                webChromeClient = WebChromeClient()
                webViewClient = WebViewClient()
                loadUrl(embedUrl)
            }
        },
        modifier = modifier
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TikTokEmbedView(
    tiktokUrl: String,
    videoId: String?,
    modifier: Modifier = Modifier
) {
    val id = videoId?.takeIf { it.isNotBlank() } ?: extractTikTokId(tiktokUrl)
    val embedUrl = if (id.isNotEmpty()) {
        "https://www.tiktok.com/player/v1/$id?autoplay=1"
    } else {
        if (tiktokUrl.contains("/embed/")) tiktokUrl else {
            "https://www.tiktok.com/embed/v2/?url=" + java.net.URLEncoder.encode(tiktokUrl, "UTF-8")
        }
    }

    val htmlContent = """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
          <style>
            * { margin: 0; padding: 0; box-sizing: border-box; }
            html, body {
              background-color: #000000;
              width: 100%;
              height: 100%;
              overflow: hidden;
              display: flex;
              justify-content: center;
              align-items: center;
            }
            iframe {
              width: 100%;
              height: 100%;
              border: 0;
            }
          </style>
        </head>
        <body>
          <iframe src="$embedUrl" allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share" allowfullscreen></iframe>
        </body>
        </html>
    """.trimIndent()

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.BLACK)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    userAgentString = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                }
                webChromeClient = WebChromeClient()
                webViewClient = WebViewClient()
                loadDataWithBaseURL("https://www.tiktok.com", htmlContent, "text/html", "UTF-8", null)
            }
        },
        modifier = modifier
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TwitterEmbedView(
    twitterUrl: String,
    tweetId: String?,
    modifier: Modifier = Modifier
) {
    val cleanUrl = if (twitterUrl.startsWith("http://") || twitterUrl.startsWith("https://")) twitterUrl else "https://$twitterUrl"
    val htmlContent = """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
          <style>
            * { margin: 0; padding: 0; box-sizing: border-box; }
            html, body {
              background-color: #000000;
              color: #ffffff;
              width: 100%;
              height: 100%;
              display: flex;
              justify-content: center;
              align-items: center;
              overflow-x: hidden;
            }
            .wrapper {
              width: 100%;
              max-width: 500px;
              padding: 12px;
              display: flex;
              justify-content: center;
              align-items: center;
            }
            .twitter-tweet {
              margin: 0 auto !important;
            }
          </style>
          <script async src="https://platform.twitter.com/widgets.js" charset="utf-8"></script>
        </head>
        <body>
          <div class="wrapper">
            <blockquote class="twitter-tweet" data-theme="dark" data-media-max-view="true" data-align="center">
              <a href="$cleanUrl"></a>
            </blockquote>
          </div>
        </body>
        </html>
    """.trimIndent()

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.BLACK)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    userAgentString = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                }
                webChromeClient = WebChromeClient()
                webViewClient = WebViewClient()
                loadDataWithBaseURL("https://platform.twitter.com", htmlContent, "text/html", "UTF-8", null)
            }
        },
        modifier = modifier
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewEmbedPlayer(
    embedUrl: String,
    modifier: Modifier = Modifier
) {
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.BLACK)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                }
                webChromeClient = WebChromeClient()
                webViewClient = WebViewClient()
                loadUrl(embedUrl)
            }
        },
        modifier = modifier
    )
}

/**
 * WebView personalizado que cede el desplazamiento vertical al VerticalPager tipo TikTok
 * para poder deslizar arriba/abajo entre videos e historias sin quedar atrapado.
 */
private class StoryEmbedWebView(context: Context) : WebView(context) {
    private var startX = 0f
    private var startY = 0f
    private val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                startX = event.x
                startY = event.y
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                val dx = kotlin.math.abs(event.x - startX)
                val dy = kotlin.math.abs(event.y - startY)
                if (dy > touchSlop && dy > dx) {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return false
                }
            }
        }
        val handled = super.dispatchTouchEvent(event)
        parent?.requestDisallowInterceptTouchEvent(false)
        return handled
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InstagramStoryWebView(
    storyUrl: String,
    isMuted: Boolean,
    modifier: Modifier = Modifier
) {
    val normalizedUrl = remember(storyUrl) { toOgInstagramStoryUrl(storyUrl) }

    AndroidView(
        factory = { ctx ->
            StoryEmbedWebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.BLACK)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = android.view.View.OVER_SCROLL_NEVER
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    userAgentString = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                }
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        val muteJs = if (isMuted) "true" else "false"
                        view?.evaluateJavascript(
                            """
                            (function() {
                              document.documentElement.style.backgroundColor = '#000';
                              document.body.style.backgroundColor = '#000';
                              document.body.style.margin = '0';
                              document.body.style.overflow = 'hidden';
                              document.querySelectorAll('video').forEach(function(v) {
                                v.setAttribute('playsinline', '');
                                v.setAttribute('autoplay', '');
                                v.loop = true;
                                v.muted = $muteJs;
                                try { v.play(); } catch(e) {}
                              });
                            })();
                            """.trimIndent(),
                            null
                        )
                    }
                }
                loadUrl(normalizedUrl)
            }
        },
        update = { webView ->
            val muteJs = if (isMuted) "true" else "false"
            webView.evaluateJavascript(
                "document.querySelectorAll('video').forEach(function(v){ v.muted = $muteJs; });",
                null
            )
        },
        onRelease = { webView ->
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        },
        modifier = modifier
    )
}

fun extractYouTubeId(url: String): String {
    if (url.isBlank()) return ""
    val pattern = Regex("""(?:youtu\.be/|(?:[a-zA-Z0-9-]+\.)?youtube\.com/(?:embed/|v/|shorts/|live/|clip/|(?:watch\?.*v=)))([\w-]{11})""", RegexOption.IGNORE_CASE)
    val m = pattern.find(url)
    if (m != null && m.groupValues.size > 1) {
        return m.groupValues[1]
    }
    val fallback = Regex("""[?&]v=([\w-]{11})""", RegexOption.IGNORE_CASE).find(url)
    return fallback?.groupValues?.getOrNull(1) ?: ""
}

fun extractTikTokId(url: String): String {
    if (url.isBlank()) return ""
    val pattern = Regex("""(?:/video/|/v/|/embed/|/v2/|/t/|item_id=)(\d{15,22})""")
    val m = pattern.find(url)
    if (m != null && m.groupValues.size > 1) {
        return m.groupValues[1]
    }
    val patternDigits = Regex("""\b(\d{18,21})\b""")
    val mDigits = patternDigits.find(url)
    return mDigits?.groupValues?.getOrNull(1) ?: ""
}

private val INSTAGRAM_STORY_URL_REGEX = Regex(
    """https?://(?:[a-zA-Z0-9-]+\.)?(?:instagram\.com|oginstagram\.com)/stories/([^\s<]+)""",
    RegexOption.IGNORE_CASE
)

fun isInstagramStoryUrl(url: String): Boolean {
    if (url.isBlank()) return false
    return INSTAGRAM_STORY_URL_REGEX.containsMatchIn(url)
}

/**
 * Normaliza cualquier URL de Instagram Stories al dominio d.oginstagram.com.
 */
fun toOgInstagramStoryUrl(url: String): String {
    if (url.isBlank()) return url
    return INSTAGRAM_STORY_URL_REGEX.replace(url) { match ->
        "https://d.oginstagram.com/stories/${match.groupValues[1]}"
    }
}

/**
 * Reemplaza URLs de Instagram Stories dentro de un texto por el dominio d.oginstagram.com.
 */
fun rewriteInstagramStoryUrlsInText(text: String): String {
    if (text.isBlank()) return text
    return INSTAGRAM_STORY_URL_REGEX.replace(text) { match ->
        "https://d.oginstagram.com/stories/${match.groupValues[1]}"
    }
}

/**
 * Extrae (username, storyId) de una URL de story de Instagram.
 */
fun extractInstagramStoryInfo(url: String): Pair<String?, String?> {
    val fullMatch = Regex(
        """(?:instagram\.com|oginstagram\.com)/stories/([^/?#]+)/(\d+)""",
        RegexOption.IGNORE_CASE
    ).find(url)
    if (fullMatch != null) {
        return fullMatch.groupValues[1].takeIf { it.isNotBlank() } to
            fullMatch.groupValues[2].takeIf { it.isNotBlank() }
    }
    val userOnly = Regex(
        """(?:instagram\.com|oginstagram\.com)/stories/([^/?#]+)""",
        RegexOption.IGNORE_CASE
    ).find(url)
    return userOnly?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() } to null
}

private val GENERIC_HTTP_URL_REGEX = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

/**
 * Extrae el enlace principal de un texto compartido (priorizando enlaces cortos de TikTok
 * como https://vm.tiktok.com/... o https://vt.tiktok.com/... frente a enlaces promocionales).
 */
fun extractPrimarySharedUrl(text: String): String? {
    val urls = GENERIC_HTTP_URL_REGEX.findAll(text)
        .map { it.value.trimEnd(',', '.', ';', ')', ']') }
        .filter { it.isNotBlank() }
        .toList()
    if (urls.isEmpty()) return null

    return urls.firstOrNull {
        it.startsWith("https://vm.tiktok.com/", ignoreCase = true) ||
            it.startsWith("http://vm.tiktok.com/", ignoreCase = true) ||
            it.startsWith("https://vt.tiktok.com/", ignoreCase = true) ||
            it.startsWith("http://vt.tiktok.com/", ignoreCase = true)
    } ?: urls.firstOrNull {
        !it.contains("tiktok.com/tiktoklite", ignoreCase = true)
    } ?: urls.first()
}

/**
 * Limpia el texto recibido al compartir desde apps externas:
 * si incluye URL(s), conserva únicamente el primer enlace principal limpio (por ejemplo,
 * https://vm.tiktok.com/ZN8mP6esY/ sin texto promocional ni enlaces extra de descarga).
 */
fun cleanExternalSharedText(text: String, subject: String? = null): String {
    val cleanText = text.trim()
    val cleanSubject = subject?.trim()?.takeIf { it.isNotBlank() }

    val primaryFromText = extractPrimarySharedUrl(cleanText)
    if (!primaryFromText.isNullOrBlank()) {
        return rewriteInstagramStoryUrlsInText(primaryFromText)
    }

    val primaryFromSubject = cleanSubject?.let { extractPrimarySharedUrl(it) }
    if (!primaryFromSubject.isNullOrBlank()) {
        return rewriteInstagramStoryUrlsInText(primaryFromSubject)
    }

    val fallback = cleanText.ifBlank { cleanSubject ?: "" }
    return rewriteInstagramStoryUrlsInText(fallback)
}

/**
 * Si el usuario pega directamente el texto promocional completo de TikTok / TikTok Lite
 * en el cuadro de mensaje, extrae solo el enlace principal de TikTok.
 */
fun cleanOutgoingMessageText(text: String): String {
    val trimmed = text.trim()
    if (trimmed.isBlank()) return trimmed

    val hasTikTokPromo = trimmed.contains("tiktok.com/tiktoklite", ignoreCase = true) ||
        trimmed.contains("compartido a través de TikTok", ignoreCase = true) ||
        trimmed.contains("shared via TikTok", ignoreCase = true) ||
        trimmed.contains("descarga TikTok Lite", ignoreCase = true)

    val result = if (hasTikTokPromo) {
        extractPrimarySharedUrl(trimmed) ?: trimmed
    } else {
        trimmed
    }
    return rewriteInstagramStoryUrlsInText(result)
}

