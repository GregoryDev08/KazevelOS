package com.kazevel.os;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;

/**
 * Diálogo modal con barra de progreso en vivo para actualizaciones OTA de Kazevel OS:
 * porcentaje, MB descargados/totales, velocidad, ETA, segundo plano, cancelación e instalación directa.
 */
final class OtaProgressDialog {

    private static WeakReference<Dialog> activeDialogRef = new WeakReference<>(null);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private OtaProgressDialog() { }

    static void show(final WebHomeActivity a, final LauncherPrefs prefs, final RemoteManager.SyncCallback cb) {
        if (a == null || a.isFinishing()) return;

        Dialog existing = activeDialogRef.get();
        if (existing != null && existing.isShowing()) {
            return;
        }

        final ScreenProfile sp = ScreenProfile.of(a);
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCanceledOnTouchOutside(true);

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(sp.px(20), sp.px(18), sp.px(20), sp.px(16));
        final GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF509101E);
        bg.setCornerRadius(sp.px(20));
        bg.setStroke(Math.max(2, sp.px(1.5f)), 0xFF00E5FF);
        box.setBackground(bg);

        final TextView badge = mkTxt(a, "⬇ ACTUALIZACIÓN OTA", 10.5f, true, 0xFF04242E);
        badge.setPadding(sp.px(10), sp.px(4), sp.px(10), sp.px(4));
        final GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(0xFF00E5FF);
        badgeBg.setCornerRadius(sp.px(12));
        badge.setBackground(badgeBg);
        box.addView(badge, new LinearLayout.LayoutParams(-2, -2));

        final TextView title = mkTxt(a, "Preparando actualización…", 17f, true, Color.WHITE);
        LinearLayout.LayoutParams lpTitle = new LinearLayout.LayoutParams(-1, -2);
        lpTitle.topMargin = sp.px(10);
        box.addView(title, lpTitle);

        final TextView notesTv = mkTxt(a, "", 11.5f, false, 0xFF94A3B8);
        notesTv.setMaxLines(2);
        notesTv.setEllipsize(TextUtils.TruncateAt.END);
        notesTv.setLineSpacing(sp.px(1.5f), 1.15f);
        LinearLayout.LayoutParams lpNotes = new LinearLayout.LayoutParams(-1, -2);
        lpNotes.topMargin = sp.px(4);
        box.addView(notesTv, lpNotes);

        final ProgressBarView bar = new ProgressBarView(a);
        LinearLayout.LayoutParams lpBar = new LinearLayout.LayoutParams(-1, sp.px(14));
        lpBar.topMargin = sp.px(14);
        box.addView(bar, lpBar);

        LinearLayout statsRow = new LinearLayout(a);
        statsRow.setOrientation(LinearLayout.HORIZONTAL);
        statsRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lpStats = new LinearLayout.LayoutParams(-1, -2);
        lpStats.topMargin = sp.px(10);

        final TextView pctTv = mkTxt(a, "0%", 20f, true, 0xFF00E5FF);
        statsRow.addView(pctTv, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout sizeCol = new LinearLayout(a);
        sizeCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lpSizeCol = new LinearLayout.LayoutParams(0, -2, 1f);
        lpSizeCol.setMarginStart(sp.px(12));
        final TextView bytesTv = mkTxt(a, "0 B", 12f, true, Color.WHITE);
        final TextView speedTv = mkTxt(a, "", 10.5f, false, 0xFF94A3B8);
        sizeCol.addView(bytesTv);
        sizeCol.addView(speedTv);
        statsRow.addView(sizeCol, lpSizeCol);

        final TextView etaTv = mkTxt(a, "Calculando…", 11.5f, true, 0xFFCBD5E1);
        etaTv.setGravity(Gravity.END);
        statsRow.addView(etaTv, new LinearLayout.LayoutParams(-2, -2));
        box.addView(statsRow, lpStats);

        final TextView statusTv = mkTxt(a, "Conectando con el servidor…", 11.5f, false, 0xFFCBD5E1);
        LinearLayout.LayoutParams lpSt = new LinearLayout.LayoutParams(-1, -2);
        lpSt.topMargin = sp.px(10);
        box.addView(statusTv, lpSt);

        final LinearLayout btnRow = new LinearLayout(a);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpBtnRow = new LinearLayout.LayoutParams(-1, -2);
        lpBtnRow.topMargin = sp.px(14);
        box.addView(btnRow, lpBtnRow);

        final boolean[] sawDownloading = {false};
        final boolean[] autoLaunched = {false};
        final int[] renderedMode = {-1};

        final RemoteManager.OtaProgressListener listener = new RemoteManager.OtaProgressListener() {
            @Override
            public void onOtaProgress(RemoteManager.OtaProgress p) {
                if (a.isFinishing() || !d.isShowing()) return;
                String verLabel = p.versionName.isEmpty() ? prefs.otaAvailableName() : p.versionName;
                String notes = !p.notes.isEmpty() ? p.notes : prefs.otaNotes();
                notes = notes == null ? "" : notes.replace('\n', ' ').trim();
                if (!notes.isEmpty()) {
                    notesTv.setText(notes);
                    notesTv.setVisibility(View.VISIBLE);
                } else {
                    notesTv.setVisibility(View.GONE);
                }

                if (p.state == RemoteManager.OTA_CONNECTING) {
                    sawDownloading[0] = true;
                    bg.setStroke(Math.max(2, sp.px(1.5f)), 0xFF00E5FF);
                    badgeBg.setColor(0xFF00E5FF);
                    badge.setTextColor(0xFF04242E);
                    badge.setText("⬇ ACTUALIZACIÓN OTA");
                    title.setText("Descargando Kazevel OS v" + verLabel);
                    bar.setProgress(-1);
                    pctTv.setTextColor(0xFF00E5FF);
                    pctTv.setText("…");
                    bytesTv.setText("Conectando…");
                    speedTv.setText("GitHub Releases");
                    etaTv.setText("Preparando…");
                    statusTv.setTextColor(0xFF94A3B8);
                    statusTv.setText("Estableciendo conexión segura con el servidor.");
                    if (renderedMode[0] != 1) {
                        renderedMode[0] = 1;
                        btnRow.removeAllViews();
                        btnRow.addView(mkBtn(a, "Segundo plano", 0xFF0E7490, Color.WHITE, sp, d::dismiss), lpW(1.25f, sp.px(8)));
                        btnRow.addView(mkBtn(a, "Cancelar", 0xFF334155, 0xFFFCA5A5, sp, () -> {
                            RemoteManager.cancelOtaDownload();
                            d.dismiss();
                        }), lpW(1f, 0));
                    }
                } else if (p.state == RemoteManager.OTA_DOWNLOADING) {
                    sawDownloading[0] = true;
                    int pct = p.percent();
                    bg.setStroke(Math.max(2, sp.px(1.5f)), 0xFF00E5FF);
                    badgeBg.setColor(0xFF00E5FF);
                    badge.setTextColor(0xFF04242E);
                    badge.setText("⬇ DESCARGANDO");
                    title.setText("Descargando Kazevel OS v" + verLabel);
                    bar.setProgress(pct);
                    pctTv.setTextColor(0xFF00E5FF);
                    pctTv.setText(pct >= 0 ? (pct + "%") : "…");
                    bytesTv.setText(p.totalBytes > 0
                            ? (RemoteManager.formatBytes(p.downloadedBytes) + " / " + RemoteManager.formatBytes(p.totalBytes))
                            : RemoteManager.formatBytes(p.downloadedBytes));
                    String spd = RemoteManager.formatSpeed(p.speedBps);
                    speedTv.setText(spd.isEmpty() ? "Midendo velocidad…" : spd);
                    etaTv.setText(RemoteManager.formatEta(p.etaSeconds));
                    statusTv.setTextColor(0xFFCBD5E1);
                    statusTv.setText("Puedes seguir usando el radio mientras descarga en segundo plano.");
                    if (renderedMode[0] != 1) {
                        renderedMode[0] = 1;
                        btnRow.removeAllViews();
                        btnRow.addView(mkBtn(a, "Segundo plano", 0xFF0E7490, Color.WHITE, sp, d::dismiss), lpW(1.25f, sp.px(8)));
                        btnRow.addView(mkBtn(a, "Cancelar", 0xFF334155, 0xFFFCA5A5, sp, () -> {
                            RemoteManager.cancelOtaDownload();
                            d.dismiss();
                        }), lpW(1f, 0));
                    }
                } else if (p.state == RemoteManager.OTA_READY) {
                    bg.setStroke(Math.max(2, sp.px(1.5f)), 0xFF10B981);
                    badgeBg.setColor(0xFF10B981);
                    badge.setTextColor(0xFF042F1E);
                    badge.setText("✓ LISTA PARA INSTALAR");
                    title.setText("Kazevel OS v" + verLabel + " lista");
                    bar.setProgress(100);
                    pctTv.setTextColor(0xFF10B981);
                    pctTv.setText("100%");
                    bytesTv.setText(RemoteManager.formatBytes(p.downloadedBytes));
                    speedTv.setText("Descarga completa");
                    etaTv.setText("¡Lista!");
                    statusTv.setTextColor(0xFF6EE7B7);
                    statusTv.setText("El paquete está listo. Pulsa \"Instalar ahora\" para actualizar.");
                    final java.io.File file = p.readyFile;
                    if (renderedMode[0] != 2) {
                        renderedMode[0] = 2;
                        btnRow.removeAllViews();
                        btnRow.addView(mkBtn(a, "Instalar ahora", 0xFF10B981, 0xFF042F1E, sp, () -> {
                            RemoteManager.launchOtaInstaller(a, file);
                            d.dismiss();
                        }), lpW(1.35f, sp.px(8)));
                        btnRow.addView(mkBtn(a, "Cerrar", 0xFF1E293B, 0xFFE2E8F0, sp, d::dismiss), lpW(1f, 0));
                    }
                    if (sawDownloading[0] && !autoLaunched[0] && file != null && file.isFile()) {
                        autoLaunched[0] = true;
                        MAIN.postDelayed(() -> {
                            if (!a.isFinishing() && d.isShowing()) {
                                RemoteManager.launchOtaInstaller(a, file);
                            }
                        }, 350L);
                    }
                } else if (p.state == RemoteManager.OTA_ERROR) {
                    bg.setStroke(Math.max(2, sp.px(1.5f)), 0xFFEF4444);
                    badgeBg.setColor(0xFFEF4444);
                    badge.setTextColor(Color.WHITE);
                    badge.setText("⚠ ERROR DE DESCARGA");
                    title.setText("No se pudo descargar v" + verLabel);
                    bar.setProgress(0);
                    pctTv.setTextColor(0xFFFCA5A5);
                    pctTv.setText("!");
                    bytesTv.setText("Interrumpida");
                    speedTv.setText("Revisa el Wi-Fi");
                    etaTv.setText("");
                    statusTv.setTextColor(0xFFFCA5A5);
                    statusTv.setText(p.errorMessage.isEmpty() ? "Error de conexión." : p.errorMessage);
                    if (renderedMode[0] != 3) {
                        renderedMode[0] = 3;
                        btnRow.removeAllViews();
                        btnRow.addView(mkBtn(a, "Reintentar", 0xFF00E5FF, 0xFF04242E, sp, () ->
                                RemoteManager.startOtaDownload(a, prefs, cb)), lpW(1.25f, sp.px(8)));
                        btnRow.addView(mkBtn(a, "Cerrar", 0xFF1E293B, 0xFFE2E8F0, sp, d::dismiss), lpW(1f, 0));
                    }
                }
            }
        };

        d.setOnDismissListener(dialog -> {
            RemoteManager.removeOtaListener(listener);
            bar.stopAnim();
            if (activeDialogRef.get() == d) activeDialogRef = new WeakReference<>(null);
        });

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(Math.min(Math.round(sp.widthPx * 0.82f), sp.px(540)), -2);
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        activeDialogRef = new WeakReference<>(d);
        d.show();
        if (w != null) {
            FullscreenHelper.apply(w);
            w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }

        RemoteManager.addOtaListener(listener);
        RemoteManager.OtaProgress cur = RemoteManager.currentOtaProgress();
        int targetCode = prefs.otaAvailableCode();
        if (cur.state == RemoteManager.OTA_CONNECTING
                || cur.state == RemoteManager.OTA_DOWNLOADING
                || (cur.state == RemoteManager.OTA_READY && cur.versionCode == targetCode)) {
            listener.onOtaProgress(cur);
        } else {
            RemoteManager.startOtaDownload(a, prefs, cb);
        }
    }

    /** Barra de progreso redondeada con degradado cian→esmeralda y modo indeterminado animado. */
    static final class ProgressBarView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF fillRect = new RectF();
        private int progress = -1;
        private float indetPos = 0f;
        private boolean animating = false;
        private final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (!animating || !isAttachedToWindow()) {
                    animating = false;
                    return;
                }
                indetPos += 0.032f;
                if (indetPos > 1.35f) indetPos = -0.35f;
                invalidate();
                postDelayed(this, 25L);
            }
        };

        ProgressBarView(Context c) {
            super(c);
            trackPaint.setColor(0xFF1E293B);
        }

        void setProgress(int pct) {
            int clamped = pct < 0 ? -1 : Math.min(100, pct);
            if (clamped == progress) return;
            progress = clamped;
            if (progress < 0) startAnim();
            else stopAnim();
            invalidate();
        }

        private void startAnim() {
            if (!animating) {
                animating = true;
                post(tick);
            }
        }

        void stopAnim() {
            animating = false;
            removeCallbacks(tick);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (progress < 0) startAnim();
        }

        @Override
        protected void onDetachedFromWindow() {
            stopAnim();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w > 0) {
                fillPaint.setShader(new LinearGradient(0, 0, w, 0,
                        new int[]{0xFF00E5FF, 0xFF10B981}, null, Shader.TileMode.CLAMP));
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = h / 2f;
            rect.set(0, 0, w, h);
            canvas.drawRoundRect(rect, r, r, trackPaint);

            if (progress < 0) {
                float segW = w * 0.32f;
                float left = Math.max(0f, indetPos * w);
                float right = Math.min(w, (indetPos * w) + segW);
                if (right > left) {
                    fillRect.set(left, 0, right, h);
                    canvas.drawRoundRect(fillRect, r, r, fillPaint);
                }
            } else if (progress > 0) {
                float fillW = Math.max(h, w * (progress / 100f));
                fillRect.set(0, 0, Math.min(w, fillW), h);
                canvas.drawRoundRect(fillRect, r, r, fillPaint);
            }
        }
    }

    private static TextView mkTxt(Context c, String s, float spSz, boolean bold, int color) {
        TextView tv = new TextView(c);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSz);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private static TextView mkBtn(Context c, String s, int bg, int fg, ScreenProfile sp, Runnable r) {
        TextView tv = mkTxt(c, s, 12.5f, true, fg);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(sp.px(12));
        tv.setBackground(g);
        tv.setOnClickListener(v -> r.run());
        return tv;
    }

    private static LinearLayout.LayoutParams lpW(float w, int endPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, w);
        lp.setMarginEnd(endPx);
        return lp;
    }
}
