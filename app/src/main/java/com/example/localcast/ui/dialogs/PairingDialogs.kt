package com.example.localcast.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.localcast.core.model.IncomingFileOffer
import com.example.localcast.core.model.IncomingPairingRequest
import com.example.localcast.core.model.PairingPayload
import com.example.localcast.core.model.PeerDevice
import com.example.localcast.core.model.PendingAttachment
import com.example.localcast.core.network.FileStorageHelper
import com.example.localcast.core.network.QrCodeGenerator
import com.example.localcast.ui.components.fileCategoryIcon
import com.example.ui.theme.StatusWarning

@Composable
fun PairingConfirmationDialog(
    request: IncomingPairingRequest,
    shortFingerprint: String,
    onAccept: () -> Unit,
    onReject: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!request.isIncoming) onReject() },
        icon = {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = if (request.isIncoming) "Confirmar conexión entrante" else "Esperando confirmación",
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "${request.peerName} (${request.peerOs.label}) • ${request.host}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                ) {
                    Text(
                        text = request.verificationCode,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            letterSpacing = 6.sp,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                }
                Text(
                    text = "Verifica que este código coincida en ambos dispositivos antes de confiar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (shortFingerprint.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = "SHA-256: $shortFingerprint",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (request.isIncoming) {
                Button(
                    onClick = onAccept,
                    modifier = Modifier.testTag("accept_pairing_button"),
                ) {
                    Text("Emparejar")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onReject,
                modifier = Modifier.testTag("reject_pairing_button"),
            ) {
                Text(if (request.isIncoming) "Rechazar" else "Cancelar")
            }
        },
    )
}

@Composable
fun QrPairingDialog(
    payload: PairingPayload,
    onRegenerateCode: () -> Unit,
    onConnectManual: (host: String, port: String, code: String) -> Unit,
    onConnectFromUri: (raw: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var hostInput by remember { mutableStateOf("") }
    var portInput by remember { mutableStateOf("48250") }
    var codeInput by remember { mutableStateOf("") }
    var uriInput by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val uriString = remember(payload) { payload.toUriString() }
    val qrBitmap = remember(uriString) { QrCodeGenerator.generate(uriString, 520) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Emparejar dispositivo", style = MaterialTheme.typography.titleLarge)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
                    }
                }

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("Mi código QR") }
                    SegmentedButton(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("Conectar") }
                }

                if (selectedTab == 0) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (qrBitmap != null && payload.host.isNotBlank() && payload.port > 0) {
                            Box(
                                modifier = Modifier
                                    .size(216.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .padding(12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    bitmap = qrBitmap,
                                    contentDescription = "Código QR de emparejamiento LocalCast",
                                    modifier = Modifier.size(192.dp),
                                )
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Text(
                                    text = "Conéctate a una red Wi-Fi o activa un punto de acceso local para generar tu dirección LAN.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column {
                                    Text("Código de 6 dígitos", style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        text = payload.pairingCode,
                                        style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = 4.sp),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                IconButton(
                                    onClick = onRegenerateCode,
                                    modifier = Modifier.testTag("regenerate_code_button"),
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Generar nuevo código")
                                }
                            }
                        }

                        Text(
                            text = if (payload.host.isNotBlank()) {
                                "LAN: ${payload.host}:${payload.port}"
                            } else {
                                "Sin IP local detectada"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(uriString)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("copy_pairing_uri_button"),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Copiar enlace de vínculo")
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Pega el enlace QR de otro dispositivo o introduce su IP local manualmente (útil si el router bloquea mDNS).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = uriInput,
                            onValueChange = { uriInput = it },
                            label = { Text("Enlace localcast://pair") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("qr_uri_input"),
                        )
                        Button(
                            onClick = {
                                onConnectFromUri(uriInput)
                                onDismiss()
                            },
                            enabled = uriInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().testTag("connect_qr_uri_button"),
                        ) {
                            Text("Conectar desde enlace")
                        }

                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = hostInput,
                                onValueChange = { hostInput = it },
                                label = { Text("IP local") },
                                placeholder = { Text("192.168.1.24") },
                                singleLine = true,
                                modifier = Modifier.weight(1.7f).testTag("manual_host_input"),
                            )
                            OutlinedTextField(
                                value = portInput,
                                onValueChange = { portInput = it.filter { ch -> ch.isDigit() } },
                                label = { Text("Puerto") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("manual_port_input"),
                            )
                        }
                        OutlinedTextField(
                            value = codeInput,
                            onValueChange = { codeInput = it.filter { ch -> ch.isDigit() }.take(6) },
                            label = { Text("Código (opcional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("manual_code_input"),
                        )
                        OutlinedButton(
                            onClick = {
                                onConnectManual(hostInput, portInput, codeInput)
                                onDismiss()
                            },
                            enabled = hostInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().testTag("connect_manual_button"),
                        ) {
                            Text("Conectar por TCP/TLS")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun IncomingFileOfferDialog(
    offer: IncomingFileOffer,
    onAccept: () -> Unit,
    onReject: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onReject,
        icon = {
            Icon(
                imageVector = if (offer.isApk) Icons.Rounded.Warning else Icons.Rounded.Security,
                contentDescription = null,
                tint = if (offer.isApk) StatusWarning else MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = if (offer.isApk) "Archivo APK entrante" else "Aceptar transferencia",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${offer.peerName} quiere enviarte:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(offer.fileName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            FileStorageHelper.formatBytes(offer.fileSize),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (offer.isApk) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = StatusWarning.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.4f)),
                    ) {
                        Text(
                            text = "Advertencia de seguridad: los archivos APK pueden modificar tu dispositivo. LocalCast nunca los ejecuta ni instala automáticamente.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onAccept,
                modifier = Modifier.testTag("accept_file_button"),
            ) {
                Text("Aceptar")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onReject,
                modifier = Modifier.testTag("reject_file_button"),
            ) {
                Text("Rechazar")
            }
        },
    )
}

@Composable
fun ApkSecurityWarningDialog(
    fileName: String,
    sha256: String,
    onOpenFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = StatusWarning,
            )
        },
        title = {
            Text("Advertencia antes de instalar APK", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Recibiste el paquete \"$fileName\". Por tu seguridad y para cumplir con la política de distribución, LocalCast no instala aplicaciones ni ejecuta archivos automáticamente.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "Verifica que confíes plenamente en el remitente antes de abrirlo manualmente desde tu gestor de archivos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (sha256.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = "SHA-256 verificado:\n${sha256.take(32)}…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onOpenFolder()
                    onDismiss()
                },
                modifier = Modifier.testTag("apk_open_folder_button"),
            ) {
                Text("Abrir carpeta")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Entendido")
            }
        },
    )
}

@Composable
fun BroadcastComposerDialog(
    connectedPeers: List<PeerDevice>,
    pendingAttachments: List<PendingAttachment>,
    onPickAttachments: () -> Unit,
    onRemoveAttachment: (PendingAttachment) -> Unit,
    onSend: (peerIds: List<String>, text: String, attachments: List<PendingAttachment>) -> Unit,
    onDismiss: () -> Unit,
) {
    var message by remember { mutableStateOf("") }
    val selectedIds = remember(connectedPeers) {
        mutableStateListOf<String>().apply { addAll(connectedPeers.map { it.id }) }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Modo difusión", style = MaterialTheme.typography.titleLarge)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
                    }
                }

                if (connectedPeers.isEmpty()) {
                    Text(
                        "No hay dispositivos conectados en este momento. Conecta uno o varios desde Cercanos.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        "Selecciona los destinatarios (${selectedIds.size}/${connectedPeers.size}):",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    connectedPeers.forEach { peer ->
                        val checked = peer.id in selectedIds
                        Surface(
                            onClick = {
                                if (checked) selectedIds.remove(peer.id) else selectedIds.add(peer.id)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (checked) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        if (checked) selectedIds.remove(peer.id) else selectedIds.add(peer.id)
                                    },
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(peer.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${peer.os.label} • ${peer.host}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (checked) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it },
                        label = { Text("Mensaje para todos") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth().testTag("broadcast_message_input"),
                    )

                    if (pendingAttachments.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            pendingAttachments.forEach { att ->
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
                                            fileCategoryIcon(att.category),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            att.fileName,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(onClick = { onRemoveAttachment(att) }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Quitar adjunto")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onPickAttachments,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Adjuntar")
                        }
                        Button(
                            onClick = {
                                onSend(selectedIds.toList(), message, pendingAttachments)
                                onDismiss()
                            },
                            enabled = selectedIds.isNotEmpty() && (message.isNotBlank() || pendingAttachments.isNotEmpty()),
                            modifier = Modifier.weight(1f).testTag("send_broadcast_button"),
                        ) {
                            Text("Difundir")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProtocolSpecDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Protocolo LocalCast v1", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Arquitectura preparada para clientes Android, Windows y Linux sobre la misma red local.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "• Descubrimiento: mDNS/DNS-SD (_localcast._tcp.) con registros TXT (v, id, name, os, av, fp, port).\n" +
                        "• Transporte: TCP + TLS 1.3 (respaldo TLS 1.2) en puerto 48250.\n" +
                        "• Identidad: Certificado ECDSA P-256 autofirmado con huella SHA-256 fijada tras confirmación de 6 dígitos.\n" +
                        "• Tramas: 4 bytes big-endian de longitud + encabezado JSON UTF-8 + fragmentos binarios de 64 KiB.\n" +
                        "• Integridad: Hash SHA-256 calculado y validado extremo a extremo.",
                    style = MaterialTheme.typography.labelSmall.copy(lineHeight = 17.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Sin Internet, sin Firebase, sin cuentas y sin servidores externos.",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Cerrar") }
        },
    )
}
