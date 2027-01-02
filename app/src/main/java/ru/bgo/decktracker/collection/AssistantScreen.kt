package ru.bgo.decktracker.collection

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.bgo.decktracker.data.CardRepository

@Composable
fun AssistantScreen(modifier: Modifier = Modifier) {
    var tab by remember { mutableIntStateOf(0) }
    Column(modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = tab) {
            listOf("Скриншоты", "Коллекция").forEachIndexed { i, title ->
                Tab(tab == i, { tab = i }, text = { Text(title) })
            }
        }
        if (tab == 0) CollectionImportScreen() else CollectionList()
    }
}

@Composable
private fun CollectionList() {
    val context = LocalContext.current
    val cards = remember { CardRepository(context).loadCards().filter { it.type != "hero" } }
    val prefs = remember { context.getSharedPreferences("collection", Context.MODE_PRIVATE) }
    var owned by remember { mutableStateOf(cards.associate { it.id to prefs.getInt(it.id, 0) }) }
    var search by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun set(id: String, count: Int) {
        owned = owned + (id to count)
        prefs.edit().putInt(id, count).apply()
    }

    fun scan() = scope.launch {
        busy = true
        status = "Подготовка…"
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val repository = CollectionImportRepository(context)
                val files = repository.load().map { repository.imageFile(it) }
                check(files.isNotEmpty()) { "сначала добавьте скриншоты" }
                scanScreenshots(context, files, cards) { status = "Скриншот $it из ${files.size}…" }
            }
        }
        result.onSuccess { pages ->
            val found = pages.flatMap { it.found.entries }.groupBy({ it.key }, { it.value })
            // Свежий скриншот заменяет прежнее число копий
            found.forEach { (id, counts) -> set(id, counts.max()) }
            status = "Карт на скриншотах: ${pages.sumOf { it.seen }}, распознано названий: " +
                "${pages.sumOf { it.read }}"
        }.onFailure { status = "Ошибка: ${it.message}" }
        busy = false
    }

    // Без поиска показываем свою коллекцию, с поиском — всю базу для ручного добавления
    val query = search.trim()
    val shown = cards.filter {
        if (query.isEmpty()) (owned[it.id] ?: 0) > 0 else it.nameRu.contains(query, true)
    }.sortedWith(compareBy({ it.element }, { it.mana }, { it.nameRu }))
    val unique = owned.values.count { it > 0 }

    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Собрано $unique из ${cards.size} · копий: ${owned.values.sum()}")
        LinearProgressIndicator(
            progress = { unique.toFloat() / cards.size.coerceAtLeast(1) },
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = { scan() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text("Распознать скриншоты")
        }
        if (status.isNotEmpty()) Text(status)
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Найти или добавить карту") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        LazyColumn {
            items(shown, key = { it.id }) { card ->
                val count = owned[card.id] ?: 0
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("(${card.mana}) ${card.nameRu}", Modifier.weight(1f))
                    TextButton(onClick = { set(card.id, count - 1) }, enabled = count > 0 && !busy) { Text("−") }
                    Text("$count/${card.maxInDeck}")
                    TextButton(
                        onClick = { set(card.id, count + 1) },
                        enabled = count < card.maxInDeck && !busy
                    ) { Text("+") }
                }
            }
        }
    }
}
