package ru.bgo.decktracker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import ru.bgo.decktracker.data.CardRepository

@Composable
fun CardsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current

    val loadResult = remember {
        runCatching { CardRepository(context).loadCards() }
    }

    val cards = loadResult.getOrNull()

    var search by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("all") }
    var selectedElement by remember { mutableStateOf("all") }
    var openedCardId by rememberSaveable { mutableStateOf<String?>(null) }

    if (cards == null) {
        Column(modifier = modifier.padding(24.dp)) {
            Text(
                "Не удалось загрузить каталог карт",
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                loadResult.exceptionOrNull()?.message ?: "Неизвестная ошибка",
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        return
    }

    val filteredCards = cards.filter { card ->
        val query = search.trim()

        val matchesSearch = query.isEmpty() ||
            card.nameRu.contains(query, ignoreCase = true) ||
            card.nameEn.contains(query, ignoreCase = true) ||
            card.id.contains(query, ignoreCase = true)

        val matchesType =
            selectedType == "all" || card.type == selectedType

        val matchesElement =
            selectedElement == "all" || card.element == selectedElement

        matchesSearch && matchesType && matchesElement
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            "Каталог карт",
            style = MaterialTheme.typography.headlineMedium
        )

        Text(
            "Найдено: ${filteredCards.size} из ${cards.size}",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Поиск карты") },
            placeholder = { Text("Название или ID") }
        )

        Text(
            "Тип карты",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
        )

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "all" to "Все",
                "hero" to "Герои",
                "creature" to "Существа",
                "spell" to "Заклинания",
                "weapon" to "Оружие",
                "armor" to "Доспехи",
                "amulet" to "Амулеты"
            ).forEach { (value, label) ->
                FilterChip(
                    selected = selectedType == value,
                    onClick = { selectedType = value },
                    label = { Text(label) }
                )
            }
        }

        Text(
            "Стихия",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
        )

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "all" to "Все",
                "dark" to "Тьма",
                "forest" to "Лес",
                "mountain" to "Горы",
                "neutral" to "Нейтр.",
                "steppe" to "Степи",
                "swamp" to "Болото"
            ).forEach { (value, label) ->
                FilterChip(
                    selected = selectedElement == value,
                    onClick = { selectedElement = value },
                    label = { Text(label) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filteredCards, key = { it.id }) { card ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 104.dp, height = 144.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant
                                )
                                .clickable(enabled = card.imageUrl.isNotBlank()) {
                                    openedCardId = card.id
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (card.imageUrl.isNotBlank()) {
                                AsyncImage(
                                    model = card.imageUrl,
                                    contentDescription = card.nameRu,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Text(
                                    "Нет\nизображения",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                card.nameRu,
                                style = MaterialTheme.typography.titleMedium
                            )

                            Text(
                                card.nameEn,
                                style = MaterialTheme.typography.bodySmall
                            )

                            Text(
                                "Стоимость: ${card.mana} · Редкость: ${card.rarity}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 6.dp)
                            )

                            Text(
                                "Тип: ${card.type} · Стихия: ${card.element}",
                                style = MaterialTheme.typography.bodySmall
                            )

                            Text(
                                "ID: ${card.id}",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    cards.firstOrNull { it.id == openedCardId }?.let { card ->
        CardImageViewer(card = card, onDismiss = { openedCardId = null })
    }
}
