package com.kazevel.os;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Aviso flotante estilo Liquid Glass en la parte superior del inicio.
 * Prioridad:
 *   1. Nueva versión OTA disponible (con botón directo "Actualizar" y vista previa de notas).
 *   2. Mensaje remoto desde la nube (Google Sheets).
 *   3. Estado de descarga automática de voz offline.
 *   4. Sugerencia opcional de mapa offline (130 MB).
 */
final class Banner {

    private static final long DAY = 24L * 3600_000L;

    private final WebHomeActivity a;
    private LinearLayout view;
    private TextView text;
    private TextView subText;
    private OtaProgressDialog.ProgressBarView progressBar;
    private TextView actionBtn;
    private Runnable onTap, onClose;
    private boolean otaDlHidden;
    private int lastOtaStateSeen = RemoteManager.OTA_IDLE;

    Banner(WebHomeActivity activity) {
        a = activity;
    }

    private int px(float dp) {
        return Math.round(dp * a.getResources().getDisplayMetrics().density);
    }

    private void build() {
        view = new LinearLayout(a);
        view.setOrientation(LinearLayout.HORIZONTAL);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(px(14), px(8), px(10), px(8));

        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xF20D1B2E, 0xF20F3443});
        g.setCornerRadius(px(24));
        g.setStroke(px(1.6f), 0xFF10B981);
        view.setBackground(g);
        view.setElevation(px(12));

        LinearLayout textCol = new LinearLayout(a);
        textCol.setOrientation(LinearLayout.VERTICAL);

        text = new TextView(a);
        text.setTextColor(Color.WHITE);
        text.setTextSize(13.5f);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(text);

        subText = new TextView(a);
        subText.setTextColor(0xCCFFFFFF);
        subText.setTextSize(11f);
        subText.setSingleLine(true);
        subText.setEllipsize(TextUtils.TruncateAt.END);
        subText.setVisibility(View.GONE);
        textCol.addView(subText);

        progressBar = new OtaProgressDialog.ProgressBarView(a);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(-1, px(5));
        pbLp.topMargin = px(5);
        progressBar.setVisibility(View.GONE);
        textCol.addView(progressBar, pbLp);

        view.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));

        actionBtn = new TextView(a);
        actionBtn.setText("Ver");
        actionBtn.setTextColor(0xFF031912);
        actionBtn.setTextSize(11.5f);
        actionBtn.setTypeface(Typeface.DEFAULT_BOLD);
        actionBtn.setPadding(px(10), px(5), px(10), px(5));
        actionBtn.setBackground(SakuraDialog.pill(0xFF10B981, 0xFF10B981, px(12), 0));
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(-2, -2);
        abLp.leftMargin = px(8);
        actionBtn.setLayoutParams(abLp);
        actionBtn.setOnClickListener(v -> { if (onTap != null) onTap.run(); });
        view.addView(actionBtn);

        TextView x = new TextView(a);
        x.setText("✕");
        x.setTextColor(0xCCFFFFFF);
        x.setTextSize(16);
        x.setGravity(Gravity.CENTER);
        x.setOnClickListener(v -> {
            if (onClose != null) onClose.run();
            hide();
        });
        view.addView(x, new LinearLayout.LayoutParams(px(34), px(32)));
        view.setOnClickListener(v -> { if (onTap != null) onTap.run(); });

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                Math.min(px(620), a.getResources().getDisplayMetrics().widthPixels - px(32)),
                -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = Math.max(px(52), TopStatusBar.reservedHeightPx(a) + px(6));
        ((ViewGroup) a.getWindow().getDecorView()).addView(view, lp);
    }

    private void hide() {
        if (view != null) view.setVisibility(View.GONE);
    }

    private void show(String msg, String sub, String cta, Runnable tap, Runnable close) {
        show(msg, sub, -2, cta, tap, close);
    }

    /** progressPct: -2 oculta la barra, -1 indeterminada, 0..100 porcentaje real. */
    private void show(String msg, String sub, int progressPct, String cta, Runnable tap, Runnable close) {
        if (view == null) build();
        text.setText(msg);
        if (sub != null && !sub.isEmpty()) {
            subText.setText(sub);
            subText.setVisibility(View.VISIBLE);
        } else {
            subText.setVisibility(View.GONE);
        }
        if (progressPct >= -1) {
            progressBar.setVisibility(View.VISIBLE);
            progressBar.setProgress(progressPct);
        } else {
            progressBar.stopAnim();
            progressBar.setVisibility(View.GONE);
        }
        if (cta != null && !cta.isEmpty()) {
            actionBtn.setText(cta);
            actionBtn.setVisibility(View.VISIBLE);
        } else {
            actionBtn.setVisibility(View.GONE);
        }
        onTap = tap;
        onClose = close;
        view.setVisibility(View.VISIBLE);
    }

    /** Decide que aviso flotante mostrar (si hay alguno). */
    void refresh() {
        if (a.isFinishing()) return;
        final LauncherPrefs p = a.prefs;
        long now = System.currentTimeMillis();
        android.content.SharedPreferences s = a.getSharedPreferences("banner", android.content.Context.MODE_PRIVATE);

        RemoteManager.OtaProgress ota = RemoteManager.currentOtaProgress();
        if (ota.state != lastOtaStateSeen) {
            if (ota.state == RemoteManager.OTA_CONNECTING
                    || ota.state == RemoteManager.OTA_READY
                    || ota.state == RemoteManager.OTA_IDLE) {
                otaDlHidden = false;
            }
            lastOtaStateSeen = ota.state;
        }
        if (RemoteManager.isOtaDownloading()) {
            if (otaDlHidden) {
                hide();
                return;
            }
            int pct = ota.percent();
            String title = pct >= 0
                    ? ("⬇ Descargando v" + ota.versionName + " · " + pct + "%")
                    : ("⬇ Descargando v" + ota.versionName + "…");
            String sub;
            if (ota.state == RemoteManager.OTA_CONNECTING) {
                sub = "Conectando con el servidor…";
            } else if (ota.totalBytes > 0) {
                sub = RemoteManager.formatBytes(ota.downloadedBytes) + " / "
                        + RemoteManager.formatBytes(ota.totalBytes)
                        + " · " + RemoteManager.formatEta(ota.etaSeconds);
            } else {
                sub = RemoteManager.formatBytes(ota.downloadedBytes) + " descargados";
            }
            show(title, sub, pct, "Ver",
                    () -> OtaProgressDialog.show(a, p, null),
                    () -> otaDlHidden = true);
            return;
        }
        if (RemoteManager.isOtaReadyFor(a)) {
            if (otaDlHidden) {
                hide();
                return;
            }
            show("✅ Kazevel OS v" + ota.versionName + " lista para instalar",
                    "Descarga completa (" + RemoteManager.formatBytes(ota.downloadedBytes) + "). Toca para instalar.",
                    100, "Instalar",
                    () -> OtaProgressDialog.show(a, p, null),
                    () -> otaDlHidden = true);
            return;
        }

        int cur = RemoteManager.currentVersionCode(a);
        if (p.otaAvailableCode() > cur && !p.otaApkUrl().isEmpty() && now > s.getLong("ota_snooze", 0)) {
            String notes = p.otaNotes() == null ? "" : p.otaNotes().replace('\n', ' ').trim();
            show("⬆ Nueva versión " + p.otaAvailableName() + " disponible",
                    notes.isEmpty() ? "Toca para descargar e instalar directamente." : notes,
                    "Actualizar",
                    () -> {
                        hide();
                        OtaProgressDialog.show(a, p, null);
                    },
                    () -> s.edit().putLong("ota_snooze", System.currentTimeMillis() + DAY).apply());
            return;
        }

        final String msg = p.remoteMessage();
        if (!msg.isEmpty() && !String.valueOf(msg.hashCode()).equals(s.getString("msg_closed", ""))) {
            show("📢 " + msg, null, null, null,
                    () -> s.edit().putString("msg_closed", String.valueOf(msg.hashCode())).apply());
            return;
        }

        // Disparar descarga automática de voz en segundo plano si falta y hay internet
        if (p.tutorialDone() && p.setupDone()) {
            VoiceAutoDownloader.ensureIfNeeded(a, false);
        }
        if (VoiceAutoDownloader.isDownloading()) {
            show("🔊 Descargando voz offline… " + VoiceAutoDownloader.progress() + "%",
                    VoiceAutoDownloader.status(), null, null, this::hide);
            return;
        }

        final MapDownloader md = MapDownloader.get(a);
        if (!md.installed() && !md.running() && p.onlineMap() && now > s.getLong("map_snooze", 0)
                && p.tutorialDone() && p.setupDone()) {
            show("🗺 Mapa offline de Ecuador opcional (130 MB)",
                    "Funciona sin internet y con calles nítidas.",
                    "Descargar",
                    () -> {
                        md.start();
                        Toast.makeText(a, "Descargando mapa en segundo plano…", Toast.LENGTH_SHORT).show();
                        hide();
                    },
                    () -> s.edit().putLong("map_snooze", System.currentTimeMillis() + 7 * DAY).apply());
            return;
        }
        hide();
    }
}
