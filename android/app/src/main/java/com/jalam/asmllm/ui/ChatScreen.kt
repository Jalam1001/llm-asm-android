package com.jalam.asmllm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jalam.asmllm.ChatMessage
import com.jalam.asmllm.ChatUi
import com.jalam.asmllm.Phase
import com.jalam.asmllm.Role
import com.jalam.asmllm.SessionViewModel
import com.jalam.asmllm.protocol.ThinkFilter

@Composable
fun ChatScreen(vm: SessionViewModel, state: ChatUi, onSettings: () -> Unit) {
    var confirmNew by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.raw) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Asm Chat", style = MaterialTheme.typography.headlineMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                BigTextButton("New chat") { confirmNew = true }
                BigTextButton("Settings", onSettings)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text("Show reasoning", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = state.showThink, onCheckedChange = vm::setShowThink)
            }
            Text(
                "Off by default. When on, the model thinks before it answers, and you can read that part.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF333333),
            )
        }

        state.banner?.let { banner ->
            Text(
                banner,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFFFF8E1))
                    .padding(16.dp),
                fontSize = 20.sp,
                lineHeight = 28.sp,
                color = Color(0xFF1A1A1A),
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when (state.phase) {
                Phase.LOADING -> LoadingPane(state.statusLine)
                Phase.FAILED -> FailedPane(state.statusLine) { vm.ensureEngine() }
                Phase.READY -> {
                    if (state.messages.isEmpty()) {
                        Text(
                            "Type a message below. The answer is written on this phone.",
                            modifier = Modifier.padding(20.dp),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(state.messages) { index, message ->
                                MessageBubble(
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

        if (state.phase == Phase.READY) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                OutlinedTextField(
                    value = state.input,
                    onValueChange = vm::updateInput,
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.bodyLarge,
                    placeholder = { Text("Your message", fontSize = 20.sp) },
                    minLines = 1,
                    maxLines = 6,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(onSend = { if (!state.busy) vm.send() }),
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { if (state.busy) vm.stop() else vm.send() },
                    modifier = Modifier.heightIn(min = 64.dp),
                    colors = if (state.busy) {
                        ButtonDefaults.buttonColors(containerColor = Color(0xFFB71C1C))
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                ) {
                    Text(if (state.busy) "Stop" else "Send", fontSize = 20.sp)
                }
            }
        }
    }

    if (confirmNew) {
        AlertDialog(
            onDismissRequest = { confirmNew = false },
            title = { Text("Start a new chat?", fontSize = 26.sp) },
            text = { Text("The messages on screen will be cleared.", fontSize = 20.sp) },
            confirmButton = {
                TextButton(onClick = {
                    confirmNew = false
                    vm.newChat()
                }) { Text("New chat", fontSize = 20.sp) }
            },
            dismissButton = {
                TextButton(onClick = { confirmNew = false }) { Text("Keep this chat", fontSize = 20.sp) }
            },
        )
    }
}

@Composable
private fun LoadingPane(text: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(64.dp), strokeWidth = 6.dp)
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 24.dp))
    }
}

@Composable
private fun FailedPane(text: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
        Button(
            onClick = onRetry,
            modifier = Modifier
                .padding(top = 20.dp)
                .heightIn(min = 64.dp),
        ) { Text("Try again", fontSize = 22.sp) }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, showThink: Boolean, waiting: Boolean) {
    val mine = message.role == Role.USER
    val view = if (mine) null else ThinkFilter.split(message.raw, complete = message.complete || !waiting)
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .background(if (mine) Color(0xFFE3F2FD) else Color(0xFFF5F5F5), shape)
                .border(1.dp, if (mine) Color(0xFF90CAF9) else Color(0xFFBDBDBD), shape)
                .padding(16.dp),
        ) {
            if (mine) {
                Text(message.raw, fontSize = 22.sp, lineHeight = 32.sp, color = Color(0xFF1A1A1A))
            } else {
                val answer = view?.answer.orEmpty()
                val reasoning = view?.reasoning.orEmpty()
                if (showThink && reasoning.isNotBlank()) {
                    Text("Reasoning", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color(0xFF424242))
                    Text(reasoning.trim(), fontSize = 18.sp, lineHeight = 26.sp, color = Color(0xFF424242))
                    Spacer(Modifier.heightIn(min = 8.dp))
                }
                when {
                    answer.isNotBlank() -> Text(answer, fontSize = 22.sp, lineHeight = 32.sp, color = Color(0xFF1A1A1A))
                    waiting && view?.stillThinking == true && !showThink ->
                        Text("Thinking…", fontSize = 22.sp, color = Color(0xFF424242))
                    waiting -> Text("Working on a reply…", fontSize = 22.sp, color = Color(0xFF424242))
                    else -> Text("No reply.", fontSize = 22.sp, color = Color(0xFF424242))
                }
            }
        }
    }
}

@Composable
private fun BigTextButton(text: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.heightIn(min = 56.dp)) {
        Text(text, fontSize = 18.sp)
    }
}
