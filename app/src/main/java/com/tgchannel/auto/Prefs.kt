package com.tgchannel.auto

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object Prefs {
    private const val MAX_UNREAD = 10

    private fun sp(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    const val DEFAULT_CHANNEL = "tlknewsua"
    const val DEFAULT_INTERVAL_SEC = 2

    fun channel(c: Context): String = sp(c).getString("channel", DEFAULT_CHANNEL).orEmpty()

    /** Новый канал: забываем, что уже видели, чтобы не путать посты разных каналов. */
    fun resetChannel(c: Context, channel: String) {
        sp(c).edit()
            .putString("channel", channel)
            .putLong("lastId", 0L)
            .putString("title", "@$channel")
            .remove("unread")
            .apply()
    }

    fun enabled(c: Context): Boolean = sp(c).getBoolean("enabled", false)
    fun setEnabled(c: Context, on: Boolean) = sp(c).edit().putBoolean("enabled", on).apply()

    fun intervalSec(c: Context): Int = sp(c).getInt("pollSec", DEFAULT_INTERVAL_SEC)
    fun setIntervalSec(c: Context, seconds: Int) = sp(c).edit().putInt("pollSec", seconds).apply()

    fun lastId(c: Context): Long = sp(c).getLong("lastId", 0L)
    fun setLastId(c: Context, id: Long) = sp(c).edit().putLong("lastId", id).apply()

    fun title(c: Context): String = sp(c).getString("title", null) ?: "@${channel(c)}"
    fun setTitle(c: Context, title: String) = sp(c).edit().putString("title", title).apply()

    fun unread(c: Context): List<Post> {
        val raw = sp(c).getString("unread", null) ?: return emptyList()
        val arr = JSONArray(raw)
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Post(o.getLong("id"), o.getString("text"), o.getLong("time"))
        }
    }

    fun addUnread(c: Context, posts: List<Post>) {
        val merged = (unread(c) + posts).distinctBy { it.id }.sortedBy { it.id }.takeLast(MAX_UNREAD)
        val arr = JSONArray()
        merged.forEach { arr.put(JSONObject().put("id", it.id).put("text", it.text).put("time", it.timeMs)) }
        sp(c).edit().putString("unread", arr.toString()).apply()
    }

    fun clearUnread(c: Context) = sp(c).edit().remove("unread").apply()

    fun lastUpdateCheck(c: Context): Long = sp(c).getLong("lastUpdateCheck", 0L)
    fun setLastUpdateCheck(c: Context, t: Long) = sp(c).edit().putLong("lastUpdateCheck", t).apply()
}
