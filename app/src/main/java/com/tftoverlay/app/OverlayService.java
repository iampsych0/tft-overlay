package com.tftoverlay.app;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.animation.ValueAnimator;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.IBinder;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

public class OverlayService extends Service {

    public static final String ACTION_STOP = "com.tftoverlay.app.STOP";
    private static final String CHANNEL_ID = "overlay";
    public static final int DEFAULT_BUBBLE_DP = 72;
    // Same gap from the screen edge as TFT's item column (38px at 2.25x = ~17dp).
    private static final int EDGE_GAP_DP = 17;
    public static final int MIN_BUBBLE_DP = 40;
    public static final int MAX_BUBBLE_DP = 120;
    private static final float[] ALPHAS = {1.0f, 0.85f, 0.7f, 0.55f};

    private static final int GOLD = Color.parseColor("#E8B64C");
    private static final int FRAME_GOLD = Color.parseColor("#9A7A3A");
    private static final int BAR_DP = 36;
    private static final int BUTTON_DP = 28;
    /** Narrowest panel: its toolbar (5 picture and 7 tool buttons) still fits. */
    private static final int MIN_PANEL_DP = 410;
    private static final int NAVY = Color.parseColor("#1B2A3A");
    private static final int DARK = Color.parseColor("#121A24");
    private static final int TEXT = Color.parseColor("#D0D6DE");

    private WindowManager wm;
    private SharedPreferences prefs;

    private ImageView bubble;
    private WindowManager.LayoutParams bubbleParams;

    private TextView closeTarget;
    private WindowManager.LayoutParams closeParams;
    private boolean closeShown = false;

    private LinearLayout panel;
    private WindowManager.LayoutParams panelParams;
    private WebView webView;
    private TextView siteTitle;
    private ScrollView siteList;
    private LinearLayout siteRows;
    private Sites.Site site;
    /** Page opened from a toolbar button (item chart, Smeech helper, artifact stats) in place of the chosen site. */
    private Sites.Site special;
    private ImageView itemsButton, champsButton, smeechButton, artifactsButton, augmentsButton;
    private boolean clearHistoryOnLoad = false;
    private boolean panelShown = false;
    private int alphaIndex = 0;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        prefs = Sites.prefs(this);
        alphaIndex = prefs.getInt("alpha", 0);
        prefs.registerOnSharedPreferenceChangeListener(prefListener);
        getSystemService(DisplayManager.class).registerDisplayListener(displayListener, null);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        goForeground();
        if (bubble == null) createBubble();
        return START_NOT_STICKY;
    }

    /**
     * Turning the phone from one landscape side to the other changes no configuration,
     * but moves the camera cutout to the other edge, and the game's column with it.
     */
    private final DisplayManager.DisplayListener displayListener =
            new DisplayManager.DisplayListener() {
                @Override
                public void onDisplayChanged(int displayId) {
                    // Also fires for refresh-rate changes; only a moved column matters.
                    if (bubble != null && !bubbleHeld) bubble.post(OverlayService.this::refitBubble);
                }

                @Override
                public void onDisplayAdded(int displayId) {}

                @Override
                public void onDisplayRemoved(int displayId) {}
            };

    @Override
    public void onDestroy() {
        getSystemService(DisplayManager.class).unregisterDisplayListener(displayListener);
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener);
        hidePanel();
        if (closeTarget != null) {
            wm.removeView(closeTarget);
            closeTarget = null;
        }
        if (bubble != null) {
            wm.removeView(bubble);
            bubble = null;
        }
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Screen rotated, or a foldable folded/unfolded: the game moves its item column,
        // so the bubble follows it; otherwise it just stays on screen. The new screen size
        // can arrive a moment after the configuration, hence the second pass.
        if (bubble != null) {
            refitBubble();
            bubble.postDelayed(this::refitBubble, 400);
        }
        if (panelShown) {
            clampPanel();
            wm.updateViewLayout(panel, panelParams);
        }
    }

    // ---------- notification ----------

    private void goForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL_ID, "오버레이 실행 중", NotificationManager.IMPORTANCE_LOW));

        Intent stop = new Intent(this, OverlayService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent openPi = PendingIntent.getActivity(this, 2,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);

        Notification n = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("롤체 오버레이 실행 중")
                .setContentText("버튼을 눌러 메타 덱을 확인하세요")
                .setContentIntent(openPi)
                .addAction(new Notification.Action.Builder(null, "종료", stopPi).build())
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }

    // ---------- bubble ----------

    private void createBubble() {
        bubble = new ImageView(this);
        bubble.setImageResource(R.drawable.bubble);
        // Sticker-shaped image with a transparent background: shown whole, not cropped.
        bubble.setScaleType(ImageView.ScaleType.FIT_CENTER);

        int size = dp(prefs.getInt("bubbleSize", DEFAULT_BUBBLE_DP));
        bubbleParams = overlayParams(size, size);
        // Default: left edge, a little above the middle. That spot had no game UI
        // in planning, combat, or with the damage panel open.
        DisplayMetrics dm = getResources().getDisplayMetrics();
        bubbleParams.x = prefs.getInt("bx4", dp(EDGE_GAP_DP));
        bubbleParams.y = prefs.getInt("by2", (int) (dm.heightPixels * 0.33f));
        // First start of a version with item-column alignment: a bubble already on the
        // left side moves into the column, in the slot nearest to where it was.
        if (!prefs.contains("inColumn")) {
            ItemColumn.Layout col = column();
            boolean left = bubbleParams.x + bubbleParams.width / 2 < screenBounds().width() / 2;
            boolean in = col != null && left && prefs.getBoolean("alignItems", true);
            prefs.edit().putBoolean("inColumn", in)
                    .putInt("slotRow", in ? rowFor(col) : DEFAULT_ROW).apply();
        }
        if (!fitColumn()) clampBubble();

        bubble.setOnTouchListener(new BubbleListener());
        if (Build.VERSION.SDK_INT >= 29) {
            // Touches that start on the bubble are ours, not the back gesture's.
            bubble.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                    v.setSystemGestureExclusionRects(
                            java.util.Collections.singletonList(new Rect(0, 0, r - l, b - t))));
        }
        createCloseTarget();
        wm.addView(bubble, bubbleParams);
    }

    private void clampBubble() {
        Rect s = screenBounds();
        bubbleParams.x = clamp(bubbleParams.x, 0, s.width() - bubbleParams.width);
        bubbleParams.y = clamp(bubbleParams.y, 0, s.height() - bubbleParams.height);
    }

    /** True while a finger is on the bubble: nothing else moves it then. */
    private boolean bubbleHeld;

    private void refitBubble() {
        if (bubble == null || bubbleHeld) return;
        int x = bubbleParams.x, y = bubbleParams.y, w = bubbleParams.width;
        if (!fitColumn()) clampBubble();
        if (x != bubbleParams.x || y != bubbleParams.y || w != bubbleParams.width) {
            wm.updateViewLayout(bubble, bubbleParams);
        }
    }

    // ---------- item column ----------

    /** Slot the bubble goes to by default: the third, under two items. */
    private static final int DEFAULT_ROW = 2;

    /** The game's item column on the current screen, or null (portrait). */
    private ItemColumn.Layout column() {
        Rect s = screenBounds();
        return ItemColumn.forScreen(s.width(), s.height(), cutoutInsets(),
                wm.getDefaultDisplay().getRotation());
    }

    /** The slot nearest to the bubble's current center. */
    private int rowFor(ItemColumn.Layout col) {
        int centerY = bubbleParams.y + bubbleParams.height / 2;
        return col.nearestRow(centerY - col.size / 2);
    }

    /** Puts the bubble in its saved item slot, sized like a slot. False if it is not in the column. */
    private boolean fitColumn() {
        if (!prefs.getBoolean("alignItems", true) || !prefs.getBoolean("inColumn", false)) {
            return false;
        }
        ItemColumn.Layout col = column();
        if (col == null) return false;
        bubbleParams.width = col.size;
        bubbleParams.height = col.size;
        bubbleParams.x = col.x;
        bubbleParams.y = col.rowY(prefs.getInt("slotRow", DEFAULT_ROW));
        clampBubble();
        return true;
    }

    /** Full screen size in pixels, system bars and camera cutout included. */
    private Rect screenBounds() {
        if (Build.VERSION.SDK_INT >= 30) {
            return new Rect(wm.getCurrentWindowMetrics().getBounds());
        }
        DisplayMetrics m = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(m);
        return new Rect(0, 0, m.widthPixels, m.heightPixels);
    }

    /**
     * The camera cutout's insets on the screen as it is turned now (empty if none), read
     * from the display itself: the overlay's own window insets can leave the cutout out
     * (on the Fold8 they missed the camera at the top). A cutout touching the top edge
     * counts as top, like the game sees it, even in a corner; otherwise the side it
     * touches.
     */
    private Rect cutoutInsets() {
        Rect r = new Rect();
        if (Build.VERSION.SDK_INT < 29) return r;
        android.view.DisplayCutout c = wm.getDefaultDisplay().getCutout();
        if (c == null) return r;
        r.set(c.getSafeInsetLeft(), c.getSafeInsetTop(), c.getSafeInsetRight(),
                c.getSafeInsetBottom());
        if (r.left + r.top + r.right + r.bottom > 0) return r;
        Rect s = screenBounds();
        for (Rect b : c.getBoundingRects()) {
            if (b.top <= 0) r.top = Math.max(r.top, b.bottom);
            else if (b.bottom >= s.height()) r.bottom = Math.max(r.bottom, s.height() - b.top);
            else if (b.left <= 0) r.left = Math.max(r.left, b.right);
            else if (b.right >= s.width()) r.right = Math.max(r.right, s.width() - b.left);
        }
        return r;
    }

    /**
     * Where the bubble goes when let go: on the left half it drops into the nearest item
     * slot (when alignment is on); otherwise it slides to the nearer side edge.
     */
    private void snapBubbleToEdge() {
        Rect s = screenBounds();
        boolean left = bubbleParams.x + bubbleParams.width / 2 < s.width() / 2;
        ItemColumn.Layout col = left && prefs.getBoolean("alignItems", true) ? column() : null;
        if (col != null) {
            int row = rowFor(col);
            prefs.edit().putBoolean("inColumn", true).putInt("slotRow", row).apply();
            resizeBubble(col.size);
            animateBubbleTo(col.x, clamp(col.rowY(row), 0, s.height() - col.size));
            return;
        }
        if (prefs.getBoolean("inColumn", false)) {
            // Out of the column: back to the size chosen in the app.
            prefs.edit().putBoolean("inColumn", false).apply();
            resizeBubble(dp(prefs.getInt("bubbleSize", DEFAULT_BUBBLE_DP)));
        }
        // Stay a little off the edge: the system back gesture starts at the screen edge.
        int gap = dp(EDGE_GAP_DP);
        int target = left ? gap : s.width() - bubbleParams.width - gap;
        int y = clamp(bubbleParams.y, 0, s.height() - bubbleParams.height);
        animateBubbleTo(target, y);
        prefs.edit().putInt("bx4", target).putInt("by2", y).apply();
    }

    private void resizeBubble(int size) {
        bubbleParams.width = size;
        bubbleParams.height = size;
        wm.updateViewLayout(bubble, bubbleParams);
    }

    private void animateBubbleTo(int x, int y) {
        int x0 = bubbleParams.x, y0 = bubbleParams.y;
        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(180);
        anim.addUpdateListener(a -> {
            if (bubble == null) return;
            float f = (float) a.getAnimatedValue();
            bubbleParams.x = Math.round(x0 + (x - x0) * f);
            bubbleParams.y = Math.round(y0 + (y - y0) * f);
            wm.updateViewLayout(bubble, bubbleParams);
        });
        anim.start();
    }

    /** Applies a size change made with the slider in the app, while the overlay runs. */
    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener = (p, key) -> {
        if (bubble == null) return;
        if ("alignItems".equals(key)) {
            // Turned on: a bubble on the left drops into the column; off: back to the edge.
            snapBubbleToEdge();
            return;
        }
        if (!"bubbleSize".equals(key)) return;
        // In the item column the slot decides the size.
        if (p.getBoolean("alignItems", true) && p.getBoolean("inColumn", false)) return;
        Rect m = screenBounds();
        boolean onRight = bubbleParams.x + bubbleParams.width / 2 >= m.width() / 2;
        int size = dp(p.getInt("bubbleSize", DEFAULT_BUBBLE_DP));
        bubbleParams.width = size;
        bubbleParams.height = size;
        bubbleParams.x = onRight ? m.width() - size - dp(EDGE_GAP_DP) : dp(EDGE_GAP_DP);
        clampBubble();
        wm.updateViewLayout(bubble, bubbleParams);
    };

    // ---------- drag-to-close target ----------

    /** Created once, below the bubble, and only made visible while the bubble is dragged. */
    private void createCloseTarget() {
        closeTarget = new TextView(this);
        closeTarget.setText("✕");
        closeTarget.setTextColor(Color.WHITE);
        closeTarget.setTextSize(24);
        closeTarget.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#99000000"));
        bg.setStroke(dp(2), Color.WHITE);
        closeTarget.setBackground(bg);
        closeTarget.setVisibility(View.INVISIBLE);
        int size = dp(64);
        closeParams = overlayParams(size, size);
        // Only a visual target: it must never take touches meant for the game.
        closeParams.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        closeParams.alpha = 0.8f;
        positionCloseTarget();
        wm.addView(closeTarget, closeParams);
    }

    private void positionCloseTarget() {
        DisplayMetrics m = getResources().getDisplayMetrics();
        closeParams.x = (m.widthPixels - closeParams.width) / 2;
        closeParams.y = m.heightPixels - closeParams.height - dp(24);
    }

    private void showCloseTarget() {
        positionCloseTarget();
        setCloseHighlighted(false);
        wm.updateViewLayout(closeTarget, closeParams);
        closeTarget.setVisibility(View.VISIBLE);
        closeShown = true;
    }

    private void hideCloseTarget() {
        if (closeTarget != null) closeTarget.setVisibility(View.INVISIBLE);
        closeShown = false;
    }

    /** Re-adds the close target and bubble so they stay above the panel. */
    private void raiseBubble() {
        wm.removeView(closeTarget);
        wm.removeView(bubble);
        wm.addView(closeTarget, closeParams);
        wm.addView(bubble, bubbleParams);
    }

    private boolean isOverCloseTarget() {
        if (!closeShown) return false;
        float bx = bubbleParams.x + bubbleParams.width / 2f;
        float by = bubbleParams.y + bubbleParams.height / 2f;
        float cx = closeParams.x + closeParams.width / 2f;
        float cy = closeParams.y + closeParams.height / 2f;
        return Math.hypot(bx - cx, by - cy) < dp(72);
    }

    private void setCloseHighlighted(boolean on) {
        GradientDrawable bg = (GradientDrawable) closeTarget.getBackground();
        bg.setColor(on ? Color.parseColor("#E53935") : Color.parseColor("#99000000"));
    }

    // ---------- panel ----------

    private void togglePanel() {
        if (panelShown) hidePanel(); else showPanel();
    }

    private void showPanel() {
        if (panel == null) createPanel();
        // Sites may have been edited in the app since the panel was last open.
        Sites.Site cur = Sites.current(this);
        if (special == null && cur != null && (site == null || !cur.url.equals(site.url) || !cur.name.equals(site.name))) {
            switchSite(cur);
        }
        siteList.setVisibility(View.GONE);
        clampPanel();
        wm.addView(panel, panelParams);
        panelShown = true;
        // Keep the bubble above the panel so it can always be tapped.
        raiseBubble();
    }

    private void hidePanel() {
        if (panelShown && panel != null) {
            wm.removeView(panel);
        }
        panelShown = false;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void createPanel() {
        DisplayMetrics m = getResources().getDisplayMetrics();

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(DARK);
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), GOLD);
        panel.setBackground(bg);
        panel.setPadding(dp(2), dp(2), dp(2), dp(2));
        panel.setClipToOutline(true);

        // Toolbar: drag it to move the panel, tap the site name to switch sites.
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(NAVY);
        bar.setPadding(dp(8), 0, dp(4), 0);

        siteTitle = new TextView(this);
        siteTitle.setTextColor(GOLD);
        siteTitle.setTextSize(13);
        siteTitle.setTypeface(Typeface.DEFAULT_BOLD);
        siteTitle.setSingleLine(true);
        siteTitle.setEllipsize(TextUtils.TruncateAt.END);
        siteTitle.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(siteTitle, new LinearLayout.LayoutParams(0, dp(BAR_DP), 1f));

        champsButton = imageButton(R.drawable.btn_champs, "챔피언 추천 아이템", v -> toggleSpecial(Sites.CHAMPS));
        bar.addView(champsButton);
        itemsButton = imageButton(R.drawable.btn_items, "아이템 조합표", v -> toggleSpecial(Sites.ITEMS));
        bar.addView(itemsButton);
        artifactsButton = imageButton(R.drawable.btn_artifacts, "유물 추천 챔피언", v -> toggleSpecial(Sites.ARTIFACTS));
        bar.addView(artifactsButton);
        augmentsButton = imageButton(R.drawable.btn_augments, "증강 티어", v -> toggleSpecial(Sites.AUGMENTS));
        bar.addView(augmentsButton);
        smeechButton = imageButton(R.drawable.btn_smeech, "스미치 해금 도우미", v -> toggleSpecial(Sites.SMEECH));
        bar.addView(smeechButton);
        bar.addView(toolButton("◀", v -> { if (webView.canGoBack()) webView.goBack(); }));
        bar.addView(toolButton("⟳", v -> webView.reload()));
        bar.addView(toolButton("⌂", v -> { if (site != null) webView.loadUrl(site.url); }));
        bar.addView(toolButton("A−", v -> changeTextZoom(-10)));
        bar.addView(toolButton("A+", v -> changeTextZoom(10)));
        bar.addView(toolButton("◐", v -> cycleAlpha()));
        bar.addView(toolButton("✕", v -> hidePanel()));
        panel.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(BAR_DP)));

        // Web content, site list (on top when open) and resize handle
        FrameLayout content = new FrameLayout(this);
        webView = new WebView(this);
        webView.setBackgroundColor(DARK);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setTextZoom(prefs.getInt("textZoom", 100));
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                if (AdBlock.isAd(req.getUrl())) return AdBlock.empty();
                return null;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (!Sites.isBundled(url)) view.evaluateJavascript(AdBlock.HIDE_JS, null);
                if (site != null) Sites.setLastPage(OverlayService.this, site, url);
                if (clearHistoryOnLoad) {
                    // So ◀ does not jump back to the previous site.
                    view.clearHistory();
                    clearHistoryOnLoad = false;
                }
            }
        });
        content.addView(webView, matchParent());

        siteList = new ScrollView(this);
        siteList.setBackgroundColor(Color.parseColor("#F2121A24"));
        siteRows = new LinearLayout(this);
        siteRows.setOrientation(LinearLayout.VERTICAL);
        siteList.addView(siteRows);
        siteList.setVisibility(View.GONE);
        content.addView(siteList, matchParent());

        TextView resize = new TextView(this);
        resize.setText("◢");
        resize.setTextSize(20);
        resize.setTextColor(GOLD);
        resize.setGravity(Gravity.BOTTOM | Gravity.END);
        resize.setPadding(0, 0, dp(2), 0);
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(dp(36), dp(36));
        rlp.gravity = Gravity.BOTTOM | Gravity.END;
        content.addView(resize, rlp);
        resize.setOnTouchListener(new ResizeListener());

        panel.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Default: over the board, below the shop, clear of the XP button (left)
        // and the refresh/gold buttons (right).
        int w = prefs.getInt("pw2", (int) (m.widthPixels * 0.6f));
        int h = prefs.getInt("ph2", (int) (m.heightPixels * 0.45f));
        panelParams = overlayParams(w, h);
        panelParams.x = prefs.getInt("px2", (int) (m.widthPixels * 0.2f));
        panelParams.y = prefs.getInt("py2", (int) (m.heightPixels * 0.4f));
        // Lets us notice taps on the game, for the optional auto-collapse.
        panelParams.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        panel.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE
                    && prefs.getBoolean("autoClose", false)
                    && !isOnBubble(panelParams.x + e.getX(), panelParams.y + e.getY())) {
                // The tap still reaches the game; we only fold the panel away.
                hidePanel();
            }
            return false;
        });
        panelParams.alpha = ALPHAS[alphaIndex];

        Runnable savePos = () ->
                prefs.edit().putInt("px2", panelParams.x).putInt("py2", panelParams.y).apply();
        bar.setOnTouchListener(new PanelDragListener(savePos, null));
        siteTitle.setOnTouchListener(new PanelDragListener(savePos, this::toggleSiteList));
    }

    private void switchSite(Sites.Site s) {
        setSpecial(null);
        Sites.setCurrent(this, s);
        showSite(s);
    }

    private void showSite(Sites.Site s) {
        site = s;
        siteTitle.setText(s.name + "  ▾");
        clearHistoryOnLoad = true;
        webView.loadUrl(Sites.lastPage(this, s));
    }

    /** The picture buttons open the item chart, Smeech helper or artifact stats; tapping again returns to the chosen site. */
    private void toggleSpecial(Sites.Site page) {
        siteList.setVisibility(View.GONE);
        if (special == page) {
            Sites.Site back = Sites.current(this);
            if (back != null) switchSite(back); else setSpecial(null);
        } else {
            setSpecial(page);
            showSite(page);
        }
    }

    private void setSpecial(Sites.Site page) {
        special = page;
        if (itemsButton != null) setFramed(itemsButton, page == Sites.ITEMS);
        if (champsButton != null) setFramed(champsButton, page == Sites.CHAMPS);
        if (smeechButton != null) setFramed(smeechButton, page == Sites.SMEECH);
        if (augmentsButton != null) setFramed(augmentsButton, page == Sites.AUGMENTS);
        if (artifactsButton != null) setFramed(artifactsButton, page == Sites.ARTIFACTS);
    }

    private void toggleSiteList() {
        if (siteList.getVisibility() == View.VISIBLE) {
            siteList.setVisibility(View.GONE);
            return;
        }
        siteRows.removeAllViews();
        List<Sites.Site> list = Sites.load(this);
        for (Sites.Site s : list) {
            boolean current = site != null && s.url.equals(site.url);
            TextView row = listRow((current ? "✓  " : "     ") + s.name, current ? GOLD : TEXT);
            row.setOnClickListener(v -> {
                siteList.setVisibility(View.GONE);
                if (!current) switchSite(s);
            });
            siteRows.addView(row);
        }
        TextView manage = listRow("⚙  사이트 추가 / 편집", Color.parseColor("#8FA3B8"));
        manage.setOnClickListener(v -> {
            siteList.setVisibility(View.GONE);
            hidePanel();
            startActivity(new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        });
        siteRows.addView(manage);
        siteList.scrollTo(0, 0);
        siteList.setVisibility(View.VISIBLE);
    }

    private TextView listRow(String label, int color) {
        TextView row = new TextView(this);
        row.setText(label);
        row.setTextColor(color);
        row.setTextSize(15);
        row.setSingleLine(true);
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(14), 0);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));
        return row;
    }

    private boolean isOnBubble(float x, float y) {
        return x >= bubbleParams.x && x <= bubbleParams.x + bubbleParams.width
                && y >= bubbleParams.y && y <= bubbleParams.y + bubbleParams.height;
    }

    private void clampPanel() {
        DisplayMetrics m = getResources().getDisplayMetrics();
        panelParams.width = clamp(panelParams.width, Math.min(dp(MIN_PANEL_DP), m.widthPixels), m.widthPixels);
        panelParams.height = clamp(panelParams.height, Math.min(dp(160), m.heightPixels), m.heightPixels);
        panelParams.x = clamp(panelParams.x, 0, m.widthPixels - panelParams.width);
        panelParams.y = clamp(panelParams.y, 0, m.heightPixels - panelParams.height);
    }

    private TextView toolButton(String label, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextColor(TEXT);
        b.setTextSize(13);
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(false);
        b.setBackground(frame(false));
        b.setLayoutParams(buttonParams());
        b.setOnClickListener(l);
        return b;
    }

    private ImageView imageButton(int res, String label, View.OnClickListener l) {
        ImageView b = new ImageView(this);
        b.setImageResource(res);
        b.setScaleType(ImageView.ScaleType.FIT_XY);
        b.setContentDescription(label);
        setFramed(b, false);
        b.setLayoutParams(buttonParams());
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout.LayoutParams buttonParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(BUTTON_DP), dp(BUTTON_DP));
        lp.leftMargin = lp.rightMargin = dp(2);
        return lp;
    }

    /** Frames a picture button; the open page's button gets the bright gold ring. */
    private void setFramed(ImageView b, boolean on) {
        b.setBackground(frame(on));
        int in = ring(on) + dp(1);
        b.setPadding(in, in, in, in);
    }

    private int ring(boolean on) {
        return on ? dp(2) : dp(1);
    }

    /** A TFT item slot: gold ring, black line, dark fill. */
    private Drawable frame(boolean on) {
        GradientDrawable gold = new GradientDrawable();
        gold.setColor(on ? GOLD : FRAME_GOLD);
        gold.setCornerRadius(dp(3));
        GradientDrawable black = new GradientDrawable();
        black.setColor(Color.BLACK);
        black.setCornerRadius(dp(2));
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {Color.parseColor("#22303F"), Color.parseColor("#141C26")});
        fill.setCornerRadius(dp(2));
        LayerDrawable d = new LayerDrawable(new Drawable[] {gold, black, fill});
        int r = ring(on);
        d.setLayerInset(1, r, r, r, r);
        d.setLayerInset(2, r + dp(1), r + dp(1), r + dp(1), r + dp(1));
        return d;
    }

    private void changeTextZoom(int delta) {
        int z = clamp(webView.getSettings().getTextZoom() + delta, 50, 200);
        webView.getSettings().setTextZoom(z);
        prefs.edit().putInt("textZoom", z).apply();
    }

    private void cycleAlpha() {
        alphaIndex = (alphaIndex + 1) % ALPHAS.length;
        panelParams.alpha = ALPHAS[alphaIndex];
        wm.updateViewLayout(panel, panelParams);
        prefs.edit().putInt("alpha", alphaIndex).apply();
    }

    // ---------- helpers ----------

    private WindowManager.LayoutParams overlayParams(int w, int h) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                w, h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                // Not focusable: the game keeps keyboard/back focus.
                // Not touch modal: touches outside our windows go to the game.
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        return p;
    }

    private static FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Bubble: tap toggles the panel; drag moves it; dropping it on the ✕ target closes the overlay. */
    private class BubbleListener implements View.OnTouchListener {
        private final int slop = ViewConfiguration.get(OverlayService.this).getScaledTouchSlop();
        private float downX, downY;
        private int startX, startY;
        private boolean dragging, wasOver;

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startX = bubbleParams.x;
                    startY = bubbleParams.y;
                    dragging = false;
                    wasOver = false;
                    bubbleHeld = true;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (!dragging && Math.hypot(dx, dy) > slop) {
                        dragging = true;
                        showCloseTarget();
                    }
                    if (dragging) {
                        bubbleParams.x = startX + (int) dx;
                        bubbleParams.y = startY + (int) dy;
                        boolean over = isOverCloseTarget();
                        if (over != wasOver) {
                            setCloseHighlighted(over);
                            if (over) bubble.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                            wasOver = over;
                        }
                        wm.updateViewLayout(bubble, bubbleParams);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    bubbleHeld = false;
                    if (dragging) {
                        boolean close = isOverCloseTarget();
                        hideCloseTarget();
                        if (close) {
                            // Put the bubble back where the drag began, for next time.
                            prefs.edit().putInt("bx4", startX).putInt("by2", startY).apply();
                            stopSelf();
                            return true;
                        }
                        clampBubble();
                        wm.updateViewLayout(bubble, bubbleParams);
                        snapBubbleToEdge();
                    } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                        togglePanel();
                    }
                    return true;
            }
            return false;
        }
    }

    /** Moves the panel by dragging; a short touch without movement counts as a tap. */
    private class PanelDragListener implements View.OnTouchListener {
        private final Runnable onMoved;
        private final Runnable onTap;
        private final int slop = ViewConfiguration.get(OverlayService.this).getScaledTouchSlop();
        private float downX, downY;
        private int startX, startY;
        private boolean dragging;

        PanelDragListener(Runnable onMoved, Runnable onTap) {
            this.onMoved = onMoved;
            this.onTap = onTap;
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startX = panelParams.x;
                    startY = panelParams.y;
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (!dragging && Math.hypot(dx, dy) > slop) dragging = true;
                    if (dragging) {
                        panelParams.x = startX + (int) dx;
                        panelParams.y = startY + (int) dy;
                        wm.updateViewLayout(panel, panelParams);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragging) {
                        clampPanel();
                        wm.updateViewLayout(panel, panelParams);
                        onMoved.run();
                    } else if (onTap != null) {
                        onTap.run();
                    }
                    return true;
            }
            return false;
        }
    }

    /** Resizes the panel by dragging its bottom-right corner. */
    private class ResizeListener implements View.OnTouchListener {
        private float downX, downY;
        private int startW, startH;

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startW = panelParams.width;
                    startH = panelParams.height;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    panelParams.width = Math.max(dp(MIN_PANEL_DP), startW + (int) (e.getRawX() - downX));
                    panelParams.height = Math.max(dp(160), startH + (int) (e.getRawY() - downY));
                    wm.updateViewLayout(panel, panelParams);
                    return true;
                case MotionEvent.ACTION_UP:
                    clampPanel();
                    wm.updateViewLayout(panel, panelParams);
                    prefs.edit().putInt("pw2", panelParams.width).putInt("ph2", panelParams.height).apply();
                    return true;
            }
            return false;
        }
    }
}
