package dev.ytmlite

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * Tải bài về bộ nhớ app bằng WorkManager (hệ thống tự gom việc, chỉ chạy khi có mạng).
 * 1) Thử file AAC trực tiếp (m4a); kiểm tra đủ dung lượng theo `clen` của link.
 * 2) Nếu YouTube cắt/từ chối, tải từng đoạn HLS về thư mục riêng kèm index.m3u8 cục bộ.
 */
object Downloader {

    fun enqueue(ctx: Context, t: Track) {
        if (Store.isDownloaded(t.id) || t.id in Store.queue) return
        Store.failed.remove(t.id)
        Store.queue[t.id] = t
        Store.progress[t.id] = 0f
        val data = Data.Builder()
            .putString("id", t.id).putString("title", t.title).putString("artist", t.artist)
            .putString("duration", t.duration).putString("thumb", t.thumb)
            .build()
        val req = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(data)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("dl:${t.id}", ExistingWorkPolicy.KEEP, req)
    }

    fun cancel(ctx: Context, id: String) {
        WorkManager.getInstance(ctx).cancelUniqueWork("dl:$id")
        Store.queue.remove(id)
        Store.progress.remove(id)
    }

    suspend fun run(t: Track) {
        withContext(Dispatchers.IO) {
            val file = File(Store.root, "${t.id}.m4a")
            try {
                val url = Yt.resolve(t.id, false)
                val expected = url.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull()
                fetch(url, file, expected) { Store.progress[t.id] = it }
                Store.addDownload(t, file.name, false)
            } catch (e: IOException) {
                runHls(t)
            }
        }
    }

    private suspend fun runHls(t: Track) {
        val playlistUrl = Yt.resolve(t.id, true)
        val base = playlistUrl.toHttpUrl()
        val text = Yt.http.newCall(Request.Builder().url(playlistUrl).header("User-Agent", Yt.UA).build())
            .execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                r.body?.string().orEmpty()
            }
        val dir = File(Store.root, t.id)
        try {
            dir.deleteRecursively()
            dir.mkdirs()
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val total = lines.count { !it.startsWith("#") }.coerceAtLeast(1)
            val out = StringBuilder()
            var n = 0
            for (l in lines) {
                when {
                    l.startsWith("#EXT-X-KEY") && !l.contains("METHOD=NONE") ->
                        throw IOException("Luồng HLS bị mã hóa, không tải được")
                    l.startsWith("#EXT-X-MAP:") -> {
                        val uri = l.substringAfter("URI=\"", "").substringBefore('"')
                        if (uri.isEmpty()) {
                            out.appendLine(l)
                        } else {
                            fetch(abs(base, uri), File(dir, "init.mp4"), null) {}
                            out.appendLine(l.replace(uri, "init.mp4"))
                        }
                    }
                    l.startsWith("#") -> out.appendLine(l)
                    else -> {
                        val name = "s$n" + ext(l)
                        fetch(abs(base, l), File(dir, name), null) {}
                        out.appendLine(name)
                        n++
                        Store.progress[t.id] = n.toFloat() / total
                    }
                }
            }
            File(dir, "index.m3u8").writeText(out.toString())
            Store.addDownload(t, "${t.id}/index.m3u8", true)
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw e
        }
    }

    private fun abs(base: HttpUrl, u: String): String = base.resolve(u)?.toString() ?: u

    private fun ext(u: String): String {
        val e = u.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "")
        return if (e.length in 1..4 && e.all { it.isLetterOrDigit() }) ".$e" else ""
    }

    private suspend fun fetch(url: String, dest: File, expected: Long?, onProgress: (Float) -> Unit) {
        val part = File(dest.path + ".part")
        try {
            val req = Request.Builder().url(url).header("User-Agent", Yt.UA).build()
            Yt.http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                val body = r.body ?: throw IOException("Phản hồi rỗng")
                val total: Long? = expected ?: body.contentLength().takeIf { it > 0 }
                var done = 0L
                part.outputStream().buffered().use { out ->
                    val src = body.byteStream()
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = src.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total != null) onProgress((done.toFloat() / total).coerceAtMost(1f))
                    }
                }
                if (total != null && done < total) throw IOException("YouTube cắt dữ liệu giữa chừng")
            }
            if (!part.renameTo(dest)) throw IOException("Không lưu được file")
        } finally {
            part.delete()
        }
    }
}

class DownloadWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString("id") ?: return Result.failure()
        val t = Track(
            id,
            inputData.getString("title").orEmpty(),
            inputData.getString("artist").orEmpty(),
            inputData.getString("duration").orEmpty(),
            inputData.getString("thumb"),
        )
        Store.queue[id] = t
        Store.progress[id] = 0f
        return try {
            Downloader.run(t)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Store.failed[id] = Failure(t, e.message ?: "Lỗi tải")
            Result.failure()
        } finally {
            Store.queue.remove(id)
            Store.progress.remove(id)
        }
    }
}
