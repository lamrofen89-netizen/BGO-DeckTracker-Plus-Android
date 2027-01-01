package ru.bgo.decktracker

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import ru.bgo.decktracker.data.Card
import ru.bgo.decktracker.data.CardRepository
import ru.bgo.decktracker.data.DeckCode

// Правила из cards.json (deckRules)
private const val MIN_CARDS = 40
private const val MAX_CARDS = 60
private const val MAX_TYPES = 80

@Composable
fun DeckBuilderScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val all = remember { CardRepository(context).loadCards() }
    val prefs = remember { context.getSharedPreferences("deck", Context.MODE_PRIVATE) }

    var heroId by remember { mutableStateOf(prefs.getString("hero", null)) }
    var deck by remember {
        mutableStateOf(
            prefs.getString("cards", "").orEmpty().split(",")
                .filter { ":" in it }
                .associate { it.substringBefore(":") to it.substringAfter(":").toInt() }
        )
    }
    var search by remember { mutableStateOf("") }
    var onlyDeck by remember { mutableStateOf(deck.isNotEmpty()) }
    var confirmNew by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf<Card?>(null) }

    fun save(hero: String?, cards: Map<String, Int>) {
        heroId = hero
        deck = cards
        prefs.edit()
            .putString("hero", hero)
            .putString("cards", cards.entries.joinToString(",") { "${it.key}:${it.value}" })
            .apply()
    }

    fun paste() {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val raw = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        val result = DeckCode.decode(raw)
        val known = all.map { it.id }.toSet()
        val message = when {
            result == null -> "В буфере нет кода колоды"
            result.first !in known || !known.containsAll(result.second.keys) ->
                "В колоде есть карты, которых нет в базе"
            else -> {
                save(result.first, result.second)
                search = ""
                onlyDeck = true
                "Колода загружена"
            }
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    val hero = all.firstOrNull { it.id == heroId }
    val total = deck.values.sum()
    val shown = all.filter { card ->
        val fits = if (hero == null) {
            card.type == "hero"
        } else {
            card.type != "hero" && card.element in hero.deckElements &&
                (!onlyDeck || card.id in deck)
        }
        fits && (card.nameRu.contains(search.trim(), true) || card.nameEn.contains(search.trim(), true))
    }.sortedWith(compareBy({ it.mana }, { it.nameRu }))

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            hero?.let { "${it.nameRu}: $total из $MIN_CARDS–$MAX_CARDS" } ?: "Выберите героя",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        if (hero != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = total in MIN_CARDS..MAX_CARDS,
                    onClick = {
                        // Тот же вид, что у экспорта из игры
                        val list = all.filter { it.id in deck }
                            .sortedWith(compareBy({ it.mana }, { it.nameRu }))
                            .joinToString("\n") { "# ${deck[it.id]}x (${it.mana}) ${it.nameRu}" }
                        val code = "### ${hero.nameRu}\n# Герой: ${hero.nameRu}\n# \n$list\n# \n" +
                            DeckCode.encode(hero.id, deck) +
                            "\n# \n# Чтобы использовать эту колоду, скопируйте ее в буфер обмена и создайте новую колоду."
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard.setPrimaryClip(ClipData.newPlainText("BHD1", code))
                        Toast.makeText(context, "Колода скопирована", Toast.LENGTH_SHORT).show()
                    }
                ) { Text("Копировать колоду") }
                // Смена героя очищает колоду
                TextButton(onClick = { confirmNew = true }) { Text("Новая колода") }
            }
        }
        TextButton(onClick = { paste() }) { Text("Вставить код из буфера") }
        if (hero != null) {
            if (total < MIN_CARDS) {
                Text("Добавьте ещё карт: ${MIN_CARDS - total}")
            }
            PrimaryTabRow(selectedTabIndex = if (onlyDeck) 0 else 1) {
                Tab(onlyDeck, { onlyDeck = true; search = "" }, text = { Text("В колоде ($total)") })
                Tab(!onlyDeck, { onlyDeck = false }, text = { Text("Добавить карты") })
            }
        }
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Поиск") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.id }) { card ->
                val count = deck[card.id] ?: 0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = hero == null) {
                            search = ""
                            save(card.id, emptyMap())
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = card.imageUrl,
                        contentDescription = card.nameRu,
                        modifier = Modifier.size(52.dp, 72.dp).clickable { opened = card }
                    )
                    Text(
                        if (hero == null) card.nameRu else "(${card.mana}) ${card.nameRu}",
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    )
                    if (hero != null) {
                        TextButton(
                            enabled = count > 0,
                            onClick = {
                                save(heroId, if (count == 1) deck - card.id else deck + (card.id to count - 1))
                            }
                        ) { Text("−") }
                        Text("$count/${card.maxInDeck}")
                        TextButton(
                            enabled = count < card.maxInDeck && total < MAX_CARDS &&
                                (count > 0 || deck.size < MAX_TYPES),
                            onClick = { save(heroId, deck + (card.id to count + 1)) }
                        ) { Text("+") }
                    }
                }
            }
        }
    }

    if (confirmNew) {
        AlertDialog(
            onDismissRequest = { confirmNew = false },
            title = { Text("Начать новую колоду?") },
            text = { Text("Текущая колода будет удалена.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmNew = false
                    search = ""
                    onlyDeck = false
                    save(null, emptyMap())
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { confirmNew = false }) { Text("Отмена") } }
        )
    }

    opened?.let { CardImageViewer(card = it, onDismiss = { opened = null }) }
}
