package ru.bgo.decktracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private data class AppSection(
    val title: String,
    val description: String,
    val symbol: String
)

private val sections = listOf(
    AppSection(
        title = "Колоды",
        description = "Создание, импорт и управление колодами.",
        symbol = "▤"
    ),
    AppSection(
        title = "Карты",
        description = "Каталог карт, героев и поиск.",
        symbol = "▦"
    ),
    AppSection(
        title = "Анализ",
        description = "Статистика, синергии и проверка состава колоды.",
        symbol = "◫"
    ),
    AppSection(
        title = "Помощник",
        description = "Рекомендации и помощь в создании колод.",
        symbol = "✧"
    )
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Тема всегда светлая, поэтому значки системных панелей должны быть тёмными
        val bars = SystemBarStyle.light(
            android.graphics.Color.TRANSPARENT,
            android.graphics.Color.TRANSPARENT
        )
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent { DeckTrackerApp() }
    }
}

@Composable
fun DeckTrackerApp() {
    var selectedSection by rememberSaveable { mutableIntStateOf(0) }

    MaterialTheme {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    sections.forEachIndexed { index, section ->
                        NavigationBarItem(
                            selected = selectedSection == index,
                            onClick = { selectedSection = index },
                            icon = { Text(section.symbol) },
                            label = { Text(section.title) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            SectionScreen(
                section = sections[selectedSection],
                modifier = Modifier.padding(innerPadding)
            )
        }
    }
}

@Composable
private fun SectionScreen(
    section: AppSection,
    modifier: Modifier = Modifier
) {
    if (section.title == "Колоды") {
        DecksScreen(modifier = modifier)
        return
    }

    if (section.title == "Карты") {
        CardsScreen(modifier = modifier)
        return
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                section.symbol,
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                section.title,
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = 16.dp)
            )
            Text(
                section.description,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 12.dp)
            )
            Text(
                "Раздел находится в разработке",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = 32.dp)
            )
        }
    }
}
