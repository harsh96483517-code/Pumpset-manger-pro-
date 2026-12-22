package com.pumpset.manager.core

/**
 * Minimal JSON reader/writer (objects, arrays, strings, numbers, booleans, null) in pure Kotlin.
 * Used by backup/restore so the format can be tested on the JVM without Android's org.json.
 * Parsed values: Map<String, Any?>, List<Any?>, String, Long, Double, Boolean, null.
 */
class JsonException(message: String) : Exception(message)

object Json {
    fun write(value: Any?, pretty: Boolean = false): String =
        StringBuilder().also { writeValue(it, value, pretty, 0) }.toString()

    fun parse(text: String): Any? {
        val p = Parser(text)
        p.skipWs()
        val v = p.value()
        p.skipWs()
        if (!p.atEnd()) throw JsonException("Unexpected data after the end of the document.")
        return v
    }

    // ---- writing -------------------------------------------------------------------------

    private fun writeValue(sb: StringBuilder, value: Any?, pretty: Boolean, depth: Int) {
        when (value) {
            null -> sb.append("null")
            is String -> writeString(sb, value)
            is Boolean -> sb.append(if (value) "true" else "false")
            is Int, is Long, is Short, is Byte -> sb.append(value.toString())
            is Double -> {
                if (value.isNaN() || value.isInfinite()) throw JsonException("Cannot write $value.")
                sb.append(value.toString())
            }
            is Map<*, *> -> {
                if (value.isEmpty()) { sb.append("{}"); return }
                sb.append('{')
                var first = true
                for ((k, v) in value) {
                    if (!first) sb.append(',')
                    first = false
                    newline(sb, pretty, depth + 1)
                    writeString(sb, k.toString())
                    sb.append(if (pretty) ": " else ":")
                    writeValue(sb, v, pretty, depth + 1)
                }
                newline(sb, pretty, depth)
                sb.append('}')
            }
            is List<*> -> {
                if (value.isEmpty()) { sb.append("[]"); return }
                sb.append('[')
                var first = true
                for (v in value) {
                    if (!first) sb.append(',')
                    first = false
                    newline(sb, pretty, depth + 1)
                    writeValue(sb, v, pretty, depth + 1)
                }
                newline(sb, pretty, depth)
                sb.append(']')
            }
            else -> throw JsonException("Cannot write ${value::class.simpleName}.")
        }
    }

    private fun newline(sb: StringBuilder, pretty: Boolean, depth: Int) {
        if (!pretty) return
        sb.append('\n')
        repeat(depth) { sb.append("  ") }
    }

    private fun writeString(sb: StringBuilder, s: String) {
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch < ' ') sb.append(String.format(java.util.Locale.ROOT, "\\u%04x", ch.code)) else sb.append(ch)
            }
        }
        sb.append('"')
    }

    // ---- parsing -------------------------------------------------------------------------

    private class Parser(private val s: String) {
        private var i = 0
        private var depth = 0

        fun atEnd() = i >= s.length

        fun skipWs() {
            while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t' || s[i] == '\uFEFF')) i++
        }

        private fun fail(msg: String): Nothing = throw JsonException("$msg (at position $i).")

        fun value(): Any? {
            if (atEnd()) fail("Unexpected end of data")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c in '0'..'9') num() else fail("Unexpected character '$c'")
            }
        }

        private fun literal(word: String, result: Any?): Any? {
            if (!s.startsWith(word, i)) fail("Invalid value")
            i += word.length
            return result
        }

        private fun obj(): Map<String, Any?> {
            if (++depth > 64) fail("Document is nested too deeply")
            i++ // {
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (i < s.length && s[i] == '}') { i++; depth--; return map }
            while (true) {
                skipWs()
                if (atEnd() || s[i] != '"') fail("Expected a property name")
                val key = str()
                skipWs()
                if (atEnd() || s[i] != ':') fail("Expected ':'")
                i++
                skipWs()
                map[key] = value()
                skipWs()
                if (atEnd()) fail("Unexpected end of data")
                when (s[i]) {
                    ',' -> i++
                    '}' -> { i++; depth--; return map }
                    else -> fail("Expected ',' or '}'")
                }
            }
        }

        private fun arr(): List<Any?> {
            if (++depth > 64) fail("Document is nested too deeply")
            i++ // [
            val list = ArrayList<Any?>()
            skipWs()
            if (i < s.length && s[i] == ']') { i++; depth--; return list }
            while (true) {
                skipWs()
                list.add(value())
                skipWs()
                if (atEnd()) fail("Unexpected end of data")
                when (s[i]) {
                    ',' -> i++
                    ']' -> { i++; depth--; return list }
                    else -> fail("Expected ',' or ']'")
                }
            }
        }

        private fun str(): String {
            i++ // opening quote
            val sb = StringBuilder()
            while (true) {
                if (atEnd()) fail("Unterminated string")
                val c = s[i++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> {
                        if (atEnd()) fail("Unterminated string")
                        when (val e = s[i++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                if (i + 4 > s.length) fail("Bad unicode escape")
                                val hex = s.substring(i, i + 4)
                                val code = hex.toIntOrNull(16) ?: fail("Bad unicode escape")
                                sb.append(code.toChar())
                                i += 4
                            }
                            else -> fail("Bad escape '\\$e'")
                        }
                    }
                    c < ' ' -> fail("Control character in string")
                    else -> sb.append(c)
                }
            }
        }

        private fun num(): Any {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && s[i] in '0'..'9') i++
            var isDouble = false
            if (i < s.length && s[i] == '.') {
                isDouble = true; i++
                while (i < s.length && s[i] in '0'..'9') i++
            }
            if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                isDouble = true; i++
                if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
                while (i < s.length && s[i] in '0'..'9') i++
            }
            val text = s.substring(start, i)
            if (text == "-" || text.isEmpty()) fail("Invalid number")
            return if (isDouble) text.toDoubleOrNull() ?: fail("Invalid number")
            else text.toLongOrNull() ?: text.toDoubleOrNull() ?: fail("Invalid number")
        }
    }
}
