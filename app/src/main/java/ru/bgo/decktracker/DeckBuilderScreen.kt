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
import ru.bgo.decktracker.collection.CollectionStore
import ru.bgo.decktracker.data.Card
import ru.bgo.decktracker.data.CardRepository
import ru.bgo.decktracker.data.DeckCode

// Rules from cards.json (deckRules)
private const val MIN_CARDS = 40
private const val MAX_CARDS = 60
private const val MAX_TYPES = 80

@Composable
fun DeckBuilderScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val all = remember { CardRepository(context).loadCards() }
    val collectionStore = remember(context) { CollectionStore(context) }
    var ownedCounts by remember { mutableStateOf(collectionStore.snapshot()) }
    var onlyOwned by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(DeckStore.active(context)) }
    val heroId = active?.hero
    val deck = active?.cards.orEmpty()
    var search by remember { mutableStateOf("") }
    var onlyDeck by remember { mutableStateOf(deck.isNotEmpty()) }
    var opened by remember { mutableStateOf<Card?>(null) }

    fun save(hero: String, cards: Map<String, Int>) {
        val current = active
        active = if (current == null) {
            DeckStore.add(context, all.firstOrNull { it.id == hero }?.nameRu ?: "Колода", hero, cards)
        } else {
            current.copy(cards = cards).also { DeckStore.update(context, it) }
        }
    }

    fun startNew() {
        DeckStore.select(context, null)
        active = null
        search = ""
        onlyDeck = false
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
                val name = all.first { it.id == result.first }.nameRu
                active = DeckStore.add(context, name, result.first, result.second)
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
                (!onlyDeck || card.id in deck) &&
                (!onlyOwned || (ownedCounts[card.id] ?: 0) > 0)
        }
        fits && (card.nameRu.contains(search.trim(), true) || card.nameEn.contains(search.trim(), true))
    }.sortedWith(compareBy({ it.mana }, { it.nameRu }))

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        DeckPicker(
            context, active, { active = it; search = ""; onlyDeck = !it?.cards.isNullOrEmpty() },
            listOf("Новая колода" to { startNew() }, "Вставить код из буфера" to { paste() })
        )
        if (hero == null) {
            Text("Выберите героя", style = MaterialTheme.typography.titleLarge)
        }
        if (hero != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = total in MIN_CARDS..MAX_CARDS,
                    onClick = {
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
                ) {
                    Text(
                        when {
                            total < MIN_CARDS -> "${hero.nameRu}: добавьте ещё ${MIN_CARDS - total}"
                            total > MAX_CARDS -> "Лишних карт: ${total - MAX_CARDS}"
                            else -> "Копировать колоду ($total)"
                        }
                    )
                }
            }
            PrimaryTabRow(selectedTabIndex = if (onlyDeck) 0 else 1) {
                Tab(onlyDeck, { onlyDeck = true; search = "" }, text = { Text("В колоде ($total)") })
                Tab(!onlyDeck, { onlyDeck = false }, text = { Text("Добавить карты") })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Только мои карты")
                Switch(
                    checked = onlyOwned,
                    onCheckedChange = { enabled ->
                        onlyOwned = enabled
                        if (enabled) onlyDeck = false
                    }
                )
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
                        if (onlyOwned) {
                            Text(
                                "Есть: ${ownedCounts[card.id] ?: 0}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        TextButton(
                            enabled = count > 0,
                            onClick = {
                                save(hero.id, if (count == 1) deck - card.id else deck + (card.id to count - 1))
                            }
                        ) { Text("−") }
                        Text("$count/${card.maxInDeck}")
                        TextButton(
                            enabled = count < card.maxInDeck && total < MAX_CARDS &&
                                (count > 0 || deck.size < MAX_TYPES),
                            onClick = { save(hero.id, deck + (card.id to count + 1)) }
                        ) { Text("+") }
                    }
                }
            }
        }
    }

    opened?.let { CardImageViewer(card = it, onDismiss = { opened = null }) }
}
