package com.jalam.asmllm

import com.jalam.asmllm.protocol.ModelChecks
import java.io.File
import java.io.FileInputStream

class ModelStore(val dir: File) {
    init {
        dir.mkdirs()
    }

    fun file(spec: ModelSpec): File = File(dir, spec.fileName)

    fun partial(spec: ModelSpec): File = File(dir, spec.fileName + ".part")

    fun isReady(spec: ModelSpec): Boolean {
        val target = file(spec)
        if (!target.isFile || target.length() < MIN_BYTES) return false
        val header = ByteArray(4)
        FileInputStream(target).use { input ->
            if (input.read(header) != 4) return false
        }
        return ModelChecks.isGguf(header)
    }

    fun delete(spec: ModelSpec) {
        file(spec).delete()
        partial(spec).delete()
    }

    companion object {
        private const val MIN_BYTES = 1_000_000L
    }
}
