package ru.bgo.decktracker

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import ru.bgo.decktracker.data.CardRepository
import java.util.Locale

private val palette = listOf(0xFF6750A4, 0xFF26A69A, 0xFFEF6C00, 0xFFD81B60, 0xFF1E88E5, 0xFF7CB342)
    .map { Color(it) }
private val typeNames = mapOf("creature" to "Существа", "spell" to "Заклинания",
    "amulet" to "Амулеты", "weapon" to "Оружие", "armor" to "Броня")
private val elementNames = mapOf("dark" to "Тьма", "forest" to "Лес", "mountain" to "Горы",
    "neutral" to "Нейтральные", "steppe" to "Степь", "swamp" to "Болото")
private val rarityNames = mapOf("common" to "Обычные", "uncommon" to "Необычные",
    "rare" to "Редкие", "ultrarare" to "Ультраредкие")

@Composable
private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun Donut(title: String, parts: List<Pair<String, Int>>) = Panel(title) {
    val total = parts.sumOf { it.second }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(10.dp)) {
                var start = -90f
                parts.forEachIndexed { i, part ->
                    val sweep = 360f * part.second / total
                    drawArc(palette[i % palette.size], start, sweep, false, style = Stroke(18.dp.toPx()))
                    start += sweep
                }
            }
            Text("$total", style = MaterialTheme.typography.headlineSmall)
        }
        Column(Modifier.padding(start = 16.dp)) {
            parts.forEachIndexed { i, (name, count) ->
                Text("● $name: $count (${count * 100 / total}%)", color = palette[i % palette.size])
            }
        }
    }
}

@Composable
fun AnalysisScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val catalog = remember { CardRepository(context).loadCards().associateBy { it.id } }
    var active by remember { mutableStateOf(DeckStore.active(context)) }
    var cost by remember { mutableStateOf<Int?>(null) }
    var drawn by remember { mutableFloatStateOf(4f) }

    val hero = catalog[active?.hero]
    val entries = active?.cards.orEmpty().mapNotNull { (id, n) -> catalog[id]?.let { it to n } }
        .sortedWith(compareBy({ it.first.mana }, { it.first.nameRu }))
    val total = entries.sumOf { it.second }
    fun group(names: Map<String, String>, key: (ru.bgo.decktracker.data.Card) -> String) =
        entries.groupBy { key(it.first) }
            .map { (k, list) -> (names[k] ?: k) to list.sumOf { it.second } }
            .sortedByDescending { it.second }
    val curve = (0..6).map { c -> entries.filter { it.first.mana.coerceIn(0, 6) == c }.sumOf { it.second } }

    LazyColumn(
        modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 12.dp)
    ) {
        item { DeckPicker(context, active, { active = it; cost = null }) }
        if (total == 0) {
            item { Text("Выберите колоду с картами или соберите её во вкладке «Колоды».") }
            return@LazyColumn
        }
        item {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(hero?.imageUrl, hero?.nameRu, Modifier.size(80.dp, 112.dp))
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(hero?.nameRu.orEmpty(), style = MaterialTheme.typography.titleLarge)
                        val average = entries.sumOf { it.first.mana * it.second }.toDouble() / total
                        Text("Карт: $total · уникальных: ${entries.size}")
                        Text("Средняя стоимость: ${String.format(Locale.US, "%.2f", average)}")
                        val problem = when {
                            total < 40 -> "Не хватает ${40 - total} карт"
                            total > 60 -> "Лишних карт: ${total - 60}"
                            entries.size > 80 -> "Больше 80 разных карт"
                            entries.any { it.second > it.first.maxInDeck } -> "Превышен лимит копий"
                            hero != null && entries.any { it.first.element !in hero.deckElements } ->
                                "Есть карты чужой стихии"
                            else -> null
                        }
                        Text(
                            problem?.let { "⚠ $it" } ?: "✓ Готова к игре",
                            color = if (problem == null) palette[1] else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
        item {
            Panel("Кривая стоимости") {
                Row(Modifier.fillMaxWidth().height(160.dp), Arrangement.spacedBy(6.dp)) {
                    curve.forEachIndexed { c, n ->
                        val height by animateFloatAsState(n.toFloat() / curve.max(), label = "bar")
                        Column(
                            Modifier.weight(1f).fillMaxHeight().clickable { cost = if (cost == c) null else c },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("$n")
                            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.BottomCenter) {
                                Box(
                                    Modifier.fillMaxWidth().fillMaxHeight(height).background(
                                        if (cost == c) palette[2] else palette[0],
                                        RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)
                                    )
                                )
                            }
                            Text(if (c == 6) "6+" else "$c")
                        }
                    }
                }
                val selected = cost
                if (selected == null) {
                    Text("Нажмите на столбец, чтобы увидеть карты", style = MaterialTheme.typography.labelSmall)
                } else {
                    entries.filter { it.first.mana.coerceIn(0, 6) == selected }
                        .forEach { Text("${it.second}× ${it.first.nameRu}") }
                }
            }
        }
        item {
            Panel("Шанс раннего хода") {
                val n = drawn.toInt()
                val cheap = entries.filter { it.first.mana <= 2 }.sumOf { it.second }
                var miss = 1.0
                for (i in 0 until minOf(n, total)) miss *= maxOf(total - cheap - i, 0).toDouble() / (total - i)
                Text("${((1 - miss) * 100).toInt()}%", style = MaterialTheme.typography.displaySmall, color = palette[0])
                Text("хотя бы одна карта стоимостью до 2 среди $n взятых (без замен)")
                Slider(drawn, { drawn = it }, valueRange = 1f..15f, steps = 13)
            }
        }
        item { Donut("Типы карт", group(typeNames) { it.type }) }
        item { Donut("Стихии", group(elementNames) { it.element }) }
        item { Donut("Редкость", group(rarityNames) { it.rarity }) }
    }
}
