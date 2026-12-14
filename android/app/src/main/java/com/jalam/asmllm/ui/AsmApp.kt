package com.jalam.asmllm.ui

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jalam.asmllm.AsmApplication
import com.jalam.asmllm.Models
import com.jalam.asmllm.SessionViewModel
import androidx.compose.ui.platform.LocalContext

private enum class Screen { Setup, Chat, Settings }

@Composable
fun AsmApp(vm: SessionViewModel = viewModel()) {
    val app = LocalContext.current.applicationContext as AsmApplication
    if (Build.SUPPORTED_ABIS.none { it == "arm64-v8a" }) {
        Box(Modifier.fillMaxSize().padding(24.dp)) {
            Text(
                "Asm Chat only runs on an ARM64 phone, such as a Samsung Galaxy S26.",
                fontSize = 22.sp,
                lineHeight = 32.sp,
            )
        }
        return
    }
    val ready = app.modelStore.isReady(Models.byId(app.settings.modelId))
    var screen by rememberSaveable { mutableStateOf(if (ready) Screen.Chat.name else Screen.Setup.name) }
    val state by vm.ui.collectAsState()

    when (Screen.valueOf(screen)) {
        Screen.Setup -> SetupScreen(
            onStartChat = { screen = Screen.Chat.name },
        )
        Screen.Chat -> {
            LaunchedEffect(app.settings.modelId, app.settings.threads) {
                vm.ensureEngine()
            }
            ChatScreen(vm, state, onSettings = { screen = Screen.Settings.name })
        }
        Screen.Settings -> SettingsScreen(
            vm = vm,
            state = state,
            onBack = { screen = Screen.Chat.name },
            onChangeModel = { screen = Screen.Setup.name },
            onModelDeleted = { screen = Screen.Setup.name },
        )
    }
}
