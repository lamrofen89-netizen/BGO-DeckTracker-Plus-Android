package ru.bgo.decktracker.collection

data class ImportImage(
    val fileName: String,
    val sha256: String,
    val width: Int,
    val height: Int,
    val createdAt: Long
)
