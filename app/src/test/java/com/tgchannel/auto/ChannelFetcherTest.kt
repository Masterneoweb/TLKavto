package com.tgchannel.auto

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Снимок настоящей страницы https://t.me/s/tlknewsua от 11.12.2026. */
class ChannelFetcherTest {

    private val feed = ChannelFetcher.parse(
        Jsoup.parse(javaClass.getResource("/tlknewsua.html")!!.readText()), "tlknewsua"
    )
    private fun text(id: Long) = feed.posts.first { it.id == id }.text

    @Test fun replyPostShowsOwnTextNotQuote() {
        assertEquals("Не наблюдается ⚠️", text(144338))
    }

    @Test fun plainPost() {
        assertEquals("Ударный на Лесное⚠️", text(144337))
    }

    @Test fun linkFooterRemovedEverywhere() {
        feed.posts.forEach { assertFalse(it.text, it.text.contains("TLK MAP ALERTS")) }
    }

    @Test fun printAll() {
        println("TITLE: ${feed.title}")
        feed.posts.forEach { println("${it.id}: ${it.text.replace("\n", " ⏎ ")}") }
    }
}
