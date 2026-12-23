package com.nexora.quickai

import com.nexora.quickai.service.NexoraOverlayService
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {

    private var overlayStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0f)
        super.onCreate(savedInstanceState)

        if (Settings.canDrawOverlays(this)) {
            launchOverlay()
        } else {
            showPermissionScreen()
        }
    }

    override fun onResume() {
        super.onResume()
        if (Settings.canDrawOverlays(this) && !overlayStarted) launchOverlay()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (Settings.canDrawOverlays(this)) launchOverlay() else showPermissionScreen()
    }

    private fun launchOverlay() {
        if (overlayStarted || isFinishing) return
        overlayStarted = true
        try {
            startForegroundService(Intent(this, NexoraOverlayService::class.java))
            finish()
            overridePendingTransition(0, 0)
        } catch (e: Exception) {
                val errorMsg = e.message
                    ?.takeIf { it.isNotBlank() && it != "NULL" }
                    ?: "Unknown error"
                overlayStarted = false
                Toast.makeText(this, "Could not start NEXORA: $errorMsg", Toast.LENGTH_LONG).show()
            }
    }

    private fun showPermissionScreen() {
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("NEXORA AI", style = MaterialTheme.typography.headlineLarge)
                        Spacer(Modifier.height(12.dp))
                        Text("Your private AI assistant.", style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(8.dp))
                        Text("Powered by local Ollama", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(24.dp))
                        Button(onClick = {
                            startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:$packageName")
                                )
                            )
                        }) {
                            Text("Grant Overlay Permission")
                        }
                    }
                }
            }
        }
    }
}