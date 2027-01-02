package ru.bgo.decktracker.collection

import android.content.Context

/**
 * Persistent inventory of cards owned by the player.
 *
 * Stored independently from deck definitions. Counts represent physical owned
 * copies and therefore are not limited by Card.maxInDeck.
 */
class CollectionStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun count(cardId: String): Int =
        preferences.getInt(cardId, 0).coerceAtLeast(0)

    fun snapshot(): Map<String, Int> =
        preferences.all.mapNotNull { (key, value) ->
            (value as? Int)?.coerceAtLeast(0)?.let { key to it }
        }.toMap()

    fun setCount(cardId: String, count: Int) {
        require(cardId.isNotBlank()) { "cardId must not be blank" }
        preferences.edit()
            .putInt(cardId, count.coerceAtLeast(0))
            .apply()
    }

    /**
     * Updates only cards successfully recognized in this scan.
     * Cards absent from the scan remain untouched. If a card occurs on more
     * than one page, keep the highest page count rather than adding duplicates.
     */
    fun applyScan(pages: List<PageScan>): Map<String, Int> {
        val recognized = pages
            .flatMap { it.found.entries }
            .groupBy({ it.key }, { it.value.coerceAtLeast(0) })
            .mapValues { (_, counts) -> counts.maxOrNull() ?: 0 }

        if (recognized.isNotEmpty()) {
            val editor = preferences.edit()
            recognized.forEach { (cardId, count) ->
                editor.putInt(cardId, count)
            }
            editor.apply()
        }
        return recognized
    }

    fun clear() {
        preferences.edit().clear().apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "collection"
    }
}
