package com.abraham.opsound.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.abraham.opsound.MainActivity
import com.abraham.opsound.R

/** Cuando Opsound termina de actualizarse, avisa con una notificación para abrirla de nuevo. */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("actualizaciones", "Actualizaciones de Opsound", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, 8,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
        val notification = NotificationCompat.Builder(context, "actualizaciones")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Opsound se actualizó ✓")
            .setContentText("Ya tienes la v$version. Toca para abrirla y ver qué hay de nuevo.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).cancel(1001) // quita el aviso de "nueva versión"
        runCatching { NotificationManagerCompat.from(context).notify(1002, notification) }
    }
}
