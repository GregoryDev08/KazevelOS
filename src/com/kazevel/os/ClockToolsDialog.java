package com.kazevel.os;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Menú unificado de reloj accesible al tocar cualquier hora del launcher (los 8 temas o la barra
 * Liquid Glass). Incluye 3 pestañas:
 *   1. Hora local (HH:mm:ss en vivo, fecha completa y zona horaria + acceso a Calendario)
 *   2. Cronómetro (persiste en segundo plano con vueltas recientes)
 *   3. Temporizador (presets rápidos, ajuste ±10s/±1m, alerta sonora al finalizar)
 */
final class ClockToolsDialog {

    private static final int TAB_CLOCK = 0;
    private static final int TAB_STOPWATCH = 1;
    private static final int TAB_TIMER = 2;

    private static final int CYAN = 0xFF06B6D4;
    private static final int GREEN = 0xFF10B981;
    private static final int AMBER = 0xFFF59E0B;
    private static final int RED = 0xFFEF4444;
    private static final int SLATE = 0xFF334155;
    private static final int MUTED = 0xB8FFFFFF;

    // Estado persistente del cronómetro (sigue corriendo aunque cierres el diálogo)
    private static boolean swRunning;
    private static long swStartElapsed;
    private static long swAccumulated;
    private static final List<String> swLaps = new ArrayList<>();

    // Estado persistente del temporizador (avisa al terminar aunque cierres el diálogo)
    private static boolean tmRunning;
    private static long tmEndElapsed;
    private static long tmRemainingMs = 5 * 60 * 1000L;
    private static long tmPresetMs = 5 * 60 * 1000L;
    private static final Handler globalHandler = new Handler(Looper.getMainLooper());
    private static Runnable globalTimerAlert;

    private static int lastTab = TAB_CLOCK;

    private ClockToolsDialog() { }

    static void show(final Activity a) {
        if (a == null || a.isFinishing()) return;
        if (a instanceof WebHomeActivity) ((WebHomeActivity) a).hideAllEmbeddedWindows();
        final SakuraDialog sd = new SakuraDialog(a, "Reloj y Herramientas", 0.68f);

        // Pestañas superiores
        LinearLayout tabsRow = sd.row();
        final Button tabClock = sd.button("Hora local", UiPalette.accent, null);
        final Button tabSw = sd.button("Cronómetro", GREEN, null);
        final Button tabTm = sd.button("Temporizador", AMBER, null);
        sd.add(tabsRow, tabClock);
        sd.add(tabsRow, tabSw);
        sd.add(tabsRow, tabTm);

        // Contenedor de la pestaña activa
        final LinearLayout panelClock = makePanel(a);
        final LinearLayout panelSw = makePanel(a);
        final LinearLayout panelTm = makePanel(a);
        sd.content.addView(panelClock);
        sd.content.addView(panelSw);
        sd.content.addView(panelTm);

        final SimpleDateFormat hmsFmt = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
        final SimpleDateFormat dateFmt = new SimpleDateFormat("EEEE, d 'de' MMMM 'de' yyyy", new Locale("es", "EC"));

        // ---------- TAB 1: HORA LOCAL ----------
        final TextView tvBigTime = makeReadout(a, 54f);
        panelClock.addView(tvBigTime);

        final TextView tvFullDate = makeSub(a, 17f, Color.WHITE);
        tvFullDate.setPadding(0, sd.px(6), 0, sd.px(2));
        panelClock.addView(tvFullDate);

        TimeZone tz = TimeZone.getDefault();
        int offsetHrs = tz.getOffset(System.currentTimeMillis()) / 3600000;
        String tzLabel = String.format(Locale.US, "GMT%+d  ·  %s", offsetHrs, tz.getID());
        final TextView tvTz = makeSub(a, 13.5f, MUTED);
        tvTz.setText(tzLabel);
        tvTz.setPadding(0, 0, 0, sd.px(14));
        panelClock.addView(tvTz);

        LinearLayout clockActions = makeRow(a, sd);
        sd.add(clockActions, sd.button("Abrir calendario", CYAN, v -> {
            sd.dismiss();
            if (a instanceof WebHomeActivity) CalendarDialog.show((WebHomeActivity) a);
        }));
        panelClock.addView(clockActions);

        // ---------- TAB 2: CRONÓMETRO ----------
        final TextView tvSw = makeReadout(a, 52f);
        panelSw.addView(tvSw);

        LinearLayout swActions = makeRow(a, sd);
        final Button btnSwToggle = sd.button("", GREEN, null);
        final Button btnSwLap = sd.button("Vuelta", CYAN, null);
        final Button btnSwReset = sd.button("Reiniciar", SLATE, null);
        sd.add(swActions, btnSwToggle);
        sd.add(swActions, btnSwLap);
        sd.add(swActions, btnSwReset);
        panelSw.addView(swActions);

        final TextView tvLaps = new TextView(a);
        tvLaps.setTextColor(0xDDFFFFFF);
        tvLaps.setTextSize(15f);
        tvLaps.setTypeface(Typeface.MONOSPACE);
        tvLaps.setGravity(Gravity.CENTER);
        tvLaps.setPadding(0, sd.px(8), 0, 0);
        panelSw.addView(tvLaps);

        // ---------- TAB 3: TEMPORIZADOR ----------
        final TextView tvTm = makeReadout(a, 52f);
        panelTm.addView(tvTm);

        // Presets rápidos
        LinearLayout presetRow = makeRow(a, sd);
        int[] presetMins = {1, 3, 5, 10, 15, 30};
        final Button[] presetBtns = new Button[presetMins.length];
        for (int i = 0; i < presetMins.length; i++) {
            final long ms = presetMins[i] * 60_000L;
            Button pb = sd.button(presetMins[i] + "m", CYAN, null);
            pb.setTextSize(14f);
            pb.setPadding(sd.px(4), sd.px(6), sd.px(4), sd.px(6));
            presetBtns[i] = pb;
            sd.add(presetRow, pb);
            pb.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                setTimerPreset(a.getApplicationContext(), ms);
            });
        }
        panelTm.addView(presetRow);

        // Ajuste fino ±1m / ±10s
        LinearLayout adjRow = makeRow(a, sd);
        sd.add(adjRow, sd.button("−1m", SLATE, v -> adjustTimer(-60_000L)));
        sd.add(adjRow, sd.button("−10s", SLATE, v -> adjustTimer(-10_000L)));
        sd.add(adjRow, sd.button("+10s", SLATE, v -> adjustTimer(10_000L)));
        sd.add(adjRow, sd.button("+1m", SLATE, v -> adjustTimer(60_000L)));
        panelTm.addView(adjRow);

        LinearLayout tmActions = makeRow(a, sd);
        final Button btnTmToggle = sd.button("", AMBER, null);
        final Button btnTmReset = sd.button("Reiniciar", SLATE, null);
        sd.add(tmActions, btnTmToggle);
        sd.add(tmActions, btnTmReset);
        panelTm.addView(tmActions);

        // Botón cerrar
        LinearLayout foot = sd.row();
        sd.add(foot, sd.button("Cerrar", SLATE, v -> sd.dismiss()));

        // Selección de pestañas
        final int[] curTab = {lastTab};
        final Runnable paintTabs = () -> {
            lastTab = curTab[0];
            panelClock.setVisibility(curTab[0] == TAB_CLOCK ? View.VISIBLE : View.GONE);
            panelSw.setVisibility(curTab[0] == TAB_STOPWATCH ? View.VISIBLE : View.GONE);
            panelTm.setVisibility(curTab[0] == TAB_TIMER ? View.VISIBLE : View.GONE);
            styleTab(tabClock, curTab[0] == TAB_CLOCK, UiPalette.accent, sd);
            styleTab(tabSw, curTab[0] == TAB_STOPWATCH, GREEN, sd);
            styleTab(tabTm, curTab[0] == TAB_TIMER, AMBER, sd);
        };
        tabClock.setOnClickListener(v -> { curTab[0] = TAB_CLOCK; paintTabs.run(); });
        tabSw.setOnClickListener(v -> { curTab[0] = TAB_STOPWATCH; paintTabs.run(); });
        tabTm.setOnClickListener(v -> { curTab[0] = TAB_TIMER; paintTabs.run(); });
        paintTabs.run();

        // Actualización en vivo
        final Handler uiHandler = new Handler(Looper.getMainLooper());
        final Runnable render = new Runnable() {
            @Override
            public void run() {
                if (!sd.dialog.isShowing()) return;

                // 1) Hora local con segundos resaltados
                Date now = new Date();
                String hms = hmsFmt.format(now);
                SpannableString span = new SpannableString(hms);
                if (hms.length() >= 8) {
                    span.setSpan(new RelativeSizeSpan(0.68f), 5, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    span.setSpan(new ForegroundColorSpan(UiPalette.accent), 5, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                tvBigTime.setText(span);
                String ds = dateFmt.format(now);
                if (!ds.isEmpty()) ds = Character.toUpperCase(ds.charAt(0)) + ds.substring(1);
                tvFullDate.setText(ds);

                // 2) Cronómetro
                long elapsed = currentStopwatchMs();
                tvSw.setText(formatStopwatch(elapsed));
                tvSw.setTextColor(swRunning ? 0xFF6EE7B7 : Color.WHITE);
                btnSwToggle.setText(swRunning ? "Pausar" : (elapsed > 0 ? "Continuar" : "Iniciar"));
                btnSwLap.setEnabled(swRunning);
                btnSwLap.setAlpha(swRunning ? 1f : 0.45f);
                if (swLaps.isEmpty()) {
                    tvLaps.setText("Sin vueltas registradas");
                    tvLaps.setTextColor(0x66FFFFFF);
                } else {
                    StringBuilder sb = new StringBuilder();
                    int limit = Math.min(swLaps.size(), 6);
                    for (int i = 0; i < limit; i++) {
                        if (i > 0) sb.append('\n');
                        sb.append(swLaps.get(i));
                    }
                    tvLaps.setText(sb.toString());
                    tvLaps.setTextColor(0xE6FFFFFF);
                }

                // 3) Temporizador
                long rem = currentTimerRemainingMs();
                tvTm.setText(formatTimer(rem));
                int tmColor = rem == 0 ? RED : (tmRunning && rem <= 10_000L ? AMBER : Color.WHITE);
                tvTm.setTextColor(tmColor);
                btnTmToggle.setText(tmRunning ? "Pausar" : (rem > 0 && rem < tmPresetMs ? "Continuar" : "Iniciar"));
                btnTmToggle.setEnabled(rem > 0 || tmRunning);
                btnTmToggle.setAlpha((rem > 0 || tmRunning) ? 1f : 0.45f);

                uiHandler.postDelayed(this, 100L);
            }
        };

        // Acciones cronómetro
        btnSwToggle.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (swRunning) {
                swAccumulated += SystemClock.elapsedRealtime() - swStartElapsed;
                swRunning = false;
            } else {
                swStartElapsed = SystemClock.elapsedRealtime();
                swRunning = true;
            }
        });
        btnSwLap.setOnClickListener(v -> {
            if (!swRunning) return;
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            int num = swLaps.size() + 1;
            swLaps.add(0, String.format(Locale.US, "Vuelta %d   %s", num, formatStopwatch(currentStopwatchMs())));
            if (swLaps.size() > 10) swLaps.remove(swLaps.size() - 1);
        });
        btnSwReset.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            swRunning = false;
            swAccumulated = 0L;
            swLaps.clear();
        });

        // Acciones temporizador
        btnTmToggle.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            Context appCtx = a.getApplicationContext();
            if (tmRunning) {
                tmRemainingMs = currentTimerRemainingMs();
                tmRunning = false;
                cancelGlobalTimerAlert();
            } else {
                if (tmRemainingMs <= 0L) tmRemainingMs = tmPresetMs;
                tmEndElapsed = SystemClock.elapsedRealtime() + tmRemainingMs;
                tmRunning = true;
                scheduleGlobalTimerAlert(appCtx, tmRemainingMs);
            }
        });
        btnTmReset.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            tmRunning = false;
            tmRemainingMs = tmPresetMs;
            cancelGlobalTimerAlert();
        });

        sd.dialog.setOnDismissListener(d -> uiHandler.removeCallbacks(render));
        sd.show();
        uiHandler.post(render);
    }

    private static void setTimerPreset(Context appCtx, long ms) {
        tmRunning = false;
        cancelGlobalTimerAlert();
        tmPresetMs = ms;
        tmRemainingMs = ms;
    }

    private static void adjustTimer(long deltaMs) {
        if (tmRunning) {
            long rem = Math.max(0L, currentTimerRemainingMs() + deltaMs);
            tmEndElapsed = SystemClock.elapsedRealtime() + rem;
            tmRemainingMs = rem;
            tmPresetMs = Math.max(10_000L, rem);
        } else {
            tmRemainingMs = Math.max(10_000L, Math.min(24 * 3600_000L, tmRemainingMs + deltaMs));
            tmPresetMs = tmRemainingMs;
        }
    }

    private static long currentStopwatchMs() {
        return swRunning ? swAccumulated + (SystemClock.elapsedRealtime() - swStartElapsed) : swAccumulated;
    }

    private static long currentTimerRemainingMs() {
        if (!tmRunning) return Math.max(0L, tmRemainingMs);
        long rem = tmEndElapsed - SystemClock.elapsedRealtime();
        if (rem <= 0L) {
            tmRunning = false;
            tmRemainingMs = 0L;
            return 0L;
        }
        return rem;
    }

    private static void scheduleGlobalTimerAlert(final Context appCtx, long delayMs) {
        cancelGlobalTimerAlert();
        globalTimerAlert = () -> {
            if (!tmRunning) return;
            if (SystemClock.elapsedRealtime() + 100L < tmEndElapsed) {
                globalHandler.postDelayed(globalTimerAlert, Math.max(100L, tmEndElapsed - SystemClock.elapsedRealtime()));
                return;
            }
            tmRunning = false;
            tmRemainingMs = 0L;
            Toast.makeText(appCtx, "⏱ ¡Temporizador finalizado!", Toast.LENGTH_LONG).show();
            playDoneBeep();
        };
        globalHandler.postDelayed(globalTimerAlert, Math.max(100L, delayMs));
    }

    private static void cancelGlobalTimerAlert() {
        if (globalTimerAlert != null) {
            globalHandler.removeCallbacks(globalTimerAlert);
            globalTimerAlert = null;
        }
    }

    private static void playDoneBeep() {
        try {
            final ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90);
            tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 600);
            globalHandler.postDelayed(() -> {
                try { tg.release(); } catch (RuntimeException ignored) { }
            }, 800L);
        } catch (RuntimeException ignored) { }
    }

    private static String formatStopwatch(long ms) {
        long totalSec = ms / 1000L;
        long cs = (ms % 1000L) / 10L;
        long s = totalSec % 60L;
        long m = (totalSec / 60L) % 60L;
        long h = totalSec / 3600L;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d.%02d", h, m, s, cs);
        return String.format(Locale.US, "%02d:%02d.%02d", m, s, cs);
    }

    private static String formatTimer(long ms) {
        long totalSec = (ms + 999L) / 1000L;
        long s = totalSec % 60L;
        long m = (totalSec / 60L) % 60L;
        long h = totalSec / 3600L;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    private static LinearLayout makePanel(Context c) {
        LinearLayout ll = new LinearLayout(c);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER_HORIZONTAL);
        return ll;
    }

    /** Fila horizontal sin agregar automáticamente a sd.content (a diferencia de sd.row()). */
    private static LinearLayout makeRow(Context c, SakuraDialog sd) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = sd.px(10);
        row.setLayoutParams(lp);
        return row;
    }

    private static TextView makeReadout(Context c, float sp) {
        TextView tv = new TextView(c);
        tv.setTextSize(sp);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setFontFeatureSettings("tnum");
        tv.setTextColor(Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setIncludeFontPadding(false);
        int padV = Math.round(14f * c.getResources().getDisplayMetrics().density);
        tv.setPadding(0, padV, 0, padV / 2);
        return tv;
    }

    private static TextView makeSub(Context c, float sp, int color) {
        TextView tv = new TextView(c);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setGravity(Gravity.CENTER);
        return tv;
    }

    private static void styleTab(Button b, boolean selected, int color, SakuraDialog sd) {
        int fill = selected ? ((color & 0x00FFFFFF) | 0x55000000) : 0x1AFFFFFF;
        int stroke = selected ? color : 0x33FFFFFF;
        b.setBackground(SakuraDialog.pill(fill, stroke, sd.px(14), sd.px(selected ? 2f : 1f)));
        b.setTextColor(selected ? Color.WHITE : 0xBBFFFFFF);
    }
}
