package com.smartanswer.ai;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

/** Плавающая кнопка «AI» поверх всех приложений и окно чата. */
public class BubbleService extends Service implements JsBridge.Host {

    static final String ACTION_STOP = "com.smartanswer.ai.STOP";
    private static final String CHANNEL = "bubble";
    private static final int NOTIFICATION_ID = 1;

    static boolean running = false;

    private WindowManager wm;
    private TextView bubble;
    private WindowManager.LayoutParams bubbleLp;
    private WebView panel;
    private WindowManager.LayoutParams panelLp;
    private boolean panelShown = false;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        startAsForeground();
        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return;
        }
        running = true;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        createBubble();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        if (wm != null) {
            if (panelShown && panel != null) safeRemove(panel);
            if (bubble != null) safeRemove(bubble);
        }
        if (panel != null) {
            panel.destroy();
            panel = null;
        }
        super.onDestroy();
    }

    // ---------- уведомление (обязательно для работы в фоне) ----------

    private void startAsForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Плавающее окно ИИ", NotificationManager.IMPORTANCE_LOW));

        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, BubbleService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE);

        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("SmartAnswer AI")
                .setContentText("Плавающее окно ИИ включено")
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder((Icon) null, "Закрыть", stop).build())
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, n);
        }
    }

    // ---------- кнопка ----------

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void createBubble() {
        bubble = new TextView(this);
        bubble.setText("AI");
        bubble.setTextColor(Color.WHITE);
        bubble.setTextSize(17);
        bubble.setTypeface(Typeface.DEFAULT_BOLD);
        bubble.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.parseColor("#438BFF"), Color.parseColor("#815CF4")});
        bg.setShape(GradientDrawable.OVAL);
        bg.setStroke(dp(2), Color.parseColor("#33FFFFFF"));
        bubble.setBackground(bg);
        bubble.setElevation(dp(6));

        int size = dp(56);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        bubbleLp = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        bubbleLp.gravity = Gravity.TOP | Gravity.START;
        bubbleLp.x = dm.widthPixels - size - dp(8);
        bubbleLp.y = dm.heightPixels / 3;

        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        bubble.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float downX, downY;
            private boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = bubbleLp.x;
                        startY = bubbleLp.y;
                        downX = e.getRawX();
                        downY = e.getRawY();
                        dragging = false;
                        bubble.setAlpha(0.85f);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                        if (!dragging && (Math.abs(dx) > slop || Math.abs(dy) > slop)) dragging = true;
                        if (dragging) {
                            bubbleLp.x = startX + Math.round(dx);
                            bubbleLp.y = startY + Math.round(dy);
                            wm.updateViewLayout(bubble, bubbleLp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        bubble.setAlpha(1f);
                        if (dragging) snapToEdge();
                        else togglePanel();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        bubble.setAlpha(1f);
                        return true;
                }
                return false;
            }
        });

        wm.addView(bubble, bubbleLp);
    }

    private void snapToEdge() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int size = bubbleLp.width;
        bubbleLp.x = (bubbleLp.x + size / 2 < dm.widthPixels / 2) ? dp(8) : dm.widthPixels - size - dp(8);
        bubbleLp.y = Math.max(dp(24), Math.min(bubbleLp.y, dm.heightPixels - size - dp(48)));
        wm.updateViewLayout(bubble, bubbleLp);
    }

    // ---------- окно чата ----------

    private void ensurePanel() {
        if (panel != null) return;
        panel = new WebView(this);
        panel.setBackgroundColor(Color.TRANSPARENT);
        WebSettings s = panel.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        panel.setWebViewClient(new WebViewClient());
        // Системное меню выделения текста в плавающих окнах работает нестабильно,
        // поэтому копирование и вставка сделаны кнопками внутри чата.
        panel.setOnLongClickListener(v -> true);
        panel.setLongClickable(false);
        panel.setHapticFeedbackEnabled(false);
        panel.addJavascriptInterface(new JsBridge(this, panel, this), "AndroidBridge");
        panel.loadUrl("file:///android_asset/www/chat.html");

        panelLp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        panelLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        panelLp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
    }

    private void togglePanel() {
        if (panelShown) hidePanel();
        else showPanel();
    }

    private void showPanel() {
        ensurePanel();
        DisplayMetrics dm = getResources().getDisplayMetrics();
        panelLp.width = Math.min(dm.widthPixels - dp(16), dp(480));
        panelLp.height = Math.round(dm.heightPixels * 0.55f);
        panelLp.y = dp(40);
        wm.addView(panel, panelLp);
        panelShown = true;
        // Кнопка остаётся поверх окна чата.
        safeRemove(bubble);
        wm.addView(bubble, bubbleLp);
        panel.evaluateJavascript("window.onPanelShown && window.onPanelShown()", null);
    }

    private void hidePanel() {
        if (!panelShown) return;
        safeRemove(panel);
        panelShown = false;
    }

    private void safeRemove(View v) {
        try {
            wm.removeView(v);
        } catch (Exception ignored) { }
    }

    // ---------- JsBridge.Host ----------

    @Override
    public boolean isOverlay() {
        return true;
    }

    @Override
    public boolean canDrawOverlays() {
        return true;
    }

    @Override
    public void openBubble() { }

    @Override
    public void minimize() {
        hidePanel();
    }

    @Override
    public void closeBubble() {
        stopSelf();
    }
}
