package com.alpha.home;

import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Looks up a game's pictures in the Microsoft Store catalog, using the product id inside its link. */
final class Catalog {
    interface Done { void ok(String tile, String hero); }
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Pattern ID = Pattern.compile("/([A-Za-z0-9]{12})(?=[/?#]|$)");

    static String productId(String url) {
        Matcher m = ID.matcher(url);
        while (m.find()) if (m.group(1).matches(".*[0-9].*")) return m.group(1).toUpperCase(java.util.Locale.ROOT);
        return "";
    }

    /** {tile, hero} from memory on disk; empty strings when unknown. */
    static String[] cached(Store s, Store.Game g) {
        String id = productId(g.url);
        return new String[]{s.p.getString("tile_" + id, ""), s.p.getString("hero_" + id, "")};
    }

    static void art(Store s, Store.Game g, Done done) {
        String id = productId(g.url);
        String[] known = cached(s, g);
        if (!g.art.isEmpty() || id.isEmpty() || !known[0].isEmpty()) {
            done.ok(g.art.isEmpty() ? known[0] : g.art, known[1]);
            return;
        }
        POOL.execute(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL("https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=" + id
                        + "&market=US&languages=en-us").openConnection();
                c.setConnectTimeout(10000); c.setReadTimeout(15000);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                try (InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[16384]; int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                JSONArray images = new JSONObject(out.toString("UTF-8")).getJSONArray("Products").getJSONObject(0)
                        .getJSONArray("LocalizedProperties").getJSONObject(0).getJSONArray("Images");
                String tile = pick(images, "BoxArt", "Poster", "Tile", "FeaturePromotionalSquareArt");
                String hero = pick(images, "SuperHeroArt", "TitledHeroArt", "BrandedKeyArt", "Screenshot");
                s.p.edit().putString("tile_" + id, tile).putString("hero_" + id, hero).apply();
                MAIN.post(() -> done.ok(tile, hero));
            } catch (Exception ignored) { }
        });
    }

    static String pick(JSONArray images, String... purposes) {
        for (String p : purposes)
            for (int i = 0; i < images.length(); i++) {
                JSONObject o = images.optJSONObject(i);
                if (o != null && p.equals(o.optString("ImagePurpose"))) {
                    String u = o.optString("Uri");
                    return u.startsWith("//") ? "https:" + u : u.replaceFirst("^http:", "https:");
                }
            }
        return "";
    }
}
