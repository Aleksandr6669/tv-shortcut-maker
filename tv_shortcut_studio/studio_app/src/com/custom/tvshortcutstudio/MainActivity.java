package com.custom.tvshortcutstudio;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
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
        rootLayout.setBackgroundColor(Color.parseColor("#0c1018"));

        uiWebView = new WebView(this);
        uiWebView.setBackgroundColor(Color.parseColor("#0c1018"));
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
        pLp.topMargin = 110;
        rootLayout.addView(previewWebView, pLp);

        setContentView(rootLayout);
        uiWebView.loadUrl("file:///android_asset/index.html");
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && previewOpen) {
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
            String txt = (label != null && label.trim().length() > 0) ? label.trim().substring(0, Math.min(2, label.trim().length())).toUpperCase() : "TV";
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

        private String normName(String s) {
            if (s == null) return "";
            return s.toLowerCase().replaceAll("[^a-zа-яё0-9]+", "");
        }

        @JavascriptInterface
        public String getInstalledApps() {
            try {
                PackageManager pm = getPackageManager();
                Set<String> leanbackPkgs = new HashSet<>();
                List<String> leanbackNames = new ArrayList<>();
                Intent lbIntent = new Intent(Intent.ACTION_MAIN);
                lbIntent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
                for (ResolveInfo ri : pm.queryIntentActivities(lbIntent, 0)) {
                    leanbackPkgs.add(ri.activityInfo.packageName);
                    String nl = normName(ri.loadLabel(pm).toString());
                    if (nl.length() >= 3) leanbackNames.add(nl);
                }

                Intent mainIntent = new Intent(Intent.ACTION_MAIN);
                mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> all = pm.queryIntentActivities(mainIntent, 0);

                Set<String> seenPkgs = new HashSet<>();
                Set<String> seenNames = new HashSet<>();
                List<JSONObject> items = new ArrayList<>();
                for (ResolveInfo ri : all) {
                    String pkg = ri.activityInfo.packageName;
                    if (pkg.equals(getPackageName()) || pkg.startsWith("com.tvsc.") || seenPkgs.contains(pkg)) continue;
                    // Skip apps already present in the Android TV Leanback launcher
                    if (leanbackPkgs.contains(pkg)) continue;
                    seenPkgs.add(pkg);

                    String label = ri.loadLabel(pm).toString().trim();
                    String nl = normName(label);
                    // Skip if a launcher app already has the same or very similar name (e.g. "Glovo" vs "Glovo TV")
                    boolean dupInLauncher = false;
                    if (nl.length() >= 3) {
                        for (String ln : leanbackNames) {
                            if (ln.equals(nl) || ln.startsWith(nl) || nl.startsWith(ln)) {
                                dupInLauncher = true;
                                break;
                            }
                        }
                    }
                    if (dupInLauncher || seenNames.contains(nl)) continue;
                    if (!nl.isEmpty()) seenNames.add(nl);

                    String iconB64 = "";
                    try {
                        Bitmap b = drawableToBitmap(ri.loadIcon(pm), 96);
                        iconB64 = "data:image/png;base64," + Base64.encodeToString(bitmapToPng(b), Base64.NO_WRAP);
                    } catch (Exception ignored) {}

                    JSONObject o = new JSONObject();
                    o.put("pkg", pkg);
                    o.put("label", label);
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
        public String fetchSiteMeta(String rawUrl) {
            JSONObject res = new JSONObject();
            try {
                String urlStr = rawUrl.trim();
                if (!urlStr.startsWith("http://") && !urlStr.startsWith("https://")) {
                    urlStr = "https://" + urlStr;
                }
                URL u = new URL(urlStr);
                String host = u.getHost();
                String title = host.replaceFirst("^www\\.", "");
                String iconB64 = "";

                HttpURLConnection conn = (HttpURLConnection) u.openConnection();
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) Chrome/126.0.0.0 Safari/537.36");
                conn.setConnectTimeout(7000);
                conn.setReadTimeout(7000);
                conn.setInstanceFollowRedirects(true);
                String html = "";
                try (InputStream is = conn.getInputStream()) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n, total = 0;
                    while ((n = is.read(buf)) > 0 && total < 65536) {
                        bos.write(buf, 0, n);
                        total += n;
                    }
                    html = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                } catch (Exception ignored) {}

                Matcher mTitle = Pattern.compile("<title[^>]*>(.*?)</title>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html);
                if (mTitle.find()) {
                    String t = mTitle.group(1).replaceAll("\\s+", " ").trim();
                    if (!t.isEmpty()) {
                        if (t.length() > 28) t = t.substring(0, 28).trim();
                        title = t;
                    }
                }

                // Try apple-touch-icon or icon link, fallback to Google favicon service
                String iconHref = null;
                Matcher mIcon = Pattern.compile("<link[^>]+rel=[\"'](?:apple-touch-icon|shortcut icon|icon)[\"'][^>]+href=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
                if (mIcon.find()) {
                    iconHref = new URL(u, mIcon.group(1)).toString();
                }
                String[] candidates = iconHref != null
                        ? new String[]{ iconHref, "https://www.google.com/s2/favicons?sz=128&domain=" + host }
                        : new String[]{ "https://www.google.com/s2/favicons?sz=128&domain=" + host };

                for (String cand : candidates) {
                    try {
                        HttpURLConnection ic = (HttpURLConnection) new URL(cand).openConnection();
                        ic.setConnectTimeout(5000);
                        ic.setReadTimeout(5000);
                        try (InputStream is = ic.getInputStream()) {
                            Bitmap bmp = BitmapFactory.decodeStream(is);
                            if (bmp != null && bmp.getWidth() >= 16) {
                                iconB64 = "data:image/png;base64," + Base64.encodeToString(bitmapToPng(bmp), Base64.NO_WRAP);
                                break;
                            }
                        }
                    } catch (Exception ignored) {}
                }

                res.put("ok", true);
                res.put("url", urlStr);
                res.put("title", title);
                res.put("icon", iconB64);
            } catch (Exception e) {
                try {
                    res.put("ok", false);
                    res.put("error", e.getMessage());
                } catch (Exception ignored) {}
            }
            return res.toString();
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
        public String buildAndInstallPackage(String targetPkg, String label) {
            try {
                PackageManager pm = getPackageManager();
                Bitmap fg = null;
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(targetPkg, 0);
                    fg = drawableToBitmap(pm.getApplicationIcon(ai), 256);
                } catch (Exception ignored) {}

                String newPkg = "com.tvsc.p" + shortHash("pkg:" + targetPkg);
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
                        newPkg,
                        label.trim().isEmpty() ? targetPkg : label.trim(),
                        cfg.toString(),
                        bitmapToPng(makeIcon512(fg, label)),
                        bitmapToPng(makeBanner640(fg, label)),
                        outApk
                );
                installApkFile(outApk);
                return "{\"ok\":true}";
            } catch (Exception e) {
                return "{\"ok\":false,\"error\":\"" + String.valueOf(e.getMessage()).replace("\"", "'") + "\"}";
            }
        }

        @JavascriptInterface
        public String buildAndInstallUrl(String rawUrl, String label, String iconDataUrl) {
            try {
                String urlStr = rawUrl.trim();
                if (!urlStr.startsWith("http://") && !urlStr.startsWith("https://")) urlStr = "https://" + urlStr;
                Bitmap fg = null;
                if (iconDataUrl != null && iconDataUrl.contains(",")) {
                    byte[] bytes = Base64.decode(iconDataUrl.substring(iconDataUrl.indexOf(',') + 1), Base64.DEFAULT);
                    fg = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                }

                String newPkg = "com.tvsc.u" + shortHash("url:" + urlStr);
                JSONObject cfg = new JSONObject();
                cfg.put("type", "url");
                cfg.put("target", urlStr);

                File outDir = new File(getCacheDir(), "apks");
                outDir.mkdirs();
                File outApk = new File(outDir, newPkg + ".apk");

                ApkBuilder.buildAndSignApk(
                        getAssets().open("shortcut_template.apk"),
                        getAssets().open("signing.pk8"),
                        getAssets().open("signing.der"),
                        newPkg,
                        label.trim().isEmpty() ? urlStr : label.trim(),
                        cfg.toString(),
                        bitmapToPng(makeIcon512(fg, label)),
                        bitmapToPng(makeBanner640(fg, label)),
                        outApk
                );
                installApkFile(outApk);
                return "{\"ok\":true}";
            } catch (Exception e) {
                return "{\"ok\":false,\"error\":\"" + String.valueOf(e.getMessage()).replace("\"", "'") + "\"}";
            }
        }
    }
}
