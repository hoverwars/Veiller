package com.veiller.app.data.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.veiller.app.MainActivity
import com.veiller.app.R

/** Muestra las alertas recibidas por push. Al tocarlas se abre el detalle de la alerta. */
object AlertNotifications {
    const val CHANNEL_ID = "alerts"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Alertas de salud", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Avisos cuando un paciente de tu círculo necesita atención"
            },
        )
    }

    fun show(context: Context, alert: PushAlert) {
        // Sin permiso (Android 13+) no se puede mostrar nada; la alerta sigue visible dentro de la app.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(PushAlert.EXTRA_ALERT_ID, alert.alertId)
            putExtra(PushAlert.EXTRA_CIRCLE_ID, alert.circleId)
        }
        val pending = PendingIntent.getActivity(
            context, alert.alertId.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(PushText.title(alert.type))
            .setContentText(PushText.BODY)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(alert.alertId.hashCode(), notification)
    }
}
