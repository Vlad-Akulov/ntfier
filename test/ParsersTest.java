package io.github.vladakulov.ntfier;

public class ParsersTest {
    static void eq(long expected, long actual) {
        if (expected != actual) throw new AssertionError(expected + " != " + actual);
    }

    public static void main(String[] args) throws Exception {
        eq(1735689600000L, Parsers.youtube("<feed><published>2030-01-01T00:00:00+00:00</published>"
            + "<entry><published>2025-01-01T00:00:00+00:00</published></entry></feed>"));
        String id = "UC" + "a".repeat(22);
        if (!Parsers.youtubeChannelId("\"externalId\":\"" + id + "\"").equals(id)) throw new AssertionError();
        long older = 1700000000L << 32, newer = 1710000000L << 32;
        eq(1710000000000L, Parsers.tiktok("x\"videoList\":[{\"id\":\"" + older + "\",\"desc\":\"]\\\"\"},{\"id\":\""
            + newer + "\"}],\"y\":1"));
        eq(1710000000000L, Parsers.instagram("{\"data\":{\"user\":{\"edge_owner_to_timeline_media\":{\"edges\":["
            + "{\"node\":{\"taken_at_timestamp\":1710000000}}]}}}}"));
        eq(1710000000000L, Parsers.vsco("{\"uploadDate\":1700000000000,\"b\":{\"upload_date\":1710000000000}}"));
        try {
            Parsers.vsco("<html></html>");
            throw new AssertionError("empty page must fail");
        } catch (Exception expected) {
        }
        System.out.println("parser tests passed");
    }
}
