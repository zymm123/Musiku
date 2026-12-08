package com.musikku

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler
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
    val thumbnail: String?,
    val ts: Long = 0L
)

data class SearchResult(val songs: List<Song>, val hasMore: Boolean)

object MusicRepository {
    @Volatile var dataSaver = false
    private var ready = false
    private val cache = ConcurrentHashMap<String, StreamInfo>()
    private var lastHandler: SearchQueryHandler? = null
    private var lastPage: Page? = null

    @Synchronized
    private fun init() {
        if (!ready) {
            NewPipe.init(YtDownloader(), Localization("id", "ID"))
            ready = true
        }
    }

    private fun StreamInfoItem.toSong() = Song(
        title = name,
        artist = (uploaderName ?: "").removeSuffix(" - Topic"),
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

    suspend fun search(query: String, filter: String? = null): SearchResult = withContext(Dispatchers.IO) {
        init()
        val handler = if (filter == null) {
            ServiceList.YouTube.searchQHFactory.fromQuery(query)
        } else {
            ServiceList.YouTube.searchQHFactory.fromQuery(query, listOf(filter), "")
        }
        val res = SearchInfo.getInfo(ServiceList.YouTube, handler)
        lastHandler = handler
        lastPage = res.nextPage
        SearchResult(
            res.relatedItems.filterIsInstance<StreamInfoItem>().map { it.toSong() },
            Page.isValid(res.nextPage)
        )
    }

    suspend fun searchMore(): SearchResult = withContext(Dispatchers.IO) {
        val h = lastHandler
        val pg = lastPage
        if (h == null || pg == null || !Page.isValid(pg)) {
            return@withContext SearchResult(emptyList(), false)
        }
        val res = SearchInfo.getMoreItems(ServiceList.YouTube, h, pg)
        lastPage = res.nextPage
        SearchResult(
            res.items.filterIsInstance<StreamInfoItem>().map { it.toSong() },
            Page.isValid(res.nextPage)
        )
    }

    suspend fun suggestions(q: String): List<String> = withContext(Dispatchers.IO) {
        init()
        ServiceList.YouTube.suggestionExtractor.suggestionList(q).take(8)
    }

    fun audioUrlSync(videoUrl: String): String {
        val all: List<AudioStream> = info(videoUrl).audioStreams
        val prog = all.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.ifEmpty { all }
        val pick = prog.filter { it.format == MediaFormat.M4A }.ifEmpty { prog }
        val best = if (dataSaver) {
            pick.minByOrNull { if (it.averageBitrate > 0) it.averageBitrate else Int.MAX_VALUE }
        } else {
            pick.maxByOrNull { it.averageBitrate }
        } ?: throw IllegalStateException("Audio tidak ditemukan")
        return best.content
    }

    suspend fun related(videoUrl: String): List<Song> = withContext(Dispatchers.IO) {
        info(videoUrl).relatedItems.filterIsInstance<StreamInfoItem>().map { it.toSong() }
    }
}
