package com.smartanswer.ai;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** Главный экран: настройки и запуск плавающего окна. */
public class MainActivity extends Activity implements JsBridge.Host {

    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#0b1120"));
        setContentView(webView);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        webView.setWebViewClient(new WebViewClient());
        webView.addJavascriptInterface(new JsBridge(this, webView, this), "AndroidBridge");
        webView.loadUrl("file:///android_asset/www/home.html");

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.evaluateJavascript("window.refresh && window.refresh()", null);
        }
    }

    @Override
    protected void onDestroy() {
        if (webView != null) webView.destroy();
        super.onDestroy();
    }

    // ---------- JsBridge.Host ----------

    @Override
    public boolean isOverlay() {
        return false;
    }

    @Override
    public boolean canDrawOverlays() {
        return Settings.canDrawOverlays(this);
    }

    @Override
    public void openBubble() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        startForegroundService(new Intent(this, BubbleService.class));
        moveTaskToBack(true);
    }

    @Override
    public void minimize() {
        moveTaskToBack(true);
    }

    @Override
    public void closeBubble() {
        stopService(new Intent(this, BubbleService.class));
        webView.evaluateJavascript("window.refresh && window.refresh()", null);
    }
}
