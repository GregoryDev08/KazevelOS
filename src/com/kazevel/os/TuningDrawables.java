package com.kazevel.os;

import android.content.Context;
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
 * Componentes graficos tuning en Canvas puro (cero bitmaps pesados, 60 FPS en AC8227L):
 *  - PanelDrawable: paneles biselados / en angulo con neon + remaches estilo amplificador.
 *  - BackdropView: fibra de carbono forjada o malla hexagonal + destellos neon diagonales.
 *  - SubwooferView: cono 3D con aro LED dual reactivo al volumen (fondo del velocimetro).
 *  - GainKnobView: perilla cromada interactiva con arco LED segmentado para volumen MCU.
 *  - MatrixSpectrumView: matriz LED VU verde/ambar/rojo o cian/magenta/ambar.
 */
final class TuningDrawables {

    private TuningDrawables() { }

    // ---------- 1. Panel biselado / angulado con brillo neon y remaches ----------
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
        private final RectF rf = new RectF();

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
                // Panel diagonal/asimetrico estilo Open Show Tuning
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
                // Panel octogonal biselado estilo rack de amplificador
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

            // Glow exterior neon multicapa
            Shader gs = new LinearGradient(b.left, b.top, b.right, b.bottom, glowA, glowB, Shader.TileMode.CLAMP);
            pGlow.setShader(gs);
            pGlow.setStrokeWidth(7f);
            pGlow.setAlpha(42);
            canvas.drawPath(path, pGlow);
            pGlow.setStrokeWidth(3.5f);
            pGlow.setAlpha(110);
            canvas.drawPath(path, pGlow);
            pGlow.setShader(null);

            // Relleno metalico cepillado / oscuro
            pFill.setAlpha(255);
            pFill.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                    fillTop, fillBot, Shader.TileMode.CLAMP));
            canvas.drawPath(path, pFill);
            pFill.setShader(null);

            // Borde biselado brillante
            pStroke.setShader(gs);
            pStroke.setStrokeWidth(1.9f);
            pStroke.setAlpha(235);
            canvas.drawPath(path, pStroke);
            pStroke.setShader(null);

            // Reflejo diagonal cristalino sutil en la esquina superior
            pFill.setColor(0x11FFFFFF);
            canvas.drawLine(b.left + cut + 8, b.top + 8, b.right - cut - 8, b.top + 8, pStroke);

            // Remaches hexagonales tipo amplificador SPL en las 4 esquinas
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

    // ---------- 2. Fondo tuning (fibra de carbono o destellos neon + malla) ----------
    static final class BackdropView extends View {
        private boolean carbon;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int wCache, hCache;
        private boolean carbonCache;
        private Shader baseShader;

        BackdropView(Context c) { super(c); }

        void setCarbon(boolean carbon) {
            if (this.carbon == carbon && baseShader != null) return;
            this.carbon = carbon;
            baseShader = null;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (baseShader == null || w != wCache || h != hCache || carbon != carbonCache) {
                wCache = w;
                hCache = h;
                carbonCache = carbon;
                baseShader = carbon
                        ? new LinearGradient(0, 0, w, h, new int[]{0xFF0A0B0F, 0xFF141114, 0xFF090B0E}, null, Shader.TileMode.CLAMP)
                        : new LinearGradient(0, 0, w, h, new int[]{0xFF060A14, 0xFF10132A, 0xFF070C18}, null, Shader.TileMode.CLAMP);
            }
            p.setShader(baseShader);
            p.setAlpha(255);
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);

            if (carbon) {
                // Textura diagonal fibra de carbono ligera
                p.setColor(0x16FFFFFF);
                p.setStrokeWidth(3f);
                int step = 16;
                for (int x = -h; x < w + h; x += step) {
                    c.drawLine(x, 0, x + h * 0.45f, h, p);
                }
                // Fugas de luz neon rojo + verde lima
                drawGlowSpot(c, w * 0.08f, h * 0.45f, w * 0.28f, 0x38FF1E42);
                drawGlowSpot(c, w * 0.92f, h * 0.50f, w * 0.28f, 0x2E39FF14);
                drawGlowSpot(c, w * 0.50f, h * 0.10f, w * 0.30f, 0x28FF1E42);
            } else {
                // Malla diagonal sutil + destellos de luz Open Show cian/magenta
                p.setColor(0x0D22D3EE);
                p.setStrokeWidth(1.2f);
                int step = 28;
                for (int x = -h; x < w + h; x += step) {
                    c.drawLine(x, 0, x + h * 0.55f, h, p);
                }
                drawGlowSpot(c, w * 0.12f, h * 0.72f, w * 0.30f, 0x3500F0FF);
                drawGlowSpot(c, w * 0.88f, h * 0.28f, w * 0.30f, 0x35FF007A);
                // Lineas rapidas neon en esquinas
                p.setStrokeWidth(3.5f);
                p.setColor(0x8800F0FF);
                c.drawLine(0, h * 0.70f, w * 0.16f, h * 0.50f, p);
                p.setColor(0x88FF007A);
                c.drawLine(w * 0.84f, h * 0.48f, w, h * 0.26f, p);
            }
        }

        private void drawGlowSpot(Canvas c, float cx, float cy, float r, int color) {
            p.setShader(new RadialGradient(cx, cy, Math.max(1f, r), color, 0x00000000, Shader.TileMode.CLAMP));
            p.setAlpha(255);
            c.drawCircle(cx, cy, r, p);
            p.setShader(null);
        }
    }

    // ---------- 3. Subwoofer 3D de fondo para el velocimetro ----------
    static final class SubwooferView extends View {
        private boolean carbon;
        private float energy;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        SubwooferView(Context c) { super(c); }

        void setCarbon(boolean carbon) {
            this.carbon = carbon;
            invalidate();
        }

        void setEnergy(float e01) {
            float cl = Math.max(0f, Math.min(1f, e01));
            if (Math.abs(cl - energy) > 0.02f) {
                energy = cl;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) * 0.44f;

            // Halo LED externo
            int haloA = carbon ? 0xFFFF1E42 : 0xFF00F0FF;
            int haloB = carbon ? 0xFFFFB703 : 0xFFFF007A;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(r * 0.08f);
            p.setShader(new SweepGradient(cx, cy, new int[]{haloA, haloB, haloA}, null));
            p.setAlpha(Math.round(95 + 110 * energy));
            c.drawCircle(cx, cy, r * 0.99f, p);
            p.setShader(null);

            // Chasis metalico del subwoofer
            p.setStyle(Paint.Style.FILL);
            p.setAlpha(255);
            p.setShader(new RadialGradient(cx - r * 0.2f, cy - r * 0.2f, r * 1.1f,
                    new int[]{0xFF3F4652, 0xFF1A1E26, 0xFF0B0D12}, null, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 0.93f, p);
            p.setShader(null);

            // 8 tornillos alrededor del cono
            for (int i = 0; i < 8; i++) {
                double a = Math.toRadians(i * 45 + 22.5);
                float bx = cx + (float) Math.cos(a) * (r * 0.87f);
                float by = cy + (float) Math.sin(a) * (r * 0.87f);
                p.setColor(0xFF0B0D12);
                c.drawCircle(bx, by, r * 0.032f, p);
                p.setColor(0xFF6B7280);
                c.drawCircle(bx - 1f, by - 1f, r * 0.015f, p);
            }

            // Suspension de caucho
            p.setColor(0xFF101318);
            c.drawCircle(cx, cy, r * 0.80f, p);

            // Cono concentrico acanalado
            p.setShader(new RadialGradient(cx, cy, r * 0.72f,
                    new int[]{0xFF0C0E13, 0xFF282D37, 0xFF12161D}, null, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 0.72f, p);
            p.setShader(null);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f);
            p.setColor(0x28FFFFFF);
            c.drawCircle(cx, cy, r * 0.62f, p);
            c.drawCircle(cx, cy, r * 0.50f, p);

            // Aro interno bobina LED
            p.setStrokeWidth(Math.max(2f, r * 0.03f));
            p.setColor(carbon ? 0xCCFF1E42 : 0xCC00F0FF);
            c.drawCircle(cx, cy, r * 0.39f, p);

            // Cupula central oscura para legibilidad del velocimetro
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(cx - r * 0.08f, cy - r * 0.08f, r * 0.38f,
                    new int[]{0xE6222630, 0xEE0B0E14}, null, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 0.37f, p);
            p.setShader(null);
        }
    }

    // ---------- 4. Perilla cromada giratoria interactiva (VOLUMEN MCU) ----------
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

        private float downY;
        private int startVol;
        private boolean moved;

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);

        GainKnobView(Context c) {
            super(c);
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
                int delta = Math.round(dy / (getHeight() * 0.032f));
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
            float r = Math.min(w, h) * 0.44f;
            float frac = muted ? 0f : (vol / (float) Math.max(1, maxVol));

            // Arco segmentado LED (24 segmentos)
            int segs = 24;
            int lit = Math.round(frac * segs);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Math.max(3f, r * 0.085f));
            for (int i = 0; i < segs; i++) {
                float f = i / (float) (segs - 1);
                double a = Math.toRadians(135 + 270 * f);
                float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
                int col;
                if (i < lit) {
                    if (carbon) col = f < 0.55f ? 0xFF39FF14 : (f < 0.80f ? 0xFFFFB703 : 0xFFFF1E42);
                    else col = f < 0.5f ? 0xFF00F0FF : (f < 0.85f ? 0xFFFF007A : 0xFFFFB703);
                } else {
                    col = 0x33FFFFFF;
                }
                p.setColor(col);
                c.drawLine(cx + cos * (r * 0.82f), cy + sin * (r * 0.82f),
                        cx + cos * r, cy + sin * r, p);
            }

            // Cuerpo cromado de la perilla
            p.setStyle(Paint.Style.FILL);
            p.setShader(new SweepGradient(cx, cy,
                    new int[]{0xFF6B7280, 0xFFE5E7EB, 0xFF374151, 0xFFD1D5DB, 0xFF4B5563, 0xFF6B7280}, null));
            c.drawCircle(cx, cy, r * 0.68f, p);
            p.setShader(null);

            p.setShader(new RadialGradient(cx - r * 0.14f, cy - r * 0.14f, r * 0.64f,
                    new int[]{0xFF2B313C, 0xFF10141C}, null, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 0.58f, p);
            p.setShader(null);

            // Texto central VOL / numero
            pText.setColor(muted ? 0xFFFF3B5C : 0xCC94A3B8);
            pText.setTextSize(Math.max(9f, r * 0.21f));
            c.drawText(muted ? "MUTE" : "VOL", cx, cy - r * 0.08f, pText);

            pText.setColor(muted ? 0xFFFF3B5C : Color.WHITE);
            pText.setTextSize(Math.max(15f, r * 0.44f));
            c.drawText(muted ? "×" : String.valueOf(vol), cx, cy + r * 0.30f, pText);
        }
    }

    // ---------- 5. Matriz LED VU (Open Show / SPL Carbon) ----------
    static final class MatrixSpectrumView extends View {
        private static final int COLS = 28;
        private static final int ROWS = 9;
        private boolean carbon;
        private boolean playing;
        private final float[] levels = new float[COLS];
        private Visualizer vis;
        private byte[] wave;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF cell = new RectF();

        MatrixSpectrumView(Context c) { super(c); }

        void setCarbon(boolean carbon) {
            this.carbon = carbon;
            invalidate();
        }

        void setPlaying(boolean on) {
            playing = on;
            if (on && vis == null) attachVis();
            invalidate();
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
        protected void onDetachedFromWindow() {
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
                            float t = Math.min(1f, v / 90f);
                            levels[i] = Math.max(t, levels[i] * 0.78f);
                        }
                    }
                } catch (RuntimeException ignored) { }
            }
            if (!hasReal) {
                long t = SystemClock.uptimeMillis();
                for (int i = 0; i < COLS; i++) {
                    float target = playing
                            ? (float) (0.28 + 0.62 * Math.abs(Math.sin(t * 0.0055 + i * 0.48))
                            * (0.55 + 0.45 * Math.cos(t * 0.003 + i * 0.25)))
                            : 0.12f;
                    levels[i] += (target - levels[i]) * (playing ? 0.30f : 0.16f);
                }
            }

            float gapX = Math.max(2f, w * 0.006f);
            float gapY = Math.max(2f, h * 0.045f);
            float cw = (w - gapX * (COLS - 1)) / COLS;
            float ch = (h - gapY * (ROWS - 1)) / ROWS;

            for (int col = 0; col < COLS; col++) {
                float fc = col / (float) (COLS - 1);
                int litRows = Math.max(1, Math.round(levels[col] * ROWS));
                float x = col * (cw + gapX);
                for (int row = 0; row < ROWS; row++) {
                    float fr = row / (float) (ROWS - 1);
                    float y = h - (row + 1) * ch - row * gapY;
                    cell.set(x, y, x + cw, y + ch);
                    if (row < litRows) {
                        int color;
                        if (carbon) {
                            color = fr < 0.50f ? 0xFF39FF14 : (fr < 0.80f ? 0xFFFFB703 : 0xFFFF1E42);
                        } else {
                            color = fc < 0.33f ? 0xFF00F0FF : (fc < 0.72f ? 0xFFFF007A : 0xFFFFB703);
                        }
                        p.setColor(color);
                    } else {
                        p.setColor(0x1CFFFFFF);
                    }
                    c.drawRoundRect(cell, 2f, 2f, p);
                }
            }
            if (playing) postInvalidateOnAnimation();
        }
    }
}
