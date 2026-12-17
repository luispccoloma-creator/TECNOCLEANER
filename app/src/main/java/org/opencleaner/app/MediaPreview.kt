package org.opencleaner.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val videoExts = setOf("mp4", "3gp", "mkv", "mov", "webm", "avi")
private val imageExts = setOf("jpg", "jpeg", "png", "webp", "gif")

private fun extOf(path: String) = path.substringAfterLast('.', "").lowercase()

fun isVideo(path: String) = extOf(path) in videoExts
fun isImage(path: String) = extOf(path) in imageExts

private val thumbCache = LruCache<String, Bitmap>(120)

/** Lee una imagen reducida para no gastar memoria. */
private fun loadBitmap(path: String, maxSide: Int): Bitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    val big = maxOf(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (big / (sample * 2) >= maxSide) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
} catch (e: Throwable) {
    null
}

/** Toma un cuadro del video para usarlo como miniatura. */
private fun videoFrame(path: String): Bitmap? = try {
    val r = MediaMetadataRetriever()
    try {
        r.setDataSource(path)
        val frame = r.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: r.getFrameAtTime(0)
        frame?.let {
            val w = 200
            val h = maxOf(1, it.height * w / maxOf(1, it.width))
            Bitmap.createScaledBitmap(it, w, h, true)
        }
    } finally {
        r.release()
    }
} catch (e: Throwable) {
    null
}

@Composable
fun Thumb(path: String, modifier: Modifier = Modifier) {
    val bmp by produceState<Bitmap?>(thumbCache.get(path), path) {
        if (value == null) {
            val b = withContext(Dispatchers.IO) {
                if (isVideo(path)) videoFrame(path) else loadBitmap(path, 160)
            }
            if (b != null) thumbCache.put(path, b)
            value = b
        }
    }
    Box(
        modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFFEBEDF0)),
        contentAlignment = Alignment.Center
    ) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(if (isVideo(path)) "🎬" else "🖼️")
        if (isVideo(path)) {
            Text(
                "▶", color = Color.White,
                modifier = Modifier.background(Color(0x99000000), CircleShape).padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
    }
}

/** Pantalla completa para ver una foto o reproducir un video sin salir de Tecno Cleaner. */
@Composable
fun MediaViewer(path: String, marked: Boolean, onToggle: () -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (isVideo(path)) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            val mc = MediaController(ctx)
                            mc.setAnchorView(this)
                            setMediaController(mc)
                            setVideoPath(path)
                            setOnPreparedListener { start() }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                val loaded by produceState<Pair<Boolean, Bitmap?>>(false to null, path) {
                    value = true to withContext(Dispatchers.IO) { loadBitmap(path, 2048) }
                }
                val b = loaded.second
                if (b != null) {
                    Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                } else {
                    Text(
                        if (loaded.first) "No se pudo mostrar este archivo" else "Cargando…",
                        color = Color.White, modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding()) {
                Text("✕ Cerrar", color = Color.White)
            }
            Button(onClick = onToggle, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) {
                Text(if (marked) "Quitar marca" else "Marcar para borrar")
            }
        }
    }
}
