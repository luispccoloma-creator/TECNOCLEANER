package org.opencleaner.app

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.URL

private const val LATEST = "https://api.github.com/repos/luispccoloma-creator/TECNOCLEANER/releases/latest"

@Composable
fun UpdateButton() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    androidx.compose.material3.Button(
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = androidx.compose.ui.graphics.Color(0xFFFFC93C),
            contentColor = androidx.compose.ui.graphics.Color.Black
        ), enabled = !busy, onClick = {
        scope.launch {
            busy = true
            try { update(ctx) } catch (e: Exception) { toast(ctx, "No se pudo actualizar: ${e.message}") }
            busy = false
        }
    }) { Text(if (busy) "Descargando…" else "ACTUALIZAR") }
}

/** Al abrir la app, avisa si hay una versión nueva. Sin Internet no muestra nada. */
@Composable
fun UpdateOnStart() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var newVersion by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(Unit) {
        newVersion = runCatching {
            val json = withContext(Dispatchers.IO) { JSONObject(URL(LATEST).readText()) }
            val remote = json.getString("tag_name").removePrefix("v").toLong()
            @Suppress("DEPRECATION")
            val local = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionCode.toLong()
            remote.takeIf { it > local }
        }.getOrNull()
    }

    newVersion?.let { v ->
        AlertDialog(
            onDismissRequest = { newVersion = null },
            title = { Text("Hay una actualización") },
            text = { Text("Salió la versión v$v de Tecno Cleaner. ¿Quieres instalarla ahora?") },
            confirmButton = {
                TextButton(onClick = {
                    newVersion = null
                    toast(ctx, "Descargando actualización…")
                    scope.launch {
                        try { update(ctx) } catch (e: Exception) { toast(ctx, "No se pudo actualizar: ${e.message}") }
                    }
                }) { Text("Actualizar") }
            },
            dismissButton = { TextButton(onClick = { newVersion = null }) { Text("Después") } }
        )
    }
}

private fun toast(ctx: Context, m: String) = Toast.makeText(ctx, m, Toast.LENGTH_LONG).show()

private suspend fun update(ctx: Context) {
    val json = withContext(Dispatchers.IO) { JSONObject(URL(LATEST).readText()) }
    val remote = json.getString("tag_name").removePrefix("v").toLong()
    @Suppress("DEPRECATION")
    val local = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionCode.toLong()
    if (remote <= local) return toast(ctx, "Ya tienes la última versión")
    val url = json.getJSONArray("assets").getJSONObject(0).getString("browser_download_url")
    val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    val id = dm.enqueue(
        DownloadManager.Request(Uri.parse(url))
            .setTitle("Tecno Cleaner v$remote")
            .setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_DOWNLOADS, "update-$remote-${System.currentTimeMillis()}.apk")
    )
    while (true) {
        delay(1000)
        val status = dm.query(DownloadManager.Query().setFilterById(id)).use {
            if (it.moveToFirst()) it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else DownloadManager.STATUS_FAILED
        }
        if (status == DownloadManager.STATUS_FAILED) error("falló la descarga")
        if (status == DownloadManager.STATUS_SUCCESSFUL) break
    }
    ctx.startActivity(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(dm.getUriForDownloadedFile(id), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}
