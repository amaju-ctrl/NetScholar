package com.netscholar.app.data

/**
 * Search without a search server: every post and group stores a small list of lowercase words ("searchTokens").
 * A search looks up ONE word with array-contains (cheap, no special index), then the phone checks the other words and filters.
 * "inst|word" copies let a search stay inside one institution.
 */
object SearchTokens {
    fun words(vararg texts: String): List<String> {
        val raw = texts.joinToString(" ").lowercase().split(Regex("[^a-z0-9]+")).filter { it.length in 2..20 }
        val out = LinkedHashSet<String>()
        raw.forEachIndexed { i, w ->
            out += w
            // course codes: "COM 203" is also stored as "com203"
            if (i + 1 < raw.size && w.all(Char::isLetter) && raw[i + 1].all(Char::isDigit)) out += w + raw[i + 1]
        }
        return out.take(25)
    }

    fun forIndex(institutionId: String, vararg texts: String): List<String> {
        val w = words(*texts)
        return (w + w.map { "$institutionId|$it" }).take(60)
    }

    /** The most selective word of a query (the longest one). */
    fun queryWord(query: String): String? = words(query).maxByOrNull { it.length }
}
