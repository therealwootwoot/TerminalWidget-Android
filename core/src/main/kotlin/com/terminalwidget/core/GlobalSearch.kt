package com.terminalwidget.core

import java.text.Normalizer
import java.util.Locale

/**
 * Something the search can open. [target] is a target of MainActivity.EXTRA_TAB, [words] are further terms it is
 * found by but does not show (synonyms, the German name in an English app).
 */
data class SearchItem(val group: Group, val title: String, val detail: String, val target: String, val words: String = "") {
    enum class Group(val label: String) {
        SYMBOL(tr("Werte")), POSITION(tr("Positionen")), WATCHLIST("Watchlists"), ALERT(tr("Alarme")), BOOKING(tr("Buchungen")),
        NOTE(tr("Notizen")), PAGE(tr("Seiten")), SETTING(tr("Einstellungen")),
    }
}

/** Search over everything on the phone. No network, no history. */
object GlobalSearch {
    fun fold(s: String): String = Normalizer.normalize(s.lowercase(Locale.ROOT).replace("ß", "ss"), Normalizer.Form.NFD)
        .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }

    private fun score(q: String, item: SearchItem): Int? {
        val title = fold(item.title); val detail = fold(item.detail); val words = fold(item.words)
        var sum = 0
        for (t in q.split(' ').filter { it.isNotEmpty() }) {
            sum += when {
                title == t -> 100
                title.startsWith(t) -> 80
                title.split(' ', '-', '.', '/', '&').any { it.startsWith(t) } -> 60
                words.split(' ', ',').any { it.startsWith(t) } -> 50
                detail.split(' ', '-', '.', '/').any { it.startsWith(t) } -> 40
                t.length >= 3 && (t in title || t in words) -> 25
                t.length >= 3 && t in detail -> 15
                else -> return null
            }
        }
        return sum
    }

    /** Best hits per group, every word has to match. At most [perGroup] of one group, groups by their best hit. */
    fun find(query: String, items: List<SearchItem>, perGroup: Int = 6): List<Pair<SearchItem.Group, List<SearchItem>>> {
        val q = fold(query).trim()
        if (q.isEmpty()) return emptyList()
        return items.mapNotNull { i -> score(q, i)?.let { i to it } }
            .groupBy { it.first.group }
            .map { (g, hits) -> Triple(g, hits.maxOf { it.second }, hits.sortedWith(compareByDescending<Pair<SearchItem, Int>> { it.second }.thenBy { it.first.title }).map { it.first }.distinctBy { it.target to it.title }.take(perGroup)) }
            .sortedWith(compareByDescending<Triple<SearchItem.Group, Int, List<SearchItem>>> { it.second }.thenBy { it.first.ordinal })
            .map { it.first to it.third }
    }
}
