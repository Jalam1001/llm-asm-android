package com.jalam.asmllm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.jalam.asmllm.ChatMessage
import com.jalam.asmllm.ChatUi
import com.jalam.asmllm.Phase
import com.jalam.asmllm.ReplyStats
import com.jalam.asmllm.Role
import com.jalam.asmllm.SessionViewModel
import com.jalam.asmllm.protocol.ThinkFilter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: SessionViewModel, state: ChatUi, onSettings: () -> Unit) {
    var confirmNew by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.raw) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Scaffold(
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Asm Chat", style = MaterialTheme.typography.titleLarge) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background,
                    titleContentColor = colors.onBackground,
                ),
                actions = {
                    IconButton(onClick = { confirmNew = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "New chat")
                    }
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Filled.Menu, contentDescription = "Settings")
                    }
                },
            )
        },
        bottomBar = {
            if (state.phase == Phase.READY) {
                Column(
                    Modifier
                        .navigationBarsPadding()
                        .imePadding(),
                ) {
                    ChatComposer(
                        value = state.input,
                        busy = state.busy,
                        onChange = vm::updateInput,
                        onSend = vm::send,
                        onStop = vm::stop,
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            state.banner?.let { banner ->
                Text(
                    banner,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceContainer)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                )
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (state.phase) {
                    Phase.LOADING -> LoadingPane(state.statusLine)
                    Phase.FAILED -> FailedPane(state.statusLine) { vm.ensureEngine() }
                    Phase.READY -> {
                        if (state.messages.isEmpty()) {
                            Text(
                                "Ask anything. The answer is written on this phone.",
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(28.dp),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurfaceVariant,
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                itemsIndexed(state.messages) { index, message ->
                                    MessageRow(
                                        message = message,
                                        showThink = state.showThink,
                                        waiting = state.busy && index == state.messages.lastIndex,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmNew) {
        AlertDialog(
            onDismissRequest = { confirmNew = false },
            title = { Text("Start a new chat?") },
            text = { Text("The messages on screen will be cleared.", style = MaterialTheme.typography.bodyLarge) },
            confirmButton = {
                TextButton(onClick = {
                    confirmNew = false
                    vm.newChat()
                }) { Text("New chat") }
            },
            dismissButton = {
                TextButton(onClick = { confirmNew = false }) { Text("Keep this chat") }
            },
        )
    }
}

@Composable
private fun ChatComposer(
    value: String,
    busy: Boolean,
    onChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.background) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(28.dp),
                color = colors.surfaceContainerHigh,
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(onSend = { if (!busy) onSend() }),
                    maxLines = 6,
                    decorationBox = { inner ->
                        Box {
                            if (value.isEmpty()) {
                                Text(
                                    "Message",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            inner()
                        }
                    },
                )
            }
            FilledIconButton(
                onClick = { if (busy) onStop() else onSend() },
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(56.dp),
            ) {
                Icon(
                    imageVector = if (busy) Icons.Filled.Close else Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = if (busy) "Stop" else "Send",
                )
            }
        }
    }
}

@Composable
private fun MessageRow(message: ChatMessage, showThink: Boolean, waiting: Boolean) {
    val colors = MaterialTheme.colorScheme
    if (message.role == Role.USER) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.primary,
                modifier = Modifier.widthIn(max = 320.dp),
            ) {
                Text(
                    message.raw,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onPrimary,
                )
            }
        }
        return
    }
    val view = ThinkFilter.split(message.raw, complete = message.complete || !waiting)
    Column(modifier = Modifier.fillMaxWidth()) {
        val answer = view.answer
        val reasoning = view.reasoning
        if (showThink && reasoning.isNotBlank()) {
            Text(
                "Reasoning",
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceVariant,
            )
            Text(
                reasoning.trim(),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        when {
            answer.isNotBlank() -> MarkdownText(answer)
            waiting && view.stillThinking && !showThink ->
                Text("Thinking…", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
            waiting ->
                Text("Writing…", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
            else ->
                Text("No reply.", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
        }
        message.stats?.let { stats ->
            if (message.complete && stats.tokens > 0) {
                Text(
                    formatStats(stats),
                    modifier = Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun formatStats(stats: ReplyStats): String {
    val bits = mutableListOf<String>()
    bits += if (stats.tokens == 1) "1 token" else "${stats.tokens} tokens"
    stats.tokensPerSec?.let { bits += String.format(Locale.US, "%.1f tokens/sec", it) }
    stats.firstTokenMs?.let { ms ->
        bits += String.format(Locale.US, "first word in %.1f s", ms / 1000.0)
    }
    return bits.joinToString(" · ")
}

@Composable
private fun LoadingPane(text: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(56.dp), strokeWidth = 5.dp)
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 24.dp))
    }
}

@Composable
private fun FailedPane(text: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
        Button(onClick = onRetry, modifier = Modifier.padding(top = 20.dp)) {
            Text("Try again")
        }
    }
}
