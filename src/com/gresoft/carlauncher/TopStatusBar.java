package com.gresoft.carlauncher;

import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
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
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Barra superior minimalista estilo Liquid Glass (solo visible dentro de los 8 temas del launcher)
 * + Reloj flotante Liquid Glass arrastrable (solo hora grande cuando el usuario abre otras apps).
 */
final class TopStatusBar implements McuAudio.VolumeListener {

    private static TopStatusBar instance;

    static synchronized TopStatusBar get(Context c) {
        if (instance == null) instance = new TopStatusBar(c.getApplicationContext());
        return instance;
    }

    static void update(Context c) {
        get(c).syncState();
    }

    private final Context ctx;
    private final WindowManager wm;
    private final SharedPreferences store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat clockFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());

    private LinearLayout barHost;
    private LinearLayout barCapsule;
    private LinearLayout clockPill;
    private WindowManager.LayoutParams pillParams;

    private TextView clockBar, clockPillText, volText;
    private ImageView ivHome, ivBack, ivRecents, ivWifi, ivBt, ivGps, ivUsb, ivAmp, ivVol;
    private View sppDotBar, sppDotPill;

    private boolean barAttached;
    private boolean pillAttached;
    private boolean receiversOn;
    private int lastAccent;
    private boolean lastLightTheme;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refreshIndicators();
            main.postDelayed(this, 5000L);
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

    void syncState() {
        LauncherPrefs prefs = new LauncherPrefs(ctx);
        int mode = prefs.topBarMode();
        if (!Settings.canDrawOverlays(ctx) || mode == LauncherPrefs.TOPBAR_OFF) {
            detachAll();
            stopWatching();
            return;
        }
        startWatching();
        boolean inLauncher = GreSoftApp.launcherVisible();
        if (inLauncher) {
            detachPill();
            attachBar();
        } else if (mode == LauncherPrefs.TOPBAR_ALWAYS) {
            detachBar();
            attachPill();
        } else {
            detachAll();
        }
        refreshThemeStyle();
        refreshIndicators();
    }

    private void startWatching() {
        if (receiversOn) return;
        receiversOn = true;
        McuAudio.get(ctx).addVolumeListener(this);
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
        McuAudio.get(ctx).removeVolumeListener(this);
        main.removeCallbacks(tick);
        try {
            ctx.unregisterReceiver(sysReceiver);
        } catch (RuntimeException ignored) { }
    }

    @Override
    public void onVolumeEvent(int vol, int max, boolean muted, boolean fromExternal) {
        updateVolUi(vol, muted);
    }

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private void attachBar() {
        if (barAttached) return;
        if (barHost == null) buildBar();
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                Math.round(screenW * 0.96f),
                px(54),
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = px(5);
        try {
            wm.addView(barHost, lp);
            barAttached = true;
        } catch (RuntimeException ignored) { }
    }

    private void detachBar() {
        if (!barAttached || barHost == null) return;
        barAttached = false;
        try {
            wm.removeViewImmediate(barHost);
        } catch (RuntimeException e) {
            try { wm.removeView(barHost); } catch (RuntimeException ignored) { }
        }
    }

    private void attachPill() {
        if (pillAttached) return;
        if (clockPill == null) buildClockPill();
        pillParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                px(46),
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        pillParams.gravity = Gravity.TOP | Gravity.START;
        int defX = Math.max(px(16), (ctx.getResources().getDisplayMetrics().widthPixels - px(124)) / 2);
        pillParams.x = store.getInt("pill_x", defX);
        pillParams.y = store.getInt("pill_y", px(8));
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

    private void detachAll() {
        detachBar();
        detachPill();
    }

    /** Fondo Liquid Glass: relleno translucido, brillo superior especular y borde sutil en el acento del tema. */
    private Drawable liquidGlass(float radiusDp, int accent, boolean lightTheme) {
        int r = px(radiusDp);
        int fillTop = lightTheme ? 0xD2FFFFFF : 0xB80F172A;
        int fillBot = lightTheme ? 0xB8E2E8F0 : 0xCE070B14;
        int borderCol = lightTheme ? ((accent & 0x00FFFFFF) | 0x88000000) : ((accent & 0x00FFFFFF) | 0x99000000);

        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{fillTop, fillBot});
        base.setCornerRadius(r);
        base.setStroke(px(1.2f), borderCol);

        // Reflejo especular superior tipo vidrio liquido
        GradientDrawable specular = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{lightTheme ? 0x90FFFFFF : 0x38FFFFFF, 0x08FFFFFF, 0x00000000});
        specular.setCornerRadii(new float[]{r, r, r, r, r * 0.4f, r * 0.4f, r * 0.4f, r * 0.4f});

        LayerDrawable ld = new LayerDrawable(new Drawable[]{base, specular});
        ld.setLayerInset(1, px(2), px(1), px(2), px(16));
        return ld;
    }

    private void refreshThemeStyle() {
        String style = new LauncherPrefs(ctx).themeStyle();
        boolean light = ThemeConfig.STYLE_LUXURY.equals(style);
        int accent = UiPalette.accent;
        if (accent == lastAccent && light == lastLightTheme) return;
        lastAccent = accent;
        lastLightTheme = light;

        int fg = light ? 0xFF0F172A : 0xFFF8FAFC;
        if (barCapsule != null) barCapsule.setBackground(liquidGlass(26, accent, light));
        if (clockBar != null) clockBar.setTextColor(fg);
        if (ivHome != null) ivHome.setColorFilter(fg);
        if (ivBack != null) ivBack.setColorFilter(fg);
        if (ivRecents != null) ivRecents.setColorFilter(fg);
        if (volText != null) volText.setTextColor(fg);
        if (clockPill != null) clockPill.setBackground(liquidGlass(23, accent, false));
    }

    private void buildBar() {
        barHost = new LinearLayout(ctx);
        barHost.setOrientation(LinearLayout.HORIZONTAL);
        barHost.setGravity(Gravity.CENTER);

        barCapsule = new LinearLayout(ctx);
        barCapsule.setOrientation(LinearLayout.HORIZONTAL);
        barCapsule.setGravity(Gravity.CENTER_VERTICAL);
        barCapsule.setPadding(px(14), 0, px(16), 0);
        barHost.addView(barCapsule, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));

        // Izquierda: botones de navegacion grandes y minimalistas
        ivHome = iconBtn(R.drawable.tb_home, 46, 11, v -> openHome());
        ivBack = iconBtn(R.drawable.tb_back, 46, 11, v -> doBack());
        ivRecents = iconBtn(R.drawable.tb_recents, 46, 12, v -> doRecents());
        barCapsule.addView(ivHome);
        barCapsule.addView(ivBack);
        barCapsule.addView(ivRecents);

        // Separador flexible izquierdo
        barCapsule.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));

        // Centro: Reloj grande minimalista (toque abre Home / Calendario)
        clockBar = new TextView(ctx);
        clockBar.setTextSize(26f);
        clockBar.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        clockBar.setTextColor(Color.WHITE);
        clockBar.setIncludeFontPadding(false);
        clockBar.setLetterSpacing(0.04f);
        clockBar.setPadding(px(16), 0, px(16), 0);
        clockBar.setOnClickListener(v -> openHome());
        barCapsule.addView(clockBar);

        // Separador flexible derecho
        barCapsule.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));

        // Derecha: indicadores vectoriales limpios + AMP discreto + Volumen rotativo
        ivUsb = statusIcon(R.drawable.tb_usb, v ->
                ctx.startActivity(new Intent(ctx, PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        barCapsule.addView(ivUsb);

        ivGps = statusIcon(R.drawable.tb_gps, v -> openSafe(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        barCapsule.addView(ivGps);

        LinearLayout btWrap = new LinearLayout(ctx);
        btWrap.setOrientation(LinearLayout.HORIZONTAL);
        btWrap.setGravity(Gravity.CENTER_VERTICAL);
        btWrap.setPadding(px(6), 0, px(6), 0);
        ivBt = new ImageView(ctx);
        ivBt.setImageResource(R.drawable.tb_bt);
        ivBt.setScaleType(ImageView.ScaleType.FIT_CENTER);
        btWrap.addView(ivBt, new LinearLayout.LayoutParams(px(22), px(22)));
        sppDotBar = makeDot(0xFF10B981, 6);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(px(6), px(6));
        dotLp.leftMargin = px(2);
        btWrap.addView(sppDotBar, dotLp);
        btWrap.setOnClickListener(v ->
                ctx.startActivity(new Intent(ctx, BtMusicActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        btWrap.setOnLongClickListener(v -> {
            openSafe(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
            return true;
        });
        barCapsule.addView(btWrap, new LinearLayout.LayoutParams(-2, px(44)));

        ivWifi = statusIcon(R.drawable.tb_wifi, v -> openSafe(new Intent(Settings.ACTION_WIFI_SETTINGS)));
        barCapsule.addView(ivWifi);

        // Atajo discreto AMP externo
        ivAmp = statusIcon(R.drawable.tb_amp, v -> {
            boolean on = McuAudio.get(ctx).toggleExternalAmp();
            refreshIndicators();
            Toast.makeText(ctx, on ? "Amplificador externo ON" : "Amplificador externo OFF",
                    Toast.LENGTH_SHORT).show();
        });
        barCapsule.addView(ivAmp);

        // Boton Volumen que abre el dial rotativo
        LinearLayout volWrap = new LinearLayout(ctx);
        volWrap.setOrientation(LinearLayout.HORIZONTAL);
        volWrap.setGravity(Gravity.CENTER_VERTICAL);
        volWrap.setPadding(px(8), 0, px(6), 0);
        ivVol = new ImageView(ctx);
        ivVol.setImageResource(R.drawable.tb_vol);
        ivVol.setScaleType(ImageView.ScaleType.FIT_CENTER);
        volWrap.addView(ivVol, new LinearLayout.LayoutParams(px(22), px(22)));
        volText = new TextView(ctx);
        volText.setTextSize(14f);
        volText.setTypeface(Typeface.DEFAULT_BOLD);
        volText.setTextColor(Color.WHITE);
        volText.setPadding(px(4), 0, 0, 0);
        volWrap.addView(volText);
        volWrap.setOnClickListener(v -> VolumeHud.showNow(ctx));
        barCapsule.addView(volWrap, new LinearLayout.LayoutParams(-2, px(44)));

        lastAccent = -1;
        refreshThemeStyle();
    }

    /** Solo la hora grande flotante en estilo Liquid Glass sobre Waze / YouTube / Spotify / otras apps. */
    private void buildClockPill() {
        clockPill = new LinearLayout(ctx);
        clockPill.setOrientation(LinearLayout.HORIZONTAL);
        clockPill.setGravity(Gravity.CENTER);
        clockPill.setPadding(px(18), 0, px(18), 0);
        clockPill.setBackground(liquidGlass(23, UiPalette.accent, false));

        clockPillText = new TextView(ctx);
        clockPillText.setTextSize(26f);
        clockPillText.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        clockPillText.setTextColor(Color.WHITE);
        clockPillText.setIncludeFontPadding(false);
        clockPillText.setLetterSpacing(0.04f);
        clockPill.addView(clockPillText);

        sppDotPill = makeDot(0xFF10B981, 7);
        LinearLayout.LayoutParams lpDot = new LinearLayout.LayoutParams(px(7), px(7));
        lpDot.leftMargin = px(7);
        clockPill.addView(sppDotPill, lpDot);

        clockPill.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private int startX, startY;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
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
                        pillParams.x = Math.max(0, startX + (int) dx);
                        pillParams.y = Math.max(0, startY + (int) dy);
                        try {
                            wm.updateViewLayout(clockPill, pillParams);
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
        int dim = light ? 0x550F172A : 0x55FFFFFF;
        int active = light ? 0xFF0F172A : Color.WHITE;
        boolean sppConn = !SppRemoteService.connectedDeviceName().isEmpty();

        if (ivUsb != null) {
            boolean usb = hasUsbMounted();
            ivUsb.setVisibility(usb ? View.VISIBLE : View.GONE);
            ivUsb.setColorFilter(0xFF38BDF8);
        }
        if (ivGps != null) {
            ivGps.setColorFilter(isGpsEnabled() ? 0xFF22D3EE : dim);
        }
        if (ivBt != null) {
            ivBt.setColorFilter(sppConn ? 0xFF10B981 : (isBtEnabled() ? active : dim));
        }
        if (sppDotBar != null) sppDotBar.setVisibility(sppConn ? View.VISIBLE : View.GONE);
        if (sppDotPill != null) sppDotPill.setVisibility(sppConn ? View.VISIBLE : View.GONE);

        if (ivWifi != null) {
            ivWifi.setColorFilter(isWifiConnected() ? 0xFF10B981 : dim);
        }
        if (ivAmp != null) {
            boolean ampOn = McuAudio.get(ctx).isExternalAmpOn();
            ivAmp.setColorFilter(ampOn ? 0xFFFACC15 : dim);
        }
        McuAudio mcu = McuAudio.get(ctx);
        updateVolUi(mcu.getVolume(), mcu.isMuted());
    }

    private void updateVolUi(int vol, boolean muted) {
        if (ivVol == null || volText == null) return;
        boolean off = muted || vol <= 0;
        ivVol.setImageResource(off ? R.drawable.tb_mute : R.drawable.tb_vol);
        ivVol.setColorFilter(off ? 0xFFEF4444 : UiPalette.accent);
        volText.setText(off ? "MUTE" : String.valueOf(vol));
    }

    private ImageView iconBtn(int res, int sizeDp, int padDp, View.OnClickListener l) {
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(res);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(px(padDp), px(padDp), px(padDp), px(padDp));
        iv.setLayoutParams(new LinearLayout.LayoutParams(px(sizeDp), px(sizeDp)));
        iv.setOnClickListener(l);
        return iv;
    }

    private ImageView statusIcon(int res, View.OnClickListener l) {
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(res);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(px(10), px(10), px(10), px(10));
        iv.setLayoutParams(new LinearLayout.LayoutParams(px(42), px(42)));
        iv.setOnClickListener(l);
        return iv;
    }

    private View makeDot(int color, int dp) {
        View d = new View(ctx);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        d.setBackground(g);
        d.setVisibility(View.GONE);
        return d;
    }

    private boolean hasUsbMounted() {
        File[] list = new File("/storage").listFiles();
        if (list != null) {
            for (File f : list) {
                String n = f.getName();
                if (f.isDirectory() && !"emulated".equals(n) && !"self".equals(n)
                        && f.list() != null && f.list().length > 0) {
                    return true;
                }
            }
        }
        return false;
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
        if (!NavAccessibilityService.back()) {
            Toast.makeText(ctx, "Activa Accesibilidad de GreSoft para usar Atrás", Toast.LENGTH_SHORT).show();
        }
    }

    private void doRecents() {
        if (!NavAccessibilityService.recents()) {
            Toast.makeText(ctx, "Activa Accesibilidad de GreSoft para usar Recientes", Toast.LENGTH_SHORT).show();
        }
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
