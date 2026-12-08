package com.musikku

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object Library {
    private fun prefs(c: Context) = c.getSharedPreferences("jimusik", Context.MODE_PRIVATE)

    fun load(c: Context, key: String): List<Song> {
        val arr = JSONArray(prefs(c).getString(key, "[]") ?: "[]")
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Song(
                o.getString("title"),
                o.getString("artist"),
                o.getString("url"),
                o.optString("thumb").ifEmpty { null }
            )
        }
    }

    fun save(c: Context, key: String, list: List<Song>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("title", it.title)
                    .put("artist", it.artist)
                    .put("url", it.url)
                    .put("thumb", it.thumbnail ?: "")
            )
        }
        prefs(c).edit().putString(key, arr.toString()).apply()
    }
}
