package com.terminalwidget.core

/**
 * Cuts a stored text into the rows of the database and puts it together again, always character for character.
 * A JSON list or object becomes one row per element, so an edit only touches the rows it changes. No row gets
 * longer than [LIMIT]: Android cannot read a row above 2 MB.
 */
data class Pieces(val form: Char, val parts: List<String>) {
    fun join(): String = when (form) {
        LIST -> parts.joinToString(",", "[", "]")
        OBJECT -> parts.joinToString(",", "{", "}")
        else -> parts.joinToString("")
    }

    companion object {
        const val LIST = '['
        const val OBJECT = '{'
        const val TEXT = 't'
        const val LIMIT = 200_000

        fun of(text: String): Pieces {
            val form = text.firstOrNull()
            val parts = when {
                form == LIST && text.last() == ']' || form == OBJECT && text.last() == '}' -> elements(text)
                else -> null
            }
            if (parts != null && parts.all { it.length <= LIMIT }) return Pieces(form!!, parts)
            return Pieces(TEXT, chunks(text))
        }

        /** Splits at the commas of the outermost level. Null when the brackets do not add up. */
        private fun elements(text: String): List<String>? {
            val out = mutableListOf<String>()
            var depth = 0
            var quoted = false
            var start = 1
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (quoted) {
                    if (c == '\\') i++ else if (c == '"') quoted = false
                } else when (c) {
                    '"' -> quoted = true
                    '[', '{' -> depth++
                    ']', '}' -> if (--depth == 0 && i != text.lastIndex) return null
                    ',' -> if (depth == 1) { out += text.substring(start, i); start = i + 1 }
                }
                i++
            }
            if (quoted || depth != 0) return null
            // "[]" has no rows, any other text has one more than commas
            if (out.isNotEmpty() || text.length > 2) out += text.substring(start, text.lastIndex)
            return out
        }

        private fun chunks(text: String): List<String> {
            if (text.length <= LIMIT) return listOf(text)
            val out = mutableListOf<String>()
            var at = 0
            while (at < text.length) {
                var end = minOf(at + LIMIT, text.length)
                // never between the two halves of an emoji
                if (end < text.length && text[end - 1].isHighSurrogate()) end--
                out += text.substring(at, end)
                at = end
            }
            return out
        }
    }
}
