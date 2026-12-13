package com.tvsc.core;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Build;
import android.os.Bundle;
import android.os.Message;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class ShortcutActivity extends Activity {
    // Firefox desktop UA avoids Google's "browser or app may not be secure" WebView block
    private static final String DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64; rv:133.0) Gecko/20100101 Firefox/133.0";

    private FrameLayout root;
    private WebView webView;
    private WebView popupWebView;
    private boolean cursorMode = false;
    private boolean siteMode = false;
    private boolean allowPopups = true;
    private boolean allowMic = true;
    private boolean allowCam = true;
    private boolean allowGeo = true;
    private float curX = 640f, curY = 360f;
    private CursorOverlay cursorOverlay;

    private class CursorOverlay extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();

        CursorOverlay() {
            super(ShortcutActivity.this);
            fill.setColor(Color.WHITE);
            fill.setStyle(Paint.Style.FILL);
            stroke.setColor(Color.parseColor("#0ea5e9"));
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(3.5f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            arrow.reset();
            arrow.moveTo(curX, curY);
            arrow.lineTo(curX, curY + 30);
            arrow.lineTo(curX + 9, curY + 23);
            arrow.lineTo(curX + 16, curY + 34);
            arrow.lineTo(curX + 21, curY + 31);
            arrow.lineTo(curX + 14, curY + 20);
            arrow.lineTo(curX + 24, curY + 19);
            arrow.close();
            canvas.drawPath(arrow, fill);
            canvas.drawPath(arrow, stroke);
        }
    }

    private void configureWebView(WebView wv) {
        wv.setBackgroundColor(Color.BLACK);
        WebSettings ws = wv.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setGeolocationEnabled(allowGeo);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        ws.setBuiltInZoomControls(false);
        ws.setSupportZoom(false);
        ws.setJavaScriptCanOpenWindowsAutomatically(allowPopups);
        ws.setSupportMultipleWindows(allowPopups);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        ws.setUserAgentString(DESKTOP_UA);

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(wv, true);
    }

    private void closePopup() {
        if (popupWebView != null) {
            root.removeView(popupWebView);
            popupWebView.destroy();
            popupWebView = null;
        }
    }

    private WebView activeWebView() {
        return popupWebView != null ? popupWebView : webView;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String type = "url";
        String target = "https://example.com";
        String navMode = "focus";
        try (InputStream is = getAssets().open("shortcut.json")) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            JSONObject obj = new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
            type = obj.optString("type", "url");
            target = obj.optString("target", target);
            navMode = obj.optString("navMode", "focus");
            JSONObject perms = obj.optJSONObject("perms");
            if (perms != null) {
                allowPopups = perms.optBoolean("popups", true);
                allowMic = perms.optBoolean("mic", true);
                allowCam = perms.optBoolean("cam", true);
                allowGeo = perms.optBoolean("geo", true);
            }
        } catch (Exception e) {
            Toast.makeText(this, "Ошибка конфига: " + e.getMessage(), Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        if ("package".equals(type)) {
            PackageManager pm = getPackageManager();
            Intent intent = pm.getLeanbackLaunchIntentForPackage(target);
            if (intent == null) intent = pm.getLaunchIntentForPackage(target);
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } else {
                Toast.makeText(this, "Приложение не найдено: " + target, Toast.LENGTH_LONG).show();
            }
            finish();
            return;
        }

        cursorMode = "cursor".equals(navMode);
        siteMode = "site".equals(navMode);

        // Request Android runtime permissions for enabled site features
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            List<String> req = new ArrayList<>();
            if (allowMic && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                req.add(Manifest.permission.RECORD_AUDIO);
            }
            if (allowCam && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                req.add(Manifest.permission.CAMERA);
            }
            if (allowGeo && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                req.add(Manifest.permission.ACCESS_FINE_LOCATION);
            }
            if (!req.isEmpty()) {
                requestPermissions(req.toArray(new String[0]), 101);
            }
        }

        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        root = new FrameLayout(this);
        webView = new WebView(this);
        configureWebView(webView);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (siteMode) {
                    view.evaluateJavascript(
                            "(function(){var s=document.createElement('style');s.textContent='*:focus{outline:none!important;box-shadow:none!important;}';document.head&&document.head.appendChild(s);})();",
                            null);
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> {
                    List<String> grant = new ArrayList<>();
                    for (String r : request.getResources()) {
                        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r) && allowMic) grant.add(r);
                        else if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r) && allowCam) grant.add(r);
                        else if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(r)) grant.add(r);
                    }
                    if (!grant.isEmpty()) request.grant(grant.toArray(new String[0]));
                    else request.deny();
                });
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                callback.invoke(origin, allowGeo, false);
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                if (!allowPopups) return false;
                closePopup();
                popupWebView = new WebView(ShortcutActivity.this);
                configureWebView(popupWebView);
                popupWebView.setWebViewClient(new WebViewClient());
                popupWebView.setWebChromeClient(new WebChromeClient() {
                    @Override
                    public void onCloseWindow(WebView window) {
                        runOnUiThread(() -> closePopup());
                    }
                });
                int idx = cursorOverlay != null ? root.indexOfChild(cursorOverlay) : root.getChildCount();
                root.addView(popupWebView, idx, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                popupWebView.requestFocus();
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(popupWebView);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public void onCloseWindow(WebView window) {
                runOnUiThread(() -> closePopup());
            }
        });

        root.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (cursorMode) {
            cursorOverlay = new CursorOverlay();
            root.addView(cursorOverlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        setContentView(root);
        webView.loadUrl(target);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        WebView targetWv = activeWebView();
        if (siteMode && targetWv != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            String jsKey = null;
            int jsCode = 0;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) { jsKey = "ArrowLeft"; jsCode = 37; }
            else if (code == KeyEvent.KEYCODE_DPAD_UP) { jsKey = "ArrowUp"; jsCode = 38; }
            else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) { jsKey = "ArrowRight"; jsCode = 39; }
            else if (code == KeyEvent.KEYCODE_DPAD_DOWN) { jsKey = "ArrowDown"; jsCode = 40; }
            else if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) { jsKey = "Enter"; jsCode = 13; }
            if (jsKey != null) {
                targetWv.evaluateJavascript(
                        "(function(){var e=new KeyboardEvent('keydown',{key:'" + jsKey + "',code:'" + jsKey + "',keyCode:" + jsCode + ",which:" + jsCode + ",bubbles:true,cancelable:true});(document.activeElement||document).dispatchEvent(e);})();",
                        null);
                return true;
            }
        }
        if (cursorMode && targetWv != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            float step = 36f;
            int w = Math.max(1, targetWv.getWidth());
            int h = Math.max(1, targetWv.getHeight());
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                curX = Math.max(0, curX - step);
                cursorOverlay.invalidate();
                return true;
            } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                curX = Math.min(w - 10, curX + step);
                cursorOverlay.invalidate();
                return true;
            } else if (code == KeyEvent.KEYCODE_DPAD_UP) {
                if (curY <= 60) targetWv.scrollBy(0, -140);
                curY = Math.max(0, curY - step);
                cursorOverlay.invalidate();
                return true;
            } else if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (curY >= h - 80) targetWv.scrollBy(0, 140);
                curY = Math.min(h - 10, curY + step);
                cursorOverlay.invalidate();
                return true;
            } else if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                long t = SystemClock.uptimeMillis();
                MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, curX, curY, 0);
                MotionEvent up = MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, curX, curY, 0);
                targetWv.dispatchTouchEvent(down);
                targetWv.dispatchTouchEvent(up);
                down.recycle();
                up.recycle();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private long lastBackMs = 0;

    @Override
    public void onBackPressed() {
        if (popupWebView != null) {
            if (popupWebView.canGoBack()) {
                popupWebView.goBack();
            } else {
                closePopup();
            }
            return;
        }
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }
        // At root page (or SPA modal): notify page with Escape and require double-BACK within 2s to exit
        if (webView != null) {
            webView.evaluateJavascript(
                    "(function(){var e=new KeyboardEvent('keydown',{key:'Escape',code:'Escape',keyCode:27,which:27,bubbles:true,cancelable:true});(document.activeElement||document).dispatchEvent(e);})();",
                    null);
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastBackMs < 2000) {
            super.onBackPressed();
        } else {
            lastBackMs = now;
            Toast.makeText(this, "Нажмите «Назад» ещё раз для выхода", Toast.LENGTH_SHORT).show();
        }
    }
}
