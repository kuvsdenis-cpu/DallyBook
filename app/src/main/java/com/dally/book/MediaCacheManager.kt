package com.dally.book

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class MediaCacheManager(private val context: Context) {
    companion object {
        const val BUCKET_NAME = "dallybook-media"
        const val BASE_URL = "https://storage.yandexcloud.net/$BUCKET_NAME"
    }
    private val cacheDir = File(context.cacheDir, "dally_media").apply { mkdirs() }

    fun getCachedPath(subfolder: String, fileName: String): String? {
        val file = File(cacheDir, "$subfolder/$fileName")
        return if (file.exists()) file.absolutePath else null
    }

    suspend fun downloadFile(
        subfolder: String,
        fileName: String,
        onProgress: ((Float) -> Unit)? = null
    ): String? = withContext(Dispatchers.IO) {
        val file = File(cacheDir, "$subfolder/$fileName")
        if (file.exists()) return@withContext file.absolutePath
        file.parentFile?.mkdirs()
        val url = "$BASE_URL/$subfolder/$fileName"
        try {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 30000
            connection.readTimeout = 60000
            connection.instanceFollowRedirects = true
            if (connection.responseCode != 200) return@withContext null
            val totalSize = connection.contentLength
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    var downloaded = 0L
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        downloaded += bytesRead
                        if (totalSize > 0 && onProgress != null) {
                            onProgress(downloaded.toFloat() / totalSize)
                        }
                    }
                }
            }
            file.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            file.delete()
            null
        }
    }

    fun clearCache() {
        cacheDir.deleteRecursively()
        cacheDir.mkdirs()
    }

    fun getCacheSizeMB(): Long {
        return cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() } / (1024 * 1024)
    }
}
