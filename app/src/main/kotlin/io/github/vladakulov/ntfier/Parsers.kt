package io.github.vladakulov.ntfier

import java.time.OffsetDateTime
import org.json.JSONArray
import org.json.JSONObject

/** Turns each site's response into the time of the newest post, in epoch milliseconds. */
object Parsers {
    // Tried in order. Each names the page's own channel, not one it merely links to.
    private val channelIdPatterns = listOf(
        Regex("""feeds/videos\.xml\?channel_id=(UC[\w-]{22})"""),
        Regex("""<link rel="canonical" href="https://www\.youtube\.com/channel/(UC[\w-]{22})""""),
        Regex(""""externalId":"(UC[\w-]{22})""""),
    )
    private val published = Regex("<published>([^<]+)</published>")
    private val vscoDate = Regex(""""(?:uploadDate|upload_date)":(\d{13})""")

    fun youtubeChannelId(html: String): String =
        channelIdPatterns.firstNotNullOfOrNull { it.find(html) }?.groupValues?.get(1)
            ?: error("channel not found")

    // Only look inside entries: the feed itself has a <published> for the channel.
    fun youtube(feed: String): Long = newest(
        feed.split("<entry>").drop(1).mapNotNull { entry ->
            published.find(entry)?.let { OffsetDateTime.parse(it.groupValues[1]).toInstant().toEpochMilli() }
        },
    )

    private val listedVideo = Regex(""""(?:videoId|contentId)":"([\w-]{11})"""")
    private val videoDate = Regex("""(?:itemprop="datePublished" content=|"publishDate":)"([^"]+)"""")

    /** The first video in a channel's uploads list, which is ordered newest first. */
    fun youtubeFirstVideoId(playlist: String): String =
        listedVideo.find(playlist)?.groupValues?.get(1) ?: error("no videos in uploads list")

    fun youtubeVideoDate(page: String): Long {
        val value = videoDate.find(page)?.groupValues?.get(1) ?: error("no date on video page")
        return OffsetDateTime.parse(value).toInstant().toEpochMilli()
    }

    /** Reads the profile embed page. A TikTok video ID holds its creation time in the top 32 bits. */
    fun tiktok(html: String): Long {
        val key = html.indexOf("\"videoList\":[")
        if (key < 0) error("no video list in page")
        val videos = JSONArray(arrayAt(html, html.indexOf('[', key)))
        // Take the maximum, because pinned videos can be listed first.
        return newest((0 until videos.length()).map {
            (videos.getJSONObject(it).getString("id").toLong() ushr 32) * 1000
        })
    }

    fun instagram(json: String): Long {
        val edges = JSONObject(json).getJSONObject("data").getJSONObject("user")
            .getJSONObject("edge_owner_to_timeline_media").getJSONArray("edges")
        return newest((0 until edges.length()).map {
            edges.getJSONObject(it).getJSONObject("node").getLong("taken_at_timestamp") * 1000
        })
    }

    fun vsco(html: String): Long = newest(vscoDate.findAll(html).map { it.groupValues[1].toLong() }.toList())

    /** Returns the JSON array starting at [start], skipping brackets inside strings. */
    private fun arrayAt(s: String, start: Int): String {
        var depth = 0
        var quoted = false
        var i = start
        while (i < s.length) {
            val c = s[i]
            if (quoted) {
                if (c == '\\') i++ else if (c == '"') quoted = false
            } else when (c) {
                '"' -> quoted = true
                '[' -> depth++
                ']' -> if (--depth == 0) return s.substring(start, i + 1)
            }
            i++
        }
        error("page was cut off")
    }

    private fun newest(times: List<Long>): Long =
        times.maxOrNull()?.takeIf { it > 0 } ?: error("no posts visible without login")
}
