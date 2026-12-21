package eu.kanade.translation.recognizer

import eu.kanade.tachiyomi.network.await
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/** A model file to download from [url], [size] bytes long. */
internal class ModelFile(val url: String, val size: Long)

/** Reports a model's download: [bytes] of its [size] have arrived. */
fun interface DownloadListener {
    fun onProgress(bytes: Long, size: Long)
}

/**
 * Downloads the [files], each to the file it is mapped to, that aren't on the device yet, telling [listener] how much
 * of them has arrived at each whole percent.
 */
internal suspend fun downloadModelFiles(files: Map<File, ModelFile>, listener: DownloadListener) {
    val missing = files.filter { (file, model) -> file.length() != model.size }
    val size = missing.values.sumOf { it.size }
    var done = 0L
    var reportedPercent = -1L
    missing.forEach { (file, model) ->
        downloadModelFile(model.url, model.size, file) { fileBytes ->
            val bytes = done + fileBytes
            val percent = bytes * 100 / size
            if (percent != reportedPercent) {
                reportedPercent = percent
                listener.onProgress(bytes, size)
            }
        }
        done += model.size
    }
}

/** Downloads [url] to [file], through a partial file so an interrupted download isn't taken for the model. */
private suspend fun downloadModelFile(url: String, size: Long, file: File, onBytes: (Long) -> Unit) {
    file.parentFile?.mkdirs()
    val partial = File(file.path + ".part")
    OkHttpClient().newCall(Request.Builder().url(url).build()).await().use { response ->
        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
        response.body.byteStream().use { input ->
            partial.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var bytes = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    bytes += read
                    onBytes(bytes)
                }
            }
        }
    }
    if (partial.length() != size) {
        partial.delete()
        throw IOException("incomplete download")
    }
    if (!partial.renameTo(file)) throw IOException("could not save ${file.name}")
}
