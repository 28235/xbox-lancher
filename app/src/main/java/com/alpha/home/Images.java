package com.alpha.home;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Downloads static pictures from https links and keeps them in memory. */
final class Images {
    interface Done { void ok(Bitmap b); }
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>((int) (Runtime.getRuntime().maxMemory() / 6)) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    static android.content.res.AssetManager assets;
    /** Folder for downloaded pictures so they are fetched only once. */
    static File dir;

    private static String md5(String s) throws Exception {
        StringBuilder b = new StringBuilder();
        for (byte x : MessageDigest.getInstance("MD5").digest(s.getBytes("UTF-8"))) b.append(String.format("%02x", x));
        return b.toString();
    }

    static void load(String url, int maxWidth, Done done) {
        if (url != null && url.startsWith("asset:")) {
            Bitmap known = CACHE.get(url);
            if (known == null) {
                try (InputStream in = assets.open(url.substring(6))) { known = BitmapFactory.decodeStream(in); }
                catch (Exception ignored) { }
                if (known == null) return;
                CACHE.put(url, known);
            }
            done.ok(known);
            return;
        }
        if (url == null || !url.startsWith("https://")) return;
        String key = maxWidth + url;
        Bitmap hit = CACHE.get(key);
        if (hit != null) { done.ok(hit); return; }
        POOL.execute(() -> {
            try {
                File f = dir == null ? null : new File(dir, "img_" + md5(url));
                byte[] data = f != null && f.length() > 0 ? Files.readAllBytes(f.toPath()) : null;
                if (data == null) {
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(10000); c.setReadTimeout(15000);
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    try (InputStream in = c.getInputStream()) {
                        byte[] buf = new byte[16384]; int n;
                        while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); if (out.size() > 12000000) return; }
                    }
                    data = out.toByteArray();
                    if (f != null) try (FileOutputStream fo = new FileOutputStream(f)) { fo.write(data); } catch (Exception ignored) { }
                }
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, o);
                o.inSampleSize = 1;
                while (o.outWidth / o.inSampleSize > maxWidth * 2) o.inSampleSize *= 2;
                o.inJustDecodeBounds = false;
                Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                if (b == null) { if (f != null) f.delete(); return; }
                CACHE.put(key, b);
                MAIN.post(() -> done.ok(b));
            } catch (Exception ignored) { }
        });
    }
}
