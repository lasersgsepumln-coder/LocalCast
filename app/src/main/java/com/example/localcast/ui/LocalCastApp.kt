package com.example.localcast.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.localcast.core.model.ConnectionState
import com.example.localcast.core.model.PendingAttachment
import com.example.localcast.core.model.TransferStatus
import com.example.localcast.core.network.FileStorageHelper
import com.example.localcast.ui.components.LocalCastAtmosphereBackground
import com.example.localcast.ui.components.LocalCastBrandLogo
import com.example.localcast.ui.dialogs.ApkSecurityWarningDialog
import com.example.localcast.ui.dialogs.BroadcastComposerDialog
import com.example.localcast.ui.dialogs.IncomingFileOfferDialog
import com.example.localcast.ui.dialogs.PairingConfirmationDialog
import com.example.localcast.ui.dialogs.ProtocolSpecDialog
import com.example.localcast.ui.dialogs.QrPairingDialog
import com.example.localcast.ui.screens.MessagesScreen
import com.example.localcast.ui.screens.NearbyScreen
import com.example.localcast.ui.screens.SettingsScreen
import com.example.localcast.ui.screens.TransfersScreen
import com.example.ui.theme.LocalCastTheme
import kotlinx.coroutines.launch

private enum class LocalCastTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    NEARBY("nearby", "Cercanos", Icons.Rounded.Radar, Icons.Outlined.Radar),
    MESSAGES("messages", "Mensajes", Icons.Rounded.Forum, Icons.Outlined.Forum),
    TRANSFERS("transfers", "Transferencias", Icons.Rounded.SwapVert, Icons.Outlined.SwapVert),
    SETTINGS("settings", "Ajustes", Icons.Rounded.Settings, Icons.Outlined.Settings),
}

private data class ApkWarningState(
    val fileName: String,
    val sha256: String,
    val uriString: String?,
)

@Composable
fun LocalCastApp(viewModel: LocalCastViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val networkStatus by viewModel.networkStatus.collectAsStateWithLifecycle()
    val peers by viewModel.peers.collectAsStateWithLifecycle()
    val wifiDirectPeers by viewModel.wifiDirectPeers.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val allMessages by viewModel.allMessages.collectAsStateWithLifecycle()
    val selectedConversationId by viewModel.selectedConversationId.collectAsStateWithLifecycle()
    val transfers by viewModel.transfers.collectAsStateWithLifecycle()
    val incomingPairing by viewModel.incomingPairingRequest.collectAsStateWithLifecycle()
    val incomingOffers by viewModel.incomingFileOffers.collectAsStateWithLifecycle()
    val broadcastSessions by viewModel.broadcastSessions.collectAsStateWithLifecycle()

    val connectedPeers = remember(peers) {
        peers.filter { it.connectionState == ConnectionState.CONNECTED }
    }
    val unreadMessagesCount = remember(conversations) {
        conversations.sumOf { it.unreadCount }
    }
    val activeTransfersCount = remember(transfers, incomingOffers) {
        transfers.count {
            it.status == TransferStatus.IN_PROGRESS || it.status == TransferStatus.VERIFYING
        } + incomingOffers.size
    }

    var currentTab by remember { mutableStateOf(LocalCastTab.NEARBY) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showBroadcastDialog by remember { mutableStateOf(false) }
    var showProtocolDialog by remember { mutableStateOf(false) }
    var apkWarning by remember { mutableStateOf<ApkWarningState?>(null) }

    val chatPendingAttachments = remember { mutableStateListOf<PendingAttachment>() }
    val broadcastPendingAttachments = remember { mutableStateListOf<PendingAttachment>() }
    val transferStagedFiles = remember { mutableStateListOf<PendingAttachment>() }

    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // SAF launchers (zero broad storage permissions!)
    val chatFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val inspected = viewModel.inspectSelectedUris(uris)
                chatPendingAttachments.addAll(inspected)
            }
        }
    }

    val broadcastFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val inspected = viewModel.inspectSelectedUris(uris)
                broadcastPendingAttachments.addAll(inspected)
            }
        }
    }

    val transferFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val inspected = viewModel.inspectSelectedUris(uris)
                transferStagedFiles.addAll(inspected)
            }
        }
    }

    val destinationFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.updateDestinationFolder(treeUri)
        }
    }

    LocalCastTheme(
        themeMode = settings.themeMode,
        accentPreset = settings.accentPreset,
    ) {
        LocalCastAtmosphereBackground {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWideScreen = maxWidth >= 700.dp

                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!isWideScreen) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                                windowInsets = WindowInsets.navigationBars,
                            ) {
                                LocalCastTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    val badgeCount = when (tab) {
                                        LocalCastTab.MESSAGES -> unreadMessagesCount
                                        LocalCastTab.TRANSFERS -> activeTransfersCount
                                        else -> 0
                                    }
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        modifier = Modifier.testTag("nav_${tab.route}"),
                                        icon = {
                                            NavIconWithBadge(
                                                icon = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label,
                                                badgeCount = badgeCount,
                                            )
                                        },
                                        label = { Text(tab.label, maxLines = 1) },
                                    )
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        if (isWideScreen) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
                                header = {
                                    LocalCastBrandLogo(
                                        size = 38.dp,
                                        modifier = Modifier.padding(top = 12.dp, bottom = 12.dp),
                                    )
                                },
                                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                            ) {
                                Spacer(Modifier.weight(0.2f))
                                LocalCastTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    val badgeCount = when (tab) {
                                        LocalCastTab.MESSAGES -> unreadMessagesCount
                                        LocalCastTab.TRANSFERS -> activeTransfersCount
                                        else -> 0
                                    }
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        modifier = Modifier.testTag("rail_${tab.route}"),
                                        icon = {
                                            NavIconWithBadge(
                                                icon = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label,
                                                badgeCount = badgeCount,
                                            )
                                        },
                                        label = { Text(tab.label, maxLines = 1) },
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            Crossfade(
                                targetState = currentTab,
                                animationSpec = tween(220),
                                label = "tab_crossfade",
                            ) { tab ->
                                when (tab) {
                                    LocalCastTab.NEARBY -> NearbyScreen(
                                        settings = settings,
                                        networkStatus = networkStatus,
                                        peers = peers,
                                        wifiDirectPeers = wifiDirectPeers,
                                        onRefresh = { viewModel.refreshDiscovery() },
                                        onOpenQrPairing = { showQrDialog = true },
                                        onConnectPeer = { viewModel.connectToPeer(it) },
                                        onDisconnectPeer = { viewModel.disconnectPeer(it) },
                                        onForgetPeer = { viewModel.forgetPeer(it) },
                                        onMessagePeer = { peer ->
                                            viewModel.openConversation(peer.id)
                                            currentTab = LocalCastTab.MESSAGES
                                        },
                                        onToggleWifiDirect = { viewModel.toggleWifiDirect(it) },
                                    )

                                    LocalCastTab.MESSAGES -> MessagesScreen(
                                        conversations = conversations,
                                        connectedPeers = connectedPeers,
                                        broadcastSessions = broadcastSessions,
                                        selectedConversationId = selectedConversationId,
                                        allMessages = allMessages,
                                        pendingAttachments = chatPendingAttachments,
                                        isWideScreen = isWideScreen,
                                        onSelectConversation = { viewModel.openConversation(it) },
                                        onCloseConversation = { viewModel.closeConversation() },
                                        onOpenBroadcast = { showBroadcastDialog = true },
                                        onPickChatAttachments = { chatFilePicker.launch(arrayOf("*/*")) },
                                        onRemoveChatAttachment = { chatPendingAttachments.remove(it) },
                                        onSendMessage = { peerId, text, atts ->
                                            viewModel.sendChatMessage(peerId, text, atts.toList())
                                            chatPendingAttachments.clear()
                                        },
                                        onToggleEphemeral = { id, eph -> viewModel.toggleConversationEphemeral(id, eph) },
                                        onDeleteConversation = { viewModel.deleteConversation(it) },
                                        onAttachmentAction = { att ->
                                            val matchingOffer = incomingOffers.firstOrNull { it.transferId == att.transferId }
                                            when {
                                                matchingOffer != null -> viewModel.acceptFileOffer(matchingOffer)
                                                FileStorageHelper.isApkFile(att.fileName, att.mimeType) -> {
                                                    apkWarning = ApkWarningState(att.fileName, att.sha256, att.localUri)
                                                }
                                                !att.localUri.isNullOrBlank() && att.status == TransferStatus.COMPLETED -> {
                                                    viewModel.shareNonApkFile(att.localUri, att.mimeType)
                                                }
                                                else -> currentTab = LocalCastTab.TRANSFERS
                                            }
                                        },
                                    )

                                    LocalCastTab.TRANSFERS -> TransfersScreen(
                                        settings = settings,
                                        connectedPeers = connectedPeers,
                                        transfers = transfers,
                                        incomingOffers = incomingOffers,
                                        stagedFiles = transferStagedFiles,
                                        onPickFilesToSend = { transferFilePicker.launch(arrayOf("*/*")) },
                                        onPickDestinationFolder = { destinationFolderPicker.launch(null) },
                                        onRemoveStagedFile = { transferStagedFiles.remove(it) },
                                        onSendStagedFiles = { peerIds ->
                                            viewModel.sendFiles(peerIds, transferStagedFiles.toList())
                                            transferStagedFiles.clear()
                                        },
                                        onAcceptOffer = { viewModel.acceptFileOffer(it) },
                                        onRejectOffer = { viewModel.rejectFileOffer(it) },
                                        onCancelTransfer = { viewModel.cancelTransfer(it) },
                                        onRetryTransfer = { viewModel.retryTransfer(it) },
                                        onOpenTransferItem = { record ->
                                            if (FileStorageHelper.isApkFile(record.fileName, record.mimeType)) {
                                                apkWarning = ApkWarningState(
                                                    record.fileName,
                                                    record.sha256Actual.ifBlank { record.sha256Expected },
                                                    record.savedUri,
                                                )
                                            } else if (!record.savedUri.isNullOrBlank()) {
                                                viewModel.shareNonApkFile(record.savedUri, record.mimeType)
                                            }
                                        },
                                        onClearFinished = { viewModel.clearFinishedTransfers() },
                                    )

                                    LocalCastTab.SETTINGS -> SettingsScreen(
                                        settings = settings,
                                        networkStatus = networkStatus,
                                        shortFingerprint = viewModel.shortFingerprint(networkStatus.certificateFingerprint),
                                        onUpdateDeviceName = { viewModel.updateDeviceName(it) },
                                        onUpdateAvatar = { viewModel.updateAvatar(it) },
                                        onUpdateThemeMode = { viewModel.updateThemeMode(it) },
                                        onUpdateAccentPreset = { viewModel.updateAccentPreset(it) },
                                        onUpdateNotifications = { viewModel.updateNotificationsEnabled(it) },
                                        onPickDestinationFolder = { destinationFolderPicker.launch(null) },
                                        onResetDestinationFolder = { viewModel.updateDestinationFolder(null) },
                                        onUpdateDiscoverable = { viewModel.updateDiscoverable(it) },
                                        onUpdateAutoDiscovery = { viewModel.updateAutoDiscovery(it) },
                                        onToggleWifiDirect = { viewModel.toggleWifiDirect(it) },
                                        onUpdateDefaultEphemeral = { viewModel.updateDefaultEphemeral(it) },
                                        onUpdateRequireConsent = { viewModel.updateRequireTransferConsent(it) },
                                        onPurgeEphemeral = { viewModel.purgeEphemeralNow() },
                                        onClearAllHistory = { viewModel.clearAllHistory() },
                                        onOpenProtocolSpec = { showProtocolDialog = true },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Global security & workflow dialogs
            incomingPairing?.let { request ->
                PairingConfirmationDialog(
                    request = request,
                    shortFingerprint = viewModel.shortFingerprint(request.certificateFingerprint),
                    onAccept = { viewModel.respondToPairing(request.requestId, true) },
                    onReject = { viewModel.respondToPairing(request.requestId, false) },
                )
            }

            incomingOffers.firstOrNull()?.let { offer ->
                if (incomingPairing == null) {
                    IncomingFileOfferDialog(
                        offer = offer,
                        onAccept = { viewModel.acceptFileOffer(offer) },
                        onReject = { viewModel.rejectFileOffer(offer) },
                    )
                }
            }

            if (showQrDialog) {
                QrPairingDialog(
                    payload = viewModel.buildMyPairingPayload(),
                    onRegenerateCode = { viewModel.regeneratePairingCode() },
                    onConnectManual = { host, port, code -> viewModel.connectManual(host, port, code) },
                    onConnectFromUri = { raw -> viewModel.connectFromQrText(raw) },
                    onDismiss = { showQrDialog = false },
                )
            }

            if (showBroadcastDialog) {
                BroadcastComposerDialog(
                    connectedPeers = connectedPeers,
                    pendingAttachments = broadcastPendingAttachments,
                    onPickAttachments = { broadcastFilePicker.launch(arrayOf("*/*")) },
                    onRemoveAttachment = { broadcastPendingAttachments.remove(it) },
                    onSend = { peerIds, text, atts ->
                        viewModel.sendBroadcast(peerIds, text, atts.toList())
                        broadcastPendingAttachments.clear()
                    },
                    onDismiss = { showBroadcastDialog = false },
                )
            }

            apkWarning?.let { info ->
                ApkSecurityWarningDialog(
                    fileName = info.fileName,
                    sha256 = info.sha256,
                    onOpenFolder = { viewModel.openSafeFolderViewer(info.uriString) },
                    onDismiss = { apkWarning = null },
                )
            }

            if (showProtocolDialog) {
                ProtocolSpecDialog(onDismiss = { showProtocolDialog = false })
            }
        }
    }
}

@Composable
private fun NavIconWithBadge(
    icon: ImageVector,
    contentDescription: String,
    badgeCount: Int,
) {
    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(if (badgeCount > 99) "99+" else badgeCount.toString())
                }
            }
        ) {
            Icon(icon, contentDescription = contentDescription)
        }
    } else {
        Icon(icon, contentDescription = contentDescription)
    }
}
