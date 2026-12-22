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
 * Dial rotativo flotante multifuncion de volumen (reemplaza la barra lineal de fabrica):
 * - Aro neon arrastrable 270 grados (0..maxVol MCU real).
 * - Toque en el centro: Silenciar / Quitar silencio.
 * - Botones tactiles - / + de ajuste fino.
 * - Selector rapido de fuente (BT / Local / Radio / App).
 * - Atajo discreto AMP para encender/apagar el amplificador de potencia externo (external_amp_switch / ISystem).
 */
final class VolumeHud implements McuAudio.VolumeListener {

    private static final long AUTO_HIDE_MS = 3800L;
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

    private final Context ctx;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final McuAudio mcu;

    private boolean registered;
    private boolean attached;
    private boolean dragging;
    private boolean suppressSelf;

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

    private final Runnable hideTask = this::dismiss;

    private final BroadcastReceiver sysVolReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!new LauncherPrefs(ctx).volumeHudEnabled()) return;
            if (dragging || suppressSelf) return;
            int v = mcu.getVolume();
            int mx = mcu.getMaxVolume();
            boolean muted = mcu.isMuted();
            if (attached || v != shownVol || muted != shownMuted) {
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
    public void onVolumeEvent(int vol, int max, boolean muted, boolean fromSystemBar) {
        if (!new LauncherPrefs(ctx).volumeHudEnabled()) return;
        if (dragging) return;
        if (fromSystemBar || attached || vol != shownVol || muted != shownMuted) {
            present(vol, max, muted, true);
        }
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

        if (!attached) {
            int type = Build.VERSION.SDK_INT >= 26
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.CENTER;
            try {
                wm.addView(root, lp);
                attached = true;
                root.setAlpha(0f);
                root.setScaleX(0.9f);
                root.setScaleY(0.9f);
                root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start();
            } catch (RuntimeException e) {
                return;
            }
        }
        refreshUi();
        if (resetTimer) scheduleHide();
    }

    private void scheduleHide() {
        main.removeCallbacks(hideTask);
        if (!dragging) main.postDelayed(hideTask, AUTO_HIDE_MS);
    }

    void dismiss() {
        main.removeCallbacks(hideTask);
        if (!attached || root == null) return;
        attached = false;
        final LinearLayout v = root;
        v.animate().alpha(0f).scaleX(0.92f).scaleY(0.92f).setDuration(140)
                .withEndAction(() -> {
                    try {
                        wm.removeView(v);
                    } catch (RuntimeException ignored) { }
                }).start();
    }

    private void buildView() {
        root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(px(20), px(14), px(20), px(14));

        GradientDrawable card = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xF00B1124, 0xF0150A2B});
        card.setCornerRadius(px(28));
        card.setStroke(px(2), 0xBB22D3EE);
        root.setBackground(card);

        // Cabecera compacta: titulo + fuente activa + cerrar
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        sourceBadge = makeText("AUDIO", 11.5f, true, 0xFF67E8F9);
        sourceBadge.setPadding(px(10), px(4), px(10), px(4));
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setCornerRadius(px(12));
        sbBg.setColor(0x3322D3EE);
        sbBg.setStroke(px(1), 0x6622D3EE);
        sourceBadge.setBackground(sbBg);
        header.addView(sourceBadge);

        View sp = new View(ctx);
        header.addView(sp, new LinearLayout.LayoutParams(px(80), 1, 1f));

        TextView close = makeText("✕", 16, true, 0xCCFFFFFF);
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v -> dismiss());
        header.addView(close, new LinearLayout.LayoutParams(px(34), px(30)));
        root.addView(header, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, -2));

        // Zona central: boton [-]  |  Dial rotativo 270°  |  boton [+]
        LinearLayout dialRow = new LinearLayout(ctx);
        dialRow.setOrientation(LinearLayout.HORIZONTAL);
        dialRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams drLp = new LinearLayout.LayoutParams(-2, -2);
        drLp.setMargins(0, px(6), 0, px(6));

        TextView btnMinus = stepCircle("−", 0xFF38BDF8, v -> {
            step(-1);
            scheduleHide();
        });
        dialRow.addView(btnMinus, new LinearLayout.LayoutParams(px(48), px(48)));

        dial = new RotaryDial(ctx);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(px(176), px(176));
        dLp.setMargins(px(10), 0, px(10), 0);
        dialRow.addView(dial, dLp);

        TextView btnPlus = stepCircle("+", 0xFFEC4899, v -> {
            step(1);
            scheduleHide();
        });
        dialRow.addView(btnPlus, new LinearLayout.LayoutParams(px(48), px(48)));
        root.addView(dialRow, drLp);

        // Fila de fuentes rapidas (BT / Local / Radio / App)
        LinearLayout srcRow = new LinearLayout(ctx);
        srcRow.setOrientation(LinearLayout.HORIZONTAL);
        srcRow.setGravity(Gravity.CENTER);
        String[] labels = {"BT", "Local", "Radio", "App"};
        for (int i = 0; i < 4; i++) {
            final String key = srcKeys[i];
            TextView chip = makeText(labels[i], 12, true, Color.WHITE);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(px(12), px(6), px(12), px(6));
            chip.setOnClickListener(v -> {
                NowPlaying.get(ctx).switchToFloatingSource(key);
                refreshUi();
                scheduleHide();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, px(34));
            lp.setMargins(px(3), 0, px(3), 0);
            srcChips[i] = chip;
            srcRow.addView(chip, lp);
        }
        root.addView(srcRow);

        // Atajo discreto para amplificador de potencia externo (AMP ON / OFF)
        ampBtn = makeText("", 12, true, Color.WHITE);
        ampBtn.setGravity(Gravity.CENTER);
        ampBtn.setPadding(px(14), px(6), px(14), px(6));
        ampBtn.setOnClickListener(v -> {
            boolean nowOn = mcu.toggleExternalAmp();
            refreshUi();
            Toast.makeText(ctx, nowOn ? "Amplificador externo ACTIVADO" : "Amplificador externo APAGADO",
                    Toast.LENGTH_SHORT).show();
            scheduleHide();
        });
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-2, px(34));
        aLp.topMargin = px(8);
        root.addView(ampBtn, aLp);
    }

    private void step(int delta) {
        suppressSelf = true;
        shownVol = mcu.stepVolume(delta);
        shownMax = mcu.getMaxVolume();
        shownMuted = mcu.isMuted();
        suppressSelf = false;
        refreshUi();
    }

    private void setExact(int val) {
        suppressSelf = true;
        shownVol = mcu.setVolume(val);
        shownMax = mcu.getMaxVolume();
        shownMuted = mcu.isMuted();
        suppressSelf = false;
        refreshUi();
    }

    private void refreshUi() {
        if (root == null) return;
        dial.invalidate();

        NowPlaying np = NowPlaying.get(ctx);
        String activeSrc = np.activeFloatingSource();
        String hwTag = mcu.isMcuAvailable() ? "MCU" : "AUDIO";
        sourceBadge.setText(hwTag + " · " + LauncherPrefs.floatingSourceLabel(activeSrc).toUpperCase());

        for (int i = 0; i < srcChips.length; i++) {
            boolean sel = srcKeys[i].equals(activeSrc);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(px(16));
            g.setColor(sel ? 0xCCEC4899 : 0x22FFFFFF);
            g.setStroke(px(1), sel ? 0xFFFFFFFF : 0x44FFFFFF);
            srcChips[i].setBackground(g);
            srcChips[i].setTextColor(sel ? Color.WHITE : 0xCCFFFFFF);
        }

        boolean ampOn = mcu.isExternalAmpOn();
        ampBtn.setText(ampOn ? "⚡ AMP EXT: ON" : "⏻ AMP EXT: OFF");
        GradientDrawable ag = new GradientDrawable();
        ag.setCornerRadius(px(16));
        ag.setColor(ampOn ? 0x4410B981 : 0x2A64748B);
        ag.setStroke(px(1), ampOn ? 0xFF10B981 : 0x6694A3B8);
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
        TextView t = makeText(sym, 22, true, Color.WHITE);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor((accent & 0x00FFFFFF) | 0x33000000);
        g.setStroke(px(1.5f), accent);
        t.setBackground(g);
        t.setOnClickListener(l);
        return t;
    }

    /** Dial rotativo llamativo de 270° con degradado neon, ticks radiales y toque central para mute. */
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
            track.setColor(0x33FFFFFF);

            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeCap(Paint.Cap.ROUND);

            tick.setStyle(Paint.Style.STROKE);
            tick.setStrokeCap(Paint.Cap.ROUND);

            halo.setColor(0x5522D3EE);
            knob.setColor(Color.WHITE);

            num.setTextAlign(Paint.Align.CENTER);
            num.setTypeface(Typeface.DEFAULT_BOLD);
            num.setColor(Color.WHITE);

            sub.setTextAlign(Paint.Align.CENTER);
            sub.setTypeface(Typeface.DEFAULT_BOLD);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) * 0.41f;
            float stroke = r * 0.17f;

            if (w != lastW) {
                lastW = w;
                arc.setShader(new SweepGradient(cx, cy,
                        new int[]{0xFF22D3EE, 0xFF818CF8, 0xFFEC4899, 0xFFF59E0B, 0xFF22D3EE},
                        null));
            }

            // Marcas radiales de precision
            int ticks = 24;
            float f = shownMuted ? 0f : Math.max(0f, Math.min(1f, shownVol / (float) Math.max(1, shownMax)));
            for (int i = 0; i <= ticks; i++) {
                float tf = i / (float) ticks;
                double ang = Math.toRadians(START + SWEEP * tf);
                float rIn = r + stroke * 0.72f;
                float rOut = rIn + (i % 6 == 0 ? stroke * 0.48f : stroke * 0.28f);
                tick.setStrokeWidth(i % 6 == 0 ? 3f : 2f);
                tick.setColor(tf <= f && !shownMuted ? 0xFF67E8F9 : 0x33FFFFFF);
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

            // Perilla luminosa en la punta del arco
            double ka = Math.toRadians(START + SWEEP * f);
            float kx = cx + (float) Math.cos(ka) * r;
            float ky = cy + (float) Math.sin(ka) * r;
            halo.setColor(shownMuted ? 0x44EF4444 : 0x66EC4899);
            c.drawCircle(kx, ky, stroke * 0.95f, halo);
            c.drawCircle(kx, ky, stroke * 0.55f, knob);

            // Centro tactil (Mute / Unmute)
            num.setTextSize(r * 0.68f);
            num.setColor(shownMuted ? 0xFFFCA5A5 : Color.WHITE);
            c.drawText(shownMuted ? "🔇" : String.valueOf(shownVol), cx, cy + r * 0.20f, num);

            sub.setTextSize(r * 0.21f);
            sub.setColor(shownMuted ? 0xFFEF4444 : 0xFF67E8F9);
            c.drawText(shownMuted ? "SILENCIO" : ("DE " + shownMax + " · MUTE"), cx, cy + r * 0.52f, sub);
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
                        suppressSelf = true;
                        mcu.toggleMute();
                        shownVol = mcu.getVolume();
                        shownMuted = mcu.isMuted();
                        suppressSelf = false;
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
