package ru.thepirate.bunny.ui

internal fun samePixel(first: Int, second: Int): Boolean {
    val a1 = (first ushr 24) and 0xFF
    val a2 = (second ushr 24) and 0xFF
    if (a1 != a2) return false
    if (a1 == 0) return true
    return first == second
}

@Suppress("UNCHECKED_CAST")
internal fun Any?.jsonObject(): Map<String, Any?> = this as? Map<String, Any?> ?: error("JSON: object expected")

internal fun Map<String, Any?>.jsonObject(key: String): Map<String, Any?> = this[key].jsonObject()

internal fun Map<String, Any?>.jsonString(key: String): String = this[key] as? String ?: error("JSON: string " + key + " expected")

internal fun Map<String, Any?>.jsonInt(key: String): Int {
    val value = this[key] as? Double ?: error("JSON: number " + key + " expected")
    require(value == Math.floor(value) && !value.isInfinite()) { "JSON: integer " + key + " expected, got " + value }
    return value.toInt()
}

internal class JsonReader(private val source: String) {
    private var pos = 0

    fun parse(): Any? {
        val value = readValue()
        skipSpace()
        require(pos == source.length) { "JSON: trailing data at " + pos }
        return value
    }

    private fun skipSpace() {
        while (pos < source.length && source[pos].isWhitespace()) pos++
    }

    private fun readValue(): Any? {
        skipSpace()
        require(pos < source.length) { "JSON: unexpected end" }
        return when (val c = source[pos]) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> readString()
            't' -> { expectWord("true"); true }
            'f' -> { expectWord("false"); false }
            'n' -> { expectWord("null"); null }
            else -> if (c == '-' || c.isDigit()) readNumber() else error("JSON: unexpected char at " + pos)
        }
    }

    private fun readObject(): Map<String, Any?> {
        pos++
        val map = linkedMapOf<String, Any?>()
        skipSpace()
        if (peek('}')) { pos++; return map }
        while (true) {
            skipSpace()
            val key = readString()
            skipSpace()
            expectChar(':')
            map[key] = readValue()
            skipSpace()
            if (peek('}')) { pos++; return map }
            expectChar(',')
        }
    }

    private fun readArray(): List<Any?> {
        pos++
        val list = mutableListOf<Any?>()
        skipSpace()
        if (peek(']')) { pos++; return list }
        while (true) {
            list.add(readValue())
            skipSpace()
            if (peek(']')) { pos++; return list }
            expectChar(',')
        }
    }

    private fun readString(): String {
        expectChar('"')
        val out = StringBuilder()
        while (pos < source.length) {
            val c = source[pos++]
            if (c == '"') return out.toString()
            if (c.code == 92) {
                require(pos < source.length) { "JSON: bad escape" }
                when (val e = source[pos++].code) {
                    34 -> out.append('"')
                    92 -> out.append(92.toChar())
                    47 -> out.append('/')
                    98 -> out.append(8.toChar())
                    102 -> out.append(12.toChar())
                    110 -> out.append(10.toChar())
                    114 -> out.append(13.toChar())
                    116 -> out.append(9.toChar())
                    117 -> {
                        require(pos + 4 <= source.length) { "JSON: bad unicode escape" }
                        out.append(source.substring(pos, pos + 4).toInt(16).toChar())
                        pos += 4
                    }
                    else -> error("JSON: bad escape at " + pos)
                }
            } else out.append(c)
        }
        error("JSON: unterminated string")
    }

    private fun readNumber(): Double {
        val start = pos
        while (pos < source.length && (source[pos].isDigit() || source[pos] in "+-.eE")) pos++
        return source.substring(start, pos).toDouble()
    }

    private fun peek(c: Char): Boolean {
        skipSpace()
        return pos < source.length && source[pos] == c
    }

    private fun expectChar(c: Char) {
        skipSpace()
        require(pos < source.length && source[pos] == c) { "JSON: expected " + c + " at " + pos }
        pos++
    }

    private fun expectWord(word: String) {
        require(source.startsWith(word, pos)) { "JSON: expected " + word + " at " + pos }
        pos += word.length
    }
}
