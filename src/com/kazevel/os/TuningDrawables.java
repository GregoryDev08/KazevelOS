package com.kazevel.os;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.media.audiofx.Visualizer;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * Componentes graficos tuning para Sound Stage Pro (Open Show y SPL Carbon):
 *  - PanelDrawable: paneles biselados/angulados (usado en modo vertical).
 *  - MetalButtonDrawable: botones 3D metalicos biselados con reflejo superior y glow neon.
 *  - GainKnobView: perilla cromada 3D real (ss_knob_chrome.webp) con arco de 24 LEDs y toque/arrastre.
 *  - MatrixSpectrumView: matriz LED VU con bloom suave, peak-hold y animacion reactiva real.
 *  - MiniLedBarView: indicador LED de 8 barras para SALIDA REMOTA (SPL Carbon).
 */
final class TuningDrawables {

    private TuningDrawables() { }

    // ---------- 1. Boton 3D metalico biselado/inclinado con glow neon ----------
    static final class MetalButtonDrawable extends Drawable {
        private final boolean slanted;
        private final int topFill;
        private final int botFill;
        private final int strokeStart;
        private final int strokeEnd;
        private final int glowColor;
        private final float radiusPx;
        private final float glowAlpha;

        private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pSpec = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rf = new RectF();

        MetalButtonDrawable(boolean slanted, int topFill, int botFill,
                            int strokeStart, int strokeEnd, int glowColor,
                            float radiusPx, float glowAlpha) {
            this.slanted = slanted;
            this.topFill = topFill;
            this.botFill = botFill;
            this.strokeStart = strokeStart;
            this.strokeEnd = strokeEnd;
            this.glowColor = glowColor;
            this.radiusPx = radiusPx;
            this.glowAlpha = glowAlpha;
            pStroke.setStyle(Paint.Style.STROKE);
            pGlow.setStyle(Paint.Style.STROKE);
            pGlow.setStrokeJoin(Paint.Join.ROUND);
            pSpec.setStyle(Paint.Style.STROKE);
            pSpec.setColor(0x55FFFFFF);
            pSpec.setStrokeWidth(1.2f);
        }

        private void build(Rect b) {
            float ins = 3.5f;
            float l = b.left + ins, t = b.top + ins, r = b.right - ins, bt = b.bottom - ins;
            float h = Math.max(1f, bt - t);
            path.reset();
            if (slanted) {
                float sk = Math.min(h * 0.28f, 11f);
                path.moveTo(l + sk, t);
                path.lineTo(r, t);
                path.lineTo(r - sk, bt);
                path.lineTo(l, bt);
                path.close();
            } else {
                rf.set(l, t, r, bt);
                float rad = Math.min(radiusPx, h * 0.45f);
                path.addRoundRect(rf, rad, rad, Path.Direction.CW);
            }
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 4 || b.height() <= 4) return;
            build(b);

            if (glowAlpha > 0f && Color.alpha(glowColor) > 0) {
                pGlow.setColor(glowColor);
                pGlow.setStrokeWidth(7f);
                pGlow.setAlpha(Math.round(glowAlpha * 55));
                canvas.drawPath(path, pGlow);
                pGlow.setStrokeWidth(3.6f);
                pGlow.setAlpha(Math.round(glowAlpha * 115));
                canvas.drawPath(path, pGlow);
            }

            pFill.setShader(new LinearGradient(b.left, b.top, b.left, b.bottom,
                    topFill, botFill, Shader.TileMode.CLAMP));
            pFill.setAlpha(255);
            canvas.drawPath(path, pFill);
            pFill.setShader(null);

            Shader ss = new LinearGradient(b.left, b.top, b.right, b.bottom,
                    strokeStart, strokeEnd, Shader.TileMode.CLAMP);
            pStroke.setShader(ss);
            pStroke.setStrokeWidth(1.8f);
            pStroke.setAlpha(240);
            canvas.drawPath(path, pStroke);
            pStroke.setShader(null);

            // Brillo superior metalico
            float ins = Math.max(8f, Math.min(b.width() * 0.16f, 16f));
            canvas.drawLine(b.left + ins, b.top + 5f, b.right - ins, b.top + 5f, pSpec);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ---------- 2. Panel biselado/angulado (fallback vertical) ----------
    static final class PanelDrawable extends Drawable {
        private final boolean carbonStyle;
        private final boolean angled;
        private final boolean showRivets;
        private final int glowA;
        private final int glowB;
        private final int fillTop;
        private final int fillBot;
        private final float cut;

        private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        PanelDrawable(boolean carbonStyle, boolean angled, boolean showRivets,
                      int fillTop, int fillBot, int glowA, int glowB, float cutPx) {
            this.carbonStyle = carbonStyle;
            this.angled = angled;
            this.showRivets = showRivets;
            this.fillTop = fillTop;
            this.fillBot = fillBot;
            this.glowA = glowA;
            this.glowB = glowB;
            this.cut = cutPx;
            pStroke.setStyle(Paint.Style.STROKE);
            pGlow.setStyle(Paint.Style.STROKE);
            pGlow.setStrokeJoin(Paint.Join.ROUND);
        }

        private void buildPath(Rect b) {
            float l = b.left + 4f, t = b.top + 4f, r = b.right - 4f, bt = b.bottom - 4f;
            float c = Math.min(cut, Math.min(r - l, bt - t) * 0.24f);
            path.reset();
            if (angled && !carbonStyle) {
                float sk = c * 0.72f;
                path.moveTo(l + sk + c * 0.5f, t);
                path.lineTo(r - c * 0.35f, t);
                path.lineTo(r, t + c * 0.45f);
                path.lineTo(r - sk, bt - c * 0.55f);
                path.lineTo(r - sk - c * 0.6f, bt);
                path.lineTo(l + c * 0.35f, bt);
                path.lineTo(l, bt - c * 0.45f);
                path.lineTo(l + sk * 0.85f, t + c * 0.55f);
                path.close();
            } else {
                path.moveTo(l + c, t);
                path.lineTo(r - c, t);
                path.lineTo(r, t + c);
                path.lineTo(r, bt - c);
                path.lineTo(r - c, bt);
                path.lineTo(l + c, bt);
                path.lineTo(l, bt - c);
                path.lineTo(l, t + c);
                path.close();
            }
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            buildPath(b);

            Shader gs = new LinearGradient(b.left, b.top, b.right, b.bottom, glowA, glowB, Shader.TileMode.CLAMP);
            pGlow.setShader(gs);
            pGlow.setStrokeWidth(7f);
            pGlow.setAlpha(42);
            canvas.drawPath(path, pGlow);
            pGlow.setStrokeWidth(3.5f);
            pGlow.setAlpha(110);
            canvas.drawPath(path, pGlow);
            pGlow.setShader(null);

            pFill.setAlpha(255);
            pFill.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                    fillTop, fillBot, Shader.TileMode.CLAMP));
            canvas.drawPath(path, pFill);
            pFill.setShader(null);

            pStroke.setShader(gs);
            pStroke.setStrokeWidth(1.9f);
            pStroke.setAlpha(235);
            canvas.drawPath(path, pStroke);
            pStroke.setShader(null);

            if (showRivets && b.width() > 60 && b.height() > 60) {
                float off = Math.max(10f, cut * 0.85f);
                drawRivet(canvas, b.left + off, b.top + off);
                drawRivet(canvas, b.right - off, b.top + off);
                drawRivet(canvas, b.left + off, b.bottom - off);
                drawRivet(canvas, b.right - off, b.bottom - off);
            }
        }

        private void drawRivet(Canvas c, float cx, float cy) {
            pFill.setColor(0xFF3E444D);
            c.drawCircle(cx, cy, 4.6f, pFill);
            pFill.setColor(0xFF14171C);
            c.drawCircle(cx, cy, 2.4f, pFill);
            pFill.setColor(0x88FFFFFF);
            c.drawCircle(cx - 1.2f, cy - 1.2f, 1.0f, pFill);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ---------- 3. Mini indicador LED de 8 barras (SALIDA REMOTA) ----------
    static final class MiniLedBarView extends View {
        private boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();

        MiniLedBarView(Context c) { super(c); }

        void setActive(boolean on) {
            if (this.on != on) {
                this.on = on;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            int n = 8;
            float gap = Math.max(2f, w * 0.045f);
            float bw = (w - gap * (n - 1)) / n;
            float padY = h * 0.14f;
            for (int i = 0; i < n; i++) {
                float x = i * (bw + gap);
                rf.set(x, padY, x + bw, h - padY);
                if (on) {
                    int col = i < 4 ? 0xFF39FF14 : (i < 6 ? 0xFFFFB703 : 0xFFFF1E42);
                    p.setColor(col);
                    p.setAlpha(70);
                    c.drawRoundRect(x - 1.5f, padY - 1.5f, x + bw + 1.5f, h - padY + 1.5f, 3f, 3f, p);
                    p.setAlpha(255);
                    c.drawRoundRect(rf, 2f, 2f, p);
                } else {
                    p.setColor(0x33FFFFFF);
                    c.drawRoundRect(rf, 2f, 2f, p);
                }
            }
        }
    }

    // ---------- 4. Perilla cromada 3D real (ss_knob_chrome.webp) + arco 24 LEDs ----------
    static final class GainKnobView extends View {
        interface OnChange {
            void onVolume(int vol);
            void onToggleMute();
        }

        private int vol;
        private int maxVol = 40;
        private boolean muted;
        private boolean carbon;
        private OnChange listener;
        private final Bitmap knobBmp;

        private float downY;
        private int startVol;
        private boolean moved;

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pBmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF dst = new RectF();

        GainKnobView(Context c) {
            super(c);
            knobBmp = ThemeAssets.load(c, "ss_knob_chrome.webp");
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            setClickable(true);
        }

        void setListener(OnChange l) { this.listener = l; }

        void setCarbon(boolean carbon) {
            this.carbon = carbon;
            invalidate();
        }

        void setState(int vol, int maxVol, boolean muted) {
            this.maxVol = Math.max(1, maxVol);
            this.vol = Math.max(0, Math.min(this.maxVol, vol));
            this.muted = muted;
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downY = ev.getY();
                startVol = vol;
                moved = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            if (ev.getActionMasked() == MotionEvent.ACTION_MOVE) {
                float dy = downY - ev.getY();
                if (Math.abs(dy) > 8f) moved = true;
                int delta = Math.round(dy / Math.max(4f, getHeight() * 0.032f));
                int next = Math.max(0, Math.min(maxVol, startVol + delta));
                if (next != vol) {
                    vol = next;
                    muted = false;
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    if (listener != null) listener.onVolume(vol);
                    invalidate();
                }
                return true;
            }
            if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (!moved && listener != null) {
                    performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                    listener.onToggleMute();
                }
                return true;
            }
            return super.onTouchEvent(ev);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) * 0.46f;
            float frac = muted ? 0f : (vol / (float) Math.max(1, maxVol));

            // Sombra difusa bajo la perilla
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(cx, cy + r * 0.06f, r * 0.85f,
                    0xAA000000, 0x00000000, Shader.TileMode.CLAMP));
            p.setAlpha(255);
            c.drawCircle(cx, cy + r * 0.06f, r * 0.85f, p);
            p.setShader(null);

            // Arco LED segmentado (24 LEDs con halo neon)
            int segs = 24;
            int lit = Math.round(frac * segs);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            float baseStroke = Math.max(2.6f, r * 0.072f);
            for (int i = 0; i < segs; i++) {
                float f = i / (float) (segs - 1);
                double a = Math.toRadians(135 + 270 * f);
                float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
                float x1 = cx + cos * (r * 0.80f), y1 = cy + sin * (r * 0.80f);
                float x2 = cx + cos * (r * 0.96f), y2 = cy + sin * (r * 0.96f);
                if (i < lit) {
                    int col;
                    if (carbon) col = f < 0.55f ? 0xFF39FF14 : (f < 0.80f ? 0xFFFFB703 : 0xFFFF1E42);
                    else col = f < 0.48f ? 0xFF00F0FF : (f < 0.82f ? 0xFFFF007A : 0xFFFFB703);
                    p.setColor(col);
                    p.setStrokeWidth(baseStroke * 2.1f);
                    p.setAlpha(68);
                    c.drawLine(x1, y1, x2, y2, p);
                    p.setStrokeWidth(baseStroke);
                    p.setAlpha(255);
                    c.drawLine(x1, y1, x2, y2, p);
                } else {
                    p.setColor(0x2FFFFFFF);
                    p.setStrokeWidth(baseStroke * 0.9f);
                    p.setAlpha(255);
                    c.drawLine(x1, y1, x2, y2, p);
                }
            }

            // Sprite 3D de perilla cromada moleteada
            float kr = r * 0.71f;
            if (knobBmp != null && !knobBmp.isRecycled()) {
                dst.set(cx - kr, cy - kr, cx + kr, cy + kr);
                c.drawBitmap(knobBmp, null, dst, pBmp);
            } else {
                p.setStyle(Paint.Style.FILL);
                p.setShader(new SweepGradient(cx, cy,
                        new int[]{0xFF6B7280, 0xFFE5E7EB, 0xFF374151, 0xFFD1D5DB, 0xFF4B5563, 0xFF6B7280}, null));
                c.drawCircle(cx, cy, kr, p);
                p.setShader(null);
                p.setShader(new RadialGradient(cx - kr * 0.14f, cy - kr * 0.14f, kr * 0.88f,
                        new int[]{0xFF2B313C, 0xFF10141C}, null, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, kr * 0.78f, p);
                p.setShader(null);
            }

            // Punto indicador giratorio en el borde cromado
            double ang = Math.toRadians(135 + 270 * frac);
            float dx = cx + (float) Math.cos(ang) * (kr * 0.80f);
            float dy = cy + (float) Math.sin(ang) * (kr * 0.80f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(muted ? 0xFFFF3B5C : (carbon ? 0xFF39FF14 : 0xFF00F0FF));
            p.setAlpha(110);
            c.drawCircle(dx, dy, Math.max(4f, kr * 0.085f), p);
            p.setAlpha(255);
            c.drawCircle(dx, dy, Math.max(2f, kr * 0.045f), p);

            // Lectura central limpia sobre el vidrio negro mate
            pText.setColor(muted ? 0xFFFF3B5C : 0xD8CBD5E1);
            pText.setTextSize(Math.max(8f, kr * 0.24f));
            c.drawText(muted ? "MUTE" : "VOL", cx, cy - kr * 0.12f, pText);

            pText.setColor(muted ? 0xFFFF3B5C : Color.WHITE);
            pText.setTextSize(Math.max(14f, kr * 0.50f));
            c.drawText(muted ? "×" : String.valueOf(vol), cx, cy + kr * 0.34f, pText);
        }
    }

    // ---------- 5. Matriz LED VU con bloom suave y peak-hold ----------
    static final class MatrixSpectrumView extends View {
        private static final int COLS = 26;
        private static final int ROWS = 10;
        private boolean carbon;
        private boolean playing;
        private boolean attached;
        private final float[] levels = new float[COLS];
        private final float[] peaks = new float[COLS];
        private Visualizer vis;
        private byte[] wave;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF cell = new RectF();

        MatrixSpectrumView(Context c) {
            super(c);
            // Curva inicial estetica tipo EQ Open Show
            for (int i = 0; i < COLS; i++) {
                float x = i / (float) (COLS - 1);
                float env = (float) (0.28 + 0.42 * Math.sin(x * Math.PI)
                        * (0.65 + 0.35 * Math.cos(i * 0.9)));
                levels[i] = env;
                peaks[i] = env + 0.12f;
            }
        }

        void setCarbon(boolean carbon) {
            this.carbon = carbon;
            invalidate();
        }

        void setPlaying(boolean on) {
            playing = on;
            if (on && vis == null) attachVis();
            if (on && attached) postInvalidateOnAnimation();
            else invalidate();
        }

        private void attachVis() {
            try {
                vis = new Visualizer(0);
                vis.setEnabled(false);
                vis.setCaptureSize(Visualizer.getCaptureSizeRange()[0]);
                wave = new byte[vis.getCaptureSize()];
                vis.setEnabled(true);
            } catch (RuntimeException e) {
                vis = null;
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            attached = true;
            if (playing) postInvalidateOnAnimation();
        }

        @Override
        protected void onDetachedFromWindow() {
            attached = false;
            if (vis != null) {
                try { vis.release(); } catch (Exception ignored) { }
                vis = null;
            }
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            boolean hasReal = false;
            if (playing && vis != null && wave != null) {
                try {
                    if (vis.getWaveForm(wave) == Visualizer.SUCCESS) {
                        hasReal = true;
                        int step = Math.max(1, wave.length / COLS);
                        for (int i = 0; i < COLS; i++) {
                            int v = Math.abs((wave[Math.min(wave.length - 1, i * step)] & 0xFF) - 128);
                            float t = Math.min(1f, v / 82f);
                            levels[i] = Math.max(t, levels[i] * 0.78f);
                            peaks[i] = Math.max(levels[i], peaks[i] - 0.018f);
                        }
                    }
                } catch (RuntimeException ignored) { }
            }
            if (!hasReal && playing) {
                long t = SystemClock.uptimeMillis();
                for (int i = 0; i < COLS; i++) {
                    float target = (float) (0.24 + 0.68 * Math.abs(Math.sin(t * 0.0055 + i * 0.46))
                            * (0.55 + 0.45 * Math.cos(t * 0.003 + i * 0.25)));
                    levels[i] += (target - levels[i]) * 0.30f;
                    peaks[i] = Math.max(levels[i], peaks[i] - 0.014f);
                }
            }

            float gapX = Math.max(2f, w * 0.009f);
            float gapY = Math.max(1.5f, h * 0.045f);
            float cw = (w - gapX * (COLS - 1)) / COLS;
            float ch = (h - gapY * (ROWS - 1)) / ROWS;

            for (int col = 0; col < COLS; col++) {
                float fc = col / (float) (COLS - 1);
                int litRows = Math.max(1, Math.round(levels[col] * ROWS));
                int peakRow = Math.min(ROWS - 1, Math.max(litRows, Math.round(peaks[col] * ROWS) - 1));
                float x = col * (cw + gapX);
                for (int row = 0; row < ROWS; row++) {
                    float fr = row / (float) (ROWS - 1);
                    float y = h - (row + 1) * ch - row * gapY;
                    cell.set(x, y, x + cw, y + ch);
                    if (row < litRows || (row == peakRow && litRows > 1)) {
                        int color;
                        if (carbon) {
                            color = fr < 0.50f ? 0xFF39FF14 : (fr < 0.78f ? 0xFFFFB703 : 0xFFFF1E42);
                        } else {
                            color = fc < 0.35f ? 0xFF00F0FF : (fc < 0.72f ? 0xFFFF007A : 0xFFFFB703);
                        }
                        boolean isPeak = (row == peakRow && row >= litRows);
                        p.setColor(color);
                        p.setAlpha(isPeak ? 120 : 62);
                        c.drawRoundRect(x - 1f, y - 0.8f, x + cw + 1f, y + ch + 0.8f, 2f, 2f, p);
                        p.setAlpha(isPeak ? 235 : 255);
                        c.drawRoundRect(cell, 1.5f, 1.5f, p);
                    } else {
                        p.setColor(0x14FFFFFF);
                        p.setAlpha(22);
                        c.drawRoundRect(cell, 1.5f, 1.5f, p);
                    }
                }
            }
            if (playing && attached) postInvalidateOnAnimation();
        }
    }
}
