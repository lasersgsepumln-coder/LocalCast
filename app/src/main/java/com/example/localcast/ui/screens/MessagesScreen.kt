package com.example.localcast.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.HistoryToggleOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.localcast.core.model.BroadcastSession
import com.example.localcast.core.model.ChatMessage
import com.example.localcast.core.model.ConversationSummary
import com.example.localcast.core.model.MessageAttachment
import com.example.localcast.core.model.MessageDeliveryStatus
import com.example.localcast.core.model.PeerDevice
import com.example.localcast.core.model.PendingAttachment
import com.example.localcast.core.model.TransferStatus
import com.example.localcast.core.network.FileStorageHelper
import com.example.localcast.ui.components.EmptyStateCard
import com.example.localcast.ui.components.LiquidGlassCard
import com.example.localcast.ui.components.SectionHeader
import com.example.localcast.ui.components.StatusPill
import com.example.localcast.ui.components.avatarIcon
import com.example.localcast.ui.components.fileCategoryIcon
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MessagesScreen(
    conversations: List<ConversationSummary>,
    connectedPeers: List<PeerDevice>,
    broadcastSessions: List<BroadcastSession>,
    selectedConversationId: String?,
    allMessages: Map<String, List<ChatMessage>>,
    pendingAttachments: List<PendingAttachment>,
    isWideScreen: Boolean,
    onSelectConversation: (String) -> Unit,
    onCloseConversation: () -> Unit,
    onOpenBroadcast: () -> Unit,
    onPickChatAttachments: () -> Unit,
    onRemoveChatAttachment: (PendingAttachment) -> Unit,
    onSendMessage: (peerId: String, text: String, attachments: List<PendingAttachment>) -> Unit,
    onToggleEphemeral: (conversationId: String, ephemeral: Boolean) -> Unit,
    onDeleteConversation: (conversationId: String) -> Unit,
    onAttachmentAction: (MessageAttachment) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeConversation = conversations.firstOrNull { it.id == selectedConversationId }
        ?: selectedConversationId?.let { id ->
            connectedPeers.firstOrNull { it.id == id }?.let { peer ->
                ConversationSummary(
                    id = peer.id,
                    peerId = peer.id,
                    peerName = peer.name,
                    peerOs = peer.os,
                    peerAvatar = peer.avatar,
                    lastMessagePreview = "",
                    lastMessageAt = System.currentTimeMillis(),
                    unreadCount = 0,
                    isEphemeral = false,
                    isConnected = true,
                )
            }
        }

    if (isWideScreen) {
        Row(modifier = modifier.fillMaxSize()) {
            ConversationListPane(
                conversations = conversations,
                broadcastSessions = broadcastSessions,
                connectedCount = connectedPeers.size,
                selectedId = selectedConversationId,
                onSelect = onSelectConversation,
                onOpenBroadcast = onOpenBroadcast,
                modifier = Modifier.weight(0.42f),
            )
            Box(
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.4f)),
            ) {
                if (activeConversation != null) {
                    ChatDetailPane(
                        conversation = activeConversation,
                        messages = allMessages[activeConversation.id].orEmpty(),
                        pendingAttachments = pendingAttachments,
                        showBack = false,
                        onBack = onCloseConversation,
                        onPickAttachments = onPickChatAttachments,
                        onRemoveAttachment = onRemoveChatAttachment,
                        onSend = { text -> onSendMessage(activeConversation.peerId, text, pendingAttachments) },
                        onToggleEphemeral = { onToggleEphemeral(activeConversation.id, !activeConversation.isEphemeral) },
                        onDeleteConversation = { onDeleteConversation(activeConversation.id) },
                        onAttachmentAction = onAttachmentAction,
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                        EmptyStateCard(
                            icon = Icons.Rounded.Forum,
                            title = "Selecciona una conversación",
                            message = "Elige un chat local o inicia una difusión a varios dispositivos conectados.",
                        )
                    }
                }
            }
        }
    } else {
        if (activeConversation != null) {
            BackHandler { onCloseConversation() }
            ChatDetailPane(
                conversation = activeConversation,
                messages = allMessages[activeConversation.id].orEmpty(),
                pendingAttachments = pendingAttachments,
                showBack = true,
                onBack = onCloseConversation,
                onPickAttachments = onPickChatAttachments,
                onRemoveAttachment = onRemoveChatAttachment,
                onSend = { text -> onSendMessage(activeConversation.peerId, text, pendingAttachments) },
                onToggleEphemeral = { onToggleEphemeral(activeConversation.id, !activeConversation.isEphemeral) },
                onDeleteConversation = { onDeleteConversation(activeConversation.id) },
                onAttachmentAction = onAttachmentAction,
                modifier = modifier.fillMaxSize(),
            )
        } else {
            ConversationListPane(
                conversations = conversations,
                broadcastSessions = broadcastSessions,
                connectedCount = connectedPeers.size,
                selectedId = null,
                onSelect = onSelectConversation,
                onOpenBroadcast = onOpenBroadcast,
                modifier = modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun ConversationListPane(
    conversations: List<ConversationSummary>,
    broadcastSessions: List<BroadcastSession>,
    connectedCount: Int,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onOpenBroadcast: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionHeader(
                title = "Mensajes",
                subtitle = "$connectedCount dispositivo(s) conectado(s) • 100% local",
                trailing = {
                    FilledTonalIconButton(
                        onClick = onOpenBroadcast,
                        modifier = Modifier.testTag("open_broadcast_button"),
                    ) {
                        Icon(Icons.Rounded.Campaign, contentDescription = "Modo difusión")
                    }
                },
            )
        }

        if (broadcastSessions.isNotEmpty()) {
            item {
                val latest = broadcastSessions.first()
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Campaign,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Última difusión", style = MaterialTheme.typography.titleSmall)
                    }
                    if (latest.text.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            latest.text,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    latest.recipients.forEach { recipient ->
                        val color = when (recipient.status) {
                            MessageDeliveryStatus.DELIVERED -> StatusOnline
                            MessageDeliveryStatus.FAILED -> StatusError
                            else -> StatusWarning
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(recipient.peerName, style = MaterialTheme.typography.bodySmall)
                            StatusPill(
                                label = recipient.detail.ifBlank { recipient.status.label },
                                dotColor = color,
                            )
                        }
                    }
                }
            }
        }

        if (conversations.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.Forum,
                    title = "Sin conversaciones locales",
                    message = "Empareja un dispositivo desde Cercanos para intercambiar mensajes cifrados, APKs o archivos adjuntos sin Internet.",
                )
            }
        } else {
            items(conversations, key = { it.id }) { item ->
                val isSelected = item.id == selectedId
                LiquidGlassCard(
                    onClick = { onSelect(item.id) },
                    borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("conversation_card_${item.id}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                            ) {
                                Icon(
                                    imageVector = avatarIcon(item.peerAvatar),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(11.dp).size(22.dp),
                                )
                            }
                            if (item.isConnected) {
                                Box(
                                    modifier = Modifier
                                        .size(11.dp)
                                        .align(Alignment.BottomEnd)
                                        .clip(CircleShape)
                                        .background(StatusOnline),
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = item.peerName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = formatTime(item.lastMessageAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (item.isEphemeral) {
                                    Icon(
                                        Icons.Rounded.HistoryToggleOff,
                                        contentDescription = "Conversación temporal",
                                        tint = StatusWarning,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(
                                    text = item.lastMessagePreview.ifBlank { "Sin mensajes todavía" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (item.unreadCount > 0) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                    ) {
                                        Text(
                                            text = item.unreadCount.toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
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
}

@Composable
private fun ChatDetailPane(
    conversation: ConversationSummary,
    messages: List<ChatMessage>,
    pendingAttachments: List<PendingAttachment>,
    showBack: Boolean,
    onBack: () -> Unit,
    onPickAttachments: () -> Unit,
    onRemoveAttachment: (PendingAttachment) -> Unit,
    onSend: (String) -> Unit,
    onToggleEphemeral: () -> Unit,
    onDeleteConversation: () -> Unit,
    onAttachmentAction: (MessageAttachment) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        // Chat Header
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showBack) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Icon(
                        avatarIcon(conversation.peerAvatar),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(8.dp).size(20.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = conversation.peerName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (conversation.isConnected) "Conectado • TLS cifrado" else "Desconectado",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (conversation.isConnected) StatusOnline else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onToggleEphemeral,
                    modifier = Modifier.testTag("toggle_ephemeral_button"),
                ) {
                    Icon(
                        Icons.Rounded.HistoryToggleOff,
                        contentDescription = if (conversation.isEphemeral) "Modo temporal activo" else "Activar modo temporal",
                        tint = if (conversation.isEphemeral) StatusWarning else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onDeleteConversation,
                    modifier = Modifier.testTag("delete_conversation_button"),
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Eliminar conversación",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // Ephemeral indicator strip
        if (conversation.isEphemeral) {
            Surface(
                color = StatusWarning.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.HistoryToggleOff, contentDescription = null, tint = StatusWarning, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Modo temporal: estos mensajes se eliminarán al cerrar la sesión.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        // Messages list
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (messages.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.Shield,
                        title = "Canal directo y cifrado",
                        message = "Envía texto o adjunta varios archivos (APK, PDF, ZIP, imágenes, videos) directamente por tu red local.",
                    )
                }
            } else {
                items(messages, key = { it.id }) { msg ->
                    ChatMessageBubble(message = msg, onAttachmentAction = onAttachmentAction)
                }
            }
        }

        // Pending attachments strip
        if (pendingAttachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                pendingAttachments.forEach { att ->
                    FilterChip(
                        selected = true,
                        onClick = { onRemoveAttachment(att) },
                        label = {
                            Text(
                                text = att.fileName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 120.dp),
                            )
                        },
                        leadingIcon = {
                            Icon(fileCategoryIcon(att.category), contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        trailingIcon = {
                            Icon(Icons.Rounded.Close, contentDescription = "Quitar", modifier = Modifier.size(16.dp))
                        },
                    )
                }
            }
        }

        // Composer
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(
                    onClick = onPickAttachments,
                    modifier = Modifier.testTag("chat_attach_button"),
                ) {
                    Icon(Icons.Rounded.AttachFile, contentDescription = "Adjuntar archivos")
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("Escribe un mensaje…") },
                    maxLines = 4,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input"),
                )
                FilledIconButton(
                    onClick = {
                        onSend(draft)
                        draft = ""
                    },
                    enabled = draft.isNotBlank() || pendingAttachments.isNotEmpty(),
                    modifier = Modifier.size(48.dp).testTag("chat_send_button"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Enviar mensaje")
                }
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    onAttachmentAction: (MessageAttachment) -> Unit,
) {
    val isMe = message.isFromMe
    val bubbleColor = if (isMe) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val bubbleShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = if (isMe) 20.dp else 6.dp,
        bottomEnd = if (isMe) 6.dp else 20.dp,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            shape = bubbleShape,
            color = bubbleColor,
            border = BorderStroke(
                1.dp,
                if (isMe) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier.widthIn(max = 310.dp),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (message.isBroadcast) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(
                            Icons.Rounded.Campaign,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            "Difusión",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                if (message.text.isNotBlank()) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                message.attachments.forEach { attachment ->
                    Surface(
                        onClick = { onAttachmentAction(attachment) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                ) {
                                    Icon(
                                        fileCategoryIcon(attachment.category),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(8.dp).size(20.dp),
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = attachment.fileName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${attachment.category.label} • ${FileStorageHelper.formatBytes(attachment.fileSize)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    imageVector = when (attachment.status) {
                                        TransferStatus.COMPLETED -> Icons.Rounded.Verified
                                        TransferStatus.FAILED, TransferStatus.REJECTED -> Icons.Rounded.ErrorOutline
                                        else -> Icons.Rounded.Download
                                    },
                                    contentDescription = attachment.status.label,
                                    tint = when (attachment.status) {
                                        TransferStatus.COMPLETED -> StatusOnline
                                        TransferStatus.FAILED, TransferStatus.REJECTED -> StatusError
                                        else -> MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            if (attachment.status == TransferStatus.IN_PROGRESS) {
                                LinearProgressIndicator(
                                    progress = { attachment.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                                )
                            } else {
                                Text(
                                    text = attachment.status.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = formatTime(message.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (isMe) {
                        val icon = when (message.deliveryStatus) {
                            MessageDeliveryStatus.SENDING -> Icons.Rounded.Schedule
                            MessageDeliveryStatus.SENT -> Icons.Rounded.Done
                            MessageDeliveryStatus.DELIVERED -> Icons.Rounded.DoneAll
                            MessageDeliveryStatus.FAILED -> Icons.Rounded.ErrorOutline
                        }
                        val tint = when (message.deliveryStatus) {
                            MessageDeliveryStatus.DELIVERED -> StatusOnline
                            MessageDeliveryStatus.FAILED -> StatusError
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = message.deliveryStatus.label,
                            tint = tint,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun formatTime(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))
}
