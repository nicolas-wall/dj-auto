package com.djauto.prueba;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.security.SecureRandom;
import java.util.Locale;

/** Saved playlists and access code. Playlists: [{id, name, songs: [{v, t}]}]. */
final class Store {
    private final SharedPreferences prefs;

    Store(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("djauto", Context.MODE_PRIVATE);
    }

    String carAddress() {
        return prefs.getString("carAddress", null);
    }

    String carName() {
        return prefs.getString("carName", null);
    }

    void setCar(String address, String name) {
        prefs.edit().putString("carAddress", address).putString("carName", name).apply();
    }

    String code() {
        synchronized (Store.class) {
            String code = prefs.getString("code", null);
            if (code == null) {
                code = String.format(Locale.ROOT, "%06d", new SecureRandom().nextInt(1_000_000));
                prefs.edit().putString("code", code).apply();
            }
            return code;
        }
    }

    JSONArray lists() {
        try {
            return new JSONArray(prefs.getString("lists", "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    void put(JSONObject list) throws JSONException {
        synchronized (Store.class) {
            JSONArray lists = lists();
            int at = lists.length();
            for (int i = 0; i < lists.length(); i++) {
                if (lists.getJSONObject(i).getString("id").equals(list.getString("id"))) at = i;
            }
            lists.put(at, list);
            prefs.edit().putString("lists", lists.toString()).apply();
        }
    }

    void remove(String id) {
        synchronized (Store.class) {
            JSONArray kept = new JSONArray();
            JSONArray lists = lists();
            for (int i = 0; i < lists.length(); i++) {
                JSONObject list = lists.optJSONObject(i);
                if (list != null && !id.equals(list.optString("id"))) kept.put(list);
            }
            prefs.edit().putString("lists", kept.toString()).apply();
        }
    }

    boolean contains(String listId, String videoId) {
        JSONArray lists = lists();
        for (int i = 0; i < lists.length(); i++) {
            JSONObject list = lists.optJSONObject(i);
            if (list == null || !list.optString("id").equals(listId)) continue;
            JSONArray songs = list.optJSONArray("songs");
            for (int j = 0; songs != null && j < songs.length(); j++) {
                if (songs.optJSONObject(j).optString("v").equals(videoId)) return true;
            }
        }
        return false;
    }
}
