package com.example.localcast.core.network

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

class LocalCastNotifier(private val context: Context) {

    companion object {
        const val CHANNEL_TRANSFERS = "localcast_transfers"
        const val CHANNEL_MESSAGES = "localcast_messages"
        const val CHANNEL_SERVICE = "localcast_service"
        const val SERVICE_NOTIFICATION_ID = 4100
    }

    init {
        ensureChannels()
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val transfers = NotificationChannel(
                CHANNEL_TRANSFERS,
                context.getString(R.string.notification_channel_transfers),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.notification_channel_transfers_desc)
            }
            val messages = NotificationChannel(
                CHANNEL_MESSAGES,
                context.getString(R.string.notification_channel_messages),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.notification_channel_messages_desc)
            }
            val service = NotificationChannel(
                CHANNEL_SERVICE,
                context.getString(R.string.notification_channel_service),
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = context.getString(R.string.notification_channel_service_desc)
            }
            nm.createNotificationChannels(listOf(transfers, messages, service))
        }
    }

    private fun canPost(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    private fun launchIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun buildServiceNotification(statusText: String): Notification {
        return NotificationCompat.Builder(context, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_localcast)
            .setContentTitle("LocalCast activo en red local")
            .setContentText(statusText)
            .setOngoing(true)
            .setContentIntent(launchIntent())
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    fun notifyTransferProgress(
        transferId: String,
        fileName: String,
        percent: Int,
        speedText: String,
        outgoing: Boolean,
        enabled: Boolean,
    ) {
        if (!enabled || !canPost()) return
        val title = if (outgoing) "Enviando $fileName" else "Recibiendo $fileName"
        val notification = NotificationCompat.Builder(context, CHANNEL_TRANSFERS)
            .setSmallIcon(R.drawable.ic_stat_localcast)
            .setContentTitle(title)
            .setContentText("$percent% • $speedText")
            .setProgress(100, percent.coerceIn(0, 100), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(launchIntent())
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(transferId.hashCode(), notification) }
    }

    fun notifyTransferResult(
        transferId: String,
        fileName: String,
        success: Boolean,
        message: String,
        enabled: Boolean,
    ) {
        if (!enabled || !canPost()) return
        val title = if (success) "Transferencia completada" else "Transferencia finalizada"
        val notification = NotificationCompat.Builder(context, CHANNEL_TRANSFERS)
            .setSmallIcon(R.drawable.ic_stat_localcast)
            .setContentTitle(title)
            .setContentText("$fileName — $message")
            .setAutoCancel(true)
            .setContentIntent(launchIntent())
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(transferId.hashCode(), notification) }
    }

    fun notifyIncomingMessage(
        senderName: String,
        preview: String,
        enabled: Boolean,
    ) {
        if (!enabled || !canPost()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_localcast)
            .setContentTitle(senderName)
            .setContentText(preview)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(launchIntent())
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify((senderName + "_msg").hashCode(), notification)
        }
    }

    fun notifyPairingRequest(peerName: String, code: String, enabled: Boolean) {
        if (!enabled || !canPost()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_localcast)
            .setContentTitle("Solicitud de emparejamiento")
            .setContentText("$peerName • Código $code")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(launchIntent())
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(("pair_" + peerName).hashCode(), notification)
        }
    }
}
