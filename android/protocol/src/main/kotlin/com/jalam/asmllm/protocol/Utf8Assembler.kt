package com.jalam.asmllm.protocol

/**
 * Token bytes are raw UTF-8 and a character can be split across tokens.
 */
class Utf8Assembler {
    private val pending = ArrayList<Byte>(4)

    fun reset() {
        pending.clear()
    }

    fun push(bytes: ByteArray): String {
        val out = StringBuilder()
        for (b in bytes) {
            pending.add(b)
            when (val step = consume()) {
                is Decoded -> {
                    out.append(step.text)
                    pending.clear()
                }
                is Invalid -> {
                    out.append('\uFFFD')
                    pending.clear()
                }
                NeedMore -> {
                    if (pending.size > 4) {
                        out.append('\uFFFD')
                        pending.clear()
                    }
                }
            }
        }
        return out.toString()
    }

    fun finish(): String {
        if (pending.isEmpty()) return ""
        pending.clear()
        return "\uFFFD"
    }

    private fun consume(): Step {
        val b0 = pending[0].toInt() and 0xff
        val need = when {
            b0 and 0x80 == 0 -> 1
            b0 and 0xE0 == 0xC0 -> 2
            b0 and 0xF0 == 0xE0 -> 3
            b0 and 0xF8 == 0xF0 -> 4
            else -> return Invalid
        }
        if (need == 1) return Decoded(Char(b0).toString())
        if (pending.size < need) return NeedMore
        var cp = when (need) {
            2 -> b0 and 0x1F
            3 -> b0 and 0x0F
            else -> b0 and 0x07
        }
        for (i in 1 until need) {
            val bx = pending[i].toInt() and 0xff
            if (bx and 0xC0 != 0x80) return Invalid
            cp = (cp shl 6) or (bx and 0x3F)
        }
        val min = when (need) {
            2 -> 0x80
            3 -> 0x800
            else -> 0x10000
        }
        if (cp < min || cp > 0x10FFFF || (cp in 0xD800..0xDFFF)) return Invalid
        return Decoded(String(Character.toChars(cp)))
    }

    private sealed class Step
    private class Decoded(val text: String) : Step()
    private object Invalid : Step()
    private object NeedMore : Step()
}
