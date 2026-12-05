package com.alpha.home;

import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.HashSet;
import java.util.Set;

/** Real Microsoft sign-in (OAuth device code flow). The password is typed only on microsoft.com. */
final class MsAuth {
    interface Listener {
        void code(String userCode, String url);
        /** games / friends are null when they could not be loaded. */
        void success(String gamertag, String refreshToken, String games, String friends);
        void error(String message);
    }
    private static final String SCOPE = "XboxLive.signin offline_access";
    private static final String BASE = "https://login.microsoftonline.com/consumers/oauth2/v2.0/";
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled;

    void cancel() { cancelled = true; }

    void signIn(String clientId, Listener l) {
        new Thread(() -> {
            try {
                JSONObject d = post(BASE + "devicecode", "client_id=" + enc(clientId) + "&scope=" + enc(SCOPE));
                if (!d.has("device_code")) { fail(l, d.optString("error_description", "error")); return; }
                String user = d.getString("user_code"), link = d.getString("verification_uri");
                main.post(() -> { if (!cancelled) l.code(user, link); });
                long wait = d.optLong("interval", 5) * 1000;
                long end = System.currentTimeMillis() + d.optLong("expires_in", 900) * 1000;
                while (!cancelled && System.currentTimeMillis() < end) {
                    Thread.sleep(wait);
                    JSONObject t = post(BASE + "token", "grant_type=" + enc("urn:ietf:params:oauth:grant-type:device_code")
                            + "&client_id=" + enc(clientId) + "&device_code=" + enc(d.getString("device_code")));
                    if (t.has("access_token")) { xbox(t, l); return; }
                    String e = t.optString("error");
                    if (e.equals("slow_down")) wait += 5000;
                    else if (!e.equals("authorization_pending")) { fail(l, t.optString("error_description", e)); return; }
                }
                if (!cancelled) fail(l, "expired");
            } catch (Exception e) { fail(l, String.valueOf(e.getMessage())); }
        }).start();
    }

    /** Silently renews the session and reloads the played games. */
    void refresh(String clientId, String refreshToken, Listener l) {
        new Thread(() -> {
            try {
                JSONObject t = post(BASE + "token", "grant_type=refresh_token&client_id=" + enc(clientId)
                        + "&refresh_token=" + enc(refreshToken) + "&scope=" + enc(SCOPE));
                if (t.has("access_token")) xbox(t, l);
                else fail(l, t.optString("error_description", "error"));
            } catch (Exception e) { fail(l, String.valueOf(e.getMessage())); }
        }).start();
    }

    private void xbox(JSONObject token, Listener l) throws Exception {
        JSONObject user = json("https://user.auth.xboxlive.com/user/authenticate", new JSONObject()
                .put("Properties", new JSONObject().put("AuthMethod", "RPS").put("SiteName", "user.auth.xboxlive.com")
                        .put("RpsTicket", "d=" + token.getString("access_token")))
                .put("RelyingParty", "http://auth.xboxlive.com").put("TokenType", "JWT"));
        JSONObject xsts = json("https://xsts.auth.xboxlive.com/xsts/authorize", new JSONObject()
                .put("Properties", new JSONObject().put("SandboxId", "RETAIL").put("UserTokens", new JSONArray().put(user.getString("Token"))))
                .put("RelyingParty", "http://xboxlive.com").put("TokenType", "JWT"));
        JSONObject me = xsts.getJSONObject("DisplayClaims").getJSONArray("xui").getJSONObject(0);
        String tag = me.optString("gtg", "Xbox"), refresh = token.optString("refresh_token");
        String auth = "XBL3.0 x=" + me.getString("uhs") + ";" + xsts.getString("Token");
        String games = null, friends = null;
        String titles = "https://titlehub.xboxlive.com/users/xuid(" + me.getString("xid") + ")/titles/titlehistory/decoration/";
        try {
            games = parse(titleHub(titles + "detail,achievement,image?maxItems=80", auth).getJSONArray("titles"));
        } catch (Exception first) {
            try { games = parse(titleHub(titles + "detail?maxItems=80", auth).getJSONArray("titles")); }
            catch (Exception ignored) { }
        }
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("https://peoplehub.xboxlive.com/users/me/people/social/decoration/presenceDetail").openConnection();
            c.setRequestProperty("Authorization", auth);
            c.setRequestProperty("x-xbl-contract-version", "5");
            c.setRequestProperty("Accept-Language", "en-US");
            friends = parseFriends(read(c).getJSONArray("people"));
        } catch (Exception ignored) { }
        String g = games, f = friends;
        main.post(() -> { if (!cancelled) l.success(tag, refresh, g, f); });
    }

    private static JSONObject titleHub(String url, String auth) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestProperty("Authorization", auth);
        c.setRequestProperty("x-xbl-contract-version", "2");
        c.setRequestProperty("Accept-Language", "en-US");
        if (c.getResponseCode() >= 400) throw new Exception("HTTP " + c.getResponseCode());
        return read(c);
    }

    /** Keeps only games; reads tile, hero picture, cloud launch link, last play date and achievements progress. */
    static String parse(JSONArray titles) throws Exception {
        JSONArray out = new JSONArray();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < titles.length(); i++) {
            JSONObject t = titles.getJSONObject(i);
            if (!"Game".equalsIgnoreCase(t.optString("type"))) continue;
            String name = t.optString("name");
            if (name.isEmpty() || !seen.add(name)) continue;
            String art = https(t.optString("displayImage")), hero = "";
            JSONArray images = t.optJSONArray("images");
            for (String wanted : new String[]{"SuperHeroArt", "TitledHeroArt", "BrandedKeyArt", "Screenshot"})
                for (int n = 0; images != null && hero.isEmpty() && n < images.length(); n++)
                    if (wanted.equalsIgnoreCase(images.getJSONObject(n).optString("type"))) hero = https(images.getJSONObject(n).optString("url"));
            String link = "https://www.xbox.com/play";
            JSONObject detail = t.optJSONObject("detail");
            JSONArray offers = detail == null ? null : detail.optJSONArray("availabilities");
            if (offers != null && offers.length() > 0) {
                String id = offers.getJSONObject(0).optString("ProductId");
                if (id.matches("[A-Za-z0-9]{12}")) link = "https://www.xbox.com/play/launch/" + Cloud.slug(name) + "/" + id;
            }
            int pct = -1, gs = 0, gst = 0;
            JSONObject ach = t.optJSONObject("achievement");
            if (ach != null) { pct = ach.optInt("progressPercentage", -1); gs = ach.optInt("currentGamerscore"); gst = ach.optInt("totalGamerscore"); }
            JSONObject hist = t.optJSONObject("titleHistory");
            String last = hist == null ? "" : hist.optString("lastTimePlayed");
            out.put(new JSONObject().put("name", name).put("url", link).put("art", art).put("bg", hero)
                    .put("pct", pct).put("gs", gs).put("gst", gst).put("last", last));
        }
        return out.toString();
    }

    /** Online friends first. */
    static String parseFriends(JSONArray people) throws Exception {
        JSONArray online = new JSONArray(), offline = new JSONArray();
        for (int i = 0; i < people.length() && i < 150; i++) {
            JSONObject p = people.getJSONObject(i);
            boolean on = "Online".equalsIgnoreCase(p.optString("presenceState"));
            JSONObject o = new JSONObject().put("name", p.optString("gamertag", p.optString("displayName")))
                    .put("online", on).put("text", p.optString("presenceText")).put("pic", https(p.optString("displayPicRaw")));
            (on ? online : offline).put(o);
        }
        for (int i = 0; i < offline.length(); i++) online.put(offline.get(i));
        return online.toString();
    }

    /** Alternative without an Entra app: reads the owner's account through OpenXBL (xbl.io, free key). */
    void openXbl(String key, Listener l) {
        new Thread(() -> {
            try {
                JSONObject account = xbl("account", key);
                String tag = "Xbox";
                JSONArray settings = account.getJSONArray("profileUsers").getJSONObject(0).getJSONArray("settings");
                for (int i = 0; i < settings.length(); i++)
                    if ("Gamertag".equals(settings.getJSONObject(i).optString("id"))) tag = settings.getJSONObject(i).optString("value");
                String games = parse(xbl("player/titleHistory", key).getJSONArray("titles"));
                String friends = null;
                try { friends = parseFriends(xbl("friends", key).getJSONArray("people")); } catch (Exception ignored) { }
                String name = tag, f = friends;
                main.post(() -> { if (!cancelled) l.success(name, "", games, f); });
            } catch (Exception e) { fail(l, "OpenXBL: " + e.getMessage()); }
        }).start();
    }

    private static JSONObject xbl(String path, String key) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.xbl.io/v2/" + path).openConnection();
        c.setRequestProperty("X-Authorization", key);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("Accept-Language", "en-US");
        if (c.getResponseCode() >= 400) throw new Exception("HTTP " + c.getResponseCode());
        JSONObject o = read(c);
        JSONObject inner = o.optJSONObject("content");
        return inner != null ? inner : o;
    }

    private static String https(String u) { return u.replaceFirst("^http:", "https:"); }

    private static JSONObject json(String url, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("x-xbl-contract-version", "1");
        try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes("UTF-8")); }
        if (c.getResponseCode() >= 400) throw new Exception("Xbox " + c.getResponseCode() + " " + c.getHeaderField("WWW-Authenticate"));
        return read(c);
    }

    private void fail(Listener l, String m) { main.post(() -> { if (!cancelled) l.error(m); }); }
    private static String enc(String s) throws Exception { return URLEncoder.encode(s, "UTF-8"); }

    private static JSONObject post(String url, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes("UTF-8")); }
        return read(c);
    }

    private static JSONObject read(HttpURLConnection c) throws Exception {
        c.setConnectTimeout(15000); c.setReadTimeout(20000);
        InputStream in = c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream();
        if (in == null) throw new Exception("HTTP " + c.getResponseCode());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096]; int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return new JSONObject(out.toString("UTF-8"));
    }
}
