package com.jalam.asmllm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/** Enough markdown for model replies: bold, italics, inline code, and line breaks. */
@Composable
fun MarkdownText(source: String) {
    val ink = MaterialTheme.colorScheme.onBackground
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHigh
    Text(
        text = markdown(source, ink, codeBg),
        style = MaterialTheme.typography.bodyLarge,
        color = ink,
    )
}

private fun markdown(source: String, ink: Color, codeBg: Color) = buildAnnotatedString {
    var i = 0
    while (i < source.length) {
        when {
            source.startsWith("**", i) -> {
                val end = source.indexOf("**", i + 2)
                if (end < 0) {
                    append(source.substring(i))
                    return@buildAnnotatedString
                }
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = ink)) {
                    append(source.substring(i + 2, end))
                }
                i = end + 2
            }
            source.startsWith("`", i) -> {
                val end = source.indexOf('`', i + 1)
                if (end < 0) {
                    append(source[i])
                    i++
                } else {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) {
                        append(source.substring(i + 1, end))
                    }
                    i = end + 1
                }
            }
            source[i] == '*' && i + 1 < source.length -> {
                val end = source.indexOf('*', i + 1)
                if (end < 0) {
                    append(source[i])
                    i++
                } else {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(source.substring(i + 1, end))
                    }
                    i = end + 1
                }
            }
            else -> {
                append(source[i])
                i++
            }
        }
    }
}
