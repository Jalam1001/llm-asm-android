package com.jalam.asmllm

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Plain-text log of engine probes, stderr, and protocol errors. Capped. */
class EngineLog {
    private val buffer = StringBuilder()
    private val lock = Any()
    private val _text = MutableStateFlow("")
    val text: StateFlow<String> = _text.asStateFlow()

    fun add(line: String) {
        if (line.isEmpty()) return
        synchronized(lock) {
            buffer.append(line)
            if (!line.endsWith("\n")) buffer.append('\n')
            if (buffer.length > MAX) {
                buffer.delete(0, buffer.length - KEEP)
            }
            _text.value = buffer.toString()
        }
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _text.value = ""
        }
    }

    companion object {
        private const val MAX = 64_000
        private const val KEEP = 48_000
    }
}
