package org.opencleaner.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class Sel {
    var ids by mutableStateOf<Set<String>>(emptySet())
    fun toggle(p: String) { ids = if (p in ids) ids - p else ids + p }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    var hasPermission by mutableStateOf(false)
    var info by mutableStateOf<DeviceInfo?>(null)
    var junk by mutableStateOf<List<FileItem>>(emptyList())
    var large by mutableStateOf<List<FileItem>>(emptyList())
    var wa by mutableStateOf<List<FileItem>>(emptyList())
    var social by mutableStateOf<List<FileItem>>(emptyList())
    var deep by mutableStateOf<List<FileItem>>(emptyList())
    var dups by mutableStateOf<List<DuplicateGroup>>(emptyList())
    var apps by mutableStateOf<List<AppItem>>(emptyList())
    var media by mutableStateOf<List<FileItem>>(emptyList())
    var resumeCount by mutableStateOf(0)
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)

    var autoEnabled by mutableStateOf(Prefs.enabled(app))
    var autoDays by mutableStateOf(Prefs.days(app))
    var autoApks by mutableStateOf(Prefs.cleanApks(app))
    var lastRun by mutableStateOf(Prefs.lastText(app))

    val junkSel = Sel()
    val largeSel = Sel()
    val dupSel = Sel()
    val waSel = Sel()
    val socialSel = Sel()
    val deepSel = Sel()
    val mediaSel = Sel()

    private fun work(block: suspend () -> Unit) {
        viewModelScope.launch {
            busy = true
            try { block() } catch (e: Exception) { message = "Error: ${e.message}" } finally { busy = false }
        }
    }

    fun setAuto(on: Boolean) {
        autoEnabled = on
        Prefs.setEnabled(getApplication<Application>(), on)
        Scheduler.apply(getApplication<Application>())
    }

    fun setDays(d: Int) {
        autoDays = d
        Prefs.setDays(getApplication<Application>(), d)
        Scheduler.apply(getApplication<Application>())
    }

    fun setApks(on: Boolean) {
        autoApks = on
        Prefs.setCleanApks(getApplication<Application>(), on)
    }

    fun runNow() = work {
        val s = withContext(Dispatchers.IO) { AutoClean.run(getApplication<Application>()) }
        lastRun = Prefs.lastText(getApplication<Application>())
        message = if (s.skipped)
            "Se limpió la caché de la app (${Scanner.fmtSize(s.bytes)}). Para limpiar archivos concede el permiso en Limpieza rápida."
        else "Limpieza hecha: ${s.count} elementos · ${Scanner.fmtSize(s.bytes)} liberados"
        refreshInfo()
    }

    fun refreshInfo() { info = Scanner.deviceInfo(getApplication<Application>()) }

    fun scanJunk() = work {
        val r = withContext(Dispatchers.IO) { Scanner.scanJunk() }
        junk = r
        junkSel.ids = r.map { it.path }.toSet()
    }

    fun scanLarge() = work {
        large = withContext(Dispatchers.IO) { Scanner.scanLarge() }
        largeSel.ids = emptySet()
    }

    fun scanWhatsApp() = work {
        wa = withContext(Dispatchers.IO) { Scanner.scanWhatsApp() }
        waSel.ids = emptySet()
    }

    fun scanSocial() = work {
        social = withContext(Dispatchers.IO) { Scanner.scanSocial() }
        socialSel.ids = emptySet()
    }

    fun scanDeep() = work {
        val r = withContext(Dispatchers.IO) { Scanner.scanDeep() }
        deep = r
        // Todo viene marcado, menos la caché de Estados de WhatsApp (por si quieres guardar alguno)
        deepSel.ids = r.filter { it.category != "Estados de WhatsApp (caché)" }.map { it.path }.toSet()
    }

    fun scanMedia() = work {
        media = withContext(Dispatchers.IO) { Scanner.scanMedia() }
        mediaSel.ids = emptySet()
    }

    fun scanDups() = work {
        val r = withContext(Dispatchers.IO) { Scanner.scanDuplicates() }
        dups = r
        dupSel.ids = r.flatMap { it.files.drop(1) }.toSet()
    }

    fun loadApps() = work {
        apps = withContext(Dispatchers.IO) { Scanner.listApps(getApplication<Application>()) }
    }

    fun clearOwnCache() = work {
        val b = withContext(Dispatchers.IO) { Scanner.clearOwnCache(getApplication<Application>()) }
        message = "Caché de Tecno Cleaner limpiada: ${Scanner.fmtSize(b)}"
    }

    fun deleteSelected(sel: Sel) = work { applyDelete(sel.ids) }

    /** Nunca borra todas las copias de un archivo: siempre conserva una. */
    fun deleteDuplicates() = work {
        val paths = dupSel.ids.toMutableSet()
        dups.forEach { g -> if (g.files.all { it in paths }) paths.remove(g.files.first()) }
        applyDelete(paths)
    }

    private suspend fun applyDelete(paths: Set<String>) {
        val r = withContext(Dispatchers.IO) { Scanner.delete(paths) }
        junk = junk.filter { it.path !in r.gone }
        large = large.filter { it.path !in r.gone }
        wa = wa.filter { it.path !in r.gone }
        waSel.ids = waSel.ids - r.gone
        social = social.filter { it.path !in r.gone }
        socialSel.ids = socialSel.ids - r.gone
        media = media.filter { it.path !in r.gone }
        mediaSel.ids = mediaSel.ids - r.gone
        deep = deep.filter { it.path !in r.gone }
        deepSel.ids = deepSel.ids - r.gone
        dups = dups.mapNotNull { g ->
            val left = g.files.filter { it !in r.gone }
            if (left.size > 1) g.copy(files = left) else null
        }
        junkSel.ids = junkSel.ids - r.gone
        largeSel.ids = largeSel.ids - r.gone
        dupSel.ids = dupSel.ids - r.gone
        message = "Eliminados ${r.count} elementos · ${Scanner.fmtSize(r.bytes)} liberados"
        refreshInfo()
    }
}
