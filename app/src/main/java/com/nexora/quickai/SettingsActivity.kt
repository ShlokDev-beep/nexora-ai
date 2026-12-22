package com.nexora.quickai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nexora.quickai.db.NexoraRepository
import com.nexora.quickai.ui.NexoraOverlayViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SettingsActivity : ComponentActivity() {

    private val viewModel: NexoraOverlayViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    SettingsScreen(viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(viewModel: NexoraOverlayViewModel) {
    val context = LocalContext.current
    var apiKey by remember { mutableStateOf("") }
    var selectedModel by remember { mutableStateOf("") }
    var models by remember { mutableStateOf(listOf<String>()) }
    var isLoading by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("") }
    val isConfigured = viewModel.isConfigured.value

    if (isConfigured) {
        // Show current config
        val prefs = context.getSharedPreferences("nexora_v5", 0)
        apiKey = prefs.getString("api_key", "") ?: ""
        selectedModel = prefs.getString("selected_model", "") ?: ""
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Top,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("NEXORA AI Settings", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(8.dp))
        Text("Configure your NVIDIA NIM connection", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))

        // NVIDIA notice
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Text(
                text = "This app sends your conversation and relevant memories to NVIDIA NIM for processing. Your API key is stored locally using Android Keystore encryption.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }

        Spacer(Modifier.height(16.dp))

        // API Key
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("NVIDIA NIM API Key") },
            placeholder = { Text("Enter your API key") },
            singleLine = true,
            keyboardOptions = KeyboardOptions.Default,
            modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (apiKey.isNotBlank()) PasswordVisualTransformation() else VisualTransformation.None,
            trailingIcon = {
                IconButton(onClick = {
                    // Toggle visibility - simplified
                }) {
                    Icon(
                        imageVector = androidx.compose.material.icons.Icons.Default.Visibility,
                        contentDescription = "Toggle visibility"
                    )
                }
            }
        )

        Spacer(Modifier.height(16.dp))

        // Model Selection
        if (models.isNotEmpty()) {
            Text("Select Model", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            DropdownMenuExample(models = models, selectedModel = selectedModel, onModelSelected = { selectedModel = it })
            Spacer(Modifier.height(16.dp))
        }

        // Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = {
                    if (apiKey.isBlank()) {
                        statusMessage = "Enter API key"
                        return@Button
                    }
                    if (selectedModel.isBlank() && models.isNotEmpty()) {
                        statusMessage = "Select a model"
                        return@Button
                    }
                    isLoading = true
                    statusMessage = "Connecting…"
                    viewModel.configure(apiKey, selectedModel)
                },
                modifier = Modifier.weight(1f),
                enabled = !isLoading
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("Connecting…")
                } else {
                    Text(if (isConfigured) "Update" else "Connect")
                }
            }

            if (isConfigured) {
                OutlinedButton(
                    onClick = { fetchModels() },
                    modifier = Modifier.weight(1f),
                    enabled = !isLoading
                ) {
                    Text("Refresh Models")
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        if (isConfigured) {
            Divider()
            Spacer(Modifier.height(16.dp))
            Text("Data Management", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { exportData() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Export Data")
                }
                OutlinedButton(
                    onClick = { importData() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Import Data")
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { clearConversation() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Clear Conversation")
                }
                OutlinedButton(
                    onClick = { clearMemories() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Clear Memory")
                }
            }

            Spacer(Modifier.height(16.dp))

            // Overlay permission
            if (!Settings.canDrawOverlays(context)) {
                OutlinedButton(
                    onClick = {
                        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Grant Overlay Permission")
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        Spacer(Modifier.height(16.dp))

        if (statusMessage.isNotBlank()) {
            Text(statusMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }

        Spacer(Modifier.height(24.dp))

        Text("NEXORA AI v5.0", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Private AI assistant by Shlok Arora", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    fun fetchModels() {
        isLoading = true
        statusMessage = "Fetching models…"
        viewModel.fetchAvailableModels { result ->
            isLoading = false
            if (result.isSuccess) {
                models = result.getOrNull() ?: emptyList()
                if (selectedModel.isBlank() && models.isNotEmpty()) {
                    selectedModel = models.first()
                }
                statusMessage = "Found ${models.size} models"
            } else {
                statusMessage = "Failed: ${result.exceptionOrNull()?.message ?: "Unknown error"}"
            }
        }
    }

    fun exportData() {
        val json = viewModel.exportData()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.primaryClip = ClipData.newPlainText("NEXORA Export", json)
        Toast.makeText(context, "Exported to clipboard", Toast.LENGTH_SHORT).show()
        statusMessage = "Data exported to clipboard"
    }

    fun importData() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.primaryClip?.getItemAt(0)?.text?.let { text ->
            if (viewModel.importData(text.toString())) {
                Toast.makeText(context, "Imported successfully", Toast.LENGTH_SHORT).show()
                statusMessage = "Imported successfully"
                finish()
            } else {
                Toast.makeText(context, "Invalid import data", Toast.LENGTH_SHORT).show()
                statusMessage = "Invalid import data"
            }
        } ?: run {
            Toast.makeText(context, "Clipboard empty", Toast.LENGTH_SHORT).show()
            statusMessage = "Clipboard empty"
        }
    }

    fun clearConversation() {
        viewModel.clearConversation()
        Toast.makeText(context, "Conversation cleared", Toast.LENGTH_SHORT).show()
        statusMessage = "Conversation cleared"
    }

    fun clearMemories() {
        viewModel.clearMemories()
        Toast.makeText(context, "Memory cleared", Toast.LENGTH_SHORT).show()
        statusMessage = "Memory cleared"
    }
}

@Composable
fun DropdownMenuExample(
    models: List<String>,
    selectedModel: String,
    onModelSelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = if (selectedModel.isNotBlank() && selectedModel in models) selectedModel else models.firstOrNull() ?: ""

    MenuAnchor(
        onClick = { expanded = !expanded }
    ) {
        Text(
            text = if (selected.isNotBlank()) selected else "Select model",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .height(48.dp)
                .wrapContentWidth(Alignment.Start)
        )
    }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false }
    ) {
        models.forEach { model ->
            DropdownMenuItem(
                text = { Text(model) },
                onClick = {
                    onModelSelected(model)
                    expanded = false
                }
            )
        }
    }
}