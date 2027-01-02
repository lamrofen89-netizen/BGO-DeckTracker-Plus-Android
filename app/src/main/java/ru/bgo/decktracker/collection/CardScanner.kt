package ru.bgo.decktracker.collection

import android.content.Context
import android.graphics.*
import com.googlecode.tesseract.android.TessBaseAPI
import ru.bgo.decktracker.data.Card
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private const val MODEL_URL =
    "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/rus.traineddata"

// Русская модель (несколько МБ) скачивается один раз
private fun prepareModel(context: Context): File {
    val root = File(context.filesDir, "tesseract")
    val model = File(root, "tessdata/rus.traineddata")
    if (model.isFile) return root
    model.parentFile?.mkdirs()
    val temp = File(model.path + ".tmp")
    val connection = URL(MODEL_URL).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 60_000
    try {
        check(connection.responseCode == 200) { "модель не скачалась: HTTP ${connection.responseCode}" }
        connection.inputStream.use { input -> temp.outputStream().use { input.copyTo(it) } }
        check(temp.renameTo(model)) { "не удалось сохранить модель" }
    } finally {
        connection.disconnect()
    }
    return root
}

private fun normalize(text: String) = text.uppercase().replace('Ё', 'Е').replace('Й', 'И').filter { it.isLetter() }

private fun distance(a: String, b: String): Int {
    var row = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val next = IntArray(b.length + 1)
        next[0] = i
        for (j in 1..b.length) {
            next[j] = minOf(next[j - 1] + 1, row[j] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        row = next
    }
    return row[b.length]
}

private fun match(text: String, names: List<Pair<String, Card>>): Card? {
    // Одиночные символы по краям — обычно рамка карты
    val value = normalize(text.split(' ').filter { it.length > 1 }.joinToString(""))
    if (value.length < 3) return null
    names.firstOrNull { it.first == value }?.let { return it.second }
    if (value.length <= 4) return null
    val best = names
        .map { (name, card) -> card to 1.0 - distance(value, name).toDouble() / maxOf(value.length, name.length) }
        .maxByOrNull { it.second }
    return best?.takeIf { it.second >= 0.75 }?.first
}

private class Dot(val x: Int, val y: Int, val blue: Boolean)

/** Ряд ромбиков под одной картой: центр и число синих (имеющихся копий). */
private class Slot(val x: Int, val y: Int, val copies: Int, val size: Int)

private fun findSlots(image: Bitmap): List<Slot> {
    val w = image.width
    val h = image.height
    val scale = h / 1171f // размеры измерены на скриншотах высотой 1171
    val pixels = IntArray(w * h).also { image.getPixels(it, 0, w, 0, 0, w, h) }
    val mask = ByteArray(w * h)
    for (i in pixels.indices) {
        val r = Color.red(pixels[i])
        val g = Color.green(pixels[i])
        val b = Color.blue(pixels[i])
        mask[i] = when {
            b > 150 && g > 105 && r < 150 && b - r > 50 -> 1
            r in 65..170 && kotlin.math.abs(r - g) < 22 && kotlin.math.abs(b - g) < 28 -> 2
            else -> 0
        }
    }
    // Ищем небольшие пятна одного цвета, похожие на ромбик
    val dots = mutableListOf<Dot>()
    var stack = IntArray(1024)
    for (start in (h * 15 / 100) * w until w * h) {
        val color = mask[start]
        if (color == 0.toByte()) continue
        var top = 0
        var count = 0
        var left = w
        var right = 0
        var up = h
        var down = 0
        fun push(i: Int) {
            if (mask[i] != color) return
            mask[i] = 0
            if (top == stack.size) stack = stack.copyOf(top * 2)
            stack[top++] = i
        }
        push(start)
        while (top > 0) {
            val i = stack[--top]
            val x = i % w
            val y = i / w
            count++
            left = minOf(left, x)
            right = maxOf(right, x)
            up = minOf(up, y)
            down = maxOf(down, y)
            if (x > 0) push(i - 1)
            if (x < w - 1) push(i + 1)
            if (y > 0) push(i - w)
            if (y < h - 1) push(i + w)
        }
        val bw = right - left + 1
        val bh = down - up + 1
        if (bw in (7 * scale).toInt()..(16 * scale).toInt() &&
            bh in (7 * scale).toInt()..(16 * scale).toInt() &&
            kotlin.math.abs(bw - bh) <= 3 * scale &&
            count.toFloat() / (bw * bh) in 0.35f..0.85f
        ) {
            dots += Dot((left + right) / 2, (up + down) / 2, color == 1.toByte())
        }
    }
    val groups = mutableListOf<MutableList<Dot>>()
    for (dot in dots.sortedBy { it.x }) {
        val group = groups.firstOrNull {
            kotlin.math.abs(it.last().y - dot.y) <= 4 * scale && dot.x - it.last().x in 1..(30 * scale).toInt()
        }
        if (group != null) group += dot else groups += mutableListOf(dot)
    }
    val slots = groups.map { g ->
        Slot((g.first().x + g.last().x) / 2, g.first().y, g.count { it.blue }, g.size)
    }
    // Настоящий ряд карт — где на одной высоте минимум две тройки ромбиков
    val rows = slots.filter { it.size >= 3 }
    // Серая группа без синих считается картой, только если в ней не меньше трёх ромбиков
    return slots.filter { slot ->
        (slot.copies > 0 || slot.size >= 3) && rows.count { kotlin.math.abs(it.y - slot.y) <= 6 * scale } >= 2
    }.sortedWith(compareBy({ it.y }, { it.x }))
}

// Полоска с названием: увеличиваем и делаем чёрный текст на белом
private fun nameStrip(image: Bitmap, slot: Slot): Bitmap? {
    val h = image.height
    val centerY = slot.y - (h * 0.130f).toInt()
    val half = (h * 0.098f).toInt()
    val left = maxOf(slot.x - half, 0)
    val top = maxOf(centerY - (h * 0.019f).toInt(), 0)
    val width = minOf(half * 2, image.width - left)
    val height = minOf((h * 0.032f).toInt(), h - top)
    if (width <= 0 || height <= 0) return null
    val crop = Bitmap.createBitmap(image, left, top, width, height)
    val big = Bitmap.createScaledBitmap(crop, width * 3, height * 3, true)
    val pixels = IntArray(big.width * big.height)
    big.getPixels(pixels, 0, big.width, 0, 0, big.width, big.height)
    for (i in pixels.indices) {
        val c = pixels[i]
        val light = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3
        pixels[i] = if (light > 165) Color.BLACK else Color.WHITE
    }
    return Bitmap.createBitmap(pixels, big.width, big.height, Bitmap.Config.ARGB_8888)
}

/** found: id -> число копий; seen: сколько карт найдено на скриншоте по ромбикам. */
class PageScan(val found: Map<String, Int>, val seen: Int, val read: Int)

fun scanScreenshots(
    context: Context,
    files: List<File>,
    cards: List<Card>,
    onProgress: (Int) -> Unit
): List<PageScan> {
    val names = cards.filter { it.type != "hero" }.map { normalize(it.nameRu) to it }
    val api = TessBaseAPI()
    try {
        check(api.init(prepareModel(context).absolutePath, "rus")) { "OCR не запустился" }
        api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
        // BGO_OCR_DIAGNOSTIC_BEGIN
        val diagnostic = StringBuilder()
        diagnostic.appendLine("BGO COLLECTION OCR DIAGNOSTIC")
        diagnostic.appendLine("Started: ${java.util.Date()}")
        diagnostic.appendLine("Input screenshots: ${files.size}")
        diagnostic.appendLine("Catalog entries (non-heroes): ${names.size}")
        diagnostic.appendLine("Tesseract language: rus")
        diagnostic.appendLine("Page segmentation mode: PSM_SINGLE_LINE")
        diagnostic.appendLine("==================================================")

        val results = files.mapIndexed { index, file ->
            onProgress(index + 1)
            diagnostic.appendLine()
            diagnostic.appendLine("################ IMAGE ${index + 1}/${files.size} ################")
            diagnostic.appendLine("File: ${file.name}")
            diagnostic.appendLine("Path: ${file.absolutePath}")
            val image = BitmapFactory.decodeFile(file.absolutePath)
            if (image == null) {
                diagnostic.appendLine("BITMAP: DECODE FAILED")
                return@mapIndexed PageScan(emptyMap(), 0, 0)
            }
            diagnostic.appendLine("Image dimensions: ${image.width}x${image.height}")
            val slots = findSlots(image)
            diagnostic.appendLine("Detected card positions: ${slots.size}")
            val found = mutableMapOf<String, Int>()
            var read = 0
            for ((slotIndex, slot) in slots.withIndex()) {
                diagnostic.appendLine()
                diagnostic.appendLine("---- SLOT ${slotIndex + 1}/${slots.size} ----")
                diagnostic.appendLine("Diamond group center: x=${slot.x}, y=${slot.y}")
                diagnostic.appendLine("Blue diamonds (owned copies): ${slot.copies}")
                diagnostic.appendLine("Diamonds in group: ${slot.size}")
                val strip = nameStrip(image, slot)
                if (strip == null) {
                    diagnostic.appendLine("Crop: FAILED (invalid crop bounds)")
                    continue
                }
                val rawText: String
                try {
                    api.setImage(strip)
                    rawText = api.getUTF8Text().orEmpty().trim()
                } catch (error: Exception) {
                    diagnostic.appendLine("Tesseract error: ${error.javaClass.simpleName}: ${error.message}")
                    strip.recycle()
                    api.clear()
                    continue
                }
                val normalizedText = normalize(
                    rawText.split(' ').filter { it.length > 1 }.joinToString("")
                )
                val card = match(rawText, names)
                diagnostic.appendLine("OCR raw text: ${rawText.replace("\\n", " | ")}")
                diagnostic.appendLine("OCR normalized text: $normalizedText")
                if (card == null) {
                    diagnostic.appendLine("Catalog match: NOT FOUND")
                } else {
                    read++
                    diagnostic.appendLine("Catalog match: FOUND")
                    diagnostic.appendLine("Matched card ID: ${card.id}")
                    diagnostic.appendLine("Matched card name: ${card.nameRu}")
                    if (slot.copies > 0) {
                        val copies = slot.copies.coerceAtMost(maxOf(card.maxInDeck, 1))
                        found[card.id] = copies
                        diagnostic.appendLine("Copies written to result: $copies")
                        if (copies != slot.copies) {
                            diagnostic.appendLine("WARNING: copies capped by maxInDeck=${card.maxInDeck}")
                        }
                    } else {
                        diagnostic.appendLine("Copies written to result: 0 (no blue diamonds)")
                    }
                }
                api.clear()
                strip.recycle()
            }
            image.recycle()
            diagnostic.appendLine()
            diagnostic.appendLine("Image summary: detected=${slots.size}, recognized=$read, " +
                "unique collection cards=${found.size}, copies=${found.values.sum()}")
            PageScan(found, slots.size, read)
        }

        diagnostic.appendLine()
        diagnostic.appendLine("################ FINAL SUMMARY ################")
        diagnostic.appendLine("Images processed: ${results.size}")
        diagnostic.appendLine("Detected positions total: ${results.sumOf { it.seen }}")
        diagnostic.appendLine("Recognized names total: ${results.sumOf { it.read }}")
        diagnostic.appendLine("Unique cards in merged result: ${results.flatMap { it.found.keys }.distinct().size}")
        diagnostic.appendLine("Copies in merged per-page results: ${results.sumOf { it.found.values.sum() }}")
        diagnostic.appendLine("==================================================")
        try {
            val filename = ScannerDiagnosticLog.save(context, diagnostic.toString())
            android.util.Log.i("BGO_OCR", "Diagnostic report saved to Downloads/$filename")
        } catch (error: Exception) {
            android.util.Log.e("BGO_OCR", "Could not save diagnostic report to Downloads", error)
        }
        return results
        // BGO_OCR_DIAGNOSTIC_END
    } finally {
        api.recycle()
    }
}
