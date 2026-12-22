package io.github.vladakulov.ntfier;

import java.time.OffsetDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Turns each site's response into the time of the newest post, in epoch milliseconds. */
final class Parsers {
    private Parsers() {}

    static String youtubeChannelId(String html) throws Exception {
        String[] patterns = {
            "<link rel=\"canonical\" href=\"https://www\\.youtube\\.com/channel/(UC[\\w-]{22})\"",
            "\"externalId\":\"(UC[\\w-]{22})\""
        };
        for (String p : patterns) {
            Matcher m = Pattern.compile(p).matcher(html);
            if (m.find()) return m.group(1);
        }
        throw new Exception("channel not found");
    }

    static long youtube(String feed) throws Exception {
        long newest = 0;
        // Only look inside entries: the feed itself has a <published> for the channel.
        String[] entries = feed.split("<entry>");
        for (int i = 1; i < entries.length; i++) {
            Matcher m = Pattern.compile("<published>([^<]+)</published>").matcher(entries[i]);
            if (m.find()) newest = Math.max(newest, OffsetDateTime.parse(m.group(1)).toInstant().toEpochMilli());
        }
        return require(newest);
    }

    /** Reads the profile embed page. A TikTok video ID holds its creation time in the top 32 bits. */
    static long tiktok(String html) throws Exception {
        int key = html.indexOf("\"videoList\":[");
        if (key < 0) throw new Exception("no video list in page");
        JSONArray videos = new JSONArray(arrayAt(html, html.indexOf('[', key)));
        long newest = 0;
        // Take the maximum, because pinned videos can be listed first.
        for (int i = 0; i < videos.length(); i++) {
            long id = Long.parseLong(videos.getJSONObject(i).getString("id"));
            newest = Math.max(newest, (id >>> 32) * 1000);
        }
        return require(newest);
    }

    static long instagram(String json) throws Exception {
        JSONObject user = new JSONObject(json).getJSONObject("data").getJSONObject("user");
        JSONArray edges = user.getJSONObject("edge_owner_to_timeline_media").getJSONArray("edges");
        long newest = 0;
        for (int i = 0; i < edges.length(); i++) {
            long t = edges.getJSONObject(i).getJSONObject("node").getLong("taken_at_timestamp");
            newest = Math.max(newest, t * 1000);
        }
        return require(newest);
    }

    static long vsco(String html) throws Exception {
        Matcher m = Pattern.compile("\"(?:uploadDate|upload_date)\":(\\d{13})").matcher(html);
        long newest = 0;
        while (m.find()) newest = Math.max(newest, Long.parseLong(m.group(1)));
        return require(newest);
    }

    /** Returns the JSON array starting at {@code start}, skipping brackets inside strings. */
    private static String arrayAt(String s, int start) throws Exception {
        int depth = 0;
        boolean quoted = false;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quoted) {
                if (c == '\\') i++;
                else if (c == '"') quoted = false;
            } else if (c == '"') quoted = true;
            else if (c == '[') depth++;
            else if (c == ']' && --depth == 0) return s.substring(start, i + 1);
        }
        throw new Exception("page was cut off");
    }

    private static long require(long newest) throws Exception {
        if (newest <= 0) throw new Exception("no posts visible without login");
        return newest;
    }
}
