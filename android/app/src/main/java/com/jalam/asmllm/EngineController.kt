package com.jalam.asmllm

import com.jalam.asmllm.protocol.DoneInfo
import com.jalam.asmllm.protocol.EXIT_CPU_FEATURE
import com.jalam.asmllm.protocol.EngineError
import com.jalam.asmllm.protocol.FrameReader
import com.jalam.asmllm.protocol.ReadyInfo
import com.jalam.asmllm.protocol.Utf8Assembler
import com.jalam.asmllm.protocol.WorkerFrames
import java.io.File
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

class EngineStartException(message: String) : Exception(message)

/**
 * Runs the packaged asm-llm binary from nativeLibraryDir.
 * The fast build is tried first. If it exits 4 (CPU feature check), the
 * ARMv8.0 build is used instead.
 */
class EngineController(
    private val fastBin: File,
    private val portableBin: File,
    private val log: EngineLog,
    private val listener: Listener,
) {
    interface Listener {
        fun onReady(info: ReadyInfo)
        fun onToken(text: String)
        fun onDone(info: DoneInfo)
        fun onEngineError(error: EngineError)
        fun onUnexpectedExit(code: Int)
    }

    @Volatile var label: String = ""
        private set

    @Volatile var modelPath: String = ""
        private set

    @Volatile var threads: Int = 0
        private set

    @Volatile var readyInfo: ReadyInfo? = null
        private set

    val isRunning: Boolean
        get() = process?.isAlive == true && readyInfo != null

    private val life = Any()
    private val writeLock = Any()
    private val utf8Lock = Any()
    private val generation = AtomicInteger(0)
    private var process: Process? = null
    private var stdin: OutputStream? = null
    private var utf8 = Utf8Assembler()
    @Volatile private var shuttingDown = false

    fun start(model: File, threadCount: Int) {
        if (!model.isFile) {
            throw EngineStartException("The model file is missing. Download it again.")
        }
        var binary = chooseBinary()
        var attempt = 0
        while (true) {
            attempt++
            val outcome = runUntilReady(binary, model, threadCount.coerceIn(1, 8))
            if (outcome.ready) {
                modelPath = model.absolutePath
                threads = threadCount.coerceIn(1, 8)
                return
            }
            val canFallBack = outcome.exitCode == EXIT_CPU_FEATURE &&
                binary.absolutePath != portableBin.absolutePath &&
                portableBin.isFile &&
                attempt < 3
            if (canFallBack) {
                log.add("Faster engine refused this processor. Starting the compatible engine.")
                label = "compatible"
                binary = portableBin
                continue
            }
            throw EngineStartException(outcome.message)
        }
    }

    fun send(text: String, reset: Boolean, think: Boolean) {
        val out = stdin ?: throw EngineStartException("The model is not running.")
        synchronized(utf8Lock) { utf8.reset() }
        val frame = WorkerFrames.chatGenerate(
            text = text,
            maxTokens = 768,
            temperature = 0.6f,
            topP = 0.95f,
            seed = Random.nextLong(),
            reset = reset,
            think = think,
        )
        synchronized(writeLock) {
            out.write(frame)
            out.flush()
        }
    }

    fun cancel() {
        val out = stdin ?: return
        try {
            synchronized(writeLock) {
                out.write(WorkerFrames.cancel())
                out.flush()
            }
        } catch (e: Exception) {
            log.add("Could not ask the model to stop: ${e.message}")
        }
    }

    fun shutdown() {
        shuttingDown = true
        synchronized(life) { destroyCurrent() }
    }

    private fun chooseBinary(): File {
        fastBin.setExecutable(true, false)
        portableBin.setExecutable(true, false)
        if (fastBin.isFile) {
            val code = probe(fastBin)
            if (code == 0) {
                label = "faster"
                return fastBin
            }
            log.add("Faster engine is not usable on this processor (exit $code).")
        } else {
            log.add("Faster engine file is missing from the app.")
        }
        if (!portableBin.isFile) {
            throw EngineStartException("The engine is missing from the app. Install the APK again.")
        }
        val code = probe(portableBin)
        if (code != 0) {
            throw EngineStartException(
                "This phone cannot run the engine (exit $code). Details are in Settings.",
            )
        }
        label = "compatible"
        log.add("Using the compatible engine.")
        return portableBin
    }

    private fun probe(bin: File): Int {
        val proc = try {
            ProcessBuilder(bin.absolutePath, "--cpu-info").start()
        } catch (e: Exception) {
            log.add("Could not start ${bin.name}: ${e.message}")
            return -1
        }
        val out = java.io.ByteArrayOutputStream()
        val err = java.io.ByteArrayOutputStream()
        val stdoutThread = Thread { proc.inputStream.copyTo(out) }
        val stderrThread = Thread { proc.errorStream.copyTo(err) }
        stdoutThread.start()
        stderrThread.start()
        val finished = proc.waitFor(15, TimeUnit.SECONDS)
        if (!finished) {
            proc.destroyForcibly()
            log.add("Processor check timed out (${bin.name}).")
            return -1
        }
        stdoutThread.join(1000)
        stderrThread.join(1000)
        val stdout = out.toString(Charsets.UTF_8.name()).trim()
        val stderr = err.toString(Charsets.UTF_8.name()).trim()
        if (stdout.isNotEmpty()) log.add(stdout)
        if (stderr.isNotEmpty()) log.add(stderr)
        return proc.exitValue()
    }

    private fun runUntilReady(bin: File, model: File, threadCount: Int): Outcome {
        val latch = CountDownLatch(1)
        val holder = StartHolder()
        val gen = generation.incrementAndGet()
        synchronized(life) {
            destroyCurrent()
            shuttingDown = false
            val proc = try {
                ProcessBuilder(
                    bin.absolutePath,
                    "-m",
                    model.absolutePath,
                    "-t",
                    threadCount.toString(),
                    "-c",
                    "2048",
                    "--worker",
                ).apply { directory(model.parentFile) }.start()
            } catch (e: Exception) {
                return Outcome(
                    ready = false,
                    exitCode = null,
                    message = "Android would not start the engine. ${e.message ?: "Permission was denied."}",
                )
            }
            process = proc
            stdin = proc.outputStream
            synchronized(utf8Lock) { utf8 = Utf8Assembler() }
            Thread({ drainStderr(proc) }, "asm-llm-stderr").apply { isDaemon = true }.start()
            Thread({ readStdout(proc, gen, holder, latch) }, "asm-llm-stdout").apply { isDaemon = true }.start()
        }
        if (!latch.await(180, TimeUnit.SECONDS)) {
            synchronized(life) { destroyCurrent() }
            return Outcome(
                ready = false,
                exitCode = null,
                message = "The model is taking too long to load. Close other apps and tap Try again.",
            )
        }
        if (!holder.ready) {
            synchronized(life) { destroyCurrent() }
            val code = holder.exitCode
            val why = when (code) {
                EXIT_CPU_FEATURE -> "This processor cannot run that engine."
                2 -> "The model file could not be loaded. Delete it in Settings and download it again."
                else -> holder.failure
                    ?: "The model stopped before it was ready (exit ${code ?: "unknown"}). Details are in Settings."
            }
            return Outcome(false, code, why)
        }
        log.add("Model is ready (${label} engine, $threadCount threads, context ${readyInfo?.context ?: "?"} ).")
        return Outcome(true, null, "")
    }

    private fun readStdout(proc: Process, gen: Int, holder: StartHolder, latch: CountDownLatch) {
        try {
            val reader = FrameReader(proc.inputStream)
            while (true) {
                val frame = reader.read() ?: break
                if (gen != generation.get()) return
                when (frame.type) {
                    WorkerFrames.READY -> {
                        val info = WorkerFrames.parseReady(frame.payload)
                        readyInfo = info
                        holder.ready = true
                        latch.countDown()
                        listener.onReady(info)
                    }
                    WorkerFrames.TOKEN -> {
                        val piece = WorkerFrames.parseToken(frame.payload)
                        val text = synchronized(utf8Lock) { utf8.push(piece.bytes) }
                        if (text.isNotEmpty()) listener.onToken(text)
                    }
                    WorkerFrames.DONE -> {
                        val tail = synchronized(utf8Lock) { utf8.finish() }
                        if (tail.isNotEmpty()) listener.onToken(tail)
                        listener.onDone(WorkerFrames.parseDone(frame.payload))
                    }
                    WorkerFrames.ERROR -> {
                        val err = WorkerFrames.parseError(frame.payload)
                        log.add("Engine error ${err.code}: ${err.message}")
                        listener.onEngineError(err)
                    }
                    else -> log.add("Ignored engine frame type ${frame.type}.")
                }
            }
        } catch (e: Exception) {
            if (gen == generation.get() && !shuttingDown) {
                log.add("Engine connection failed: ${e.message}")
                holder.failure = e.message
            }
        }
        val code = try {
            proc.waitFor()
        } catch (_: Exception) {
            -1
        }
        holder.exitCode = code
        if (!holder.ready) latch.countDown()
        if (gen == generation.get() && holder.ready && !shuttingDown) {
            log.add("Engine exited ($code).")
            readyInfo = null
            listener.onUnexpectedExit(code)
        }
    }

    private fun drainStderr(proc: Process) {
        try {
            val buf = ByteArray(2048)
            val stream = proc.errorStream
            while (true) {
                val n = stream.read(buf)
                if (n < 0) break
                log.add(String(buf, 0, n, Charsets.UTF_8))
            }
        } catch (_: Exception) {
        }
    }

    private fun destroyCurrent() {
        val proc = process ?: return
        try {
            stdin?.close()
        } catch (_: Exception) {
        }
        proc.destroy()
        if (!proc.waitFor(2, TimeUnit.SECONDS)) proc.destroyForcibly()
        process = null
        stdin = null
        readyInfo = null
    }

    private class StartHolder {
        @Volatile var ready: Boolean = false
        @Volatile var exitCode: Int? = null
        @Volatile var failure: String? = null
    }

    private class Outcome(val ready: Boolean, val exitCode: Int?, val message: String)
}
