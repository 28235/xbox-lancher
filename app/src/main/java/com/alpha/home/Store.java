package com.alpha.home;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/** Saved settings, games, play time and translations. */
final class Store {
    static final class Game {
        String name = "", url = "https://www.xbox.com/play", art = "", background = "", last = "";
        int pct = -1, gs = 0, gst = 0;
    }

    final SharedPreferences p;
    Store(Context c) { p = c.getSharedPreferences("alpha", Context.MODE_PRIVATE); }

    List<Game> games() {
        List<Game> out = new ArrayList<>();
        String raw = p.getString(xbox() ? "xgames" : "games3", null);
        if (raw == null) {
            String gfn = "com.nvidia.geforcenow";
            String[][] list = {
                    {"Fortnite", "https://www.xbox.com/play/launch/fortnite/BT5P2X999VH2", "fortnite"},
                    {"Rocket League", gfn, "rocket"}, {"Counter-Strike 2", gfn, "cs2"},
                    {"Warframe", gfn, "warframe"}, {"Destiny 2", gfn, "destiny"},
                    {"Team Fortress 2", gfn, "tf2"}, {"Dota 2", gfn, "dota"},
                    {"Paladins", gfn, "paladins"}, {"Path of Exile", gfn, "poe"},
                    {"SCP: Secret Laboratory", gfn, "scp"}, {"Crusader Kings II", gfn, "ck2"},
                    {"Rhythm Doctor", gfn, "rhythm"}, {"Supermarket Together", gfn, "market"}};
            for (String[] x : list) {
                Game g = new Game(); g.name = x[0]; g.url = x[1];
                g.art = "asset:" + x[2] + ".jpg"; g.background = "asset:" + x[2] + "_bg.jpg";
                out.add(g);
            }
            return out;
        }
        try {
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Game g = new Game();
                g.name = o.optString("name"); g.url = o.optString("url");
                g.art = o.optString("art"); g.background = o.optString("bg");
                g.pct = o.optInt("pct", -1); g.gs = o.optInt("gs"); g.gst = o.optInt("gst"); g.last = o.optString("last");
                out.add(g);
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** True once the Xbox play history is loaded; the list then comes from the account only. */
    boolean xbox() { return p.contains("name") && p.contains("xgames"); }

    void saveGames(List<Game> games) {
        try {
            JSONArray a = new JSONArray();
            for (Game g : games) a.put(new JSONObject().put("name", g.name).put("url", g.url).put("art", g.art).put("bg", g.background)
                    .put("pct", g.pct).put("gs", g.gs).put("gst", g.gst).put("last", g.last));
            p.edit().putString("games3", a.toString()).apply();
        } catch (Exception ignored) { }
    }

    void startSession() { p.edit().putLong("start", System.currentTimeMillis()).apply(); }

    void endSession() {
        long start = p.getLong("start", 0);
        if (start == 0) return;
        long d = Math.max(0, Math.min(System.currentTimeMillis() - start, 12L * 3600000));
        p.edit().putLong("played", p.getLong("played", 0) + d).remove("start").apply();
    }

    String playTime() {
        long m = p.getLong("played", 0) / 60000;
        return (m / 60) + "h " + (m % 60) + "m";
    }

    String lang() { return p.getString("lang", "ar"); }

    /** Picks the text for the chosen language: Arabic, English, French. */
    String t(String ar, String en, String fr) {
        String l = lang();
        return l.equals("en") ? en : l.equals("fr") ? fr : ar;
    }
}
