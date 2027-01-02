package com.kazevel.os;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * Velocimetro universal con 6 estilos dibujados en Canvas puro (sin librerias ni bitmaps):
 * DIAL, NEEDLE, DIGITAL, BAR, GRADIENT y SPL_RING (Car Audio).
 *
 * - Deslizar horizontalmente SOLO sobre este widget cambia al estilo anterior/siguiente.
 * - Mantener pulsado abre el selector rapido (estilo, unidad km/h o mph, escala maxima).
 * - El estilo se guarda por tema en LauncherPrefs.
 */
final class SpeedometerView extends View {

    enum Style {
        DIAL("dial", "Esfera Cristal"),
        NEEDLE("needle", "Aguja Clásica"),
        DIGITAL("digital", "HUD Digital"),
        BAR("bar", "Shift Lights"),
        GRADIENT("gradient", "Arco Minimal"),
        SPL_RING("spl_ring", "Anillo Audio SPL");

        final String id;
        final String label;

        Style(String id, String label) {
            this.id = id;
            this.label = label;
        }

        static Style fromId(String id) {
            if (id != null) {
                for (Style s : values()) {
                    if (s.id.equals(id)) return s;
                }
            }
            return DIAL;
        }

        Style next() {
            Style[] v = values();
            return v[(ordinal() + 1) % v.length];
        }

        Style prev() {
            Style[] v = values();
            return v[(ordinal() - 1 + v.length) % v.length];
        }
    }

    private static final float START_DEG = 140f;
    private static final float SWEEP_DEG = 260f;
    private static final int GLOW_LAYERS = 6;
    private static final int BAR_SEGMENTS = 18;
    private static final int GRAD_TICKS = 36;
    private static final float KMH_TO_MPH = 0.621371f;

    private final LauncherPrefs prefs;
    private String themeId;
    private Style style = Style.DIAL;
    private boolean lightMode;
    private boolean compact;
    private boolean swipeEnabled = true;
    private int accent = 0xFF22D3EE;
    private int secondaryAccent = 0xFF38BDF8;
    private int maxSpeedOverride = -1;
    private String unitOverride = null;
    private float redlineFraction = 0.85f;

    private float targetKmh;
    private float shownKmh;
    private float audioLevel;
    private float shownAudio;

    private final Paint pArc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pTick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pNeedle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pPill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final RectF outerBox = new RectF();
    private final RectF segRect = new RectF();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private float badgeAlpha;
    private boolean badgeVisible;
    private final Runnable fadeBadge = () -> {
        badgeVisible = false;
        postInvalidateOnAnimation();
    };

    private float downX, downY;
    private boolean swiped;
    private boolean longPressed;
    private final int touchSlop;
    private final Runnable longPressTask = () -> {
        longPressed = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        showQuickPicker();
    };

    SpeedometerView(Context context, String themeId) {
        super(context);
        this.prefs = new LauncherPrefs(context);
        this.themeId = themeId != null ? themeId : ThemeConfig.STYLE_CLASSIC;
        this.style = Style.fromId(prefs.gaugeStyle(this.themeId));
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        pArc.setStyle(Paint.Style.STROKE);
        pArc.setStrokeCap(Paint.Cap.ROUND);
        pTick.setStyle(Paint.Style.STROKE);
        pTick.setStrokeCap(Paint.Cap.ROUND);
        pNeedle.setStyle(Paint.Style.STROKE);
        pNeedle.setStrokeCap(Paint.Cap.ROUND);
        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        pPill.setStyle(Paint.Style.FILL);
        setClickable(true);
    }

    void bindTheme(String themeId, Style defaultStyle, int accentColor, int secondaryColor, boolean light) {
        this.themeId = themeId != null ? themeId : ThemeConfig.STYLE_CLASSIC;
        String saved = prefs.gaugeStyle(this.themeId);
        this.style = saved != null ? Style.fromId(saved) : defaultStyle;
        this.accent = accentColor;
        this.secondaryAccent = secondaryColor;
        this.lightMode = light;
        invalidate();
    }

    void setStyle(Style s, boolean persist, boolean flashBadge) {
        if (s == null) return;
        this.style = s;
        if (persist) prefs.setGaugeStyle(themeId, s.id);
        if (flashBadge) showStyleBadge();
        invalidate();
    }

    Style style() {
        return style;
    }

    void setAccent(int accentColor, int secondaryColor) {
        this.accent = accentColor;
        this.secondaryAccent = secondaryColor;
        invalidate();
    }

    void setLightMode(boolean light) {
        this.lightMode = light;
        invalidate();
    }

    void setCompact(boolean compact) {
        this.compact = compact;
        invalidate();
    }

    void setSwipeEnabled(boolean enabled) {
        this.swipeEnabled = enabled;
    }

    void applyVehicleProfile(VehicleProfile vp) {
        if (vp == null) return;
        this.maxSpeedOverride = vp.maxSpeed;
        this.unitOverride = vp.unitLabel();
        this.redlineFraction = vp.redlineFraction();
        invalidate();
    }

    int effectiveMaxSpeed() {
        return maxSpeedOverride > 0 ? maxSpeedOverride : prefs.gaugeMaxKmh();
    }

    void setSpeed(float kmh) {
        VehicleProfile vp = prefs.activeVehicleProfile();
        float display = vp.formatSpeedValue(kmh);
        float maxVal = effectiveMaxSpeed();
        float clamped = Math.max(0f, Math.min(maxVal, display));
        if (Math.abs(clamped - targetKmh) > 0.1f) {
            targetKmh = clamped;
            postInvalidateOnAnimation();
        }
    }

    void setAudioLevel(float level01) {
        float clamped = Math.max(0f, Math.min(1f, level01));
        if (Math.abs(clamped - audioLevel) > 0.01f) {
            audioLevel = clamped;
            if (style == Style.SPL_RING) postInvalidateOnAnimation();
        }
    }

    private void showStyleBadge() {
        badgeVisible = true;
        badgeAlpha = 1f;
        handler.removeCallbacks(fadeBadge);
        handler.postDelayed(fadeBadge, 2100L);
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(fadeBadge);
        handler.removeCallbacks(longPressTask);
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!swipeEnabled) return super.onTouchEvent(ev);
        float d = getResources().getDisplayMetrics().density;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                swiped = false;
                longPressed = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                handler.removeCallbacks(longPressTask);
                handler.postDelayed(longPressTask, 560L);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                if (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop) {
                    handler.removeCallbacks(longPressTask);
                }
                if (!swiped && !longPressed && Math.abs(dx) > 38f * d && Math.abs(dx) > 1.25f * Math.abs(dy)) {
                    swiped = true;
                    Style next = dx < 0 ? style.next() : style.prev();
                    setStyle(next, true, true);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPressTask);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (!swiped && !longPressed && ev.getActionMasked() == MotionEvent.ACTION_UP) {
                    performClick();
                }
                return true;
            default:
                return super.onTouchEvent(ev);
        }
    }

    private void showQuickPicker() {
        Context ctx = getContext();
        if (!(ctx instanceof android.app.Activity)) return;
        android.app.Activity act = (android.app.Activity) ctx;
        SakuraDialog d = new SakuraDialog(act, "Velocímetro", style.label, "Escala y unidad del vehículo", 0.52f);
        Style[] all = Style.values();
        for (int i = 0; i < all.length; i += 2) {
            android.widget.LinearLayout row = d.row();
            final Style s1 = all[i];
            android.widget.Button b1 = d.button(s1.label, UiPalette.accent, v -> {
                setStyle(s1, true, true);
                d.dismiss();
            });
            d.select(b1, s1 == style, UiPalette.accent);
            d.add(row, b1);
            if (i + 1 < all.length) {
                final Style s2 = all[i + 1];
                android.widget.Button b2 = d.button(s2.label, UiPalette.accent, v -> {
                    setStyle(s2, true, true);
                    d.dismiss();
                });
                d.select(b2, s2 == style, UiPalette.accent);
                d.add(row, b2);
            }
        }
        VehicleProfile vp = prefs.activeVehicleProfile();
        android.widget.LinearLayout optRow = d.row();
        android.widget.Button unitBtn = d.button("Unidad: " + vp.unitLabel(), 0xFF10B981, v -> {
            prefs.saveVehicleProfile(new VehicleProfile(vp.vehicleId, vp.maxSpeed, !vp.useMph,
                    vp.maxRpm, vp.redlineRpm, vp.speedSource, vp.calibPct, vp.calibOffset));
            applyVehicleProfile(prefs.activeVehicleProfile());
            d.dismiss();
        });
        int[] scales = VehicleProfile.SPEED_SCALES;
        int curIdx = 0;
        for (int i = 0; i < scales.length; i++) if (scales[i] == vp.maxSpeed) curIdx = i;
        final int nextMax = scales[(curIdx + 1) % scales.length];
        android.widget.Button scaleBtn = d.button("Máx: " + vp.maxSpeed + " → " + nextMax, 0xFF0EA5E9, v -> {
            prefs.saveVehicleProfile(new VehicleProfile(vp.vehicleId, nextMax, vp.useMph,
                    vp.maxRpm, vp.redlineRpm, vp.speedSource, vp.calibPct, vp.calibOffset));
            applyVehicleProfile(prefs.activeVehicleProfile());
            d.dismiss();
        });
        d.add(optRow, unitBtn);
        d.add(optRow, scaleBtn);
        d.show();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        // Interpolacion suave de velocidad y nivel de audio
        float dv = targetKmh - shownKmh;
        boolean anim = Math.abs(dv) > 0.25f;
        shownKmh = anim ? (shownKmh + dv * 0.20f) : targetKmh;

        float da = audioLevel - shownAudio;
        boolean animAudio = style == Style.SPL_RING && Math.abs(da) > 0.01f;
        if (style == Style.SPL_RING) {
            shownAudio = animAudio ? (shownAudio + da * 0.25f) : audioLevel;
        }

        if (!badgeVisible && badgeAlpha > 0f) {
            badgeAlpha = Math.max(0f, badgeAlpha - 0.06f);
            anim = true;
        }

        VehicleProfile vp = prefs.activeVehicleProfile();
        int maxVal = effectiveMaxSpeed();
        float frac = Math.max(0f, Math.min(1f, shownKmh / Math.max(1f, maxVal)));
        int displayVal = Math.round(shownKmh);
        String unit = unitOverride != null ? unitOverride : vp.unitLabel();
        int displayMax = maxVal;

        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) * (compact ? 0.43f : 0.42f);

        switch (style) {
            case NEEDLE:
                drawNeedle(c, cx, cy, r, frac, displayVal, unit, displayMax);
                break;
            case DIGITAL:
                drawDigital(c, w, h, cx, cy, frac, displayVal, unit);
                break;
            case BAR:
                drawBar(c, w, h, cx, cy, frac, displayVal, unit);
                break;
            case GRADIENT:
                drawGradientTicks(c, cx, cy, r, frac, displayVal, unit);
                break;
            case SPL_RING:
                drawSplRing(c, cx, cy, r, frac, displayVal, unit);
                break;
            case DIAL:
            default:
                drawDial(c, cx, cy, r, frac, displayVal, unit, displayMax);
                break;
        }

        if (badgeAlpha > 0.01f) {
            drawStyleOverlay(c, w, h);
        }

        if (anim || animAudio) postInvalidateOnAnimation();
    }

    private int textPrimary() {
        return lightMode ? 0xFF0F172A : 0xFFFFFFFF;
    }

    private int textMuted() {
        return lightMode ? 0xFF64748B : 0xAAFFFFFF;
    }

    private int trackColor() {
        return lightMode ? 0x260F172A : 0x26FFFFFF;
    }

    private void drawDial(Canvas c, float cx, float cy, float r, float frac,
                          int val, String unit, int maxVal) {
        float sw = Math.max(4f, r * 0.095f);
        box.set(cx - r, cy - r, cx + r, cy + r);

        // Pista de fondo
        pArc.setShader(null);
        pArc.setStrokeWidth(sw);
        pArc.setColor(trackColor());
        c.drawArc(box, START_DEG, SWEEP_DEG, false, pArc);

        // Halo suave multicapa
        float sweep = SWEEP_DEG * frac;
        if (sweep > 0.5f) {
            for (int i = GLOW_LAYERS; i >= 1; i--) {
                pArc.setStrokeWidth(sw + i * (r * 0.032f));
                pArc.setColor(withAlpha(accent, lightMode ? (12 + (GLOW_LAYERS - i) * 6) : (16 + (GLOW_LAYERS - i) * 9)));
                c.drawArc(box, START_DEG, sweep, false, pArc);
            }
            pArc.setStrokeWidth(sw);
            pArc.setColor(accent);
            c.drawArc(box, START_DEG, sweep, false, pArc);
        }

        // Marcas y numeros internos
        if (!compact) {
            int steps = 5;
            pText.setTextSize(Math.max(9f, r * 0.145f));
            pText.setColor(textMuted());
            pTick.setStrokeWidth(Math.max(1.5f, r * 0.018f));
            for (int i = 0; i <= steps; i++) {
                float f = i / (float) steps;
                double a = Math.toRadians(START_DEG + SWEEP_DEG * f);
                float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
                pTick.setColor(f <= frac ? accent : trackColor());
                c.drawLine(cx + cos * (r - sw * 1.1f), cy + sin * (r - sw * 1.1f),
                        cx + cos * (r - sw * 1.75f), cy + sin * (r - sw * 1.75f), pTick);
                int labelVal = Math.round(maxVal * f);
                c.drawText(String.valueOf(labelVal),
                        cx + cos * (r - sw * 2.95f),
                        cy + sin * (r - sw * 2.95f) + r * 0.05f, pText);
            }
        }

        drawCenterReadout(c, cx, cy + r * 0.08f, r, val, unit);
    }

    private void drawNeedle(Canvas c, float cx, float cy, float r, float frac,
                            int val, String unit, int maxVal) {
        float sw = Math.max(3f, r * 0.065f);
        box.set(cx - r, cy - r, cx + r, cy + r);

        // Arco base + zona roja dinamica segun redlineFraction del vehiculo
        float okPart = Math.max(0.55f, Math.min(0.92f, redlineFraction));
        pArc.setShader(null);
        pArc.setStrokeWidth(sw);
        pArc.setColor(trackColor());
        c.drawArc(box, START_DEG, SWEEP_DEG * okPart, false, pArc);
        pArc.setColor(0xFFEF4444);
        c.drawArc(box, START_DEG + SWEEP_DEG * okPart, SWEEP_DEG * (1f - okPart), false, pArc);

        // Marcas cada 10%
        pTick.setStrokeWidth(Math.max(1.5f, r * 0.02f));
        pText.setTextSize(Math.max(9f, r * 0.14f));
        for (int i = 0; i <= 10; i++) {
            float f = i / 10f;
            double a = Math.toRadians(START_DEG + SWEEP_DEG * f);
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            boolean major = (i % 2 == 0);
            float inner = r - sw * (major ? 2.1f : 1.45f);
            pTick.setColor(f >= 0.8f ? 0xFFEF4444 : (major ? textPrimary() : textMuted()));
            c.drawLine(cx + cos * (r - sw * 0.8f), cy + sin * (r - sw * 0.8f),
                    cx + cos * inner, cy + sin * inner, pTick);
            if (major && !compact) {
                pText.setColor(f >= 0.8f ? 0xFFEF4444 : textMuted());
                c.drawText(String.valueOf(Math.round(maxVal * f)),
                        cx + cos * (r - sw * 3.4f), cy + sin * (r - sw * 3.4f) + r * 0.045f, pText);
            }
        }

        // Aguja con sombra suave
        double na = Math.toRadians(START_DEG + SWEEP_DEG * frac);
        float nx = cx + (float) Math.cos(na) * (r - sw * 2.2f);
        float ny = cy + (float) Math.sin(na) * (r - sw * 2.2f);
        pNeedle.setStrokeWidth(Math.max(3f, r * 0.055f));
        pNeedle.setColor(withAlpha(accent, 90));
        c.drawLine(cx, cy, nx, ny, pNeedle);
        pNeedle.setStrokeWidth(Math.max(2f, r * 0.036f));
        pNeedle.setColor(frac >= 0.8f ? 0xFFEF4444 : accent);
        c.drawLine(cx, cy, nx, ny, pNeedle);

        pPill.setColor(textPrimary());
        c.drawCircle(cx, cy, Math.max(4f, r * 0.065f), pPill);

        pText.setColor(textPrimary());
        pText.setTextSize(Math.max(14f, r * 0.34f));
        c.drawText(String.valueOf(val), cx, cy + r * 0.56f, pText);
        pText.setColor(textMuted());
        pText.setTextSize(Math.max(9f, r * 0.14f));
        c.drawText(unit, cx, cy + r * 0.76f, pText);
    }

    private void drawDigital(Canvas c, int w, int h, float cx, float cy, float frac,
                             int val, String unit) {
        float big = Math.min(w * 0.42f, h * 0.48f);
        pText.setColor(textPrimary());
        pText.setTextSize(Math.max(24f, big));
        c.drawText(String.valueOf(val), cx, cy + big * 0.16f, pText);

        pText.setColor(accent);
        pText.setTextSize(Math.max(10f, big * 0.24f));
        c.drawText(unit.toUpperCase(), cx, cy + big * 0.43f, pText);

        // Barra segmentada inferior
        float barW = w * 0.76f;
        float barH = Math.max(6f, h * 0.075f);
        float left = cx - barW / 2f;
        float top = Math.min(h - barH * 2.2f, cy + big * 0.55f);
        int segs = 16;
        float gap = Math.max(2f, barW * 0.015f);
        float sw = (barW - gap * (segs - 1)) / segs;
        int lit = Math.round(frac * segs);
        for (int i = 0; i < segs; i++) {
            float sx = left + i * (sw + gap);
            segRect.set(sx, top, sx + sw, top + barH);
            if (i < lit) {
                float f = i / (float) (segs - 1);
                pPill.setColor(blend(accent, f > 0.8f ? 0xFFEF4444 : secondaryAccent, f));
            } else {
                pPill.setColor(trackColor());
            }
            c.drawRoundRect(segRect, barH / 2f, barH / 2f, pPill);
        }
    }

    private void drawBar(Canvas c, int w, int h, float cx, float cy, float frac,
                         int val, String unit) {
        float big = Math.min(w * 0.36f, h * 0.40f);
        pText.setColor(textPrimary());
        pText.setTextSize(Math.max(22f, big));
        c.drawText(String.valueOf(val), cx, cy + big * 0.06f, pText);
        pText.setColor(textMuted());
        pText.setTextSize(Math.max(10f, big * 0.24f));
        c.drawText(unit, cx, cy + big * 0.30f, pText);

        // Shift lights progresivas que crecen en altura hacia la derecha
        float barW = w * 0.82f;
        float left = cx - barW / 2f;
        float baseBottom = Math.min(h - 14f, cy + big * 0.78f);
        float maxBarH = Math.max(14f, h * 0.16f);
        float gap = Math.max(2f, barW * 0.014f);
        float sw = (barW - gap * (BAR_SEGMENTS - 1)) / BAR_SEGMENTS;
        int lit = Math.round(frac * BAR_SEGMENTS);
        for (int i = 0; i < BAR_SEGMENTS; i++) {
            float f = i / (float) (BAR_SEGMENTS - 1);
            float sh = maxBarH * (0.42f + 0.58f * f);
            float sx = left + i * (sw + gap);
            segRect.set(sx, baseBottom - sh, sx + sw, baseBottom);
            int col;
            if (f < 0.55f) col = 0xFF10B981;
            else if (f < 0.80f) col = 0xFFF59E0B;
            else col = 0xFFEF4444;
            pPill.setColor(i < lit ? col : trackColor());
            c.drawRoundRect(segRect, 4f, 4f, pPill);
        }
    }

    private void drawGradientTicks(Canvas c, float cx, float cy, float r, float frac,
                                   int val, String unit) {
        int lit = Math.round(frac * GRAD_TICKS);
        pTick.setStrokeWidth(Math.max(2.5f, r * 0.046f));
        float rOuter = r * 1.0f;
        float rInner = r * 0.80f;
        for (int i = 0; i < GRAD_TICKS; i++) {
            float f = i / (float) (GRAD_TICKS - 1);
            double a = Math.toRadians(START_DEG + SWEEP_DEG * f);
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            if (i < lit) {
                pTick.setColor(blend(accent, secondaryAccent, f));
            } else {
                pTick.setColor(trackColor());
            }
            c.drawLine(cx + cos * rInner, cy + sin * rInner,
                    cx + cos * rOuter, cy + sin * rOuter, pTick);
        }
        drawCenterReadout(c, cx, cy + r * 0.08f, r * 0.92f, val, unit);
    }

    private void drawSplRing(Canvas c, float cx, float cy, float r, float frac,
                             int val, String unit) {
        // Anillo exterior: energia de audio / volumen (0..1)
        float outerR = r * 1.04f;
        float outerSw = Math.max(3f, r * 0.045f);
        outerBox.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR);
        pArc.setShader(null);
        pArc.setStrokeWidth(outerSw);
        pArc.setColor(trackColor());
        c.drawArc(outerBox, 0f, 360f, false, pArc);

        if (shownAudio > 0.01f) {
            Shader sg = new SweepGradient(cx, cy,
                    new int[]{accent, secondaryAccent, 0xFFF59E0B, accent}, null);
            pArc.setShader(sg);
            pArc.setStrokeWidth(outerSw * 1.2f);
            c.drawArc(outerBox, -90f, 360f * shownAudio, false, pArc);
            pArc.setShader(null);
        }

        // Anillo interior: velocidad real
        float innerR = r * 0.86f;
        float innerSw = Math.max(5f, r * 0.095f);
        box.set(cx - innerR, cy - innerR, cx + innerR, cy + innerR);
        pArc.setStrokeWidth(innerSw);
        pArc.setColor(trackColor());
        c.drawArc(box, START_DEG, SWEEP_DEG, false, pArc);

        if (frac > 0.005f) {
            Shader lg = new LinearGradient(cx - innerR, cy + innerR, cx + innerR, cy - innerR,
                    accent, secondaryAccent, Shader.TileMode.CLAMP);
            pArc.setShader(lg);
            c.drawArc(box, START_DEG, SWEEP_DEG * frac, false, pArc);
            pArc.setShader(null);
        }
        drawCenterReadout(c, cx, cy + innerR * 0.08f, innerR, val, unit);
    }

    private void drawCenterReadout(Canvas c, float cx, float cy, float r, int val, String unit) {
        pText.setColor(textPrimary());
        pText.setTextSize(Math.max(18f, r * 0.56f));
        c.drawText(String.valueOf(val), cx, cy + r * 0.14f, pText);
        pText.setColor(textMuted());
        pText.setTextSize(Math.max(10f, r * 0.17f));
        c.drawText(unit, cx, cy + r * 0.36f, pText);
    }

    private void drawStyleOverlay(Canvas c, int w, int h) {
        int alpha = Math.round(badgeAlpha * 230f);
        float d = getResources().getDisplayMetrics().density;
        String label = style.label;
        pText.setTextSize(11.5f * d);
        float tw = pText.measureText(label);
        float pw = tw + 20f * d;
        float ph = 24f * d;
        float top = h - ph - 16f * d;
        float left = (w - pw) / 2f;
        segRect.set(left, top, left + pw, top + ph);
        pPill.setColor(Color.argb(Math.round(alpha * 0.85f), 10, 16, 30));
        c.drawRoundRect(segRect, ph / 2f, ph / 2f, pPill);

        pText.setColor(Color.argb(alpha, 255, 255, 255));
        c.drawText(label, w / 2f, top + ph * 0.68f, pText);

        // Puntitos de estilo
        Style[] all = Style.values();
        float dotR = 2.6f * d;
        float dotGap = 9f * d;
        float totalW = (all.length - 1) * dotGap;
        float startX = w / 2f - totalW / 2f;
        float dy = h - 7f * d;
        for (int i = 0; i < all.length; i++) {
            boolean cur = (all[i] == style);
            pPill.setColor(cur ? withAlpha(accent, alpha) : Color.argb(Math.round(alpha * 0.45f), 255, 255, 255));
            c.drawCircle(startX + i * dotGap, dy, cur ? dotR * 1.25f : dotR, pPill);
        }
    }

    private static int withAlpha(int color, int a) {
        return Color.argb(Math.max(0, Math.min(255, a)), Color.red(color), Color.green(color), Color.blue(color));
    }

    private static int blend(int c1, int c2, float t) {
        float f = Math.max(0f, Math.min(1f, t));
        int a = Math.round(Color.alpha(c1) + (Color.alpha(c2) - Color.alpha(c1)) * f);
        int r = Math.round(Color.red(c1) + (Color.red(c2) - Color.red(c1)) * f);
        int g = Math.round(Color.green(c1) + (Color.green(c2) - Color.green(c1)) * f);
        int b = Math.round(Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * f);
        return Color.argb(a, r, g, b);
    }
}
