package com.example.localcast.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HistoryToggleOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.localcast.core.model.AccentPreset
import com.example.localcast.core.model.AppSettings
import com.example.localcast.core.model.DeviceAvatar
import com.example.localcast.core.model.NetworkStatus
import com.example.localcast.core.model.ThemeMode
import com.example.localcast.ui.components.LiquidGlassCard
import com.example.localcast.ui.components.LocalCastBrandLogo
import com.example.localcast.ui.components.SectionHeader
import com.example.localcast.ui.components.avatarIcon
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.IndigoGlass
import com.example.ui.theme.MagentaNova
import com.example.ui.theme.StatusError

@Composable
fun SettingsScreen(
    settings: AppSettings,
    networkStatus: NetworkStatus,
    shortFingerprint: String,
    onUpdateDeviceName: (String) -> Unit,
    onUpdateAvatar: (DeviceAvatar) -> Unit,
    onUpdateThemeMode: (ThemeMode) -> Unit,
    onUpdateAccentPreset: (AccentPreset) -> Unit,
    onUpdateNotifications: (Boolean) -> Unit,
    onPickDestinationFolder: () -> Unit,
    onResetDestinationFolder: () -> Unit,
    onUpdateDiscoverable: (Boolean) -> Unit,
    onUpdateAutoDiscovery: (Boolean) -> Unit,
    onToggleWifiDirect: (Boolean) -> Unit,
    onUpdateDefaultEphemeral: (Boolean) -> Unit,
    onUpdateRequireConsent: (Boolean) -> Unit,
    onPurgeEphemeral: () -> Unit,
    onClearAllHistory: () -> Unit,
    onOpenProtocolSpec: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showRenameDialog by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onUpdateNotifications(granted)
    }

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

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SectionHeader(
                    title = "Ajustes",
                    subtitle = "Identidad local, apariencia, privacidad y red",
                )
            }

            // Device Identity Card
            item {
                LiquidGlassCard(
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Icon(
                                imageVector = avatarIcon(settings.avatar),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(14.dp).size(26.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(settings.deviceName, style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "Huella TLS: ${shortFingerprint.ifBlank { "generando…" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { showRenameDialog = true },
                            modifier = Modifier.testTag("rename_device_button"),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Cambiar nombre")
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Icono del dispositivo",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DeviceAvatar.entries.forEach { avatar ->
                            val selected = settings.avatar == avatar
                            Surface(
                                onClick = { onUpdateAvatar(avatar) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                border = if (selected) {
                                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                } else null,
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = avatarIcon(avatar),
                                        contentDescription = avatar.label,
                                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Appearance Section
            item {
                LiquidGlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Apariencia", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(12.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = settings.themeMode == mode,
                                onClick = { onUpdateThemeMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                            ) {
                                Text(mode.label)
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Color de acento",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AccentPreset.entries.forEach { preset ->
                            val swatch = when (preset) {
                                AccentPreset.ELECTRIC_VIOLET -> ElectricViolet
                                AccentPreset.CYAN_PULSE -> CyanPulse
                                AccentPreset.INDIGO_GLASS -> IndigoGlass
                                AccentPreset.MAGENTA_NOVA -> MagentaNova
                            }
                            val selected = settings.accentPreset == preset
                            Surface(
                                onClick = { onUpdateAccentPreset(preset) },
                                shape = RoundedCornerShape(14.dp),
                                color = swatch.copy(alpha = if (selected) 0.24f else 0.1f),
                                border = BorderStroke(if (selected) 2.dp else 1.dp, swatch),
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(swatch),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Network & Discovery
            item {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Red y descubrimiento", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    SettingSwitchRow(
                        icon = Icons.Rounded.Visibility,
                        title = "Dispositivo visible",
                        subtitle = "Anunciar presencia por mDNS en tu red local",
                        checked = settings.isDiscoverable,
                        onCheckedChange = onUpdateDiscoverable,
                    )
                    SettingSwitchRow(
                        icon = Icons.Rounded.Radar,
                        title = "Descubrimiento automático",
                        subtitle = "Buscar nodos LocalCast al abrir la aplicación",
                        checked = settings.autoDiscovery,
                        onCheckedChange = onUpdateAutoDiscovery,
                    )
                    SettingSwitchRow(
                        icon = Icons.Rounded.WifiTethering,
                        title = "Wi-Fi Direct",
                        subtitle = "Alternativa P2P cuando no hay router Wi-Fi",
                        checked = settings.wifiDirectEnabled,
                        enabled = networkStatus.wifiDirectSupported,
                        onCheckedChange = { enable ->
                            if (enable) wifiDirectPermissionLauncher.launch(nearbyPermission)
                            else onToggleWifiDirect(false)
                        },
                    )
                }
            }

            // Storage & Notifications
            item {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Archivos y notificaciones", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    SettingSwitchRow(
                        icon = Icons.Rounded.Notifications,
                        title = "Notificaciones locales",
                        subtitle = "Avisos de mensajes, vínculos y progreso",
                        checked = settings.notificationsEnabled,
                        onCheckedChange = { enable ->
                            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onUpdateNotifications(enable)
                            }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onPickDestinationFolder)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Carpeta de recepción", style = MaterialTheme.typography.titleSmall)
                            Text(
                                settings.destinationDisplayName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (settings.destinationTreeUri != null) {
                            TextButton(onClick = onResetDestinationFolder) {
                                Text("Restablecer")
                            }
                        }
                    }
                }
            }

            // Security, Privacy & History
            item {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Seguridad y privacidad", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    SettingSwitchRow(
                        icon = Icons.Rounded.Security,
                        title = "Confirmar cada transferencia",
                        subtitle = "Exigir aceptación manual antes de recibir archivos",
                        checked = settings.requireTransferConsent,
                        onCheckedChange = onUpdateRequireConsent,
                    )
                    SettingSwitchRow(
                        icon = Icons.Rounded.HistoryToggleOff,
                        title = "Chats temporales por defecto",
                        subtitle = "No guardar nuevas conversaciones al cerrar sesión",
                        checked = settings.defaultEphemeral,
                        onCheckedChange = onUpdateDefaultEphemeral,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onPurgeEphemeral,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Borrar temporales")
                        }
                        OutlinedButton(
                            onClick = { showClearConfirm = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusError),
                            border = BorderStroke(1.dp, StatusError.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1f).testTag("clear_all_history_button"),
                        ) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Limpiar todo")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Permisos mínimos: red local para mDNS/TCP/TLS, selector nativo SAF sin acceso amplio al almacenamiento, y notificaciones contextuales.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // About & Protocol v1
            item {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LocalCastBrandLogo(size = 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("LocalCast", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Ecosistema offline con Localify y localTube",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FilterChip(
                            selected = false,
                            onClick = {},
                            label = { Text("v${BuildConfig.VERSION_NAME}") },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onOpenProtocolSpec,
                            modifier = Modifier.fillMaxWidth().testTag("protocol_spec_button"),
                        ) {
                            Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Protocolo multiplataforma v1")
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                        Text(
                            "Android 9 – 17 compatible • Sin Internet • Sin cuentas",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        var nameDraft by remember { mutableStateOf(settings.deviceName) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Nombre del dispositivo") },
            text = {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it.take(36) },
                    label = { Text("Nombre visible en LAN") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("device_name_input"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateDeviceName(nameDraft)
                        showRenameDialog = false
                    },
                    enabled = nameDraft.isNotBlank(),
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancelar") }
            },
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Eliminar todo el historial") },
            text = {
                Text("Se borrarán todas las conversaciones, mensajes e historial de transferencias guardados localmente. Los archivos ya recibidos en tu carpeta se conservan.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAllHistory()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError, contentColor = Color.White),
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancelar") }
            },
        )
    }
}

@Composable
private fun SettingSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
    }
}
