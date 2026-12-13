package com.jalam.asmllm.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class ProtocolTest {
    @Test
    fun chatGenerateRoundTrip() {
        val frame = WorkerFrames.chatGenerate(
            text = "Hello",
            maxTokens = 32,
            temperature = 0.6f,
            topP = 0.95f,
            seed = 7L,
            reset = true,
            think = false,
        )
        val input = ByteArrayInputStream(frame)
        val read = FrameReader(input).read()!!
        assertEquals(WorkerFrames.GENERATE, read.type)
        val b = ByteBuffer.wrap(read.payload).order(ByteOrder.LITTLE_ENDIAN)
        val flags = b.int
        assertEquals(WorkerFrames.FLAG_RESET or WorkerFrames.FLAG_SEED, flags)
        assertEquals(32, b.int)
        assertEquals(0.6f, b.float, 0f)
        assertEquals(0.95f, b.float, 0f)
        assertEquals(7L, b.long)
        assertEquals(1, b.int)
        assertEquals(0, b.int)
        assertEquals(WorkerFrames.SEG_CHAT, b.int)
        assertEquals(5, b.int)
        val text = ByteArray(5)
        b.get(text)
        assertEquals("Hello", String(text, StandardCharsets.UTF_8))
        assertFalse(b.hasRemaining())
        assertNull(FrameReader(ByteArrayInputStream(ByteArray(0))).read())
    }

    @Test
    fun thinkFlagAndZeroSeed() {
        val frame = WorkerFrames.chatGenerate("A", 8, 0f, 1f, 0L, reset = false, think = true)
        val read = FrameReader(ByteArrayInputStream(frame)).read()!!
        val b = ByteBuffer.wrap(read.payload).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(WorkerFrames.FLAG_THINK or WorkerFrames.FLAG_SEED, b.int)
        b.int
        b.float
        b.float
        assertEquals(1L, b.long)
    }

    @Test
    fun cancelIsEmptyFrame() {
        val frame = WorkerFrames.cancel()
        assertEquals(8, frame.size)
        val read = FrameReader(ByteArrayInputStream(frame)).read()!!
        assertEquals(WorkerFrames.CANCEL, read.type)
        assertEquals(0, read.payload.size)
    }

    @Test
    fun readyTokenDoneError() {
        val ready = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
        listOf(1, 151936, 2048, 8192, 8192, 151645, 151643, 4, 4).forEach { ready.putInt(it) }
        val info = WorkerFrames.parseReady(ready.array())
        assertEquals(2048, info.context)
        assertEquals(4, info.threads)
        assertEquals(4, info.pool)

        val tokenPayload = ByteBuffer.allocate(8 + 2).order(ByteOrder.LITTLE_ENDIAN)
        tokenPayload.putInt(42)
        tokenPayload.putInt(2)
        tokenPayload.put(byteArrayOf(0xC3.toByte(), 0xA9.toByte()))
        val piece = WorkerFrames.parseToken(tokenPayload.array())
        assertEquals(42, piece.id)
        assertArrayEquals(byteArrayOf(0xC3.toByte(), 0xA9.toByte()), piece.bytes)

        val done = ByteBuffer.allocate(40).order(ByteOrder.LITTLE_ENDIAN)
        done.putInt(WorkerFrames.STOP_CANCELLED)
        done.putInt(WorkerFrames.DONE_KV_DISCARDED)
        done.putInt(3)
        done.putInt(0)
        done.putLong(10L)
        done.putLong(0L)
        done.putInt(0)
        done.putInt(2048)
        val parsed = WorkerFrames.parseDone(done.array())
        assertEquals(WorkerFrames.STOP_CANCELLED, parsed.stopReason)
        assertEquals(WorkerFrames.DONE_KV_DISCARDED, parsed.flags)

        val errText = "prompt too long".toByteArray(StandardCharsets.US_ASCII)
        val err = ByteBuffer.allocate(8 + errText.size).order(ByteOrder.LITTLE_ENDIAN)
        err.putInt(8)
        err.putInt(errText.size)
        err.put(errText)
        assertEquals("prompt too long", WorkerFrames.parseError(err.array()).message)
        assertEquals(8, WorkerFrames.parseError(err.array()).code)
    }

    @Test
    fun twoFramesInOneStream() {
        val bytes = WorkerFrames.cancel() + WorkerFrames.cancel()
        val reader = FrameReader(ByteArrayInputStream(bytes))
        assertEquals(WorkerFrames.CANCEL, reader.read()!!.type)
        assertEquals(WorkerFrames.CANCEL, reader.read()!!.type)
        assertNull(reader.read())
    }

    @Test
    fun cpuProbeChoice() {
        assertTrue(prefersFastEngine(0))
        assertFalse(prefersFastEngine(EXIT_CPU_FEATURE))
        assertFalse(prefersFastEngine(1))
    }

    @Test
    fun thinkFilterHidesBlockAndKeepsAnswer() {
        val view = ThinkFilter.split("<think>\nsecret\n</think>\n\nThe answer is 4.", complete = true)
        assertEquals("The answer is 4.", view.answer)
        assertEquals("\nsecret\n", view.reasoning)
        assertFalse(view.stillThinking)
        assertTrue(view.hadThinkBlock)
    }

    @Test
    fun thinkFilterSplitAcrossPushes() {
        val filter = ThinkFilter()
        filter.push("<thi")
        assertEquals("", filter.view().answer)
        filter.push("nk>ab</thi")
        assertTrue(filter.view().stillThinking)
        assertEquals("ab", filter.view().reasoning)
        filter.push("nk>\nHi")
        filter.finish()
        val view = filter.view()
        assertEquals("Hi", view.answer)
        assertEquals("ab", view.reasoning)
        assertFalse(view.stillThinking)
    }

    @Test
    fun plainTextHasNoReasoning() {
        val view = ThinkFilter.split("Hello there", complete = true)
        assertEquals("Hello there", view.answer)
        assertEquals("", view.reasoning)
        assertFalse(view.hadThinkBlock)
    }

    @Test
    fun unfinishedThinkStaysHiddenUntilClose() {
        val streaming = ThinkFilter.split("<think>still going", complete = false)
        assertEquals("", streaming.answer)
        assertTrue(streaming.stillThinking)
        assertTrue(streaming.reasoning.contains("still going"))
        val done = ThinkFilter.split("<think>still going", complete = true)
        assertTrue(done.reasoning.contains("still going"))
        assertEquals("", done.answer)
    }

    @Test
    fun angleBracketThatIsNotATagIsKept() {
        val view = ThinkFilter.split("1 < 2 and 3 > 1", complete = true)
        assertEquals("1 < 2 and 3 > 1", view.answer)
    }

    @Test
    fun utf8SplitAcrossTokens() {
        val asm = Utf8Assembler()
        assertEquals("", asm.push(byteArrayOf(0xC3.toByte())))
        assertEquals("é", asm.push(byteArrayOf(0xA9.toByte())))
        val emoji = byteArrayOf(0xF0.toByte(), 0x9F.toByte(), 0x98.toByte(), 0x80.toByte())
        val again = Utf8Assembler()
        assertEquals("", again.push(emoji.copyOfRange(0, 2)))
        assertEquals("😀", again.push(emoji.copyOfRange(2, 4)))
        val bad = Utf8Assembler()
        assertEquals("\uFFFD", bad.push(byteArrayOf(0xFF.toByte())))
        assertEquals("A", bad.push(byteArrayOf('A'.code.toByte())))
        val cut = Utf8Assembler()
        cut.push(byteArrayOf(0xC3.toByte()))
        assertEquals("\uFFFD", cut.finish())
    }

    @Test
    fun modelFileChecks() {
        assertTrue(ModelChecks.isGguf(byteArrayOf('G'.code.toByte(), 'G'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte())))
        assertFalse(ModelChecks.isGguf("HTML".toByteArray()))
        assertEquals(639446688L, ModelChecks.contentRangeTotal("bytes 100-200/639446688"))
        assertNull(ModelChecks.contentRangeTotal("bytes 0-1/*"))
        assertNull(ModelChecks.contentRangeTotal(null))
        assertEquals(ResumeMode.START, ModelChecks.resumeMode(0, 200))
        assertEquals(ResumeMode.APPEND, ModelChecks.resumeMode(50, 206))
        assertEquals(ResumeMode.RESTART, ModelChecks.resumeMode(50, 200))
        assertEquals("639 MB", ModelChecks.formatMegabytes(639446688L))
    }
}
