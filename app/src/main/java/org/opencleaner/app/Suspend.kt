package org.opencleaner.app

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Fuerza la detención de las apps elegidas, una por una, tocando los botones de Ajustes. */
class SuspendService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<String>()
    private var confirming = false
    private var tries = 0
    private var fails = 0

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() { cancel() }

    override fun onDestroy() {
        cancel()
        instance = null
        super.onDestroy()
    }

    fun start(packages: List<String>) {
        cancel()
        queue.addAll(packages)
        fails = 0
        next()
    }

    private fun cancel() {
        queue.clear()
        handler.removeCallbacksAndMessages(null)
    }

    private fun next() {
        val pkg = queue.removeFirstOrNull() ?: return finish("Listo")
        confirming = false
        tries = 0
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        )
        later(900)
    }

    private fun later(ms: Long) { handler.postDelayed({ step() }, ms) }

    private fun step() {
        val root = rootInActiveWindow
        // Solo toca botones dentro de Ajustes, nunca en otra app
        if (root != null && root.packageName?.contains("settings", ignoreCase = true) == true) {
            if (!confirming) {
                val stop = find(root, "Forzar detención", "Forzar cierre", "Forzar la detención", "Force stop")
                if (stop != null) {
                    if (!stop.isEnabled) return next() // ya estaba detenida
                    if (stop.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        confirming = true
                        tries = 0
                        return later(500)
                    }
                }
            } else {
                val ok = root.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull()
                    ?: find(root, "Aceptar", "OK", "Forzar detención", "Force stop")
                if (ok != null && ok.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    fails = 0
                    handler.postDelayed({ next() }, 500)
                    return
                }
            }
        }
        if (++tries < 12) return later(300)
        // Si fallan 3 seguidas, se detiene todo
        if (++fails >= 3) {
            queue.clear()
            finish("No pude encontrar los botones")
        } else next()
    }

    /** Busca un botón con ese texto exacto y devuelve la parte que se puede tocar. */
    private fun find(root: AccessibilityNodeInfo, vararg texts: String): AccessibilityNodeInfo? {
        for (t in texts) {
            val node = root.findAccessibilityNodeInfosByText(t)
                .firstOrNull { (it.text ?: it.contentDescription)?.toString().equals(t, ignoreCase = true) }
            var n = node
            while (n != null && !n.isClickable) n = n.parent
            if (n != null) return n
        }
        return null
    }

    private fun finish(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        )
    }

    companion object {
        var instance: SuspendService? = null
    }
}

private val WHATSAPP = setOf("com.whatsapp", "com.whatsapp.w4b")

/** Apps que nunca se muestran: esta misma, Ajustes, la pantalla de inicio y el teclado. */
private fun protectedApps(ctx: Context): Set<String> {
    val home = ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
        ?.activityInfo?.packageName
    val keyboard = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        ?.substringBefore('/')
    return setOfNotNull(ctx.packageName, "com.android.settings", home, keyboard)
}

private fun isStopped(ctx: Context, pkg: String): Boolean = runCatching {
    ctx.packageManager.getApplicationInfo(pkg, 0).flags and android.content.pm.ApplicationInfo.FLAG_STOPPED != 0
}.getOrDefault(false)

@Composable
fun SuspendScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    var selected by remember { mutableStateOf(setOf<String>()) }
    var askPermission by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (vm.apps.isEmpty()) vm.loadApps() }

    // Solo las apps abiertas alguna vez y no detenidas; se revisa al volver a la app
    val list = remember(vm.resumeCount, vm.apps) {
        val hidden = protectedApps(ctx)
        vm.apps.filter {
            it.pkg !in hidden && ctx.packageManager.getLaunchIntentForPackage(it.pkg) != null && !isStopped(ctx, it.pkg)
        }
    }
    val chosen = list.map { it.pkg }.filter { it in selected }
    val selectable = list.map { it.pkg }.filter { it !in WHATSAPP }.toSet()
    val all = selectable.isNotEmpty() && selected.containsAll(selectable)

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${list.size} apps", Modifier.weight(1f))
            TextButton(onClick = { selected = if (all) emptySet() else selected + selectable }) {
                Text(if (all) "Anular selección" else "Seleccionar todo")
            }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(list, key = { it.pkg }) { a ->
                val toggle = { selected = if (a.pkg in selected) selected - a.pkg else selected + a.pkg }
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = toggle).padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIcon(a.pkg)
                    Spacer(Modifier.width(12.dp))
                    Text(a.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Checkbox(checked = a.pkg in selected, onCheckedChange = { toggle() })
                }
            }
        }
        Button(
            onClick = {
                val service = SuspendService.instance
                if (service == null) askPermission = true else {
                    service.start(chosen)
                    selected = emptySet()
                }
            },
            enabled = chosen.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(12.dp)
        ) { Text("❄ FORZAR DETENCIÓN (${chosen.size})") }
    }

    if (askPermission) AlertDialog(
        onDismissRequest = { askPermission = false },
        title = { Text("Activar Accesibilidad") },
        text = {
            Text(
                "Para detener las apps por ti, activa «Tecno Cleaner» en Accesibilidad. Solo se usa para tocar " +
                    "«Forzar detención» y «Aceptar» en Ajustes. No uses el celular mientras trabaja."
            )
        },
        confirmButton = {
            TextButton(onClick = {
                askPermission = false
                ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }) { Text("Ir a ajustes") }
        },
        dismissButton = { TextButton(onClick = { askPermission = false }) { Text("Cancelar") } }
    )
}
