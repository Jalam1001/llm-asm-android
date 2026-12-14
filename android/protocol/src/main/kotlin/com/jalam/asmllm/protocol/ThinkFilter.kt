package com.jalam.asmllm.protocol

/**
 * Splits a Qwen reply into the reasoning inside `<think>`…`</think>` and the
 * answer that follows. Tags may arrive split across tokens.
 */
class ThinkFilter {
    private val pending = StringBuilder()
    private val answer = StringBuilder()
    private val reasoning = StringBuilder()
    private var inThink = false
    private var sawThink = false
    private var skipNewlines = 0

    fun reset() {
        pending.clear()
        answer.clear()
        reasoning.clear()
        inThink = false
        sawThink = false
        skipNewlines = 0
    }

    fun push(chunk: String) {
        pending.append(chunk)
        drain(finish = false)
    }

    /** Call when generation is finished so a trailing partial tag is shown. */
    fun finish() {
        drain(finish = true)
    }

    fun view(): ThinkView = ThinkView(
        answer = answer.toString(),
        reasoning = reasoning.toString(),
        stillThinking = inThink,
        hadThinkBlock = sawThink,
    )

    private fun drain(finish: Boolean) {
        while (true) {
            if (!inThink) {
                val open = pending.indexOf(OPEN)
                if (open >= 0) {
                    appendAnswer(pending.substring(0, open))
                    pending.delete(0, open + OPEN.length)
                    inThink = true
                    sawThink = true
                    continue
                }
                val hold = if (finish) 0 else partialSuffix(pending, OPEN)
                if (pending.length > hold) {
                    appendAnswer(pending.substring(0, pending.length - hold))
                    pending.delete(0, pending.length - hold)
                }
                return
            } else {
                val close = pending.indexOf(CLOSE)
                if (close >= 0) {
                    reasoning.append(pending.substring(0, close))
                    pending.delete(0, close + CLOSE.length)
                    inThink = false
                    skipNewlines = 2
                    continue
                }
                val hold = if (finish) 0 else partialSuffix(pending, CLOSE)
                if (pending.length > hold) {
                    reasoning.append(pending.substring(0, pending.length - hold))
                    pending.delete(0, pending.length - hold)
                }
                return
            }
        }
    }

    private fun appendAnswer(text: String) {
        var i = 0
        while (skipNewlines > 0 && i < text.length && text[i] == '\n') {
            skipNewlines--
            i++
        }
        if (i < text.length) {
            if (skipNewlines > 0 && text[i] != '\n') skipNewlines = 0
            answer.append(text.substring(i))
        }
    }

    companion object {
        const val OPEN = "<think>"
        const val CLOSE = "</think>"

        fun partialSuffix(buf: CharSequence, tag: String): Int {
            val max = minOf(buf.length, tag.length - 1)
            for (len in max downTo 1) {
                var match = true
                for (i in 0 until len) {
                    if (buf[buf.length - len + i] != tag[i]) {
                        match = false
                        break
                    }
                }
                if (match) return len
            }
            return 0
        }

        fun split(raw: String, complete: Boolean): ThinkView {
            val filter = ThinkFilter()
            filter.push(raw)
            if (complete) filter.finish()
            return filter.view()
        }
    }
}

data class ThinkView(
    val answer: String,
    val reasoning: String,
    val stillThinking: Boolean,
    val hadThinkBlock: Boolean,
)
