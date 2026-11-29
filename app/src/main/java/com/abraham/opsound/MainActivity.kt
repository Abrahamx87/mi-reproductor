package com.abraham.opsound

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import com.abraham.opsound.ui.OpsoundApp
import com.abraham.opsound.ui.OpsoundTypography

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Revisa actualizaciones cada pocas horas, aunque la app esté cerrada.
        com.abraham.opsound.update.UpdateWorker.schedule(applicationContext)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(), typography = OpsoundTypography) {
                OpsoundApp()
            }
        }
    }
}
