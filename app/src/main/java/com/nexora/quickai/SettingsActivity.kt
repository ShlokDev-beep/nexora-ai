package com.nexora.quickai

import android.os.Bundle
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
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
    var apiKey by remember { mutableStateOf(runCatching { config.readApiKey() }.getOrDefault("")) }
    var selectedModel by remember { mutableStateOf(config.model) }
    var memoryEnabled by remember { mutableStateOf(config.memoryEnabled) }
    var models by remember { mutableStateOf(emptyList<String>()) }
    var showKey by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf<String?>(null) }
    val configured by viewModel.isConfigured.collectAsState()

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
            Text(
                "Messages are sent to NVIDIA NIM. If automatic memory is enabled, relevant memories and recent messages may also be sent. " +
                    "The API key is encrypted using Android Keystore. Avoid sharing sensitive information.",
                Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall
            )
        }
        OutlinedTextField(
            apiKey, { apiKey = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("NVIDIA NIM API key") },
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = { TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Hide" else "Show") } }
        )
        OutlinedTextField(
            selectedModel, { selectedModel = it }, modifier = Modifier.fillMaxWidth(),
            label = { Text("Model ID") }, singleLine = true,
            placeholder = { Text("Fetch models or enter an ID") }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                enabled = !busy && apiKey.isNotBlank(),
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            val result = viewModel.fetchAvailableModels(apiKey)
                            models = result.getOrThrow().distinct().sorted()
                            if (selectedModel !in models) selectedModel = models.firstOrNull().orEmpty()
                            expanded = models.isNotEmpty()
                            status = "Found ${models.size} models"
                        } catch (e: CancellationException) { throw e }
catch (e: Exception) {
                // Build a user-friendly error message, handling null/"NULL" messages
                val errorMsg = e.message
                    ?.takeIf { it.isNotBlank() && it != "NULL" }
                    ?: "Unknown error"
                status = "Model fetch failed: ${e.javaClass.name}"
                android.util.Log.e(
                    "NEXORA_NIM",
                    "${e.javaClass.name}: $errorMsg | " +
                        e.stackTrace.take(10).joinToString(" | ")
                )
            }                        finally { busy = false }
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
                Text("Automatic memory", style = MaterialTheme.typography.titleSmall)
                Text("Opt in to save and retrieve useful non-sensitive facts.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = memoryEnabled, onCheckedChange = { memoryEnabled = it }, enabled = !busy)
        }
        Button(
            modifier = Modifier.fillMaxWidth(), enabled = !busy && apiKey.isNotBlank() && selectedModel.isNotBlank(),
            onClick = {
                scope.launch {
                    busy = true
                    try {
                        viewModel.configure(apiKey, selectedModel.trim(), memoryEnabled).getOrThrow()
                        status = "Configuration saved"
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { status = "Connection failed: ${e.message}" }
                    finally { busy = false }
                }
            }
        ) { Text(if (configured) "Update configuration" else "Connect") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Text("Data management", style = MaterialTheme.typography.titleMedium)
        Text("Exported JSON contains conversation and memory data in readable form, but no API key.", style = MaterialTheme.typography.bodySmall)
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
