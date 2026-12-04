package org.opencleaner.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File

fun hasAllFiles(ctx: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
    else listOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        .all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }

private fun requestAllFiles(a: Activity) {
    if (Build.VERSION.SDK_INT >= 30) {
        a.startActivity(
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${a.packageName}"))
        )
    } else {
        ActivityCompat.requestPermissions(
            a,
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
            1
        )
    }
}

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private fun askNotif() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                App(vm, onRequestPermission = { requestAllFiles(this) }, onRequestNotif = { askNotif() })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.hasPermission = hasAllFiles(this)
        vm.refreshInfo()
    }
}

@Composable
fun App(vm: MainViewModel, onRequestPermission: () -> Unit, onRequestNotif: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Inicio" to "🏠", "Basura" to "🧹", "Grandes" to "📦", "Duplicados" to "👯", "Apps" to "📱")

    Scaffold(bottomBar = {
        NavigationBar {
            tabs.forEachIndexed { i, (label, icon) ->
                NavigationBarItem(
                    selected = tab == i,
                    onClick = { tab = i },
                    icon = { Text(icon) },
                    label = { Text(label, maxLines = 1) }
                )
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when {
                tab in 1..3 && !vm.hasPermission -> PermissionCard(onRequestPermission)
                tab == 0 -> HomeScreen(vm, onRequestNotif)
                tab == 1 -> FileListScreen(
                    vm, "Archivos basura",
                    "Temporales, APK sueltos, miniaturas y carpetas vacías.",
                    vm.junk, vm.junkSel, vm::scanJunk
                ) { vm.deleteSelected(vm.junkSel) }
                tab == 2 -> FileListScreen(
                    vm, "Archivos grandes",
                    "Los 100 archivos de más de 50 MB. Tú decides cuáles borrar.",
                    vm.large, vm.largeSel, vm::scanLarge
                ) { vm.deleteSelected(vm.largeSel) }
                tab == 3 -> DuplicatesScreen(vm)
                else -> AppsScreen(vm)
            }
        }
    }

    vm.message?.let { m ->
        AlertDialog(
            onDismissRequest = { vm.message = null },
            confirmButton = { TextButton(onClick = { vm.message = null }) { Text("OK") } },
            text = { Text(m) }
        )
    }
}

@Composable
fun PermissionCard(onRequest: () -> Unit) {
    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Se necesita acceso a los archivos", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Para buscar y borrar archivos, OpenCleaner necesita el permiso de acceso a todos los " +
                "archivos. Todo ocurre en tu teléfono: la app no tiene permiso de Internet."
        )
        Button(onClick = onRequest) { Text("Conceder permiso") }
    }
}

@Composable
fun StatCard(title: String, detail: String, fraction: Float) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail)
            LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun HomeScreen(vm: MainViewModel, onRequestNotif: () -> Unit) {
    val ctx = LocalContext.current
    val i = vm.info
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("OpenCleaner", style = MaterialTheme.typography.headlineMedium)
        Text("Código abierto · sin anuncios · sin Internet", style = MaterialTheme.typography.bodyMedium)
        if (i != null) {
            val used = i.storageTotal - i.storageFree
            StatCard("Almacenamiento", "${Scanner.fmtSize(used)} usados de ${Scanner.fmtSize(i.storageTotal)}", Scanner.frac(used, i.storageTotal))
            val ramUsed = i.ramTotal - i.ramFree
            StatCard("Memoria RAM", "${Scanner.fmtSize(ramUsed)} en uso de ${Scanner.fmtSize(i.ramTotal)}", Scanner.frac(ramUsed, i.ramTotal))
            StatCard("Batería", "${i.batteryPct}% · ${"%.1f".format(i.batteryTempC)} °C", i.batteryPct / 100f)
            Text("${i.model} · Android ${i.android}", style = MaterialTheme.typography.bodySmall)
        }
        AutoCleanCard(vm, onRequestNotif)
        Button(onClick = { vm.clearOwnCache() }, enabled = !vm.busy) { Text("Limpiar caché de OpenCleaner") }
        OutlinedButton(onClick = {
            try { ctx.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) } catch (e: Exception) { }
        }) { Text("Ajustes de almacenamiento del sistema") }
        Text(
            "Nota: Android no permite a una app borrar la caché de otras apps. Usa la pestaña Apps → Info → Almacenamiento para hacerlo.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
fun Header(
    title: String, hint: String, busy: Boolean, onScan: () -> Unit,
    count: Int, bytes: Long, onDelete: () -> Unit
) {
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Text(hint, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onScan, enabled = !busy) { Text("Escanear") }
            Button(
                onClick = { confirm = true },
                enabled = !busy && count > 0,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) { Text("Eliminar ($count · ${Scanner.fmtSize(bytes)})") }
            if (busy) CircularProgressIndicator(Modifier.size(24.dp))
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("¿Eliminar $count elementos?") },
            text = { Text("Se borrarán de forma permanente (${Scanner.fmtSize(bytes)}). No se puede deshacer.") },
            confirmButton = { TextButton(onClick = { confirm = false; onDelete() }) { Text("Eliminar") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
fun FileRow(path: String, size: Long, checked: Boolean, tag: String? = null, onToggle: () -> Unit) {
    val f = File(path)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f)) {
            Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                (if (tag != null) "$tag · " else "") + (f.parent ?: ""),
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(Scanner.fmtSize(size))
    }
}

@Composable
fun FileListScreen(
    vm: MainViewModel, title: String, hint: String,
    list: List<FileItem>, sel: Sel, onScan: () -> Unit, onDelete: () -> Unit
) {
    val chosen = list.filter { it.path in sel.ids }
    Column(Modifier.fillMaxSize()) {
        Header(title, hint, vm.busy, onScan, chosen.size, chosen.sumOf { it.size }, onDelete)
        if (list.isEmpty() && !vm.busy) Text("Sin resultados. Pulsa Escanear.", Modifier.padding(16.dp))
        LazyColumn {
            items(list, key = { it.path }) { f ->
                FileRow(f.path, f.size, f.path in sel.ids, f.category) { sel.toggle(f.path) }
            }
        }
    }
}

@Composable
fun DuplicatesScreen(vm: MainViewModel) {
    val count = vm.dups.sumOf { g -> g.files.count { it in vm.dupSel.ids } }
    val bytes = vm.dups.sumOf { g -> g.size * g.files.count { it in vm.dupSel.ids } }
    Column(Modifier.fillMaxSize()) {
        Header(
            "Duplicados", "Mismo contenido (SHA-256). Siempre se conserva una copia de cada grupo.",
            vm.busy, vm::scanDups, count, bytes
        ) { vm.deleteDuplicates() }
        if (vm.dups.isEmpty() && !vm.busy) Text("Sin resultados. Pulsa Escanear.", Modifier.padding(16.dp))
        LazyColumn {
            vm.dups.forEach { g ->
                item(key = "h" + g.files.first()) {
                    Text(
                        "${g.files.size} copias · ${Scanner.fmtSize(g.size)} c/u",
                        Modifier.padding(start = 16.dp, top = 12.dp),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                items(g.files, key = { it }) { p ->
                    FileRow(p, g.size, p in vm.dupSel.ids) { vm.dupSel.toggle(p) }
                }
            }
        }
    }
}

@Composable
fun AppsScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { if (vm.apps.isEmpty()) vm.loadApps() }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp)) {
            Text("Aplicaciones", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Ordenadas por tamaño del APK. En ℹ️ → Almacenamiento puedes borrar la caché de cada app.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        LazyColumn {
            items(vm.apps, key = { it.pkg }) { a ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(a.pkg, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(Scanner.fmtSize(a.apkSize))
                    TextButton(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.pkg}")))
                    }) { Text("ℹ️") }
                    TextButton(onClick = {
                        ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.pkg}")))
                    }) { Text("🗑") }
                }
            }
        }
    }
}

@Composable
fun AutoCleanCard(vm: MainViewModel, onRequestNotif: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Limpieza automática", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(checked = vm.autoEnabled, onCheckedChange = { vm.setAuto(it); if (it) onRequestNotif() })
            }
            Text(
                "Borra solo temporales seguros (.tmp, .log…), miniaturas, carpetas vacías y la caché de la app. " +
                    "Nunca toca fotos, documentos, archivos grandes ni duplicados.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = vm.autoDays == 1, onClick = { vm.setDays(1) }, label = { Text("Diaria") })
                FilterChip(selected = vm.autoDays == 7, onClick = { vm.setDays(7) }, label = { Text("Semanal") })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = vm.autoApks, onCheckedChange = { vm.setApks(it) })
                Text("Incluir APK sueltos")
            }
            if (!vm.hasPermission) {
                Text(
                    "⚠️ Falta el permiso de acceso a archivos (se concede desde la pestaña Basura).",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text(vm.lastRun, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { vm.runNow() }, enabled = !vm.busy) { Text("Ejecutar ahora") }
        }
    }
}
