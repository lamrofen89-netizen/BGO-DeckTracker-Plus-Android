package ru.bgo.decktracker

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.Html
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.bgo.decktracker.data.Card
import ru.bgo.decktracker.data.CardRepository
import ru.bgo.decktracker.data.DeckCode
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private const val PUBLIC_DECKS_URL =
    "https://ep-ccg.ru/wp-json/berserk/v1/decks/public"

private data class PublicDeckCard(
    val gameId: String,
    val title: String,
    val cost: Int,
    val copies: Int
)

private data class PublicDeck(
    val id: Int,
    val name: String,
    val author: String,
    val hero: String,
    val code: String,
    val games: Int,
    val winrate: Double?,
    val dustCost: Int,
    val cards: List<PublicDeckCard>
)

private fun htmlText(value: String): String =
    Html.fromHtml(value, Html.FROM_HTML_MODE_LEGACY).toString().trim()

private fun parsePublicDecks(json: String): List<PublicDeck> {
    val array = JSONArray(json)
    return List(array.length()) { index ->
        val item = array.getJSONObject(index)
        val deckJson = item.optJSONObject("deck_json") ?: JSONObject()
        val rawCards = deckJson.optJSONArray("cards") ?: JSONArray()

        // API отдаёт повторяющиеся записи для каждой копии карты.
        val grouped = linkedMapOf<String, PublicDeckCard>()
        for (i in 0 until rawCards.length()) {
            val card = rawCards.optJSONObject(i) ?: continue
            val gameId = card.optString("game_id").trim().uppercase(Locale.ROOT)
            if (gameId.isBlank()) continue
            val old = grouped[gameId]
            grouped[gameId] = PublicDeckCard(
                gameId = gameId,
                title = htmlText(card.optString("title")),
                cost = card.optInt("cost", -1),
                copies = (old?.copies ?: 0) + 1
            )
        }

        val winrateValue = if (item.isNull("winrate")) null
            else item.optDouble("winrate").takeIf { it.isFinite() }

        PublicDeck(
            id = item.optInt("id"),
            name = htmlText(item.optString("name")).ifBlank { "Без названия" },
            author = htmlText(item.optString("author")).ifBlank { "Автор неизвестен" },
            hero = htmlText(deckJson.optString("heroTitle")),
            code = if (item.isNull("game_code")) "" else item.optString("game_code").trim(),
            games = item.optInt("total_games"),
            winrate = winrateValue,
            dustCost = item.optInt("dust_cost"),
            cards = grouped.values.sortedWith(compareBy({ it.cost }, { it.title }))
        )
    }
}

private fun fetchPublicDecks(): List<PublicDeck> {
    val connection = URL(PUBLIC_DECKS_URL).openConnection() as HttpURLConnection
    connection.requestMethod = "GET"
    connection.connectTimeout = 15_000
    connection.readTimeout = 45_000
    connection.setRequestProperty("Accept", "application/json")
    connection.setRequestProperty("User-Agent", "BGO-DeckTracker-Plus/0.2")
    try {
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream
            else connection.errorStream
        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (status !in 200..299) {
            throw IllegalStateException("Сервер ответил HTTP $status")
        }
        // Одинаковые колоды (один код) показываем одной строкой, как на сайте
        return parsePublicDecks(body).distinctBy { it.code.ifBlank { "id:${it.id}" } }
    } finally {
        connection.disconnect()
    }
}

@Composable
fun DecksScreen(modifier: Modifier = Modifier) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Column(modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = tab) {
            listOf("Моя колода", "Публичные", "С аккаунта").forEachIndexed { index, title ->
                Tab(
                    selected = tab == index,
                    onClick = { tab = index },
                    text = { Text(title) }
                )
            }
        }

        when (tab) {
            0 -> DeckBuilderScreen()
            1 -> PublicDecksScreen(onOpenBuilder = { tab = 0 })
            else -> AccountDecksScreen(onOpenBuilder = { tab = 0 })
        }
    }
}

@Composable
private fun PublicDecksScreen(onOpenBuilder: () -> Unit) {
    val context = LocalContext.current
    val localCards = remember {
        CardRepository(context).loadCards().associateBy { it.id.uppercase(Locale.ROOT) }
    }

    var reload by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<Result<List<PublicDeck>>?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    var selectedHero by rememberSaveable { mutableStateOf("") }
    var sortByWinrate by rememberSaveable { mutableStateOf(false) }
    var expandedId by rememberSaveable { mutableIntStateOf(-1) }

    LaunchedEffect(reload) {
        result = null
        result = withContext(Dispatchers.IO) {
            runCatching { fetchPublicDecks() }
        }
    }

    val decks = result?.getOrNull()
    if (decks == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (result == null) {
                CircularProgressIndicator()
                Text("Загружаем публичные колоды ep-ccg.ru…")
            } else {
                Text(
                    "Не удалось загрузить публичные колоды",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(result?.exceptionOrNull()?.message ?: "Неизвестная ошибка")
                Button(onClick = { reload++ }) { Text("Повторить") }
            }
        }
        return
    }

    val heroes = decks.map { it.hero }.filter { it.isNotBlank() }.distinct().sorted()
    val query = search.trim()
    val filtered = decks.filter { deck ->
        (selectedHero.isBlank() || deck.hero == selectedHero) &&
            (query.isBlank() ||
                deck.name.contains(query, true) ||
                deck.author.contains(query, true) ||
                deck.hero.contains(query, true))
    }

    val ordered = if (sortByWinrate) {
        filtered.sortedWith(
            compareByDescending<PublicDeck> { (it.games >= 10) }
                .thenByDescending { it.winrate ?: -1.0 }
        )
    } else {
        filtered.sortedByDescending { it.games }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)
    ) {
        Text(
            "Публичные колоды",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 12.dp)
        )
        Text(
            "Источник: ep-ccg.ru · найдено ${ordered.size} из ${decks.size}",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Поиск по названию, автору или герою") }
        )

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = sortByWinrate,
                onClick = { sortByWinrate = !sortByWinrate },
                label = { Text("По винрейту") }
            )
            FilterChip(
                selected = selectedHero.isBlank(),
                onClick = { selectedHero = "" },
                label = { Text("Все герои") }
            )
            heroes.forEach { hero ->
                FilterChip(
                    selected = selectedHero == hero,
                    onClick = { selectedHero = if (selectedHero == hero) "" else hero },
                    label = { Text(hero) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(ordered, key = { it.id }) { deck ->
                val isExpanded = expandedId == deck.id
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            deck.name,
                            style = MaterialTheme.typography.titleMedium
                        )
                        val rate = deck.winrate?.let { "%.1f%%".format(Locale.US, it) } ?: "—"
                        Text(
                            "${deck.hero.ifBlank { "Герой не указан" }} · ${deck.author}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "Карт: ${deck.cards.sumOf { it.copies }} · Игр: ${deck.games} · Винрейт: $rate · Пыль: ${deck.dustCost}",
                            style = MaterialTheme.typography.bodySmall
                        )

                        TextButton(onClick = {
                            expandedId = if (isExpanded) -1 else deck.id
                        }) {
                            Text(if (isExpanded) "Скрыть состав" else "Показать состав")
                        }

                        if (isExpanded) {
                            deck.cards.forEach { entry ->
                                val local = localCards[entry.gameId]
                                Text(
                                    "${entry.copies}× (${local?.mana ?: entry.cost}) ${local?.nameRu ?: entry.title}  ·  ${entry.gameId}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }

                        if (deck.code.startsWith("QkhE")) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = {
                                    context.getSystemService(ClipboardManager::class.java)
                                        .setPrimaryClip(
                                            ClipData.newPlainText("BGO deck", deck.code)
                                        )
                                    Toast.makeText(
                                        context,
                                        "Код колоды скопирован",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }) {
                                    Text("Копировать код")
                                }
                                TextButton(onClick = {
                                    val decoded = DeckCode.decode(deck.code)
                                    val knownIds = localCards.keys
                                    if (decoded == null ||
                                        decoded.first.uppercase(Locale.ROOT) !in knownIds ||
                                        !knownIds.containsAll(decoded.second.keys.map {
                                            it.uppercase(Locale.ROOT)
                                        })
                                    ) {
                                        Toast.makeText(
                                            context,
                                            "Код не прошёл проверку каталога карт",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    } else {
                                        context.getSharedPreferences("deck", Context.MODE_PRIVATE)
                                            .edit()
                                            .putString("hero", decoded.first.uppercase(Locale.ROOT))
                                            .putString(
                                                "cards",
                                                decoded.second.entries.joinToString(",") {
                                                    "${it.key.uppercase(Locale.ROOT)}:${it.value}"
                                                }
                                            )
                                            .apply()
                                        onOpenBuilder()
                                    }
                                }) {
                                    Text("В конструктор")
                                }
                            }
                        } else {
                            Text(
                                "Игровой код не опубликован. Сайт может показывать его только авторизованным пользователям.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }
        }
    }
}
