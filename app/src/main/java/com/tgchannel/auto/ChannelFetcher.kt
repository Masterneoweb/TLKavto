package com.tgchannel.auto

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import java.time.OffsetDateTime

data class Post(val id: Long, val text: String, val timeMs: Long)

data class Feed(val title: String, val posts: List<Post>)

/** Читает открытый канал через его веб-версию https://t.me/s/<имя>. Вход в Telegram не нужен. */
object ChannelFetcher {

    /** Сколько постов t.me/s отдаёт за один запрос. */
    const val PAGE_SIZE = 20

    private val linkRegex =
        Regex("""^(?:https?://)?(?:www\.)?t(?:elegram)?\.me/(?:s/)?([A-Za-z0-9_]{4,})/?(?:\d+)?/?$""")
    private val nameRegex = Regex("""^[A-Za-z0-9_]{4,}$""")

    /** "@name", "t.me/name", "https://t.me/s/name" -> "name"; иначе null. */
    fun normalize(input: String): String? {
        val s = input.trim().removePrefix("@")
        linkRegex.find(s)?.let { return it.groupValues[1] }
        return if (nameRegex.matches(s)) s else null
    }

    /** afterId > 0: только посты новее этого id (страница в ~4 раза меньше — быстрее при частых проверках). */
    suspend fun fetch(channel: String, afterId: Long = 0L): Feed = withContext(Dispatchers.IO) {
        val url = if (afterId > 0) "https://t.me/s/$channel?after=$afterId" else "https://t.me/s/$channel"
        val doc = Jsoup.connect(url)
            .userAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .timeout(10_000)
            .get()
        parse(doc, channel, afterId)
    }

    /** Разбор уже загруженной страницы (отдельно, чтобы проверять тестами без сети). */
    fun parse(doc: Document, channel: String, afterId: Long = 0L): Feed {
        val title = doc.selectFirst(".tgme_channel_info_header_title")?.text()?.takeIf { it.isNotBlank() }
        val posts = doc.select("div.tgme_widget_message[data-post]")
            .mapNotNull(::parsePost)
            .filter { it.id > afterId }
            .sortedBy { it.id }

        if (title == null && posts.isEmpty()) {
            throw IllegalStateException("Канал @$channel не найден или закрыт для веб-просмотра")
        }
        return Feed(title ?: "@$channel", posts)
    }

    private fun parsePost(el: Element): Post? {
        val id = el.attr("data-post").substringAfterLast('/').toLongOrNull() ?: return null

        // Только сам пост: у ответа на другой пост выше лежит цитата с классом js-message_reply_text.
        val textEl = el.selectFirst(".tgme_widget_message_text.js-message_text")
        var text = textEl?.let { t ->
            val linkTexts = t.select("a").map { letters(it.text()) }.filter { it.isNotEmpty() }.toSet()
            t.select("br").forEach { it.replaceWith(TextNode("\n")) }
            stripLinkFooter(t.wholeText(), linkTexts)
        }.orEmpty()

        if (text.isEmpty()) {
            text = when {
                el.selectFirst(".tgme_widget_message_photo_wrap") != null -> "[Фото]"
                el.selectFirst(".tgme_widget_message_video_player") != null -> "[Видео]"
                el.selectFirst(".tgme_widget_message_voice") != null -> "[Голосовое сообщение]"
                el.selectFirst(".tgme_widget_message_document") != null -> "[Файл]"
                el.selectFirst(".tgme_widget_message_poll") != null -> "[Опрос]"
                else -> "[Пост без текста]"
            }
        }
        if (text.length > 1500) text = text.take(1500) + "…"

        val time = el.selectFirst("time[datetime]")?.attr("datetime")
            ?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }
            ?: System.currentTimeMillis()

        return Post(id, text, time)
    }

    /**
     * Убирает подвал из строк-ссылок в конце поста (например «TLK MAP ALERTS / TlkInst / Канал со стримами»),
     * чтобы машина не зачитывала его каждый раз. Если пост состоит только из ссылок, оставляем как есть.
     */
    private fun stripLinkFooter(raw: String, linkTexts: Set<String>): String {
        val lines = raw.trim().lines().toMutableList()
        while (lines.isNotEmpty()) {
            val l = letters(lines.last())
            if (l.isEmpty() || l in linkTexts) lines.removeAt(lines.lastIndex) else break
        }
        val body = lines.joinToString("\n").trim()
        return body.ifEmpty { raw.trim() }
    }

    /** Только буквы и цифры, без эмодзи, пробелов и знаков: чтобы сравнивать строку со ссылкой. */
    private fun letters(s: String): String = s.filter { it.isLetterOrDigit() }.lowercase()
}
