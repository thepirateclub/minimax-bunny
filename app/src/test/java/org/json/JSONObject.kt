package org.json

class JSONObject internal constructor(private val values: MutableMap<String, Any?>) {
    constructor() : this(LinkedHashMap())
    constructor(source: String) : this(JsonCodec.parseObject(source))

    fun has(key: String): Boolean = values.containsKey(key)

    fun isNull(key: String): Boolean = !values.containsKey(key) || values[key] == null

    fun opt(key: String): Any? = if (values.containsKey(key)) values[key] else null

    fun optJSONArray(key: String): JSONArray? = values[key] as? JSONArray

    fun put(key: String, value: Any?): JSONObject {
        values[key] = value
        return this
    }

    internal fun entries(): Map<String, Any?> = values

    override fun toString(): String = JsonCodec.encode(this)
}

internal object JsonCodec {
    fun parseObject(source: String): MutableMap<String, Any?> {
        val reader = JsonReader(source)
        val value = reader.readValue()
        reader.skipWhitespace()
        if (!reader.atEnd()) throw IllegalArgumentException("Trailing JSON")
        @Suppress("UNCHECKED_CAST")
        val obj = value as? JSONObject ?: throw IllegalArgumentException("JSON object expected")
        return LinkedHashMap(obj.entries())
    }

    fun encode(value: Any?): String = when (value) {
        null -> "null"
        is String -> quote(value)
        is Number, is Boolean -> value.toString()
        is JSONObject -> value.entries().entries.joinToString(",", "{", "}") { (key, item) ->
            quote(key) + ":" + encode(item)
        }
        is JSONArray -> value.values().joinToString(",", "[", "]") { encode(it) }
        else -> quote(value.toString())
    }

    private fun quote(value: String): String {
        val builder = StringBuilder("\"")
        for (ch in value) {
            when (ch) {
                '"' -> builder.append("\\\"")
                '\\' -> builder.append("\\\\")
                '\n' -> builder.append("\\n")
                '\r' -> builder.append("\\r")
                '\t' -> builder.append("\\t")
                else -> builder.append(ch)
            }
        }
        return builder.append('"').toString()
    }
}

private class JsonReader(private val text: String) {
    private var pos = 0

    fun atEnd(): Boolean = pos >= text.length

    fun skipWhitespace() {
        while (pos < text.length && text[pos].isWhitespace()) pos++
    }

    fun readValue(): Any? {
        skipWhitespace()
        if (pos >= text.length) throw IllegalArgumentException("Unexpected end of JSON")
        return when (val ch = text[pos]) {
            '{' -> JSONObject(readObject())
            '[' -> JSONArray(readArray())
            '"' -> readString()
            't' -> { expect("true"); true }
            'f' -> { expect("false"); false }
            'n' -> { expect("null"); null }
            else -> if (ch == '-' || ch.isDigit()) readNumber() else throw IllegalArgumentException("Unexpected char")
        }
    }

    private fun readObject(): MutableMap<String, Any?> {
        val map = LinkedHashMap<String, Any?>()
        pos++
        skipWhitespace()
        if (peek() == '}') { pos++; return map }
        while (true) {
            skipWhitespace()
            val key = readString()
            skipWhitespace()
            expectChar(':')
            map[key] = readValue()
            skipWhitespace()
            when (val ch = peek()) {
                ',' -> pos++
                '}' -> { pos++; return map }
                else -> throw IllegalArgumentException("Expected , or }")
            }
        }
    }

    private fun readArray(): MutableList<Any?> {
        val list = mutableListOf<Any?>()
        pos++
        skipWhitespace()
        if (peek() == ']') { pos++; return list }
        while (true) {
            list.add(readValue())
            skipWhitespace()
            when (val ch = peek()) {
                ',' -> pos++
                ']' -> { pos++; return list }
                else -> throw IllegalArgumentException("Expected , or ]")
            }
        }
    }

    private fun readString(): String {
        expectChar('"')
        val builder = StringBuilder()
        while (true) {
            if (pos >= text.length) throw IllegalArgumentException("Unterminated string")
            val ch = text[pos++]
            when (ch) {
                '"' -> return builder.toString()
                '\\' -> {
                    val esc = text[pos++]
                    when (esc) {
                        '"' -> builder.append('"')
                        '\\' -> builder.append('\\')
                        '/' -> builder.append('/')
                        'b' -> builder.append('\b')
                        'f' -> builder.append('\u000C')
                        'n' -> builder.append('\n')
                        'r' -> builder.append('\r')
                        't' -> builder.append('\t')
                        'u' -> {
                            val hex = text.substring(pos, pos + 4)
                            pos += 4
                            builder.append(hex.toInt(16).toChar())
                        }
                        else -> throw IllegalArgumentException("Bad escape")
                    }
                }
                else -> builder.append(ch)
            }
        }
    }

    private fun readNumber(): Number {
        val start = pos
        while (pos < text.length && (text[pos].isDigit() || text[pos] in "+-.eE")) pos++
        val token = text.substring(start, pos)
        return if (token.any { it == '.' || it == 'e' || it == 'E' }) token.toDouble() else token.toLong()
    }

    private fun peek(): Char {
        if (pos >= text.length) throw IllegalArgumentException("Unexpected end")
        return text[pos]
    }

    private fun expect(literal: String) {
        if (!text.startsWith(literal, pos)) throw IllegalArgumentException("Expected " + literal)
        pos += literal.length
    }

    private fun expectChar(ch: Char) {
        skipWhitespace()
        if (pos >= text.length || text[pos] != ch) throw IllegalArgumentException("Expected " + ch)
        pos++
    }
}
