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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Blue = Color(0xFF1565C0)
private val Green = Color(0xFF2E7D32)

@Composable
private fun barColor(): Color = if (isSystemInDarkTheme()) Color(0xFF1E1E1E) else Color.White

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
            // Sigue el modo claro u oscuro del celular
            val dark = isSystemInDarkTheme()
            val colors = if (dark) darkColorScheme(
                primary = Color(0xFF8AB4F8), background = Color(0xFF121212), surface = Color(0xFF121212)
            ) else lightColorScheme(
                primary = Color(0xFF2F73F0), background = Color(0xFFF7F9FC), surface = Color(0xFFF7F9FC)
            )
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = !dark
                bars.isAppearanceLightNavigationBars = !dark
            }
            MaterialTheme(colorScheme = colors) {
                App(vm, onRequestPermission = { requestAllFiles(this) }, onRequestNotif = { askNotif() })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.hasPermission = hasAllFiles(this)
        vm.refreshInfo()
        vm.resumeCount++
    }
}

@Composable
fun App(vm: MainViewModel, onRequestPermission: () -> Unit, onRequestNotif: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val titles = listOf("Tecno Cleaner", "Limpieza rápida", "Archivos grandes", "Duplicados", "Aplicaciones", "Programación", "WhatsApp", "Redes y descargas", "Limpieza profunda", "Modo suspensión", "Multimedia")
    BackHandler(enabled = tab != 0) { tab = 0 }
    UpdateOnStart()

    Scaffold(topBar = {
        Surface(color = barColor()) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (tab != 0) TextButton(onClick = { tab = 0 }) {
                    Text("←", style = MaterialTheme.typography.titleLarge)
                } else {
                    Spacer(Modifier.width(12.dp))
                    Image(painterResource(R.drawable.ic_tecno), null, Modifier.size(40.dp).clip(CircleShape))
                    Spacer(Modifier.width(8.dp))
                }
                Text(titles[tab], Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (tab == 0) UpdateButton()
                Spacer(Modifier.width(8.dp))
            }
        }
    }, bottomBar = {
        val ctx = LocalContext.current
        NavigationBar(containerColor = barColor()) {
            listOf(Triple("🏠", "Inicio", 0), Triple("💬", "WhatsApp", 6), Triple("🗄️", "Espacio", -1), Triple("📱", "Apps", 4))
                .forEach { (icon, label, dest) ->
                    NavigationBarItem(
                        selected = tab == dest,
                        onClick = {
                            if (dest >= 0) tab = dest
                            else ctx.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
                            if (dest == 6 && vm.hasPermission && !vm.busy) vm.scanWhatsApp()
                        },
                        icon = { Text(icon) }, label = { Text(label, maxLines = 1) }
                    )
                }
        }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when {
                (tab in 1..3 || tab in 6..8 || tab == 10) && !vm.hasPermission -> PermissionCard(onRequestPermission)
                tab == 0 -> HomeScreen(vm) { tab = it }
                tab == 1 -> FileListScreen(
                    vm, "Temporales, APK sueltos, miniaturas y carpetas vacías.",
                    vm.junk, vm.junkSel, vm::scanJunk
                ) { vm.deleteSelected(vm.junkSel) }
                tab == 2 -> FileListScreen(
                    vm, "Los 100 archivos de más de 50 MB. Tú decides cuáles borrar.",
                    vm.large, vm.largeSel, vm::scanLarge
                ) { vm.deleteSelected(vm.largeSel) }
                tab == 3 -> DuplicatesScreen(vm)
                tab == 4 -> AppsScreen(vm)
                tab == 6 -> FileListScreen(
                    vm, "Fotos, videos y GIF recibidos. Nada viene marcado: elige qué borrar.",
                    vm.wa, vm.waSel, vm::scanWhatsApp
                ) { vm.deleteSelected(vm.waSel) }
                tab == 7 -> FileListScreen(
                    vm, "Fotos y videos de TikTok, Instagram, Facebook y Descargas. Toca la miniatura para verlos. Nada viene marcado.",
                    vm.social, vm.socialSel, vm::scanSocial
                ) { vm.deleteSelected(vm.socialSel) }
                tab == 8 -> FileListScreen(
                    vm, "Temporales, descargas incompletas, papelera, miniaturas, caché de apps, APK sueltos y carpetas vacías. Revisa y limpia.",
                    vm.deep, vm.deepSel, vm::scanDeep
                ) { vm.deleteSelected(vm.deepSel) }
                tab == 9 -> SuspendScreen(vm)
                tab == 10 -> FileListScreen(
                    vm, "Todas tus fotos, videos y audios. Toca la miniatura para verlos. Nada viene marcado.",
                    vm.media, vm.mediaSel, vm::scanMedia
                ) { vm.deleteSelected(vm.mediaSel) }
                else -> Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                    AutoCleanCard(vm, onRequestNotif)
                }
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
            "Para buscar y borrar archivos, Tecno Cleaner necesita el permiso de acceso a todos los " +
                "archivos. Todo ocurre en tu teléfono: Internet solo se usa para buscar actualizaciones."
        )
        Button(onClick = onRequest) { Text("Conceder permiso") }
    }
}

@Composable
fun Tile(icon: String, title: String, modifier: Modifier, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = modifier, colors = CardDefaults.cardColors(containerColor = barColor())) {
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(36.dp).background(if (isSystemInDarkTheme()) Color(0xFF33363B) else Color(0xFFEBEDF0), CircleShape), contentAlignment = Alignment.Center) { Text(icon) }
            Text(title, maxLines = 1, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun SummaryRow(dot: Color, label: String, bytes: Long) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(dot, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(label, Modifier.weight(1f))
        Text(Scanner.fmtSize(bytes))
    }
}

@Composable
fun HomeScreen(vm: MainViewModel, open: (Int) -> Unit) {
    LaunchedEffect(vm.hasPermission) { if (vm.hasPermission && vm.junk.isEmpty() && !vm.busy) vm.scanJunk() }
    val junk = vm.junk.sumOf { it.size }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        vm.info?.let { i ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = barColor())) {
                Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Espacio libre")
                    Text(Scanner.fmtSize(i.storageFree), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("Libere hasta ${Scanner.fmtSize(junk)}")
                    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(10.dp)
                        .background(Brush.horizontalGradient(listOf(Color(0xFFF9DC4B), Color(0xFFFF7A00))), CircleShape))
                    SummaryRow(Color(0xFF2F73F0), "Archivos innecesarios", junk)
                    SummaryRow(Color(0xFFF9C82B), "WhatsApp", vm.wa.sumOf { it.size })
                    SummaryRow(Color(0xFFE91E63), "Redes y descargas", vm.social.sumOf { it.size })
                    SummaryRow(Color(0xFF2E7D32), "Archivos para revisar", vm.large.sumOf { it.size })
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = { open(1); if (vm.hasPermission && !vm.busy) vm.scanJunk() },
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) { Text("LIMPIEZA RÁPIDA", fontWeight = FontWeight.Bold) }
                }
            }
        }
        listOf(
            listOf(Triple("📦", "Grandes", 2), Triple("👯", "Duplicados", 3), Triple("⏰", "Programar", 5), Triple("📱", "Apps", 4)),
            listOf(Triple("📥", "Redes", 7), Triple("🧹", "Profunda", 8), Triple("🌙", "Suspensión", 9), Triple("🎬", "Multimedia", 10))
        ).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (icon, title, dest) ->
                    Tile(icon, title, Modifier.weight(1f)) {
                        open(dest)
                        if (dest == 7 && vm.hasPermission && !vm.busy) vm.scanSocial()
                        if (dest == 8 && vm.hasPermission && !vm.busy) vm.scanDeep()
                        if (dest == 10 && vm.hasPermission && !vm.busy) vm.scanMedia()
                    }
                }
            }
        }
    }
}

@Composable
fun Header(hint: String, busy: Boolean, onScan: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(hint, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onScan, enabled = !busy) { Text("Analizar") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
fun CleanBar(busy: Boolean, count: Int, bytes: Long, onDelete: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Button(
        onClick = { confirm = true },
        enabled = !busy && count > 0,
        modifier = Modifier.fillMaxWidth().padding(12.dp).height(52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.White)
    ) { Text("Limpiar $count (${Scanner.fmtSize(bytes)})") }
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
    var viewing by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        if (isVideo(path) || isImage(path)) {
            Thumb(path, Modifier.size(52.dp).clickable { viewing = true })
            Spacer(Modifier.width(8.dp))
        }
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
    if (viewing) MediaViewer(path, checked, onToggle) { viewing = false }
}

@Composable
fun FileListScreen(
    vm: MainViewModel, hint: String,
    list: List<FileItem>, sel: Sel, onScan: () -> Unit, onDelete: () -> Unit
) {
    val chosen = list.filter { it.path in sel.ids }
    Column(Modifier.fillMaxSize()) {
        Header(hint, vm.busy, onScan)
        if (list.isEmpty() && !vm.busy) Text("Sin resultados. Pulsa Analizar.", Modifier.padding(16.dp))
        LazyColumn(Modifier.weight(1f)) {
            list.groupBy { it.category }.forEach { (category, files) ->
                item(key = "cat:$category") {
                    val ids = files.map { it.path }.toSet()
                    val all = sel.ids.containsAll(ids)
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(all, { sel.ids = if (all) sel.ids - ids else sel.ids + ids })
                            Text("${category ?: "Archivos"} (${files.size})", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            Text(Scanner.fmtSize(files.sumOf { it.size }))
                        }
                    }
                }
                items(files, key = { it.path }) { f ->
                    FileRow(f.path, f.size, f.path in sel.ids) { sel.toggle(f.path) }
                }
            }
        }
        CleanBar(vm.busy, chosen.size, chosen.sumOf { it.size }, onDelete)
    }
}

@Composable
fun DuplicatesScreen(vm: MainViewModel) {
    val count = vm.dups.sumOf { g -> g.files.count { it in vm.dupSel.ids } }
    val bytes = vm.dups.sumOf { g -> g.size * g.files.count { it in vm.dupSel.ids } }
    Column(Modifier.fillMaxSize()) {
        Header("Mismo contenido (SHA-256). Siempre se conserva una copia de cada grupo.", vm.busy, vm::scanDups)
        if (vm.dups.isEmpty() && !vm.busy) Text("Sin resultados. Pulsa Analizar.", Modifier.padding(16.dp))
        LazyColumn(Modifier.weight(1f)) {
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
        CleanBar(vm.busy, count, bytes) { vm.deleteDuplicates() }
    }
}

/** Icono de la app instalada; se carga en segundo plano para que la lista no se trabe. */
@Composable
fun AppIcon(pkg: String) {
    val ctx = LocalContext.current
    val icon by produceState<ImageBitmap?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val drawable = ctx.packageManager.getApplicationIcon(pkg)
                val bitmap = android.graphics.Bitmap.createBitmap(128, 128, android.graphics.Bitmap.Config.ARGB_8888)
                drawable.setBounds(0, 0, 128, 128)
                drawable.draw(android.graphics.Canvas(bitmap))
                bitmap.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(Modifier.size(44.dp)) {
        icon?.let { Image(it, null, Modifier.fillMaxSize()) }
    }
}

@Composable
fun AppsScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { if (vm.apps.isEmpty()) vm.loadApps() }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "${vm.apps.size} apps: primero las tuyas y luego las del sistema, por tamaño del APK. En ℹ️ → Almacenamiento puedes borrar la caché de cada app.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        LazyColumn {
            items(vm.apps, key = { it.pkg }) { a ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(a.pkg)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (a.system) "Sistema · ${a.pkg}" else a.pkg, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(Scanner.fmtSize(a.apkSize))
                    TextButton(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.pkg}")))
                    }) { Text("ℹ️") }
                    // Las apps del sistema no se pueden desinstalar
                    TextButton(enabled = !a.system, onClick = {
                        ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.pkg}")))
                    }) { Text(if (a.system) "" else "🗑") }
                }
            }
        }
    }
}

/** Lista de tus apps para detenerlas. Android exige confirmar en la pantalla de cada app. */
@Composable
fun SuspendScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { if (vm.apps.isEmpty()) vm.loadApps() }
    val mine = vm.apps.filter { !it.system && it.pkg != ctx.packageName }
    // Se vuelve a revisar cada vez que regresas a la app
    val stopped = remember(vm.resumeCount, vm.apps) {
        mine.filter { a ->
            runCatching {
                val flags = ctx.packageManager.getApplicationInfo(a.pkg, 0).flags
                flags and android.content.pm.ApplicationInfo.FLAG_STOPPED != 0
            }.getOrDefault(false)
        }.map { it.pkg }.toSet()
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Toca «Detener» y luego «Forzar detención». La app queda suspendida hasta que la abras " +
                    "otra vez. No detengas apps de las que esperas avisos o alarmas.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(onClick = {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            }) { Text("Ajustes de ahorro de batería") }
        }
        LazyColumn {
            items(mine.sortedBy { it.pkg in stopped }, key = { it.pkg }) { a ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(a.pkg)
                    Spacer(Modifier.width(12.dp))
                    Text(a.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (a.pkg in stopped) Text("Suspendida 🌙")
                    else TextButton(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.pkg}")))
                    }) { Text("Detener") }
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
                    "⚠️ Falta el permiso de acceso a archivos (se concede desde Limpieza rápida).",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text(vm.lastRun, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { vm.runNow() }, enabled = !vm.busy) { Text("Ejecutar ahora") }
        }
    }
}
