package com.kazevel.os;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * Carretera en perspectiva animada con la velocidad GPS real (inspirada en litedash Road.kt
 * y las referencias EV Dark / Synthwave 80s / Day Pearl).
 *
 * - Cero animacion y 0% CPU cuando velocidad == 0 km/h o la pantalla no esta activa.
 * - Fusiona el estilo Retro 80s Synthwave dentro de la atmosfera SYNTHWAVE_80S.
 */
final class HighwayRoadView extends View {

    enum Atmosphere {
        EV_DARK("ev_dark", "EV Dark"),
        SYNTHWAVE_80S("synthwave_80s", "Synthwave 80s"),
        DAY_PEARL("day_pearl", "Day Pearl");

        final String id;
        final String label;

        Atmosphere(String id, String label) {
            this.id = id;
            this.label = label;
        }

        static Atmosphere fromId(String id) {
            if (id != null) {
                for (Atmosphere a : values()) {
                    if (a.id.equals(id)) return a;
                }
            }
            return EV_DARK;
        }
    }

    private static final float DASH_PERIOD_M = 12f;
    private static final float DASH_M = 4f;
    private static final float NEAR_M = 4f;
    private static final float FAR_M = 160f;
    private static final float HORIZON = 0.36f;
    private static final float FULL_EFFECT_KMH = 110f;
    private static final int STREAKS = 16;

    private Atmosphere atmosphere = Atmosphere.EV_DARK;
    private float speedKmh;
    private float phaseMeters;
    private long lastFrameMs;
    private boolean active = true;
    private boolean showSpeedOverlay;
    private boolean useMph;
    private Bitmap carRearBitmap;
    private boolean carHasLightPad;
    private String tripText;

    private int cachedW, cachedH;
    private Atmosphere cachedAtm;
    private Shader skyShader, roadShader, sunShader;

    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final RectF carRect = new RectF();

    HighwayRoadView(Context context) {
        super(context);
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setStrokeCap(Paint.Cap.ROUND);
        pText.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        pText.setTextAlign(Paint.Align.CENTER);
    }

    void setAtmosphere(Atmosphere atm) {
        if (atm == null || atm == atmosphere) return;
        atmosphere = atm;
        cachedAtm = null;
        invalidate();
    }

    Atmosphere atmosphere() {
        return atmosphere;
    }

    void setSpeed(float kmh) {
        float next = Math.max(0f, kmh);
        boolean wasIdle = speedKmh <= 0.4f;
        speedKmh = next;
        if (speedKmh > 0.4f && active && wasIdle) {
            lastFrameMs = SystemClock.elapsedRealtime();
            postInvalidateOnAnimation();
        } else {
            invalidate();
        }
    }

    void setActive(boolean on) {
        active = on;
        if (active && speedKmh > 0.4f) {
            lastFrameMs = SystemClock.elapsedRealtime();
            postInvalidateOnAnimation();
        }
    }

    void setShowSpeedOverlay(boolean show, boolean mph) {
        showSpeedOverlay = show;
        useMph = mph;
        invalidate();
    }

    void setTripText(String text) {
        tripText = text;
        invalidate();
    }

    void setCarRearBitmap(Bitmap bmp) {
        setCarRearBitmap(bmp, false);
    }

    void setCarRearBitmap(Bitmap bmp, boolean hasLightPad) {
        carRearBitmap = bmp;
        carHasLightPad = hasLightPad;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        active = false;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        long now = SystemClock.elapsedRealtime();
        boolean moving = active && speedKmh > 0.4f;
        if (moving) {
            if (lastFrameMs > 0L) {
                float dtSec = Math.min(0.1f, (now - lastFrameMs) / 1000f);
                float mps = speedKmh / 3.6f;
                phaseMeters = (phaseMeters + mps * dtSec) % DASH_PERIOD_M;
            }
            lastFrameMs = now;
        } else {
            lastFrameMs = 0L;
        }

        ensureShaders(w, h);

        float hzY = h * HORIZON;
        float cx = w * 0.5f;
        float roadHalfBottom = w * 0.46f;
        float roadHalfTop = w * 0.045f;

        // Cielo
        pFill.setAlpha(255);
        pFill.setShader(skyShader);
        c.drawRect(0, 0, w, hzY + 2f, pFill);
        pFill.setShader(null);

        // Sol + bloques de ciudad en modo Synthwave 80s
        if (atmosphere == Atmosphere.SYNTHWAVE_80S) {
            drawSynthHorizon(c, w, h, cx, hzY);
        } else if (atmosphere == Atmosphere.EV_DARK) {
            drawEvGlow(c, w, cx, hzY);
        }

        // Asfalto en perspectiva (restaura alpha=255 despues de los brillos del horizonte)
        pFill.setColor(0xFF0E1729);
        pFill.setAlpha(255);
        pFill.setShader(roadShader);
        c.drawRect(0, hzY, w, h, pFill);
        pFill.setShader(null);

        // Rejilla horizontal retro solo en Synthwave 80s
        if (atmosphere == Atmosphere.SYNTHWAVE_80S) {
            drawSynthGrid(c, w, h, cx, hzY, roadHalfTop, roadHalfBottom);
        }

        // Bordes de carril
        int edgeColor = atmosphere == Atmosphere.SYNTHWAVE_80S ? 0xCC22D3EE
                : (atmosphere == Atmosphere.DAY_PEARL ? 0xAA64748B : 0x9938BDF8);
        pLine.setColor(edgeColor);
        pLine.setStrokeWidth(Math.max(2f, w * 0.0045f));
        c.drawLine(cx - roadHalfTop, hzY, cx - roadHalfBottom, h, pLine);
        c.drawLine(cx + roadHalfTop, hzY, cx + roadHalfBottom, h, pLine);

        // Rayas discontinuas proyectadas por distancia (NEAR_M .. FAR_M)
        int dashColor = atmosphere == Atmosphere.SYNTHWAVE_80S ? 0xFF38BDF8
                : (atmosphere == Atmosphere.DAY_PEARL ? 0xFF334155 : 0xE6E2E8F0);
        for (float d = -phaseMeters; d < FAR_M; d += DASH_PERIOD_M) {
            float d0 = Math.max(NEAR_M, d);
            float d1 = Math.min(FAR_M, d + DASH_M);
            if (d1 <= NEAR_M || d0 >= FAR_M) continue;
            float t0 = projectZ(d0);
            float t1 = projectZ(d1);
            float y0 = hzY + (h - hzY) * t0;
            float y1 = hzY + (h - hzY) * t1;
            float fade = Math.max(0.08f, Math.min(1f, t0 * 1.4f));
            pLine.setColor(withAlpha(dashColor, Math.round(fade * 235f)));
            pLine.setStrokeWidth(Math.max(1.2f, w * 0.003f + t0 * w * 0.012f));
            // Linea central
            c.drawLine(cx, y0, cx, y1, pLine);
            // Lineas laterales de carril (30% del ancho de via)
            float hw0 = (roadHalfTop + (roadHalfBottom - roadHalfTop) * t0) * 0.56f;
            float hw1 = (roadHalfTop + (roadHalfBottom - roadHalfTop) * t1) * 0.56f;
            pLine.setColor(withAlpha(edgeColor, Math.round(fade * 145f)));
            pLine.setStrokeWidth(Math.max(1f, t0 * w * 0.007f));
            c.drawLine(cx - hw0, y0, cx - hw1, y1, pLine);
            c.drawLine(cx + hw0, y0, cx + hw1, y1, pLine);
        }

        // Lineas de velocidad laterales (solo cuando se mueve)
        float intensity = Math.min(1f, speedKmh / FULL_EFFECT_KMH);
        if (intensity > 0.12f) {
            drawSpeedStreaks(c, w, h, cx, hzY, intensity);
        }

        // Vehiculo centrado (bitmap real si existe, sino silueta trasera limpia)
        drawCar(c, w, h, cx, hzY, intensity);

        // Lectura opcional flotante de velocidad / trip
        if (showSpeedOverlay) {
            int val = Math.round(useMph ? speedKmh * 0.621371f : speedKmh);
            int txtCol = atmosphere == Atmosphere.DAY_PEARL ? 0xFF0F172A : 0xFFFFFFFF;
            int subCol = atmosphere == Atmosphere.DAY_PEARL ? 0xFF475569 : 0xCC94A3B8;
            float big = Math.max(24f, Math.min(w, h) * 0.15f);
            pText.setTextAlign(Paint.Align.LEFT);
            pText.setColor(txtCol);
            pText.setTextSize(big);
            float lx = Math.max(14f, w * 0.045f);
            float ly = Math.max(big + 10f, h * 0.22f);
            c.drawText(String.valueOf(val), lx, ly, pText);
            pText.setColor(subCol);
            pText.setTextSize(big * 0.30f);
            c.drawText(useMph ? "mph" : "km/h", lx, ly + big * 0.34f, pText);
            if (tripText != null && !tripText.isEmpty()) {
                pText.setTextAlign(Paint.Align.RIGHT);
                pText.setColor(subCol);
                pText.setTextSize(Math.max(11f, big * 0.28f));
                c.drawText(tripText, w - lx, ly - big * 0.15f, pText);
            }
            pText.setTextAlign(Paint.Align.CENTER);
        }

        if (moving) postInvalidateOnAnimation();
    }

    private float projectZ(float distM) {
        // Proyeccion inversa 1/z normalizada entre NEAR_M y FAR_M
        float inv = NEAR_M / Math.max(NEAR_M, distM);
        float invFar = NEAR_M / FAR_M;
        return Math.max(0f, Math.min(1f, (inv - invFar) / (1f - invFar)));
    }

    private void ensureShaders(int w, int h) {
        if (w == cachedW && h == cachedH && atmosphere == cachedAtm) return;
        cachedW = w;
        cachedH = h;
        cachedAtm = atmosphere;
        float hzY = h * HORIZON;
        if (atmosphere == Atmosphere.SYNTHWAVE_80S) {
            skyShader = new LinearGradient(0, 0, 0, hzY,
                    new int[]{0xFF0A0620, 0xFF1E1045, 0xFF5A1858}, null, Shader.TileMode.CLAMP);
            roadShader = new LinearGradient(0, hzY, 0, h,
                    new int[]{0xFF120829, 0xFF0A061A}, null, Shader.TileMode.CLAMP);
            sunShader = new LinearGradient(0, hzY - h * 0.24f, 0, hzY,
                    new int[]{0xFFFFD166, 0xFFFF5E7E, 0xFF38BDF8}, null, Shader.TileMode.CLAMP);
        } else if (atmosphere == Atmosphere.DAY_PEARL) {
            skyShader = new LinearGradient(0, 0, 0, hzY,
                    new int[]{0xFFCBD5E1, 0xFFE2E8F0, 0xFFF1F5F9}, null, Shader.TileMode.CLAMP);
            roadShader = new LinearGradient(0, hzY, 0, h,
                    new int[]{0xFFCBD5E1, 0xFF94A3B8}, null, Shader.TileMode.CLAMP);
            sunShader = null;
        } else {
            skyShader = new LinearGradient(0, 0, 0, hzY,
                    new int[]{0xFF050914, 0xFF0B1426, 0xFF12233E}, null, Shader.TileMode.CLAMP);
            roadShader = new LinearGradient(0, hzY, 0, h,
                    new int[]{0xFF0E1729, 0xFF060B15}, null, Shader.TileMode.CLAMP);
            sunShader = null;
        }
    }

    private void drawSynthHorizon(Canvas c, int w, int h, float cx, float hzY) {
        // Sol retro con franjas
        float sunR = Math.min(w, h) * 0.14f;
        pFill.setShader(sunShader);
        c.drawCircle(cx, hzY - sunR * 0.15f, sunR, pFill);
        pFill.setShader(null);
        pFill.setColor(0xFF3E124A);
        for (int i = 0; i < 4; i++) {
            float y = hzY - sunR * (0.05f + i * 0.17f);
            c.drawRect(cx - sunR, y, cx + sunR, y + sunR * (0.03f + i * 0.01f), pFill);
        }
        // Bloques de ciudad minimalistas a los lados
        pFill.setColor(0x6616D9FF);
        float[] bx = {0.06f, 0.13f, 0.21f, 0.77f, 0.85f, 0.92f};
        float[] bh = {0.14f, 0.22f, 0.10f, 0.16f, 0.24f, 0.12f};
        float bw = w * 0.055f;
        for (int i = 0; i < bx.length; i++) {
            float left = w * bx[i];
            float top = hzY - h * bh[i];
            c.drawRect(left, top, left + bw, hzY, pFill);
        }
    }

    private void drawEvGlow(Canvas c, int w, float cx, float hzY) {
        pFill.setColor(0x2838BDF8);
        c.drawRect(0, hzY - 3f, w, hzY + 2f, pFill);
        pFill.setColor(0x2038BDF8);
        carRect.set(cx - w * 0.25f, hzY - 12f, cx + w * 0.25f, hzY + 12f);
        c.drawOval(carRect, pFill);
    }

    private void drawSynthGrid(Canvas c, int w, int h, float cx, float hzY,
                               float topHalf, float botHalf) {
        pLine.setStrokeWidth(1.2f);
        pLine.setColor(0x3822D3EE);
        for (float d = -phaseMeters; d < FAR_M; d += 12f) {
            if (d < NEAR_M) continue;
            float t = projectZ(d);
            float y = hzY + (h - hzY) * t;
            c.drawLine(0, y, w, y, pLine);
        }
    }

    private void drawSpeedStreaks(Canvas c, int w, int h, float cx, float hzY, float intensity) {
        int col = atmosphere == Atmosphere.SYNTHWAVE_80S ? 0xFF22D3EE
                : (atmosphere == Atmosphere.DAY_PEARL ? 0xFF64748B : 0xFF38BDF8);
        pLine.setStrokeWidth(Math.max(1f, w * 0.0028f));
        float scroll = (phaseMeters / DASH_PERIOD_M);
        for (int i = 0; i < STREAKS; i++) {
            boolean right = (i % 2 == 0);
            float lane = 0.62f + ((i * 37) % 35) / 100f;
            float prog = (scroll + i / (float) STREAKS) % 1f;
            float p0 = prog * prog;
            float p1 = Math.min(1f, (prog + 0.10f * intensity) * (prog + 0.10f * intensity));
            float dir = right ? 1f : -1f;
            float x0 = cx + dir * w * (0.08f + p0 * 0.48f * lane);
            float y0 = hzY + (h - hzY) * p0;
            float x1 = cx + dir * w * (0.08f + p1 * 0.48f * lane);
            float y1 = hzY + (h - hzY) * p1;
            pLine.setColor(withAlpha(col, Math.round(intensity * (1f - prog * 0.4f) * 140f)));
            c.drawLine(x0, y0, x1, y1, pLine);
        }
    }

    private void drawCar(Canvas c, int w, int h, float cx, float hzY, float intensity) {
        if (carRearBitmap != null && !carRearBitmap.isRecycled()) {
            float bw = Math.max(1f, carRearBitmap.getWidth());
            float bh = Math.max(1f, carRearBitmap.getHeight());
            float maxW = w * (carHasLightPad ? 0.38f : 0.34f);
            float maxH = h * 0.34f;
            float sc = Math.min(maxW / bw, maxH / bh);
            float dw = bw * sc;
            float dh = bh * sc;
            float cy = h * 0.70f;
            float left = cx - dw * (carHasLightPad ? 0.555f : 0.50f);
            float top = cy - dh * 0.50f;

            // Sombra de contacto suave bajo las ruedas
            pFill.setShader(null);
            pFill.setColor(atmosphere == Atmosphere.DAY_PEARL ? 0x3A0F172A : 0xAA000000);
            carRect.set(left + dw * 0.08f, top + dh * 0.78f, left + dw * 0.96f, top + dh * 0.96f);
            c.drawOval(carRect, pFill);

            carRect.set(left, top, left + dw, top + dh);
            c.drawBitmap(carRearBitmap, null, carRect, pBmp);
            return;
        }

        float carW = Math.min(w * 0.34f, h * 0.46f);
        float carH = carW * 0.58f;
        float cy = h * 0.72f;
        float left = cx - carW / 2f;
        float top = cy - carH / 2f;

        // Sombra bajo el vehiculo
        pFill.setColor(atmosphere == Atmosphere.DAY_PEARL ? 0x330F172A : 0x99000000);
        carRect.set(left - carW * 0.08f, top + carH * 0.80f, left + carW * 1.08f, top + carH * 1.06f);
        c.drawOval(carRect, pFill);

        // Silueta deportiva vista trasera estilizada (sin assets pesados)
        int bodyDark = atmosphere == Atmosphere.SYNTHWAVE_80S ? 0xFF1F1238
                : (atmosphere == Atmosphere.DAY_PEARL ? 0xFFCBD5E1 : 0xFF151F30);
        int bodyLight = atmosphere == Atmosphere.SYNTHWAVE_80S ? 0xFF3E226E
                : (atmosphere == Atmosphere.DAY_PEARL ? 0xFFF1F5F9 : 0xFF2B3B55);
        int glassCol = atmosphere == Atmosphere.DAY_PEARL ? 0xFF1E293B : 0xFF070C17;
        int tailCol = atmosphere == Atmosphere.SYNTHWAVE_80S ? 0xFFFF2E93 : 0xFFEF4444;
        int trimCol = atmosphere == Atmosphere.SYNTHWAVE_80S ? 0xFF22D3EE
                : (atmosphere == Atmosphere.DAY_PEARL ? 0xFF64748B : 0xFF38BDF8);

        // Ruedas traseras anchas
        pFill.setAlpha(255);
        pFill.setColor(0xFF090D14);
        float ww = carW * 0.145f, wh = carH * 0.30f;
        carRect.set(left + carW * 0.045f, top + carH * 0.66f, left + carW * 0.045f + ww, top + carH * 0.66f + wh);
        c.drawRoundRect(carRect, carH * 0.05f, carH * 0.05f, pFill);
        carRect.set(left + carW * 0.955f - ww, top + carH * 0.66f, left + carW * 0.955f, top + carH * 0.66f + wh);
        c.drawRoundRect(carRect, carH * 0.05f, carH * 0.05f, pFill);

        // Espejos laterales
        pFill.setColor(bodyLight);
        carRect.set(left + carW * 0.06f, top + carH * 0.30f, left + carW * 0.18f, top + carH * 0.38f);
        c.drawRoundRect(carRect, 6f, 6f, pFill);
        carRect.set(left + carW * 0.82f, top + carH * 0.30f, left + carW * 0.94f, top + carH * 0.38f);
        c.drawRoundRect(carRect, 6f, 6f, pFill);

        // Cabina / hombros traseros en trapecio suave
        path.reset();
        path.moveTo(left + carW * 0.12f, top + carH * 0.44f);
        path.lineTo(left + carW * 0.25f, top + carH * 0.08f);
        path.lineTo(left + carW * 0.75f, top + carH * 0.08f);
        path.lineTo(left + carW * 0.88f, top + carH * 0.44f);
        path.close();
        pFill.setShader(new LinearGradient(cx, top + carH * 0.08f, cx, top + carH * 0.45f,
                bodyLight, bodyDark, Shader.TileMode.CLAMP));
        c.drawPath(path, pFill);
        pFill.setShader(null);

        // Luneta trasera curva con reflejo sutil
        path.reset();
        path.moveTo(left + carW * 0.19f, top + carH * 0.40f);
        path.lineTo(left + carW * 0.28f, top + carH * 0.13f);
        path.lineTo(left + carW * 0.72f, top + carH * 0.13f);
        path.lineTo(left + carW * 0.81f, top + carH * 0.40f);
        path.close();
        pFill.setColor(glassCol);
        c.drawPath(path, pFill);

        // Brillo fino en borde del techo
        pLine.setStrokeWidth(Math.max(1.5f, carH * 0.015f));
        pLine.setColor(withAlpha(trimCol, 150));
        c.drawLine(left + carW * 0.29f, top + carH * 0.13f, left + carW * 0.71f, top + carH * 0.13f, pLine);

        // Carroceria inferior / guardabarros
        path.reset();
        path.moveTo(left + carW * 0.06f, top + carH * 0.42f);
        path.lineTo(left + carW * 0.94f, top + carH * 0.42f);
        path.lineTo(left + carW * 0.98f, top + carH * 0.72f);
        path.lineTo(left + carW * 0.92f, top + carH * 0.86f);
        path.lineTo(left + carW * 0.08f, top + carH * 0.86f);
        path.lineTo(left + carW * 0.02f, top + carH * 0.72f);
        path.close();
        pFill.setShader(new LinearGradient(cx, top + carH * 0.42f, cx, top + carH * 0.86f,
                bodyLight, bodyDark, Shader.TileMode.CLAMP));
        c.drawPath(path, pFill);
        pFill.setShader(null);

        // Difusor trasero
        pFill.setColor(0xFF0A0F18);
        carRect.set(left + carW * 0.18f, top + carH * 0.76f, left + carW * 0.82f, top + carH * 0.86f);
        c.drawRoundRect(carRect, carH * 0.04f, carH * 0.04f, pFill);

        // Placa trasera discreta
        pFill.setColor(atmosphere == Atmosphere.DAY_PEARL ? 0xFFFFFFFF : 0x33FFFFFF);
        carRect.set(cx - carW * 0.14f, top + carH * 0.62f, cx + carW * 0.14f, top + carH * 0.70f);
        c.drawRoundRect(carRect, 4f, 4f, pFill);

        // Faros traseros LED continuos + glow suave
        pFill.setColor(withAlpha(tailCol, Math.round(90 + 110 * intensity)));
        carRect.set(left + carW * 0.05f, top + carH * 0.47f, left + carW * 0.95f, top + carH * 0.57f);
        c.drawRoundRect(carRect, 10f, 10f, pFill);
        pFill.setColor(tailCol);
        carRect.set(left + carW * 0.07f, top + carH * 0.50f, left + carW * 0.30f, top + carH * 0.545f);
        c.drawRoundRect(carRect, 6f, 6f, pFill);
        carRect.set(left + carW * 0.70f, top + carH * 0.50f, left + carW * 0.93f, top + carH * 0.545f);
        c.drawRoundRect(carRect, 6f, 6f, pFill);
        carRect.set(left + carW * 0.25f, top + carH * 0.515f, left + carW * 0.75f, top + carH * 0.532f);
        c.drawRoundRect(carRect, 4f, 4f, pFill);

        // Escape doble cromado
        pFill.setColor(withAlpha(trimCol, 190));
        c.drawCircle(left + carW * 0.26f, top + carH * 0.81f, carH * 0.025f, pFill);
        c.drawCircle(left + carW * 0.74f, top + carH * 0.81f, carH * 0.025f, pFill);
    }

    private static int withAlpha(int color, int a) {
        return Color.argb(Math.max(0, Math.min(255, a)), Color.red(color), Color.green(color), Color.blue(color));
    }
}
