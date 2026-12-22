package com.nexora.quickai

import android.os.Bundle
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexora.quickai.api.OllamaApiClient
import com.nexora.quickai.config.NexoraConfig
import com.nexora.quickai.ui.NexoraOverlayViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val viewModel = ViewModelProvider(this)[NexoraOverlayViewModel::class.java]
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SettingsScreen(viewModel, onClose = { finish() })
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(viewModel: NexoraOverlayViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val config = remember { NexoraConfig(context) }
    val scope = rememberCoroutineScope()
    var selectedModel by remember { mutableStateOf(config.model) }
    var memoryEnabled by remember { mutableStateOf(config.memoryEnabled) }
    var models by remember { mutableStateOf(emptyList<String>()) }
    var expanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf<String?>(null) }

    val termuxPermission = OllamaApiClient.TERMUX_PERMISSION
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        status = if (granted) "Startup permission granted. Tap Fetch models to test Ollama."
            else "Permission not granted. Use App permissions to allow Run commands in Termux environment."
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                val json = viewModel.exportData()
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot open destination")
                    stream.bufferedWriter().use { it.write(json) }
                }
                status = "Data exported"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val errorMsg = e.message
                    ?.takeIf { it.isNotBlank() && it != "NULL" }
                    ?: "Unknown error"
                status = "Export failed: $errorMsg"
            }
            finally { busy = false }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                val json = withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(uri) ?: error("Cannot read file")
                    stream.bufferedReader().use { it.readText() }
                }
                status = if (viewModel.importData(json)) "Import completed" else "Invalid backup; existing data was preserved"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val errorMsg = e.message
                    ?.takeIf { it.isNotBlank() && it != "NULL" }
                    ?: "Unknown error"
                status = "Import failed: $errorMsg"
            }
            finally { busy = false }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("NEXORA AI Settings", style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = onClose) { Text("Close") }
        }
        Card {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("On-device Ollama", style = MaterialTheme.typography.titleMedium)
                Text("NEXORA starts Ollama automatically when you fetch models or send a message. Already-running Ollama is reused.", style = MaterialTheme.typography.bodySmall)
                Text("One-time setup: install Ollama in Termux, set allow-external-apps=true in ~/.termux/termux.properties, then grant the command permission below. Only grant this command permission to apps you trust.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled = !busy, onClick = {
                    if (context.checkSelfPermission(termuxPermission) == PackageManager.PERMISSION_GRANTED) {
                        status = "Startup permission already granted. Tap Fetch models to test."
                    } else {
                        permissionLauncher.launch(termuxPermission)
                    }
                }) { Text("Allow automatic Ollama startup") }
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)))
                }) { Text("App permissions") }
            }
        }
        OutlinedTextField(
            selectedModel, { selectedModel = it }, modifier = Modifier.fillMaxWidth(),
            label = { Text("Model ID") }, singleLine = true,
            placeholder = { Text("Fetch models or enter an ID") }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            val result = viewModel.fetchAvailableModels()
                            models = result.getOrThrow().distinct().sorted()
                            if (selectedModel !in models) selectedModel = models.firstOrNull() ?: NexoraConfig.DEFAULT_MODEL
                            expanded = models.isNotEmpty()
                            status = if (models.isEmpty()) "No local models installed. Run ollama pull qwen3:0.6b." else "Found ${models.size} local models"
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) {
                            status = "Model fetch failed: " + (e.message ?: e.javaClass.simpleName)
                        } finally { busy = false }
                    }
                }
            ) { Text("Fetch models") }
            Box {
                OutlinedButton(enabled = models.isNotEmpty() && !busy, onClick = { expanded = true }) { Text("Select model") }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    models.forEach { model ->
                        DropdownMenuItem(text = { Text(model) }, onClick = {
                            selectedModel = model
                            expanded = false
                        })
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Local memory", style = MaterialTheme.typography.titleSmall)
                Text("Opt in to recall stored facts and save short preferences or explicit remember requests. Avoid sensitive information.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = memoryEnabled, onCheckedChange = { memoryEnabled = it }, enabled = !busy)
        }
        Button(
            modifier = Modifier.fillMaxWidth(), enabled = !busy && selectedModel.isNotBlank(),
            onClick = {
                scope.launch {
                    busy = true
                    try {
                        viewModel.configure(selectedModel.trim(), memoryEnabled).getOrThrow()
                        status = "Configuration saved"
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { status = "Connection failed: ${e.message}" }
                    finally { busy = false }
                }
            }
        ) { Text("Save and check connection") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Text("Data management", style = MaterialTheme.typography.titleMedium)
        Text("Exported JSON contains readable conversation and memory data.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = !busy, onClick = { exportLauncher.launch("nexora-backup.json") }) { Text("Export data") }
            OutlinedButton(enabled = !busy, onClick = { confirmation = "Import data" }) { Text("Import data") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = !busy, onClick = { confirmation = "Clear conversation" }) { Text("Clear chat") }
            OutlinedButton(enabled = !busy, onClick = { confirmation = "Clear memories" }) { Text("Clear memory") }
        }
    }
    confirmation?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(action) },
            text = { Text(if (action == "Import data") "Importing replaces your existing conversation and memory after the file is validated." else "This permanently deletes the selected local data.") },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancel") } },
            confirmButton = {
                TextButton(onClick = {
                    confirmation = null
                    if (action == "Import data") {
                        importLauncher.launch(arrayOf("application/json", "text/plain"))
                    } else scope.launch {
                        busy = true
                        try {
                            if (action == "Clear conversation") viewModel.clearConversation() else viewModel.clearMemories()
                            status = "Data cleared"
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) {
                val errorMsg = e.message
                    ?.takeIf { it.isNotBlank() && it != "NULL" }
                    ?: "Unknown error"
                status = "Could not clear data: $errorMsg"
            }
                        finally { busy = false }
                    }
                }) { Text("Continue") }
            }
        )
    }
}
