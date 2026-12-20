package eu.kanade.translation.recognizer

import eu.kanade.tachiyomi.network.await
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/** Downloads [url] to [file], through a partial file so an interrupted download isn't taken for the model. */
internal suspend fun downloadModelFile(url: String, size: Long, file: File) {
    file.parentFile?.mkdirs()
    val partial = File(file.path + ".part")
    OkHttpClient().newCall(Request.Builder().url(url).build()).await().use { response ->
        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
        partial.outputStream().use { response.body.byteStream().copyTo(it) }
    }
    if (partial.length() != size) {
        partial.delete()
        throw IOException("incomplete download")
    }
    if (!partial.renameTo(file)) throw IOException("could not save ${file.name}")
}
