package com.musikku

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.ConcurrentHashMap

data class Song(
    val title: String,
    val artist: String,
    val url: String,
    val thumbnail: String?
)

object MusicRepository {
    private var ready = false
    private val cache = ConcurrentHashMap<String, StreamInfo>()

    @Synchronized
    private fun init() {
        if (!ready) {
            NewPipe.init(YtDownloader(), Localization("id", "ID"))
            ready = true
        }
    }

    private fun StreamInfoItem.toSong() = Song(
        title = name,
        artist = uploaderName ?: "",
        url = url,
        thumbnail = thumbnails.maxByOrNull { it.height }?.url
    )

    private fun info(url: String): StreamInfo {
        init()
        cache[url]?.let { return it }
        val i = StreamInfo.getInfo(ServiceList.YouTube, url)
        if (cache.size > 20) cache.clear()
        cache[url] = i
        return i
    }

    fun clearCache() {
        cache.clear()
    }

    suspend fun search(query: String): List<Song> = withContext(Dispatchers.IO) {
        init()
        val result = SearchInfo.getInfo(
            ServiceList.YouTube,
            ServiceList.YouTube.searchQHFactory.fromQuery(query)
        )
        result.relatedItems.filterIsInstance<StreamInfoItem>().map { it.toSong() }
    }

    fun audioUrlSync(videoUrl: String): String {
        val all: List<AudioStream> = info(videoUrl).audioStreams
        val prog = all.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.ifEmpty { all }
        val best = prog.filter { it.format == MediaFormat.M4A }.ifEmpty { prog }
            .maxByOrNull { it.averageBitrate }
            ?: throw IllegalStateException("Audio tidak ditemukan")
        return best.content
    }

    suspend fun related(videoUrl: String): List<Song> = withContext(Dispatchers.IO) {
        info(videoUrl).relatedItems.filterIsInstance<StreamInfoItem>().map { it.toSong() }
    }
}
