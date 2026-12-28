package com.example.localcast.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.localcast.core.model.AppSettings
import com.example.localcast.core.model.IncomingFileOffer
import com.example.localcast.core.model.PeerDevice
import com.example.localcast.core.model.PendingAttachment
import com.example.localcast.core.model.TransferDirection
import com.example.localcast.core.model.TransferRecord
import com.example.localcast.core.model.TransferStatus
import com.example.localcast.core.network.FileStorageHelper
import com.example.localcast.ui.components.EmptyStateCard
import com.example.localcast.ui.components.LiquidGlassCard
import com.example.localcast.ui.components.SectionHeader
import com.example.localcast.ui.components.StatusPill
import com.example.localcast.ui.components.fileCategoryIcon
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning

private enum class TransferFilter(val label: String) {
    ALL("Todas"),
    ACTIVE("Activas"),
    COMPLETED("Completadas"),
    ERRORS("Errores"),
}

@Composable
fun TransfersScreen(
    settings: AppSettings,
    connectedPeers: List<PeerDevice>,
    transfers: List<TransferRecord>,
    incomingOffers: List<IncomingFileOffer>,
    stagedFiles: List<PendingAttachment>,
    onPickFilesToSend: () -> Unit,
    onPickDestinationFolder: () -> Unit,
    onRemoveStagedFile: (PendingAttachment) -> Unit,
    onSendStagedFiles: (peerIds: List<String>) -> Unit,
    onAcceptOffer: (IncomingFileOffer) -> Unit,
    onRejectOffer: (IncomingFileOffer) -> Unit,
    onCancelTransfer: (String) -> Unit,
    onRetryTransfer: (TransferRecord) -> Unit,
    onOpenTransferItem: (TransferRecord) -> Unit,
    onClearFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var filter by remember { mutableStateOf(TransferFilter.ALL) }
    var showRecipientPicker by remember { mutableStateOf(false) }

    val filtered = remember(transfers, filter) {
        when (filter) {
            TransferFilter.ALL -> transfers
            TransferFilter.ACTIVE -> transfers.filter {
                it.status in setOf(
                    TransferStatus.AWAITING_ACCEPTANCE,
                    TransferStatus.QUEUED,
                    TransferStatus.IN_PROGRESS,
                    TransferStatus.VERIFYING,
                )
            }
            TransferFilter.COMPLETED -> transfers.filter { it.status == TransferStatus.COMPLETED }
            TransferFilter.ERRORS -> transfers.filter {
                it.status in setOf(TransferStatus.FAILED, TransferStatus.REJECTED, TransferStatus.CANCELLED)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionHeader(
                    title = "Transferencias",
                    subtitle = "TCP + TLS directo • sin límites ni nube",
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilledTonalIconButton(
                                onClick = onPickDestinationFolder,
                                modifier = Modifier.testTag("pick_destination_folder_button"),
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = "Carpeta de destino")
                            }
                            if (transfers.any { it.status == TransferStatus.COMPLETED || it.status == TransferStatus.FAILED || it.status == TransferStatus.CANCELLED }) {
                                FilledTonalIconButton(
                                    onClick = onClearFinished,
                                    modifier = Modifier.testTag("clear_finished_transfers_button"),
                                ) {
                                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Limpiar historial")
                                }
                            }
                        }
                    },
                )
            }

            // Quick Send & Destination Card
            item {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Destino de recepción", style = MaterialTheme.typography.labelMedium)
                            Text(
                                text = settings.destinationDisplayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(onClick = onPickDestinationFolder) {
                            Text("Cambiar")
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Admite APK, ZIP, PDF, imágenes, videos, audio y documentos mediante el selector nativo de Android.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))

                    if (stagedFiles.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            stagedFiles.forEach { file ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            fileCategoryIcon(file.category),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                file.fileName,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                "${file.category.label} • ${FileStorageHelper.formatBytes(file.fileSize)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        IconButton(onClick = { onRemoveStagedFile(file) }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Quitar archivo")
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onPickFilesToSend,
                            modifier = Modifier.weight(1f).testTag("pick_files_button"),
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (stagedFiles.isEmpty()) "Elegir archivos" else "Añadir más")
                        }
                        Button(
                            onClick = { showRecipientPicker = true },
                            enabled = stagedFiles.isNotEmpty() && connectedPeers.isNotEmpty(),
                            modifier = Modifier.weight(1f).testTag("choose_recipients_send_button"),
                        ) {
                            Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Enviar (${stagedFiles.size})")
                        }
                    }

                    if (stagedFiles.isNotEmpty() && connectedPeers.isEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Conecta al menos un dispositivo en Cercanos para enviar estos archivos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusWarning,
                        )
                    }
                }
            }

            // Incoming offers banner
            if (incomingOffers.isNotEmpty()) {
                items(incomingOffers, key = { "offer_${it.transferId}" }) { offer ->
                    LiquidGlassCard(
                        borderColor = if (offer.isApk) StatusWarning.copy(alpha = 0.55f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (offer.isApk) Icons.Rounded.Warning else Icons.Rounded.ArrowDownward,
                                contentDescription = null,
                                tint = if (offer.isApk) StatusWarning else MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Oferta entrante de ${offer.peerName}", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${offer.fileName} • ${FileStorageHelper.formatBytes(offer.fileSize)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onRejectOffer(offer) },
                                modifier = Modifier.weight(1f),
                            ) { Text("Rechazar") }
                            Button(
                                onClick = { onAcceptOffer(offer) },
                                modifier = Modifier.weight(1f),
                            ) { Text("Aceptar") }
                        }
                    }
                }
            }

            // Filter Chips
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TransferFilter.entries.forEach { option ->
                        FilterChip(
                            selected = filter == option,
                            onClick = { filter = option },
                            label = { Text(option.label) },
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.SwapVert,
                        title = "Sin transferencias en esta vista",
                        message = "El progreso, la velocidad real (MB/s), el tiempo estimado y la verificación SHA-256 aparecerán aquí durante los envíos.",
                        action = {
                            FilledTonalButton(onClick = onPickFilesToSend) {
                                Text("Seleccionar archivos")
                            }
                        },
                    )
                }
            } else {
                items(filtered, key = { it.id }) { record ->
                    TransferItemCard(
                        record = record,
                        onCancel = { onCancelTransfer(record.id) },
                        onRetry = { onRetryTransfer(record) },
                        onOpen = { onOpenTransferItem(record) },
                    )
                }
            }
        }
    }

    if (showRecipientPicker) {
        val selectedIds = remember(connectedPeers) {
            mutableStateListOf<String>().apply { addAll(connectedPeers.map { it.id }) }
        }
        AlertDialog(
            onDismissRequest = { showRecipientPicker = false },
            title = { Text("Elegir destinatarios") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enviar ${stagedFiles.size} archivo(s) a uno o varios dispositivos conectados:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    connectedPeers.forEach { peer ->
                        val checked = peer.id in selectedIds
                        Surface(
                            onClick = {
                                if (checked) selectedIds.remove(peer.id) else selectedIds.add(peer.id)
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        if (checked) selectedIds.remove(peer.id) else selectedIds.add(peer.id)
                                    },
                                )
                                Column {
                                    Text(peer.name, style = MaterialTheme.typography.titleSmall)
                                    Text(peer.host, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSendStagedFiles(selectedIds.toList())
                        showRecipientPicker = false
                    },
                    enabled = selectedIds.isNotEmpty(),
                ) {
                    Text("Enviar ahora")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRecipientPicker = false }) { Text("Cancelar") }
            },
        )
    }
}

@Composable
private fun TransferItemCard(
    record: TransferRecord,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onOpen: () -> Unit,
) {
    val progress = if (record.fileSize > 0L) {
        (record.bytesTransferred.toFloat() / record.fileSize.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val pillColor = when (record.status) {
        TransferStatus.COMPLETED -> StatusOnline
        TransferStatus.IN_PROGRESS, TransferStatus.VERIFYING -> MaterialTheme.colorScheme.primary
        TransferStatus.AWAITING_ACCEPTANCE, TransferStatus.QUEUED -> StatusInfo
        TransferStatus.FAILED, TransferStatus.REJECTED, TransferStatus.CANCELLED -> StatusError
    }

    LiquidGlassCard(
        onClick = if (record.status == TransferStatus.COMPLETED) onOpen else null,
        borderColor = when (record.status) {
            TransferStatus.IN_PROGRESS -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            TransferStatus.COMPLETED -> StatusOnline.copy(alpha = 0.35f)
            else -> MaterialTheme.colorScheme.outline
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("transfer_card_${record.id}"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
            ) {
                Icon(
                    imageVector = fileCategoryIcon(record.category),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(10.dp).size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (record.direction == TransferDirection.OUTGOING) {
                            Icons.Rounded.ArrowUpward
                        } else {
                            Icons.Rounded.ArrowDownward
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = "${record.peerName} • ${record.category.label} • ${FileStorageHelper.formatBytes(record.fileSize)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            StatusPill(label = record.status.label, dotColor = pillColor)
        }

        if (record.status == TransferStatus.IN_PROGRESS || record.status == TransferStatus.VERIFYING) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${(progress * 100).toInt()}% • ${FileStorageHelper.formatSpeed(record.speedBytesPerSec)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "ETA: ${FileStorageHelper.formatEta(record.etaSeconds)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (!record.errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = record.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = StatusError,
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (record.status == TransferStatus.COMPLETED && record.isVerified) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        Icons.Rounded.Verified,
                        contentDescription = "SHA-256 verificado",
                        tint = StatusOnline,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "SHA-256 verificado",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusOnline,
                    )
                }
            } else {
                Spacer(Modifier.width(1.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (record.status in setOf(TransferStatus.AWAITING_ACCEPTANCE, TransferStatus.QUEUED, TransferStatus.IN_PROGRESS)) {
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier.testTag("cancel_transfer_${record.id}"),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Cancelar")
                    }
                }
                if (record.status in setOf(TransferStatus.FAILED, TransferStatus.CANCELLED, TransferStatus.REJECTED) &&
                    record.direction == TransferDirection.OUTGOING
                ) {
                    TextButton(
                        onClick = onRetry,
                        modifier = Modifier.testTag("retry_transfer_${record.id}"),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reintentar")
                    }
                }
                if (record.status == TransferStatus.COMPLETED && record.direction == TransferDirection.INCOMING) {
                    FilledTonalButton(onClick = onOpen) {
                        Text(if (record.fileName.endsWith(".apk", ignoreCase = true)) "Ver aviso APK" else "Abrir")
                    }
                }
            }
        }
    }
}
