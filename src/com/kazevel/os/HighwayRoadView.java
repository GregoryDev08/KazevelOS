package com.kazevel.os;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * Motor de carretera infinita de 4 capas sincronizado con la velocidad real:
 * 1. Horizonte/paisaje WebP limpio (Dark + Light).
 * 2. Textura de asfalto seamless WebP proyectada en perspectiva (drawBitmapMesh).
 * 3. Postes de luz y lineas laterales escalando en perspectiva 1/z.
 * 4. Vehiculo en VISTA TRASERA RECTA (sprite real <id>_rear[_brake].webp si existe, o silueta
 *    trasera metalica sombreada con luces de freno LED reactivas al desacelerar).
 *
 * En 0 km/h permanece completamente quieto (0% CPU). Se pausa al llamar setActive(false).
 */
final class HighwayRoadView extends View {

    enum Atmosphere {
        EV_DARK("ev_dark", "EV Dark"),
        SYNTHWAVE_80S("synthwave_80s", "Synthwave 80s"),
        DAY_PEARL("day_pearl", "Day Pearl"),
        TESLA_LANE("tesla_lane", "Tesla Lane");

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
    private static final float POLE_PERIOD_M = 28f;
    private static final float NEAR_M = 4f;
    private static final float FAR_M = 150f;
    private static final float HORIZON = 0.40f;
    private static final int MESH_COLS = 8;
    private static final int MESH_ROWS = 8;

    private Atmosphere atmosphere = Atmosphere.EV_DARK;
    private boolean lightMode = false;
    private float targetSpeedKmh = 0f;
    private float smoothSpeedKmh = 0f;
    private float lastSpeedSampleKmh = 0f;
    private long lastAccelSampleMs = 0L;
    private long brakeUntilMs = 0L;
    private float phaseMeters = 0f;
    private float polePhaseMeters = 0f;
    private long lastFrameMs = 0L;
    private boolean active = true;
    private boolean showSpeedOverlay = false;
    private boolean useMph = false;
    private String tripText = "";
    private Bitmap carRearNormal;
    private Bitmap carRearBrake;

    private Bitmap bgBmp;
    private Bitmap asphaltBmp;
    private Bitmap poleBmp;
    private String loadedBgKey = "";
    private String loadedTexKey = "";
    private String loadedPoleKey = "";
    private final float[] meshVerts = new float[(MESH_COLS + 1) * (MESH_ROWS + 1) * 2];

    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final RectF dstRect = new RectF();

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
        loadedBgKey = "";
        loadedTexKey = "";
        invalidate();
    }

    void setLightMode(boolean light) {
        if (lightMode == light) return;
        lightMode = light;
        loadedBgKey = "";
        loadedPoleKey = "";
        invalidate();
    }

    Atmosphere atmosphere() {
        return atmosphere;
    }

    void setSpeed(float kmh) {
        float next = Math.max(0f, kmh);
        long now = SystemClock.elapsedRealtime();
        if (lastAccelSampleMs > 0L) {
            float dtS = Math.max(0.05f, (now - lastAccelSampleMs) / 1000f);
            float accelMps2 = ((next - lastSpeedSampleKmh) / 3.6f) / dtS;
            if (accelMps2 < -1.1f) {
                brakeUntilMs = now + 700L; // luces de freno reactivas al desacelerar
            }
        }
        lastSpeedSampleKmh = next;
        lastAccelSampleMs = now;

        boolean wasIdle = smoothSpeedKmh <= 0.5f && targetSpeedKmh <= 0.5f;
        targetSpeedKmh = next;
        if (targetSpeedKmh > 0.5f && active && wasIdle) {
            lastFrameMs = now;
            postInvalidateOnAnimation();
        } else {
            invalidate();
        }
    }

    void setActive(boolean on) {
        active = on;
        if (active && (smoothSpeedKmh > 0.5f || targetSpeedKmh > 0.5f)) {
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
        tripText = text == null ? "" : text;
        invalidate();
    }

    void setCarRearBitmap(Bitmap bmp) {
        this.carRearNormal = bmp;
        invalidate();
    }

    void setCarRearBitmap(Bitmap bmp, boolean ignoredLegacyPad) {
        this.carRearNormal = bmp;
        invalidate();
    }

    void setCarRearSprites(Bitmap normal, Bitmap brake) {
        this.carRearNormal = normal;
        this.carRearBrake = brake;
        invalidate();
    }

    private void ensureAssets(int w, int h) {
        Context c = getContext();
        if (c == null) return;
        String bgName;
        String texName;
        switch (atmosphere) {
            case SYNTHWAVE_80S:
                bgName = lightMode ? "bg_highway_synth_light.webp" : "bg_highway_synth_dark.webp";
                texName = "tex_asphalt_synth.webp";
                break;
            case DAY_PEARL:
                bgName = lightMode ? "bg_highway_pearl_light.webp" : "bg_highway_pearl_dark.webp";
                texName = lightMode ? "tex_asphalt_day.webp" : "tex_asphalt_ev.webp";
                break;
            case TESLA_LANE:
                bgName = lightMode ? "bg_highway_ev_light.webp" : "bg_highway_ev_dark.webp";
                texName = "tex_asphalt_tesla.webp";
                break;
            case EV_DARK:
            default:
                bgName = lightMode ? "bg_highway_ev_light.webp" : "bg_highway_ev_dark.webp";
                texName = lightMode ? "tex_asphalt_day.webp" : "tex_asphalt_ev.webp";
                break;
        }
        String poleName = lightMode ? "prop_lightpole_day.webp" : "prop_lightpole_night.webp";

        if (!bgName.equals(loadedBgKey)) {
            bgBmp = ThemeAssets.loadScaled(c, bgName, w, h);
            loadedBgKey = bgName;
        }
        if (!texName.equals(loadedTexKey)) {
            asphaltBmp = ThemeAssets.load(c, texName);
            loadedTexKey = texName;
        }
        if (!poleName.equals(loadedPoleKey)) {
            poleBmp = ThemeAssets.load(c, poleName);
            loadedPoleKey = poleName;
        }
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

        ensureAssets(w, h);

        long now = SystemClock.elapsedRealtime();
        // Low-pass filter suave de velocidad
        smoothSpeedKmh += (targetSpeedKmh - smoothSpeedKmh) * 0.22f;
        if (targetSpeedKmh < 0.3f && smoothSpeedKmh < 0.3f) smoothSpeedKmh = 0f;

        boolean moving = active && smoothSpeedKmh > 0.5f;
        if (moving) {
            if (lastFrameMs > 0L) {
                float dtSec = Math.min(0.1f, (now - lastFrameMs) / 1000f);
                float mps = smoothSpeedKmh / 3.6f;
                phaseMeters = (phaseMeters + mps * dtSec) % DASH_PERIOD_M;
                polePhaseMeters = (polePhaseMeters + mps * dtSec) % POLE_PERIOD_M;
            }
            lastFrameMs = now;
        } else {
            lastFrameMs = 0L;
        }

        float horizonY = h * HORIZON;
        boolean braking = now < brakeUntilMs;

        // CAPA 1: Horizonte / paisaje limpio
        if (bgBmp != null && !bgBmp.isRecycled()) {
            dstRect.set(0, 0, w, h);
            c.drawBitmap(bgBmp, null, dstRect, pBmp);
        } else {
            c.drawColor(lightMode ? 0xFFEAF0F6 : 0xFF070C16);
        }

        // CAPA 2: Asfalto seamless proyectado en perspectiva (trapezoidal mesh)
        drawPerspectiveRoad(c, w, h, horizonY);

        // CAPA 3: Lineas centrales + postes de luz en perspectiva 1/z
        drawPerspectiveLines(c, w, h, horizonY);
        if (atmosphere != Atmosphere.TESLA_LANE) {
            drawPerspectivePoles(c, w, h, horizonY);
        }

        // Haces sutiles de faros delanteros proyectados hacia delante en modo nocturno
        if (!lightMode) {
            drawHeadlightCones(c, w, h, horizonY);
        }

        // CAPA 4: Vehiculo en vista trasera recta + sombra de contacto + frenos reactivos
        drawRearVehicle(c, w, h, braking);

        if (showSpeedOverlay) {
            drawOverlayMetrics(c, w, h);
        }

        if (moving) {
            postInvalidateOnAnimation();
        }
    }

    private void drawPerspectiveRoad(Canvas c, int w, int h, float horizonY) {
        float topHalfW = w * (atmosphere == Atmosphere.TESLA_LANE ? 0.08f : 0.055f);
        float botHalfW = w * (atmosphere == Atmosphere.TESLA_LANE ? 0.68f : 0.56f);
        float cx = w * 0.5f;

        if (asphaltBmp != null && !asphaltBmp.isRecycled()) {
            int vi = 0;
            for (int r = 0; r <= MESH_ROWS; r++) {
                float v = r / (float) MESH_ROWS;
                // Curva no lineal para sensacion real de perspectiva 1/z
                float py = horizonY + (h - horizonY) * (v * v * 0.65f + v * 0.35f);
                float hw = topHalfW + (botHalfW - topHalfW) * ((py - horizonY) / Math.max(1f, h - horizonY));
                for (int col = 0; col <= MESH_COLS; col++) {
                    float u = col / (float) MESH_COLS;
                    meshVerts[vi++] = (cx - hw) + (hw * 2f) * u;
                    meshVerts[vi++] = py;
                }
            }
            // Desplazamiento vertical de textura proporcional a phaseMeters
            float scrollFrac = (phaseMeters / DASH_PERIOD_M);
            c.save();
            path.reset();
            path.moveTo(cx - topHalfW, horizonY);
            path.lineTo(cx + topHalfW, horizonY);
            path.lineTo(cx + botHalfW, h);
            path.lineTo(cx - botHalfW, h);
            path.close();
            c.clipPath(path);
            c.drawBitmapMesh(asphaltBmp, MESH_COLS, MESH_ROWS, meshVerts, 0, null, 0, pBmp);
            // Overlay animado de grano/desplazamiento sutil para que el movimiento se sienta continuo
            float stripeAlpha = lightMode ? 48 : 66;
            int lineCol = atmosphere == Atmosphere.SYNTHWAVE_80S ? 0xFF22D3EE
                    : (lightMode ? 0xFFFFFFFF : 0xFF38BDF8);
            pLine.setColor(withAlpha(lineCol, (int) stripeAlpha));
            for (float z = NEAR_M + (phaseMeters % 6f); z < FAR_M; z += 6f) {
                float t = zRatio(z);
                float y = horizonY + (h - horizonY) * t;
                float hw = topHalfW + (botHalfW - topHalfW) * t;
                pLine.setStrokeWidth(Math.max(1f, 3f * t));
                c.drawLine(cx - hw, y, cx - hw * 0.85f, y, pLine);
                c.drawLine(cx + hw * 0.85f, y, cx + hw, y, pLine);
            }
            c.restore();
            // Sombra atmosferica suave en el horizonte
            pFill.setShader(new LinearGradient(0, horizonY, 0, horizonY + (h - horizonY) * 0.25f,
                    new int[]{lightMode ? 0xAAEDF2F7 : 0xCC070C16, 0x00000000}, null, Shader.TileMode.CLAMP));
            c.drawRect(0, horizonY, w, horizonY + (h - horizonY) * 0.25f, pFill);
            pFill.setShader(null);
        }
    }

    private void drawPerspectiveLines(Canvas c, int w, int h, float horizonY) {
        float cx = w * 0.5f;
        float topHalfW = w * (atmosphere == Atmosphere.TESLA_LANE ? 0.08f : 0.055f);
        float botHalfW = w * (atmosphere == Atmosphere.TESLA_LANE ? 0.68f : 0.56f);
        int edgeCol = atmosphere == Atmosphere.SYNTHWAVE_80S ? 0xFF22D3EE
                : (lightMode ? 0xDDE2E8F0 : 0xCC38BDF8);
        int dashCol = atmosphere == Atmosphere.SYNTHWAVE_80S ? 0xFFF59E0B
                : (lightMode ? 0xCCFFFFFF : 0xAA94A3B8);

        // Bordes continuos de carril
        pLine.setStrokeWidth(Math.max(2f, w * 0.0045f));
        pLine.setColor(edgeCol);
        c.drawLine(cx - topHalfW, horizonY, cx - botHalfW, h, pLine);
        c.drawLine(cx + topHalfW, horizonY, cx + botHalfW, h, pLine);

        // Guiones centrales que avanzan hacia el conductor segun velocidad real
        for (float d = -DASH_PERIOD_M; d < FAR_M; d += DASH_PERIOD_M) {
            float z0 = d + (DASH_PERIOD_M - phaseMeters);
            float z1 = z0 + 4.2f;
            if (z1 < NEAR_M || z0 > FAR_M) continue;
            float t0 = zRatio(Math.max(NEAR_M, z0));
            float t1 = zRatio(Math.min(FAR_M, z1));
            float y0 = horizonY + (h - horizonY) * t0;
            float y1 = horizonY + (h - horizonY) * t1;
            pLine.setStrokeWidth(Math.max(1.2f, 5.5f * ((t0 + t1) * 0.5f)));
            pLine.setColor(withAlpha(dashCol, (int) (180 * ((t0 + t1) * 0.5f) + 55)));
            c.drawLine(cx, y0, cx, y1, pLine);
        }
    }

    private void drawPerspectivePoles(Canvas c, int w, int h, float horizonY) {
        if (poleBmp == null || poleBmp.isRecycled()) return;
        float cx = w * 0.5f;
        float topHalfW = w * 0.075f;
        float botHalfW = w * 0.68f;
        for (float d = 0f; d < FAR_M; d += POLE_PERIOD_M) {
            float z = d + (POLE_PERIOD_M - polePhaseMeters);
            if (z < NEAR_M * 1.4f || z > FAR_M) continue;
            float t = zRatio(z);
            float baseY = horizonY + (h - horizonY) * t;
            float xOff = topHalfW + (botHalfW - topHalfW) * t;
            float poleH = (h * 0.48f) * t;
            float poleW = poleH * (poleBmp.getWidth() / (float) Math.max(1, poleBmp.getHeight()));

            // Poste izquierdo
            dstRect.set(cx - xOff - poleW * 0.25f, baseY - poleH, cx - xOff + poleW * 0.75f, baseY);
            c.drawBitmap(poleBmp, null, dstRect, pBmp);
            // Poste derecho espejado
            c.save();
            c.translate(cx + xOff, 0);
            c.scale(-1f, 1f);
            dstRect.set(-poleW * 0.25f, baseY - poleH, poleW * 0.75f, baseY);
            c.drawBitmap(poleBmp, null, dstRect, pBmp);
            c.restore();
        }
    }

    private void drawHeadlightCones(Canvas c, int w, int h, float horizonY) {
        float cx = w * 0.5f;
        float carY = h * 0.78f;
        path.reset();
        path.moveTo(cx - w * 0.09f, carY);
        path.lineTo(cx - w * 0.16f, horizonY + (h - horizonY) * 0.22f);
        path.lineTo(cx + w * 0.16f, horizonY + (h - horizonY) * 0.22f);
        path.lineTo(cx + w * 0.09f, carY);
        path.close();
        pFill.setShader(new LinearGradient(cx, carY, cx, horizonY + (h - horizonY) * 0.22f,
                new int[]{0x38DDF4FF, 0x16BAE6FD, 0x00BAE6FD}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(path, pFill);
        pFill.setShader(null);
    }

    private void drawRearVehicle(Canvas c, int w, int h, boolean braking) {
        float cx = w * 0.5f;
        float carW = Math.min(w * 0.34f, h * 0.52f);
        float carH = carW * 0.58f;
        float baseY = h * 0.87f;

        // Sombra de contacto realista sobre el asfalto
        pFill.setShader(new RadialGradient(cx, baseY + carH * 0.04f, carW * 0.62f,
                new int[]{0xCC000000, 0x55000000, 0x00000000}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.save();
        c.translate(cx, baseY);
        c.scale(1f, 0.22f);
        c.drawCircle(0, 0, carW * 0.62f, pFill);
        c.restore();
        pFill.setShader(null);

        Bitmap chosen = braking && carRearBrake != null && !carRearBrake.isRecycled()
                ? carRearBrake : carRearNormal;
        if (chosen != null && !chosen.isRecycled()) {
            float aspect = chosen.getHeight() / (float) Math.max(1, chosen.getWidth());
            float drawH = carW * aspect;
            dstRect.set(cx - carW * 0.5f, baseY - drawH * 0.92f, cx + carW * 0.5f, baseY + drawH * 0.08f);
            c.drawBitmap(chosen, null, dstRect, pBmp);
            return;
        }

        // Fallback: silueta trasera recta sombreada con luces LED de freno reactivas
        float topY = baseY - carH;
        // Ruedas traseras
        pFill.setColor(0xFF0A0D12);
        c.drawRoundRect(cx - carW * 0.48f, baseY - carH * 0.30f, cx - carW * 0.30f, baseY, 8, 8, pFill);
        c.drawRoundRect(cx + carW * 0.30f, baseY - carH * 0.30f, cx + carW * 0.48f, baseY, 8, 8, pFill);

        // Carroceria inferior
        path.reset();
        path.moveTo(cx - carW * 0.48f, baseY - carH * 0.14f);
        path.lineTo(cx - carW * 0.45f, baseY - carH * 0.58f);
        path.lineTo(cx - carW * 0.32f, topY + carH * 0.04f);
        path.lineTo(cx + carW * 0.32f, topY + carH * 0.04f);
        path.lineTo(cx + carW * 0.45f, baseY - carH * 0.58f);
        path.lineTo(cx + carW * 0.48f, baseY - carH * 0.14f);
        path.close();
        pFill.setShader(new LinearGradient(0, topY, 0, baseY,
                new int[]{0xFF3A4454, 0xFF1E2633, 0xFF10151E}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(path, pFill);
        pFill.setShader(null);

        // Luneta trasera
        path.reset();
        path.moveTo(cx - carW * 0.34f, baseY - carH * 0.60f);
        path.lineTo(cx - carW * 0.27f, topY + carH * 0.10f);
        path.lineTo(cx + carW * 0.27f, topY + carH * 0.10f);
        path.lineTo(cx + carW * 0.34f, baseY - carH * 0.60f);
        path.close();
        pFill.setShader(new LinearGradient(0, topY, 0, baseY - carH * 0.55f,
                new int[]{0xFF0E1828, 0xFF213148}, null, Shader.TileMode.CLAMP));
        c.drawPath(path, pFill);
        pFill.setShader(null);

        // Barra / faros traseros LED (intensidad viva al frenar)
        int tailCore = braking ? 0xFFFF1E28 : 0xFFCC202B;
        int tailGlow = braking ? 0xBBFF1A24 : 0x44CC202B;
        pFill.setColor(tailGlow);
        c.drawRoundRect(cx - carW * 0.44f, baseY - carH * 0.53f, cx - carW * 0.18f, baseY - carH * 0.39f, 12, 12, pFill);
        c.drawRoundRect(cx + carW * 0.18f, baseY - carH * 0.53f, cx + carW * 0.44f, baseY - carH * 0.39f, 12, 12, pFill);
        pFill.setColor(tailCore);
        c.drawRoundRect(cx - carW * 0.41f, baseY - carH * 0.49f, cx - carW * 0.21f, baseY - carH * 0.43f, 8, 8, pFill);
        c.drawRoundRect(cx + carW * 0.21f, baseY - carH * 0.49f, cx + carW * 0.41f, baseY - carH * 0.43f, 8, 8, pFill);
        // Tercera luz de freno superior al desacelerar
        if (braking) {
            pFill.setColor(0xFFFF2A34);
            c.drawRoundRect(cx - carW * 0.12f, topY + carH * 0.08f, cx + carW * 0.12f, topY + carH * 0.13f, 4, 4, pFill);
        }
        // Difusor y escapes
        pFill.setColor(0xFF0A0F17);
        c.drawRoundRect(cx - carW * 0.30f, baseY - carH * 0.20f, cx + carW * 0.30f, baseY - carH * 0.10f, 6, 6, pFill);
        pFill.setColor(0xFF64748B);
        c.drawCircle(cx - carW * 0.24f, baseY - carH * 0.15f, Math.max(3f, carW * 0.025f), pFill);
        c.drawCircle(cx + carW * 0.24f, baseY - carH * 0.15f, Math.max(3f, carW * 0.025f), pFill);
    }

    private void drawOverlayMetrics(Canvas c, int w, int h) {
        int spd = Math.round(useMph ? smoothSpeedKmh * 0.621371f : smoothSpeedKmh);
        pText.setColor(lightMode ? 0xFF0F172A : Color.WHITE);
        pText.setTextSize(Math.max(20f, h * 0.11f));
        pText.setTextAlign(Paint.Align.LEFT);
        c.drawText(String.valueOf(spd), w * 0.08f, h * 0.15f, pText);
        pText.setTextSize(Math.max(10f, h * 0.042f));
        pText.setColor(lightMode ? 0xFF475569 : 0xFFCBD5E1);
        c.drawText(useMph ? "mph" : "km/h", w * 0.08f, h * 0.20f, pText);
        if (!tripText.isEmpty()) {
            pText.setTextAlign(Paint.Align.RIGHT);
            c.drawText(tripText, w * 0.92f, h * 0.15f, pText);
        }
        pText.setTextAlign(Paint.Align.CENTER);
    }

    private static float zRatio(float z) {
        float invNear = 1f / NEAR_M;
        float invFar = 1f / FAR_M;
        float t = ((1f / z) - invFar) / (invNear - invFar);
        return Math.max(0f, Math.min(1f, t));
    }

    private static int withAlpha(int col, int a) {
        return ((Math.max(0, Math.min(255, a))) << 24) | (col & 0x00FFFFFF);
    }
}
