package com.example.localcast.ui.screens

import android.Manifest
import android.net.wifi.p2p.WifiP2pDevice
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localcast.core.model.AppSettings
import com.example.localcast.core.model.ConnectionState
import com.example.localcast.core.model.NetworkStatus
import com.example.localcast.core.model.PeerDevice
import com.example.localcast.ui.components.DiscoveryRadarCanvas
import com.example.localcast.ui.components.EmptyStateCard
import com.example.localcast.ui.components.LiquidGlassCard
import com.example.localcast.ui.components.LocalCastBrandLogo
import com.example.localcast.ui.components.SectionHeader
import com.example.localcast.ui.components.StatusPill
import com.example.localcast.ui.components.avatarIcon
import com.example.localcast.ui.components.osIcon
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning

@Composable
fun NearbyScreen(
    settings: AppSettings,
    networkStatus: NetworkStatus,
    peers: List<PeerDevice>,
    wifiDirectPeers: List<WifiP2pDevice>,
    onRefresh: () -> Unit,
    onOpenQrPairing: () -> Unit,
    onConnectPeer: (PeerDevice) -> Unit,
    onDisconnectPeer: (String) -> Unit,
    onForgetPeer: (String) -> Unit,
    onMessagePeer: (PeerDevice) -> Unit,
    onToggleWifiDirect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val nearbyPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.NEARBY_WIFI_DEVICES
    } else {
        Manifest.permission.ACCESS_FINE_LOCATION
    }

    val wifiDirectPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onToggleWifiDirect(true)
    }

    val availablePeers = peers.filter { it.isAvailable || it.connectionState == ConnectionState.CONNECTED }
    val savedOfflinePeers = peers.filter { !it.isAvailable && it.connectionState != ConnectionState.CONNECTED }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top Brand Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LocalCastBrandLogo(size = 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "LocalCast",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = settings.deviceName.ifBlank { "Este dispositivo" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalIconButton(
                            onClick = onOpenQrPairing,
                            modifier = Modifier.testTag("open_qr_pairing_button"),
                        ) {
                            Icon(Icons.Rounded.QrCode2, contentDescription = "Emparejar con QR o código")
                        }
                        FilledTonalIconButton(
                            onClick = onRefresh,
                            modifier = Modifier.testTag("refresh_discovery_button"),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Actualizar búsqueda")
                        }
                    }
                }
            }

            // Hero Radar Discovery Card
            item {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StatusPill(
                                label = when {
                                    networkStatus.mdnsError != null -> "Revisar red"
                                    networkStatus.isDiscovering -> "Buscando en LAN"
                                    networkStatus.isServerRunning -> "En espera"
                                    else -> "Iniciando…"
                                },
                                dotColor = when {
                                    networkStatus.mdnsError != null -> StatusWarning
                                    networkStatus.isDiscovering -> StatusOnline
                                    else -> StatusInfo
                                },
                            )
                            StatusPill(
                                label = if (networkStatus.isServerRunning) "TLS activo" else "TLS offline",
                                dotColor = if (networkStatus.isServerRunning) MaterialTheme.colorScheme.primary else StatusError,
                            )
                        }

                        Spacer(Modifier.height(6.dp))
                        DiscoveryRadarCanvas(
                            isDiscovering = networkStatus.isDiscovering,
                            peerCount = availablePeers.size,
                            modifier = Modifier.size(196.dp),
                        )
                        Spacer(Modifier.height(6.dp))

                        Text(
                            text = when {
                                availablePeers.isEmpty() -> "Buscando dispositivos con LocalCast abierto"
                                availablePeers.size == 1 -> "1 dispositivo cercano disponible"
                                else -> "${availablePeers.size} dispositivos cercanos disponibles"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (!networkStatus.localIp.isNullOrBlank()) {
                                "${networkStatus.localIp}:${networkStatus.serverPort} • Código ${networkStatus.activePairingCode}"
                            } else {
                                "Sin IP Wi-Fi detectada • Usa punto de acceso o Wi-Fi local"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        networkStatus.mdnsError?.let { err ->
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = StatusWarning.copy(alpha = 0.14f),
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onOpenQrPairing,
                                modifier = Modifier.weight(1f).testTag("hero_qr_button"),
                            ) {
                                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("QR / Código")
                            }
                            Button(
                                onClick = onRefresh,
                                modifier = Modifier.weight(1f).testTag("hero_scan_button"),
                            ) {
                                Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Explorar")
                            }
                        }
                    }
                }
            }

            // Discovered & Connected Devices Section
            item {
                SectionHeader(
                    title = "Dispositivos detectados",
                    subtitle = "Descubrimiento real mDNS/DNS-SD (_localcast._tcp.)",
                )
            }

            if (availablePeers.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.Wifi,
                        title = "Aún no hay dispositivos cercanos",
                        message = "Abre LocalCast en otro teléfono o equipo conectado a la misma red Wi-Fi (o usa código QR / IP manual si el router aísla clientes). No se muestran dispositivos simulados.",
                        action = {
                            FilledTonalButton(onClick = onOpenQrPairing) {
                                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Conectar por QR o IP")
                            }
                        },
                    )
                }
            } else {
                items(availablePeers, key = { it.id }) { peer ->
                    PeerDeviceCard(
                        peer = peer,
                        onConnect = { onConnectPeer(peer) },
                        onDisconnect = { onDisconnectPeer(peer.id) },
                        onForget = { onForgetPeer(peer.id) },
                        onMessage = { onMessagePeer(peer) },
                    )
                }
            }

            // Wi-Fi Direct optional card
            item {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WifiTethering,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(10.dp).size(22.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Wi-Fi Direct", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${networkStatus.wifiDirectStatus}" +
                                    if (wifiDirectPeers.isNotEmpty()) " • ${wifiDirectPeers.size} nodo(s)" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.wifiDirectEnabled,
                            enabled = networkStatus.wifiDirectSupported,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable) {
                                    wifiDirectPermissionLauncher.launch(nearbyPermission)
                                } else {
                                    onToggleWifiDirect(false)
                                }
                            },
                            modifier = Modifier.testTag("wifi_direct_switch"),
                        )
                    }
                    if (wifiDirectPeers.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        wifiDirectPeers.forEach { device ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = device.deviceName.ifBlank { "Nodo P2P" },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = if (device.status == WifiP2pDevice.CONNECTED) "Conectado" else "Disponible",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Saved Trusted Peers (Offline)
            if (savedOfflinePeers.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Dispositivos vinculados",
                        subtitle = "Guardados localmente con huella TLS fijada",
                    )
                }
                items(savedOfflinePeers, key = { "saved_${it.id}" }) { peer ->
                    PeerDeviceCard(
                        peer = peer,
                        onConnect = { onConnectPeer(peer) },
                        onDisconnect = { onDisconnectPeer(peer.id) },
                        onForget = { onForgetPeer(peer.id) },
                        onMessage = { onMessagePeer(peer) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PeerDeviceCard(
    peer: PeerDevice,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onForget: () -> Unit,
    onMessage: () -> Unit,
) {
    val isConnected = peer.connectionState == ConnectionState.CONNECTED
    val dotColor = when (peer.connectionState) {
        ConnectionState.CONNECTED -> StatusOnline
        ConnectionState.DISCOVERED -> StatusInfo
        ConnectionState.CONNECTING, ConnectionState.PAIRING_PENDING -> StatusWarning
        ConnectionState.OFFLINE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("peer_card_${peer.id}"),
        borderColor = if (isConnected) {
            StatusOnline.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.outline
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = if (isConnected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            ) {
                Icon(
                    imageVector = avatarIcon(peer.avatar),
                    contentDescription = null,
                    tint = if (isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp).size(24.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = peer.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (peer.isTrusted) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = "Dispositivo verificado",
                            tint = StatusOnline,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        osIcon(peer.os.label),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "${peer.os.label} • ${peer.discoveryMethod} • ${peer.host}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            StatusPill(label = peer.connectionState.label, dotColor = dotColor)
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isConnected) {
                Button(
                    onClick = onMessage,
                    modifier = Modifier.weight(1f).testTag("message_peer_${peer.id}"),
                ) {
                    Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Abrir chat")
                }
                IconButton(onClick = onDisconnect) {
                    Icon(Icons.Rounded.LinkOff, contentDescription = "Desconectar")
                }
            } else {
                Button(
                    onClick = onConnect,
                    enabled = peer.isAvailable || peer.host.isNotBlank(),
                    modifier = Modifier.weight(1f).testTag("connect_peer_${peer.id}"),
                ) {
                    Text(if (peer.isTrusted) "Reconectar" else "Conectar y emparejar")
                }
                if (peer.isTrusted) {
                    IconButton(onClick = onForget) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Olvidar dispositivo",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}
