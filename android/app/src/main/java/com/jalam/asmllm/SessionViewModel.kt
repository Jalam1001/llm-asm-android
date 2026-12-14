package com.jalam.asmllm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jalam.asmllm.protocol.DoneInfo
import com.jalam.asmllm.protocol.EngineError
import com.jalam.asmllm.protocol.ReadyInfo
import com.jalam.asmllm.protocol.WorkerFrames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

enum class Role { USER, ASSISTANT }

enum class Phase { LOADING, READY, FAILED }

data class ReplyStats(
    val tokens: Int,
    val tokensPerSec: Double?,
    val firstTokenMs: Long?,
)

data class ChatMessage(
    val role: Role,
    val raw: String,
    val complete: Boolean,
    val stats: ReplyStats? = null,
)

data class ChatUi(
    val phase: Phase = Phase.LOADING,
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
    val busy: Boolean = false,
    val banner: String? = null,
    val showThink: Boolean = false,
    val engineLabel: String = "",
    val contextTokens: Int = 0,
    val statusLine: String = "Starting the model. This can take a minute.",
)

class SessionViewModel(app: Application) : AndroidViewModel(app) {
    private val asm = app as AsmApplication
    private val nativeDir = File(app.applicationInfo.nativeLibraryDir)
    private val startMutex = Mutex()
    private var resetNext = true
    @Volatile private var ignoreDone = false
    private var turnStartNs = 0L
    private var firstTokenNs = 0L
    private var streamedTokens = 0

    private val engine = EngineController(
        fastBin = File(nativeDir, "libasmllm.so"),
        portableBin = File(nativeDir, "libasmllm_portable.so"),
        log = asm.engineLog,
        listener = object : EngineController.Listener {
            override fun onReady(info: ReadyInfo) {
                _ui.update {
                    it.copy(
                        phase = Phase.READY,
                        contextTokens = info.context,
                        statusLine = "Ready.",
                    )
                }
            }

            override fun onToken(text: String) {
                if (firstTokenNs == 0L) firstTokenNs = System.nanoTime()
                streamedTokens += 1
                val count = streamedTokens
                _ui.update { state ->
                    val messages = state.messages.toMutableList()
                    val last = messages.lastOrNull()
                    if (last != null && last.role == Role.ASSISTANT) {
                        messages[messages.lastIndex] = last.copy(
                            raw = last.raw + text,
                            stats = ReplyStats(tokens = count, tokensPerSec = null, firstTokenMs = null),
                        )
                    }
                    state.copy(messages = messages)
                }
            }

            override fun onDone(info: DoneInfo) {
                if (ignoreDone) {
                    ignoreDone = false
                    _ui.update { it.copy(busy = false) }
                    return
                }
                val note = noteFor(info)
                val forgot = info.flags and WorkerFrames.DONE_KV_DISCARDED != 0
                if (forgot) resetNext = true
                val stats = replyStats(info)
                _ui.update { state ->
                    val messages = state.messages.toMutableList()
                    val last = messages.lastOrNull()
                    if (last != null && last.role == Role.ASSISTANT) {
                        messages[messages.lastIndex] = last.copy(complete = true, stats = stats)
                    }
                    state.copy(messages = messages, busy = false, banner = note ?: state.banner)
                }
            }

            override fun onEngineError(error: EngineError) {
                _ui.update {
                    it.copy(
                        busy = false,
                        banner = friendlyEngineError(error.code),
                    )
                }
            }

            override fun onUnexpectedExit(code: Int) {
                resetNext = true
                _ui.update {
                    it.copy(
                        phase = Phase.FAILED,
                        busy = false,
                        statusLine = "The model stopped.",
                        banner = "The model stopped unexpectedly. Close other apps and tap Try again.",
                    )
                }
                asm.engineLog.add("Unexpected exit $code.")
            }
        },
    )

    private val _ui = MutableStateFlow(ChatUi(showThink = asm.settings.showThink))
    val ui: StateFlow<ChatUi> = _ui.asStateFlow()
    val engineLog = asm.engineLog.text

    fun ensureEngine() {
        viewModelScope.launch(Dispatchers.IO) {
            startMutex.withLock {
                val spec = Models.byId(asm.settings.modelId)
                val model = asm.modelStore.file(spec)
                if (!asm.modelStore.isReady(spec)) {
                    _ui.update {
                        it.copy(phase = Phase.FAILED, statusLine = "The model is not on this phone yet.")
                    }
                    return@withLock
                }
                val threads = asm.settings.threads
                if (engine.isRunning && engine.modelPath == model.absolutePath && engine.threads == threads) {
                    _ui.update { it.copy(phase = Phase.READY, engineLabel = engine.label) }
                    return@withLock
                }
                _ui.update {
                    it.copy(
                        phase = Phase.LOADING,
                        statusLine = "Starting the model. This can take a minute.",
                        banner = if (it.messages.isNotEmpty()) {
                            "The model is restarting, so it will not remember the messages above."
                        } else {
                            null
                        },
                    )
                }
                resetNext = true
                try {
                    engine.start(model, threads)
                    _ui.update {
                        it.copy(
                            phase = Phase.READY,
                            engineLabel = engine.label,
                            contextTokens = engine.readyInfo?.context ?: it.contextTokens,
                            statusLine = "Ready.",
                        )
                    }
                } catch (e: Exception) {
                    _ui.update {
                        it.copy(
                            phase = Phase.FAILED,
                            statusLine = e.message ?: "The model did not start.",
                            banner = e.message ?: "The model did not start. Details are in Settings.",
                        )
                    }
                }
            }
        }
    }

    fun updateInput(value: String) {
        _ui.update { it.copy(input = value) }
    }

    fun setShowThink(show: Boolean) {
        asm.settings.showThink = show
        _ui.update { it.copy(showThink = show) }
    }

    fun setThreads(count: Int) {
        val next = count.coerceIn(1, 8)
        if (next == asm.settings.threads) return
        asm.settings.threads = next
        asm.engineLog.add("Thread count set to $next.")
        ensureEngine()
    }

    fun send() {
        val state = _ui.value
        val text = state.input.trim()
        if (state.phase != Phase.READY || state.busy) return
        if (text.isEmpty()) {
            _ui.update { it.copy(banner = "Type a message, then tap Send.") }
            return
        }
        if (text.length > 8000) {
            _ui.update { it.copy(banner = "That message is too long. Please shorten it.") }
            return
        }
        val reset = resetNext
        val think = state.showThink
        turnStartNs = System.nanoTime()
        firstTokenNs = 0L
        streamedTokens = 0
        _ui.update {
            it.copy(
                input = "",
                busy = true,
                banner = null,
                messages = it.messages +
                    ChatMessage(Role.USER, text, complete = true) +
                    ChatMessage(Role.ASSISTANT, "", complete = false),
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                engine.send(text, reset = reset, think = think)
                resetNext = false
            } catch (e: Exception) {
                _ui.update { it.copy(busy = false, banner = e.message ?: "Could not send that message.") }
            }
        }
    }

    fun stop() {
        if (!_ui.value.busy) return
        engine.cancel()
    }

    fun newChat() {
        if (_ui.value.busy) {
            ignoreDone = true
            engine.cancel()
        }
        resetNext = true
        _ui.update { it.copy(messages = emptyList(), busy = false, banner = null, input = "") }
    }

    fun clearLog() {
        asm.engineLog.clear()
    }

    fun deleteCurrentModel() {
        val spec = Models.byId(asm.settings.modelId)
        engine.shutdown()
        asm.modelStore.delete(spec)
        resetNext = true
        _ui.update { ChatUi(phase = Phase.FAILED, showThink = asm.settings.showThink, statusLine = "Model removed.") }
    }

    override fun onCleared() {
        engine.shutdown()
        super.onCleared()
    }

    private fun replyStats(info: DoneInfo): ReplyStats {
        val tokens = if (info.generatedTokens > 0) info.generatedTokens else streamedTokens
        val perSec = if (info.decodeNs > 0L && tokens > 0) {
            tokens.toDouble() / (info.decodeNs.toDouble() / 1_000_000_000.0)
        } else {
            null
        }
        val firstMs = if (firstTokenNs > turnStartNs && turnStartNs > 0L) {
            (firstTokenNs - turnStartNs) / 1_000_000L
        } else if (info.prefillNs > 0L) {
            info.prefillNs / 1_000_000L
        } else {
            null
        }
        return ReplyStats(tokens = tokens, tokensPerSec = perSec, firstTokenMs = firstMs)
    }

    private fun noteFor(info: DoneInfo): String? {
        if (info.flags and WorkerFrames.DONE_KV_DISCARDED != 0) {
            return "Stopped before the reply started, so the model forgot this chat. " +
                "The messages are still on screen. Tap New chat, or send a message to start fresh."
        }
        if (info.flags and WorkerFrames.DONE_CONTEXT_RESET != 0 && _ui.value.messages.size > 2) {
            return "This chat got too long, so the model started this reply without the earlier messages."
        }
        return when (info.stopReason) {
            WorkerFrames.STOP_MAX_TOKENS ->
                "The reply reached its length limit. Send another message to continue."
            WorkerFrames.STOP_CONTEXT ->
                "This chat is as long as the phone can hold. Tap New chat."
            WorkerFrames.STOP_CANCELLED -> "Stopped."
            WorkerFrames.STOP_ERROR ->
                "The reply stopped because of an error. Details are in Settings."
            else -> null
        }
    }

    private fun friendlyEngineError(code: Int): String = when (code) {
        8 -> "That message is too long for the model. Please send a shorter one."
        9 -> "Type a message, then tap Send."
        7 -> "The model could not read that message."
        else -> "The model hit a problem and did not finish. You can try again. Details are in Settings."
    }
}
