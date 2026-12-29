package com.gresoft.carlauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Dial rotativo flotante multifuncion de volumen estilo Liquid Glass:
 * - Cierre inmediato y seguro (toque fuera, boton X o auto-cierre 3.2 s garantizado).
 * - Nunca reinicia su temporizador por sus propias escrituras al MCU.
 * - Mute/Unmute real por hardware (PARAM_MUTE = 1), selector de fuente y atajo AMP externo.
 */
final class VolumeHud implements McuAudio.VolumeListener {

    private static final long AUTO_HIDE_MS = 3200L;
    private static VolumeHud instance;

    static synchronized VolumeHud get(Context c) {
        if (instance == null) instance = new VolumeHud(c.getApplicationContext());
        return instance;
    }

    static void start(Context c) {
        get(c).ensureRegistered();
    }

    static void showNow(Context c) {
        VolumeHud h = get(c);
        h.ensureRegistered();
        McuAudio mcu = McuAudio.get(c);
        h.present(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted(), true);
    }

    static void dismissIfOpen() {
        if (instance != null) instance.dismissNow();
    }

    private final Context ctx;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final McuAudio mcu;

    private boolean registered;
    private boolean attached;
    private boolean dragging;

    private LinearLayout root;
    private RotaryDial dial;
    private TextView sourceBadge;
    private TextView ampBtn;
    private final TextView[] srcChips = new TextView[4];
    private final String[] srcKeys = {
            LauncherPrefs.FSRC_BT, LauncherPrefs.FSRC_LOCAL,
            LauncherPrefs.FSRC_RADIO, LauncherPrefs.FSRC_APP
    };

    private int shownVol = 0;
    private int shownMax = 40;
    private boolean shownMuted;
    private long lastSelfActionMs;

    private final Runnable hideTask = this::dismissNow;

    private final BroadcastReceiver sysVolReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!new LauncherPrefs(ctx).volumeHudEnabled()) return;
            if (dragging || (System.currentTimeMillis() - lastSelfActionMs) < 500L) return;
            int v = mcu.getVolume();
            int mx = mcu.getMaxVolume();
            boolean muted = mcu.isMuted();
            if (v != shownVol || muted != shownMuted) {
                present(v, mx, muted, true);
            }
        }
    };

    private VolumeHud(Context c) {
        ctx = c;
        wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        mcu = McuAudio.get(c);
    }

    private void ensureRegistered() {
        if (registered) return;
        registered = true;
        shownVol = mcu.getVolume();
        shownMax = mcu.getMaxVolume();
        shownMuted = mcu.isMuted();
        mcu.addVolumeListener(this);
        try {
            ctx.registerReceiver(sysVolReceiver, new IntentFilter("android.media.VOLUME_CHANGED_ACTION"));
        } catch (RuntimeException ignored) { }
    }

    @Override
    public void onVolumeEvent(int vol, int max, boolean muted, boolean fromExternal) {
        if (!new LauncherPrefs(ctx).volumeHudEnabled()) return;
        if (dragging) return;
        // Ignorar completamente ecos de nuestras propias acciones para que el HUD se cierre solo siempre
        if (!fromExternal) {
            shownVol = Math.max(0, vol);
            shownMax = Math.max(1, max);
            shownMuted = muted;
            if (attached && dial != null) dial.invalidate();
            return;
        }
        if ((System.currentTimeMillis() - lastSelfActionMs) < 450L) return;
        present(vol, max, muted, true);
    }

    private int px(float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    private void present(int vol, int max, boolean muted, boolean resetTimer) {
        shownVol = Math.max(0, vol);
        shownMax = Math.max(1, max);
        shownMuted = muted;

        if (!Settings.canDrawOverlays(ctx)) return;
        if (root == null) buildView();
        styleGlassCard();

        if (!attached) {
            int type = Build.VERSION.SDK_INT >= 26
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.CENTER;
            try {
                wm.addView(root, lp);
                attached = true;
            } catch (RuntimeException e) {
                // Si por alguna razon quedo una instancia colgada, intentamos limpiarla
                try {
                    wm.removeViewImmediate(root);
                    wm.addView(root, lp);
                    attached = true;
                } catch (RuntimeException ignored) {
                    return;
                }
            }
        }
        refreshUi();
        if (resetTimer) scheduleHide();
    }

    private void scheduleHide() {
        main.removeCallbacks(hideTask);
        if (!dragging) main.postDelayed(hideTask, AUTO_HIDE_MS);
    }

    void dismissNow() {
        main.removeCallbacks(hideTask);
        dragging = false;
        if (root == null) {
            attached = false;
            return;
        }
        if (!attached) return;
        attached = false;
        try {
            wm.removeViewImmediate(root);
        } catch (RuntimeException e) {
            try {
                wm.removeView(root);
            } catch (RuntimeException ignored) { }
        }
    }

    private void styleGlassCard() {
        if (root == null) return;
        int accent = UiPalette.accent;
        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xE80A1020, 0xEC111827});
        base.setCornerRadius(px(28));
        base.setStroke(px(1.5f), (accent & 0x00FFFFFF) | 0xAA000000);

        GradientDrawable sheen = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x30FFFFFF, 0x06FFFFFF, 0x00000000});
        sheen.setCornerRadius(px(28));

        LayerDrawable ld = new LayerDrawable(new android.graphics.drawable.Drawable[]{base, sheen});
        ld.setLayerInset(1, px(1), px(1), px(1), px(18));
        root.setBackground(ld);
    }

    private void buildView() {
        root = new LinearLayout(ctx) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                if (ev.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                    dismissNow();
                    return true;
                }
                return super.dispatchTouchEvent(ev);
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(px(20), px(14), px(20), px(16));

        // Cabecera: fuente activa + boton cerrar X grande y fiable
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        sourceBadge = makeText("AUDIO", 12, true, 0xFFE2E8F0);
        sourceBadge.setPadding(px(11), px(5), px(11), px(5));
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setCornerRadius(px(14));
        sbBg.setColor(0x28FFFFFF);
        sbBg.setStroke(px(1), 0x44FFFFFF);
        sourceBadge.setBackground(sbBg);
        header.addView(sourceBadge);

        header.addView(new View(ctx), new LinearLayout.LayoutParams(px(64), 1, 1f));

        TextView close = makeText("✕", 18, true, Color.WHITE);
        close.setGravity(Gravity.CENTER);
        GradientDrawable cbBg = new GradientDrawable();
        cbBg.setShape(GradientDrawable.OVAL);
        cbBg.setColor(0x26FFFFFF);
        close.setBackground(cbBg);
        close.setOnClickListener(v -> dismissNow());
        header.addView(close, new LinearLayout.LayoutParams(px(38), px(38)));
        root.addView(header, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, -2));

        // Zona central: [-]  |  Dial rotativo 270°  |  [+]
        LinearLayout dialRow = new LinearLayout(ctx);
        dialRow.setOrientation(LinearLayout.HORIZONTAL);
        dialRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams drLp = new LinearLayout.LayoutParams(-2, -2);
        drLp.setMargins(0, px(8), 0, px(8));

        dialRow.addView(stepCircle("−", 0xFF38BDF8, v -> {
            step(-1);
            scheduleHide();
        }), new LinearLayout.LayoutParams(px(52), px(52)));

        dial = new RotaryDial(ctx);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(px(184), px(184));
        dLp.setMargins(px(12), 0, px(12), 0);
        dialRow.addView(dial, dLp);

        dialRow.addView(stepCircle("+", 0xFFEC4899, v -> {
            step(1);
            scheduleHide();
        }), new LinearLayout.LayoutParams(px(52), px(52)));
        root.addView(dialRow, drLp);

        // Fuentes rapidas
        LinearLayout srcRow = new LinearLayout(ctx);
        srcRow.setOrientation(LinearLayout.HORIZONTAL);
        srcRow.setGravity(Gravity.CENTER);
        String[] labels = {"BT", "Local", "Radio", "App"};
        for (int i = 0; i < 4; i++) {
            final String key = srcKeys[i];
            TextView chip = makeText(labels[i], 12.5f, true, Color.WHITE);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(px(14), px(7), px(14), px(7));
            chip.setOnClickListener(v -> {
                lastSelfActionMs = System.currentTimeMillis();
                NowPlaying.get(ctx).switchToFloatingSource(key);
                refreshUi();
                scheduleHide();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, px(36));
            lp.setMargins(px(4), 0, px(4), 0);
            srcChips[i] = chip;
            srcRow.addView(chip, lp);
        }
        root.addView(srcRow);

        // Atajo discreto AMP externo
        ampBtn = makeText("", 12.5f, true, Color.WHITE);
        ampBtn.setGravity(Gravity.CENTER);
        ampBtn.setPadding(px(16), px(7), px(16), px(7));
        ampBtn.setOnClickListener(v -> {
            lastSelfActionMs = System.currentTimeMillis();
            boolean nowOn = mcu.toggleExternalAmp();
            refreshUi();
            Toast.makeText(ctx, nowOn ? "Amplificador externo ACTIVADO" : "Amplificador externo APAGADO",
                    Toast.LENGTH_SHORT).show();
            scheduleHide();
        });
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-2, px(36));
        aLp.topMargin = px(10);
        root.addView(ampBtn, aLp);
    }

    private void step(int delta) {
        lastSelfActionMs = System.currentTimeMillis();
        shownVol = mcu.stepVolume(delta);
        shownMax = mcu.getMaxVolume();
        shownMuted = mcu.isMuted();
        refreshUi();
    }

    private void setExact(int val) {
        lastSelfActionMs = System.currentTimeMillis();
        shownVol = mcu.setVolume(val);
        shownMax = mcu.getMaxVolume();
        shownMuted = val <= 0;
        refreshUi();
    }

    private void refreshUi() {
        if (root == null) return;
        dial.invalidate();

        NowPlaying np = NowPlaying.get(ctx);
        String activeSrc = np.activeFloatingSource();
        String hwTag = mcu.isMcuAvailable() ? "MCU" : "AUDIO";
        sourceBadge.setText(hwTag + " · " + LauncherPrefs.floatingSourceLabel(activeSrc).toUpperCase());

        int accent = UiPalette.accent;
        for (int i = 0; i < srcChips.length; i++) {
            boolean sel = srcKeys[i].equals(activeSrc);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(px(18));
            g.setColor(sel ? ((accent & 0x00FFFFFF) | 0xCC000000) : 0x1EFFFFFF);
            g.setStroke(px(1), sel ? 0xDDFFFFFF : 0x33FFFFFF);
            srcChips[i].setBackground(g);
            srcChips[i].setTextColor(sel ? Color.WHITE : 0xCCFFFFFF);
        }

        boolean ampOn = mcu.isExternalAmpOn();
        ampBtn.setText(ampOn ? "AMP EXTERNO · ON" : "AMP EXTERNO · OFF");
        GradientDrawable ag = new GradientDrawable();
        ag.setCornerRadius(px(18));
        ag.setColor(ampOn ? 0x4010B981 : 0x2264748B);
        ag.setStroke(px(1.2f), ampOn ? 0xFF10B981 : 0x6694A3B8);
        ampBtn.setBackground(ag);
        ampBtn.setTextColor(ampOn ? 0xFF6EE7B7 : 0xFFCBD5E1);
    }

    private TextView makeText(String s, float sp, boolean bold, int color) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView stepCircle(String sym, int accent, View.OnClickListener l) {
        TextView t = makeText(sym, 24, true, Color.WHITE);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor((accent & 0x00FFFFFF) | 0x2E000000);
        g.setStroke(px(1.5f), accent);
        t.setBackground(g);
        t.setOnClickListener(l);
        return t;
    }

    private final class RotaryDial extends View {

        private static final float START = 135f;
        private static final float SWEEP = 270f;

        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sub = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private float lastW = -1;
        private long lastTxMs;

        RotaryDial(Context c) {
            super(c);
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeCap(Paint.Cap.ROUND);
            track.setColor(0x2EFFFFFF);

            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeCap(Paint.Cap.ROUND);

            tick.setStyle(Paint.Style.STROKE);
            tick.setStrokeCap(Paint.Cap.ROUND);

            knob.setColor(Color.WHITE);

            num.setTextAlign(Paint.Align.CENTER);
            num.setTypeface(Typeface.DEFAULT_BOLD);
            sub.setTextAlign(Paint.Align.CENTER);
            sub.setTypeface(Typeface.DEFAULT_BOLD);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) * 0.40f;
            float stroke = r * 0.17f;

            if (w != lastW) {
                lastW = w;
                arc.setShader(new SweepGradient(cx, cy,
                        new int[]{0xFF22D3EE, 0xFF818CF8, 0xFFEC4899, 0xFFF59E0B, 0xFF22D3EE},
                        null));
            }

            float f = shownMuted ? 0f : Math.max(0f, Math.min(1f, shownVol / (float) Math.max(1, shownMax)));
            int ticks = 24;
            for (int i = 0; i <= ticks; i++) {
                float tf = i / (float) ticks;
                double ang = Math.toRadians(START + SWEEP * tf);
                float rIn = r + stroke * 0.72f;
                float rOut = rIn + (i % 6 == 0 ? stroke * 0.45f : stroke * 0.25f);
                tick.setStrokeWidth(i % 6 == 0 ? 3f : 2f);
                tick.setColor(tf <= f && !shownMuted ? 0xFF67E8F9 : 0x2EFFFFFF);
                c.drawLine(cx + (float) Math.cos(ang) * rIn, cy + (float) Math.sin(ang) * rIn,
                        cx + (float) Math.cos(ang) * rOut, cy + (float) Math.sin(ang) * rOut, tick);
            }

            oval.set(cx - r, cy - r, cx + r, cy + r);
            track.setStrokeWidth(stroke);
            c.drawArc(oval, START, SWEEP, false, track);

            arc.setStrokeWidth(stroke);
            if (!shownMuted && f > 0.005f) {
                c.drawArc(oval, START, SWEEP * f, false, arc);
            }

            double ka = Math.toRadians(START + SWEEP * f);
            float kx = cx + (float) Math.cos(ka) * r;
            float ky = cy + (float) Math.sin(ka) * r;
            halo.setColor(shownMuted ? 0x44EF4444 : 0x6622D3EE);
            c.drawCircle(kx, ky, stroke * 0.9f, halo);
            c.drawCircle(kx, ky, stroke * 0.52f, knob);

            num.setTextSize(r * 0.68f);
            num.setColor(shownMuted ? 0xFFFCA5A5 : Color.WHITE);
            c.drawText(shownMuted ? "OFF" : String.valueOf(shownVol), cx, cy + r * 0.20f, num);

            sub.setTextSize(r * 0.20f);
            sub.setColor(shownMuted ? 0xFFEF4444 : 0xFF67E8F9);
            c.drawText(shownMuted ? "SILENCIO · TOCA" : ("DE " + shownMax + " · MUTE"), cx, cy + r * 0.52f, sub);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float dx = e.getX() - cx, dy = e.getY() - cy;
            double dist = Math.hypot(dx, dy);

            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    main.removeCallbacks(hideTask);
                    if (dist < Math.min(getWidth(), getHeight()) * 0.24f) {
                        lastSelfActionMs = System.currentTimeMillis();
                        mcu.toggleMute();
                        shownVol = mcu.getVolume();
                        shownMuted = mcu.isMuted();
                        refreshUi();
                        scheduleHide();
                        return true;
                    }
                    dragging = true;
                    updateFromAngle(dx, dy, true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging) updateFromAngle(dx, dy, false);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) {
                        updateFromAngle(dx, dy, true);
                        dragging = false;
                    }
                    scheduleHide();
                    return true;
                default:
                    return true;
            }
        }

        private void updateFromAngle(float dx, float dy, boolean forceSend) {
            double ang = Math.toDegrees(Math.atan2(dy, dx));
            double rel = ((ang - START) % 360 + 360) % 360;
            if (rel > SWEEP) {
                rel = rel - SWEEP < (360 - SWEEP) / 2 ? SWEEP : 0;
            }
            int target = (int) Math.round(rel / SWEEP * Math.max(1, shownMax));
            shownVol = Math.max(0, Math.min(shownMax, target));
            shownMuted = shownVol <= 0;
            invalidate();
            long now = System.currentTimeMillis();
            if (forceSend || now - lastTxMs >= 75L) {
                lastTxMs = now;
                setExact(shownVol);
            }
        }
    }
}
