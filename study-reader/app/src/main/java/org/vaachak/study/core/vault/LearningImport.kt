package org.vaachak.study.core.vault

import java.io.InputStream
import java.nio.ByteBuffer

/** Narrow JSON v1 grammar: arrays, objects, strings and unsigned integer indices only. */
object LearningImport {
    fun cards(stream: InputStream): List<CardDraft> = records(stream).map { record ->
        require(record.keys == setOf("front", "back")) { "Invalid card fields" }
        LearningRules.card(CardDraft(record.string("front"), record.string("back")))
    }.also { cards ->
        require(cards.map { LearningRules.normalized(it.front) }.distinct().size == cards.size) { "Duplicate card" }
    }

    fun questions(stream: InputStream): List<QuestionDraft> = records(stream).map(::question).also { items ->
        require(items.map { LearningRules.normalized(it.prompt) }.distinct().size == items.size) {
            "Duplicate question"
        }
    }

    private fun question(record: Map<String, Any>): QuestionDraft {
        require(record.keys == setOf("topic", "type", "prompt", "options", "correct", "explain"))
        val type = when (record.string("type")) {
            "single" -> QuestionType.SINGLE
            "multi" -> QuestionType.MULTIPLE
            "boolean" -> QuestionType.TRUE_FALSE
            else -> throw IllegalArgumentException("Invalid question type")
        }
        val options = record.array("options").map { requireNotNull(it as? String) }
        val correct = record.array("correct").map { requireNotNull(it as? Int) }
        require(correct.toSet().size == correct.size)
        return LearningRules.question(QuestionDraft(record.string("topic"), type, record.string("prompt"),
            QuestionChoices(options, correct.toSet()), record.string("explain")))
    }

    private fun records(stream: InputStream): List<Map<String, Any>> {
        val buffer = ByteArray(LearningLimits.MAX_IMPORT_BYTES + 1)
        try {
            var size = 0
            while (size < buffer.size) {
                val count = stream.read(buffer, size, buffer.size - size)
                if (count < 0) break
                require(count > 0) { "Import stream stalled" }
                size += count
            }
            require(size in 1..LearningLimits.MAX_IMPORT_BYTES) { "Import too large or empty" }
            val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(buffer, 0, size)).toString()
            return LearningJson(text).records()
        } finally { buffer.fill(0) }
    }

    private fun Map<String, Any>.string(key: String) = requireNotNull(get(key) as? String)
    private fun Map<String, Any>.array(key: String) = requireNotNull(get(key) as? List<*>)
}

/** Deliberately not a general JSON engine. No nesting beyond record arrays and value arrays. */
private class LearningJson(text: String) {
    private val tokens = LearningJsonTokens(text)
    fun records(): List<Map<String, Any>> {
        val values = array(LearningLimits.MAX_BATCH, ::record)
        require(values.isNotEmpty() && tokens.peek() == null) { "Invalid import records" }
        return values
    }
    private fun record(): Map<String, Any> {
        tokens.expect('{')
        val result = mutableMapOf<String, Any>()
        if (tokens.take('}')) return result
        do {
            val key = tokens.string()
            tokens.expect(':')
            require(key !in result && result.size < FIELD_LIMIT) { "Duplicate or excessive fields" }
            result[key] = if (tokens.peek() == '[') array(LearningLimits.MAX_OPTIONS, ::scalar) else scalar()
        } while (tokens.take(','))
        tokens.expect('}')
        return result
    }
    private fun <T> array(max: Int, element: () -> T): List<T> {
        tokens.expect('[')
        val result = mutableListOf<T>()
        if (tokens.take(']')) return result
        do {
            require(result.size < max) { "Too many import items" }
            result.add(element())
        } while (tokens.take(','))
        tokens.expect(']')
        return result
    }
    private fun scalar(): Any = if (tokens.peek() == '"') tokens.string() else tokens.integer()
    private companion object { const val FIELD_LIMIT = 6 }
}

private class LearningJsonTokens(private val text: String) {
    private var pos = 0
    private fun space() { while (pos < text.length && text[pos] in " \t\r\n") pos++ }
    fun peek(): Char? { space(); return text.getOrNull(pos) }
    fun take(c: Char): Boolean {
        if (peek() != c) return false
        pos++
        return true
    }
    fun expect(c: Char) { require(take(c)) { "Invalid import syntax" } }
    fun integer(): Int {
        space()
        val start = pos
        while (pos < text.length && text[pos] in '0'..'9') pos++
        val value = text.substring(start, pos)
        require(value.isNotEmpty() && (value.length == 1 || value[0] != '0'))
        return requireNotNull(value.toIntOrNull())
    }
    fun string(): String {
        expect('"')
        val result = StringBuilder()
        while (pos < text.length) {
            val c = text[pos++]
            if (c == '"') return result.toString()
            require(c >= ' ')
            result.append(if (c == '\\') escape() else c)
            require(result.length <= LearningLimits.TEXT)
        }
        throw IllegalArgumentException("Unterminated import string")
    }
    private fun escape(): Char = when (val c = text.getOrNull(pos++)) {
        '"', '\\', '/' -> c
        'b' -> '\b'
        'f' -> '\u000c'
        'n' -> '\n'
        'r' -> '\r'
        't' -> '\t'
        'u' -> unicode()
        else -> throw IllegalArgumentException("Invalid JSON escape")
    }
    private fun unicode(): Char {
        require(pos + HEX_LENGTH <= text.length)
        val hex = text.substring(pos, pos + HEX_LENGTH)
        require(hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' })
        pos += HEX_LENGTH
        return hex.toInt(HEX_RADIX).toChar()
    }
    private companion object {
        const val HEX_LENGTH = 4
        const val HEX_RADIX = 16
    }
}
