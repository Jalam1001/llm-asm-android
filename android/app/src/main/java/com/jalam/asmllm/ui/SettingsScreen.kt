package com.jalam.asmllm.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.jalam.asmllm.AsmApplication
import com.jalam.asmllm.ChatUi
import com.jalam.asmllm.Models
import com.jalam.asmllm.SessionViewModel

@Composable
fun SettingsScreen(
    vm: SessionViewModel,
    state: ChatUi,
    onBack: () -> Unit,
    onChangeModel: () -> Unit,
    onModelDeleted: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as AsmApplication
    val log by vm.engineLog.collectAsState()
    var threads by remember { mutableIntStateOf(app.settings.threads) }
    var confirmDelete by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val model = Models.byId(app.settings.modelId)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Show reasoning", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Off by default. When on, you can read the notes the model writes before the answer.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = state.showThink, onCheckedChange = vm::setShowThink)
        }
        Button(onClick = onBack, modifier = Modifier.heightIn(min = 56.dp)) {
            Text("Back to chat")
        }

        Text("Processor cores", style = MaterialTheme.typography.titleMedium)
        Text(
            "How many cores the model uses. 4 is a good start. Changing this restarts the model, and it forgets the current chat.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(
                onClick = { if (threads > 1) threads -= 1 },
                modifier = Modifier.heightIn(min = 64.dp),
            ) { Text("−") }
            Text(threads.toString(), style = MaterialTheme.typography.titleLarge)
            Button(
                onClick = { if (threads < 8) threads += 1 },
            ) { Text("+") }
        }
        Button(
            onClick = {
                vm.setThreads(threads)
                onBack()
            },
            modifier = Modifier.heightIn(min = 64.dp),
            enabled = threads != app.settings.threads,
        ) { Text("Use $threads cores") }

        Text("Model", style = MaterialTheme.typography.titleMedium)
        Text("${model.title} is the model in use.", style = MaterialTheme.typography.bodyLarge)
        val engine = when (state.engineLabel) {
            "faster" -> "Using the faster engine."
            "compatible" -> "Using the compatible engine. This processor does not support the faster one."
            else -> "The engine has not reported in yet."
        }
        Text(engine, style = MaterialTheme.typography.bodyLarge)
        if (state.contextTokens > 0) {
            Text(
                "Memory for this chat: ${state.contextTokens} tokens.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Button(onClick = onChangeModel, modifier = Modifier.heightIn(min = 64.dp)) {
            Text("Change model")
        }
        Button(
            onClick = { confirmDelete = true },
            modifier = Modifier.heightIn(min = 64.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
        ) { Text("Delete this model") }

        Text("Technical details", style = MaterialTheme.typography.titleMedium)
        Text(
            "Messages from the engine. You can copy them if something goes wrong.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = if (log.isBlank()) "No engine messages yet." else log,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard.setPrimaryClip(ClipData.newPlainText("Asm Chat engine log", log))
            }) { Text("Copy") }
            Button(onClick = vm::clearLog) {
                Text("Clear")
            }
        }

        Text("About", style = MaterialTheme.typography.titleMedium)
        Text(
            "Asm Chat runs a small language model entirely on this phone. " +
                "The engine is llm.asm, MIT license, copyright Alexey Fateev and Jordan Ritter. " +
                "Upstream projects: github.com/alesha-pro/llm.asm and github.com/jpr5/llm.asm. " +
                "Qwen3 weights are Apache License 2.0, from the Qwen team, and are downloaded separately.",
            style = MaterialTheme.typography.bodyMedium,
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete the model?") },
            text = {
                Text("This removes ${model.title} from the phone. You can download it again later.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteCurrentModel()
                    onModelDeleted()
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Keep it") }
            },
        )
    }
}
