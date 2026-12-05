package com.alpha.home;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiNetworkSuggestion;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.os.StatFs;
import android.provider.Settings;
import android.text.InputType;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {
    private static final int GREEN = 0xFF3DDC5A, PANEL = 0xB3161A18, CARD = 0xCC252A28, WHITE = Color.WHITE;
    private Store store;
    private ImageView background;
    private LinearLayout root, content, panel;
    private TextView heroTitle, heroText;
    private int page = 0, section = 0;
    private Store.Game selected;
    private PadView pad;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, BluetoothDevice> found = new LinkedHashMap<>();
    private MsAuth auth;
    private LinearLayout cloudGrid;
    private String cloudQuery = "";
    private static final String XBOX_APP = "com.microsoft.xboxone.smartglass";

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (BluetoothDevice.ACTION_FOUND.equals(a)) {
                Parcelable x = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (x instanceof BluetoothDevice) {
                    BluetoothDevice d = (BluetoothDevice) x;
                    if (found.put(d.getAddress(), d) == null && page == 3 && section == 1) refreshPanel();
                }
            } else if (page == 3 && (section == 1 || section == 3 || (section == 0 && WifiManager.SCAN_RESULTS_AVAILABLE_ACTION.equals(a)))) {
                refreshPanel();
            }
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        Images.assets = getAssets();
        Images.dir = getCacheDir();
        FrameLayout frame = new FrameLayout(this);
        frame.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        background = new ImageView(this);
        background.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(background, new FrameLayout.LayoutParams(-1, -1));
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x66000000, 0x22000000, 0xDD000000}));
        frame.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        root = column();
        root.setPadding(dp(28), dp(14), dp(28), dp(10));
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);

        IntentFilter f = new IntentFilter();
        f.addAction(BluetoothDevice.ACTION_FOUND);
        f.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        f.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        f.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        f.addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, f, Context.RECEIVER_EXPORTED);
        else registerReceiver(receiver, f);
        show(0);
    }

    @Override protected void onResume() {
        super.onResume();
        store.endSession();
        applyScreen();
        show(page);
        syncGames();
        Cloud.sync(store, () -> { if (page == 0 || page == 1 || page == 5) show(page); });
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); if (i.hasCategory(Intent.CATEGORY_HOME)) show(0); }
    @Override protected void onDestroy() { unregisterReceiver(receiver); if (auth != null) auth.cancel(); super.onDestroy(); }
    @Override public void onBackPressed() { if (page != 0) show(0); }
    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) { if (page == 3) refreshPanel(); }

    // ---------- pages ----------

    private void show(int newPage) {
        page = newPage;
        pad = null;
        root.removeAllViews();
        root.addView(topBar());
        content = column();
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        List<Store.Game> games = visibleGames();
        if (selected != null && page <= 2) {
            Store.Game same = null;
            for (Store.Game g : games) if (g.name.equals(selected.name)) same = g;
            selected = same;
        }
        if (page == 0) home(games);
        else if (page == 1) grid(games);
        else if (page == 2) apps();
        else if (page == 3) settings();
        else if (page == 4) info();
        else if (page == 5) cloud();
        else friends();
        setBackgroundFor(page == 3 || page == 4 || page == 6 ? null : selected);
    }

    private View topBar() {
        LinearLayout bar = row();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout account = row();
        account.setGravity(Gravity.CENTER_VERTICAL);
        String name = store.p.getString("name", store.t("تسجيل الدخول", "Sign in", "Connexion"));
        TextView avatar = text(name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(), 18, WHITE);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(shape(0xFF1F7A33, 40, GREEN));
        account.addView(avatar, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout who = column();
        who.setPadding(dp(8), 0, 0, 0);
        who.addView(text(name, 13, WHITE));
        who.addView(text(store.p.getString("email", "Microsoft"), 10, 0xFFCCCCCC));
        who.addView(text("⏱ " + store.playTime(), 10, GREEN));
        account.addView(who);
        focusable(account, PANEL, 24, v -> { section = 5; show(3); });
        bar.addView(account, new LinearLayout.LayoutParams(dp(220), -2));

        LinearLayout tabs = row();
        tabs.setGravity(Gravity.CENTER);
        tabs.setBackground(shape(PANEL, 30, 0));
        // indexed by page number: 0 home, 1 games, 2 apps, 3 settings, 4 device, 5 cloud, 6 friends
        String[] labels = {
                store.t("الرئيسية", "Home", "Accueil"),
                store.t("الألعاب", "Games", "Jeux"),
                store.t("التطبيقات", "Apps", "Applis"),
                store.t("الإعدادات", "Settings", "Réglages"),
                store.t("الجهاز", "Device", "Appareil"),
                store.t("السحابة", "Cloud", "Cloud"),
                store.t("الأصدقاء", "Friends", "Amis")};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_games, R.drawable.ic_apps, R.drawable.ic_settings, R.drawable.ic_info, R.drawable.ic_cloud, R.drawable.ic_people};
        int[] order = {0, 1, 5, 2, 6, 3, 4};
        for (int k = 0; k < order.length; k++) {
            final int i = order[k];
            TextView t = text(labels[i], 11, WHITE);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(5), 0, 0);
            t.setCompoundDrawablesWithIntrinsicBounds(0, icons[i], 0, 0);
            focusable(t, 0, 18, v -> { show(i); });
            LinearLayout cell = column();
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.addView(t, new LinearLayout.LayoutParams(-1, dp(48)));
            View line = new View(this);
            line.setBackgroundColor(i == page ? GREEN : 0);
            cell.addView(line, new LinearLayout.LayoutParams(dp(56), dp(3)));
            tabs.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
        }
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
        tp.setMargins(dp(14), 0, dp(14), 0);
        bar.addView(tabs, tp);

        WifiManager w = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        BluetoothAdapter bt = adapter();
        if (w != null && w.isWifiEnabled()) bar.addView(statusIcon(R.drawable.ic_wifi));
        if (bt != null && bt.isEnabled()) bar.addView(statusIcon(R.drawable.ic_bt));
        bar.addView(text(" |  ", 16, 0x99FFFFFF));
        TextClock clock = new TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("HH:mm");
        clock.setTextColor(WHITE);
        clock.setTextSize(18);
        bar.addView(clock);
        return bar;
    }

    private View statusIcon(int res) {
        ImageView v = new ImageView(this);
        v.setImageResource(res);
        v.setPadding(0, 0, dp(10), 0);
        return v;
    }

    private void home(List<Store.Game> games) {
        LinearLayout hero = column();
        hero.setGravity(Gravity.CENTER_VERTICAL);
        heroTitle = text(selected == null ? "Alpha Home" : selected.name, 32, WHITE);
        heroTitle.setTypeface(Typeface.DEFAULT_BOLD);
        heroTitle.setSingleLine();
        hero.addView(heroTitle);
        heroText = text(store.t("العب مع أصدقائك في عالم مليء بالمغامرات", "Play with friends in a world full of adventure", "Jouez avec vos amis dans un monde d'aventures"), 12, WHITE);
        hero.addView(heroText);
        LinearLayout buttons = row();
        TextView playButton = button("▶   " + store.t("تشغيل اللعبة", "Play", "Jouer"), v -> { if (selected != null) play(selected); });
        playButton.setPadding(dp(52), dp(12), dp(52), dp(12));
        GradientDrawable pill = shape(0x99202422, 28, 0);
        pill.setStroke(dp(1), 0xCCFFFFFF);
        playButton.setBackground(pill);
        playButton.setOnFocusChangeListener((v, has) -> {
            GradientDrawable d = shape(0x99202422, 28, 0);
            d.setStroke(dp(has ? 3 : 1), has ? GREEN : 0xCCFFFFFF);
            v.setBackground(d);
        });
        buttons.addView(playButton);
        buttons.addView(button("•••", v -> { if (selected != null) editGame(selected); }));
        hero.addView(buttons);
        content.addView(hero, new LinearLayout.LayoutParams(-1, 0, 1));

        content.addView(text(store.t("الألعاب المثبتة", "My games", "Mes jeux") + "  ›", 14, WHITE));
        LinearLayout line = row();
        View first = null;
        for (Store.Game g : games) {
            View t = gameTile(g, games);
            if (g == selected) first = t;
            line.addView(t, tileParams(size(112), size(112)));
        }
        if (!store.xbox()) line.addView(addTile(), tileParams(size(112), size(112)));
        content.addView(scroll(line));

        content.addView(text(store.t("التطبيقات", "Apps", "Applications") + "  ›", 14, WHITE));
        LinearLayout apps = row();
        for (ResolveInfo r : installed()) apps.addView(appTile(r), tileParams(size(104), size(64)));
        apps.addView(storeTile(store.t("متجر Play", "Play Store", "Play Store"), "▶"), tileParams(size(104), size(64)));
        apps.addView(storeTile(store.t("إضافة تطبيق", "Add app", "Ajouter"), "+"), tileParams(size(104), size(64)));
        content.addView(scroll(apps));
        if (first != null) first.requestFocus();
    }

    private View gameTile(Store.Game g, List<Store.Game> games) {
        FrameLayout t = new FrameLayout(this);
        t.setPadding(dp(3), dp(3), dp(3), dp(3));
        ImageView art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        t.addView(art, new FrameLayout.LayoutParams(-1, -1));
        TextView label = text(g.name, 12, WHITE);
        label.setGravity(Gravity.CENTER);
        t.addView(label, new FrameLayout.LayoutParams(-1, -1));
        if (Cloud.has(store, g)) {
            TextView badge = text("☁", 11, WHITE);
            badge.setBackground(shape(0xCC107C10, 8, 0));
            badge.setPadding(dp(5), 0, dp(5), 0);
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            bp.setMargins(0, dp(4), dp(4), 0);
            t.addView(badge, bp);
        }
        art.setBackground(shape(0, 9, 0));
        art.setClipToOutline(true);
        Catalog.art(store, g, (tile, hero) -> {
            Images.load(tile, dp(130), bm -> { art.setImageBitmap(bm); label.setVisibility(View.GONE); });
            if (g == selected) setBackgroundFor(g);
        });
        focusable(t, color(g.name), 10, v -> play(g));
        t.setOnLongClickListener(v -> { editGame(g); return true; });
        View.OnFocusChangeListener base = t.getOnFocusChangeListener();
        t.setOnFocusChangeListener((v, has) -> {
            base.onFocusChange(v, has);
            if (has) {
                selected = g;
                if (page == 0) { heroTitle.setText(g.name); heroText.setText(gameLine(g)); }
                setBackgroundFor(g);
            }
        });
        return t;
    }

    private View addTile() {
        TextView t = text("+\n" + store.t("إضافة لعبة", "Add game", "Ajouter"), 13, WHITE);
        t.setGravity(Gravity.CENTER);
        focusable(t, CARD, 10, v -> editGame(null));
        return t;
    }

    private View storeTile(String name, String symbol) {
        TextView t = text(symbol + "\n" + name, 12, WHITE);
        t.setGravity(Gravity.CENTER);
        focusable(t, CARD, 10, v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=app&c=apps"))); }
            catch (Exception e) { toast(store.t("المتجر غير متاح", "Store not available", "Boutique indisponible")); }
        });
        return t;
    }

    private View appTile(ResolveInfo r) {
        LinearLayout t = column();
        t.setGravity(Gravity.CENTER);
        android.graphics.drawable.Drawable art = r.activityInfo.loadBanner(getPackageManager());
        if (art != null) {
            ImageView full = new ImageView(this);
            full.setScaleType(ImageView.ScaleType.FIT_XY);
            full.setImageDrawable(art);
            t.setPadding(dp(3), dp(3), dp(3), dp(3));
            t.addView(full, new LinearLayout.LayoutParams(-1, -1));
        } else {
            ImageView icon = new ImageView(this);
            icon.setImageDrawable(r.loadIcon(getPackageManager()));
            t.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));
            TextView n = text(String.valueOf(r.loadLabel(getPackageManager())), 10, WHITE);
            n.setSingleLine();
            n.setGravity(Gravity.CENTER);
            t.addView(n, new LinearLayout.LayoutParams(-1, -2));
        }
        focusable(t, CARD, 10, v -> openApp(r.activityInfo.packageName));
        View.OnFocusChangeListener base = t.getOnFocusChangeListener();
        t.setOnFocusChangeListener((v, has) -> {
            base.onFocusChange(v, has);
            if (has) {
                int c = color(r.activityInfo.packageName);
                background.setTag(null);
                background.setImageDrawable(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c, 0xFF050606}));
                android.graphics.drawable.Drawable banner = r.activityInfo.loadBanner(getPackageManager());
                if (banner != null) background.setImageDrawable(banner);
                if (page == 0) heroTitle.setText(r.loadLabel(getPackageManager()));
            }
        });
        return t;
    }

    private void grid(List<Store.Game> games) {
        LinearLayout all = column();
        LinearLayout line = null;
        int total = games.size() + (store.xbox() ? 0 : 1);
        for (int i = 0; i < total; i++) {
            if (i % 6 == 0) { line = row(); all.addView(line); }
            line.addView(i < games.size() ? gameTile(games.get(i), games) : addTile(), tileParams(size(110), size(110)));
        }
        content.addView(vertical(all));
    }

    private void apps() {
        LinearLayout all = column();
        LinearLayout line = null;
        List<ResolveInfo> list = installed();
        for (int i = 0; i < list.size(); i++) {
            if (i % 6 == 0) { line = row(); all.addView(line); }
            line.addView(appTile(list.get(i)), tileParams(size(110), size(74)));
        }
        content.addView(vertical(all));
    }

    private void info() {
        LinearLayout box = column();
        box.setBackground(shape(PANEL, 16, 0));
        box.setPadding(dp(24), dp(18), dp(24), dp(18));
        StatFs s = new StatFs(Environment.getDataDirectory().getPath());
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(m);
        String[] lines = {
                store.t("الجهاز: ", "Device: ", "Appareil : ") + Build.MANUFACTURER + " " + Build.MODEL,
                "Android " + Build.VERSION.RELEASE,
                store.t("المساحة المتاحة: ", "Free storage: ", "Stockage libre : ") + Formatter.formatFileSize(this, s.getAvailableBytes()) + " / " + Formatter.formatFileSize(this, s.getTotalBytes()),
                store.t("الذاكرة المتاحة: ", "Free memory: ", "Mémoire libre : ") + Formatter.formatFileSize(this, m.availMem) + " / " + Formatter.formatFileSize(this, m.totalMem),
                store.t("مدة اللعب: ", "Play time: ", "Temps de jeu : ") + store.playTime()};
        for (String l : lines) {
            TextView t = text(l, 16, WHITE);
            t.setPadding(0, dp(8), 0, dp(8));
            box.addView(t);
        }
        View back = button(store.t("رجوع", "Back", "Retour"), v -> show(0));
        box.addView(back);
        content.addView(box, margins(-1, -2, 18));
        back.requestFocus();
    }

    // ---------- settings ----------

    private void settings() {
        LinearLayout both = row();
        LinearLayout menu = column();
        menu.setBackgroundColor(0xEE1B1B1B);
        menu.setPadding(dp(8), dp(8), dp(8), dp(8));
        String[] names = {"Wi-Fi", "Bluetooth", store.t("الشاشة", "Display", "Écran"),
                store.t("أجهزة التحكم", "Controllers", "Manettes"), store.t("اللغة", "Language", "Langue"),
                store.t("الحساب والنظام", "Account & system", "Compte et système")};
        View focus = null;
        for (int i = 0; i < names.length; i++) {
            final int n = i;
            View v = item(names[i], i == section ? 0xFF107C10 : 0, x -> { section = n; found.clear(); refreshPanel(); if (n == 0) scanWifi(); });
            menu.addView(v);
            if (i == section) focus = v;
        }
        both.addView(menu, new LinearLayout.LayoutParams(dp(210), -1));
        panel = column();
        panel.setPadding(dp(14), dp(8), dp(14), dp(8));
        ScrollView sv = vertical(panel);
        sv.setBackgroundColor(0xEE1B1B1B);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
        p.setMargins(dp(12), 0, 0, 0);
        both.addView(sv, p);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -1);
        bp.setMargins(0, dp(12), 0, 0);
        content.addView(both, bp);
        refreshPanel();
        if (focus != null) focus.requestFocus();
    }

    private void refreshPanel() {
        if (page != 3 || panel == null) return;
        View f = panel.findFocus();
        int index = f == null ? -1 : panel.indexOfChild(f);
        panel.removeAllViews();
        pad = null;
        if (section == 0) wifiPanel();
        else if (section == 1) bluetoothPanel();
        else if (section == 2) displayPanel();
        else if (section == 3) controllerPanel();
        else if (section == 4) languagePanel();
        else accountPanel();
        if (index >= 0 && panel.getChildCount() > 0) panel.getChildAt(Math.min(index, panel.getChildCount() - 1)).requestFocus();
    }

    private void wifiPanel() {
        WifiManager w = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        if (w == null) return;
        panel.addView(item("Wi-Fi: " + onOff(w.isWifiEnabled()) + "  —  " + store.t("فتح / إغلاق الشبكة", "Turn on / off", "Activer / désactiver"), CARD,
                v -> system(Build.VERSION.SDK_INT >= 29 ? Settings.Panel.ACTION_WIFI : Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_WIFI_SETTINGS)));
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            panel.addView(item(store.t("اسمح بالموقع لإظهار الشبكات", "Allow location to list networks", "Autoriser la localisation"), CARD,
                    v -> requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1)));
            return;
        }
        panel.addView(item("⟳ " + store.t("بحث عن الشبكات", "Scan", "Rechercher"), CARD, v -> scanWifi()));
        List<String> seen = new ArrayList<>();
        try {
            for (ScanResult r : w.getScanResults()) {
                if (r.SSID == null || r.SSID.isEmpty() || seen.contains(r.SSID)) continue;
                seen.add(r.SSID);
                boolean secure = r.capabilities.contains("PSK") || r.capabilities.contains("SAE");
                panel.addView(item("📶 " + r.SSID + (secure ? " 🔒" : ""), CARD, v -> connectWifi(r.SSID, r.capabilities)));
            }
        } catch (SecurityException ignored) { }
        if (seen.isEmpty()) panel.addView(text(store.t("لا توجد نتائج. تأكد من تشغيل Wi-Fi والموقع.", "No results. Check Wi-Fi and location.", "Aucun résultat."), 13, WHITE));
    }

    @SuppressWarnings("deprecation")
    private void scanWifi() {
        WifiManager w = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        try { if (w != null) w.startScan(); } catch (SecurityException ignored) { }
    }

    private void connectWifi(String ssid, String caps) {
        boolean wpa2 = caps.contains("PSK"), wpa3 = !wpa2 && caps.contains("SAE");
        if (Build.VERSION.SDK_INT < 30 || (!wpa2 && !wpa3)) { system(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_SETTINGS); return; }
        EditText pass = field(store.t("كلمة مرور الشبكة", "Wi-Fi password", "Mot de passe"), "");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this).setTitle(ssid).setView(pass)
                .setPositiveButton(store.t("اتصال", "Connect", "Connecter"), (d, i) -> {
                    try {
                        WifiNetworkSuggestion.Builder b = new WifiNetworkSuggestion.Builder().setSsid(ssid);
                        if (wpa2) b.setWpa2Passphrase(pass.getText().toString()); else b.setWpa3Passphrase(pass.getText().toString());
                        ArrayList<WifiNetworkSuggestion> list = new ArrayList<>();
                        list.add(b.build());
                        startActivity(new Intent(Settings.ACTION_WIFI_ADD_NETWORKS).putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, list));
                    } catch (Exception e) {
                        toast(store.t("تعذر الاتصال من هنا. استعمل إعدادات النظام.", "Use system settings.", "Utilisez les réglages système."));
                        system(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_SETTINGS);
                    }
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private BluetoothAdapter adapter() {
        BluetoothManager m = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        return m == null ? null : m.getAdapter();
    }

    private boolean bluetoothAllowed() {
        return Build.VERSION.SDK_INT >= 31
                ? granted(Manifest.permission.BLUETOOTH_CONNECT) && granted(Manifest.permission.BLUETOOTH_SCAN)
                : granted(Manifest.permission.ACCESS_FINE_LOCATION);
    }

    private void askBluetooth() {
        requestPermissions(Build.VERSION.SDK_INT >= 31
                ? new String[]{Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN}
                : new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 2);
    }

    private void bluetoothPanel() {
        BluetoothAdapter a = adapter();
        if (a == null) { panel.addView(text("Bluetooth ✕", 14, WHITE)); return; }
        if (!bluetoothAllowed()) { panel.addView(item(store.t("اسمح باستعمال Bluetooth", "Allow Bluetooth", "Autoriser Bluetooth"), CARD, v -> askBluetooth())); return; }
        try {
            panel.addView(item("Bluetooth: " + onOff(a.isEnabled()) + "  —  " + store.t("تشغيل / إيقاف", "On / off", "Activer / désactiver"), CARD,
                    v -> system(a.isEnabled() ? Settings.ACTION_BLUETOOTH_SETTINGS : BluetoothAdapter.ACTION_REQUEST_ENABLE, Settings.ACTION_BLUETOOTH_SETTINGS)));
            if (!a.isEnabled()) return;
            panel.addView(item("⟳ " + store.t("بحث عن أجهزة", "Search devices", "Rechercher"), CARD, v -> {
                try { found.clear(); a.cancelDiscovery(); if (a.startDiscovery()) toast("…"); } catch (SecurityException e) { askBluetooth(); }
            }));
            panel.addView(text(store.t("الأجهزة المقترنة", "Paired devices", "Appareils associés"), 14, GREEN));
            for (BluetoothDevice d : a.getBondedDevices()) panel.addView(item("✓ " + label(d), CARD, v -> system(Settings.ACTION_BLUETOOTH_SETTINGS, Settings.ACTION_SETTINGS)));
            panel.addView(text(store.t("الأجهزة المتاحة", "Available devices", "Appareils disponibles"), 14, GREEN));
            for (BluetoothDevice d : found.values()) panel.addView(item("+ " + label(d), CARD, v -> {
                try { a.cancelDiscovery(); d.createBond(); } catch (SecurityException e) { askBluetooth(); }
            }));
        } catch (SecurityException e) { askBluetooth(); }
    }

    private String label(BluetoothDevice d) {
        try { return d.getName() == null ? d.getAddress() : d.getName(); } catch (SecurityException e) { return d.getAddress(); }
    }

    private void controllerPanel() {
        panel.addView(item("Bluetooth — " + store.t("إضافة جهاز تحكم", "Add a controller", "Ajouter une manette"), CARD, v -> { section = 1; show(3); }));
        panel.addView(text(store.t("الأجهزة المتصلة (اختر لعرض الصورة)", "Connected (select to view)", "Connectés (choisir)"), 13, GREEN));
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || d.isVirtual()) continue;
            boolean gp = (d.getSources() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD;
            boolean dpad = (d.getSources() & InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD;
            if (gp || dpad) panel.addView(item((gp ? "🎮 " : "📺 ") + d.getName(), CARD, v -> showPad(!gp, d.getName())));
        }
        panel.addView(item(store.t("تبديل وظيفة زر", "Remap a button", "Réassigner un bouton"), CARD, v -> remap()));
        panel.addView(item(store.t("إرجاع الأزرار الأصلية", "Reset buttons", "Réinitialiser"), CARD, v -> {
            for (String k : new ArrayList<>(store.p.getAll().keySet())) if (k.startsWith("map_")) store.p.edit().remove(k).apply();
            toast("✓");
        }));
    }

    private void showPad(boolean remote, String name) {
        refreshPanel();
        panel.addView(text(name + " — " + store.t("اضغط الأزرار لتجربتها", "Press buttons to test", "Testez les boutons"), 13, WHITE));
        pad = new PadView(this, remote);
        panel.addView(pad, new LinearLayout.LayoutParams(-1, dp(220)));
    }

    private void remap() {
        String[] names = {store.t("موافق", "OK", "OK"), store.t("رجوع", "Back", "Retour"), store.t("القائمة / تعديل", "Menu / edit", "Menu / modifier"), store.t("الرئيسية", "Home page", "Accueil")};
        int[] codes = {KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_MODE};
        new AlertDialog.Builder(this).setTitle(store.t("اختر الوظيفة", "Choose action", "Choisir l'action")).setItems(names, (d, which) -> {
            AlertDialog wait = new AlertDialog.Builder(this).setTitle(names[which])
                    .setMessage(store.t("اضغط الآن الزر الجديد (مثل A أو B أو X أو Y)", "Press the new button (A, B, X, Y…)", "Appuyez sur le nouveau bouton")).create();
            wait.setOnKeyListener((dlg, code, e) -> {
                if (code == KeyEvent.KEYCODE_BACK) return false;
                // Navigation keys stay fixed so the menus can never become unusable.
                if (!KeyEvent.isGamepadButton(code) && code != KeyEvent.KEYCODE_MENU && !(code >= KeyEvent.KEYCODE_PROG_RED && code <= KeyEvent.KEYCODE_PROG_BLUE)) return false;
                if (e.getAction() == KeyEvent.ACTION_UP) {
                    store.p.edit().putInt("map_" + code, codes[which]).apply();
                    dlg.dismiss();
                    toast("✓ " + KeyEvent.keyCodeToString(code));
                }
                return true;
            });
            wait.show();
        }).show();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        boolean press = e.getAction() == KeyEvent.ACTION_DOWN;
        if (pad != null) pad.key(code, press);
        int target = store.p.getInt("map_" + code, 0);
        if (target == 0 && code == KeyEvent.KEYCODE_BUTTON_A) target = KeyEvent.KEYCODE_DPAD_CENTER;
        if (target == 0 && code == KeyEvent.KEYCODE_BUTTON_B) target = KeyEvent.KEYCODE_BACK;
        if (target == 0) target = code;
        if (target == KeyEvent.KEYCODE_BUTTON_MODE) { if (!press) show(0); return true; }
        if (target == KeyEvent.KEYCODE_MENU) { if (!press && selected != null && page < 2) editGame(selected); return true; }
        if (target == KeyEvent.KEYCODE_BACK) { if (!press) onBackPressed(); return true; }
        if (target != code) e = new KeyEvent(e.getDownTime(), e.getEventTime(), e.getAction(), target, e.getRepeatCount());
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if (pad != null) {
            pad.key(KeyEvent.KEYCODE_BUTTON_L2, Math.max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)) > 0.3f);
            pad.key(KeyEvent.KEYCODE_BUTTON_R2, Math.max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)) > 0.3f);
        }
        return super.dispatchGenericMotionEvent(e);
    }

    private void displayPanel() {
        int dim = store.p.getInt("dim", 100);
        panel.addView(item(store.t("سطوع الواجهة: ", "Brightness: ", "Luminosité : ") + dim + "%", CARD, v -> {
            store.p.edit().putInt("dim", dim <= 40 ? 100 : dim - 20).apply(); applyScreen(); refreshPanel();
        }));
        int scale = store.p.getInt("scale", 100);
        panel.addView(item(store.t("حجم المربعات: ", "Tile size: ", "Taille : ") + scale + "%", CARD, v -> {
            store.p.edit().putInt("scale", scale >= 130 ? 80 : scale + 10).apply(); refreshPanel();
        }));
        toggle("awake", false, store.t("إبقاء الشاشة مضاءة", "Keep screen on", "Garder l'écran allumé"));
        toggle("sound", true, store.t("صوت التنقل", "Navigation sound", "Son de navigation"));
        toggle("zoom", true, store.t("تكبير المربع المحدد", "Zoom on focus", "Zoom"));
        toggle("cloudonly", false, store.t("إظهار الألعاب السحابية فقط", "Cloud-playable games only", "Jeux cloud seulement"));
        panel.addView(item(store.t("وقت الإطفاء (إعدادات النظام)", "Sleep timer (system)", "Veille (système)"), CARD, v -> system(Settings.ACTION_DISPLAY_SETTINGS, Settings.ACTION_SETTINGS)));
    }

    private void toggle(String key, boolean def, String name) {
        boolean on = store.p.getBoolean(key, def);
        panel.addView(item(name + ": " + onOff(on), CARD, v -> { store.p.edit().putBoolean(key, !on).apply(); applyScreen(); refreshPanel(); }));
    }

    private void applyScreen() {
        WindowManager.LayoutParams p = getWindow().getAttributes();
        int dim = store.p.getInt("dim", 100);
        p.screenBrightness = dim == 100 ? -1f : dim / 100f;
        getWindow().setAttributes(p);
        root.setAlpha(0.4f + 0.6f * dim / 100f);
        background.setAlpha(dim / 100f);
        if (store.p.getBoolean("awake", false)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void languagePanel() {
        String[][] all = {{"ar", "العربية"}, {"en", "English"}, {"fr", "Français"}};
        for (String[] l : all) panel.addView(item((store.lang().equals(l[0]) ? "● " : "○ ") + l[1], CARD, v -> { store.p.edit().putString("lang", l[0]).apply(); show(3); }));
    }

    private void accountPanel() {
        if (store.p.contains("name")) {
            panel.addView(text(store.p.getString("name", "") + "\n" + store.p.getString("email", ""), 15, WHITE));
            panel.addView(item(store.t("تسجيل الخروج", "Sign out", "Déconnexion"), CARD, v -> { store.p.edit().putBoolean("out", true).remove("name").remove("email").remove("refresh").remove("xgames").remove("xfriends").apply(); selected = null; show(3); }));
            panel.addView(item("⟳ " + store.t("تحديث ألعاب Xbox الآن", "Refresh Xbox games now", "Actualiser les jeux Xbox"), CARD, v -> { lastSync = 0; syncGames(); toast("…"); }));
        } else panel.addView(item(store.t("تسجيل الدخول بحساب Microsoft", "Sign in with Microsoft", "Se connecter avec Microsoft"), CARD, v -> login()));
        panel.addView(item(store.t("إدخال Azure Client ID", "Enter Azure Client ID", "Saisir Azure Client ID") + (clientId().isEmpty() ? "" : "  ✓"), CARD, v -> askKey("Azure Client ID", "cid")));
        panel.addView(item(store.t("إدخال مفتاح OpenXBL (مجاني)", "Enter OpenXBL key (free)", "Saisir la clé OpenXBL (gratuite)") + (xblKey().isEmpty() ? "" : "  ✓"), CARD, v -> askKey("OpenXBL key", "xblkey")));
        panel.addView(item(store.t("تعيينه كواجهة رئيسية (يفتح تلقائياً)", "Set as home app", "Définir comme accueil"), CARD, v -> system(Settings.ACTION_HOME_SETTINGS, Settings.ACTION_SETTINGS)));
        panel.addView(item(store.t("إعدادات النظام", "System settings", "Réglages système"), CARD, v -> system(Settings.ACTION_SETTINGS, Settings.ACTION_SETTINGS)));
    }

    private String clientId() { return !BuildConfig.MS_CLIENT_ID.isEmpty() ? BuildConfig.MS_CLIENT_ID : store.p.getString("cid", ""); }
    private String xblKey() { return !BuildConfig.XBL_KEY.isEmpty() ? BuildConfig.XBL_KEY : store.p.getString("xblkey", ""); }

    private void askKey(String title, String key) {
        EditText e = field(title, store.p.getString(key, ""));
        new AlertDialog.Builder(this).setTitle(title).setView(e)
                .setPositiveButton(store.t("حفظ", "Save", "Enregistrer"), (d, i) -> {
                    store.p.edit().putString(key, e.getText().toString().trim()).apply();
                    lastSync = 0;
                    refreshPanel();
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void login() {
        String cid = clientId();
        if (cid.isEmpty() && !xblKey().isEmpty()) {
            store.p.edit().remove("out").apply();
            lastSync = 0;
            toast("…");
            syncGames();
            return;
        }
        if (cid.isEmpty()) {
            toast(store.t("أدخل Azure Client ID أو مفتاح OpenXBL أولاً (راجع README)", "Enter an Azure Client ID or an OpenXBL key first (see README)", "Saisissez d'abord un Client ID ou une clé OpenXBL (voir README)"));
            return;
        }
        store.p.edit().remove("out").apply();
        if (auth != null) auth.cancel();
        MsAuth mine = new MsAuth();
        auth = mine;
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Microsoft").setMessage("…").setNegativeButton(android.R.string.cancel, null).create();
        d.setOnDismissListener(x -> mine.cancel());
        d.show();
        mine.signIn(cid, new MsAuth.Listener() {
            @Override public void code(String code, String url) {
                d.setMessage(store.t("من هاتفك افتح:", "On your phone open:", "Sur votre téléphone :") + "\n" + url + "\n\n" + store.t("وأدخل الرمز:", "Enter code:", "Code :") + "  " + code);
            }
            @Override public void success(String tag, String refresh, String games, String friends) {
                saveAccount(tag, refresh, games, friends);
                d.dismiss();
                if (games == null) toast(store.t("تم الدخول، لكن تعذر جلب الألعاب", "Signed in, but games could not be loaded", "Connecté, jeux indisponibles"));
                selected = null;
                show(page);
            }
            @Override public void error(String m) { d.setMessage(m); }
        });
    }

    private void saveAccount(String tag, String refresh, String games, String friends) {
        android.content.SharedPreferences.Editor e = store.p.edit().putString("name", tag).putString("email", "Xbox");
        if (!refresh.isEmpty()) e.putString("refresh", refresh);
        if (games != null) e.putString("xgames", games);
        if (friends != null) e.putString("xfriends", friends);
        e.apply();
    }

    private long lastSync;

    /** Reloads the played games, achievements progress and friends from the real Xbox account. */
    private void syncGames() {
        if (store.p.getBoolean("out", false) || System.currentTimeMillis() - lastSync < 60000) return;
        MsAuth.Listener l = new MsAuth.Listener() {
            @Override public void code(String c, String u) { }
            @Override public void success(String tag, String refresh, String games, String friends) {
                if (store.p.getBoolean("out", false)) return;
                boolean changed = (games != null && !games.equals(store.p.getString("xgames", ""))) || !store.p.contains("name");
                saveAccount(tag, refresh, games, friends);
                if (changed) { selected = null; show(page); }
                else if (page == 6) show(6);
            }
            @Override public void error(String m) { toast(m); }
        };
        String cid = clientId(), token = store.p.getString("refresh", "");
        if (!cid.isEmpty() && !token.isEmpty()) {
            lastSync = System.currentTimeMillis();
            new MsAuth().refresh(cid, token, l);
        } else if (!xblKey().isEmpty()) {
            lastSync = System.currentTimeMillis();
            new MsAuth().openXbl(xblKey(), l);
        }
    }

    // ---------- actions ----------

    private void play(Store.Game g) {
        try {
            Intent i;
            if (g.url.startsWith("https://")) {
                // The official Xbox app when it is installed, otherwise the browser.
                i = new Intent(Intent.ACTION_VIEW, Uri.parse(g.url));
                Intent app = new Intent(i).setPackage(XBOX_APP);
                if (app.resolveActivity(getPackageManager()) != null) i = app;
                if (store.xbox() && !Cloud.ids(store).isEmpty() && !Cloud.has(store, g))
                    toast(store.t("قد لا تتوفر هذه اللعبة للتشغيل السحابي", "This game may not be available in the cloud", "Ce jeu n'est peut-être pas disponible dans le cloud"));
            } else {
                i = getPackageManager().getLeanbackLaunchIntentForPackage(g.url);
                if (i == null) i = getPackageManager().getLaunchIntentForPackage(g.url);
            }
            store.startSession();
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            store.p.edit().remove("start").apply();
            toast(store.t("لا يوجد متصفح أو تطبيق لفتح هذه اللعبة", "No browser or app can open this game", "Aucune application pour ce jeu"));
        }
    }

    private String gameLine(Store.Game g) {
        if (g.pct < 0) return store.t("العب مع أصدقائك في عالم مليء بالمغامرات", "Play with friends in a world full of adventure", "Jouez avec vos amis dans un monde d'aventures");
        StringBuilder b = new StringBuilder("🏆 " + g.gs + "/" + g.gst + " G  ·  " + g.pct + "%");
        if (g.last.length() >= 10) b.append("  ·  ").append(store.t("آخر لعب: ", "Last played: ", "Dernière partie : ")).append(g.last, 0, 10);
        return b.toString();
    }

    private List<Store.Game> visibleGames() {
        List<Store.Game> all = store.games();
        if (!store.xbox() || !store.p.getBoolean("cloudonly", false) || Cloud.ids(store).isEmpty()) return all;
        List<Store.Game> out = new ArrayList<>();
        for (Store.Game g : all) if (Cloud.has(store, g)) out.add(g);
        return out;
    }

    // ---------- cloud catalog and friends ----------

    private void cloud() {
        EditText q = field(store.t("ابحث في ألعاب Xbox السحابية", "Search Xbox cloud games", "Rechercher un jeu cloud"), cloudQuery);
        q.setTextColor(WHITE);
        q.setHintTextColor(0x99FFFFFF);
        q.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { cloudQuery = s.toString(); fillCloud(); }
            @Override public void afterTextChanged(android.text.Editable e) { }
        });
        content.addView(q, margins(-1, -2, 6));
        cloudGrid = column();
        content.addView(vertical(cloudGrid), new LinearLayout.LayoutParams(-1, 0, 1));
        fillCloud();
        Cloud.details(store, () -> { if (page == 5 && cloudGrid != null && cloudGrid.findFocus() == null) fillCloud(); });
    }

    private void fillCloud() {
        if (cloudGrid == null) return;
        cloudGrid.removeAllViews();
        String f = cloudQuery.trim().toLowerCase(java.util.Locale.ROOT);
        List<Store.Game> shown = new ArrayList<>();
        for (Store.Game g : Cloud.games(store)) if (f.isEmpty() || g.name.toLowerCase(java.util.Locale.ROOT).contains(f)) shown.add(g);
        if (shown.isEmpty()) {
            cloudGrid.addView(text(Cloud.games(store).isEmpty()
                    ? store.t("جارٍ تحميل القائمة… إن لم تظهر فالخدمة قد لا تتوفر في بلدك أو لا يوجد اتصال.", "Loading… if nothing appears, the service may not be available in your country or you are offline.", "Chargement… sinon le service n'est peut-être pas disponible dans votre pays.")
                    : store.t("لا توجد نتائج", "No results", "Aucun résultat"), 14, WHITE));
            return;
        }
        LinearLayout line = null;
        for (int i = 0; i < shown.size(); i++) {
            if (i % 6 == 0) { line = row(); cloudGrid.addView(line); }
            line.addView(gameTile(shown.get(i), shown), tileParams(size(110), size(110)));
        }
    }

    private void friends() {
        LinearLayout box = column();
        box.setBackground(shape(PANEL, 16, 0));
        box.setPadding(dp(18), dp(12), dp(18), dp(12));
        View top;
        if (!store.p.contains("name")) {
            box.addView(text(store.t("سجّل الدخول بحساب Xbox لرؤية أصدقائك", "Sign in with Xbox to see your friends", "Connectez-vous pour voir vos amis"), 16, WHITE));
            top = button(store.t("تسجيل الدخول", "Sign in", "Connexion"), v -> { section = 5; show(3); });
        } else {
            top = button("⟳ " + store.t("تحديث", "Refresh", "Actualiser"), v -> { lastSync = 0; syncGames(); toast("…"); });
        }
        box.addView(top);
        if (store.p.contains("name")) {
            JSONArray a;
            try { a = new JSONArray(store.p.getString("xfriends", "[]")); } catch (Exception e) { a = new JSONArray(); }
            if (a.length() == 0) box.addView(text(store.t("لا توجد بيانات أصدقاء (قد لا يدعمها مفتاح OpenXBL)", "No friends data", "Aucune donnée d'amis"), 14, WHITE));
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) box.addView(friendRow(a.optJSONObject(i)));
        }
        content.addView(vertical(box), margins(-1, -1, 14));
        top.requestFocus();
    }

    private View friendRow(JSONObject o) {
        LinearLayout r = row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(10), dp(6), dp(10), dp(6));
        ImageView pic = new ImageView(this);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pic.setBackground(shape(0xFF1F7A33, 40, 0));
        pic.setClipToOutline(true);
        Images.load(o.optString("pic"), dp(40), bm -> pic.setImageBitmap(bm));
        r.addView(pic, new LinearLayout.LayoutParams(dp(40), dp(40)));
        boolean on = o.optBoolean("online");
        LinearLayout t = column();
        t.setPadding(dp(12), 0, 0, 0);
        t.addView(text((on ? "● " : "○ ") + o.optString("name"), 15, on ? GREEN : WHITE));
        String status = o.optString("text");
        if (!status.isEmpty()) t.addView(text(status, 11, 0xFFCCCCCC));
        r.addView(t);
        focusable(r, 0x22FFFFFF, 8, v -> { });
        r.setLayoutParams(margins(-1, -2, 3));
        return r;
    }

    private void openApp(String pkg) {
        PackageManager pm = getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        if (i != null) try { startActivity(i); } catch (Exception e) { toast(String.valueOf(e.getMessage())); }
    }

    private List<ResolveInfo> installed() {
        Map<String, ResolveInfo> out = new LinkedHashMap<>();
        for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER})
            for (ResolveInfo r : getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category), 0))
                if (!r.activityInfo.packageName.equals(getPackageName()) && !out.containsKey(r.activityInfo.packageName))
                    out.put(r.activityInfo.packageName, r);
        List<ResolveInfo> list = new ArrayList<>(out.values());
        list.sort((x, y) -> rank(x.activityInfo.packageName) - rank(y.activityInfo.packageName));
        return list;
    }

    private int rank(String pkg) {
        String[] order = {"youtube", "netflix", "disney", "amazon", "spotify", "tiktok"};
        for (int i = 0; i < order.length; i++) if (pkg.contains(order[i])) return i;
        return order.length;
    }

    private void editGame(Store.Game g) {
        if (store.xbox()) { toast(store.t("القائمة تأتي من حساب Xbox", "The list comes from your Xbox account", "La liste vient de votre compte Xbox")); return; }
        List<Store.Game> games = store.games();
        int found = -1;
        if (g != null) for (int i = 0; i < games.size(); i++) if (games.get(i).name.equals(g.name)) { found = i; break; }
        final int at = found;
        Store.Game old = at >= 0 ? games.get(at) : new Store.Game();
        LinearLayout form = column();
        EditText name = field(store.t("اسم اللعبة", "Name", "Nom"), old.name);
        EditText url = field(store.t("رابط اللعبة السحابية", "Cloud game link", "Lien du jeu"), old.url);
        EditText art = field(store.t("رابط صورة المربع (https)", "Tile image link", "Image carrée"), old.art);
        EditText bg = field(store.t("رابط صورة الخلفية (https)", "Background image link", "Image de fond"), old.background);
        for (EditText e : new EditText[]{name, url, art, bg}) form.addView(e);
        AlertDialog.Builder b = new AlertDialog.Builder(this).setView(vertical(form))
                .setPositiveButton(store.t("حفظ", "Save", "Enregistrer"), (d, i) -> {
                    if (name.getText().toString().trim().isEmpty()) return;
                    old.name = name.getText().toString().trim(); old.url = url.getText().toString().trim();
                    old.art = art.getText().toString().trim(); old.background = bg.getText().toString().trim();
                    if (at < 0) games.add(old);
                    store.saveGames(games); selected = old; show(page);
                }).setNegativeButton(android.R.string.cancel, null);
        if (at >= 0) b.setNeutralButton(store.t("حذف", "Delete", "Supprimer"), (d, i) -> { games.remove(at); store.saveGames(games); selected = null; show(page); });
        b.show();
    }

    private void setBackgroundFor(Store.Game g) {
        int c = g == null ? 0xFF1B2420 : color(g.name);
        String url = "";
        if (g != null) {
            String[] official = Catalog.cached(store, g);
            url = !g.background.isEmpty() ? g.background : !official[1].isEmpty() ? official[1] : !g.art.isEmpty() ? g.art : official[0];
        }
        final String wanted = g == null ? "asset:home.jpg" : url;
        background.setTag(wanted);
        background.setImageDrawable(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c, 0xFF050606}));
        Images.load(wanted, 1280, bm -> { if (wanted.equals(background.getTag())) background.setImageBitmap(bm); });
    }

    // ---------- small view helpers ----------

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private int size(int v) { return v * store.p.getInt("scale", 100) / 100; }
    private int color(String s) { return Color.HSVToColor(new float[]{Math.abs(s.hashCode() % 360), 0.55f, 0.45f}); }
    private String onOff(boolean b) { return b ? store.t("تشغيل", "On", "Activé") : store.t("إيقاف", "Off", "Désactivé"); }
    private boolean granted(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
    private LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setClipChildren(false); return l; }
    private LinearLayout column() { LinearLayout l = row(); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private TextView text(String s, int sp, int c) { TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(c); return t; }
    private EditText field(String hint, String value) { EditText e = new EditText(this); e.setHint(hint); e.setText(value); e.setSingleLine(); return e; }

    private GradientDrawable shape(int fill, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(dp(3), stroke);
        return d;
    }

    private void focusable(View v, int fill, int radius, View.OnClickListener click) {
        v.setFocusable(true);
        v.setClickable(true);
        v.setBackground(shape(fill, radius, 0));
        v.setOnClickListener(click);
        v.setSoundEffectsEnabled(store.p.getBoolean("sound", true));
        v.setOnFocusChangeListener((x, has) -> {
            x.setBackground(shape(fill, radius, has ? GREEN : 0));
            float z = has && store.p.getBoolean("zoom", true) ? 1.06f : 1f;
            x.animate().scaleX(z).scaleY(z).setDuration(120).start();
            if (has && store.p.getBoolean("sound", true)) x.playSoundEffect(android.view.SoundEffectConstants.NAVIGATION_DOWN);
        });
    }

    private TextView button(String s, View.OnClickListener c) {
        TextView t = text(s, 14, WHITE);
        t.setPadding(dp(24), dp(10), dp(24), dp(10));
        focusable(t, CARD, 24, c);
        t.setLayoutParams(margins(-2, -2, 6));
        return t;
    }

    private TextView item(String s, int fill, View.OnClickListener c) {
        TextView t = text(s, 14, WHITE);
        t.setPadding(dp(14), dp(11), dp(14), dp(11));
        focusable(t, fill == CARD ? 0xFF2F2F2F : fill, 2, c);
        t.setLayoutParams(margins(-1, -2, 3));
        return t;
    }

    private LinearLayout.LayoutParams margins(int w, int h, int m) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(m), dp(m), dp(m), dp(m));
        return p;
    }

    private LinearLayout.LayoutParams tileParams(int w, int h) { return margins(dp(w), dp(h), 6); }

    private HorizontalScrollView scroll(View child) {
        HorizontalScrollView s = new HorizontalScrollView(this);
        s.setHorizontalScrollBarEnabled(false);
        s.setClipChildren(false);
        s.addView(child);
        return s;
    }

    private ScrollView vertical(View child) {
        ScrollView s = new ScrollView(this);
        s.addView(child, new ViewGroup.LayoutParams(-1, -2));
        return s;
    }

    private void system(String action, String fallback) {
        try { startActivity(new Intent(action)); }
        catch (Exception e) {
            try { startActivity(new Intent(fallback)); }
            catch (Exception x) { toast(store.t("غير متاح على هذا الجهاز", "Not available on this device", "Indisponible")); }
        }
    }
}
