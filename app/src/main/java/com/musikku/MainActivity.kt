package com.musikku

import android.Manifest
import android.content.ComponentName
import android.graphics.Color as AColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Ink = Color.Black
private val Panel = Color(0xFF121212)
private val Dim = Color(0xFF9A9A9A)
private val Fg = Color.White
private val BW = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

private fun Modifier.glow(radius: Dp = 12.dp, corner: Dp = 12.dp, alpha: Float = 0.25f): Modifier =
    this.drawBehind {
        val r = radius.toPx()
        val steps = 8
        for (i in steps downTo 1) {
            val g = r * i / steps
            drawRoundRect(
                color = Color.White.copy(alpha = alpha / steps),
                topLeft = Offset(-g, -g),
                size = Size(size.width + g * 2, size.height + g * 2),
                cornerRadius = CornerRadius(corner.toPx() + g)
            )
        }
    }

private fun fmt(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
private fun Logo(dp: Dp) {
    Canvas(Modifier.size(dp)) {
        val r = this.size.minDimension * 0.3f
        for (i in 8 downTo 1) {
            drawCircle(Color.White.copy(alpha = 0.04f), radius = r * (1f + 0.6f * i / 8f))
        }
        drawCircle(Color.White, radius = r)
        drawCircle(Color.Black, radius = r * 0.2f, center = Offset(center.x - r * 0.44f, center.y - r * 0.27f))
        drawCircle(Color.Black, radius = r * 0.2f, center = Offset(center.x + r * 0.44f, center.y - r * 0.27f))
    }
}

@Composable
private fun Cover(url: String?, modifier: Modifier = Modifier, radius: Dp = 8.dp) {
    Box(modifier.clip(RoundedCornerShape(radius)).background(Panel), contentAlignment = Alignment.Center) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = BW,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(Icons.Default.MusicNote, null, tint = Dim)
        }
    }
}

@Composable
private fun Pill(label: String, filled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .then(if (filled) Modifier.glow(8.dp, 50.dp, 0.3f) else Modifier)
            .clip(RoundedCornerShape(50))
            .background(if (filled) Fg else Panel)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(label, color = if (filled) Ink else Fg, fontSize = 14.sp)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, color = Fg, fontSize = 20.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
    )
}

class MainActivity : ComponentActivity() {
    private var controller by mutableStateOf<MediaController?>(null)
    private var curTitle by mutableStateOf("")
    private var curArtist by mutableStateOf("")
    private var curArt by mutableStateOf<String?>(null)
    private var curUrl by mutableStateOf("")
    private var playing by mutableStateOf(false)
    private var loading by mutableStateOf(false)
    private var shuffle by mutableStateOf(false)
    private var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF)
    private var queueVer by mutableIntStateOf(0)
    private var sleepLabel by mutableStateOf<String?>(null)
    private var sleepJob: Job? = null

    private var query by mutableStateOf("")
    private var results by mutableStateOf(listOf<Song>())
    private var searching by mutableStateOf(false)
    private var homeRecs by mutableStateOf(listOf<Song>())

    private val favorites = mutableStateListOf<Song>()
    private val history = mutableStateListOf<Song>()

    // ---------- logika ----------

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    private fun Song.toItem() = MediaItem.Builder()
        .setUri(url)
        .setMediaId(url)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setArtworkUri(thumbnail?.let { Uri.parse(it) })
                .build()
        ).build()

    private fun MediaItem.toSong() = Song(
        mediaMetadata.title?.toString() ?: "",
        mediaMetadata.artist?.toString() ?: "",
        mediaId,
        mediaMetadata.artworkUri?.toString()
    )

    private fun syncCurrent(c: Player) {
        val item = c.currentMediaItem
        curUrl = item?.mediaId ?: ""
        curTitle = item?.mediaMetadata?.title?.toString() ?: ""
        curArtist = item?.mediaMetadata?.artist?.toString() ?: ""
        curArt = item?.mediaMetadata?.artworkUri?.toString()
    }

    private fun currentSong() = Song(curTitle, curArtist, curUrl, curArt)

    private fun addHistory(s: Song) {
        if (s.url.isEmpty()) return
        history.removeAll { it.url == s.url }
        history.add(0, s)
        while (history.size > 50) history.removeAt(history.size - 1)
        Library.save(this, "hist", history.toList())
    }

    private fun isFav(url: String) = favorites.any { it.url == url }

    private fun toggleFav(song: Song) {
        if (song.url.isEmpty()) return
        val i = favorites.indexOfFirst { it.url == song.url }
        if (i >= 0) favorites.removeAt(i) else favorites.add(0, song)
        Library.save(this, "fav", favorites.toList())
    }

    private fun playSong(song: Song) {
        val c = controller ?: return
        loading = true
        c.setMediaItem(song.toItem())
        c.prepare()
        c.play()
        lifecycleScope.launch {
            runCatching { MusicRepository.related(song.url) }
                .onSuccess { list ->
                    val cur = controller
                    if (cur != null && cur.currentMediaItem?.mediaId == song.url) {
                        cur.addMediaItems(list.filter { it.url != song.url }.map { it.toItem() })
                    }
                }
                .onFailure { toast("Rekomendasi gagal: ${it.message}") }
        }
    }

    private fun playList(list: List<Song>, shuffled: Boolean) {
        val c = controller ?: return
        if (list.isEmpty()) return
        val l = if (shuffled) list.shuffled() else list
        loading = true
        c.setMediaItems(l.map { it.toItem() })
        c.prepare()
        c.play()
    }

    private fun queueNext(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) {
            playSong(song)
            return
        }
        c.addMediaItem(c.currentMediaItemIndex + 1, song.toItem())
        toast("Diputar berikutnya: ${song.title}")
    }

    private fun togglePlay() {
        controller?.let { if (it.isPlaying) it.pause() else it.play() }
    }

    private fun doSearch() {
        if (query.isBlank()) return
        searching = true
        lifecycleScope.launch {
            runCatching { MusicRepository.search(query.trim()) }
                .onSuccess { results = it }
                .onFailure { toast("Gagal cari: ${it.message}") }
            searching = false
        }
    }

    private fun loadHome() {
        lifecycleScope.launch {
            runCatching {
                val seed = history.firstOrNull()
                if (seed != null) MusicRepository.related(seed.url)
                else MusicRepository.search("lagu indonesia terpopuler")
            }.onSuccess { homeRecs = it }
                .onFailure { toast("Gagal memuat rekomendasi: ${it.message}") }
        }
    }

    private fun setSleep(minutes: Int?) {
        sleepJob?.cancel()
        if (minutes == null) {
            sleepLabel = null
            return
        }
        sleepLabel = "$minutes mnt"
        sleepJob = lifecycleScope.launch {
            delay(minutes * 60_000L)
            controller?.pause()
            sleepLabel = null
        }
    }

    // ---------- siklus hidup ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = AColor.BLACK
        window.navigationBarColor = AColor.BLACK
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        favorites.addAll(Library.load(this, "fav"))
        history.addAll(Library.load(this, "hist"))
        loadHome()

        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        future.addListener({
            val c = future.get()
            c.addListener(object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    syncCurrent(c)
                    mediaItem?.let { addHistory(it.toSong()) }
                    queueVer++
                }
                override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) { syncCurrent(c) }
                override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    loading = playbackState == Player.STATE_BUFFERING
                }
                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                    shuffle = shuffleModeEnabled
                }
                override fun onRepeatModeChanged(repeatMode: Int) { repeat = repeatMode }
                override fun onTimelineChanged(timeline: Timeline, reason: Int) { queueVer++ }
                override fun onPlayerError(error: PlaybackException) {
                    toast("Gagal memutar: ${error.message}")
                }
            })
            syncCurrent(c)
            playing = c.isPlaying
            shuffle = c.shuffleModeEnabled
            repeat = c.repeatMode
            controller = c
        }, ContextCompat.getMainExecutor(this))

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Fg, onPrimary = Ink, background = Ink, surface = Ink, onSurface = Fg
                )
            ) {
                Surface(Modifier.fillMaxSize(), color = Ink) { App() }
            }
        }
    }

    override fun onDestroy() {
        controller?.release()
        super.onDestroy()
    }

    // ---------- tampilan ----------

    @Composable
    private fun App() {
        var tab by remember { mutableIntStateOf(0) }
        var showPlayer by remember { mutableStateOf(false) }
        BackHandler(enabled = showPlayer) { showPlayer = false }

        Box(Modifier.fillMaxSize().background(Ink)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        0 -> HomeScreen()
                        1 -> SearchScreen()
                        else -> LibraryScreen()
                    }
                }
                if (curUrl.isNotEmpty()) MiniPlayer { showPlayer = true }
                NavBar(tab) { tab = it }
            }
            AnimatedVisibility(
                visible = showPlayer,
                enter = slideInVertically { it },
                exit = slideOutVertically { it }
            ) {
                PlayerScreen { showPlayer = false }
            }
        }
    }

    @Composable
    private fun NavBar(tab: Int, onTab: (Int) -> Unit) {
        val tabs = listOf(
            "Beranda" to Icons.Default.Home,
            "Cari" to Icons.Default.Search,
            "Koleksi" to Icons.Default.LibraryMusic
        )
        Row(Modifier.fillMaxWidth().background(Ink).navigationBarsPadding().padding(vertical = 6.dp)) {
            tabs.forEachIndexed { i, (label, icon) ->
                val sel = tab == i
                Column(
                    Modifier.weight(1f).clickable { onTab(i) }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        icon, null, tint = if (sel) Fg else Dim,
                        modifier = Modifier.size(26.dp)
                            .then(if (sel) Modifier.glow(8.dp, 20.dp, 0.35f) else Modifier)
                    )
                    Text(label, color = if (sel) Fg else Dim, fontSize = 11.sp)
                }
            }
        }
    }

    @Composable
    private fun SongRow(song: Song) {
        val active = song.url == curUrl
        Row(
            Modifier.fillMaxWidth().clickable { playSong(song) }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Cover(
                song.thumbnail,
                Modifier.size(56.dp).then(if (active) Modifier.glow(8.dp, 8.dp, 0.5f) else Modifier)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    song.title,
                    color = if (active) Fg else Color(0xFFDDDDDD),
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Text(song.artist, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { queueNext(song) }) {
                Icon(Icons.Default.Add, null, tint = Dim)
            }
            IconButton(onClick = { toggleFav(song) }) {
                Icon(
                    if (isFav(song.url)) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    null, tint = Fg
                )
            }
        }
    }

    @Composable
    private fun HomeScreen() {
        val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val greet = when {
            h < 11 -> "Selamat pagi"
            h < 15 -> "Selamat siang"
            h < 18 -> "Selamat sore"
            else -> "Selamat malam"
        }
        val recent = history.take(10)
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Logo(48.dp)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("JiMusik", color = Fg, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        Text(greet, color = Dim, fontSize = 14.sp)
                    }
                }
            }
            if (recent.isNotEmpty()) {
                item { SectionTitle("Terakhir diputar") }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(recent) { s ->
                            Column(Modifier.width(130.dp).clickable { playSong(s) }) {
                                Cover(s.thumbnail, Modifier.size(130.dp).glow(8.dp, 8.dp, 0.15f))
                                Text(
                                    s.title, color = Fg, fontSize = 13.sp, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionTitle("Rekomendasi untukmu")
                    TextButton(onClick = { loadHome() }) { Text("Muat ulang", color = Dim) }
                }
            }
            if (homeRecs.isEmpty()) {
                item { Text("Memuat…", color = Dim, modifier = Modifier.padding(16.dp)) }
            }
            items(homeRecs) { SongRow(it) }
        }
    }

    @Composable
    private fun SearchScreen() {
        Column(Modifier.fillMaxSize()) {
            SectionTitle("Cari")
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                placeholder = { Text("Lagu, artis, atau DJ…") },
                trailingIcon = {
                    IconButton(onClick = { doSearch() }) {
                        Icon(Icons.Default.Search, null, tint = Fg)
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Fg,
                    unfocusedBorderColor = Color(0xFF444444),
                    cursorColor = Fg,
                    unfocusedTextColor = Fg,
                    focusedPlaceholderColor = Dim,
                    unfocusedPlaceholderColor = Dim
                )
            )
            if (searching) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().padding(top = 8.dp), color = Fg, trackColor = Panel
                )
            }
            if (results.isEmpty() && !searching) {
                Text(
                    "Ketik judul lagu atau artis, lalu tekan cari.",
                    color = Dim, modifier = Modifier.padding(16.dp)
                )
            }
            LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
                items(results) { SongRow(it) }
            }
        }
    }

    @Composable
    private fun LibraryScreen() {
        var sub by remember { mutableIntStateOf(0) }
        val list = if (sub == 0) favorites.toList() else history.toList()
        Column(Modifier.fillMaxSize()) {
            SectionTitle("Koleksi")
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Favorit (${favorites.size})", sub == 0) { sub = 0 }
                Pill("Riwayat", sub == 1) { sub = 1 }
            }
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("▶ Putar semua", true) { playList(list, false) }
                Pill("Acak", false) { playList(list, true) }
            }
            if (list.isEmpty()) {
                Text(
                    if (sub == 0) "Belum ada favorit. Tap ♥ di lagu mana pun."
                    else "Belum ada riwayat putar.",
                    color = Dim, modifier = Modifier.padding(16.dp)
                )
            }
            LazyColumn(Modifier.weight(1f)) {
                items(list) { SongRow(it) }
            }
        }
    }

    @Composable
    private fun MiniPlayer(onOpen: () -> Unit) {
        Column(
            Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                .glow(10.dp, 14.dp, 0.2f)
                .clip(RoundedCornerShape(14.dp))
                .background(Panel)
                .clickable(onClick = onOpen)
        ) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(curArt, Modifier.size(44.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(curTitle, color = Fg, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(curArtist, color = Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { togglePlay() }) {
                    Icon(
                        if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        null, tint = Fg
                    )
                }
                IconButton(onClick = { controller?.seekToNext() }) {
                    Icon(Icons.Default.SkipNext, null, tint = Fg)
                }
            }
            if (loading) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().height(2.dp), color = Fg, trackColor = Panel
                )
            }
        }
    }

    @Composable
    private fun PlayerScreen(onClose: () -> Unit) {
        var pos by remember { mutableLongStateOf(0L) }
        var dur by remember { mutableLongStateOf(0L) }
        var dragging by remember { mutableStateOf(false) }
        var drag by remember { mutableFloatStateOf(0f) }
        var sleepMenu by remember { mutableStateOf(false) }

        LaunchedEffect(controller) {
            while (true) {
                val c = controller
                if (c != null) {
                    if (!dragging) pos = c.currentPosition
                    dur = c.duration.coerceAtLeast(0L)
                }
                delay(400)
            }
        }

        val queue = remember(queueVer, curUrl) {
            val c = controller
            if (c == null) emptyList<Pair<Int, MediaItem>>()
            else ((c.currentMediaItemIndex + 1) until c.mediaItemCount)
                .map { it to c.getMediaItemAt(it) }.take(60)
        }

        LazyColumn(
            Modifier.fillMaxSize().background(Ink).statusBarsPadding().navigationBarsPadding()
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.KeyboardArrowDown, null, tint = Fg, modifier = Modifier.size(32.dp))
                    }
                    Text(
                        "Sedang diputar", color = Dim, fontSize = 13.sp,
                        textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                    )
                    Box {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            sleepLabel?.let { Text(it, color = Fg, fontSize = 12.sp) }
                            IconButton(onClick = { sleepMenu = true }) {
                                Icon(Icons.Default.Bedtime, null, tint = if (sleepLabel != null) Fg else Dim)
                            }
                        }
                        DropdownMenu(
                            expanded = sleepMenu,
                            onDismissRequest = { sleepMenu = false },
                            modifier = Modifier.background(Panel)
                        ) {
                            listOf(15, 30, 45, 60).forEach { m ->
                                DropdownMenuItem(
                                    text = { Text("$m menit", color = Fg) },
                                    onClick = { setSleep(m); sleepMenu = false }
                                )
                            }
                            if (sleepLabel != null) {
                                DropdownMenuItem(
                                    text = { Text("Matikan timer", color = Fg) },
                                    onClick = { setSleep(null); sleepMenu = false }
                                )
                            }
                        }
                    }
                }
            }
            item {
                Cover(
                    curArt,
                    Modifier.fillMaxWidth().padding(28.dp).aspectRatio(1f).glow(26.dp, 20.dp, 0.35f),
                    radius = 20.dp
                )
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            curTitle, color = Fg, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        Text(curArtist, color = Dim, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { toggleFav(currentSong()) }) {
                        Icon(
                            if (isFav(curUrl)) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            null, tint = Fg
                        )
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Slider(
                        value = if (dragging) drag
                        else if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f,
                        onValueChange = { dragging = true; drag = it },
                        onValueChangeFinished = {
                            val target = (drag * dur).toLong()
                            controller?.seekTo(target)
                            pos = target
                            dragging = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Fg,
                            activeTrackColor = Fg,
                            inactiveTrackColor = Color(0xFF3A3A3A)
                        )
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(fmt(if (dragging) (drag * dur).toLong() else pos), color = Dim, fontSize = 12.sp)
                        Text(if (loading) "Memuat…" else fmt(dur), color = Dim, fontSize = 12.sp)
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { controller?.shuffleModeEnabled = !shuffle }) {
                        Icon(Icons.Default.Shuffle, null, tint = if (shuffle) Fg else Dim)
                    }
                    IconButton(onClick = { controller?.seekToPrevious() }) {
                        Icon(Icons.Default.SkipPrevious, null, tint = Fg, modifier = Modifier.size(36.dp))
                    }
                    Box(
                        Modifier.size(72.dp)
                            .glow(16.dp, 100.dp, 0.5f)
                            .clip(CircleShape)
                            .background(Fg)
                            .clickable { togglePlay() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            null, tint = Ink, modifier = Modifier.size(40.dp)
                        )
                    }
                    IconButton(onClick = { controller?.seekToNext() }) {
                        Icon(Icons.Default.SkipNext, null, tint = Fg, modifier = Modifier.size(36.dp))
                    }
                    IconButton(onClick = {
                        controller?.repeatMode = when (repeat) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                            else -> Player.REPEAT_MODE_OFF
                        }
                    }) {
                        Icon(
                            if (repeat == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                            null, tint = if (repeat != Player.REPEAT_MODE_OFF) Fg else Dim
                        )
                    }
                }
            }
            item { SectionTitle("Antrean berikutnya") }
            items(queue) { (index, item) ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { controller?.seekTo(index, 0L); controller?.play() }
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Cover(item.mediaMetadata.artworkUri?.toString(), Modifier.size(44.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            item.mediaMetadata.title?.toString() ?: "", color = Fg, fontSize = 14.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            item.mediaMetadata.artist?.toString() ?: "", color = Dim, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
