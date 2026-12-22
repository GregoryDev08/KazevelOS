package com.gresoft.carlauncher;

import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Barra superior universal de estado y navegacion (reemplaza la barra ocultable de fabrica).
 * Funciona en pantalla completa sobre TODAS las apps y puede plegarse a una pildora discreta
 * con la hora siempre visible.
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
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat clockFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());

    private LinearLayout barView;
    private LinearLayout pillView;
    private TextView clockBar, clockPill;
    private TextView usbIcon, gpsIcon, btIcon, wifiIcon, volChip;

    private boolean barAttached;
    private boolean pillAttached;
    private boolean collapsed;
    private boolean receiversOn;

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
        collapsed = c.getSharedPreferences("topbar", Context.MODE_PRIVATE).getBoolean("collapsed", false);
    }

    private int px(float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    void syncState() {
        LauncherPrefs prefs = new LauncherPrefs(ctx);
        int mode = prefs.topBarMode();
        boolean shouldShow = Settings.canDrawOverlays(ctx)
                && (mode == LauncherPrefs.TOPBAR_ALWAYS
                || (mode == LauncherPrefs.TOPBAR_OUTSIDE && !GreSoftApp.launcherVisible()));

        if (!shouldShow) {
            detachAll();
            stopWatching();
            return;
        }
        startWatching();
        if (collapsed) {
            detachBar();
            attachPill();
        } else {
            detachPill();
            attachBar();
        }
        refreshIndicators();
    }

    private void setCollapsed(boolean value) {
        collapsed = value;
        ctx.getSharedPreferences("topbar", Context.MODE_PRIVATE).edit().putBoolean("collapsed", value).apply();
        syncState();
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
    public void onVolumeEvent(int vol, int max, boolean muted, boolean fromSystemBar) {
        updateVolText(vol, muted);
    }

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private void attachBar() {
        if (barAttached) return;
        if (barView == null) buildBar();
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                px(38),
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        try {
            wm.addView(barView, lp);
            barAttached = true;
        } catch (RuntimeException ignored) { }
    }

    private void detachBar() {
        if (!barAttached || barView == null) return;
        barAttached = false;
        try {
            wm.removeView(barView);
        } catch (RuntimeException ignored) { }
    }

    private void attachPill() {
        if (pillAttached) return;
        if (pillView == null) buildPill();
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                px(30),
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        try {
            wm.addView(pillView, lp);
            pillAttached = true;
        } catch (RuntimeException ignored) { }
    }

    private void detachPill() {
        if (!pillAttached || pillView == null) return;
        pillAttached = false;
        try {
            wm.removeView(pillView);
        } catch (RuntimeException ignored) { }
    }

    private void detachAll() {
        detachBar();
        detachPill();
    }

    private void buildBar() {
        barView = new LinearLayout(ctx);
        barView.setOrientation(LinearLayout.HORIZONTAL);
        barView.setGravity(Gravity.CENTER_VERTICAL);
        barView.setPadding(px(10), 0, px(10), 0);

        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xE8070B16, 0xCC0D1326});
        bg.setStroke(px(1), 0x3322D3EE);
        barView.setBackground(bg);

        // Izquierda: Inicio, Recientes, Plegar, USB
        barView.addView(navBtn("⌂", 18, v -> openHome()));
        barView.addView(navBtn("▢", 14.5f, v -> doRecents()));
        barView.addView(navBtn("⌃", 17, v -> setCollapsed(true)));

        usbIcon = statusChip("USB", 10.5f, v -> {
            Intent i = new Intent(ctx, PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        });
        barView.addView(usbIcon);

        // Centro: Hora siempre visible
        View leftFlex = new View(ctx);
        barView.addView(leftFlex, new LinearLayout.LayoutParams(0, 1, 1f));

        clockBar = label("00:00", 16.5f, true, Color.WHITE);
        clockBar.setPadding(px(10), 0, px(10), 0);
        clockBar.setOnClickListener(v -> openHome());
        barView.addView(clockBar);

        View rightFlex = new View(ctx);
        barView.addView(rightFlex, new LinearLayout.LayoutParams(0, 1, 1f));

        // Derecha: GPS, BT (verde si SPP conectado), Wi-Fi, Volumen (abre dial rotativo), Mic, Atras
        gpsIcon = statusChip("GPS", 10.5f, v -> openSafe(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        barView.addView(gpsIcon);

        btIcon = statusChip("BT", 11f, v ->
                ctx.startActivity(new Intent(ctx, BtMusicActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        btIcon.setOnLongClickListener(v -> {
            openSafe(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
            return true;
        });
        barView.addView(btIcon);

        wifiIcon = statusChip("Wi-Fi", 10.5f, v -> openSafe(new Intent(Settings.ACTION_WIFI_SETTINGS)));
        barView.addView(wifiIcon);

        volChip = statusChip("♪ --", 11f, v -> VolumeHud.showNow(ctx));
        barView.addView(volChip);

        barView.addView(navBtn("🎙", 14.5f, v -> openVoice()));
        barView.addView(navBtn("↩", 17, v -> doBack()));
    }

    private void buildPill() {
        pillView = new LinearLayout(ctx);
        pillView.setOrientation(LinearLayout.HORIZONTAL);
        pillView.setGravity(Gravity.CENTER);
        pillView.setPadding(px(14), 0, px(14), 0);

        GradientDrawable g = new GradientDrawable();
        g.setColor(0xD9070B16);
        g.setCornerRadii(new float[]{0, 0, 0, 0, px(16), px(16), px(16), px(16)});
        g.setStroke(px(1), 0x6622D3EE);
        pillView.setBackground(g);

        clockPill = label("00:00  ⌄", 13, true, Color.WHITE);
        pillView.addView(clockPill);
        pillView.setOnClickListener(v -> setCollapsed(false));
    }

    private void refreshIndicators() {
        String now = clockFmt.format(new Date());
        if (clockBar != null) clockBar.setText(now);
        if (clockPill != null) clockPill.setText(now + "  ⌄");

        if (usbIcon != null) {
            boolean usb = hasUsbMounted();
            paintChip(usbIcon, usb, 0xFF38BDF8);
            usbIcon.setText(usb ? "USB ●" : "USB");
        }
        if (gpsIcon != null) {
            boolean gpsOn = isGpsEnabled();
            paintChip(gpsIcon, gpsOn, 0xFF22D3EE);
        }
        if (btIcon != null) {
            boolean btOn = isBtEnabled();
            boolean sppConn = !SppRemoteService.connectedDeviceName().isEmpty();
            paintChip(btIcon, btOn, sppConn ? 0xFF10B981 : 0xFF60A5FA);
            btIcon.setText(sppConn ? "BT ●" : "BT");
        }
        if (wifiIcon != null) {
            boolean wifi = isWifiConnected();
            paintChip(wifiIcon, wifi, 0xFF10B981);
        }
        if (volChip != null) {
            McuAudio mcu = McuAudio.get(ctx);
            updateVolText(mcu.getVolume(), mcu.isMuted());
        }
    }

    private void updateVolText(int vol, boolean muted) {
        if (volChip == null) return;
        volChip.setText(muted || vol <= 0 ? "MUTE" : ("VOL " + vol));
        paintChip(volChip, !(muted || vol <= 0), muted ? 0xFFEF4444 : 0xFFEC4899);
    }

    private void paintChip(TextView tv, boolean active, int accent) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(10));
        g.setColor(active ? ((accent & 0x00FFFFFF) | 0x33000000) : 0x18FFFFFF);
        g.setStroke(px(1), active ? accent : 0x33FFFFFF);
        tv.setBackground(g);
        tv.setTextColor(active ? Color.WHITE : 0x88CBD5E1);
    }

    private boolean hasUsbMounted() {
        File storage = new File("/storage");
        File[] list = storage.listFiles();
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

    private void openVoice() {
        Intent i = new Intent(Intent.ACTION_VOICE_COMMAND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!openSafe(i)) {
            openSafe(new Intent("android.speech.action.WEB_SEARCH").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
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

    private TextView navBtn(String glyph, float sp, View.OnClickListener l) {
        TextView t = label(glyph, sp, true, Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(8), 0, px(8), 0);
        t.setOnClickListener(l);
        t.setLayoutParams(new LinearLayout.LayoutParams(-2, px(34)));
        return t;
    }

    private TextView statusChip(String text, float sp, View.OnClickListener l) {
        TextView t = label(text, sp, true, Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(7), px(2), px(7), px(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, px(24));
        lp.setMargins(px(3), 0, px(3), 0);
        t.setLayoutParams(lp);
        t.setOnClickListener(l);
        return t;
    }

    private TextView label(String text, float sp, boolean bold, int color) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
}
