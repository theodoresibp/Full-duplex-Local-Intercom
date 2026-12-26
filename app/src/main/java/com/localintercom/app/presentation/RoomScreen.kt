package com.localintercom.app.presentation

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.localintercom.app.data.audio.AudioProcessingSettings
import com.localintercom.app.domain.model.DiscoveredRoom
import com.localintercom.app.domain.model.IntercomChannels
import com.localintercom.app.domain.model.RoomConnectionStatus
import com.localintercom.app.domain.model.RoomMember
import com.localintercom.app.domain.model.RoomSession
import com.localintercom.app.domain.model.RoomStatus
import com.localintercom.app.service.IntercomAudioService
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

@Composable
fun RoomApp(viewModel: RoomViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingMicrophoneAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val action = pendingMicrophoneAction
        pendingMicrophoneAction = null
        val microphoneGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (microphoneGranted) action?.invoke()
        else viewModel.showMessage("Microphone permission is required for intercom audio.")
    }
    val runWithMicrophonePermission: (() -> Unit) -> Unit = { action ->
        val missingPermissions = buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }
        if (missingPermissions.isEmpty()) {
            action()
        } else {
            pendingMicrophoneAction = action
            microphonePermissionLauncher.launch(missingPermissions.toTypedArray())
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.clearMessage()
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(hostState = snackbarHostState) }) { contentPadding ->
        Surface(
            modifier = Modifier.fillMaxSize().padding(contentPadding),
            color = MaterialTheme.colorScheme.background
        ) {
            val room = state.activeRoom
            if (room == null) {
                RoomSetupScreen(
                    state = state,
                    viewModel = viewModel,
                    onCreateRoom = { if (viewModel.validateDisplayName()) runWithMicrophonePermission(viewModel::createRoom) },
                    onJoinSelectedRoom = { if (viewModel.validateDisplayName()) runWithMicrophonePermission(viewModel::joinSelectedRoom) },
                    onJoinManualRoom = { if (viewModel.validateDisplayName()) runWithMicrophonePermission(viewModel::joinManualRoom) }
                )
            } else {
                ActiveRoomScreen(room, state, viewModel)
            }
        }
    }
}

@Composable
private fun RoomSetupScreen(
    state: RoomScreenState,
    viewModel: RoomViewModel,
    onCreateRoom: () -> Unit,
    onJoinSelectedRoom: () -> Unit,
    onJoinManualRoom: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("MGOnAir", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Create a room or join a room on your local Wi-Fi network.")

        OutlinedTextField(
            value = state.displayName,
            onValueChange = viewModel::onDisplayNameChanged,
            label = { Text("Your display name") },
            singleLine = true,
            isError = state.displayNameError != null,
            supportingText = state.displayNameError?.let { error -> { Text(error) } },
            modifier = Modifier.fillMaxWidth()
        )

        Text("Create a room", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = state.roomName,
            onValueChange = viewModel::onRoomNameChanged,
            label = { Text("Room name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = onCreateRoom,
            enabled = !state.isBusy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Create room")
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Rooms nearby", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = viewModel::refreshDiscovery, enabled = !state.discoveryState.isScanning) {
                Text(if (state.discoveryState.isScanning) "Searching…" else "Refresh")
            }
        }
        Text(state.discoveryState.message, style = MaterialTheme.typography.bodySmall)
        state.discoveredRooms.forEach { room ->
            DiscoveredRoomCard(
                room = room,
                selected = state.selectedRoom?.roomId == room.roomId,
                onClick = { viewModel.selectRoom(room) }
            )
        }
        if (state.discoveredRooms.isNotEmpty()) {
            OutlinedTextField(
                value = state.sessionToken,
                onValueChange = viewModel::onSessionTokenChanged,
                label = { Text("Room session token") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = onJoinSelectedRoom,
                enabled = !state.isBusy && state.selectedRoom != null && state.selectedRoom.status != RoomStatus.FULL,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Join selected room")
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        Text("Join by IP address", style = MaterialTheme.typography.titleLarge)
        Text("Use the host IP, port, and session token shown on the host device.")
        // WhatsApp does not make localintercom:// links clickable, so let
        // guests paste the whole invitation text and parse it here.
        var pastedInvite by remember { mutableStateOf("") }
        OutlinedTextField(
            value = pastedInvite,
            onValueChange = { pastedInvite = it },
            label = { Text("Paste invitation link or message") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                val match = Regex("localintercom://join\\?\\S+").find(pastedInvite)
                val uri = match?.let { runCatching { Uri.parse(it.value) }.getOrNull() }
                val host = uri?.getQueryParameter("host").orEmpty()
                val port = uri?.getQueryParameter("port")?.toIntOrNull() ?: -1
                val token = uri?.getQueryParameter("token").orEmpty()
                if (host.isNotBlank() && port > 0 && token.isNotBlank()) {
                    viewModel.applyRoomInvite(host, port, token)
                    pastedInvite = ""
                }
            },
            enabled = pastedInvite.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Fill from pasted invitation")
        }
        OutlinedTextField(
            value = state.manualHostAddress,
            onValueChange = viewModel::onManualHostChanged,
            label = { Text("Host IP address") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.manualPort,
            onValueChange = viewModel::onManualPortChanged,
            label = { Text("Port") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.sessionToken,
            onValueChange = viewModel::onSessionTokenChanged,
            label = { Text("Room session token") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = onJoinManualRoom,
            enabled = !state.isBusy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Join using IP")
        }

        state.message?.let { MessageText(it) }
        if (state.isBusy) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun DiscoveredRoomCard(room: DiscoveredRoom, selected: Boolean, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(room.roomName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Host: ${room.hostName}", style = MaterialTheme.typography.bodyMedium)
            Text("Members: ${room.memberCount}/${room.maxMembers} · ${room.status.label()}")
            Text(room.hostAddress.endpoint(room.port), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ActiveRoomScreen(room: RoomSession, state: RoomScreenState, viewModel: RoomViewModel) {
    val context = LocalContext.current
    var isPttPressed by remember(room.localMemberId) { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(room.roomName, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Connection: ${room.connectionStatus.label()}", style = MaterialTheme.typography.titleMedium)
        Text("Host: ${room.hostName}")
        BluetoothPttModeSettings()
        AudioProcessingSettingsPanel()
        Text("Members: ${room.members.size}/10 · ${room.status.label()}")
        Text("Host address: ${room.hostAddress.endpoint(room.port)}", style = MaterialTheme.typography.bodyMedium)
        Text(state.discoveryState.message, style = MaterialTheme.typography.bodySmall)

        if (room.isHost) {
            Card {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val inviteLink = remember(room.roomId, room.hostAddress, room.port, room.joinToken) {
                        Uri.Builder()
                            .scheme("localintercom")
                            .authority("join")
                            .appendQueryParameter("host", room.hostAddress)
                            .appendQueryParameter("port", room.port.toString())
                            .appendQueryParameter("token", room.joinToken.orEmpty())
                            .build()
                            .toString()
                    }
                    Text("Invite people", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Scan this QR code or share the link. Guests must be on the same Wi-Fi and enter their name before joining.")
                    RoomInviteQrCode(inviteLink)
                    Text("Invitation link", style = MaterialTheme.typography.labelMedium)
                    SelectionContainer { Text(inviteLink, style = MaterialTheme.typography.bodySmall) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            copyToClipboard(context, "MGOnAir session token", room.joinToken.orEmpty())
                        }) { Text("Copy token") }
                        Button(onClick = {
                            copyToClipboard(context, "MGOnAir invitation link", inviteLink)
                        }) { Text("Copy link") }
                    }
                    Text("Session token", style = MaterialTheme.typography.labelMedium)
                    SelectableToken(room.joinToken.orEmpty())
                    Button(
                        onClick = {
                            val invite = """
                                Join "${room.roomName}" on MGOnAir.

                                Open this invitation link:
                                $inviteLink

                                Connect to the same Wi-Fi, open the link, enter your display name, then tap Join.
                                If the link is not clickable (for example in WhatsApp), open MGOnAir and join manually:
                                Host IP: ${room.hostAddress}
                                Port: ${room.port}
                                Session token: ${room.joinToken.orEmpty()}
                                Or scan the QR code shown on the host device.
                            """.trimIndent()
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "MGOnAir invitation: ${room.roomName}")
                                putExtra(Intent.EXTRA_TEXT, invite)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Share room invitation"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Share invitation link") }
                }
            }
        }

        Text("Channel", style = MaterialTheme.typography.titleLarge)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IntercomChannels.all.forEach { channel ->
                FilterChip(
                    selected = room.selectedChannelId == channel.id,
                    onClick = { viewModel.selectChannel(channel.id) },
                    label = { Text(channel.name) }
                )
            }
        }
        Text("Hold the button to transmit on ${IntercomChannels.all.firstOrNull { it.id == room.selectedChannelId }?.name ?: "General"}. Release to mute.")

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .pointerInput(room.localMemberId) {
                    detectTapGestures(onPress = {
                        isPttPressed = true
                        viewModel.setPttActive(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            isPttPressed = false
                            viewModel.setPttActive(false)
                        }
                    })
                },
            shape = RoundedCornerShape(18.dp),
            color = if (isPttPressed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
        ) {
            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                Text(
                    if (isPttPressed) "TRANSMITTING" else "HOLD TO TALK",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isPttPressed) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Text("Members", style = MaterialTheme.typography.titleLarge)
        room.members.forEach { member -> MemberRow(member) }

        state.message?.let { MessageText(it) }
        Button(onClick = viewModel::leaveRoom, enabled = !state.isBusy, modifier = Modifier.fillMaxWidth()) {
            Text(if (room.isHost) "Leave and close room" else "Leave room")
        }
        if (state.isBusy) CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}



@Composable
private fun AudioProcessingSettingsPanel() {
    val context = LocalContext.current
    var settings by remember {
        mutableStateOf(AudioProcessingSettings.load(context))
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Audio processing", style = MaterialTheme.typography.titleMedium)
        Text("Noise suppression helps reduce background noise. AGC keeps speech volume more consistent.", style = MaterialTheme.typography.bodySmall)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = settings.noiseSuppressionEnabled,
                onClick = {
                    settings = settings.copy(noiseSuppressionEnabled = true)
                    AudioProcessingSettings.save(context, settings)
                },
                label = { Text("Noise reduction On") }
            )
            FilterChip(
                selected = !settings.noiseSuppressionEnabled,
                onClick = {
                    settings = settings.copy(noiseSuppressionEnabled = false)
                    AudioProcessingSettings.save(context, settings)
                },
                label = { Text("Off") }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = settings.autoGainControlEnabled,
                onClick = {
                    settings = settings.copy(autoGainControlEnabled = true)
                    AudioProcessingSettings.save(context, settings)
                },
                label = { Text("Auto gain On") }
            )
            FilterChip(
                selected = !settings.autoGainControlEnabled,
                onClick = {
                    settings = settings.copy(autoGainControlEnabled = false)
                    AudioProcessingSettings.save(context, settings)
                },
                label = { Text("Off") }
            )
        }
        Text(
            "Settings are saved on this phone and take effect after leaving and rejoining the room. Noise reduction strength is currently controlled by the Android/WebRTC audio engine; separate Low/Medium/High tuning is not exposed by this SDK.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun BluetoothPttModeSettings() {
    val context = LocalContext.current
    var selectedMode by remember {
        mutableStateOf(IntercomAudioService.getBluetoothPttMode(context))
    }
    var captureAction by remember { mutableStateOf<String?>(null) }
    var capturedMessage by remember { mutableStateOf<String?>(null) }
    var mappingVersion by remember { mutableStateOf(0) }

    DisposableEffect(Unit) {
        IntercomAudioService.onButtonCaptured = { action, keyCode ->
            capturedMessage = "${actionLabel(action)} mapped to ${IntercomAudioService.keyCodeLabel(keyCode)}"
            captureAction = null
            mappingVersion++
        }
        IntercomAudioService.onButtonCaptureRejected = { action, keyCode ->
            capturedMessage = "${IntercomAudioService.keyCodeLabel(keyCode)} is already assigned. Choose a different button for ${actionLabel(action)}."
            captureAction = null
        }
        onDispose {
            IntercomAudioService.cancelButtonCapture()
            IntercomAudioService.onButtonCaptured = null
            IntercomAudioService.onButtonCaptureRejected = null
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Headset physical button", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = selectedMode == IntercomAudioService.BLUETOOTH_PTT_MODE_PRESS_HOLD,
                onClick = {
                    selectedMode = IntercomAudioService.BLUETOOTH_PTT_MODE_PRESS_HOLD
                    IntercomAudioService.setBluetoothPttMode(context, selectedMode)
                },
                label = { Text("Press & Hold") }
            )
            FilterChip(
                selected = selectedMode == IntercomAudioService.BLUETOOTH_PTT_MODE_TOGGLE,
                onClick = {
                    selectedMode = IntercomAudioService.BLUETOOTH_PTT_MODE_TOGGLE
                    IntercomAudioService.setBluetoothPttMode(context, selectedMode)
                },
                label = { Text("Toggle") }
            )
            FilterChip(
                selected = selectedMode == IntercomAudioService.BLUETOOTH_PTT_MODE_AUTO,
                onClick = {
                    selectedMode = IntercomAudioService.BLUETOOTH_PTT_MODE_AUTO
                    IntercomAudioService.setBluetoothPttMode(context, selectedMode)
                },
                label = { Text("Auto") }
            )
        }
        Text(
            when (selectedMode) {
                IntercomAudioService.BLUETOOTH_PTT_MODE_PRESS_HOLD ->
                    "Hold the headset button to talk; release it to mute."
                IntercomAudioService.BLUETOOTH_PTT_MODE_TOGGLE ->
                    "Press once to talk; press again to mute."
                else ->
                    "Auto: microphone stays on while you are in the room, no button needed. " +
                        "Works with the app minimized. Use earphones to avoid feedback."
            },
            style = MaterialTheme.typography.bodySmall
        )

        Text("Button mapping", style = MaterialTheme.typography.titleSmall)
        Text("Mapped keys are saved on this device.", style = MaterialTheme.typography.bodySmall)
        MappingRow(context, IntercomAudioService.ACTION_PTT, "PTT (Transmit)", mappingVersion) { action -> captureAction = action; IntercomAudioService.beginButtonCapture(action) }
        MappingRow(context, IntercomAudioService.ACTION_NEXT_CHANNEL, "Next channel", mappingVersion) { action -> captureAction = action; IntercomAudioService.beginButtonCapture(action) }
        MappingRow(context, IntercomAudioService.ACTION_PREVIOUS_CHANNEL, "Previous channel", mappingVersion) { action -> captureAction = action; IntercomAudioService.beginButtonCapture(action) }
        TextButton(onClick = {
            IntercomAudioService.resetMappedKeyCodes(context)
            mappingVersion++
            capturedMessage = "Default button mappings restored."
        }) { Text("Reset mappings") }
        capturedMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
    }

    if (captureAction != null) {
        AlertDialog(
            onDismissRequest = {
                IntercomAudioService.cancelButtonCapture()
                captureAction = null
            },
            title = { Text("Listen for button") },
            text = { Text("Press the physical button on your wired or Bluetooth headset now. Try the play/pause tap, or double/triple tap for next/previous. Volume buttons are handled by Android and cannot be mapped.") },
            confirmButton = {
                TextButton(onClick = {
                    IntercomAudioService.cancelButtonCapture()
                    captureAction = null
                }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun MappingRow(context: android.content.Context, action: String, label: String, @Suppress("UNUSED_PARAMETER") version: Int, onMap: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                IntercomAudioService.keyCodeLabel(
                    IntercomAudioService.getMappedKeyCode(context, action)
                ),
                style = MaterialTheme.typography.bodySmall
            )
        }
        TextButton(onClick = { onMap(action) }) { Text("Map") }
    }
}


private fun copyToClipboard(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

private fun actionLabel(action: String): String = when (action) {
    IntercomAudioService.ACTION_PTT -> "PTT"
    IntercomAudioService.ACTION_NEXT_CHANNEL -> "Next channel"
    else -> "Previous channel"
}

@Composable
private fun SelectableToken(token: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        SelectionContainer {
            Text(
                text = token,
                modifier = Modifier.padding(14.dp),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun MemberRow(member: RoomMember) {
    val channelName = IntercomChannels.all.firstOrNull { it.id == member.channelId }?.name ?: "General"
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        member.displayName.trim().take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(member.displayName, fontWeight = FontWeight.SemiBold)
                    if (member.isHost) {
                        Text("HOST", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Text("Channel · $channelName", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("●", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                    Text("Connected", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun RoomInviteQrCode(value: String) {
    val bitmap = remember(value) {
        runCatching {
            val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 560, 560)
            Bitmap.createBitmap(560, 560, Bitmap.Config.ARGB_8888).apply {
                for (x in 0 until 560) {
                    for (y in 0 until 560) {
                        setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                    }
                }
            }
        }.getOrNull()
    }
    if (bitmap != null) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = androidx.compose.ui.graphics.Color.White
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "QR code for joining this MGOnAir room",
                    modifier = Modifier.padding(12.dp).height(224.dp),
                    contentScale = ContentScale.Fit
                )
            }
        }
    } else {
        Text("Could not generate the invitation QR code.", color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun MessageText(message: String) {
    Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

private fun RoomStatus.label(): String = when (this) {
    RoomStatus.OPEN -> "Open"
    RoomStatus.FULL -> "Full"
    RoomStatus.CLOSED -> "Closed"
}

private fun String.endpoint(port: Int): String =
    if (contains(":")) "[$this]:$port" else "$this:$port"

private fun RoomConnectionStatus.label(): String = when (this) {
    RoomConnectionStatus.CONNECTING -> "Connecting"
    RoomConnectionStatus.CONNECTED -> "Connected"
    RoomConnectionStatus.DISCONNECTED -> "Disconnected"
}
