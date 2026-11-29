package com.abraham.opsound

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.abraham.opsound.ui.AccentDefault
import com.abraham.opsound.ui.AppBackground
import com.abraham.opsound.ui.Montserrat
import com.abraham.opsound.ui.OpsoundTypography
import com.abraham.opsound.ui.rememberArtwork
import java.text.Normalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Opsound como selector de canciones: cuando una página (ABRAHAM MUSIC IA en Chrome) o cualquier app pide «elegir un
 * audio», Android muestra Opsound junto a «Archivos». Aquí se eligen una o varias canciones de la biblioteca y se le
 * devuelven a esa app (a través de [AudioShareProvider], sin copiar los archivos).
 */
class PickerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val varias = intent?.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false) == true
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(), typography = OpsoundTypography) {
                Selector(
                    varias = varias,
                    onCancelar = { setResult(Activity.RESULT_CANCELED); finish() },
                    onListo = { canciones -> devolver(canciones) },
                )
            }
        }
    }

    private fun devolver(canciones: List<Song>) {
        if (canciones.isEmpty()) {
            setResult(Activity.RESULT_CANCELED); finish(); return
        }
        val uris = canciones.map { AudioShareProvider.uriDe(this, it) }
        val resultado = Intent().apply {
            // Una: va en `data`. Varias: SOLO en `clipData`; si también se pone `data`, Chrome toma nada más esa
            // (29 nov: Abraham eligió 7 y a la página llegó 1).
            if (uris.size == 1) data = uris.first()
            clipData = ClipData.newRawUri(null, uris.first()).also { clip ->
                uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        setResult(Activity.RESULT_OK, resultado)
        finish()
    }
}

private fun permisoAudio(): String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

private fun tienePermiso(context: Context) =
    ContextCompat.checkSelfPermission(context, permisoAudio()) == PackageManager.PERMISSION_GRANTED

private fun String.paraBuscar(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().trim()

@Composable
private fun Selector(varias: Boolean, onCancelar: () -> Unit, onListo: (List<Song>) -> Unit) {
    val context = LocalContext.current
    var permiso by remember { mutableStateOf(tienePermiso(context)) }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permiso = it }
    LaunchedEffect(Unit) { if (!permiso) pedir.launch(permisoAudio()) }

    var canciones by remember { mutableStateOf<List<Song>?>(null) }
    LaunchedEffect(permiso) {
        if (permiso) canciones = withContext(Dispatchers.IO) { loadSongs(context) }
    }
    var busqueda by remember { mutableStateOf("") }
    var elegidas by remember { mutableStateOf(listOf<Long>()) }  // en el orden en que se tocaron

    Column(Modifier.fillMaxSize().background(AppBackground).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancelar) { Icon(Icons.Rounded.Close, contentDescription = "Cancelar", tint = Color.White) }
            Text(
                if (varias) "Elige canciones" else "Elige una canción",
                color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
            )
        }
        Buscador(busqueda) { busqueda = it }

        val todas = canciones
        when {
            !permiso -> Aviso("Opsound necesita permiso para ver tu música.") {
                TextButton(onClick = { pedir.launch(permisoAudio()) }) { Text("Dar permiso", color = AccentDefault) }
            }
            todas == null -> Aviso("Cargando tu música…")
            todas.isEmpty() -> Aviso("No encontré canciones en el celular.")
            else -> {
                val q = busqueda.paraBuscar()
                val lista = if (q.isEmpty()) todas else todas.filter {
                    "${it.title} ${it.artist} ${it.album} ${it.folder}".paraBuscar().contains(q)
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(lista, key = { it.id }) { song ->
                        val marcada = song.id in elegidas
                        Fila(song, marcada, varias) {
                            if (!varias) onListo(listOf(song))
                            else elegidas = if (marcada) elegidas - song.id else elegidas + song.id
                        }
                    }
                }
                if (varias) {
                    val porId = remember(todas) { todas.associateBy { it.id } }
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            when (elegidas.size) { 0 -> "Toca las canciones"; 1 -> "1 canción"; else -> "${elegidas.size} canciones" },
                            color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp, modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { onListo(elegidas.mapNotNull { porId[it] }) },
                            enabled = elegidas.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentDefault, contentColor = Color.Black),
                        ) { Text("Listo", fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Fila(song: Song, marcada: Boolean, varias: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (marcada) AccentDefault.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val art = rememberArtwork(song, 160)
        if (art != null) {
            Image(art, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)))
        } else {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White.copy(alpha = 0.5f))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${song.artist} · ${formatTime(song.durationMs)}", color = Color.White.copy(alpha = 0.6f),
                fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (varias) {
            Spacer(Modifier.width(8.dp))
            Icon(
                if (marcada) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (marcada) "Elegida" else "Sin elegir",
                tint = if (marcada) AccentDefault else Color.White.copy(alpha = 0.4f),
            )
        }
    }
}

@Composable
private fun Buscador(valor: String, onCambio: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(48.dp)
            .clip(CircleShape).background(Color.White.copy(alpha = 0.10f)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.7f))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (valor.isEmpty()) Text("Buscar canción, artista o carpeta", color = Color.White.copy(alpha = 0.45f), fontSize = 16.sp)
            BasicTextField(
                value = valor, onValueChange = onCambio, singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp, fontFamily = Montserrat),
                cursorBrush = SolidColor(AccentDefault), modifier = Modifier.fillMaxWidth(),
            )
        }
        if (valor.isNotEmpty()) {
            IconButton(onClick = { onCambio("") }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Borrar", tint = Color.White.copy(alpha = 0.7f))
            }
        }
    }
}

@Composable
private fun Aviso(texto: String, accion: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(texto, color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp)
        accion()
    }
}
