package com.alpha.home;

import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/** Which games Xbox Cloud Gaming can stream, plus a searchable catalog of them (Microsoft public catalogs). */
final class Cloud {
    /** Game Pass catalog list that holds the cloud-streamable titles. */
    private static final String LIST_ID = "29a81209-df6f-41fd-a528-2ae6b91f719c";
    private static final int MAX_GAMES = 240;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Set<String> ids;
    private static CopyOnWriteArrayList<Store.Game> cache;
    private static volatile boolean loading;

    static String slug(String name) {
        String s = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return s.isEmpty() ? "game" : s;
    }

    static Set<String> ids(Store s) {
        if (ids == null) {
            Set<String> set = new LinkedHashSet<>();
            String raw = s.p.getString("cloudids", "");
            if (!raw.isEmpty()) for (String x : raw.split(",")) set.add(x);
            ids = set;
        }
        return ids;
    }

    static boolean has(Store s, Store.Game g) {
        String id = Catalog.productId(g.url);
        return !id.isEmpty() && ids(s).contains(id);
    }

    /** Downloads the list of cloud-playable product ids at most once a day; calls changed on the main thread if it differs. */
    static void sync(Store s, Runnable changed) {
        if (!ids(s).isEmpty() && System.currentTimeMillis() - s.p.getLong("cloudts", 0) < 86400000L) return;
        new Thread(() -> {
            try {
                JSONArray a = new JSONArray(get("https://catalog.gamepass.com/sigls/v2?id=" + LIST_ID + "&language=en-US&market=US"));
                Set<String> next = new LinkedHashSet<>();
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.optJSONObject(i);
                    String id = o == null ? "" : o.optString("id");
                    if (id.matches("[A-Za-z0-9]{12}")) next.add(id.toUpperCase(Locale.ROOT));
                }
                if (next.isEmpty()) return;
                boolean diff = !next.equals(ids);
                s.p.edit().putString("cloudids", TextUtils.join(",", next)).putLong("cloudts", System.currentTimeMillis()).apply();
                ids = next;
                if (diff) MAIN.post(changed);
            } catch (Exception ignored) { }
        }).start();
    }

    static List<Store.Game> games(Store s) {
        if (cache == null) {
            CopyOnWriteArrayList<Store.Game> list = new CopyOnWriteArrayList<>();
            try {
                JSONArray a = new JSONArray(s.p.getString("cloudgames", "[]"));
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    Store.Game g = new Store.Game();
                    g.name = o.optString("name"); g.url = o.optString("url");
                    g.art = o.optString("art"); g.background = o.optString("bg");
                    list.add(g);
                }
            } catch (Exception ignored) { }
            cache = list;
        }
        return cache;
    }

    /** Loads names and pictures of cloud games in chunks of 20 (up to MAX_GAMES) and saves them. */
    static void details(Store s, Runnable progress) {
        if (loading) return;
        Set<String> have = new HashSet<>();
        for (Store.Game g : games(s)) have.add(Catalog.productId(g.url));
        List<String> need = new ArrayList<>();
        for (String id : ids(s)) {
            if (have.size() + need.size() >= MAX_GAMES) break;
            if (!have.contains(id)) need.add(id);
        }
        if (need.isEmpty()) return;
        loading = true;
        new Thread(() -> {
            try {
                for (int from = 0; from < need.size(); from += 20) {
                    String chunk = TextUtils.join(",", need.subList(from, Math.min(from + 20, need.size())));
                    JSONArray products = new JSONObject(get("https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=" + chunk
                            + "&market=US&languages=en-US")).getJSONArray("Products");
                    for (int i = 0; i < products.length(); i++) {
                        JSONObject o = products.getJSONObject(i);
                        String id = o.optString("ProductId").toUpperCase(Locale.ROOT);
                        JSONObject lp = o.getJSONArray("LocalizedProperties").getJSONObject(0);
                        String name = lp.optString("ProductTitle");
                        JSONArray images = lp.optJSONArray("Images");
                        if (name.isEmpty() || id.isEmpty() || images == null) continue;
                        Store.Game g = new Store.Game();
                        g.name = name;
                        g.url = "https://www.xbox.com/play/launch/" + slug(name) + "/" + id;
                        g.art = Catalog.pick(images, "BoxArt", "Poster", "Tile", "FeaturePromotionalSquareArt");
                        g.background = Catalog.pick(images, "SuperHeroArt", "TitledHeroArt", "BrandedKeyArt", "Screenshot");
                        cache.add(g);
                    }
                    JSONArray saved = new JSONArray();
                    for (Store.Game g : cache) saved.put(new JSONObject().put("name", g.name).put("url", g.url).put("art", g.art).put("bg", g.background));
                    s.p.edit().putString("cloudgames", saved.toString()).apply();
                    MAIN.post(progress);
                }
            } catch (Exception ignored) {
            } finally { loading = false; }
        }).start();
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(40000);
        c.setRequestProperty("Accept", "application/json");
        if (c.getResponseCode() >= 400) throw new Exception("HTTP " + c.getResponseCode());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) {
            byte[] buf = new byte[16384]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        return out.toString("UTF-8");
    }
}
