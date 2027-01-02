package ru.bgo.decktracker.collection

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CollectionImportScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repository = remember(context) {
        CollectionImportRepository(context)
    }
    val scope = rememberCoroutineScope()

    var images by remember { mutableStateOf(emptyList<ImportImage>()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(repository) {
        images = withContext(Dispatchers.IO) {
            repository.load()
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(
            CollectionImportRepository.MAX_IMAGES
        )
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                busy = true
                message = null
                try {
                    val updated = withContext(Dispatchers.IO) {
                        repository.add(uris)
                    }
                    images = updated
                    message = "Добавлено изображений: ${updated.size}"
                } catch (error: Exception) {
                    message = "Не удалось импортировать изображения"
                } finally {
                    busy = false
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Импорт коллекции",
            style = MaterialTheme.typography.headlineSmall
        )

        Text(
            "Выбери скриншоты раздела «Карты». " +
                "На первом этапе приложение только сохранит изображения. " +
                "Распознавание карт будет добавлено позже.",
            style = MaterialTheme.typography.bodyMedium
        )

        Text(
            "Изображений: ${images.size} / ${CollectionImportRepository.MAX_IMAGES}",
            style = MaterialTheme.typography.titleMedium
        )

        Button(
            onClick = {
                val remaining =
                    CollectionImportRepository.MAX_IMAGES - images.size
                if (remaining > 0) {
                    picker.launch(
                        PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageOnly
                        )
                    )
                }
            },
            enabled = !busy &&
                images.size < CollectionImportRepository.MAX_IMAGES,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (busy) "Обработка..." else "Добавить скриншоты")
        }

        if (images.isNotEmpty()) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        busy = true
                        withContext(Dispatchers.IO) {
                            repository.clear()
                        }
                        images = emptyList()
                        message = "Сессия очищена"
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Очистить сессию")
            }
        }

        message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall)
        }

        if (images.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Скриншоты пока не добавлены",
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(images, key = { it.fileName }) { image ->
                    Card {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AsyncImage(
                                model = repository.imageFile(image),
                                contentDescription = "Скриншот коллекции",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.7f)
                            )

                            Text(
                                "${image.width} × ${image.height}",
                                style = MaterialTheme.typography.labelSmall
                            )

                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        images = withContext(Dispatchers.IO) {
                                            repository.remove(image)
                                        }
                                        busy = false
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Удалить")
                            }
                        }
                    }
                }
            }
        }
    }
}
