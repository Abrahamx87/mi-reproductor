package com.abraham.opsound.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.abraham.opsound.MainActivity
import com.abraham.opsound.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Revisa cada pocas horas, aunque Opsound esté cerrada, si hay versión nueva.
 * Si la hay, la descarga en segundo plano y te avisa con una notificación.
 */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val info = runCatching { Updater.checkForUpdate(applicationContext) }.getOrNull() ?: return@withContext Result.success()
        // Se deja descargada y verificada, para que al tocar "Actualizar" se instale al instante.
        runCatching { Updater.download(applicationContext, info) { } }
        if (!WhatsNew.alreadyNotified(applicationContext, info.versionCode)) {
            notify(applicationContext, info)
            WhatsNew.markNotified(applicationContext, info.versionCode)
        }
        Result.success()
    }

    companion object {
        private const val CHANNEL = "actualizaciones"

        /** Programa la revisión periódica (se llama al abrir la app; no se duplica). */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("opsound-actualizaciones", ExistingPeriodicWorkPolicy.KEEP, request)
        }

        private fun notify(context: Context, info: UpdateInfo) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Actualizaciones de Opsound", NotificationManager.IMPORTANCE_DEFAULT)
            )
            val open = PendingIntent.getActivity(
                context, 7,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val firstNote = info.notes.lines().firstOrNull { it.isNotBlank() }?.removePrefix("- ").orEmpty()
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Nueva versión de Opsound 🎉")
                .setContentText("v${info.versionName} lista para instalar. ${firstNote}".trim())
                .setStyle(NotificationCompat.BigTextStyle().bigText("v${info.versionName} lista para instalar.\n${info.notes.take(300)}"))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            runCatching { NotificationManagerCompat.from(context).notify(1001, notification) }
        }
    }
}
