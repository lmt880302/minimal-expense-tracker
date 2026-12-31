package com.lo.minimal.domain

import java.time.LocalDate

/**
 * Full backup format (JSON) used for Google Drive backup/restore.
 * Pure Kotlin with a small self-contained JSON reader/writer so it can be
 * unit-tested on the JVM without Android's org.json.
 */
data class BackupCategory(
    val name: String,
    val iconKey: String,
    val isDefault: Boolean,
    val sortOrder: Int,
)

data class BackupExpense(
    val amountCents: Long,
    val date: LocalDate,
    val categoryName: String,
    val note: String,
    val createdAt: Long,
    val updatedAt: Long,
)

data class BackupData(
    val version: Int = 1,
    val exportedAt: Long,
    val currencyCode: String,
    val appearance: String,
    val categories: List<BackupCategory>,
    val expenses: List<BackupExpense>,
)

object BackupJson {
    fun serialize(data: BackupData): String {
        val sb = StringBuilder()
        sb.append("{\"version\":").append(data.version)
        sb.append(",\"exportedAt\":").append(data.exportedAt)
        sb.append(",\"currency\":").append(quote(data.currencyCode))
        sb.append(",\"appearance\":").append(quote(data.appearance))
        sb.append(",\"categories\":[")
        data.categories.forEachIndexed { i, c ->
            if (i > 0) sb.append(',')
            sb.append("{\"name\":").append(quote(c.name))
                .append(",\"iconKey\":").append(quote(c.iconKey))
                .append(",\"isDefault\":").append(c.isDefault)
                .append(",\"sortOrder\":").append(c.sortOrder).append('}')
        }
        sb.append("],\"expenses\":[")
        data.expenses.forEachIndexed { i, e ->
            if (i > 0) sb.append(',')
            sb.append("{\"amountCents\":").append(e.amountCents)
                .append(",\"date\":").append(quote(e.date.toString()))
                .append(",\"category\":").append(quote(e.categoryName))
                .append(",\"note\":").append(quote(e.note))
                .append(",\"createdAt\":").append(e.createdAt)
                .append(",\"updatedAt\":").append(e.updatedAt).append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    fun parse(json: String): BackupData {
        val root = JsonParser(json).parse() as? Map<*, *>
            ?: throw IllegalArgumentException("Invalid backup file.")
        val categories = (root["categories"] as? List<*> ?: emptyList<Any>()).map { item ->
            val m = item as Map<*, *>
            BackupCategory(
                name = m["name"] as String,
                iconKey = (m["iconKey"] as? String) ?: (m["name"] as String),
                isDefault = (m["isDefault"] as? Boolean) ?: false,
                sortOrder = ((m["sortOrder"] as? Number)?.toInt()) ?: 100,
            )
        }
        val expenses = (root["expenses"] as? List<*> ?: emptyList<Any>()).map { item ->
            val m = item as Map<*, *>
            BackupExpense(
                amountCents = (m["amountCents"] as Number).toLong(),
                date = LocalDate.parse(m["date"] as String),
                categoryName = m["category"] as String,
                note = (m["note"] as? String) ?: "",
                createdAt = ((m["createdAt"] as? Number)?.toLong()) ?: 0L,
                updatedAt = ((m["updatedAt"] as? Number)?.toLong()) ?: 0L,
            )
        }
        return BackupData(
            version = ((root["version"] as? Number)?.toInt()) ?: 1,
            exportedAt = ((root["exportedAt"] as? Number)?.toLong()) ?: 0L,
            currencyCode = (root["currency"] as? String) ?: "TWD",
            appearance = (root["appearance"] as? String) ?: "SYSTEM",
            categories = categories,
            expenses = expenses,
        )
    }

    private fun quote(value: String): String {
        val sb = StringBuilder("\"")
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch < ' ') sb.append("\\u%04x".format(ch.code)) else sb.append(ch)
            }
        }
        return sb.append('"').toString()
    }
}

/** Minimal JSON parser producing Map/List/String/Double/Boolean/null. */
internal class JsonParser(private val text: String) {
    private var pos = 0

    fun parse(): Any? {
        val value = readValue()
        skipWhitespace()
        return value
    }

    private fun skipWhitespace() {
        while (pos < text.length && text[pos].isWhitespace()) pos++
    }

    private fun readValue(): Any? {
        skipWhitespace()
        if (pos >= text.length) throw IllegalArgumentException("Unexpected end of JSON.")
        return when (text[pos]) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> readString()
            't' -> { expect("true"); true }
            'f' -> { expect("false"); false }
            'n' -> { expect("null"); null }
            else -> readNumber()
        }
    }

    private fun expect(literal: String) {
        if (!text.startsWith(literal, pos)) throw IllegalArgumentException("Invalid JSON at $pos.")
        pos += literal.length
    }

    private fun readObject(): Map<String, Any?> {
        val map = mutableMapOf<String, Any?>()
        pos++ // {
        skipWhitespace()
        if (pos < text.length && text[pos] == '}') { pos++; return map }
        while (true) {
            skipWhitespace()
            val key = readString()
            skipWhitespace()
            if (pos >= text.length || text[pos] != ':') throw IllegalArgumentException("Expected ':' at $pos.")
            pos++
            map[key] = readValue()
            skipWhitespace()
            when {
                pos < text.length && text[pos] == ',' -> pos++
                pos < text.length && text[pos] == '}' -> { pos++; return map }
                else -> throw IllegalArgumentException("Expected ',' or '}' at $pos.")
            }
        }
    }

    private fun readArray(): List<Any?> {
        val list = mutableListOf<Any?>()
        pos++ // [
        skipWhitespace()
        if (pos < text.length && text[pos] == ']') { pos++; return list }
        while (true) {
            list.add(readValue())
            skipWhitespace()
            when {
                pos < text.length && text[pos] == ',' -> pos++
                pos < text.length && text[pos] == ']' -> { pos++; return list }
                else -> throw IllegalArgumentException("Expected ',' or ']' at $pos.")
            }
        }
    }

    private fun readString(): String {
        if (text[pos] != '"') throw IllegalArgumentException("Expected string at $pos.")
        pos++
        val sb = StringBuilder()
        while (pos < text.length) {
            val ch = text[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= text.length) break
                    when (val esc = text[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'u' -> {
                            sb.append(text.substring(pos, pos + 4).toInt(16).toChar())
                            pos += 4
                        }
                        else -> throw IllegalArgumentException("Invalid escape \\$esc")
                    }
                }
                else -> sb.append(ch)
            }
        }
        throw IllegalArgumentException("Unterminated string.")
    }

    private fun readNumber(): Double {
        val start = pos
        while (pos < text.length && text[pos] in "-+0123456789.eE") pos++
        return text.substring(start, pos).toDouble()
    }
}
