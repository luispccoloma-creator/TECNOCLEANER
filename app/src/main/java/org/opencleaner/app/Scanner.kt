package org.opencleaner.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.security.MessageDigest

data class FileItem(val path: String, val size: Long, val category: String)
data class DuplicateGroup(val size: Long, val files: List<String>)
data class AppItem(val name: String, val pkg: String, val apkSize: Long, val system: Boolean = false)
data class DeleteResult(val count: Int, val bytes: Long, val gone: Set<String>)
data class DeviceInfo(
    val storageTotal: Long, val storageFree: Long,
    val ramTotal: Long, val ramFree: Long,
    val batteryPct: Int, val batteryTempC: Float,
    val model: String, val android: String
)

object Scanner {
    private val junkExt = setOf("tmp", "temp", "log", "bak", "old", "chk", "dmp")

    private fun root(): File = Environment.getExternalStorageDirectory()

    private fun skip(dir: File): Boolean {
        val r = root().path
        return dir.path == "$r/Android/data" || dir.path == "$r/Android/obb"
    }

    private fun walk(): Sequence<File> = root().walkTopDown().onEnter { !skip(it) }

    fun fmtSize(b: Long): String {
        if (b < 1024) return "$b B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var v = b.toDouble()
        var i = -1
        while (v >= 1024 && i < units.size - 1) { v /= 1024; i++ }
        return "%.1f %s".format(v, units[i])
    }

    fun frac(a: Long, b: Long): Float = if (b > 0) (a.toDouble() / b).toFloat() else 0f

    fun scanJunk(): List<FileItem> {
        val out = mutableListOf<FileItem>()
        val rootDir = root()
        for (f in walk()) {
            if (f.isFile) {
                val cat = when {
                    f.extension.lowercase() in junkExt -> "Temporal"
                    f.extension.equals("apk", ignoreCase = true) -> "APK"
                    f.path.contains("/.thumbnails/") -> "Miniatura"
                    else -> null
                }
                if (cat != null) out += FileItem(f.path, f.length(), cat)
            } else if (f.isDirectory && f != rootDir) {
                val children = f.list()
                if (children != null && children.isEmpty()) out += FileItem(f.path, 0L, "Carpeta vacía")
            }
        }
        return out.sortedByDescending { it.size }
    }

    fun scanLarge(minBytes: Long = 50L * 1024 * 1024, limit: Int = 100): List<FileItem> =
        walk().filter { it.isFile && it.length() >= minBytes }
            .map { FileItem(it.path, it.length(), "Grande") }
            .sortedByDescending { it.size }
            .take(limit)
            .toList()

    fun scanDuplicates(minBytes: Long = 100L * 1024): List<DuplicateGroup> {
        val bySize = walk().filter { it.isFile && it.length() >= minBytes }
            .groupBy { it.length() }
            .filter { it.value.size > 1 }
        val result = mutableListOf<DuplicateGroup>()
        for ((size, files) in bySize) {
            val byHash = files.groupBy { hash(it) }.filter { it.key != null && it.value.size > 1 }
            for ((_, same) in byHash) result += DuplicateGroup(size, same.map { it.path })
        }
        return result.sortedByDescending { it.size * (it.files.size - 1) }
    }

    private fun hash(f: File): String? = try {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = s.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (e: Exception) {
        null
    }

    /** Fotos, videos y GIF recibidos en WhatsApp y WhatsApp Business (no incluye "Sent"). */
    fun scanWhatsApp(): List<FileItem> {
        val ext = setOf("jpg", "jpeg", "png", "webp", "gif", "mp4", "3gp", "mkv", "mov")
        val out = mutableListOf<FileItem>()
        for ((app, pkg) in listOf("WhatsApp" to "com.whatsapp", "WhatsApp Business" to "com.whatsapp.w4b")) {
            // Ruta actual y ruta antigua
            for (base in listOf("Android/media/$pkg/$app/Media", "$app/Media")) {
                for ((folder, kind) in listOf("Images" to "Fotos", "Video" to "Videos", "Animated Gifs" to "GIF")) {
                    File(root(), "$base/$app $folder").walkTopDown()
                        .onEnter { it.name != "Sent" }
                        .filter { it.isFile && it.extension.lowercase() in ext }
                        .forEach { out += FileItem(it.path, it.length(), "$app: $kind") }
                }
            }
        }
        return out.sortedByDescending { it.size }
    }

    /** Limpieza profunda: temporales, descargas incompletas, papelera, miniaturas, caché de apps y más. */
    fun scanDeep(): List<FileItem> {
        val out = mutableListOf<FileItem>()
        val rootDir = root()
        val mediaDir = rootDir.path.lowercase() + "/android/media/"
        val partialExt = setOf("crdownload", "part", "partial", "download")
        for (f in walk()) {
            if (f.isFile) {
                val ext = f.extension.lowercase()
                val name = f.name.lowercase()
                val lp = f.path.lowercase()
                val cat = when {
                    lp.contains("/.statuses/") -> "Estados de WhatsApp (caché)"
                    name.startsWith(".trashed-") || lp.contains("/.trash/") ||
                        lp.contains("/.trashbin/") -> "Papelera"
                    ext in partialExt -> "Descargas incompletas"
                    lp.contains("/.cache/") || (lp.startsWith(mediaDir) && lp.contains("/cache/")) -> "Caché de apps"
                    lp.contains("/.thumbnails/") -> "Miniatura"
                    ext in junkExt || name.endsWith("~") -> "Temporal"
                    ext == "apk" -> "APK"
                    else -> null
                }
                if (cat != null) out += FileItem(f.path, f.length(), cat)
            } else if (f.isDirectory && f != rootDir) {
                val children = f.list()
                if (children != null && children.isEmpty()) out += FileItem(f.path, 0L, "Carpeta vacía")
            }
        }
        return out.sortedByDescending { it.size }
    }

    /** Fotos y videos de TikTok, Instagram, Facebook y de la carpeta Descargas. */
    fun scanSocial(): List<FileItem> {
        val videoExt = setOf("mp4", "3gp", "mkv", "mov", "webm", "avi")
        val ext = videoExt + setOf("jpg", "jpeg", "png", "webp", "gif")
        val sources = listOf(
            "TikTok" to listOf("Movies/TikTok", "DCIM/TikTok", "Pictures/TikTok", "Download/TikTok"),
            "Instagram" to listOf("Pictures/Instagram", "Movies/Instagram", "DCIM/Instagram", "Download/Instagram"),
            "Facebook" to listOf("Pictures/Facebook", "Movies/Facebook", "DCIM/Facebook", "Download/Facebook"),
            "Descargas" to listOf("Download")
        )
        val found = LinkedHashMap<String, FileItem>()
        for ((name, dirs) in sources) {
            for (d in dirs) {
                val dir = File(root(), d)
                if (!dir.isDirectory) continue
                dir.walkTopDown()
                    .filter { it.isFile && it.extension.lowercase() in ext }
                    .forEach { f ->
                        val kind = if (f.extension.lowercase() in videoExt) "Videos" else "Fotos"
                        found.putIfAbsent(f.path, FileItem(f.path, f.length(), "$name: $kind"))
                    }
            }
        }
        return found.values.sortedByDescending { it.size }
    }

    /** Todas las fotos, videos y audios del almacenamiento (sin carpetas ocultas). */
    fun scanMedia(): List<FileItem> {
        val kinds = mapOf(
            "Fotos" to setOf("jpg", "jpeg", "png", "webp", "gif", "heic"),
            "Videos" to setOf("mp4", "3gp", "mkv", "mov", "webm", "avi"),
            "Música y audios" to setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac", "amr")
        )
        val rootDir = root()
        return walk().onEnterVisible(rootDir)
            .mapNotNull { f ->
                val ext = f.extension.lowercase()
                kinds.entries.firstOrNull { ext in it.value }?.let { FileItem(f.path, f.length(), it.key) }
            }
            .sortedWith(compareBy<FileItem> { kinds.keys.indexOf(it.category) }.thenByDescending { it.size })
            .toList()
    }

    private fun Sequence<File>.onEnterVisible(rootDir: File): Sequence<File> =
        filter { it.isFile && !it.path.removePrefix(rootDir.path).contains("/.") }

    fun delete(paths: Collection<String>): DeleteResult {
        val rootPath = root().path + "/"
        val gone = mutableSetOf<String>()
        var bytes = 0L
        for (p in paths) {
            if (!p.startsWith(rootPath)) continue
            val f = File(p)
            val size = if (f.isFile) f.length() else 0L
            if (f.delete()) { gone += p; bytes += size }
        }
        return DeleteResult(gone.size, bytes, gone)
    }

    fun clearOwnCache(ctx: Context): Long {
        var bytes = 0L
        listOfNotNull(ctx.cacheDir, ctx.externalCacheDir).forEach { d ->
            d.walkBottomUp().forEach { f ->
                if (f != d) {
                    if (f.isFile) bytes += f.length()
                    f.delete()
                }
            }
        }
        return bytes
    }

    fun listApps(ctx: Context): List<AppItem> {
        val pm = ctx.packageManager
        return pm.getInstalledApplications(0)
            .map { AppItem(pm.getApplicationLabel(it).toString(), it.packageName, File(it.sourceDir).length(), (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0) }
            // Primero las que instalaste tú y después las del sistema
            .sortedWith(compareBy<AppItem> { it.system }.thenByDescending { it.apkSize })
    }

    fun deviceInfo(ctx: Context): DeviceInfo {
        val st = StatFs(Environment.getDataDirectory().path)
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val b = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val temp = (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        return DeviceInfo(
            st.totalBytes, st.availableBytes, mi.totalMem, mi.availMem,
            if (level >= 0 && scale > 0) level * 100 / scale else 0, temp,
            "${Build.MANUFACTURER} ${Build.MODEL}", Build.VERSION.RELEASE
        )
    }
}
