@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.musikku

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color as AColor
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed class Sheet {
    data class Menu(val song: Song) : Sheet()
    data class Pick(val song: Song) : Sheet()
    object Eq : Sheet()
    object Speed : Sheet()
    object Sleep : Sheet()
    object Settings : Sheet()
}

class MainActivity : ComponentActivity() {

    // ===================== STATE =====================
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
    private var speed by mutableFloatStateOf(1f)
    private var pitch by mutableFloatStateOf(1f)
    private var sleepLabel by mutableStateOf<String?>(null)
    private var sleepJob: Job? = null
    private var accent by mutableStateOf(Color(0xFF3A3A3A))
    private var tab by mutableIntStateOf(0)
    private var sheet by mutableStateOf<Sheet?>(null)
    private var newPlDialog by mutableStateOf(false)
    private var newPlSong by mutableStateOf<Song?>(null)

    private var query by mutableStateOf("")
    private var results by mutableStateOf(listOf<Song>())
    private var searching by mutableStateOf(false)
    private var hasMore by mutableStateOf(false)
    private var loadingMore = false
    private var searchFilter by mutableIntStateOf(0)
    private var showSuggest by mutableStateOf(false)
    private var suggestions by mutableStateOf(listOf<String>())
    private val searchHistory = mutableStateListOf<String>()

    private var homeRecs by mutableStateOf(listOf<Song>())
    private var artistRecs by mutableStateOf(listOf<Song>())
    private var artistName by mutableStateOf("")

    private val favorites = mutableStateListOf<Song>()
    private val history = mutableStateListOf<Song>()
    private val playlists = mutableStateListOf<Playlist>()

    private var setDataSaver by mutableStateOf(false)
    private var setAutoplay by mutableStateOf(true)
    private var setSkipSilence by mutableStateOf(false)
    private var setHistDays by mutableIntStateOf(0)

    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var eqFreqs = listOf<String>()
    private var eqMin = -1500
    private var eqMax = 1500
    private var eqLevels by mutableStateOf(listOf<Int>())
    private var eqOn by mutableStateOf(false)
    private var bassStrength by mutableIntStateOf(0)

    // ===================== LOGIKA =====================

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()
    private fun saveBool(k: String, v: Boolean) = Library.putBool(this, k, v)
    private fun saveInt(k: String, v: Int) = Library.putInt(this, k, v)
    private fun topSongs(n: Int) = Library.topSongs(this, n)
    private fun topArtists(n: Int) = Library.topArtists(this, n)
    private fun totalPlays() = Library.totalPlays(this)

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

    private fun reloadLibrary() {
        favorites.clear(); favorites.addAll(Library.loadSongs(this, "fav"))
        history.clear(); history.addAll(Library.loadSongs(this, "hist"))
        playlists.clear(); playlists.addAll(Library.loadPlaylists(this))
        searchHistory.clear(); searchHistory.addAll(Library.loadStrings(this, "searches"))
    }

    private fun pruneHistory() {
        if (setHistDays <= 0) return
        val limit = System.currentTimeMillis() - setHistDays * 86_400_000L
        val before = history.size
        history.removeAll { it.ts > 0L && it.ts < limit }
        if (history.size != before) Library.saveSongs(this, "hist", history.toList())
    }

    private fun addHistory(s: Song) {
        if (s.url.isEmpty()) return
        val e = s.copy(ts = System.currentTimeMillis())
        history.removeAll { it.url == s.url }
        history.add(0, e)
        while (history.size > 100) history.removeAt(history.size - 1)
        Library.saveSongs(this, "hist", history.toList())
        Library.bumpPlay(this, e)
    }

    private fun clearHistory() {
        history.clear()
        Library.saveSongs(this, "hist", emptyList())
    }

    private fun isFav(url: String) = favorites.any { it.url == url }

    private fun toggleFav(song: Song) {
        if (song.url.isEmpty()) return
        val i = favorites.indexOfFirst { it.url == song.url }
        if (i >= 0) favorites.removeAt(i) else favorites.add(0, song)
        Library.saveSongs(this, "fav", favorites.toList())
    }

    private fun savePl() = Library.savePlaylists(this, playlists.toList())

    private fun createPlaylist(name: String, first: Song?) {
        val n = name.trim().ifEmpty { "Playlist baru" }
        playlists.add(0, Playlist(System.currentTimeMillis().toString(), n, listOfNotNull(first)))
        savePl()
        toast("Playlist \"$n\" dibuat")
    }

    private fun addToPlaylist(id: String, song: Song) {
        val i = playlists.indexOfFirst { it.id == id }
        if (i < 0) return
        val pl = playlists[i]
        if (pl.songs.any { it.url == song.url }) {
            toast("Sudah ada di ${pl.name}")
            return
        }
        playlists[i] = pl.copy(songs = pl.songs + song)
        savePl()
        toast("Ditambahkan ke ${pl.name}")
    }

    private fun removeFromPlaylist(id: String, url: String) {
        val i = playlists.indexOfFirst { it.id == id }
        if (i < 0) return
        val pl = playlists[i]
        playlists[i] = pl.copy(songs = pl.songs.filter { it.url != url })
        savePl()
    }

    private fun deletePlaylist(id: String) {
        playlists.removeAll { it.id == id }
        savePl()
    }

    private fun playSong(song: Song) {
        val c = controller ?: return
        loading = true
        c.setMediaItem(song.toItem())
        c.prepare()
        c.play()
        if (!setAutoplay) return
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
        if (c.mediaItemCount == 0) { playSong(song); return }
        c.addMediaItem(c.currentMediaItemIndex + 1, song.toItem())
        toast("Diputar berikutnya")
    }

    private fun queueEnd(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) { playSong(song); return }
        c.addMediaItem(song.toItem())
        toast("Ditambahkan ke antrean")
    }

    private fun clearQueue() {
        val c = controller ?: return
        val n = c.mediaItemCount
        val i = c.currentMediaItemIndex
        if (i + 1 < n) c.removeMediaItems(i + 1, n)
    }

    private fun togglePlay() {
        controller?.let { if (it.isPlaying) it.pause() else it.play() }
    }

    private fun addSearchHistory(q: String) {
        searchHistory.remove(q)
        searchHistory.add(0, q)
        while (searchHistory.size > 15) searchHistory.removeAt(searchHistory.size - 1)
        Library.saveStrings(this, "searches", searchHistory.toList())
    }

    private fun doSearch(q: String = query) {
        val t = q.trim()
        if (t.isEmpty()) return
        query = t
        showSuggest = false
        searching = true
        addSearchHistory(t)
        val f = when (searchFilter) { 1 -> "music_songs"; 2 -> "videos"; else -> null }
        lifecycleScope.launch {
            runCatching { MusicRepository.search(t, f) }
                .onSuccess { results = it.songs; hasMore = it.hasMore }
                .onFailure { toast("Gagal cari: ${it.message}") }
            searching = false
        }
    }

    private fun loadMore() {
        if (loadingMore) return
        loadingMore = true
        lifecycleScope.launch {
            runCatching { MusicRepository.searchMore() }
                .onSuccess { r -> results = results + r.songs; hasMore = r.hasMore }
                .onFailure { hasMore = false }
            loadingMore = false
        }
    }

    private fun loadHome() {
        lifecycleScope.launch {
            runCatching {
                val seed = history.firstOrNull()
                if (seed != null) MusicRepository.related(seed.url)
                else MusicRepository.search("lagu indonesia terpopuler").songs
            }.onSuccess { homeRecs = it }
            val top = topArtists(1).firstOrNull()?.first
            if (top != null) {
                artistName = top
                runCatching { MusicRepository.search(top).songs }
                    .onSuccess { artistRecs = it.take(12) }
            }
        }
    }

    private fun setSleep(minutes: Int?) {
        sleepJob?.cancel()
        controller?.volume = 1f
        if (minutes == null) { sleepLabel = null; return }
        val end = System.currentTimeMillis() + minutes * 60_000L
        sleepJob = lifecycleScope.launch {
            while (true) {
                val left = end - System.currentTimeMillis()
                if (left <= 0) break
                sleepLabel = fmt(left)
                if (left < 10_000) controller?.volume = left / 10_000f
                delay(500)
            }
            controller?.pause()
            controller?.volume = 1f
            sleepLabel = null
        }
    }

    private fun setSpeedPitch(s: Float, p: Float) {
        speed = s
        pitch = p
        controller?.setPlaybackParameters(PlaybackParameters(s, p))
    }

    private fun applyPlayerSettings() {
        PlaybackService.playerRef?.skipSilenceEnabled = setSkipSilence
    }

    private fun ensureEq() {
        if (eq != null) return
        val id = PlaybackService.playerRef?.audioSessionId ?: 0
        if (id == 0) { toast("Putar lagu dulu supaya equalizer siap"); return }
        try {
            val z = Equalizer(0, id)
            val n = z.numberOfBands.toInt()
            eqMin = z.bandLevelRange[0].toInt()
            eqMax = z.bandLevelRange[1].toInt()
            eqFreqs = (0 until n).map { b ->
                val hz = z.getCenterFreq(b.toShort()) / 1000
                if (hz >= 1000) "${hz / 1000}kHz" else "${hz}Hz"
            }
            val saved = Library.loadStrings(this, "eq")
            val lv = (0 until n).map { saved.getOrNull(it)?.toIntOrNull() ?: 0 }
            lv.forEachIndexed { i, v -> z.setBandLevel(i.toShort(), v.toShort()) }
            val on = Library.getBool(this, "eqOn", false)
            z.setEnabled(on)
            val bb = BassBoost(0, id)
            val bs = Library.getInt(this, "bass", 0)
            bb.setStrength(bs.toShort())
            bb.setEnabled(on && bs > 0)
            eq = z
            bass = bb
            bassStrength = bs
            eqOn = on
            eqLevels = lv
        } catch (e: Exception) {
            toast("Equalizer tidak didukung: ${e.message}")
        }
    }

    private fun applyEqOn(on: Boolean) {
        try { eq?.setEnabled(on); bass?.setEnabled(on && bassStrength > 0) } catch (e: Exception) {}
        eqOn = on
        saveBool("eqOn", on)
    }

    private fun setBand(i: Int, v: Int) {
        try { eq?.setBandLevel(i.toShort(), v.toShort()) } catch (e: Exception) {}
        eqLevels = eqLevels.toMutableList().also { it[i] = v }
        Library.saveStrings(this, "eq", eqLevels.map { it.toString() })
    }

    private fun applyBass(v: Int) {
        bassStrength = v
        try { bass?.setStrength(v.toShort()); bass?.setEnabled(eqOn && v > 0) } catch (e: Exception) {}
        saveInt("bass", v)
    }

    private fun applyPreset(name: String) {
        val n = eqLevels.size
        if (n == 0) return
        for (i in 0 until n) {
            val t = if (n > 1) i / (n - 1f) else 0f
            val v = when (name) {
                "Bass" -> eqMax * 0.8f * (1f - t)
                "Treble" -> eqMax * 0.8f * t
                "Vokal" -> eqMax * 0.7f * (1f - abs(t - 0.5f) * 2f)
                else -> 0f
            }
            setBand(i, v.toInt())
        }
    }

    private fun share(song: Song) {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "${song.title}\n${song.url}")
        }
        startActivity(Intent.createChooser(i, "Bagikan lagu"))
    }

    private fun openYt(song: Song) {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(song.url)))
    }

    private fun copyBackup() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("JiMusik", Library.exportAll(this)))
        toast("Cadangan disalin. Tempel di WhatsApp/catatan untuk disimpan.")
    }

    private fun restoreBackup() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val t = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
        if (Library.importAll(this, t)) {
            reloadLibrary()
            toast("Berhasil dipulihkan")
        } else {
            toast("Isi clipboard bukan cadangan JiMusik")
        }
    }

    // ===================== SIKLUS HIDUP =====================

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

        setDataSaver = Library.getBool(this, "dataSaver", false)
        MusicRepository.dataSaver = setDataSaver
        setAutoplay = Library.getBool(this, "autoplay", true)
        setSkipSilence = Library.getBool(this, "skipSilence", false)
        setHistDays = Library.getInt(this, "histDays", 0)
        reloadLibrary()
        pruneHistory()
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
                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { shuffle = shuffleModeEnabled }
                override fun onRepeatModeChanged(repeatMode: Int) { repeat = repeatMode }
                override fun onTimelineChanged(timeline: Timeline, reason: Int) { queueVer++ }
                override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                    speed = playbackParameters.speed
                    pitch = playbackParameters.pitch
                }
                override fun onPlayerError(error: PlaybackException) {
                    toast("Gagal memutar: ${error.message}")
                }
            })
            syncCurrent(c)
            playing = c.isPlaying
            shuffle = c.shuffleModeEnabled
            repeat = c.repeatMode
            controller = c
            applyPlayerSettings()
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
        try { eq?.release(); bass?.release() } catch (e: Exception) {}
        controller?.release()
        super.onDestroy()
    }

    // ===================== KERANGKA =====================

    @Composable
    private fun App() {
        var showPlayer by remember { mutableStateOf(false) }
        val ctx = LocalContext.current
        BackHandler(enabled = showPlayer) { showPlayer = false }
        LaunchedEffect(curArt) {
            val u = curArt
            if (u != null) extractAccent(ctx, u)?.let { accent = it }
        }

        Box(Modifier.fillMaxSize().background(Ink)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = tab,
                        transitionSpec = {
                            val dir = if (targetState > initialState) 1 else -1
                            (fadeIn(tween(260)) + slideInHorizontally(tween(260)) { dir * it / 8 }) togetherWith
                                (fadeOut(tween(160)) + slideOutHorizontally(tween(160)) { -dir * it / 8 })
                        },
                        label = "tabs"
                    ) { t ->
                        when (t) {
                            0 -> HomeScreen()
                            1 -> SearchScreen()
                            else -> LibraryScreen()
                        }
                    }
                }
                AnimatedVisibility(visible = curUrl.isNotEmpty()) {
                    MiniPlayer { showPlayer = true }
                }
                NavBar()
            }
            AnimatedVisibility(
                visible = showPlayer,
                enter = slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(tween(200)),
                exit = slideOutVertically(tween(280)) { it } + fadeOut(tween(200))
            ) {
                PlayerScreen { showPlayer = false }
            }
            Sheets()
            if (newPlDialog) NewPlaylistDialog()
        }
    }

    @Composable
    private fun NavBar() {
        val tabs = listOf(
            "Beranda" to Icons.Default.Home,
            "Cari" to Icons.Default.Search,
            "Koleksi" to Icons.Default.LibraryMusic
        )
        Row(Modifier.fillMaxWidth().background(Ink).navigationBarsPadding().padding(vertical = 4.dp)) {
            tabs.forEachIndexed { i, (label, icon) ->
                val sel = tab == i
                val col by animateColorAsState(if (sel) Fg else Dim, tween(250), label = "navc")
                val sc by animateFloatAsState(
                    if (sel) 1.18f else 1f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "navs"
                )
                Column(
                    Modifier.weight(1f).bounceClick { tab = i }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        icon, null, tint = col,
                        modifier = Modifier.size(26.dp).graphicsLayer { scaleX = sc; scaleY = sc }
                    )
                    Text(label, color = col, fontSize = 11.sp)
                }
            }
        }
    }

    // ===================== KOMPONEN =====================

    @Composable
    private fun SongRow(song: Song, onRemove: (() -> Unit)? = null) {
        val active = song.url == curUrl
        Row(
            Modifier.fillMaxWidth().appear()
                .bounceClick(onLongClick = { sheet = Sheet.Menu(song) }) { playSong(song) }
                .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Cover(
                song.thumbnail,
                Modifier.size(56.dp).then(if (active) Modifier.glow(8.dp, 10.dp, 0.5f, accent) else Modifier)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (active) {
                        EqBars(playing, Fg, Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        song.title,
                        color = if (active) Fg else Color(0xFFDDDDDD),
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                Text(song.artist, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            HeartButton(isFav(song.url)) { toggleFav(song) }
            if (onRemove != null) {
                IconButton(onClick = onRemove) { Icon(Icons.Default.Close, null, tint = Dim) }
            }
            IconButton(onClick = { sheet = Sheet.Menu(song) }) {
                Icon(Icons.Default.MoreVert, null, tint = Dim)
            }
        }
    }

    @Composable
    private fun SongCard(s: Song) {
        Column(
            Modifier.width(140.dp).appear()
                .bounceClick(onLongClick = { sheet = Sheet.Menu(s) }) { playSong(s) }
        ) {
            Cover(s.thumbnail, Modifier.size(140.dp).glow(10.dp, 12.dp, 0.18f, accent), 12.dp)
            Text(
                s.title, color = Fg, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp)
            )
            Text(s.artist, color = Dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    @Composable
    private fun MiniPlayer(onOpen: () -> Unit) {
        val acc by animateColorAsState(accent, tween(900), label = "macc")
        var mp by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(controller) {
            while (true) {
                controller?.let { c ->
                    val d = c.duration
                    mp = if (d > 0) (c.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
                }
                delay(500)
            }
        }
        val prog by animateFloatAsState(mp, tween(500, easing = LinearEasing), label = "mprog")
        Column(
            Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                .bounceClick(onClick = onOpen)
                .glow(10.dp, 14.dp, 0.25f, acc)
                .clip(RoundedCornerShape(14.dp))
                .background(lerp(Panel, acc, 0.35f))
        ) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(curArt, Modifier.size(44.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(curTitle, color = Fg, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(curArtist, color = Color(0xFFDDDDDD), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { togglePlay() }) {
                    Crossfade(targetState = playing, animationSpec = tween(200), label = "mpp") { p ->
                        Icon(if (p) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Fg)
                    }
                }
                IconButton(onClick = { controller?.seekToNext() }) {
                    Icon(Icons.Default.SkipNext, null, tint = Fg)
                }
            }
            if (loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = Fg, trackColor = Color.Transparent)
            } else {
                LinearProgressIndicator(
                    progress = { prog },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = Fg, trackColor = Color.Transparent
                )
            }
        }
    }

    // ===================== BERANDA =====================

    @Composable
    private fun HomeScreen() {
        val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val greet = when {
            h < 11 -> "Selamat pagi"
            h < 15 -> "Selamat siang"
            h < 18 -> "Selamat sore"
            else -> "Selamat malam"
        }
        val quick = (favorites + history).distinctBy { it.url }.take(6)
        val recent = history.take(12)

        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Logo(48.dp)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("JiMusik", color = Fg, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        Text(greet, color = Dim, fontSize = 14.sp)
                    }
                    IconButton(onClick = { sheet = Sheet.Settings }) {
                        Icon(Icons.Default.Settings, null, tint = Fg)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (quick.isNotEmpty()) {
                item {
                    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        quick.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { s ->
                                    Row(
                                        Modifier.weight(1f).height(56.dp).appear()
                                            .bounceClick(onLongClick = { sheet = Sheet.Menu(s) }) { playSong(s) }
                                            .clip(RoundedCornerShape(8.dp)).background(Panel),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Cover(s.thumbnail, Modifier.size(56.dp), 0.dp)
                                        Text(
                                            s.title, color = Fg, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp)
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            if (recent.isNotEmpty()) {
                item { SectionTitle("Terakhir diputar") }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) { items(recent) { SongCard(it) } }
                }
            }
            item { SectionTitle("Jelajahi") }
            item { GenreGrid() }
            if (artistRecs.isNotEmpty()) {
                item { SectionTitle("Karena kamu suka $artistName") }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) { items(artistRecs) { SongCard(it) } }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { SectionTitle("Rekomendasi untukmu") }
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
    private fun GenreGrid() {
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            genres.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { g ->
                        GenreCard(g, Modifier.weight(1f)) {
                            tab = 1
                            searchFilter = 0
                            doSearch(g.q)
                        }
                    }
                }
            }
        }
    }

    // ===================== CARI =====================

    @Composable
    private fun SearchScreen() {
        val fm = LocalFocusManager.current
        LaunchedEffect(query, showSuggest) {
            if (showSuggest && query.length >= 2) {
                delay(250)
                suggestions = runCatching { MusicRepository.suggestions(query) }.getOrDefault(emptyList())
            } else {
                suggestions = emptyList()
            }
        }
        Column(Modifier.fillMaxSize()) {
            SectionTitle("Cari")
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; showSuggest = true },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                placeholder = { Text("Lagu, artis, atau DJ…") },
                trailingIcon = {
                    Row {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = ""; results = emptyList(); hasMore = false }) {
                                Icon(Icons.Default.Clear, null, tint = Dim)
                            }
                        }
                        IconButton(onClick = { doSearch(); fm.clearFocus() }) {
                            Icon(Icons.Default.Search, null, tint = Fg)
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { doSearch(); fm.clearFocus() }),
                colors = fieldColors()
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Semua", "Lagu", "Video").forEachIndexed { i, l ->
                    Pill(l, searchFilter == i) {
                        searchFilter = i
                        if (query.isNotBlank()) doSearch()
                    }
                }
            }
            if (searching) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Fg, trackColor = Panel)

            Box(Modifier.weight(1f)) {
                when {
                    showSuggest && suggestions.isNotEmpty() -> LazyColumn(Modifier.fillMaxSize()) {
                        items(suggestions) { s ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .bounceClick { query = s; doSearch(s); fm.clearFocus() }
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Search, null, tint = Dim, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(14.dp))
                                Text(s, color = Fg)
                            }
                        }
                    }
                    results.isEmpty() && !searching -> LazyColumn(Modifier.fillMaxSize()) {
                        if (searchHistory.isNotEmpty()) {
                            item {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) { SectionTitle("Pencarian terakhir") }
                                    TextButton(onClick = {
                                        searchHistory.clear()
                                        Library.saveStrings(this@MainActivity, "searches", emptyList())
                                    }) { Text("Hapus", color = Dim) }
                                }
                            }
                            items(searchHistory.take(8)) { h ->
                                Row(
                                    Modifier.fillMaxWidth()
                                        .bounceClick { query = h; doSearch(h); fm.clearFocus() }
                                        .padding(horizontal = 20.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.History, null, tint = Dim, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(14.dp))
                                    Text(h, color = Fg, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                        item { SectionTitle("Jelajahi") }
                        item { GenreGrid() }
                    }
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        items(results) { SongRow(it) }
                        if (hasMore) {
                            item {
                                LaunchedEffect(results.size) { loadMore() }
                                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = Fg, modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ===================== KOLEKSI =====================

    @Composable
    private fun LibraryScreen() {
        var sub by remember { mutableIntStateOf(0) }
        var openId by remember { mutableStateOf<String?>(null) }
        BackHandler(enabled = openId != null) { openId = null }

        Column(Modifier.fillMaxSize()) {
            SectionTitle("Koleksi")
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Pill("Favorit", sub == 0) { sub = 0; openId = null }
                Pill("Playlist", sub == 1) { sub = 1; openId = null }
                Pill("Riwayat", sub == 2) { sub = 2; openId = null }
                Pill("Statistik", sub == 3) { sub = 3; openId = null }
            }
            Spacer(Modifier.height(8.dp))
            AnimatedContent(
                targetState = Pair(sub, openId),
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
                label = "lib"
            ) { (s, oid) ->
                when {
                    s == 0 -> SongListPane(favorites.toList(), "Belum ada favorit. Tap ♥ di lagu mana pun.", null)
                    s == 1 && oid == null -> PlaylistsPane { openId = it }
                    s == 1 -> PlaylistDetail(oid ?: "") { openId = null }
                    s == 2 -> SongListPane(history.toList(), "Belum ada riwayat putar.") { clearHistory() }
                    else -> StatsPane()
                }
            }
        }
    }

    @Composable
    private fun SongListPane(list: List<Song>, empty: String, onClear: (() -> Unit)?) {
        Column(Modifier.fillMaxSize()) {
            if (list.isNotEmpty()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Pill("▶ Putar semua", true) { playList(list, false) }
                    Pill("Acak", false) { playList(list, true) }
                    if (onClear != null) Pill("Hapus semua", false) { onClear() }
                }
            } else {
                Text(empty, color = Dim, modifier = Modifier.padding(16.dp))
            }
            LazyColumn(Modifier.weight(1f)) { items(list) { SongRow(it) } }
        }
    }

    @Composable
    private fun PlaylistsPane(onOpen: (String) -> Unit) {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Row(
                    Modifier.fillMaxWidth().bounceClick { newPlSong = null; newPlDialog = true }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(Panel),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Default.Add, null, tint = Fg) }
                    Spacer(Modifier.width(12.dp))
                    Text("Playlist baru", color = Fg, fontSize = 16.sp)
                }
            }
            items(playlists.toList()) { pl ->
                Row(
                    Modifier.fillMaxWidth().appear().bounceClick { onOpen(pl.id) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Cover(pl.songs.firstOrNull()?.thumbnail, Modifier.size(56.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(pl.name, color = Fg, fontSize = 16.sp, maxLines = 1)
                        Text("${pl.songs.size} lagu", color = Dim, fontSize = 13.sp)
                    }
                }
            }
        }
    }

    @Composable
    private fun PlaylistDetail(id: String, onBack: () -> Unit) {
        val pl = playlists.firstOrNull { it.id == id }
        if (pl == null) {
            LaunchedEffect(Unit) { onBack() }
            return
        }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Fg) }
                Text(pl.name, color = Fg, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                IconButton(onClick = { deletePlaylist(id); onBack() }) { Icon(Icons.Default.Delete, null, tint = Dim) }
            }
            if (pl.songs.isEmpty()) {
                Text("Playlist kosong. Tambahkan lagu lewat menu ⋮ di lagu mana pun.", color = Dim, modifier = Modifier.padding(16.dp))
            } else {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("▶ Putar semua", true) { playList(pl.songs, false) }
                    Pill("Acak", false) { playList(pl.songs, true) }
                }
            }
            LazyColumn(Modifier.weight(1f)) {
                items(pl.songs) { s -> SongRow(s, onRemove = { removeFromPlaylist(id, s.url) }) }
            }
        }
    }

    @Composable
    private fun StatsPane() {
        val songs = remember(history.size, queueVer) { topSongs(5) }
        val artists = remember(history.size, queueVer) { topArtists(5) }
        val total = remember(history.size, queueVer) { totalPlays() }
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(18.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF7F00FF), Color(0xFFFF4D6D))))
                        .padding(20.dp)
                ) {
                    Column {
                        Text("$total", color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Bold)
                        Text("lagu sudah kamu putar", color = Color(0xFFFFE6F0), fontSize = 14.sp)
                    }
                }
            }
            if (songs.isEmpty()) {
                item { Text("Belum ada data. Putar beberapa lagu dulu!", color = Dim, modifier = Modifier.padding(16.dp)) }
            } else {
                item { SectionTitle("Lagu teratas") }
                itemsIndexed(songs) { i, (s, n) ->
                    Row(
                        Modifier.fillMaxWidth().appear().bounceClick { playSong(s) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${i + 1}", color = Dim, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp))
                        Cover(s.thumbnail, Modifier.size(48.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.title, color = Fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.artist, color = Dim, fontSize = 12.sp, maxLines = 1)
                        }
                        Text("${n}×", color = Dim)
                    }
                }
                item { SectionTitle("Artis teratas") }
                val maxN = artists.firstOrNull()?.second ?: 1
                items(artists) { (name, n) -> ArtistBar(name, n, maxN) }
            }
        }
    }

    @Composable
    private fun ArtistBar(name: String, n: Int, max: Int) {
        var go by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { go = true }
        val frac by animateFloatAsState(
            if (go) n / max.toFloat() else 0f,
            tween(900, easing = FastOutSlowInEasing),
            label = "bar"
        )
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row {
                Text(name, color = Fg, maxLines = 1, modifier = Modifier.weight(1f))
                Text("${n}×", color = Dim)
            }
            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Panel)) {
                Box(
                    Modifier.fillMaxWidth(frac).fillMaxHeight().clip(RoundedCornerShape(4.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFF7F00FF), Color(0xFFFF4D6D))))
                )
            }
        }
    }

    // ===================== PEMUTAR PENUH =====================

    @Composable
    private fun PlayerScreen(onClose: () -> Unit) {
        var pos by remember { mutableLongStateOf(0L) }
        var dur by remember { mutableLongStateOf(0L) }
        var dragging by remember { mutableStateOf(false) }
        var drag by remember { mutableFloatStateOf(0f) }
        var showLyrics by remember { mutableStateOf(false) }
        var lyrics by remember { mutableStateOf<Lyrics?>(null) }
        var lyState by remember { mutableIntStateOf(0) }
        val acc by animateColorAsState(accent, tween(900), label = "pacc")

        LaunchedEffect(controller) {
            while (true) {
                controller?.let { c ->
                    if (!dragging) pos = c.currentPosition
                    dur = c.duration.coerceAtLeast(0L)
                }
                delay(250)
            }
        }
        LaunchedEffect(curUrl, showLyrics) {
            if (!showLyrics || curUrl.isEmpty()) return@LaunchedEffect
            lyState = 1
            lyrics = null
            val l = runCatching { LyricsRepo.fetch(curTitle, curArtist) }.getOrNull()
            lyrics = l
            lyState = if (l == null || l.lines.isEmpty()) 2 else 3
        }

        val queue = remember(queueVer, curUrl) {
            val c = controller
            if (c == null) emptyList<Pair<Int, MediaItem>>()
            else ((c.currentMediaItemIndex + 1) until c.mediaItemCount).map { it to c.getMediaItemAt(it) }.take(60)
        }
        val target = if (dragging) drag else if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
        val progress by animateFloatAsState(
            target, tween(if (dragging) 0 else 300, easing = LinearEasing), label = "prog"
        )
        val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
            0.35f, 0.75f,
            infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "p"
        )

        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(lerp(acc, Color.Black, 0.55f), Ink, Ink))
            )
        ) {
            LazyColumn(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Default.KeyboardArrowDown, null, tint = Fg, modifier = Modifier.size(32.dp))
                        }
                        Text("Sedang diputar", color = Color(0xFFDDDDDD), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        IconButton(onClick = { sheet = Sheet.Menu(currentSong()) }) {
                            Icon(Icons.Default.MoreVert, null, tint = Fg)
                        }
                    }
                }
                item {
                    Crossfade(targetState = showLyrics, animationSpec = tween(350), label = "lyr") { lyr ->
                        if (!lyr) {
                            val scale by animateFloatAsState(
                                if (playing) 1f else 0.88f,
                                spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow),
                                label = "art"
                            )
                            Crossfade(targetState = curArt, animationSpec = tween(600), label = "artc") { art ->
                                Cover(
                                    art,
                                    Modifier.fillMaxWidth().padding(28.dp).aspectRatio(1f)
                                        .graphicsLayer { scaleX = scale; scaleY = scale }
                                        .glow(28.dp, 22.dp, 0.5f, acc),
                                    22.dp
                                )
                            }
                        } else {
                            LyricsPanel(lyState, lyrics, pos)
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(curTitle, color = Fg, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(curArtist, color = Color(0xFFDDDDDD), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        HeartButton(isFav(curUrl)) { toggleFav(currentSong()) }
                    }
                }
                item {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Slider(
                            value = progress,
                            onValueChange = { dragging = true; drag = it },
                            onValueChangeFinished = {
                                val t = (drag * dur).toLong()
                                controller?.seekTo(t)
                                pos = t
                                dragging = false
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = Fg, activeTrackColor = Fg, inactiveTrackColor = Color(0x44FFFFFF)
                            )
                        )
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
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
                                .bounceClick { togglePlay() }
                                .glow(18.dp, 100.dp, if (playing) pulse else 0.3f, acc)
                                .clip(CircleShape).background(Fg),
                            contentAlignment = Alignment.Center
                        ) {
                            Crossfade(targetState = playing, animationSpec = tween(200), label = "bigpp") { p ->
                                Icon(
                                    if (p) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    null, tint = Ink, modifier = Modifier.size(40.dp)
                                )
                            }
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
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        ToolBtn(Icons.Default.Subject, "Lirik", showLyrics) { showLyrics = !showLyrics }
                        ToolBtn(
                            Icons.Default.Speed,
                            if (speed != 1f || pitch != 1f) "${speed}x" else "Kecepatan",
                            speed != 1f || pitch != 1f
                        ) { sheet = Sheet.Speed }
                        ToolBtn(Icons.Default.Equalizer, "EQ", eqOn) { ensureEq(); sheet = Sheet.Eq }
                        ToolBtn(Icons.Default.Bedtime, sleepLabel ?: "Timer", sleepLabel != null) { sheet = Sheet.Sleep }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { SectionTitle("Antrean berikutnya") }
                        if (queue.isNotEmpty()) {
                            TextButton(onClick = { clearQueue() }) { Text("Bersihkan", color = Dim) }
                        }
                    }
                }
                items(queue) { (index, item) ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { controller?.seekTo(index, 0L); controller?.play() }
                            .padding(start = 20.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Cover(item.mediaMetadata.artworkUri?.toString(), Modifier.size(44.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.mediaMetadata.title?.toString() ?: "", color = Fg, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.mediaMetadata.artist?.toString() ?: "", color = Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { controller?.removeMediaItem(index) }) {
                            Icon(Icons.Default.Close, null, tint = Dim)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun LyricsPanel(state: Int, lyrics: Lyrics?, pos: Long) {
        Box(Modifier.fillMaxWidth().height(380.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            when {
                state == 1 -> CircularProgressIndicator(color = Fg)
                state != 3 || lyrics == null -> Text(
                    "Lirik belum ditemukan untuk lagu ini.",
                    color = Dim, textAlign = TextAlign.Center
                )
                else -> {
                    val list = rememberLazyListState()
                    val cur = if (lyrics.synced) lyrics.lines.indexOfLast { it.timeMs <= pos + 250 } else -1
                    LaunchedEffect(cur) {
                        if (cur >= 0) list.animateScrollToItem((cur - 2).coerceAtLeast(0))
                    }
                    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(vertical = 120.dp)) {
                        itemsIndexed(lyrics.lines) { i, line ->
                            val active = i == cur || !lyrics.synced
                            val col by animateColorAsState(
                                if (active) Fg else Color(0x80FFFFFF), tween(300), label = "lc"
                            )
                            val sc by animateFloatAsState(if (i == cur) 1.06f else 1f, tween(300), label = "ls")
                            Text(
                                line.text, color = col, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.fillMaxWidth()
                                    .graphicsLayer {
                                        scaleX = sc; scaleY = sc
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                    }
                                    .bounceClick { if (lyrics.synced) controller?.seekTo(line.timeMs) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // ===================== SHEET & DIALOG =====================

    @Composable
    private fun Sheets() {
        val s = sheet ?: return
        ModalBottomSheet(
            onDismissRequest = { sheet = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF141414),
            contentColor = Fg
        ) {
            when (s) {
                is Sheet.Menu -> MenuSheet(s.song)
                is Sheet.Pick -> PickSheet(s.song)
                is Sheet.Eq -> EqSheet()
                is Sheet.Speed -> SpeedSheet()
                is Sheet.Sleep -> SleepSheet()
                is Sheet.Settings -> SettingsSheet()
            }
        }
    }

    @Composable
    private fun MenuSheet(song: Song) {
        val fav = isFav(song.url)
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(song.thumbnail, Modifier.size(56.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(song.title, color = Fg, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, color = Dim, fontSize = 13.sp, maxLines = 1)
                }
            }
            SheetItem(Icons.Default.SkipNext, "Putar berikutnya") { queueNext(song); sheet = null }
            SheetItem(Icons.Default.Add, "Tambah ke antrean") { queueEnd(song); sheet = null }
            SheetItem(Icons.Default.LibraryAdd, "Tambah ke playlist") { sheet = Sheet.Pick(song) }
            SheetItem(
                if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                if (fav) "Hapus dari favorit" else "Tambah ke favorit"
            ) { toggleFav(song); sheet = null }
            SheetItem(Icons.Default.Radio, "Mulai radio dari lagu ini") { playSong(song); sheet = null }
            SheetItem(Icons.Default.Share, "Bagikan") { share(song); sheet = null }
            SheetItem(Icons.Default.Link, "Buka di YouTube") { openYt(song); sheet = null }
        }
    }

    @Composable
    private fun PickSheet(song: Song) {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Text("Tambah ke playlist", color = Fg, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            SheetItem(Icons.Default.Add, "Playlist baru") { newPlSong = song; newPlDialog = true; sheet = null }
            playlists.forEach { pl ->
                SheetItem(Icons.Default.LibraryMusic, "${pl.name} (${pl.songs.size})") {
                    addToPlaylist(pl.id, song)
                    sheet = null
                }
            }
        }
    }

    @Composable
    private fun SleepSheet() {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text("Timer tidur", color = Fg, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            listOf(5, 15, 30, 45, 60, 90).forEach { m ->
                SheetItem(Icons.Default.Bedtime, "$m menit") { setSleep(m); sheet = null }
            }
            if (sleepLabel != null) {
                SheetItem(Icons.Default.Close, "Matikan timer (sisa $sleepLabel)") { setSleep(null); sheet = null }
            }
        }
    }

    @Composable
    private fun SpeedSheet() {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp)) {
            Text("Kecepatan & gaya", color = Fg, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Normal", speed == 1f && pitch == 1f) { setSpeedPitch(1f, 1f) }
                Pill("Slowed", speed == 0.85f && pitch == 0.85f) { setSpeedPitch(0.85f, 0.85f) }
                Pill("Nightcore", speed == 1.25f && pitch == 1.25f) { setSpeedPitch(1.25f, 1.25f) }
                Pill("Sped up", speed == 1.15f && pitch == 1f) { setSpeedPitch(1.15f, 1f) }
            }
            Spacer(Modifier.height(16.dp))
            Text("Kecepatan: ${"%.2f".format(speed)}x", color = Dim)
            Slider(
                value = speed,
                onValueChange = { setSpeedPitch((it * 20).roundToInt() / 20f, pitch) },
                valueRange = 0.5f..2f
            )
            Text("Nada: ${"%.2f".format(pitch)}x", color = Dim)
            Slider(
                value = pitch,
                onValueChange = { setSpeedPitch(speed, (it * 20).roundToInt() / 20f) },
                valueRange = 0.5f..2f
            )
            Spacer(Modifier.height(12.dp))
        }
    }

    @Composable
    private fun EqSheet() {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Equalizer", color = Fg, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Switch(checked = eqOn, onCheckedChange = { applyEqOn(it) })
            }
            if (eqLevels.isEmpty()) {
                Text("Equalizer belum siap. Putar lagu dulu, lalu buka lagi.", color = Dim, modifier = Modifier.padding(vertical = 12.dp))
            } else {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Normal", "Bass", "Vokal", "Treble").forEach { n -> Pill(n, false) { applyPreset(n) } }
                }
                eqLevels.forEachIndexed { i, lv ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(eqFreqs.getOrElse(i) { "" }, color = Dim, fontSize = 12.sp, modifier = Modifier.width(60.dp))
                        Slider(
                            value = lv.toFloat(),
                            onValueChange = { setBand(i, it.toInt()) },
                            valueRange = eqMin.toFloat()..eqMax.toFloat(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text("Bass boost", color = Dim, fontSize = 12.sp)
                Slider(value = bassStrength.toFloat(), onValueChange = { applyBass(it.toInt()) }, valueRange = 0f..1000f)
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    @Composable
    private fun SettingsSheet() {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
            Text("Pengaturan", color = Fg, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            SwitchRow("Hemat kuota", "Pakai kualitas audio lebih rendah", setDataSaver) {
                setDataSaver = it
                MusicRepository.dataSaver = it
                MusicRepository.clearCache()
                saveBool("dataSaver", it)
            }
            SwitchRow("Putar rekomendasi otomatis", "Lagu serupa masuk antrean", setAutoplay) {
                setAutoplay = it
                saveBool("autoplay", it)
            }
            SwitchRow("Lewati bagian hening", "Memotong jeda sunyi di lagu", setSkipSilence) {
                setSkipSilence = it
                saveBool("skipSilence", it)
                applyPlayerSettings()
            }
            Spacer(Modifier.height(8.dp))
            Text("Hapus riwayat otomatis", color = Fg, fontSize = 16.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Mati", setHistDays == 0) { setHistDays = 0; saveInt("histDays", 0) }
                Pill("7 hari", setHistDays == 7) { setHistDays = 7; saveInt("histDays", 7); pruneHistory() }
                Pill("30 hari", setHistDays == 30) { setHistDays = 30; saveInt("histDays", 30); pruneHistory() }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Hapus riwayat", false) { clearHistory(); toast("Riwayat dihapus") }
                Pill("Hapus statistik", false) { Library.clearStats(this@MainActivity); toast("Statistik dihapus") }
            }
            Spacer(Modifier.height(16.dp))
            Text("Cadangan (favorit, playlist, riwayat)", color = Fg, fontSize = 16.sp)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Salin cadangan", true) { copyBackup() }
                Pill("Pulihkan dari clipboard", false) { restoreBackup() }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    @Composable
    private fun NewPlaylistDialog() {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newPlDialog = false },
            containerColor = Panel,
            title = { Text("Playlist baru", color = Fg) },
            text = {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    placeholder = { Text("Nama playlist") }, colors = fieldColors()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    createPlaylist(name, newPlSong)
                    newPlSong = null
                    newPlDialog = false
                }) { Text("Buat", color = Fg) }
            },
            dismissButton = {
                TextButton(onClick = { newPlDialog = false }) { Text("Batal", color = Dim) }
            }
        )
    }
}
