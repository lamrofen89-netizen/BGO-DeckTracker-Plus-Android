package ru.bgo.decktracker

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class SavedDeck(val id: String, val name: String, val hero: String, val cards: Map<String, Int>)

object DeckStore {
    private fun prefs(c: Context) = c.getSharedPreferences("library", Context.MODE_PRIVATE)

    fun all(c: Context): List<SavedDeck> {
        migrate(c)
        val array = JSONArray(prefs(c).getString("decks", "[]"))
        return List(array.length()) { i ->
            val o = array.getJSONObject(i)
            val cards = o.getJSONObject("cards")
            SavedDeck(o.getString("id"), o.getString("name"), o.getString("hero"),
                cards.keys().asSequence().associateWith { cards.getInt(it) })
        }
    }

    fun active(c: Context): SavedDeck? = all(c).let { decks ->
        decks.firstOrNull { it.id == prefs(c).getString("active", null) }
    }

    fun select(c: Context, id: String?) = prefs(c).edit().putString("active", id).apply()

    private fun write(c: Context, decks: List<SavedDeck>) {
        val array = JSONArray(decks.map {
            JSONObject().put("id", it.id).put("name", it.name).put("hero", it.hero)
                .put("cards", JSONObject(it.cards))
        })
        prefs(c).edit().putString("decks", array.toString()).apply()
    }

    fun update(c: Context, deck: SavedDeck) = write(c, all(c).map { if (it.id == deck.id) deck else it })

    /** Новая колода становится активной. Точная копия не дублируется. */
    fun add(c: Context, name: String, hero: String, cards: Map<String, Int>, copy: Boolean = false): SavedDeck {
        val decks = all(c)
        val same = decks.firstOrNull { !copy && it.hero == hero && it.cards == cards }
        val deck = same ?: SavedDeck(UUID.randomUUID().toString(), name, hero, cards)
        if (same == null) write(c, decks + deck)
        select(c, deck.id)
        return deck
    }

    fun delete(c: Context, id: String) = write(c, all(c).filter { it.id != id })

    // Переносит единственную колоду из прошлой версии
    private fun migrate(c: Context) {
        if (prefs(c).contains("decks")) return
        val old = c.getSharedPreferences("deck", Context.MODE_PRIVATE)
        val hero = old.getString("hero", null)
        val cards = old.getString("cards", "").orEmpty().split(",").filter { ":" in it }
            .associate { it.substringBefore(":") to it.substringAfter(":").toInt() }
        write(c, emptyList())
        if (hero != null) add(c, "Моя колода", hero, cards)
    }
}

@Composable
fun DeckPicker(
    context: Context,
    active: SavedDeck?,
    onChange: (SavedDeck?) -> Unit,
    extras: List<Pair<String, () -> Unit>> = emptyList()
) {
    var list by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<String?>(null) }
    var delete by remember { mutableStateOf(false) }

    Row(Modifier.fillMaxWidth()) {
        Box(Modifier.weight(1f)) {
            OutlinedButton(onClick = { list = true }, modifier = Modifier.fillMaxWidth()) {
                Text("${active?.name ?: "Выбрать колоду"}  ▾", maxLines = 1)
            }
            DropdownMenu(list, { list = false }) {
                val decks = if (list) DeckStore.all(context) else emptyList()
                if (decks.isEmpty()) DropdownMenuItem({ Text("Сохранённых колод нет") }, { list = false })
                decks.forEach { deck ->
                    DropdownMenuItem(
                        text = { Text("${deck.name} · ${deck.cards.values.sum()}") },
                        onClick = { list = false; DeckStore.select(context, deck.id); onChange(deck) }
                    )
                }
            }
        }
        Box {
            TextButton(onClick = { menu = true }) { Text("⋮") }
            DropdownMenu(menu, { menu = false }) {
                extras.forEach { (title, action) ->
                    DropdownMenuItem({ Text(title) }, { menu = false; action() })
                }
                if (active != null) {
                    DropdownMenuItem({ Text("Переименовать") }, { menu = false; rename = active.name })
                    DropdownMenuItem({ Text("Дублировать") }, {
                        menu = false
                        onChange(DeckStore.add(context, "${active.name} (копия)", active.hero, active.cards, copy = true))
                    })
                    DropdownMenuItem({ Text("Удалить") }, { menu = false; delete = true })
                }
            }
        }
    }

    if (active != null && rename != null) {
        AlertDialog(
            onDismissRequest = { rename = null },
            title = { Text("Название колоды") },
            text = { OutlinedTextField(rename.orEmpty(), { rename = it }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = !rename.isNullOrBlank(), onClick = {
                    val deck = active.copy(name = rename.orEmpty().trim())
                    DeckStore.update(context, deck)
                    rename = null
                    onChange(deck)
                }) { Text("Сохранить") }
            }
        )
    }
    if (active != null && delete) {
        AlertDialog(
            onDismissRequest = { delete = false },
            title = { Text("Удалить «${active.name}»?") },
            confirmButton = {
                TextButton(onClick = {
                    DeckStore.delete(context, active.id)
                    delete = false
                    onChange(null)
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { delete = false }) { Text("Отмена") } }
        )
    }
}
