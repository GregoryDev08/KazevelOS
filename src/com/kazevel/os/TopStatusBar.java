package com.kazevel.os;

import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Barra de estado Liquid Glass centrada (~68% del ancho), rediseñada fielmente al estilo pill:
 * - Izquierda (botones grandes y cómodos): Home (píldora blanca activa), Apps (3x3), Atrás.
 * - Divisor vertical + indicadores USB 1 / USB 2 (SOLO visibles si hay unidades conectadas).
 * - Centro: reloj limpio en formato tabular (HH:mm).
 * - Derecha: Bluetooth, Wi-Fi, GPS (SOLO visibles cuando están encendidos/conectados). Sin micrófono.
 *
 * Dentro de {@link WebHomeActivity} se renderiza como vista nativa (cero parpadeo, cero tapar
 * diálogos y cero sobreposición gracias al topInset en {@link PctLayout}).
 * Al salir a otras apps (modo TOPBAR_ALWAYS + permiso de overlay) se muestra únicamente la píldora
 * flotante del reloj con límites de pantalla al arrastrar.
 */
final class TopStatusBar implements PhoneBridgeStore.Listener {

    private static TopStatusBar instance;
    private static WeakReference<WebHomeActivity> hostActivityRef = new WeakReference<>(null);

    static synchronized TopStatusBar get(Context c) {
        if (instance == null) instance = new TopStatusBar(c.getApplicationContext());
        return instance;
    }

    static void attachHost(WebHomeActivity activity) {
        hostActivityRef = new WeakReference<>(activity);
        get(activity).syncState();
    }

    static void detachHost(WebHomeActivity activity) {
        WebHomeActivity cur = hostActivityRef.get();
        if (cur == activity) {
            hostActivityRef = new WeakReference<>(null);
        }
        get(activity).syncState();
    }

    static void update(Context c) {
        get(c).syncState();
    }

    /** Alto total reservado (barra + margen superior + holgura) en px; 0 si la barra está desactivada. */
    static int reservedHeightPx(Context c) {
        LauncherPrefs prefs = new LauncherPrefs(c);
        if (prefs.topBarMode() == LauncherPrefs.TOPBAR_OFF) return 0;
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        return barTopMarginPx(dm) + barHeightPx(dm) + Math.round(4f * dm.density);
    }

    private static int barHeightPx(DisplayMetrics dm) {
        int raw = Math.round(dm.heightPixels * 0.072f);
        int min = Math.round(38f * dm.density);
        int max = Math.round(48f * dm.density);
        return Math.max(min, Math.min(max, raw));
    }

    private static int barTopMarginPx(DisplayMetrics dm) {
        return Math.round(5f * dm.density);
    }

    private static int barWidthPx(DisplayMetrics dm) {
        int maxW = dm.widthPixels - Math.round(24f * dm.density);
        int target = Math.round(dm.widthPixels * 0.68f);
        int minW = Math.round(520f * dm.density);
        return Math.max(Math.min(minW, maxW), Math.min(target, maxW));
    }

    private final Context ctx;
    private final WindowManager wm;
    private final SharedPreferences store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat clockFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());

    // Vista nativa integrada en WebHomeActivity
    private FrameLayout hostBarWrap;
    private LinearLayout hostBarCapsule;
    private FrameLayout homePill;
    private ImageView ivHome, ivApps, ivBack, ivBt, ivWifi, ivGps;
    private View usbDivider, sppDotBar;
    private LinearLayout usb1Wrap, usb2Wrap, bellWrap, phoneBatWrap;
    private ImageView ivUsb1, ivUsb2, ivBell, ivPhoneBat;
    private TextView tvUsb1, tvUsb2, tvBellCount, tvPhoneBat, clockBar;

    // Píldora flotante (solo fuera de Kazevel OS)
    private LinearLayout clockPill;
    private TextView clockPillText;
    private View sppDotPill;
    private WindowManager.LayoutParams pillParams;
    private boolean pillAttached;

    private boolean receiversOn;
    private boolean lastLightTheme;
    private boolean styleInitialized;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refreshIndicators();
            main.postDelayed(this, 4000L);
        }
    };

    private final BroadcastReceiver sysReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshIndicators();
        }
    };

    private TopStatusBar(Context c) {
        ctx = c;
        wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        store = c.getSharedPreferences("topbar_glass", Context.MODE_PRIVATE);
    }

    private int px(float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    /** Construye (o reutiliza) la barra Liquid Glass para integrarla dentro de WebHomeActivity. */
    View obtainInWindowBar(WebHomeActivity activity) {
        if (hostBarWrap == null || hostBarWrap.getContext() != activity) {
            buildInWindowBar(activity);
        }
        DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        int barH = barHeightPx(dm);
        int barW = barWidthPx(dm);
        int topM = barTopMarginPx(dm);

        hostBarWrap.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, topM + barH));
        FrameLayout.LayoutParams capLp = new FrameLayout.LayoutParams(barW, barH, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        capLp.topMargin = topM;
        hostBarCapsule.setLayoutParams(capLp);

        styleInitialized = false;
        refreshThemeStyle();
        refreshIndicators();
        return hostBarWrap;
    }

    void syncState() {
        LauncherPrefs prefs = new LauncherPrefs(ctx);
        int mode = prefs.topBarMode();
        WebHomeActivity host = hostActivityRef.get();

        if (mode == LauncherPrefs.TOPBAR_OFF) {
            detachPill();
            stopWatching();
            if (host != null) host.applyTopStatusBarState(false, 0);
            return;
        }

        startWatching();

        boolean inLauncher = KazevelApp.launcherVisible() || host != null;
        if (inLauncher) {
            detachPill();
        } else if (mode == LauncherPrefs.TOPBAR_ALWAYS && Settings.canDrawOverlays(ctx)) {
            attachPill();
        } else {
            detachPill();
        }

        if (host != null) {
            host.applyTopStatusBarState(true, reservedHeightPx(host));
        }
        refreshThemeStyle();
        refreshIndicators();
    }

    private void startWatching() {
        if (receiversOn) return;
        receiversOn = true;
        PhoneBridgeStore.addListener(this);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        f.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        f.addAction(LocationManager.PROVIDERS_CHANGED_ACTION);
        f.addAction(Intent.ACTION_MEDIA_MOUNTED);
        f.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        f.addAction(Intent.ACTION_MEDIA_REMOVED);
        try {
            ctx.registerReceiver(sysReceiver, f);
        } catch (RuntimeException ignored) { }
        main.removeCallbacks(tick);
        main.post(tick);
    }

    private void stopWatching() {
        if (!receiversOn) return;
        receiversOn = false;
        PhoneBridgeStore.removeListener(this);
        main.removeCallbacks(tick);
        try {
            ctx.unregisterReceiver(sysReceiver);
        } catch (RuntimeException ignored) { }
    }

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private void attachPill() {
        if (pillAttached) return;
        if (clockPill == null) buildClockPill();
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int pillH = px(44);
        pillParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                pillH,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        pillParams.gravity = Gravity.TOP | Gravity.START;
        int defX = Math.max(px(12), (dm.widthPixels - px(120)) / 2);
        pillParams.x = clampX(store.getInt("pill_x", defX), dm.widthPixels);
        pillParams.y = clampY(store.getInt("pill_y", px(8)), dm.heightPixels, pillH);
        try {
            wm.addView(clockPill, pillParams);
            pillAttached = true;
        } catch (RuntimeException ignored) { }
    }

    private void detachPill() {
        if (!pillAttached || clockPill == null) return;
        pillAttached = false;
        try {
            wm.removeViewImmediate(clockPill);
        } catch (RuntimeException e) {
            try { wm.removeView(clockPill); } catch (RuntimeException ignored) { }
        }
    }

    private int clampX(int x, int screenW) {
        int estW = clockPill != null && clockPill.getWidth() > 0 ? clockPill.getWidth() : px(112);
        return Math.max(0, Math.min(Math.max(0, screenW - estW), x));
    }

    private int clampY(int y, int screenH, int pillH) {
        return Math.max(0, Math.min(Math.max(0, screenH - pillH), y));
    }

    /** Material Liquid Glass fiel a la foto: vidrio esmerilado ahumado + reflejo especular + borde fino. */
    private Drawable liquidGlassCapsule(float radiusPx, boolean lightTheme) {
        int topCol = lightTheme ? 0xECFFFFFF : 0x624A566B;
        int midCol = lightTheme ? 0xD8EEF2F7 : 0x7A161E2E;
        int botCol = lightTheme ? 0xE2E2E8F0 : 0x6E1E283A;
        int borderCol = lightTheme ? 0x550F172A : 0x8AFFFFFF;

        GradientDrawable body = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{topCol, midCol, botCol});
        body.setCornerRadius(radiusPx);
        body.setStroke(px(1.2f), borderCol);

        // Brillo especular superior suave (efecto curvatura de cristal)
        GradientDrawable gloss = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{lightTheme ? 0x88FFFFFF : 0x36FFFFFF, 0x0CFFFFFF, 0x00000000});
        gloss.setCornerRadii(new float[]{radiusPx, radiusPx, radiusPx, radiusPx,
                radiusPx * 0.5f, radiusPx * 0.5f, radiusPx * 0.5f, radiusPx * 0.5f});

        // Reflejo sutil inferior
        GradientDrawable rim = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{lightTheme ? 0x44FFFFFF : 0x1AFFFFFF, 0x00000000});
        rim.setCornerRadius(radiusPx);

        LayerDrawable ld = new LayerDrawable(new Drawable[]{body, gloss, rim});
        ld.setLayerInset(1, px(2), px(1), px(2), Math.round(radiusPx * 0.85f));
        ld.setLayerInset(2, px(2), Math.round(radiusPx * 1.15f), px(2), px(1));
        return ld;
    }

    private Drawable homePillBg(float radiusPx, boolean lightTheme) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(radiusPx);
        gd.setColor(lightTheme ? 0xFF0F172A : 0xF5FFFFFF);
        return gd;
    }

    private void refreshThemeStyle() {
        String style = new LauncherPrefs(ctx).themeStyle();
        boolean light = ThemeConfig.STYLE_LUXURY.equals(style);
        if (styleInitialized && light == lastLightTheme) return;
        styleInitialized = true;
        lastLightTheme = light;

        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        float radius = barHeightPx(dm) / 2f;

        if (hostBarCapsule != null) hostBarCapsule.setBackground(liquidGlassCapsule(radius, light));
        if (homePill != null) homePill.setBackground(homePillBg(radius * 0.72f, light));

        int homeFg = light ? 0xFFFFFFFF : 0xFF141B29;
        int fg = light ? 0xFF0F172A : 0xF2FFFFFF;
        int div = light ? 0x330F172A : 0x38FFFFFF;

        if (ivHome != null) ivHome.setColorFilter(homeFg);
        if (ivApps != null) ivApps.setColorFilter(fg);
        if (ivBack != null) ivBack.setColorFilter(fg);
        if (usbDivider != null) usbDivider.setBackgroundColor(div);
        if (clockBar != null) clockBar.setTextColor(fg);
        if (ivUsb1 != null) ivUsb1.setColorFilter(fg);
        if (ivUsb2 != null) ivUsb2.setColorFilter(fg);
        if (tvUsb1 != null) tvUsb1.setTextColor(fg);
        if (tvUsb2 != null) tvUsb2.setTextColor(fg);
        if (ivBell != null) ivBell.setColorFilter(0xFFEC4899);
        if (tvBellCount != null) tvBellCount.setTextColor(0xFFEC4899);
        if (ivPhoneBat != null) ivPhoneBat.setColorFilter(fg);
        if (tvPhoneBat != null) tvPhoneBat.setTextColor(fg);
        if (clockPill != null) clockPill.setBackground(liquidGlassCapsule(px(22), false));
    }

    private void buildInWindowBar(final WebHomeActivity activity) {
        hostBarWrap = new FrameLayout(activity);
        hostBarWrap.setTag(PctLayout.TAG_TOP_BAR);
        hostBarWrap.setClipChildren(false);
        hostBarWrap.setClipToPadding(false);

        hostBarCapsule = new LinearLayout(activity);
        hostBarCapsule.setOrientation(LinearLayout.HORIZONTAL);
        hostBarCapsule.setGravity(Gravity.CENTER_VERTICAL);
        hostBarCapsule.setPadding(px(8), 0, px(16), 0);
        hostBarWrap.addView(hostBarCapsule);

        // 1) Izquierda: botones grandes y cómodos (Home activo en píldora blanca, Apps 3x3, Atrás)
        homePill = new FrameLayout(activity);
        homePill.setClickable(true);
        homePill.setContentDescription("Inicio");
        ivHome = new ImageView(activity);
        ivHome.setImageResource(R.drawable.tb_home);
        ivHome.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams homeIvLp = new FrameLayout.LayoutParams(px(22), px(22), Gravity.CENTER);
        homePill.addView(ivHome, homeIvLp);
        homePill.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            openHome();
        });
        LinearLayout.LayoutParams hpLp = new LinearLayout.LayoutParams(px(52), LinearLayout.LayoutParams.MATCH_PARENT);
        hpLp.topMargin = px(5);
        hpLp.bottomMargin = px(5);
        hpLp.rightMargin = px(4);
        hostBarCapsule.addView(homePill, hpLp);

        ivApps = bigActionIcon(activity, R.drawable.tb_recents, "Apps recientes",
                v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    doRecents();
                },
                v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    WebHomeActivity host = hostActivityRef.get();
                    if (host != null) HomeDialogs.showAppDrawer(host);
                    else openHome();
                    return true;
                });
        hostBarCapsule.addView(ivApps);

        ivBack = bigActionIcon(activity, R.drawable.tb_back, "Atrás",
                v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    doBack();
                }, null);
        hostBarCapsule.addView(ivBack);

        // 2) Divisor vertical + USB 1 / USB 2 (solo visibles cuando hay unidades montadas)
        usbDivider = new View(activity);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(px(1), px(22));
        divLp.leftMargin = px(6);
        divLp.rightMargin = px(8);
        usbDivider.setVisibility(View.GONE);
        hostBarCapsule.addView(usbDivider, divLp);

        usb1Wrap = makeUsbBadge(activity, "USB 1");
        ivUsb1 = (ImageView) usb1Wrap.getChildAt(0);
        tvUsb1 = (TextView) usb1Wrap.getChildAt(1);
        usb1Wrap.setVisibility(View.GONE);
        hostBarCapsule.addView(usb1Wrap);

        usb2Wrap = makeUsbBadge(activity, "USB 2");
        ivUsb2 = (ImageView) usb2Wrap.getChildAt(0);
        tvUsb2 = (TextView) usb2Wrap.getChildAt(1);
        usb2Wrap.setVisibility(View.GONE);
        hostBarCapsule.addView(usb2Wrap);

        // Separador flexible izquierdo
        hostBarCapsule.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));

        // 3) Centro: Reloj limpio con dígitos tabulares
        clockBar = new TextView(activity);
        clockBar.setTextSize(22f);
        clockBar.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        clockBar.setFontFeatureSettings("tnum");
        clockBar.setIncludeFontPadding(false);
        clockBar.setLetterSpacing(0.03f);
        clockBar.setPadding(px(12), 0, px(12), 0);
        clockBar.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            WebHomeActivity host = hostActivityRef.get();
            if (host != null) ClockToolsDialog.show(host);
            else openHome();
        });
        hostBarCapsule.addView(clockBar);

        // Separador flexible derecho
        hostBarCapsule.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));

        // 4) Derecha: solo íconos activos/encendidos (Notif, Batería cel, Bluetooth, Wi-Fi, GPS; SIN micrófono)
        bellWrap = new LinearLayout(activity);
        bellWrap.setOrientation(LinearLayout.HORIZONTAL);
        bellWrap.setGravity(Gravity.CENTER);
        bellWrap.setPadding(px(6), 0, px(6), 0);
        ivBell = new ImageView(activity);
        ivBell.setImageResource(R.drawable.tb_bell);
        ivBell.setScaleType(ImageView.ScaleType.FIT_CENTER);
        bellWrap.addView(ivBell, new LinearLayout.LayoutParams(px(19), px(19)));
        tvBellCount = new TextView(activity);
        tvBellCount.setTextSize(11f);
        tvBellCount.setTypeface(Typeface.DEFAULT_BOLD);
        tvBellCount.setIncludeFontPadding(false);
        tvBellCount.setPadding(px(2), 0, 0, 0);
        bellWrap.addView(tvBellCount);
        bellWrap.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            WebHomeActivity host = hostActivityRef.get();
            if (host != null) PhoneHubDialog.show(host, 0);
        });
        bellWrap.setVisibility(View.GONE);
        hostBarCapsule.addView(bellWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        phoneBatWrap = new LinearLayout(activity);
        phoneBatWrap.setOrientation(LinearLayout.HORIZONTAL);
        phoneBatWrap.setGravity(Gravity.CENTER);
        phoneBatWrap.setPadding(px(6), 0, px(6), 0);
        ivPhoneBat = new ImageView(activity);
        ivPhoneBat.setImageResource(R.drawable.tb_phone);
        ivPhoneBat.setScaleType(ImageView.ScaleType.FIT_CENTER);
        phoneBatWrap.addView(ivPhoneBat, new LinearLayout.LayoutParams(px(17), px(17)));
        tvPhoneBat = new TextView(activity);
        tvPhoneBat.setTextSize(11.5f);
        tvPhoneBat.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvPhoneBat.setFontFeatureSettings("tnum");
        tvPhoneBat.setIncludeFontPadding(false);
        tvPhoneBat.setPadding(px(2), 0, 0, 0);
        phoneBatWrap.addView(tvPhoneBat);
        phoneBatWrap.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            WebHomeActivity host = hostActivityRef.get();
            if (host != null) PhoneHubDialog.show(host, 1);
        });
        phoneBatWrap.setVisibility(View.GONE);
        hostBarCapsule.addView(phoneBatWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout btWrap = new LinearLayout(activity);
        btWrap.setOrientation(LinearLayout.HORIZONTAL);
        btWrap.setGravity(Gravity.CENTER);
        btWrap.setPadding(px(8), 0, px(8), 0);
        ivBt = new ImageView(activity);
        ivBt.setImageResource(R.drawable.tb_bt);
        ivBt.setScaleType(ImageView.ScaleType.FIT_CENTER);
        btWrap.addView(ivBt, new LinearLayout.LayoutParams(px(21), px(21)));
        sppDotBar = makeDot(0xFF10B981);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(px(6), px(6));
        dotLp.leftMargin = px(2);
        btWrap.addView(sppDotBar, dotLp);
        btWrap.setOnClickListener(v ->
                ctx.startActivity(new Intent(ctx, BtMusicActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        btWrap.setOnLongClickListener(v -> {
            openSafe(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
            return true;
        });
        btWrap.setVisibility(View.GONE);
        hostBarCapsule.addView(btWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ivWifi = statusIcon(activity, R.drawable.tb_wifi, "Wi-Fi",
                v -> openSafe(new Intent(Settings.ACTION_WIFI_SETTINGS)));
        ivWifi.setVisibility(View.GONE);
        hostBarCapsule.addView(ivWifi);

        ivGps = statusIcon(activity, R.drawable.tb_gps, "GPS",
                v -> openSafe(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        ivGps.setVisibility(View.GONE);
        hostBarCapsule.addView(ivGps);
    }

    private ImageView bigActionIcon(
            Context c,
            int res,
            String desc,
            View.OnClickListener onClick,
            View.OnLongClickListener onLongClick
    ) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription(desc);
        // Área táctil generosa para tocar fácilmente manejando
        iv.setPadding(px(12), px(10), px(12), px(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(48), LinearLayout.LayoutParams.MATCH_PARENT);
        lp.leftMargin = px(2);
        lp.rightMargin = px(2);
        iv.setLayoutParams(lp);
        iv.setOnClickListener(onClick);
        if (onLongClick != null) iv.setOnLongClickListener(onLongClick);
        return iv;
    }

    private LinearLayout makeUsbBadge(Context c, String label) {
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.CENTER);
        wrap.setPadding(px(8), px(2), px(8), px(2));
        ImageView iv = new ImageView(c);
        iv.setImageResource(R.drawable.tb_usb);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        wrap.addView(iv, new LinearLayout.LayoutParams(px(17), px(17)));
        TextView tv = new TextView(c);
        tv.setText(label);
        tv.setTextSize(8.5f);
        tv.setSingleLine(true);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setIncludeFontPadding(false);
        wrap.addView(tv);
        wrap.setOnClickListener(v ->
                ctx.startActivity(new Intent(ctx, PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        wrap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return wrap;
    }

    private ImageView statusIcon(Context c, int res, String desc, View.OnClickListener l) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription(desc);
        iv.setPadding(px(10), px(10), px(10), px(10));
        iv.setLayoutParams(new LinearLayout.LayoutParams(px(42), ViewGroup.LayoutParams.MATCH_PARENT));
        iv.setOnClickListener(l);
        return iv;
    }

    /** Solo la hora flotante estilo Liquid Glass al salir a Waze / YouTube / Spotify / otras apps. */
    private void buildClockPill() {
        clockPill = new LinearLayout(ctx);
        clockPill.setOrientation(LinearLayout.HORIZONTAL);
        clockPill.setGravity(Gravity.CENTER);
        clockPill.setPadding(px(16), 0, px(16), 0);
        clockPill.setBackground(liquidGlassCapsule(px(22), false));

        clockPillText = new TextView(ctx);
        clockPillText.setTextSize(21f);
        clockPillText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        clockPillText.setFontFeatureSettings("tnum");
        clockPillText.setTextColor(Color.WHITE);
        clockPillText.setIncludeFontPadding(false);
        clockPillText.setLetterSpacing(0.03f);
        clockPill.addView(clockPillText);

        sppDotPill = makeDot(0xFF10B981);
        LinearLayout.LayoutParams lpDot = new LinearLayout.LayoutParams(px(6), px(6));
        lpDot.leftMargin = px(7);
        clockPill.addView(sppDotPill, lpDot);

        clockPill.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private int startX, startY;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = pillParams.x;
                        startY = pillParams.y;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downX;
                        float dy = e.getRawY() - downY;
                        int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
                        if (!moved && Math.hypot(dx, dy) < slop) return true;
                        moved = true;
                        pillParams.x = clampX(startX + (int) dx, dm.widthPixels);
                        pillParams.y = clampY(startY + (int) dy, dm.heightPixels, pillParams.height);
                        try {
                            if (pillAttached) wm.updateViewLayout(clockPill, pillParams);
                        } catch (RuntimeException ignored) { }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (moved) {
                            store.edit().putInt("pill_x", pillParams.x).putInt("pill_y", pillParams.y).apply();
                        } else {
                            openHome();
                        }
                        return true;
                    default:
                        return true;
                }
            }
        });
    }

    private void refreshIndicators() {
        String now = clockFmt.format(new Date());
        if (clockBar != null) clockBar.setText(now);
        if (clockPillText != null) clockPillText.setText(now);

        boolean light = lastLightTheme;
        int active = light ? 0xFF0F172A : 0xF2FFFFFF;

        // USB 1 / USB 2: solo visibles cuando hay unidades montadas
        int usbCount = countUsbDrives();
        if (usb1Wrap != null) usb1Wrap.setVisibility(usbCount >= 1 ? View.VISIBLE : View.GONE);
        if (usb2Wrap != null) usb2Wrap.setVisibility(usbCount >= 2 ? View.VISIBLE : View.GONE);
        if (usbDivider != null) usbDivider.setVisibility(usbCount >= 1 ? View.VISIBLE : View.GONE);

        // Campana: solo visible cuando hay notificaciones sin leer del celular
        int unread = PhoneBridgeStore.unreadCount();
        if (bellWrap != null) {
            bellWrap.setVisibility(unread > 0 ? View.VISIBLE : View.GONE);
            if (tvBellCount != null) tvBellCount.setText(String.valueOf(Math.min(unread, 99)));
        }

        // Batería del celular: solo visible cuando Kazevel Air reporta estado por SPP
        PhoneBridgeStore.PhoneState ps = PhoneBridgeStore.state();
        if (phoneBatWrap != null) {
            boolean showBat = ps != null && ps.battery >= 0 && !SppRemoteService.connectedDeviceName().isEmpty();
            phoneBatWrap.setVisibility(showBat ? View.VISIBLE : View.GONE);
            if (showBat && tvPhoneBat != null) {
                tvPhoneBat.setText(ps.battery + "%");
                int col = ps.charging ? 0xFF10B981 : (ps.battery <= 15 ? 0xFFEF4444 : active);
                tvPhoneBat.setTextColor(col);
                if (ivPhoneBat != null) ivPhoneBat.setColorFilter(col);
            }
        }

        // Bluetooth: solo visible cuando está encendido
        boolean btOn = isBtEnabled();
        boolean sppConn = !SppRemoteService.connectedDeviceName().isEmpty();
        if (ivBt != null && ivBt.getParent() instanceof View) {
            ((View) ivBt.getParent()).setVisibility(btOn ? View.VISIBLE : View.GONE);
            ivBt.setColorFilter(sppConn ? 0xFF10B981 : active);
        }
        if (sppDotBar != null) sppDotBar.setVisibility(btOn && sppConn ? View.VISIBLE : View.GONE);
        if (sppDotPill != null) sppDotPill.setVisibility(sppConn ? View.VISIBLE : View.GONE);

        // Wi-Fi: solo visible cuando está conectado
        boolean wifiOn = isWifiConnected();
        if (ivWifi != null) {
            ivWifi.setVisibility(wifiOn ? View.VISIBLE : View.GONE);
            ivWifi.setColorFilter(active);
        }

        // GPS: solo visible cuando está activado
        boolean gpsOn = isGpsEnabled();
        if (ivGps != null) {
            ivGps.setVisibility(gpsOn ? View.VISIBLE : View.GONE);
            ivGps.setColorFilter(active);
        }
    }

    @Override
    public void onBridgeStateChanged() {
        refreshIndicators();
    }

    @Override
    public void onNewNotification(PhoneBridgeStore.PhoneNotif notif) {
        refreshIndicators();
    }

    private View makeDot(int color) {
        View d = new View(ctx);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        d.setBackground(g);
        d.setVisibility(View.GONE);
        return d;
    }

    private int countUsbDrives() {
        int count = 0;
        File[] list = new File("/storage").listFiles();
        if (list != null) {
            for (File f : list) {
                String n = f.getName();
                if (f.isDirectory() && !"emulated".equals(n) && !"self".equals(n)
                        && f.list() != null && f.list().length > 0) {
                    count++;
                    if (count >= 2) break;
                }
            }
        }
        return count;
    }

    private boolean isGpsEnabled() {
        try {
            LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
            return lm != null && lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isBtEnabled() {
        try {
            BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
            return ba != null && ba.isEnabled();
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isWifiConnected() {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            NetworkInfo ni = cm.getNetworkInfo(ConnectivityManager.TYPE_WIFI);
            return ni != null && ni.isConnected();
        } catch (Exception e) {
            return false;
        }
    }

    private void openHome() {
        try {
            ctx.startActivity(new Intent(ctx, WebHomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException ignored) { }
    }

    private void doBack() {
        if (!EditionCapabilities.hasAccessibility(ctx)) {
            Toast.makeText(ctx, "Función Atrás disponible en Kazevel OS Full", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!NavAccessibilityService.back()) {
            Toast.makeText(ctx, "Activa Accesibilidad de Kazevel OS para usar Atrás", Toast.LENGTH_SHORT).show();
        }
    }

    private void doRecents() {
        if (EditionCapabilities.hasAccessibility(ctx) && NavAccessibilityService.recents()) {
            return;
        }
        // Respaldo para radios Android 8/9 cuando Accesibilidad aún no está activa
        try {
            Intent i = new Intent();
            i.setComponent(new ComponentName(
                    "com.android.systemui", "com.android.systemui.recents.RecentsActivity"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            ctx.startActivity(i);
            return;
        } catch (Exception ignored) { }

        if (!EditionCapabilities.hasAccessibility(ctx)) {
            Toast.makeText(ctx, "Función Recientes disponible en Kazevel OS Full", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(ctx, "Activa Accesibilidad de Kazevel OS para abrir apps recientes", Toast.LENGTH_LONG).show();
        openSafe(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    private boolean openSafe(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
