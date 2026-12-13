package com.custom.tvshortcutstudio;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Base64;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class MainActivity extends Activity {
    private WebView uiWebView;
    private WebView previewWebView;
    private FrameLayout rootLayout;
    private boolean previewOpen = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(Color.parseColor("#0a0d14"));

        uiWebView = new WebView(this);
        uiWebView.setBackgroundColor(Color.parseColor("#0a0d14"));
        WebSettings ws = uiWebView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setAllowFileAccessFromFileURLs(true);
        ws.setAllowUniversalAccessFromFileURLs(true);
        uiWebView.addJavascriptInterface(new TvBridge(), "AndroidTV");
        uiWebView.setWebViewClient(new WebViewClient());
        uiWebView.setWebChromeClient(new WebChromeClient());
        rootLayout.addView(uiWebView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        previewWebView = new WebView(this);
        previewWebView.setBackgroundColor(Color.BLACK);
        WebSettings pws = previewWebView.getSettings();
        pws.setJavaScriptEnabled(true);
        pws.setDomStorageEnabled(true);
        pws.setUseWideViewPort(true);
        pws.setLoadWithOverviewMode(true);
        pws.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        pws.setUserAgentString("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36");
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(previewWebView, true);
        previewWebView.setWebViewClient(new WebViewClient());
        previewWebView.setWebChromeClient(new WebChromeClient());
        previewWebView.setVisibility(View.GONE);

        FrameLayout.LayoutParams pLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        pLp.topMargin = 108;
        rootLayout.addView(previewWebView, pLp);

        setContentView(rootLayout);
        uiWebView.loadUrl("file:///android_asset/index.html");

        IntentFilter pkgFilter = new IntentFilter();
        pkgFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pkgFilter.addDataScheme("package");
        registerReceiver(pkgReceiver, pkgFilter);
    }

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            runOnUiThread(() -> {
                if (uiWebView != null) {
                    uiWebView.evaluateJavascript("window.onAppResume && window.onAppResume()", null);
                }
            });
        }
    };

    private int nextVersionCode(String pkg) {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(pkg, 0);
            long cur = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            return (int) Math.max(1, cur + 1);
        } catch (Exception e) {
            return 1;
        }
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(pkgReceiver); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (uiWebView != null) {
            uiWebView.evaluateJavascript("window.onAppResume && window.onAppResume()", null);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (previewOpen) {
                runOnUiThread(() -> {
                    if (previewWebView.canGoBack()) {
                        previewWebView.goBack();
                    } else {
                        closePreviewInternal();
                        uiWebView.evaluateJavascript("window.onPreviewClosed && window.onPreviewClosed()", null);
                    }
                });
                return true;
            }
            uiWebView.evaluateJavascript("(window.onTvBack && window.onTvBack()) ? '1' : '0'", val -> {
                if (!"\"1\"".equals(val) && !"1".equals(val)) {
                    finish();
                }
            });
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void closePreviewInternal() {
        previewOpen = false;
        previewWebView.setVisibility(View.GONE);
        previewWebView.loadUrl("about:blank");
    }

    private static Bitmap drawableToBitmap(Drawable d, int size) {
        if (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null) {
            Bitmap src = ((BitmapDrawable) d).getBitmap();
            return Bitmap.createScaledBitmap(src, size, size, true);
        }
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        d.setBounds(0, 0, size, size);
        d.draw(c);
        return b;
    }

    private static byte[] bitmapToPng(Bitmap b) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 95, bos);
        return bos.toByteArray();
    }

    private static Bitmap makeIcon512(Bitmap fg, String label) {
        Bitmap out = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, 512, 512, Color.parseColor("#1a233a"), Color.parseColor("#0c111d"), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 512, 512, bg);
        if (fg != null) {
            int pad = 76;
            c.drawBitmap(fg, null, new RectF(pad, pad, 512 - pad, 512 - pad), new Paint(Paint.FILTER_BITMAP_FLAG));
        } else {
            Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(Color.WHITE);
            tp.setTypeface(Typeface.DEFAULT_BOLD);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTextSize(170);
            String txt = (label != null && label.trim().length() > 0)
                    ? label.trim().substring(0, Math.min(2, label.trim().length())).toUpperCase() : "TV";
            c.drawText(txt, 256, 315, tp);
        }
        return out;
    }

    private static Bitmap makeBanner640(Bitmap fg, String label) {
        Bitmap out = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, 640, 360, Color.parseColor("#1e2942"), Color.parseColor("#0d121f"), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 640, 360, bg);

        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(3);
        border.setColor(Color.argb(45, 255, 255, 255));
        c.drawRoundRect(new RectF(18, 18, 622, 342), 28, 28, border);

        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(Color.WHITE);
        tp.setTypeface(Typeface.DEFAULT_BOLD);
        String txt = label == null ? "App" : label.trim();
        if (txt.length() > 16) txt = txt.substring(0, 15) + "…";

        if (fg != null) {
            c.drawBitmap(fg, null, new RectF(64, 96, 232, 264), new Paint(Paint.FILTER_BITMAP_FLAG));
            tp.setTextSize(txt.length() > 11 ? 42 : 52);
            tp.setTextAlign(Paint.Align.LEFT);
            c.drawText(txt, 264, 198, tp);
        } else {
            tp.setTextSize(txt.length() > 11 ? 52 : 64);
            tp.setTextAlign(Paint.Align.CENTER);
            c.drawText(txt, 320, 200, tp);
        }
        return out;
    }

    private static String shortHash(String s) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) sb.append(String.format("%02x", d[i]));
        return sb.toString();
    }

    private static String fetchText(String urlStr, int maxBytes) {
        try {
            String cur = urlStr;
            HttpURLConnection conn = null;
            for (int hop = 0; hop < 5; hop++) {
                conn = (HttpURLConnection) new URL(cur).openConnection();
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36");
                conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/json,*/*;q=0.8");
                conn.setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9,uk;q=0.8,en;q=0.7");
                conn.setConnectTimeout(7000);
                conn.setReadTimeout(7000);
                conn.setInstanceFollowRedirects(false);
                int code = conn.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = conn.getHeaderField("Location");
                    if (loc == null || loc.isEmpty()) break;
                    cur = new URL(new URL(cur), loc).toString();
                    continue;
                }
                break;
            }
            if (conn == null) return "";
            try (InputStream is = conn.getInputStream()) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n, total = 0;
                while ((n = is.read(buf)) > 0 && total < maxBytes) {
                    bos.write(buf, 0, n);
                    total += n;
                }
                return new String(bos.toByteArray(), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            return "";
        }
    }

    private static String cleanTitle(String raw) {
        if (raw == null) return "";
        String t = raw.replaceAll("\\s+", " ").trim()
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ")
                .replace("&mdash;", "—")
                .replace("&ndash;", "–");
        // Strip long marketing suffix after " | ", " — ", " – ", " - "
        String[] seps = { " | ", " — ", " – ", " - ", " : " };
        for (String sep : seps) {
            int idx = t.indexOf(sep);
            if (idx >= 2) {
                t = t.substring(0, idx).trim();
                break;
            }
        }
        if (t.length() > 26) t = t.substring(0, 26).trim();
        return t;
    }

    private static String extractMetaContent(String html, String attrPattern) {
        Pattern p1 = Pattern.compile("<meta[^>]+(?:" + attrPattern + ")[^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
        Matcher m1 = p1.matcher(html);
        if (m1.find()) return m1.group(1).trim();
        Pattern p2 = Pattern.compile("<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+(?:" + attrPattern + ")", Pattern.CASE_INSENSITIVE);
        Matcher m2 = p2.matcher(html);
        if (m2.find()) return m2.group(1).trim();
        return "";
    }

    private static Bitmap fetchBitmap(String urlStr) {
        if (urlStr == null || urlStr.trim().isEmpty()) return null;
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(urlStr.trim()).openConnection();
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setInstanceFollowRedirects(true);
            try (InputStream is = conn.getInputStream()) {
                Bitmap b = BitmapFactory.decodeStream(is);
                if (b != null && b.getWidth() >= 16) return b;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static class SiteMeta {
        String url;
        String title;
        Bitmap icon;
    }

    // Auto-extracts PWA manifest (short_name/name + largest icon) or HTML site_name/title + icon
    private static SiteMeta resolveSiteMeta(String rawUrl) throws Exception {
        String urlStr = rawUrl.trim();
        if (!urlStr.startsWith("http://") && !urlStr.startsWith("https://")) {
            urlStr = "https://" + urlStr;
        }
        URL base = new URL(urlStr);
        String host = base.getHost();
        SiteMeta meta = new SiteMeta();
        meta.url = urlStr;
        meta.title = "";

        String html = fetchText(urlStr, 256 * 1024);
        List<String> iconCandidates = new ArrayList<>();

        // 1. Check PWA manifest (<link rel="manifest" href="...">)
        Matcher mMan = Pattern.compile("<link[^>]+rel=[\"']manifest[\"'][^>]+href=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        if (!mMan.find()) {
            mMan = Pattern.compile("<link[^>]+href=[\"']([^\"']+)[\"'][^>]+rel=[\"']manifest[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        }
        if (mMan.find()) {
            try {
                URL manUrl = new URL(base, mMan.group(1));
                String manJson = fetchText(manUrl.toString(), 64 * 1024);
                if (!manJson.isEmpty()) {
                    JSONObject man = new JSONObject(manJson);
                    String sn = man.optString("short_name", "").trim();
                    String nm = man.optString("name", "").trim();
                    if (!sn.isEmpty()) meta.title = cleanTitle(sn);
                    else if (!nm.isEmpty()) meta.title = cleanTitle(nm);

                    JSONArray icons = man.optJSONArray("icons");
                    if (icons != null) {
                        String bestSrc = null;
                        int bestSz = -1;
                        for (int i = 0; i < icons.length(); i++) {
                            JSONObject ic = icons.optJSONObject(i);
                            if (ic == null) continue;
                            String src = ic.optString("src", "");
                            if (src.isEmpty() || src.endsWith(".svg")) continue;
                            int sz = 0;
                            Matcher ms = Pattern.compile("(\\d+)x(\\d+)").matcher(ic.optString("sizes", ""));
                            if (ms.find()) sz = Integer.parseInt(ms.group(1));
                            if (sz > bestSz) {
                                bestSz = sz;
                                bestSrc = new URL(manUrl, src).toString();
                            }
                        }
                        if (bestSrc != null) iconCandidates.add(bestSrc);
                    }
                }
            } catch (Exception ignored) {}
        }

        // 2. HTML meta site_name / application-name / apple-mobile-web-app-title
        if (meta.title.isEmpty()) {
            String t = extractMetaContent(html, "property=[\"']og:site_name[\"']|name=[\"']application-name[\"']|name=[\"']apple-mobile-web-app-title[\"']");
            if (!t.isEmpty()) meta.title = cleanTitle(t);
        }

        // 3. HTML <title>
        if (meta.title.isEmpty()) {
            Matcher mTitle = Pattern.compile("<title[^>]*>(.*?)</title>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html);
            if (mTitle.find()) {
                String t = cleanTitle(mTitle.group(1));
                if (!t.isEmpty()) meta.title = t;
            }
        }

        // 4. og:title fallback
        if (meta.title.isEmpty()) {
            String t = extractMetaContent(html, "property=[\"']og:title[\"']");
            if (!t.isEmpty()) meta.title = cleanTitle(t);
        }

        // 5. Last-resort clean brand name from host (without .com/.ua/etc.)
        if (meta.title.isEmpty()) {
            String h = host.replaceFirst("^(?:www|m|web)\\.", "");
            int dot = h.indexOf('.');
            if (dot > 0) h = h.substring(0, dot);
            meta.title = h.length() > 0 ? (Character.toUpperCase(h.charAt(0)) + h.substring(1)) : host;
        }

        // 6. HTML icon links + Google high-res favicon fallback
        Matcher mIcon = Pattern.compile("<link[^>]+rel=[\"'](?:apple-touch-icon|shortcut icon|icon)[\"'][^>]+href=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        if (mIcon.find()) {
            try {
                String href = mIcon.group(1);
                if (!href.endsWith(".svg")) iconCandidates.add(new URL(base, href).toString());
            } catch (Exception ignored) {}
        }
        iconCandidates.add("https://www.google.com/s2/favicons?sz=128&domain=" + host);

        for (String c : iconCandidates) {
            Bitmap b = fetchBitmap(c);
            if (b != null) {
                meta.icon = b;
                break;
            }
        }
        return meta;
    }

    private void installApkFile(File apkFile) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !getPackageManager().canRequestPackageInstalls()) {
            runOnUiThread(() -> {
                Toast.makeText(this, "Разрешите установку неизвестных приложений для TV Shortcut Studio", Toast.LENGTH_LONG).show();
                Intent perm = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName()));
                perm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(perm);
            });
            return;
        }
        Uri uri = Uri.parse("content://" + ApkFileProvider.AUTHORITY + "/" + apkFile.getName());
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
    }

    private class TvBridge {

        @JavascriptInterface
        public String getAllApps() {
            try {
                PackageManager pm = getPackageManager();
                Set<String> leanbackPkgs = new HashSet<>();
                Intent lbIntent = new Intent(Intent.ACTION_MAIN);
                lbIntent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
                for (ResolveInfo ri : pm.queryIntentActivities(lbIntent, 0)) {
                    leanbackPkgs.add(ri.activityInfo.packageName);
                }
                // Also mark any app that already has our generated com.tvsc.* shortcut as in-launcher
                for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
                    if (!ai.packageName.startsWith("com.tvsc.")) continue;
                    try (ZipFile zf = new ZipFile(ai.sourceDir)) {
                        ZipEntry ze = zf.getEntry("assets/shortcut.json");
                        if (ze != null) {
                            try (InputStream is = zf.getInputStream(ze)) {
                                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                                byte[] buf = new byte[1024];
                                int n;
                                while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
                                JSONObject cfg = new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
                                if ("package".equals(cfg.optString("type"))) {
                                    String t = cfg.optString("target", "");
                                    if (!t.isEmpty()) leanbackPkgs.add(t);
                                }
                            }
                        }
                    } catch (Exception ignored) {}
                }

                Intent mainIntent = new Intent(Intent.ACTION_MAIN);
                mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> all = pm.queryIntentActivities(mainIntent, 0);

                Set<String> seen = new HashSet<>();
                List<JSONObject> items = new ArrayList<>();
                for (ResolveInfo ri : all) {
                    String pkg = ri.activityInfo.packageName;
                    if (pkg.equals(getPackageName()) || pkg.startsWith("com.tvsc.") || seen.contains(pkg)) continue;
                    seen.add(pkg);

                    String label = ri.loadLabel(pm).toString().trim();
                    boolean hasLb = leanbackPkgs.contains(pkg);
                    String iconB64 = "";
                    try {
                        Bitmap b = drawableToBitmap(ri.loadIcon(pm), 96);
                        iconB64 = "data:image/png;base64," + Base64.encodeToString(bitmapToPng(b), Base64.NO_WRAP);
                    } catch (Exception ignored) {}

                    JSONObject o = new JSONObject();
                    o.put("pkg", pkg);
                    o.put("label", label);
                    o.put("hasLeanback", hasLb);
                    o.put("icon", iconB64);
                    items.add(o);
                }

                Collections.sort(items, (a, b) -> {
                    boolean al = a.optBoolean("hasLeanback");
                    boolean bl = b.optBoolean("hasLeanback");
                    if (al != bl) return al ? 1 : -1;
                    return a.optString("label").compareToIgnoreCase(b.optString("label"));
                });

                JSONArray arr = new JSONArray();
                for (JSONObject o : items) arr.put(o);
                return arr.toString();
            } catch (Exception e) {
                return "[]";
            }
        }

        @JavascriptInterface
        public String getMyShortcuts() {
            try {
                PackageManager pm = getPackageManager();
                List<ApplicationInfo> installed = pm.getInstalledApplications(0);
                List<JSONObject> items = new ArrayList<>();
                for (ApplicationInfo ai : installed) {
                    if (!ai.packageName.startsWith("com.tvsc.")) continue;
                    String label = pm.getApplicationLabel(ai).toString().trim();
                    String type = "url";
                    String target = "";
                    String navMode = "focus";
                    JSONObject permsObj = null;
                    try (ZipFile zf = new ZipFile(ai.sourceDir)) {
                        ZipEntry ze = zf.getEntry("assets/shortcut.json");
                        if (ze != null) {
                            try (InputStream is = zf.getInputStream(ze)) {
                                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                                byte[] buf = new byte[1024];
                                int n;
                                while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
                                JSONObject cfg = new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
                                type = cfg.optString("type", "url");
                                target = cfg.optString("target", "");
                                navMode = cfg.optString("navMode", "focus");
                                permsObj = cfg.optJSONObject("perms");
                            }
                        }
                    } catch (Exception ignored) {}

                    String iconB64 = "";
                    try {
                        Bitmap b = drawableToBitmap(pm.getApplicationIcon(ai), 96);
                        iconB64 = "data:image/png;base64," + Base64.encodeToString(bitmapToPng(b), Base64.NO_WRAP);
                    } catch (Exception ignored) {}

                    JSONObject o = new JSONObject();
                    o.put("pkg", ai.packageName);
                    o.put("label", label);
                    o.put("type", type);
                    o.put("target", target);
                    o.put("navMode", navMode);
                    if (permsObj != null) o.put("perms", permsObj);
                    o.put("icon", iconB64);
                    items.add(o);
                }
                Collections.sort(items, (a, b) -> a.optString("label").compareToIgnoreCase(b.optString("label")));
                JSONArray arr = new JSONArray();
                for (JSONObject o : items) arr.put(o);
                return arr.toString();
            } catch (Exception e) {
                return "[]";
            }
        }

        @JavascriptInterface
        public void openApp(String pkg) {
            try {
                PackageManager pm = getPackageManager();
                Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
                if (i == null) i = pm.getLaunchIntentForPackage(pkg);
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                }
            } catch (Exception ignored) {}
        }

        @JavascriptInterface
        public void uninstallApp(String pkg) {
            try {
                Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception ignored) {}
        }

        @JavascriptInterface
        public void openPreview(String url) {
            runOnUiThread(() -> {
                String u = url.trim();
                if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://" + u;
                previewOpen = true;
                previewWebView.setVisibility(View.VISIBLE);
                previewWebView.loadUrl(u);
                previewWebView.requestFocus();
            });
        }

        @JavascriptInterface
        public void closePreview() {
            runOnUiThread(() -> closePreviewInternal());
        }

        @JavascriptInterface
        public String buildAndInstallPackage(String targetPkg, String customLabel, String customIconUrl, String existingShortcutPkg) {
            try {
                PackageManager pm = getPackageManager();
                ApplicationInfo ai = pm.getApplicationInfo(targetPkg, 0);
                String label = (customLabel != null && !customLabel.trim().isEmpty())
                        ? customLabel.trim() : pm.getApplicationLabel(ai).toString().trim();

                Bitmap fg = fetchBitmap(customIconUrl);
                if (fg == null) {
                    try { fg = drawableToBitmap(pm.getApplicationIcon(ai), 256); } catch (Exception ignored) {}
                }

                String newPkg = (existingShortcutPkg != null && existingShortcutPkg.startsWith("com.tvsc."))
                        ? existingShortcutPkg : ("com.tvsc.p" + shortHash("pkg:" + targetPkg));
                JSONObject cfg = new JSONObject();
                cfg.put("type", "package");
                cfg.put("target", targetPkg);

                File outDir = new File(getCacheDir(), "apks");
                outDir.mkdirs();
                File outApk = new File(outDir, newPkg + ".apk");

                ApkBuilder.buildAndSignApk(
                        getAssets().open("shortcut_template.apk"),
                        getAssets().open("signing.pk8"),
                        getAssets().open("signing.der"),
                        newPkg, label, nextVersionCode(newPkg), cfg.toString(),
                        bitmapToPng(makeIcon512(fg, label)),
                        bitmapToPng(makeBanner640(fg, label)),
                        outApk
                );
                installApkFile(outApk);
                return "{\"ok\":true,\"label\":\"" + label.replace("\"", "'") + "\"}";
            } catch (Exception e) {
                return "{\"ok\":false,\"error\":\"" + String.valueOf(e.getMessage()).replace("\"", "'") + "\"}";
            }
        }

        @JavascriptInterface
        public String buildAndInstallUrl(String rawUrl, String customLabel, String customIconUrl, String existingShortcutPkg, String navMode, String permsJson) {
            try {
                SiteMeta meta = resolveSiteMeta(rawUrl);
                String label = (customLabel != null && !customLabel.trim().isEmpty())
                        ? customLabel.trim() : meta.title;
                Bitmap fg = fetchBitmap(customIconUrl);
                if (fg == null) fg = meta.icon;

                String newPkg = (existingShortcutPkg != null && existingShortcutPkg.startsWith("com.tvsc."))
                        ? existingShortcutPkg : ("com.tvsc.u" + shortHash("url:" + meta.url));
                JSONObject cfg = new JSONObject();
                cfg.put("type", "url");
                cfg.put("target", meta.url);
                String safeNav = ("cursor".equals(navMode) || "site".equals(navMode)) ? navMode : "focus";
                cfg.put("navMode", safeNav);
                try {
                    if (permsJson != null && !permsJson.trim().isEmpty()) {
                        cfg.put("perms", new JSONObject(permsJson));
                    }
                } catch (Exception ignored) {}

                File outDir = new File(getCacheDir(), "apks");
                outDir.mkdirs();
                File outApk = new File(outDir, newPkg + ".apk");

                ApkBuilder.buildAndSignApk(
                        getAssets().open("shortcut_template.apk"),
                        getAssets().open("signing.pk8"),
                        getAssets().open("signing.der"),
                        newPkg, label, nextVersionCode(newPkg), cfg.toString(),
                        bitmapToPng(makeIcon512(fg, label)),
                        bitmapToPng(makeBanner640(fg, label)),
                        outApk
                );
                installApkFile(outApk);
                return "{\"ok\":true,\"label\":\"" + label.replace("\"", "'") + "\"}";
            } catch (Exception e) {
                return "{\"ok\":false,\"error\":\"" + String.valueOf(e.getMessage()).replace("\"", "'") + "\"}";
            }
        }
    }
}
