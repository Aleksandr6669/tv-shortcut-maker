package com.tvsc.core;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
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

public class ShortcutActivity extends Activity {
    private WebView webView;
    private boolean cursorMode = false;
    private boolean siteMode = false;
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

        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        FrameLayout root = new FrameLayout(this);
        webView = new WebView(this);
        webView.setBackgroundColor(Color.BLACK);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        ws.setBuiltInZoomControls(false);
        ws.setSupportZoom(false);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        ws.setUserAgentString(
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36");

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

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
        webView.setWebChromeClient(new WebChromeClient());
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
        if (siteMode && webView != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            String jsKey = null;
            int jsCode = 0;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) { jsKey = "ArrowLeft"; jsCode = 37; }
            else if (code == KeyEvent.KEYCODE_DPAD_UP) { jsKey = "ArrowUp"; jsCode = 38; }
            else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) { jsKey = "ArrowRight"; jsCode = 39; }
            else if (code == KeyEvent.KEYCODE_DPAD_DOWN) { jsKey = "ArrowDown"; jsCode = 40; }
            else if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) { jsKey = "Enter"; jsCode = 13; }
            if (jsKey != null) {
                webView.evaluateJavascript(
                        "(function(){var e=new KeyboardEvent('keydown',{key:'" + jsKey + "',code:'" + jsKey + "',keyCode:" + jsCode + ",which:" + jsCode + ",bubbles:true,cancelable:true});(document.activeElement||document).dispatchEvent(e);})();",
                        null);
                return true;
            }
        }
        if (cursorMode && webView != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            float step = 36f;
            int w = Math.max(1, webView.getWidth());
            int h = Math.max(1, webView.getHeight());
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                curX = Math.max(0, curX - step);
                cursorOverlay.invalidate();
                return true;
            } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                curX = Math.min(w - 10, curX + step);
                cursorOverlay.invalidate();
                return true;
            } else if (code == KeyEvent.KEYCODE_DPAD_UP) {
                if (curY <= 60) webView.scrollBy(0, -140);
                curY = Math.max(0, curY - step);
                cursorOverlay.invalidate();
                return true;
            } else if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (curY >= h - 80) webView.scrollBy(0, 140);
                curY = Math.min(h - 10, curY + step);
                cursorOverlay.invalidate();
                return true;
            } else if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                long t = SystemClock.uptimeMillis();
                MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, curX, curY, 0);
                MotionEvent up = MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, curX, curY, 0);
                webView.dispatchTouchEvent(down);
                webView.dispatchTouchEvent(up);
                down.recycle();
                up.recycle();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (webView != null && keyCode == KeyEvent.KEYCODE_BACK && webView.canGoBack()) {
            webView.goBack();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
