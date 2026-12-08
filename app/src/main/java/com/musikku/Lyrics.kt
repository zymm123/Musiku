package com.musikku

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder

data class LyricLine(val timeMs: Long, val text: String)
data class Lyrics(val lines: List<LyricLine>, val synced: Boolean)

object LyricsRepo {
    private val client = OkHttpClient()
    private val cache = HashMap<String, Lyrics?>()
    private val lrc = Regex("\\[(\\d+):(\\d+)(?:[.:](\\d+))?]\\s*(.*)")
    private val junk = Regex(
        "\\b(official|lyrics?|lirik|video|music|audio|hd|4k|mv|full|song|ft|feat)\\b\\.?",
        RegexOption.IGNORE_CASE
    )

    private fun clean(t: String) = t
        .replace(Regex("\\(.*?\\)|\\[.*?\\]|【.*?】"), " ")
        .replace(junk, " ")
        .replace(Regex("[|\"“”]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun parseLrc(s: String): List<LyricLine> = s.lines().mapNotNull { line ->
        val m = lrc.find(line.trim()) ?: return@mapNotNull null
        val (mm, ss, frac, text) = m.destructured
        if (text.isBlank()) return@mapNotNull null
        val ms = mm.toLong() * 60000 + ss.toLong() * 1000 +
            (if (frac.isEmpty()) 0L else frac.padEnd(3, '0').take(3).toLong())
        LyricLine(ms, text.trim())
    }.sortedBy { it.timeMs }

    suspend fun fetch(title: String, artist: String): Lyrics? {
        val key = "$title|$artist"
        if (cache.containsKey(key)) return cache[key]
        val res = withContext(Dispatchers.IO) { download(clean(title)) }
        cache[key] = res
        return res
    }

    private fun download(q: String): Lyrics? {
        if (q.isBlank()) return null
        val url = "https://lrclib.net/api/search?q=" + URLEncoder.encode(q, "UTF-8")
        val req = Request.Builder().url(url).header("User-Agent", "JiMusik/3.0").build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            val arr = JSONArray(r.body?.string() ?: "[]")
            var plain: String? = null
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val synced = o.optString("syncedLyrics", "")
                if (synced.isNotBlank() && synced != "null") {
                    val lines = parseLrc(synced)
                    if (lines.isNotEmpty()) return Lyrics(lines, true)
                }
                if (plain == null) {
                    val pl = o.optString("plainLyrics", "")
                    if (pl.isNotBlank() && pl != "null") plain = pl
                }
            }
            val pl = plain ?: return null
            return Lyrics(pl.lines().filter { it.isNotBlank() }.map { LyricLine(0L, it.trim()) }, false)
        }
    }
}
