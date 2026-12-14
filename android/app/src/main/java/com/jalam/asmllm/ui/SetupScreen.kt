package com.jalam.asmllm.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.jalam.asmllm.AsmApplication
import com.jalam.asmllm.DownloadState
import com.jalam.asmllm.ModelSpec
import com.jalam.asmllm.Models
import com.jalam.asmllm.protocol.ModelChecks

@Composable
fun SetupScreen(onStartChat: (ModelSpec) -> Unit) {
    val app = LocalContext.current.applicationContext as AsmApplication
    val download by app.downloads.state.collectAsState()
    var selectedId by remember { mutableStateOf(app.settings.modelId) }
    val selected = Models.byId(selectedId)
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    LaunchedEffect(download) {
        if (download is DownloadState.Succeeded && app.modelStore.isReady(selected)) {
            app.settings.modelId = selected.id
            app.downloads.publish(DownloadState.Idle)
            onStartChat(selected)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Asm Chat", style = MaterialTheme.typography.headlineMedium)
        Text(
            "A private chat that runs on this phone. What you type is not sent to a server. " +
                "The first step is to download a small model. It stays on this phone.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            "Use Wi-Fi if you can. If the download stops, tap Try again. It continues from where it left off.",
            style = MaterialTheme.typography.bodyMedium,
        )

        Models.all.forEach { spec ->
            val ready = app.modelStore.isReady(spec)
            val saved = app.modelStore.partial(spec).let { if (it.isFile) it.length() else 0L }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp)
                    .selectable(
                        selected = selectedId == spec.id,
                        onClick = { selectedId = spec.id },
                        role = Role.RadioButton,
                    )
                    .padding(vertical = 8.dp),
            ) {
                RadioButton(selected = selectedId == spec.id, onClick = { selectedId = spec.id })
                Column(modifier = Modifier.padding(start = 8.dp)) {
                    Text(spec.title, style = MaterialTheme.typography.titleMedium)
                    Text(spec.summary, style = MaterialTheme.typography.bodyMedium)
                    if (ready) {
                        Text(
                            "Already on this phone.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else if (saved > 0L) {
                        Text(
                            "A download was interrupted. Saved so far: ${ModelChecks.formatMegabytes(saved)}.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }

        when (val state = download) {
            is DownloadState.Running -> {
                val fraction = if (state.total > 0) state.read.toFloat() / state.total.toFloat() else 0f
                LinearProgressIndicator(
                    progress = { fraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(16.dp),
                )
                Text(state.detail, style = MaterialTheme.typography.bodyLarge)
                BigButton("Stop download", color = Color(0xFFB71C1C)) { app.downloads.requestCancel() }
            }
            is DownloadState.Failed -> {
                Text(state.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
                BigButton("Try again") { beginDownload(app, selected, permissionLauncher) }
            }
            else -> {
                val ready = app.modelStore.isReady(selected)
                BigButton(if (ready) "Start chatting" else "Download and start") {
                    if (ready) {
                        app.settings.modelId = selected.id
                        onStartChat(selected)
                    } else {
                        beginDownload(app, selected, permissionLauncher)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "The model is Qwen3, made by Alibaba Cloud’s Qwen team, under the Apache License 2.0. " +
                "It is downloaded from Hugging Face and is not part of this app. " +
                "The app and the on-phone engine are MIT licensed. The engine is llm.asm by Alexey Fateev, " +
                "with the ARM64 port by Jordan Ritter.",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun beginDownload(
    app: AsmApplication,
    spec: ModelSpec,
    permissionLauncher: androidx.activity.result.ActivityResultLauncher<String>,
) {
    app.settings.modelId = spec.id
    if (Build.VERSION.SDK_INT >= 33) {
        val granted = ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    app.downloads.start(spec)
}

@Composable
private fun BigButton(text: String, color: Color? = null, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = if (color == null) {
            ButtonDefaults.buttonColors()
        } else {
            ButtonDefaults.buttonColors(
                containerColor = color,
                contentColor = androidx.compose.ui.graphics.Color.White,
            )
        },
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}
