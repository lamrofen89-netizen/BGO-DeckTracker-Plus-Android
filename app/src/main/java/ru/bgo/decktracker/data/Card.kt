package ru.bgo.decktracker.data

data class Card(
    val id: String,
    val asset: String,
    val nameRu: String,
    val nameEn: String,
    val type: String,
    val element: String,
    val rarity: String,
    val set: String,
    val mana: Int,
    val maxInDeck: Int,
    val imageUrl: String,
    val deckElements: List<String> = emptyList()
)
