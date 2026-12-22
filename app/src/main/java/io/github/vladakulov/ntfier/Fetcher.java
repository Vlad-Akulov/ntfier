package io.github.vladakulov.ntfier;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

final class Fetcher {
    private static final String AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36";

    private Fetcher() {}

    static long newestPost(String platform, String handle) throws Exception {
        switch (platform) {
            case "YouTube": {
                String id = Parsers.youtubeChannelId(get("https://www.youtube.com/@" + handle, null));
                return Parsers.youtube(get("https://www.youtube.com/feeds/videos.xml?channel_id=" + id, null));
            }
            case "TikTok":
                return Parsers.tiktok(get("https://www.tiktok.com/embed/@" + handle, null));
            case "Instagram":
                // The app ID that Instagram's own website sends.
                return Parsers.instagram(get(
                    "https://i.instagram.com/api/v1/users/web_profile_info/?username=" + handle, "936619743392459"));
            default:
                return Parsers.vsco(get("https://vsco.co/" + handle + "/gallery", null));
        }
    }

    static String profileUrl(String platform, String handle) {
        switch (platform) {
            case "YouTube": return "https://www.youtube.com/@" + handle;
            case "TikTok": return "https://www.tiktok.com/@" + handle;
            case "Instagram": return "https://www.instagram.com/" + handle + "/";
            default: return "https://vsco.co/" + handle + "/gallery";
        }
    }

    /** One request, no retries: if a site refuses, the app says so. */
    private static String get(String url, String instagramAppId) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", AGENT);
        c.setRequestProperty("Accept-Language", "en-CA,en;q=0.9");
        if (instagramAppId != null) c.setRequestProperty("x-ig-app-id", instagramAppId);
        try {
            int code = c.getResponseCode();
            if (code == 404) throw new Exception("account not found");
            if (code == 401 || code == 403 || code == 429) throw new Exception("blocked by site (" + code + ")");
            if (code != 200) throw new Exception("site error " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[16384];
                for (int n; (n = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, n);
                    if (out.size() > 8_000_000) throw new Exception("page too large");
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }
}
