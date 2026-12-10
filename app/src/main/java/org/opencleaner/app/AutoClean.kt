package org.opencleaner.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun enabled(c: Context) = sp(c).getBoolean("auto", false)
    fun setEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("auto", v).apply()
    fun days(c: Context) = sp(c).getInt("days", 7)
    fun setDays(c: Context, v: Int) = sp(c).edit().putInt("days", v).apply()
    fun cleanApks(c: Context) = sp(c).getBoolean("apks", false)
    fun setCleanApks(c: Context, v: Boolean) = sp(c).edit().putBoolean("apks", v).apply()

    fun saveLast(c: Context, time: Long, count: Int, bytes: Long) =
        sp(c).edit().putLong("lt", time).putInt("lc", count).putLong("lb", bytes).apply()

    fun lastText(c: Context): String {
        val t = sp(c).getLong("lt", 0L)
        if (t == 0L) return "Aún no se ha ejecutado."
        val d = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(t))
        return "Última limpieza: $d · ${sp(c).getInt("lc", 0)} elementos · ${Scanner.fmtSize(sp(c).getLong("lb", 0L))}"
    }
}

data class CleanSummary(val count: Int, val bytes: Long, val skipped: Boolean)

object AutoClean {
    private val keepExt = setOf("bak", "old") // posibles copias de seguridad: nunca en modo automático

    fun run(ctx: Context): CleanSummary {
        var bytes = Scanner.clearOwnCache(ctx)
        var count = 0
        val allowed = hasAllFiles(ctx)
        if (allowed) {
            val cats = mutableSetOf("Temporal", "Miniatura", "Carpeta vacía")
            if (Prefs.cleanApks(ctx)) cats += "APK"
            val rootDir = Environment.getExternalStorageDirectory()
            val paths = Scanner.scanJunk().filter { it.category in cats }.filter {
                val f = File(it.path)
                when (it.category) {
                    "Temporal" -> f.extension.lowercase() !in keepExt
                    "Carpeta vacía" -> f.parentFile != rootDir // no borrar DCIM, Download, etc.
                    else -> true
                }
            }.map { it.path }
            val r = Scanner.delete(paths)
            count = r.count
            bytes += r.bytes
        }
        Prefs.saveLast(ctx, System.currentTimeMillis(), count, bytes)
        return CleanSummary(count, bytes, !allowed)
    }
}

class CleanWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val s = AutoClean.run(applicationContext)
        notifyDone(applicationContext, s)
        Result.success()
    }
}

private fun notifyDone(ctx: Context, s: CleanSummary) {
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return
    val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    nm.createNotificationChannel(
        NotificationChannel("auto_clean", "Limpieza automática", NotificationManager.IMPORTANCE_LOW)
    )
    val text = if (s.skipped) "Falta el permiso de acceso a archivos"
    else "${s.count} elementos · ${Scanner.fmtSize(s.bytes)} liberados"
    val n = Notification.Builder(ctx, "auto_clean")
        .setSmallIcon(android.R.drawable.ic_menu_delete)
        .setContentTitle("Tecno Cleaner")
        .setContentText(text)
        .setAutoCancel(true)
        .build()
    nm.notify(1, n)
}

object Scheduler {
    fun apply(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        if (Prefs.enabled(ctx)) {
            val req = PeriodicWorkRequestBuilder<CleanWorker>(Prefs.days(ctx).toLong(), TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build()
            wm.enqueueUniquePeriodicWork("auto_clean", ExistingPeriodicWorkPolicy.UPDATE, req)
        } else {
            wm.cancelUniqueWork("auto_clean")
        }
    }
}
