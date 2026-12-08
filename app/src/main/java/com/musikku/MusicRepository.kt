package com.musikku

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.localization.Localization

data class Song(
    val title: String,
    val artist: String,
    val url: String,
    val thumbnail: String?
)

object MusicRepository {
    private var ready = false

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
        thumbnail = thumbnails.firstOrNull()?.url
    )

    suspend fun search(query: String): List<Song> = withContext(Dispatchers.IO) {
        init()
        val info = org.schabi.newpipe.extractor.search.SearchInfo.getInfo(
            ServiceList.YouTube,
            ServiceList.YouTube.searchQHFactory.fromQuery(query)
        )
        info.relatedItems.filterIsInstance<StreamInfoItem>().map { it.toSong() }
    }

    suspend fun audioUrl(videoUrl: String): String = withContext(Dispatchers.IO) {
        init()
        val info = StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
        info.audioStreams.maxByOrNull { it.averageBitrate }!!.content
    }

    suspend fun related(videoUrl: String): List<Song> = withContext(Dispatchers.IO) {
        init()
        val info = StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
        info.relatedItems.filterIsInstance<StreamInfoItem>().map { it.toSong() }
    }
}
