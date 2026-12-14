package com.jalam.asmllm.protocol

object ModelChecks {
    fun isGguf(header: ByteArray): Boolean {
        return header.size >= 4 &&
            header[0] == 'G'.code.toByte() &&
            header[1] == 'G'.code.toByte() &&
            header[2] == 'U'.code.toByte() &&
            header[3] == 'F'.code.toByte()
    }

    /** `Content-Range: bytes START-END/TOTAL` -> TOTAL, or null. */
    fun contentRangeTotal(header: String?): Long? {
        if (header == null) return null
        val slash = header.lastIndexOf('/')
        if (slash < 0 || slash == header.length - 1) return null
        val total = header.substring(slash + 1).trim()
        if (total == "*" || total.isEmpty()) return null
        return total.toLongOrNull()
    }

    /**
     * How to treat the body of a GET that may be a ranged resume.
     * 206 appends. Any other success code replaces the partial file.
     */
    fun resumeMode(partialBytes: Long, httpCode: Int): ResumeMode {
        if (partialBytes <= 0L) return ResumeMode.START
        if (httpCode == 206) return ResumeMode.APPEND
        return ResumeMode.RESTART
    }

    fun formatMegabytes(bytes: Long): String {
        if (bytes < 0) return "0 MB"
        return "${bytes / 1_000_000} MB"
    }
}

enum class ResumeMode {
    START,
    APPEND,
    RESTART,
}
