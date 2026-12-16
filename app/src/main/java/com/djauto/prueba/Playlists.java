package com.djauto.prueba;

import android.util.Xml;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads public or unlisted YouTube playlists. */
final class Playlists {
    private static final Pattern LIST_ID = Pattern.compile("[?&]list=([\\w-]+)");
    private static final String DATA_START = "var ytInitialData = ";

    private Playlists() {
    }

    static String idFrom(String text) {
        Matcher m = LIST_ID.matcher(text);
        return m.find() ? m.group(1) : null;
    }

    static JSONObject fetch(String id) throws IOException, JSONException {
        JSONObject result = null;
        try {
            result = fromPage(id);
        } catch (IOException | JSONException e) {
            // The page layout is not a stable API; the feed below is, but stops at 15 songs.
        }
        if (result == null || result.getJSONArray("songs").length() == 0) result = fromFeed(id);
        if (result.getJSONArray("songs").length() == 0) throw new IOException("lista vacía");
        return result;
    }

    private static JSONObject fromPage(String id) throws IOException, JSONException {
        String html = get("https://www.youtube.com/playlist?list=" + id);
        int start = html.indexOf(DATA_START);
        int end = start < 0 ? -1 : html.indexOf(";</script>", start);
        if (end < 0) throw new IOException("sin datos");
        JSONObject data = new JSONObject(html.substring(start + DATA_START.length(), end));
        JSONArray songs = new JSONArray();
        collect(data, songs, new HashSet<>());
        JSONObject meta = data.optJSONObject("metadata");
        meta = meta == null ? null : meta.optJSONObject("playlistMetadataRenderer");
        return list(id, meta == null ? "Lista" : meta.optString("title", "Lista"), songs);
    }

    private static void collect(Object node, JSONArray songs, Set<String> seen) throws JSONException {
        if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) collect(array.get(i), songs, seen);
        } else if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            JSONObject lockup = object.optJSONObject("lockupViewModel");
            JSONObject renderer = object.optJSONObject("playlistVideoRenderer");
            if (lockup != null
                    && "LOCKUP_CONTENT_TYPE_VIDEO".equals(lockup.optString("contentType"))) {
                add(songs, seen, lockup.getString("contentId"),
                        lockup.getJSONObject("metadata").getJSONObject("lockupMetadataViewModel")
                                .getJSONObject("title").getString("content"));
            } else if (renderer != null) {
                add(songs, seen, renderer.getString("videoId"),
                        renderer.getJSONObject("title").getJSONArray("runs")
                                .getJSONObject(0).getString("text"));
            } else {
                for (Iterator<String> keys = object.keys(); keys.hasNext(); ) {
                    collect(object.get(keys.next()), songs, seen);
                }
            }
        }
    }

    private static JSONObject fromFeed(String id) throws IOException, JSONException {
        String xml = get("https://www.youtube.com/feeds/videos.xml?playlist_id=" + id);
        JSONArray songs = new JSONArray();
        Set<String> seen = new HashSet<>();
        String name = "Lista";
        String video = null;
        boolean inEntry = false;
        try {
            XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
            parser.setInput(new StringReader(xml));
            for (int e = parser.next(); e != XmlPullParser.END_DOCUMENT; e = parser.next()) {
                if (e != XmlPullParser.START_TAG) continue;
                String tag = parser.getName();
                if (tag.equals("entry")) {
                    inEntry = true;
                    video = null;
                } else if (tag.equals("videoId")) {
                    video = parser.nextText();
                } else if (tag.equals("title") && !"media".equals(parser.getPrefix())) {
                    String title = parser.nextText();
                    if (!inEntry) name = title;
                    else if (video != null) add(songs, seen, video, title);
                }
            }
        } catch (XmlPullParserException e) {
            throw new IOException(e);
        }
        return list(id, name, songs);
    }

    private static void add(JSONArray songs, Set<String> seen, String video, String title)
            throws JSONException {
        if (seen.add(video)) songs.put(new JSONObject().put("v", video).put("t", title));
    }

    private static JSONObject list(String id, String name, JSONArray songs) throws JSONException {
        return new JSONObject().put("id", id).put("name", name).put("songs", songs);
    }

    private static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(15_000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0");
        c.setRequestProperty("Accept-Language", "es");
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16_384];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }
}
