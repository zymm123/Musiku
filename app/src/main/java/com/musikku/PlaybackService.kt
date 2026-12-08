package com.musikku

import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.io.IOException

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val urlCache = HashMap<String, String>()

    override fun onCreate() {
        super.onCreate()
        val http = OkHttpDataSource.Factory(OkHttpClient())
        val resolving = ResolvingDataSource.Factory(http) { spec ->
            val u = spec.uri.toString()
            if (u.contains("youtube.com/watch")) {
                val real = try {
                    urlCache.getOrPut(u) { runBlocking { MusicRepository.audioUrl(u) } }
                } catch (e: Exception) {
                    throw IOException("Gagal ambil audio: ${e.message}", e)
                }
                spec.withUri(Uri.parse(real))
            } else spec
        }
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolving))
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        session = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}
