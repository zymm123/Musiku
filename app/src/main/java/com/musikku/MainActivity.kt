package com.musikku

import android.Manifest
import android.content.ComponentName
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var controller by mutableStateOf<MediaController?>(null)
    private var nowTitle by mutableStateOf("Belum ada lagu")
    private var playing by mutableStateOf(false)

    private fun Song.toItem() = MediaItem.Builder()
        .setUri(url)
        .setMediaId(url)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setArtist(artist).build()
        ).build()

    private fun playSong(song: Song) {
        val c = controller ?: return
        c.setMediaItem(song.toItem())
        c.prepare()
        c.play()
        lifecycleScope.launch {
            runCatching { MusicRepository.related(song.url) }
                .onSuccess { list -> c.addMediaItems(list.map { it.toItem() }) }
                .onFailure {
                    Toast.makeText(this@MainActivity, "Rekomendasi gagal: ${it.message}", Toast.LENGTH_LONG).show()
                }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        future.addListener({
            val c = future.get()
            c.addListener(object : Player.Listener {
                override fun onMediaMetadataChanged(m: MediaMetadata) {
                    nowTitle = m.title?.toString() ?: "Belum ada lagu"
                }
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    playing = isPlaying
                }
            })
            controller = c
        }, ContextCompat.getMainExecutor(this))

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) { Screen() }
            }
        }
    }

    @Composable
    private fun Screen() {
        var query by remember { mutableStateOf("") }
        var results by remember { mutableStateOf(listOf<Song>()) }
        var loading by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()

        Column(Modifier.fillMaxSize().statusBarsPadding().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("Cari lagu") }
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    if (query.isBlank()) return@Button
                    loading = true
                    scope.launch {
                        runCatching { MusicRepository.search(query) }
                            .onSuccess { results = it }
                            .onFailure {
                                Toast.makeText(this@MainActivity, "Gagal cari: ${it.message}", Toast.LENGTH_LONG).show()
                            }
                        loading = false
                    }
                }) { Text("Cari") }
            }

            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))

            LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
                items(results) { song ->
                    Column(
                        Modifier.fillMaxWidth()
                            .clickable { playSong(song) }
                            .padding(vertical = 10.dp)
                    ) {
                        Text(song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                        Text(song.artist, style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                }
            }

            Card(Modifier.fillMaxWidth().navigationBarsPadding()) {
                Column(Modifier.padding(12.dp)) {
                    Text(nowTitle, maxLines = 2, style = MaterialTheme.typography.titleSmall)
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Button(onClick = { controller?.seekToPrevious() }) { Text("Prev") }
                        Button(onClick = {
                            controller?.let { if (it.isPlaying) it.pause() else it.play() }
                        }) { Text(if (playing) "Pause" else "Play") }
                        Button(onClick = { controller?.seekToNext() }) { Text("Next") }
                    }
                }
            }
        }
    }
}
