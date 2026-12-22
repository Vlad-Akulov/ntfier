package io.github.vladakulov.ntfier

import org.junit.Assert.assertEquals
import org.junit.Test

class ParsersTest {
    @Test fun youtubeIgnoresTheChannelDate() {
        val feed = "<feed><published>2030-01-01T00:00:00+00:00</published>" +
            "<entry><published>2025-01-01T00:00:00+00:00</published></entry></feed>"
        assertEquals(1735689600000L, Parsers.youtube(feed))
    }

    @Test fun youtubeFindsTheChannelId() {
        val id = "UC" + "a".repeat(22)
        assertEquals(id, Parsers.youtubeChannelId("\"externalId\":\"$id\""))
    }

    @Test fun youtubeReadsTheFeedLink() {
        val id = "UC" + "b".repeat(22)
        val html = """<link href="https://www.youtube.com/feeds/videos.xml?channel_id=$id">"""
        assertEquals(id, Parsers.youtubeChannelId(html))
    }

    @Test fun youtubeFallbackReadsListAndVideoDate() {
        assertEquals("abcdefghijk", Parsers.youtubeFirstVideoId("""{"contentId":"abcdefghijk"}"""))
        val page = """<meta itemprop="datePublished" content="2024-12-31T16:00:00-08:00">"""
        assertEquals(1735689600000L, Parsers.youtubeVideoDate(page))
    }

    @Test fun tiktokTakesTheNewestVideoNotTheFirst() {
        val older = 1700000000L shl 32
        val newer = 1710000000L shl 32
        val html = """x"videoList":[{"id":"$older","desc":"]\""},{"id":"$newer"}],"y":1"""
        assertEquals(1710000000000L, Parsers.tiktok(html))
    }

    @Test fun instagramReadsTimestamps() {
        val json = """{"data":{"user":{"edge_owner_to_timeline_media":
            {"edges":[{"node":{"taken_at_timestamp":1710000000}}]}}}}"""
        assertEquals(1710000000000L, Parsers.instagram(json))
    }

    @Test fun vscoReadsBothDateNames() {
        val html = """{"uploadDate":1700000000000,"b":{"upload_date":1710000000000}}"""
        assertEquals(1710000000000L, Parsers.vsco(html))
    }

    @Test(expected = IllegalStateException::class)
    fun emptyPageIsAnErrorNotNoPosts() {
        Parsers.vsco("<html></html>")
    }
}
