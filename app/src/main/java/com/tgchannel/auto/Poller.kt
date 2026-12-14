package com.tgchannel.auto

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object Poller {
    private val mutex = Mutex()

    /**
     * showLatest = true: берём только самый последний пост канала (старт поездки / кнопка проверки).
     * showLatest = false: только посты новее уже показанного. Если их накопилось много
     * (например, пропадал интернет), старые не нужны — снова берём только самый последний.
     */
    suspend fun check(c: Context, showLatest: Boolean): String = mutex.withLock {
        val channel = Prefs.channel(c)
        require(channel.isNotEmpty()) { "Не указан канал" }

        // Кнопка «показать последний» и старт поездки: показываем ровно один, самый свежий пост.
        if (showLatest) Prefs.clearUnread(c)

        val last = Prefs.lastId(c)
        var feed =if (showLatest || last == 0L) null else ChannelFetcher.fetch(channel, afterId = last)
        val fresh: List<Post>
        if (feed != null && feed.posts.size < ChannelFetcher.PAGE_SIZE) {
            fresh = feed.posts
        } else {
            feed = ChannelFetcher.fetch(channel)
            fresh = feed.posts.takeLast(1).filter { showLatest || it.id > last }
        }
        Prefs.setTitle(c, feed.title)

        feed.posts.maxOfOrNull { it.id }?.let { if (it > last || showLatest) Prefs.setLastId(c, it) }

        if (fresh.isNotEmpty()) {
            Prefs.addUnread(c, fresh)
            Notifier.showUnread(c)
        }
        if (fresh.isEmpty()) "новых нет" else "новых: ${fresh.size}"
    }
}
