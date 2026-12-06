package id.vern.antigravity.service

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

data class AnsiSpan(
    val text: String,
    val fgHex: Long? = null,
    val bgHex: Long? = null,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val dim: Boolean = false
)

/**
 * Pure ANSI SGR color & style parser that converts escape sequences (\u001B[...m)
 * into styled spans without depending on Android UI runtime in unit tests.
 */
object AnsiTerminalParser {
    private val NON_SGR_ESCAPE_REGEX = Regex(
        """(?:\u001B\[[0-?]*[ -/]*[@-ln-zA-Z~]|\u001B\][^\u0007\u001B]*(?:\u0007|\u001B\\)|\u001B[@-Z\\-_])"""
    )
    private val SGR_REGEX = Regex("""\u001B\[([0-9;]*)m""")

    private val STANDARD_16 = mapOf(
        30 to 0xFF475569L, // dark slate black
        31 to 0xFFEF5350L, // red
        32 to 0xFF4CAF50L, // green
        33 to 0xFFFFB300L, // yellow
        34 to 0xFF38BDF8L, // blue
        35 to 0xFFC084FCL, // magenta
        36 to 0xFF22D3EEL, // cyan
        37 to 0xFFE2E8F0L, // white
        90 to 0xFF64748BL, // bright black
        91 to 0xFFFF8A80L, // bright red
        92 to 0xFF69F0AEL, // bright green
        93 to 0xFFFFE57FL, // bright yellow
        94 to 0xFF82B1FFL, // bright blue
        95 to 0xFFE879F9L, // bright magenta
        96 to 0xFF67E8F9L, // bright cyan
        97 to 0xFFFFFFFFL  // bright white
    )

    fun stripAllAnsi(raw: String): String {
        return raw.replace(SGR_REGEX, "")
            .replace(NON_SGR_ESCAPE_REGEX, "")
            .replace("\r", "")
    }

    fun parseSpans(raw: String): List<AnsiSpan> {
        val cleanedControl = raw.replace(NON_SGR_ESCAPE_REGEX, "").replace("\r", "")
        if (cleanedControl.isEmpty()) return emptyList()

        val result = mutableListOf<AnsiSpan>()
        var fgHex: Long? = null
        var bgHex: Long? = null
        var bold = false
        var italic = false
        var underline = false
        var dim = false

        var lastIndex = 0
        for (match in SGR_REGEX.findAll(cleanedControl)) {
            if (match.range.first > lastIndex) {
                val segment = cleanedControl.substring(lastIndex, match.range.first)
                if (segment.isNotEmpty()) {
                    result.add(AnsiSpan(segment, fgHex, bgHex, bold, italic, underline, dim))
                }
            }
            val codesStr = match.groupValues[1]
            val codes = if (codesStr.isEmpty()) listOf(0) else codesStr.split(';').mapNotNull { it.toIntOrNull() }
            var i = 0
            while (i < codes.size) {
                val code = codes[i]
                when {
                    code == 0 -> {
                        fgHex = null; bgHex = null; bold = false; italic = false; underline = false; dim = false
                    }
                    code == 1 -> bold = true
                    code == 2 -> dim = true
                    code == 3 -> italic = true
                    code == 4 -> underline = true
                    code == 22 -> { bold = false; dim = false }
                    code == 23 -> italic = false
                    code == 24 -> underline = false
                    code == 39 -> fgHex = null
                    code == 49 -> bgHex = null
                    code in 30..37 || code in 90..97 -> fgHex = STANDARD_16[code]
                    code in 40..47 || code in 100..107 -> bgHex = STANDARD_16[code - 10]
                    code == 38 && i + 2 < codes.size && codes[i + 1] == 5 -> {
                        fgHex = ansi256ToArgb(codes[i + 2])
                        i += 2
                    }
                    code == 48 && i + 2 < codes.size && codes[i + 1] == 5 -> {
                        bgHex = ansi256ToArgb(codes[i + 2])
                        i += 2
                    }
                    code == 38 && i + 4 < codes.size && codes[i + 1] == 2 -> {
                        fgHex = rgbToArgb(codes[i + 2], codes[i + 3], codes[i + 4])
                        i += 4
                    }
                    code == 48 && i + 4 < codes.size && codes[i + 1] == 2 -> {
                        bgHex = rgbToArgb(codes[i + 2], codes[i + 3], codes[i + 4])
                        i += 4
                    }
                }
                i++
            }
            lastIndex = match.range.last + 1
        }
        if (lastIndex < cleanedControl.length) {
            val tail = cleanedControl.substring(lastIndex)
            if (tail.isNotEmpty()) {
                result.add(AnsiSpan(tail, fgHex, bgHex, bold, italic, underline, dim))
            }
        }
        return result
    }

    fun toAnnotatedString(raw: String, defaultColor: Color): AnnotatedString {
        val spans = parseSpans(raw)
        if (spans.isEmpty()) return AnnotatedString("")
        return buildAnnotatedString {
            for (span in spans) {
                val baseFg = span.fgHex?.let { Color(it) } ?: defaultColor
                val finalFg = if (span.dim) baseFg.copy(alpha = 0.65f) else baseFg
                val style = SpanStyle(
                    color = finalFg,
                    background = span.bgHex?.let { Color(it).copy(alpha = 0.35f) } ?: Color.Unspecified,
                    fontWeight = if (span.bold) FontWeight.Bold else null,
                    fontStyle = if (span.italic) FontStyle.Italic else null,
                    textDecoration = if (span.underline) TextDecoration.Underline else null
                )
                pushStyle(style)
                append(span.text)
                pop()
            }
        }
    }

    private fun rgbToArgb(r: Int, g: Int, b: Int): Long {
        val rr = r.coerceIn(0, 255).toLong()
        val gg = g.coerceIn(0, 255).toLong()
        val bb = b.coerceIn(0, 255).toLong()
        return 0xFF000000L or (rr shl 16) or (gg shl 8) or bb
    }

    private fun ansi256ToArgb(idx: Int): Long {
        val c = idx.coerceIn(0, 255)
        if (c < 16) {
            val stdCode = if (c < 8) 30 + c else 90 + (c - 8)
            return STANDARD_16[stdCode] ?: 0xFFE2E8F0L
        }
        if (c >= 232) {
            val v = 8 + (c - 232) * 10
            return rgbToArgb(v, v, v)
        }
        val n = c - 16
        val levels = intArrayOf(0, 95, 135, 175, 215, 255)
        val r = levels[n / 36]
        val g = levels[(n % 36) / 6]
        val b = levels[n % 6]
        return rgbToArgb(r, g, b)
    }
}
