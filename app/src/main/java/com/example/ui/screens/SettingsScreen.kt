package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AppConfig
import com.example.ui.MainViewModel
import com.example.ui.theme.WdAccentBlue
import com.example.ui.theme.WdDangerRed
import com.example.ui.theme.WdOnlineGreen
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val currentConfig by viewModel.configFlow.collectAsState()
    val scope = rememberCoroutineScope()

    var webDavUrl by remember(currentConfig) { mutableStateOf(currentConfig.webDavBaseUrl) }
    var webDavUser by remember(currentConfig) { mutableStateOf(currentConfig.webDavUsername) }
    var webDavPass by remember(currentConfig) { mutableStateOf(currentConfig.webDavPassword) }
    var isWebDavPassVisible by remember { mutableStateOf(false) }

    var proxyUrl by remember(currentConfig) { mutableStateOf(currentConfig.proxyUrl) }
    var rawProxyUrl by remember(currentConfig) { mutableStateOf(currentConfig.rawProxyUrl) }

    var mqttUrl by remember(currentConfig) { mutableStateOf(currentConfig.mqttBrokerUrl) }
    var mqttUser by remember(currentConfig) { mutableStateOf(currentConfig.mqttUsername) }
    var mqttPass by remember(currentConfig) { mutableStateOf(currentConfig.mqttPassword) }
    var isMqttPassVisible by remember { mutableStateOf(false) }

    var mqttRemoteEnabled by remember(currentConfig) { mutableStateOf(currentConfig.mqttRemoteEnabled) }
    var mqttRemoteUrl by remember(currentConfig) { mutableStateOf(currentConfig.mqttRemoteBrokerUrl) }
    var mqttRemoteUseAuth by remember(currentConfig) { mutableStateOf(currentConfig.mqttRemoteUseAuth) }
    var mqttRemoteUser by remember(currentConfig) { mutableStateOf(currentConfig.mqttRemoteUsername) }
    var mqttRemotePass by remember(currentConfig) { mutableStateOf(currentConfig.mqttRemotePassword) }
    var isMqttRemotePassVisible by remember { mutableStateOf(false) }

    var mqttTopic by remember(currentConfig) { mutableStateOf(currentConfig.mqttTopic) }
    var ytSource by remember(currentConfig) { mutableStateOf(currentConfig.ytSource) }
    var invidiousInstance by remember(currentConfig) { mutableStateOf(currentConfig.invidiousInstance) }

    var ntfyEnabled by remember(currentConfig) { mutableStateOf(currentConfig.ntfyEnabled) }
    var ntfyUrl by remember(currentConfig) { mutableStateOf(currentConfig.ntfyUrl) }
    var ntfyTopic by remember(currentConfig) { mutableStateOf(currentConfig.ntfyTopic) }
    var ntfyUser by remember(currentConfig) { mutableStateOf(currentConfig.ntfyUsername) }
    var ntfyPass by remember(currentConfig) { mutableStateOf(currentConfig.ntfyPassword) }
    var isNtfyPassVisible by remember { mutableStateOf(false) }

    var testStatus by remember { mutableStateOf<String?>(null) }
    var isTesting by remember { mutableStateOf(false) }
    var saveSuccess by remember { mutableStateOf(false) }

    val isHttpLocal = webDavUrl.startsWith("http://")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Volver",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "Ajustes de Servidores",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Protocol Info Badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isHttpLocal) WdAccentBlue.copy(alpha = 0.15f) else WdOnlineGreen.copy(alpha = 0.15f))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = if (isHttpLocal) WdAccentBlue else WdOnlineGreen
                )
                Text(
                    text = if (isHttpLocal) "Modo Red Local (HTTP cleartext activo)" else "Conexión Segura (HTTPS/WSS activo)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // WebDAV Server Base URL
            Text(
                text = "Servidor WebDAV",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            OutlinedTextField(
                value = webDavUrl,
                onValueChange = { webDavUrl = it },
                label = { Text("URL Base WebDAV") },
                placeholder = { Text("http://192.168.1.116/dav/wdmsg/") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = webDavUser,
                onValueChange = { webDavUser = it },
                label = { Text("Usuario WebDAV (opcional)") },
                placeholder = { Text("admin / usuario") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = webDavPass,
                onValueChange = { webDavPass = it },
                label = { Text("Contraseña WebDAV (opcional)") },
                placeholder = { Text("••••••••") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    IconButton(onClick = { isWebDavPassVisible = !isWebDavPassVisible }) {
                        Icon(
                            imageVector = if (isWebDavPassVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (isWebDavPassVisible) "Ocultar contraseña" else "Mostrar contraseña",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                visualTransformation = if (isWebDavPassVisible) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // MQTT Local Broker (Primary)
            Text(
                text = "Broker MQTT Local (Prioritario)",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            OutlinedTextField(
                value = mqttUrl,
                onValueChange = { mqttUrl = it },
                label = { Text("URL Broker MQTT Local (ws://, tcp://)") },
                placeholder = { Text("ws://192.168.1.116:9001") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = mqttUser,
                onValueChange = { mqttUser = it },
                label = { Text("Usuario MQTT Local (opcional)") },
                placeholder = { Text("mqtt_user") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = mqttPass,
                onValueChange = { mqttPass = it },
                label = { Text("Contraseña MQTT Local (opcional)") },
                placeholder = { Text("••••••••") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    IconButton(onClick = { isMqttPassVisible = !isMqttPassVisible }) {
                        Icon(
                            imageVector = if (isMqttPassVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (isMqttPassVisible) "Ocultar contraseña" else "Mostrar contraseña",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                visualTransformation = if (isMqttPassVisible) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // MQTT Remote Broker (Encrypted Fallback)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .clickable { mqttRemoteEnabled = !mqttRemoteEnabled }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Servidor MQTT Remoto Cifrado",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Respaldo seguro cuando no haya acceso a la red local",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                androidx.compose.material3.Switch(
                    checked = mqttRemoteEnabled,
                    onCheckedChange = { mqttRemoteEnabled = it }
                )
            }

            if (mqttRemoteEnabled) {
                OutlinedTextField(
                    value = mqttRemoteUrl,
                    onValueChange = { mqttRemoteUrl = it },
                    label = { Text("URL Broker Remoto Cifrado (wss://, ssl://)") },
                    placeholder = { Text("wss://192.168.1.116:9002 o wss://broker.example.com") },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { mqttRemoteUseAuth = !mqttRemoteUseAuth }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Checkbox(
                        checked = mqttRemoteUseAuth,
                        onCheckedChange = { mqttRemoteUseAuth = it }
                    )
                    Text(
                        text = "Autenticación de Usuario / Contraseña Remota",
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (mqttRemoteUseAuth) {
                    OutlinedTextField(
                        value = mqttRemoteUser,
                        onValueChange = { mqttRemoteUser = it },
                        label = { Text("Usuario Remoto") },
                        leadingIcon = {
                            Icon(Icons.Default.Person, contentDescription = null)
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = mqttRemotePass,
                        onValueChange = { mqttRemotePass = it },
                        label = { Text("Contraseña Remota") },
                        leadingIcon = {
                            Icon(Icons.Default.Lock, contentDescription = null)
                        },
                        trailingIcon = {
                            IconButton(onClick = { isMqttRemotePassVisible = !isMqttRemotePassVisible }) {
                                Icon(
                                    imageVector = if (isMqttRemotePassVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = null
                                )
                            }
                        },
                        visualTransformation = if (isMqttRemotePassVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            OutlinedTextField(
                value = mqttTopic,
                onValueChange = { mqttTopic = it },
                label = { Text("Tópico Base MQTT") },
                placeholder = { Text("publico/chat_privado/wdmsg") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Proxy URLs
            Text(
                text = "Proxy AllOrigins (para TikTok y 𝕏)",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            OutlinedTextField(
                value = proxyUrl,
                onValueChange = { proxyUrl = it },
                label = { Text("Proxy URL (Get)") },
                placeholder = { Text("http://192.168.1.116:94/get?url=") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = rawProxyUrl,
                onValueChange = { rawProxyUrl = it },
                label = { Text("Proxy URL (Raw)") },
                placeholder = { Text("http://192.168.1.116:94/raw?url=") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Video Player Provider
            Text(
                text = "Reproductor de Video YouTube",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { ytSource = "invidious" }
                ) {
                    RadioButton(
                        selected = ytSource == "invidious",
                        onClick = { ytSource = "invidious" }
                    )
                    Text("Invidious", fontSize = 14.sp)
                }

                Spacer(modifier = Modifier.width(20.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { ytSource = "youtube" }
                ) {
                    RadioButton(
                        selected = ytSource == "youtube",
                        onClick = { ytSource = "youtube" }
                    )
                    Text("YouTube Oficial", fontSize = 14.sp)
                }
            }

            if (ytSource == "invidious") {
                OutlinedTextField(
                    value = invidiousInstance,
                    onValueChange = { invidiousInstance = it },
                    label = { Text("Instancia Invidious") },
                    placeholder = { Text("https://inv.nadeko.net") },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Test Connection Button
            OutlinedButton(
                onClick = {
                    isTesting = true
                    testStatus = null
                    scope.launch {
                        val result = viewModel.webDavClient.testConnection(
                            targetUrl = webDavUrl,
                            username = webDavUser,
                            password = webDavPass
                        )
                        result.onSuccess { msg ->
                            testStatus = msg
                        }.onFailure { err ->
                            testStatus = err.message ?: "Error al conectar"
                        }
                        isTesting = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                if (isTesting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Probar Conexión WebDAV")
                }
            }

            if (testStatus != null) {
                Text(
                    text = testStatus!!,
                    color = if (testStatus!!.contains("exitosa")) WdOnlineGreen else WdDangerRed,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (saveSuccess) {
                Text(
                    text = "Ajustes guardados correctamente",
                    color = WdOnlineGreen,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // UnifiedPush (ntfy) Configuration
            Text(
                text = "Ahorro de Batería con Push (ntfy / UnifiedPush)",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Desconecta MQTT en segundo plano para ahorrar batería. Recibe alertas y despierta la sincronización mediante un servidor ntfy autohospedado o público sin servicios de Google.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { ntfyEnabled = !ntfyEnabled }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.material3.Switch(
                    checked = ntfyEnabled,
                    onCheckedChange = { ntfyEnabled = it }
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Activar Push ntfy (Sin MQTT permanente en 2º plano)",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (ntfyEnabled) "MQTT se apaga al cerrar la app y despierta con push" else "MQTT se mantiene conectado en segundo plano",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (ntfyEnabled) {
                OutlinedTextField(
                    value = ntfyUrl,
                    onValueChange = { ntfyUrl = it },
                    label = { Text("URL Servidor ntfy") },
                    placeholder = { Text("https://ntfy.sh o http://192.168.1.116:8080") },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = ntfyTopic,
                    onValueChange = { ntfyTopic = it },
                    label = { Text("Topic de ntfy") },
                    placeholder = { Text("wdmsg_alerts_privado") },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = ntfyUser,
                    onValueChange = { ntfyUser = it },
                    label = { Text("Usuario ntfy (opcional)") },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = ntfyPass,
                    onValueChange = { ntfyPass = it },
                    label = { Text("Contraseña ntfy (opcional)") },
                    visualTransformation = if (isNtfyPassVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { isNtfyPassVisible = !isNtfyPassVisible }) {
                            Icon(
                                imageVector = if (isNtfyPassVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = if (isNtfyPassVisible) "Ocultar" else "Mostrar"
                            )
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Save & Reset Buttons
            Button(
                onClick = {
                    val updated = AppConfig(
                        webDavBaseUrl = webDavUrl.trim(),
                        webDavUsername = webDavUser.trim(),
                        webDavPassword = webDavPass,
                        proxyUrl = proxyUrl.trim(),
                        rawProxyUrl = rawProxyUrl.trim(),
                        mqttBrokerUrl = mqttUrl.trim(),
                        mqttUsername = mqttUser.trim(),
                        mqttPassword = mqttPass,
                        mqttTopic = mqttTopic.trim(),
                        mqttRemoteEnabled = mqttRemoteEnabled,
                        mqttRemoteBrokerUrl = mqttRemoteUrl.trim(),
                        mqttRemoteUsername = mqttRemoteUser.trim(),
                        mqttRemotePassword = mqttRemotePass,
                        mqttRemoteUseAuth = mqttRemoteUseAuth,
                        ytSource = ytSource,
                        invidiousInstance = invidiousInstance.trim(),
                        ntfyEnabled = ntfyEnabled,
                        ntfyUrl = ntfyUrl.trim(),
                        ntfyTopic = ntfyTopic.trim(),
                        ntfyUsername = ntfyUser.trim(),
                        ntfyPassword = ntfyPass
                    )
                    viewModel.settingsRepository.saveConfig(updated)
                    viewModel.currentUserFlow.value?.let { u ->
                        viewModel.mqttManager.connect(u.username, forceReconnect = true)
                    }
                    if (updated.ntfyEnabled) {
                        com.example.service.NtfyPushService.start(viewModel.getApplication())
                    } else {
                        com.example.service.NtfyPushService.stop(viewModel.getApplication())
                    }
                    saveSuccess = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = WdAccentBlue),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Guardar Cambios", fontWeight = FontWeight.Bold, color = Color.White)
            }

            OutlinedButton(
                onClick = {
                    viewModel.settingsRepository.resetConfigToDefaults()
                    val def = AppConfig()
                    webDavUrl = def.webDavBaseUrl
                    webDavUser = def.webDavUsername
                    webDavPass = def.webDavPassword
                    proxyUrl = def.proxyUrl
                    rawProxyUrl = def.rawProxyUrl
                    mqttUrl = def.mqttBrokerUrl
                    mqttUser = def.mqttUsername
                    mqttPass = def.mqttPassword
                    mqttTopic = def.mqttTopic
                    mqttRemoteEnabled = def.mqttRemoteEnabled
                    mqttRemoteUrl = def.mqttRemoteBrokerUrl
                    mqttRemoteUser = def.mqttRemoteUsername
                    mqttRemotePass = def.mqttRemotePassword
                    mqttRemoteUseAuth = def.mqttRemoteUseAuth
                    ytSource = def.ytSource
                    invidiousInstance = def.invidiousInstance
                    ntfyEnabled = def.ntfyEnabled
                    ntfyUrl = def.ntfyUrl
                    ntfyTopic = def.ntfyTopic
                    ntfyUser = def.ntfyUsername
                    ntfyPass = def.ntfyPassword
                },
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Restablecer Valores Predeterminados")
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
