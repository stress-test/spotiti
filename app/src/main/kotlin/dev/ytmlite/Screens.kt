package dev.ytmlite

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import coil.compose.AsyncImage

fun play(c: MediaController, tracks: List<Track>, index: Int) {
    val items = tracks.map {
        MediaItem.Builder()
            .setMediaId(it.id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(it.title)
                    .setArtist(it.artist)
                    .setArtworkUri(it.thumb?.let(Uri::parse))
                    .build()
            )
            .build()
    }
    c.setMediaItems(items, index, 0L)
    c.prepare()
    c.play()
}

// ---------------------------------------------------------------- Tìm kiếm

@Composable
fun SearchScreen(vm: SearchVm, controller: MediaController?, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            value = vm.query,
            onValueChange = { vm.query = it },
            label = { Text("Tìm bài hát") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.search(); focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth().padding(12.dp),
        )
        if (vm.loading) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        vm.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(vm.results, key = { _, t -> t.id }) { index, t ->
                TrackRow(t, onClick = { controller?.let { play(it, vm.results, index) } }) { TrackMenu(t) }
            }
        }
    }
}

// ---------------------------------------------------------------- Thư viện

@Composable
fun LibraryScreen(controller: MediaController?, modifier: Modifier = Modifier) {
    var section by rememberSaveable { mutableIntStateOf(0) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = section == 0 && open != null) { open = null }

    Column(modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = section) {
            Tab(selected = section == 0, onClick = { section = 0 }, text = { Text("Danh sách phát") })
            Tab(selected = section == 1, onClick = { section = 1 }, text = { Text("Tải về") })
        }
        if (section == 0) {
            val id = open
            if (id == null) PlaylistsScreen(onOpen = { open = it })
            else PlaylistDetail(id, controller, onBack = { open = null })
        } else {
            DownloadsScreen(controller)
        }
    }
}

@Composable
private fun PlaylistsScreen(onOpen: (String) -> Unit) {
    var creating by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Playlist?>(null) }

    Column(Modifier.fillMaxSize()) {
        TextButton(onClick = { creating = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text("＋ Tạo danh sách phát")
        }
        if (Store.playlists.isEmpty()) {
            Text(
                "Chưa có danh sách phát. Bấm ⋮ ở một bài rồi chọn \"Thêm vào danh sách phát\".",
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(Store.playlists.toList(), key = { it.id }) { p ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(p.id) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${p.tracks.size} bài",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { toDelete = p }) { Text("🗑") }
                }
            }
        }
    }

    if (creating) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("Danh sách phát mới") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Tên") })
            },
            confirmButton = {
                TextButton(onClick = { Store.createPlaylist(name); creating = false }) { Text("Tạo") }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Hủy") } },
        )
    }
    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Xóa \"${p.name}\"?") },
            text = { Text("Chỉ xóa danh sách, không xóa bài đã tải.") },
            confirmButton = {
                TextButton(onClick = { Store.deletePlaylist(p.id); toDelete = null }) { Text("Xóa") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Hủy") } },
        )
    }
}

@Composable
private fun PlaylistDetail(id: String, controller: MediaController?, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val pl = Store.playlists.firstOrNull { it.id == id }
    LaunchedEffect(pl == null) { if (pl == null) onBack() }
    if (pl == null) return

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("←") }
            Text(pl.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            TextButton(
                enabled = pl.tracks.isNotEmpty(),
                onClick = { controller?.let { play(it, pl.tracks, 0) } },
            ) { Text("▶ Phát") }
            TextButton(
                enabled = pl.tracks.isNotEmpty(),
                onClick = { pl.tracks.forEach { Downloader.enqueue(ctx, it) } },
            ) { Text("⬇ Tải hết") }
        }
        if (pl.tracks.isEmpty()) {
            Text("Danh sách trống.", modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(pl.tracks, key = { _, t -> t.id }) { index, t ->
                TrackRow(t, onClick = { controller?.let { play(it, pl.tracks, index) } }) {
                    TrackMenu(t, removeLabel = "Xóa khỏi danh sách") { Store.removeFromPlaylist(pl.id, t.id) }
                }
            }
        }
    }
}

@Composable
private fun DownloadsScreen(controller: MediaController?) {
    val ctx = LocalContext.current
    val queued = Store.queue.values.toList()
    val failed = Store.failed.values.toList()
    val done = Store.downloads.toList()

    if (queued.isEmpty() && failed.isEmpty() && done.isEmpty()) {
        Text(
            "Chưa có bài tải về. Bấm ⋮ ở một bài rồi chọn \"Tải về\" để nghe không cần mạng.",
            modifier = Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(queued, key = { "q" + it.id }) { t ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { Downloader.cancel(ctx, t.id) }) { Text("Hủy") }
                }
                LinearProgressIndicator(progress = { Store.progress[t.id] ?: 0f }, modifier = Modifier.fillMaxWidth())
            }
        }
        items(failed, key = { "f" + it.track.id }) { f ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(f.track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "Lỗi: ${f.message}",
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                TextButton(onClick = { Downloader.enqueue(ctx, f.track) }) { Text("Thử lại") }
                TextButton(onClick = { Store.failed.remove(f.track.id) }) { Text("✕") }
            }
        }
        itemsIndexed(done, key = { _, d -> "d" + d.track.id }) { index, d ->
            TrackRow(d.track, onClick = { controller?.let { play(it, done.map { x -> x.track }, index) } }) {
                TrackMenu(d.track)
            }
        }
    }
}

// ---------------------------------------------------------------- Thành phần dùng chung

@Composable
fun TrackRow(t: Track, onClick: () -> Unit, menu: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            model = t.thumb,
            contentDescription = null,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
        )
        Column(Modifier.weight(1f)) {
            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(
                (if (Store.isDownloaded(t.id)) "⬇ " else "") +
                    listOf(t.artist, t.duration).filter { it.isNotEmpty() }.joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        menu()
    }
}

@Composable
fun TrackMenu(t: Track, removeLabel: String? = null, onRemove: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) { Text("⋮") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Thêm vào danh sách phát") },
                onClick = { open = false; picking = true },
            )
            when {
                Store.isDownloaded(t.id) -> DropdownMenuItem(
                    text = { Text("Xóa bản tải về") },
                    onClick = { open = false; Store.removeDownload(t.id) },
                )
                t.id in Store.queue -> DropdownMenuItem(
                    text = { Text("Hủy tải") },
                    onClick = { open = false; Downloader.cancel(ctx, t.id) },
                )
                else -> DropdownMenuItem(
                    text = { Text("Tải về") },
                    onClick = { open = false; Downloader.enqueue(ctx, t) },
                )
            }
            if (removeLabel != null && onRemove != null) {
                DropdownMenuItem(text = { Text(removeLabel) }, onClick = { open = false; onRemove() })
            }
        }
    }
    if (picking) PlaylistPicker(t) { picking = false }
}

@Composable
private fun PlaylistPicker(t: Track, onDismiss: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thêm vào danh sách phát") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (creating) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Tên danh sách") })
                } else {
                    Store.playlists.toList().forEach { p ->
                        TextButton(onClick = { Store.addToPlaylist(p.id, listOf(t)); onDismiss() }) {
                            Text("${p.name} (${p.tracks.size})")
                        }
                    }
                    TextButton(onClick = { creating = true }) { Text("＋ Danh sách mới") }
                }
            }
        },
        confirmButton = {
            if (creating) {
                TextButton(onClick = { Store.addToPlaylist(Store.createPlaylist(name), listOf(t)); onDismiss() }) {
                    Text("Tạo và thêm")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Đóng") } },
    )
}
