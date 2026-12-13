package com.jalam.asmllm.protocol

import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Framed stdin/stdout protocol of `asm-llm --worker`.
 * Integers are little-endian. See aarch64/DESIGN.md, "Worker mode".
 */
object WorkerFrames {
    const val VERSION = 1
    const val GENERATE = 0x01
    const val CANCEL = 0x02
    const val READY = 0x81
    const val TOKEN = 0x82
    const val DONE = 0x83
    const val ERROR = 0x84

    const val SEG_CHAT = 3

    const val FLAG_RESET = 1
    const val FLAG_THINK = 2
    const val FLAG_SEED = 4

    const val STOP_EOS = 1
    const val STOP_MAX_TOKENS = 2
    const val STOP_CONTEXT = 3
    const val STOP_CANCELLED = 4
    const val STOP_ERROR = 5

    const val DONE_CONTEXT_RESET = 1
    const val DONE_KV_DISCARDED = 2

    /** Largest payload the engine sends (HIDDEN is the outlier; chat stays far below). */
    const val MAX_INCOMING = 65_536

    fun cancel(): ByteArray = header(CANCEL, ByteArray(0))

    fun chatGenerate(
        text: String,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        seed: Long,
        reset: Boolean,
        think: Boolean,
    ): ByteArray {
        val textBytes = text.toByteArray(StandardCharsets.UTF_8)
        if (textBytes.size > 900_000) {
            throw ProtocolException("message is too long")
        }
        var flags = FLAG_SEED
        if (reset) flags = flags or FLAG_RESET
        if (think) flags = flags or FLAG_THINK
        val seedBits = if (seed == 0L) 1L else seed
        val payload = ByteBuffer.allocate(32 + 8 + textBytes.size).order(ByteOrder.LITTLE_ENDIAN)
        payload.putInt(flags)
        payload.putInt(maxTokens)
        payload.putFloat(temperature)
        payload.putFloat(topP)
        payload.putLong(seedBits)
        payload.putInt(1)
        payload.putInt(0)
        payload.putInt(SEG_CHAT)
        payload.putInt(textBytes.size)
        payload.put(textBytes)
        return header(GENERATE, payload.array())
    }

    fun header(type: Int, payload: ByteArray): ByteArray {
        val out = ByteBuffer.allocate(8 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(payload.size)
        out.put(VERSION.toByte())
        out.put(type.toByte())
        out.putShort(0)
        out.put(payload)
        return out.array()
    }

    fun parseReady(payload: ByteArray): ReadyInfo {
        if (payload.size < 36) throw ProtocolException("READY payload is ${payload.size} bytes")
        val b = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        return ReadyInfo(
            version = b.int,
            vocab = b.int,
            context = b.int,
            maxPrompt = b.int,
            maxGen = b.int,
            eos1 = b.int,
            eos2 = b.int,
            threads = b.int,
            pool = b.int,
        )
    }

    fun parseToken(payload: ByteArray): TokenPiece {
        if (payload.size < 8) throw ProtocolException("TOKEN payload is ${payload.size} bytes")
        val b = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        val id = b.int
        val n = b.int
        if (n < 0 || 8 + n > payload.size) throw ProtocolException("TOKEN byte count $n")
        val bytes = ByteArray(n)
        b.get(bytes)
        return TokenPiece(id, bytes)
    }

    fun parseDone(payload: ByteArray): DoneInfo {
        if (payload.size < 40) throw ProtocolException("DONE payload is ${payload.size} bytes")
        val b = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        return DoneInfo(
            stopReason = b.int,
            flags = b.int,
            promptTokens = b.int,
            generatedTokens = b.int,
            prefillNs = b.long,
            decodeNs = b.long,
            kvPosition = b.int,
            contextLength = b.int,
        )
    }

    fun parseError(payload: ByteArray): EngineError {
        if (payload.size < 8) throw ProtocolException("ERROR payload is ${payload.size} bytes")
        val b = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        val code = b.int
        val n = b.int
        if (n < 0 || 8 + n > payload.size) throw ProtocolException("ERROR byte count $n")
        val msg = ByteArray(n)
        b.get(msg)
        return EngineError(code, String(msg, StandardCharsets.US_ASCII))
    }
}

class FrameReader(private val input: InputStream) {
    fun read(): Frame? {
        val header = ByteArray(8)
        var off = 0
        while (off < 8) {
            val n = input.read(header, off, 8 - off)
            if (n < 0) {
                if (off == 0) return null
                throw EOFException("truncated frame header")
            }
            off += n
        }
        val b = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val length = b.int
        val version = b.get().toInt() and 0xff
        val type = b.get().toInt() and 0xff
        val reserved = b.short.toInt() and 0xffff
        if (version != WorkerFrames.VERSION) throw ProtocolException("bad version $version")
        if (reserved != 0) throw ProtocolException("reserved field $reserved")
        if (length < 0 || length > WorkerFrames.MAX_INCOMING) {
            throw ProtocolException("bad frame length $length")
        }
        val payload = readFully(length)
        return Frame(type, payload)
    }

    private fun readFully(n: Int): ByteArray {
        if (n == 0) return ByteArray(0)
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = input.read(buf, off, n - off)
            if (r < 0) throw EOFException("truncated frame")
            off += r
        }
        return buf
    }
}

data class Frame(val type: Int, val payload: ByteArray)

data class ReadyInfo(
    val version: Int,
    val vocab: Int,
    val context: Int,
    val maxPrompt: Int,
    val maxGen: Int,
    val eos1: Int,
    val eos2: Int,
    val threads: Int,
    val pool: Int,
)

data class TokenPiece(val id: Int, val bytes: ByteArray)

data class DoneInfo(
    val stopReason: Int,
    val flags: Int,
    val promptTokens: Int,
    val generatedTokens: Int,
    val prefillNs: Long,
    val decodeNs: Long,
    val kvPosition: Int,
    val contextLength: Int,
)

data class EngineError(val code: Int, val message: String)

class ProtocolException(message: String) : Exception(message)

/** Exit status the engine uses when the CPU is missing a required feature. */
const val EXIT_CPU_FEATURE = 4

fun prefersFastEngine(probeExitCode: Int): Boolean = probeExitCode == 0
