package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.TypingEvent
import com.example.model.ChatMessage
import com.example.model.ChatTarget
import com.example.ui.MainViewModel
import com.example.ui.ScreenDestination
import com.example.ui.theme.WdAccentBlue
import com.example.ui.theme.WdDangerRed
import com.example.ui.theme.WdOnlineGreen
import com.example.ui.theme.WdRecentYellow

@Composable
fun InboxScreen(
    viewModel: MainViewModel,
    onNavigateToSettings: () -> Unit,
    onNavigateToProfile: () -> Unit
) {
    val chatTargets by viewModel.chatTargets.collectAsState()
    val isSearching by viewModel.isSearching.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val searchResults by viewModel.searchResults.collectAsState()
    val typingMap by viewModel.typingMapFlow.collectAsState()
    val presenceMap by viewModel.presenceMapFlow.collectAsState()
    val isMqttConnected by viewModel.isMqttConnectedFlow.collectAsState()
    val cachedUsers by viewModel.cachedUsers.collectAsState()
    val isDarkTheme by viewModel.isDarkThemeFlow.collectAsState()
    val serverStatus by viewModel.mqttRedundancyStatusFlow.collectAsState()
    val pendingShare by viewModel.pendingShare.collectAsState()

    var showServerDetailsDialog by remember { mutableStateOf(false) }

    var tick by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30000)
            tick = System.currentTimeMillis()
        }
    }

    var showMenu by remember { mutableStateOf(false) }
    var showNewChannelDialog by remember { mutableStateOf(false) }
    var newChannelName by remember { mutableStateOf("") }
    var isSearchBarVisible by remember { mutableStateOf(false) }

    BackHandler(enabled = pendingShare != null && pendingShare?.isSending != true) {
        viewModel.cancelPendingShare()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_app_logo),
                        contentDescription = "Logo wdmsg",
                        tint = Color.Unspecified,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "wdmsg",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-1).sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(
                        onClick = {
                            isSearchBarVisible = !isSearchBarVisible
                            if (!isSearchBarVisible) {
                                viewModel.clearSearch()
                            }
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (isSearchBarVisible) WdAccentBlue else MaterialTheme.colorScheme.surface)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Buscar",
                            tint = if (isSearchBarVisible) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface)
                        ) {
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
                                text = { Text("📢 Canal Principal (#general)") },
                                onClick = {
                                    showMenu = false
                                    chatTargets.find { it.id == "general" }?.let {
                                        viewModel.openConversation(it)
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("👤 Perfil / Cambiar Avatar") },
                                onClick = {
                                    showMenu = false
                                    onNavigateToProfile()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("➕ Crear Nuevo Canal") },
                                onClick = {
                                    showMenu = false
                                    showNewChannelDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("⚙️ Ajustes de Servidor & Video") },
                                onClick = {
                                    showMenu = false
                                    onNavigateToSettings()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isDarkTheme) "☀️ Cambiar a Modo Claro" else "🌙 Cambiar a Modo Oscuro") },
                                onClick = {
                                    showMenu = false
                                    viewModel.settingsRepository.setDarkTheme(!isDarkTheme)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("🚪 Cerrar Sesión", color = WdDangerRed) },
                                onClick = {
                                    showMenu = false
                                    viewModel.logout()
                                }
                            )
                        }
                    }
                }
            }

            // External Share Target Banner & Preview Card
            AnimatedVisibility(visible = pendingShare != null) {
                pendingShare?.let { share ->
                    ShareTargetBanner(
                        shareText = share.text,
                        mediaCount = share.mediaItems.size,
                        mediaNames = share.mediaItems.map { it.name },
                        isLoadingMedia = share.isLoadingMedia,
                        isSending = share.isSending,
                        sendingToTitle = share.sendingToTitle,
                        onTextChange = { viewModel.updatePendingShareText(it) },
                        onCancel = { viewModel.cancelPendingShare() }
                    )
                }
            }

            // Expandable Search Bar
            AnimatedVisibility(visible = isSearchBarVisible) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { viewModel.performSearch(it) },
                        placeholder = { Text("Buscar mensajes en chats y canales...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.clearSearch() }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Limpiar")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            focusedBorderColor = WdAccentBlue,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Main List (Search Results or Chat Targets)
            val isShareMode = pendingShare != null
            val shareLoadingMedia = pendingShare?.isLoadingMedia == true
            val shareIsSending = pendingShare?.isSending == true

            if (isSearching) {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (searchResults.isEmpty()) {
                        item {
                            Text(
                                text = "No se encontraron mensajes para \"$searchQuery\"",
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                fontSize = 14.sp,
                                modifier = Modifier.padding(24.dp)
                            )
                        }
                    } else {
                        item {
                            Text(
                                text = "${searchResults.size} resultados:",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                        items(searchResults) { (target, msg) ->
                            SearchResultItem(
                                target = target,
                                message = msg,
                                query = searchQuery,
                                onClick = {
                                    if (isShareMode) {
                                        if (!shareLoadingMedia && !shareIsSending) {
                                            viewModel.sendPendingShareToTarget(target)
                                        }
                                    } else {
                                        viewModel.openConversation(target)
                                    }
                                }
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(chatTargets, key = { it.id }) { target ->
                        val typingEvent = if (target.otherUser != null) typingMap[target.otherUser] else null
                        val otherUserObj = cachedUsers.find { it.username == target.otherUser }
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
                        } else null

                        ChatRowItem(
                            target = target,
                            presenceInfo = presenceInfo,
                            typingEvent = typingEvent,
                            isShareMode = isShareMode,
                            onClick = {
                                if (isShareMode) {
                                    if (!shareLoadingMedia && !shareIsSending) {
                                        viewModel.sendPendingShareToTarget(target)
                                    }
                                } else {
                                    viewModel.openConversation(target)
                                }
                            }
                        )
                    }
                }
            }

            // Elegant MQTT Redundancy Footer
            MqttRedundancyFooter(
                status = serverStatus,
                onClick = { showServerDetailsDialog = true }
            )
        }

        // Server Redundancy Details Dialog
        if (showServerDetailsDialog) {
            AlertDialog(
                onDismissRequest = { showServerDetailsDialog = false },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = null,
                            tint = WdAccentBlue
                        )
                        Text("Estado de Servidores MQTT", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Local Server Card
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Servidor Local (Prioritario)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (serverStatus.localOnline) WdOnlineGreen.copy(alpha = 0.15f) else WdDangerRed.copy(alpha = 0.15f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (serverStatus.localOnline) "Online" else "Desconectado",
                                        color = if (serverStatus.localOnline) WdOnlineGreen else WdDangerRed,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Text(
                                text = serverStatus.localBrokerUrl.ifEmpty { "ws://192.168.1.116:9001" },
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Remote Encrypted Server Card
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Servidor Remoto Cifrado (Respaldo)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            when {
                                                !serverStatus.remoteEnabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                                serverStatus.remoteOnline -> WdOnlineGreen.copy(alpha = 0.15f)
                                                else -> WdRecentYellow.copy(alpha = 0.15f)
                                            }
                                        )
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = when {
                                            !serverStatus.remoteEnabled -> "Desactivado"
                                            serverStatus.remoteOnline -> "Online"
                                            else -> "En espera"
                                        },
                                        color = when {
                                            !serverStatus.remoteEnabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                            serverStatus.remoteOnline -> WdOnlineGreen
                                            else -> WdRecentYellow
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Text(
                                text = if (serverStatus.remoteEnabled) serverStatus.remoteBrokerUrl.ifEmpty { "wss://..." } else "Habilítalo en Ajustes para failover remoto",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Failover explanation
                        Text(
                            text = "ℹ️ Los mensajes se envían con prioridad por la red local. Si el broker local no está disponible, el tráfico se redirige automáticamente al broker remoto cifrado.",
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { showServerDetailsDialog = false },
                        colors = ButtonDefaults.buttonColors(containerColor = WdAccentBlue)
                    ) {
                        Text("Entendido", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showServerDetailsDialog = false
                        onNavigateToSettings()
                    }) {
                        Text("Ajustes")
                    }
                }
            )
        }

        // New Channel Modal Dialog
        if (showNewChannelDialog) {
            AlertDialog(
                onDismissRequest = { showNewChannelDialog = false },
                title = { Text("Crear Nuevo Canal", fontWeight = FontWeight.Bold) },
                text = {
                    OutlinedTextField(
                        value = newChannelName,
                        onValueChange = { newChannelName = it },
                        placeholder = { Text("ej. canal-noticias") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val name = newChannelName.trim().removePrefix("#").removePrefix("@")
                            if (name.length >= 2) {
                                viewModel.createNewChannel(name) { success ->
                                    if (success) {
                                        showNewChannelDialog = false
                                        newChannelName = ""
                                    }
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = WdAccentBlue)
                    ) {
                        Text("Crear", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showNewChannelDialog = false }) {
                        Text("Cancelar")
                    }
                }
            )
        }
    }
}

@Composable
fun ShareTargetBanner(
    shareText: String,
    mediaCount: Int,
    mediaNames: List<String>,
    isLoadingMedia: Boolean,
    isSending: Boolean = false,
    sendingToTitle: String? = null,
    onTextChange: (String) -> Unit,
    onCancel: () -> Unit
) {
    val firstUrl = remember(shareText) {
        Regex("""https?://[^\s]+""", RegexOption.IGNORE_CASE).find(shareText)?.value
    }
    val domainHost = remember(firstUrl) {
        firstUrl?.let {
            try { Uri.parse(it).host?.removePrefix("www.") } catch (_: Exception) { null }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.5.dp, WdAccentBlue.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(WdAccentBlue.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = WdAccentBlue
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            tint = WdAccentBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = if (isSending) "Enviando a ${sendingToTitle ?: "chat"}..." else "Compartir en un chat",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isSending) "Se cerrará al completar el envío" else "Selecciona el chat o canal destino",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                }
            }

            IconButton(
                onClick = onCancel,
                enabled = !isSending,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("cancel_share_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Cancelar compartir",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isSending) 0.3f else 0.75f)
                )
            }
        }

        if (!domainHost.isNullOrBlank() || mediaCount > 0 || isLoadingMedia) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!domainHost.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(WdAccentBlue.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = null,
                            tint = WdAccentBlue,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = domainHost,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = WdAccentBlue
                        )
                    }
                }

                if (isLoadingMedia) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 2.dp,
                            color = WdAccentBlue
                        )
                        Text(
                            text = "Preparando archivo...",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (mediaCount > 0) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AttachFile,
                            contentDescription = null,
                            tint = WdAccentBlue,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (mediaCount == 1) mediaNames.firstOrNull() ?: "1 archivo" else "$mediaCount archivos adjuntos",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = shareText,
            onValueChange = onTextChange,
            enabled = !isSending,
            placeholder = { Text("Añadir comentario opcional...") },
            maxLines = 3,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                focusedBorderColor = WdAccentBlue,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("share_preview_text_input")
        )
    }
}

@Composable
fun ChatRowItem(
    target: ChatTarget,
    presenceInfo: Pair<String, String>?,
    typingEvent: TypingEvent?,
    isShareMode: Boolean = false,
    onClick: () -> Unit
) {
    val isOnline = presenceInfo?.first == "online"
    val isTyping = typingEvent?.isTyping == true
    val typingAction = typingEvent?.action ?: "typing"
    val typingLabel = when {
        typingAction == "recording_audio" || typingAction == "recording" -> "🎙️ Grabando audio..."
        typingAction == "sending_audio" || typingAction == "uploading_audio" -> "🎙️ Enviando audio..."
        typingAction == "sending_file" || typingAction == "uploading_file" || typingAction == "uploading" -> "📎 Enviando archivo..."
        else -> "Escribiendo..."
    }

    val ringColor = when {
        target.type == "channel" -> WdAccentBlue
        isOnline -> WdOnlineGreen
        presenceInfo?.first == "recent" -> WdRecentYellow
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("chat_row_${target.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Avatar with colored presence ring
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .border(2.5.dp, ringColor, CircleShape),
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
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp
                    )
                }
            }

            // Small bottom-right online dot
            if (isOnline && target.type != "channel") {
                Box(
                    modifier = Modifier
                        .size(13.dp)
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(WdOnlineGreen)
                        .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                )
            }
        }

        // Details
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Text(
                        text = target.title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isOnline && target.type != "channel") {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "● en línea",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = WdOnlineGreen
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = target.lastTime,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val displayText = when {
                    isTyping -> typingLabel
                    target.lastMsg.isNotEmpty() -> target.lastMsg
                    presenceInfo != null -> if (isOnline) "En línea" else presenceInfo.second
                    else -> ""
                }

                Text(
                    text = displayText,
                    fontSize = 13.5.sp,
                    color = when {
                        isTyping -> WdAccentBlue
                        isOnline && target.lastMsg.isEmpty() -> WdOnlineGreen
                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    },
                    fontStyle = if (isTyping) FontStyle.Italic else FontStyle.Normal,
                    fontWeight = if (isTyping || (isOnline && target.lastMsg.isEmpty())) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isShareMode) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(WdAccentBlue)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Enviar a ${target.title}",
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Enviar",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        if (target.unreadCount > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(WdAccentBlue)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = target.unreadCount.toString(),
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }

                        if (target.id == "general") {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(WdAccentBlue.copy(alpha = 0.15f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Principal",
                                    color = WdAccentBlue,
                                    fontSize = 10.5.sp,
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

@Composable
fun SearchResultItem(
    target: ChatTarget,
    message: ChatMessage,
    query: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = target.title,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 13.5.sp,
                color = WdAccentBlue
            )
            Text(
                text = message.time,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            )
        }

        Text(
            text = "${message.username}:",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )

        Text(
            text = message.message,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MqttRedundancyFooter(
    status: com.example.model.MqttRedundancyStatus,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Active Route Badge
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            status.localOnline -> WdOnlineGreen
                            status.remoteOnline -> WdOnlineGreen
                            else -> WdDangerRed
                        }
                    )
            )
            Text(
                text = when (status.activeServer) {
                    com.example.model.ActiveMqttServer.LOCAL -> "Servidor: Local (Prioritario)"
                    com.example.model.ActiveMqttServer.REMOTE -> "Servidor: Remoto Cifrado"
                    com.example.model.ActiveMqttServer.NONE -> "Sin conexión MQTT"
                },
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Secondary status chips
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Local chip
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (status.localOnline) WdOnlineGreen else WdDangerRed)
                )
                Text(
                    text = "LAN",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (status.localOnline) WdOnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Remote chip
            if (status.remoteEnabled) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(
                                if (status.remoteOnline) WdOnlineGreen else WdRecentYellow
                            )
                    )
                    Text(
                        text = "TLS",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (status.remoteOnline) WdOnlineGreen else WdRecentYellow
                    )
                }
            }
        }
    }
}

