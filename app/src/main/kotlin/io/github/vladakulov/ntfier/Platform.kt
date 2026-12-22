package io.github.vladakulov.ntfier

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

private const val AGENT =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"

// YouTube's desktop page carries the channel's feed link, which the app reads.
private const val DESKTOP_AGENT =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"

// The app ID that Instagram's own website sends.
private const val INSTAGRAM_APP_ID = "936619743392459"

enum class Platform(val label: String) {
    YOUTUBE("YouTube") {
        override fun profileUrl(handle: String) = "https://www.youtube.com/@$handle"
        override fun newestPost(handle: String): Long {
            val desktop = mapOf("User-Agent" to DESKTOP_AGENT)
            val id = Parsers.youtubeChannelId(get(profileUrl(handle), desktop))
            return runCatching {
                Parsers.youtube(get("https://www.youtube.com/feeds/videos.xml?channel_id=$id"))
            }.getOrElse {
                // The feed has outages, so fall back to the public uploads list and the video's own page.
                val list = get("https://www.youtube.com/playlist?list=UU${id.drop(2)}", desktop)
                val video = Parsers.youtubeFirstVideoId(list)
                Parsers.youtubeVideoDate(get("https://www.youtube.com/watch?v=$video", desktop))
            }
        }
    },
    TIKTOK("TikTok") {
        override fun profileUrl(handle: String) = "https://www.tiktok.com/@$handle"
        override fun newestPost(handle: String) = Parsers.tiktok(get("https://www.tiktok.com/embed/@$handle"))
    },
    INSTAGRAM("Instagram") {
        override fun profileUrl(handle: String) = "https://www.instagram.com/$handle/"
        override fun newestPost(handle: String) = Parsers.instagram(
            get(
                "https://i.instagram.com/api/v1/users/web_profile_info/?username=$handle",
                mapOf("x-ig-app-id" to INSTAGRAM_APP_ID),
            ),
        )
    },
    VSCO("VSCO") {
        override fun profileUrl(handle: String) = "https://vsco.co/$handle/gallery"
        override fun newestPost(handle: String) = Parsers.vsco(get(profileUrl(handle)))
    };

    abstract fun profileUrl(handle: String): String
    abstract fun newestPost(handle: String): Long
}

/** Says what a refusal looks like, to tell a bot challenge from a badly formed request. */
private fun describeRefusal(connection: HttpURLConnection): String {
    val body = runCatching {
        connection.errorStream?.bufferedReader()?.use { reader ->
            val start = CharArray(4000)
            String(start, 0, reader.read(start).coerceAtLeast(0))
        }
    }.getOrNull().orEmpty()
    val server = connection.getHeaderField("server") ?: "unknown"
    return if (connection.getHeaderField("cf-mitigated") == "challenge" || "Just a moment" in body) {
        "bot challenge, server $server"
    } else {
        "no challenge marker, server $server"
    }
}

/** One request, no retries: if a site refuses, the app says so. */
private fun get(url: String, headers: Map<String, String> = emptyMap()): String {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 8000
    connection.readTimeout = 8000
    connection.setRequestProperty("User-Agent", AGENT)
    connection.setRequestProperty("Accept-Language", "en-CA,en;q=0.9")
    headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
    try {
        when (val code = connection.responseCode) {
            200 -> Unit
            404 -> error("account not found")
            401, 403, 429 -> error("blocked by site ($code, ${describeRefusal(connection)})")
            else -> error("site error $code")
        }
        return connection.inputStream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16384)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                out.write(buffer, 0, count)
                if (out.size() > 8_000_000) error("page too large")
            }
            out.toString("UTF-8")
        }
    } finally {
        connection.disconnect()
    }
}
