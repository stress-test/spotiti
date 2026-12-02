package dev.ytmlite

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Playlist(val id: String, val name: String, val tracks: List<Track>)

/** Bài đã tải: [path] tính từ [Store.root]; [hls] = thư mục HLS cục bộ (index.m3u8), không phải một file m4a. */
data class Download(val track: Track, val path: String, val hls: Boolean)

data class Failure(val track: Track, val message: String)

/**
 * Danh sách phát và bài tải về, lưu trong một file JSON nhỏ (filesDir/library.json).
 * Các danh sách là state của Compose nên giao diện tự cập nhật.
 */
object Store {
    lateinit var root: File
        private set
    private lateinit var db: File
    private var ready = false

    val playlists = mutableStateListOf<Playlist>()
    val downloads = mutableStateListOf<Download>()

    /** Đang tải / chờ tải, tiến độ 0..1, và các lần tải lỗi. */
    val queue = mutableStateMapOf<String, Track>()
    val progress = mutableStateMapOf<String, Float>()
    val failed = mutableStateMapOf<String, Failure>()

    @Synchronized
    fun init(ctx: Context) {
        if (ready) return
        root = File(ctx.filesDir, "music").apply { mkdirs() }
        db = File(ctx.filesDir, "library.json")
        runCatching { load(JSONObject(db.readText())) }
        ready = true
    }

    // ---------------------------------------------------------------- danh sách phát

    @Synchronized
    fun createPlaylist(name: String): String {
        val id = UUID.randomUUID().toString()
        playlists.add(Playlist(id, name.trim().ifEmpty { "Danh sách mới" }, emptyList()))
        save()
        return id
    }

    @Synchronized
    fun deletePlaylist(id: String) {
        playlists.removeAll { it.id == id }
        save()
    }

    @Synchronized
    fun addToPlaylist(id: String, add: List<Track>) {
        val i = playlists.indexOfFirst { it.id == id }
        if (i < 0) return
        val p = playlists[i]
        val have = p.tracks.map { it.id }.toSet()
        playlists[i] = p.copy(tracks = p.tracks + add.distinctBy { it.id }.filter { it.id !in have })
        save()
    }

    @Synchronized
    fun removeFromPlaylist(id: String, trackId: String) {
        val i = playlists.indexOfFirst { it.id == id }
        if (i < 0) return
        val p = playlists[i]
        playlists[i] = p.copy(tracks = p.tracks.filter { it.id != trackId })
        save()
    }

    // ---------------------------------------------------------------- tải về

    fun isDownloaded(id: String): Boolean = downloads.any { it.track.id == id }

    fun fileOf(d: Download): File = File(root, d.path)

    /** Bản tải của [id] nếu file còn trên máy. */
    fun local(id: String): Download? =
        downloads.firstOrNull { it.track.id == id }?.takeIf { fileOf(it).exists() }

    @Synchronized
    fun addDownload(t: Track, path: String, hls: Boolean) {
        downloads.removeAll { it.track.id == t.id }
        downloads.add(0, Download(t, path, hls))
        save()
    }

    @Synchronized
    fun removeDownload(id: String) {
        val d = downloads.firstOrNull { it.track.id == id } ?: return
        downloads.remove(d)
        val f = fileOf(d)
        if (d.hls) f.parentFile?.deleteRecursively() else f.delete()
        save()
    }

    // ---------------------------------------------------------------- lưu / đọc

    private fun trackJson(t: Track) = JSONObject()
        .put("id", t.id).put("title", t.title).put("artist", t.artist).put("duration", t.duration)
        .put("thumb", t.thumb ?: JSONObject.NULL)

    private fun trackOf(j: JSONObject) = Track(
        j.getString("id"), j.optString("title"), j.optString("artist"), j.optString("duration"),
        if (j.isNull("thumb")) null else j.getString("thumb"),
    )

    private fun load(j: JSONObject) {
        val pls = j.optJSONArray("playlists") ?: JSONArray()
        for (i in 0 until pls.length()) {
            val p = pls.getJSONObject(i)
            val ts = p.optJSONArray("tracks") ?: JSONArray()
            playlists.add(
                Playlist(p.getString("id"), p.getString("name"), (0 until ts.length()).map { trackOf(ts.getJSONObject(it)) })
            )
        }
        val ds = j.optJSONArray("downloads") ?: JSONArray()
        for (i in 0 until ds.length()) {
            val d = ds.getJSONObject(i)
            downloads.add(Download(trackOf(d.getJSONObject("track")), d.getString("path"), d.optBoolean("hls")))
        }
    }

    private fun save() {
        val j = JSONObject()
            .put("playlists", JSONArray().also { a ->
                playlists.forEach { p ->
                    a.put(
                        JSONObject().put("id", p.id).put("name", p.name)
                            .put("tracks", JSONArray().also { ta -> p.tracks.forEach { ta.put(trackJson(it)) } })
                    )
                }
            })
            .put("downloads", JSONArray().also { a ->
                downloads.forEach {
                    a.put(JSONObject().put("track", trackJson(it.track)).put("path", it.path).put("hls", it.hls))
                }
            })
        val tmp = File(db.path + ".tmp")
        tmp.writeText(j.toString())
        tmp.renameTo(db)
    }
}
