package ru.bgo.decktracker.data

import android.content.Context
import org.json.JSONObject

class CardRepository(private val context: Context) {

    fun loadCards(): List<Card> {
        val json = context.assets.open("cards.json")
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

        val root = JSONObject(json)
        val array = root.getJSONArray("cards")

        return List(array.length()) { index ->
            val item = array.getJSONObject(index)

            val deckElements = mutableListOf<String>()
            val elements = item.optJSONArray("deckElements")

            if (elements != null) {
                for (i in 0 until elements.length()) {
                    deckElements.add(elements.getString(i))
                }
            }

            Card(
                id = item.getString("id"),
                asset = item.optString("asset"),
                nameRu = item.getString("name_ru"),
                nameEn = item.getString("name_en"),
                type = item.getString("type"),
                element = item.getString("element"),
                rarity = item.getString("rarity"),
                set = item.getString("set"),
                mana = item.getInt("mana"),
                maxInDeck = item.getInt("maxInDeck"),
                imageUrl = item.optString("image_url"),
                deckElements = deckElements
            )
        }
    }
}
