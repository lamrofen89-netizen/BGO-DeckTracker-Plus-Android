package ru.bgo.decktracker

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.bgo.decktracker.data.CardRepository
import ru.bgo.decktracker.data.DeckCode
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val API = "https://ep-ccg.ru/wp-json/bgo/v1/tracker/"

// Токен хранится зашифрованным, ключ не покидает Android Keystore
private object TokenStore {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("ep_token", null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                "ep_token",
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    private fun prefs(context: Context) = context.getSharedPreferences("account", Context.MODE_PRIVATE)

    fun save(context: Context, token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val data = cipher.iv + cipher.doFinal(token.toByteArray())
        prefs(context).edit().putString("token", Base64.encodeToString(data, Base64.NO_WRAP)).apply()
    }

    fun load(context: Context): String = runCatching {
        val data = Base64.decode(prefs(context).getString("token", "")!!, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        String(cipher.doFinal(data, 12, data.size - 12))
    }.getOrDefault("")

    fun clear(context: Context) = prefs(context).edit().clear().apply()
}

private class HttpError(val status: Int) : Exception("Сайт ответил HTTP $status")

private fun request(path: String, token: String): List<JSONObject> {
    val connection = URL(API + path).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 30_000
    // Токен не должен уйти на другой адрес при переадресации
    connection.instanceFollowRedirects = false
    connection.setRequestProperty("X-Tracker-Token", token)
    connection.setRequestProperty("Accept", "application/json")
    try {
        if (connection.responseCode != 200) throw HttpError(connection.responseCode)
        val body = connection.inputStream.bufferedReader().use { it.readText() }.trim()
        val array = if (body.startsWith("[")) JSONArray(body) else JSONObject(body).getJSONArray("decks")
        return List(array.length()) { array.getJSONObject(it) }
    } finally {
        connection.disconnect()
    }
}

private fun loadMyDecks(token: String): List<JSONObject> = try {
    request("decks", token)
} catch (error: HttpError) {
    if (error.status == 404) request("my-decks", token) else throw error
}

@Composable
fun AccountDecksScreen(onOpenBuilder: () -> Unit) {
    val context = LocalContext.current
    val cards = remember { CardRepository(context).loadCards().associateBy { it.id } }
    var token by remember { mutableStateOf(TokenStore.load(context)) }
    var input by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<Result<List<JSONObject>>?>(null) }

    LaunchedEffect(token, reload) {
        result = null
        if (token.isNotEmpty()) {
            result = withContext(Dispatchers.IO) { runCatching { loadMyDecks(token) } }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (token.isEmpty()) {
            Text("Вставьте токен со страницы «Мои колоды» на ep-ccg.ru (блок «Дектрекер БГО»).")
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Токен") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                enabled = input.isNotBlank(),
                onClick = {
                    val value = input.trim()
                    TokenStore.save(context, value)
                    token = value
                    input = ""
                }
            ) { Text("Подключить") }
            return@Column
        }

        Row {
            TextButton(onClick = { reload++ }) { Text("Обновить") }
            TextButton(onClick = { TokenStore.clear(context); token = "" }) { Text("Отключить") }
        }

        val current = result
        val decks = current?.getOrNull()
        if (current == null) {
            CircularProgressIndicator()
        } else if (decks == null) {
            val error = current.exceptionOrNull()
            Text(
                if (error is HttpError && error.status in listOf(401, 403))
                    "Сайт не принял токен (HTTP ${error.status}). Проверьте токен и подписку."
                else "Не удалось загрузить колоды: ${error?.message}"
            )
        } else if (decks.isEmpty()) {
            Text("На сайте пока нет сохранённых колод")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(decks) { item ->
                    val code = if (item.isNull("deck_code")) "" else item.optString("deck_code")
                    val content = DeckCode.decode(code)
                    val hero = content?.let { cards[it.first]?.nameRu }.orEmpty()
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                item.optString("name").ifBlank { hero.ifBlank { "Колода" } },
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (content == null) {
                                Text("Кода для импорта нет")
                            } else {
                                Text("$hero · карт: ${content.second.values.sum()}")
                                Row {
                                    TextButton(onClick = {
                                        context.getSystemService(ClipboardManager::class.java)
                                            .setPrimaryClip(ClipData.newPlainText("BHD1", code))
                                        Toast.makeText(context, "Код скопирован", Toast.LENGTH_SHORT).show()
                                    }) { Text("Копировать код") }
                                    // Заменяет черновик в конструкторе
                                    TextButton(onClick = {
                                        context.getSharedPreferences("deck", Context.MODE_PRIVATE).edit()
                                            .putString("hero", content.first)
                                            .putString("cards", content.second.entries.joinToString(",") { "${it.key}:${it.value}" })
                                            .apply()
                                        onOpenBuilder()
                                    }) { Text("В конструктор") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
