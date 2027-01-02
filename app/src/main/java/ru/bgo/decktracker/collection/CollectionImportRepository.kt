package ru.bgo.decktracker.collection

import android.content.Context
import android.net.Uri
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

class CollectionImportRepository(context: Context) {

    companion object {
        const val MAX_IMAGES = 20
    }

    private val resolver = context.applicationContext.contentResolver
    private val sessionDir = File(
        context.applicationContext.noBackupFilesDir,
        "collection_import/active"
    )

    private val manifestFile = File(sessionDir, "manifest.json")

    fun load(): List<ImportImage> {
        if (!manifestFile.exists()) return emptyList()

        return try {
            val json = JSONArray(manifestFile.readText())
            buildList {
                for (i in 0 until json.length()) {
                    val item = json.getJSONObject(i)
                    val image = ImportImage(
                        fileName = item.getString("fileName"),
                        sha256 = item.getString("sha256"),
                        width = item.optInt("width", 0),
                        height = item.optInt("height", 0),
                        createdAt = item.optLong("createdAt", 0L)
                    )
                    if (imageFile(image).isFile) add(image)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun add(uris: List<Uri>): List<ImportImage> {
        sessionDir.mkdirs()

        val images = load().toMutableList()
        val knownHashes = images.map { it.sha256 }.toMutableSet()

        for (uri in uris) {
            if (images.size >= MAX_IMAGES) break

            val tempFile = File.createTempFile("import_", ".tmp", sessionDir)

            try {
                val input = resolver.openInputStream(uri) ?: continue
                input.use { source ->
                    tempFile.outputStream().use { target ->
                        source.copyTo(target)
                    }
                }

                val hash = sha256(tempFile)
                if (!knownHashes.add(hash)) {
                    tempFile.delete()
                    continue
                }

                val extension = resolver.getType(uri)
                    ?.substringAfter('/', "jpg")
                    ?.lowercase()
                    ?.filter { it.isLetterOrDigit() }
                    ?.take(8)
                    ?.takeIf { it.isNotBlank() }
                    ?: "img"

                val finalName = "${hash.take(24)}.$extension"
                val finalFile = File(sessionDir, finalName)

                if (finalFile.exists()) {
                    tempFile.delete()
                } else if (!tempFile.renameTo(finalFile)) {
                    tempFile.copyTo(finalFile, overwrite = true)
                    tempFile.delete()
                }

                val options = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                BitmapFactory.decodeFile(finalFile.absolutePath, options)

                images.add(
                    ImportImage(
                        fileName = finalName,
                        sha256 = hash,
                        width = options.outWidth.coerceAtLeast(0),
                        height = options.outHeight.coerceAtLeast(0),
                        createdAt = System.currentTimeMillis()
                    )
                )
            } catch (_: Exception) {
                tempFile.delete()
            }
        }

        save(images)
        return images
    }

    fun remove(image: ImportImage): List<ImportImage> {
        val images = load()
            .filterNot { it.fileName == image.fileName }

        imageFile(image).delete()
        save(images)
        return images
    }

    fun clear() {
        sessionDir.deleteRecursively()
    }

    fun imageFile(image: ImportImage): File =
        File(sessionDir, image.fileName)

    private fun save(images: List<ImportImage>) {
        sessionDir.mkdirs()

        val json = JSONArray()
        images.forEach { image ->
            json.put(
                JSONObject().apply {
                    put("fileName", image.fileName)
                    put("sha256", image.sha256)
                    put("width", image.width)
                    put("height", image.height)
                    put("createdAt", image.createdAt)
                }
            )
        }

        val temp = File(sessionDir, "manifest.tmp")
        temp.writeText(json.toString(2))

        if (manifestFile.exists()) manifestFile.delete()
        if (!temp.renameTo(manifestFile)) {
            temp.copyTo(manifestFile, overwrite = true)
            temp.delete()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") {
            "%02x".format(it)
        }
    }
}
