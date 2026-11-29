package com.abraham.opsound.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abraham.opsound.update.UpdateInfo
import com.abraham.opsound.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import com.abraham.opsound.update.DownloadProgress
import com.abraham.opsound.update.WhatsNew
import java.io.File
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val BROWSER_DOWNLOAD = "https://github.com/Abrahamx87/mi-reproductor/releases/latest/download/Opsound.apk"

private sealed interface UpdateState {
    data object Hidden : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class NeedPermission(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo) : UpdateState
    data object Installing : UpdateState
    data class Failed(val info: UpdateInfo, val message: String) : UpdateState
}

/** Revisa GitHub al abrir la app y, si hay versión nueva, ofrece actualizar desde adentro. */
@Composable
fun UpdateDialog() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateState>(UpdateState.Hidden) }
    // Descarga compartida: la anticipada (en segundo plano) y la de "Actualizar" son la misma.
    var progress by remember { mutableStateOf<DownloadProgress?>(null) }
    var readyCode by remember { mutableLongStateOf(0L) }
    var job by remember { mutableStateOf<Deferred<File>?>(null) }

    fun ensureDownload(info: UpdateInfo): Deferred<File> =
        job?.takeIf { !it.isCancelled } ?: scope.async(Dispatchers.IO) {
            Updater.download(context, info) { progress = it }.also { readyCode = info.versionCode }
        }.also { d ->
            job = d
            d.invokeOnCompletion { e -> if (e != null) job = null } // si falla, se puede reintentar
        }

    // "Qué hay de nuevo": al abrir una versión recién instalada.
    var whatsNew by remember { mutableStateOf<Pair<Long, String>?>(null) }
    LaunchedEffect(Unit) {
        val pending = WhatsNew.pending(context) ?: return@LaunchedEffect
        val notes = pending.second ?: withContext(Dispatchers.IO) { Updater.notesFor(pending.first) }
        WhatsNew.markSeen(context)
        if (!notes.isNullOrBlank()) whatsNew = pending.first to notes
    }

    // Si tocas "Después", no vuelve a molestar con esa misma versión (sí con la siguiente).
    var dismissedCode by rememberSaveable { mutableLongStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // Revisa al abrir, al regresar a la app y cada 30 s mientras la usas:
    // la actualización te llega sin cerrar Opsound.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val info = withContext(Dispatchers.IO) { runCatching { Updater.checkForUpdate(context) }.getOrNull() }
                if (info != null && info.versionCode > dismissedCode && state == UpdateState.Hidden) {
                    state = UpdateState.Available(info)
                    // Descarga anticipada: cuando toques "Actualizar" ya estará lista.
                    ensureDownload(info)
                }
                delay(30_000)
            }
        }
    }

    fun startUpdate(info: UpdateInfo) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            state = UpdateState.NeedPermission(info)
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            )
            return
        }
        state = UpdateState.Downloading(info)
        scope.launch {
            val result = runCatching {
                val apk = ensureDownload(info).await()
                withContext(Dispatchers.IO) { Updater.install(context, apk, info) }
            }
            state = result.fold(
                onSuccess = { UpdateState.Installing },
                onFailure = { UpdateState.Failed(info, it.message ?: "Revisa tu conexión a internet.") },
            )
        }
    }

    when (val s = state) {
        UpdateState.Hidden -> Unit

        is UpdateState.Available -> AlertDialog(
            onDismissRequest = { dismissedCode = s.info.versionCode; state = UpdateState.Hidden },
            title = { Text("¡Nueva versión de Opsound! 🎉", fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    Text("Versión ${s.info.versionName} (${mb(s.info.sizeBytes)} MB)")
                    val p = progress
                    Text(
                        when {
                            readyCode == s.info.versionCode -> "✓ Ya está descargada y verificada: se instala al instante"
                            p != null -> "Preparando en segundo plano… ${(p.fraction * 100).toInt()} %"
                            else -> "Preparando en segundo plano…"
                        },
                        color = Accent,
                        fontSize = 13.sp,
                    )
                    if (s.info.notes.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text("Novedades:", fontWeight = FontWeight.SemiBold)
                        Text(s.info.notes, color = Color.White.copy(alpha = 0.8f))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { startUpdate(s.info) }) { Text("Actualizar", color = Accent) } },
            dismissButton = { TextButton(onClick = { dismissedCode = s.info.versionCode; state = UpdateState.Hidden }) { Text("Después") } },
        )

        is UpdateState.NeedPermission -> AlertDialog(
            onDismissRequest = { state = UpdateState.Hidden },
            title = { Text("Un permiso más") },
            text = { Text("Activa \"Permitir de esta fuente\" para Opsound y regresa aquí. Solo se hace una vez.") },
            confirmButton = { TextButton(onClick = { startUpdate(s.info) }) { Text("Ya lo activé", color = Accent) } },
            dismissButton = { TextButton(onClick = { state = UpdateState.Hidden }) { Text("Después") } },
        )

        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = { },
            title = { Text(if (readyCode == s.info.versionCode) "Instalando…" else "Descargando actualización…") },
            text = {
                val p = progress
                Column {
                    LinearProgressIndicator(
                        progress = { if (readyCode == s.info.versionCode) 1f else p?.fraction ?: 0f },
                        modifier = Modifier.fillMaxWidth(),
                        color = Accent,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (p != null && readyCode != s.info.versionCode) {
                        Text("${(p.fraction * 100).toInt()} %  ·  ${mb(p.done)} de ${mb(p.total)} MB")
                        if (p.speed > 0) Text("${mb(p.speed)} MB/s", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                    } else if (readyCode == s.info.versionCode) {
                        Text("Verificada ✓ Preparando la instalación…", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    } else {
                        Text("Conectando…", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    }
                }
            },
            confirmButton = { },
            dismissButton = {
                TextButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BROWSER_DOWNLOAD)))
                }) { Text("Usar navegador") }
            },
        )

        UpdateState.Installing -> AlertDialog(
            onDismissRequest = { state = UpdateState.Hidden },
            title = { Text("Casi listo") },
            text = { Text("Opsound se cerrará un momento para actualizarse. Si Android te pregunta, toca \"Actualizar\". Al terminar te llegará una notificación para abrirla.") },
            confirmButton = { TextButton(onClick = { state = UpdateState.Hidden }) { Text("Entendido", color = Accent) } },
        )

        is UpdateState.Failed -> AlertDialog(
            onDismissRequest = { state = UpdateState.Hidden },
            title = { Text("No se pudo actualizar") },
            text = { Text(s.message) },
            confirmButton = { TextButton(onClick = { startUpdate(s.info) }) { Text("Reintentar", color = Accent) } },
            dismissButton = {
                TextButton(onClick = {
                    state = UpdateState.Hidden
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BROWSER_DOWNLOAD)))
                }) { Text("Usar navegador") }
            },
        )
    }

    whatsNew?.let { (code, notes) ->
        AlertDialog(
            onDismissRequest = { whatsNew = null },
            title = { Text("Qué hay de nuevo ✨", fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    Text("Opsound v1.0.$code", color = Accent, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    notes.lines().filter { it.isNotBlank() }.forEachIndexed { i, line ->
                        val isTitle = i == 0 && !line.trimStart().startsWith("-")
                        Text(
                            if (isTitle) line.trim() else "•  " + line.trim().removePrefix("-").trim(),
                            fontWeight = if (isTitle) FontWeight.Bold else FontWeight.Normal,
                            color = if (isTitle) Color.White else Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.padding(vertical = 3.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { whatsNew = null }) { Text("¡Genial!", color = Accent) } },
        )
    }
}

private fun mb(bytes: Long) = "%.1f".format(bytes / 1_000_000.0)
