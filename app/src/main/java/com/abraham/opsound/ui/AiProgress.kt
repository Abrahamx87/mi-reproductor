package com.abraham.opsound.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abraham.opsound.AiStage
import kotlinx.coroutines.delay

/**
 * Avance de la IA en tiempo real: en qué paso va, barra de progreso,
 * "Faltan ~X s" (calculado con la duración de la canción y lo que ha tardado antes) y el tiempo que llevas.
 */
@Composable
fun AiProgress(stage: AiStage?, songDurationMs: Long, speedRatio: Float, compact: Boolean = false) {
    val startedAt = remember { System.currentTimeMillis() }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) { now = System.currentTimeMillis(); delay(250) }
    }
    // Lo que se espera que tarde la IA en escuchar esta canción.
    val listenEstimate = (songDurationMs * speedRatio).toLong().coerceIn(5_000, 240_000)

    val elapsed = now - startedAt
    val step: Int
    val title: String
    val fraction: Float
    var remainingMs: Long? = null
    var overdue = false
    when (stage) {
        null, is AiStage.Uploading -> {
            step = 0
            val f = (stage as? AiStage.Uploading)?.fraction ?: 0f
            title = "Subiendo la canción… ${(f * 100).toInt()} %"
            fraction = f * 0.25f // la subida es la primera parte del total
            if (f > 0.05f) remainingMs = (elapsed * (1 - f) / f).toLong() + listenEstimate
        }
        is AiStage.Listening -> {
            step = 1
            title = "La IA está escuchando la canción…"
            val listened = now - stage.sinceMs
            val p = (listened.toFloat() / listenEstimate).coerceIn(0f, 1f)
            fraction = 0.25f + 0.70f * p.coerceAtMost(0.97f)
            remainingMs = listenEstimate - listened
            overdue = remainingMs <= 0
        }
        AiStage.Assembling -> {
            step = 2
            title = "Acomodando la letra…"
            fraction = 0.98f
            remainingMs = 1_000
        }
    }
    val shown by animateFloatAsState(fraction, tween(400), label = "avance-ia")

    Column(
        Modifier.fillMaxWidth().padding(horizontal = if (compact) 0.dp else 8.dp),
        horizontalAlignment = if (compact) Alignment.Start else Alignment.CenterHorizontally,
    ) {
        // Los 3 pasos
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("Subir", "Escuchar", "Acomodar").forEachIndexed { i, label ->
                val done = i < step
                val current = i == step
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(10.dp).clip(CircleShape)
                            .background(if (done || current) Accent else Color.White.copy(alpha = 0.2f))
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (done) "$label ✓" else label,
                        color = if (current) Color.White else Color.White.copy(alpha = if (done) 0.7f else 0.4f),
                        fontSize = 13.sp,
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
        Spacer(Modifier.height(if (compact) 10.dp else 18.dp))
        Text(
            title,
            color = Color.White,
            fontSize = if (compact) 15.sp else 19.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = if (compact) TextAlign.Start else TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { shown },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
            color = Accent,
            trackColor = Color.White.copy(alpha = 0.12f),
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                when {
                    overdue -> "Ya casi… está tardando un poco más de lo normal"
                    remainingMs != null -> "Faltan ~${formatSeconds(remainingMs!!)}"
                    else -> "Calculando cuánto falta…"
                },
                color = Accent,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text("Llevas ${formatSeconds(elapsed)}", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
        }
    }
}

private fun formatSeconds(ms: Long): String {
    val s = (ms.coerceAtLeast(0) + 999) / 1000
    return if (s < 60) "$s s" else "%d:%02d min".format(s / 60, s % 60)
}
