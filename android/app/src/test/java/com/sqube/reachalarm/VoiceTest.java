package com.sqube.reachalarm;

import static org.junit.Assert.assertEquals;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

public class VoiceTest {
    @Test public void sharedCases() throws Exception {
        JSONObject all;
        try (InputStream in = getClass().getResourceAsStream("/voice-cases.json")) {
            all = new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        LocalDateTime now = LocalDateTime.parse(all.getString("now"));
        JSONArray cases = all.getJSONArray("cases");
        StringBuilder want = new StringBuilder(), got = new StringBuilder();
        for (int i = 0; i < cases.length(); i++) {
            JSONObject c = cases.getJSONObject(i);
            Voice v = Voice.parse(c.getString("say"), now);
            want.append(line(c.getString("say"), c.getString("kind"), c.optString("place"), c.optString("text"),
                    c.optInt("minutes"), c.optInt("metres"), c.optString("date"), c.optString("time"),
                    java.util.List.of("", "daily", "weekly", "monthly").indexOf(c.optString("every")), c.optInt("days")));
            got.append(line(c.getString("say"), v.kind, v.place, v.text, v.minutes, v.metres,
                    v.date == null ? "" : v.date.toString(), v.time == null ? "" : v.time.toString(),
                    v.every, v.days));
        }
        assertEquals(want.toString(), got.toString());
    }

    private static String line(Object... parts) {
        StringBuilder b = new StringBuilder();
        for (Object p : parts) b.append(p).append(" | ");
        return b.append('\n').toString();
    }
}
