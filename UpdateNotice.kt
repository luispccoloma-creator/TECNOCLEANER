package org.opencleaner.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.util.concurrent.TimeUnit

private const val RELEASE_URL = "https://api.github.com/repos/luispccoloma-creator/TECNOCLEANER/releases/latest"

class UpdateWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject(URL(RELEASE_URL).readText())
            val remote = json.getString("tag_name").removePrefix("v").toLong()
            @Suppress("DEPRECATION")
            val local = applicationContext.packageManager
                .getPackageInfo(applicationContext.packageName, 0).versionCode.toLong()
            if (remote > local) notifyUpdate(applicationContext, remote)
            Result.success()
        } catch (e: Exception) {
            Result.success() // sin Internet o GitHub no responde: se intenta en la próxima revisión
        }
    }
}

private fun notifyUpdate(ctx: Context, version: Long) {
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return
    val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    nm.createNotificationChannel(
        NotificationChannel("updates", "Actualizaciones", NotificationManager.IMPORTANCE_DEFAULT)
    )
    val open = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )
    val n = Notification.Builder(ctx, "updates")
        .setSmallIcon(android.R.drawable.stat_sys_download_done)
        .setContentTitle("Hay una actualización (v$version)")
        .setContentText("Toca para abrir la app y pulsa ACTUALIZAR")
        .setContentIntent(open)
        .setAutoCancel(true)
        .build()
    nm.notify(2, n)
}

object UpdateNotice {
    fun start(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        // una revisión al abrir la app
        wm.enqueueUniqueWork(
            "update_now", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<UpdateWorker>().setConstraints(net).build()
        )
        // y otra una vez al día, aunque la app esté cerrada
        wm.enqueueUniquePeriodicWork(
            "update_daily", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS).setConstraints(net).build()
        )
    }
}
