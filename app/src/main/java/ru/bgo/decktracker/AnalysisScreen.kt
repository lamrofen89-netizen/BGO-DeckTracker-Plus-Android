package ru.bgo.decktracker

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card as MaterialCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ru.bgo.decktracker.data.Card
import ru.bgo.decktracker.data.CardRepository
import java.util.Locale

private data class AnalysisData(
    val hero: Card?,
    val total: Int,
    val uniqueTypes: Int,
    val averageMana: Double,
    val curve: Map<String, Int>,
    val types: Map<String, Int>,
    val elements: Map<String, Int>,
    val warnings: List<String>,
    val cards: List<Pair<Card, Int>>
)

private fun buildAnalysis(
    allCards: List<Card>,
    heroId: String?,
    deckCounts: Map<String, Int>
): AnalysisData {
    val byId = allCards.associateBy { it.id }
    val hero = heroId?.let(byId::get)
    val cards = deckCounts.mapNotNull { (id, count) ->
        val card = byId[id]
        if (card != null && count > 0) card to count else null
    }.sortedWith(compareBy({ it.first.mana }, { it.first.nameRu }))

    val total = cards.sumOf { it.second }
    val averageMana = if (total == 0) 0.0 else
        cards.sumOf { (card, count) -> card.mana * count }.toDouble() / total

    val curve = linkedMapOf("0" to 0, "1" to 0, "2" to 0, "3" to 0, "4" to 0, "5+" to 0)
    cards.forEach { (card, count) ->
        val key = if (card.mana >= 5) "5+" else card.mana.coerceAtLeast(0).toString()
        curve[key] = (curve[key] ?: 0) + count
    }

    val typeLabels = mapOf(
        "creature" to "Существа",
        "spell" to "Заклинания",
        "amulet" to "Амулеты",
        "weapon" to "Оружие",
        "armor" to "Броня"
    )
    val types = linkedMapOf<String, Int>()
    cards.forEach { (card, count) ->
        val label = typeLabels[card.type] ?: card.type.ifBlank { "Другие" }
        types[label] = (types[label] ?: 0) + count
    }

    val elementLabels = mapOf(
        "dark" to "Тьма",
        "forest" to "Лес",
        "mountain" to "Горы",
        "neutral" to "Нейтральные",
        "steppe" to "Степь",
        "swamp" to "Болото"
    )
    val elements = linkedMapOf<String, Int>()
    cards.forEach { (card, count) ->
        val label = elementLabels[card.element] ?: card.element.ifBlank { "Неизвестно" }
        elements[label] = (elements[label] ?: 0) + count
    }

    val warnings = mutableListOf<String>()
    if (hero == null) warnings += "Герой не выбран."
    if (total < 40) warnings += "Не хватает ${40 - total} карт до минимального размера."
    if (total > 60) warnings += "Колода превышает максимум на ${total - 60} карт."
    if (cards.size > 80) warnings += "Превышен лимит уникальных типов карт (80)."

    cards.forEach { (card, count) ->
        if (count > card.maxInDeck) {
            warnings += "${card.nameRu}: ${count} копий при лимите ${card.maxInDeck}."
        }
        if (hero != null && card.type != "hero" && card.element !in hero.deckElements) {
            warnings += "${card.nameRu}: стихия не входит в допустимые стихии героя."
        }
    }

    if (warnings.isEmpty()) {
        warnings += "Базовые ограничения колоды соблюдены."
    }

    return AnalysisData(
        hero = hero,
        total = total,
        uniqueTypes = cards.size,
        averageMana = averageMana,
        curve = curve,
        types = types,
        elements = elements,
        warnings = warnings,
        cards = cards
    )
}

@Composable
fun AnalysisScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // AnalysisScreen is recreated when the user returns to this navigation section,
    // so the current saved deck is read again after edits in the builder.
    val data = remember {
        val allCards = CardRepository(context).loadCards()
        val prefs = context.getSharedPreferences("deck", Context.MODE_PRIVATE)
        val heroId = prefs.getString("hero", null)
        val counts = prefs.getString("cards", "").orEmpty()
            .split(",")
            .mapNotNull { token ->
                if (":" !in token) return@mapNotNull null
                val id = token.substringBefore(":").trim()
                val count = token.substringAfter(":").toIntOrNull()
                if (id.isBlank() || count == null || count <= 0) null else id to count
            }.toMap()
        buildAnalysis(allCards, heroId, counts)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Анализ колоды", style = MaterialTheme.typography.headlineMedium)
                Text(
                    data.hero?.nameRu ?: "Выберите героя и добавьте карты в конструкторе",
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        item {
            MaterialCard {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Основные показатели", style = MaterialTheme.typography.titleLarge)
                    MetricRow("Всего карт", "${data.total} / 40–60")
                    MetricRow("Уникальных карт", data.uniqueTypes.toString())
                    MetricRow(
                        "Средняя стоимость",
                        String.format(Locale.US, "%.2f", data.averageMana)
                    )
                    LinearProgressIndicator(
                        progress = { (data.total / 60f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp)
                    )
                }
            }
        }

        item {
            MaterialCard {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Кривая стоимости", style = MaterialTheme.typography.titleLarge)
                    val maximum = (data.curve.values.maxOrNull() ?: 0).coerceAtLeast(1)
                    data.curve.forEach { (cost, count) ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            MetricRow("Стоимость $cost", count.toString())
                            LinearProgressIndicator(
                                progress = { count / maximum.toFloat() },
                                modifier = Modifier.fillMaxWidth().height(7.dp)
                            )
                        }
                    }
                }
            }
        }

        item { BreakdownCard("Типы карт", data.types) }
        item { BreakdownCard("Стихии", data.elements) }

        item {
            MaterialCard {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Проверка ограничений", style = MaterialTheme.typography.titleLarge)
                    data.warnings.forEach { Text("• $it") }
                }
            }
        }

        item {
            MaterialCard {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Состав колоды", style = MaterialTheme.typography.titleLarge)
                    if (data.cards.isEmpty()) {
                        Text("Колода пока пуста.")
                    } else {
                        data.cards.forEach { (card, count) ->
                            MetricRow("${card.nameRu} · ${card.mana}", "×$count")
                        }
                    }
                }
            }
        }

        item {
            Text(
                "Показатели рассчитаны по каталогу карт и сохранённому составу. " +
                    "Тактическая эффективность и вероятность победы пока не оцениваются.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(bottom = 16.dp)
            )
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = MaterialTheme.colorScheme.secondary)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun BreakdownCard(title: String, values: Map<String, Int>) {
    MaterialCard {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (values.isEmpty()) {
                Text("Нет данных")
            } else {
                values.entries.sortedByDescending { it.value }.forEach { (label, count) ->
                    MetricRow(label, count.toString())
                }
            }
        }
    }
}
