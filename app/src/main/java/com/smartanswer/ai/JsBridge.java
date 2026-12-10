package com.smartanswer.ai;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONObject;

/** Объект window.AndroidBridge, доступный страницам приложения. */
final class JsBridge {

    /** Что умеет экран, в котором открыт WebView. */
    interface Host {
        boolean isOverlay();
        boolean canDrawOverlays();
        void openBubble();
        void minimize();
        void closeBubble();
    }

    private final Context ctx;
    private final WebView web;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());

    JsBridge(Context ctx, WebView web, Host host) {
        this.ctx = ctx.getApplicationContext();
        this.web = web;
        this.host = host;
    }

    @JavascriptInterface
    public void chat(final String messagesJson, final String callbackId) {
        new Thread(() -> {
            final String json = AiClient.chat(ctx, messagesJson);
            main.post(() -> web.evaluateJavascript(
                    "window.__androidResult(" + JSONObject.quote(callbackId) + ","
                            + JSONObject.quote(json) + ")", null));
        }).start();
    }

    @JavascriptInterface
    public void copy(String text) {
        ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("SmartAnswer AI", text));
    }

    @JavascriptInterface
    public String paste() {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return "";
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return "";
            CharSequence t = clip.getItemAt(0).coerceToText(ctx);
            return t == null ? "" : t.toString();
        } catch (Exception e) {
            return "";
        }
    }

    @JavascriptInterface
    public boolean isOverlay() {
        return host.isOverlay();
    }

    @JavascriptInterface
    public boolean bubbleRunning() {
        return BubbleService.running;
    }

    @JavascriptInterface
    public boolean canDrawOverlays() {
        return host.canDrawOverlays();
    }

    @JavascriptInterface
    public void openBubble() {
        main.post(host::openBubble);
    }

    @JavascriptInterface
    public void minimize() {
        main.post(host::minimize);
    }

    @JavascriptInterface
    public void closeBubble() {
        main.post(host::closeBubble);
    }
}
