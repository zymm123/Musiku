package com.musikku

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Playlist(val id: String, val name: String, val songs: List<Song>)

object Library {
    private fun p(c: Context) = c.getSharedPreferences("jimusik", Context.MODE_PRIVATE)

    private fun toJ(s: Song) = JSONObject()
        .put("title", s.title).put("artist", s.artist).put("url", s.url)
        .put("thumb", s.thumbnail ?: "").put("ts", s.ts)

    private fun fromJ(o: JSONObject) = Song(
        o.optString("title"), o.optString("artist"), o.optString("url"),
        o.optString("thumb").ifEmpty { null }, o.optLong("ts", 0L)
    )

    private fun parse(raw: String?): List<Song> {
        val a = JSONArray(raw ?: "[]")
        return (0 until a.length()).map { fromJ(a.getJSONObject(it)) }
    }

    private fun arr(list: List<Song>): JSONArray {
        val a = JSONArray()
        list.forEach { a.put(toJ(it)) }
        return a
    }

    fun loadSongs(c: Context, key: String): List<Song> = parse(p(c).getString(key, "[]"))

    fun saveSongs(c: Context, key: String, list: List<Song>) {
        p(c).edit().putString(key, arr(list).toString()).apply()
    }

    fun loadPlaylists(c: Context): List<Playlist> {
        val a = JSONArray(p(c).getString("playlists", "[]") ?: "[]")
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Playlist(o.getString("id"), o.getString("name"), parse(o.getJSONArray("songs").toString()))
        }
    }

    fun savePlaylists(c: Context, list: List<Playlist>) {
        val a = JSONArray()
        list.forEach { pl ->
            a.put(JSONObject().put("id", pl.id).put("name", pl.name).put("songs", arr(pl.songs)))
        }
        p(c).edit().putString("playlists", a.toString()).apply()
    }

    fun loadStrings(c: Context, key: String): List<String> {
        val a = JSONArray(p(c).getString(key, "[]") ?: "[]")
        return (0 until a.length()).map { a.getString(it) }
    }

    fun saveStrings(c: Context, key: String, list: List<String>) {
        p(c).edit().putString(key, JSONArray(list).toString()).apply()
    }

    fun getBool(c: Context, k: String, d: Boolean) = p(c).getBoolean(k, d)
    fun putBool(c: Context, k: String, v: Boolean) { p(c).edit().putBoolean(k, v).apply() }
    fun getInt(c: Context, k: String, d: Int) = p(c).getInt(k, d)
    fun putInt(c: Context, k: String, v: Int) { p(c).edit().putInt(k, v).apply() }

    // ---------- statistik ----------

    fun bumpPlay(c: Context, s: Song) {
        val o = JSONObject(p(c).getString("stats", "{}") ?: "{}")
        val e = o.optJSONObject(s.url) ?: toJ(s).put("n", 0)
        e.put("n", e.optInt("n", 0) + 1)
        o.put(s.url, e)
        p(c).edit().putString("stats", o.toString()).apply()
    }

    fun topSongs(c: Context, limit: Int): List<Pair<Song, Int>> {
        val o = JSONObject(p(c).getString("stats", "{}") ?: "{}")
        return o.keys().asSequence()
            .map { k -> val e = o.getJSONObject(k); fromJ(e) to e.optInt("n") }
            .sortedByDescending { it.second }
            .take(limit).toList()
    }

    fun topArtists(c: Context, limit: Int): List<Pair<String, Int>> =
        topSongs(c, 100000)
            .filter { it.first.artist.isNotBlank() }
            .groupBy { it.first.artist }
            .map { (a, l) -> a to l.sumOf { it.second } }
            .sortedByDescending { it.second }
            .take(limit)

    fun totalPlays(c: Context): Int = topSongs(c, 100000).sumOf { it.second }

    fun clearStats(c: Context) { p(c).edit().putString("stats", "{}").apply() }

    // ---------- cadangan ----------

    fun exportAll(c: Context): String = JSONObject()
        .put("fav", JSONArray(p(c).getString("fav", "[]") ?: "[]"))
        .put("hist", JSONArray(p(c).getString("hist", "[]") ?: "[]"))
        .put("playlists", JSONArray(p(c).getString("playlists", "[]") ?: "[]"))
        .put("stats", JSONObject(p(c).getString("stats", "{}") ?: "{}"))
        .toString()

    fun importAll(c: Context, raw: String): Boolean = try {
        val o = JSONObject(raw)
        p(c).edit()
            .putString("fav", (o.optJSONArray("fav") ?: JSONArray()).toString())
            .putString("hist", (o.optJSONArray("hist") ?: JSONArray()).toString())
            .putString("playlists", (o.optJSONArray("playlists") ?: JSONArray()).toString())
            .putString("stats", (o.optJSONObject("stats") ?: JSONObject()).toString())
            .apply()
        true
    } catch (e: Exception) {
        false
    }
}
