package com.kazevel.os;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Cronómetro deportivo 0–60, 0–100 km/h y ¼ de milla (402 m).
 * Usa velocidad GPS de alta frecuencia (con respaldo OBD-II si está conectado),
 * guarda los mejores tiempos localmente y los sincroniza con Kazevel Air.
 */
final class DragTimerDialog {

    private static final String PREF = "drag_timer";
    private static final float QUARTER_MILE_M = 402.336f;

    private enum State { WAITING_STOP, ARMED, RUNNING, DONE }

    private DragTimerDialog() { }

    static void show(final WebHomeActivity a) {
        final SharedPreferences sp = a.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        final float d = a.getResources().getDisplayMetrics().density;
        final SakuraDialog sd = new SakuraDialog(a, "Cronómetro 0–100 / ¼ Milla", 0.78f);

        final TextView safety = new TextView(a);
        safety.setText("⚠ Usar únicamente en pista cerrada o zona segura.");
        safety.setTextColor(0xFFFBBF24);
        safety.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        safety.setGravity(Gravity.CENTER);
        sd.content.addView(safety);

        final TextView statusTv = makeTv(a, "Detén el vehículo (0 km/h) para armar", 13f, true, 0xFF38BDF8);
        statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(0, Math.round(6 * d), 0, Math.round(2 * d));
        sd.content.addView(statusTv);

        final TextView speedTv = makeTv(a, "0 km/h", 44f, true, Color.WHITE);
        speedTv.setGravity(Gravity.CENTER);
        sd.content.addView(speedTv);

        final TextView timerTv = makeTv(a, "0.00 s", 30f, true, 0xFF34D399);
        timerTv.setGravity(Gravity.CENTER);
        sd.content.addView(timerTv);

        LinearLayout grid = sd.row();
        final TextView val60 = metricTile(a, grid, "0–60 km/h", "--", 0xFF38BDF8, d);
        final TextView val100 = metricTile(a, grid, "0–100 km/h", "--", 0xFF34D399, d);
        final TextView val402 = metricTile(a, grid, "¼ Milla (402 m)", "--", 0xFFF59E0B, d);
        final TextView valMax = metricTile(a, grid, "Vel. máx.", "0 km/h", 0xFFF43F5E, d);

        final TextView bestTv = makeTv(a, formatBests(sp), 11.5f, false, 0xFFCBD5E1);
        bestTv.setGravity(Gravity.CENTER);
        bestTv.setPadding(0, Math.round(8 * d), 0, Math.round(4 * d));
        sd.content.addView(bestTv);

        final Handler handler = new Handler(Looper.getMainLooper());
        final LocationManager lm = (LocationManager) a.getSystemService(Context.LOCATION_SERVICE);

        final State[] state = {State.WAITING_STOP};
        final long[] startMs = {0L};
        final long[] lastTickMs = {0L};
        final float[] distM = {0f};
        final float[] t60 = {-1f};
        final float[] t100 = {-1f};
        final float[] t402 = {-1f};
        final int[] peakKmh = {0};
        final float[] liveKmh = {0f};
        final Location[] lastLoc = {null};

        final Runnable resetRun = () -> {
            state[0] = State.WAITING_STOP;
            startMs[0] = 0L;
            lastTickMs[0] = 0L;
            distM[0] = 0f;
            t60[0] = -1f;
            t100[0] = -1f;
            t402[0] = -1f;
            peakKmh[0] = 0;
            timerTv.setText("0.00 s");
            val60.setText("--");
            val100.setText("--");
            val402.setText("--");
            valMax.setText("0 km/h");
            statusTv.setText("Detén el vehículo (0 km/h) para armar");
            statusTv.setTextColor(0xFF38BDF8);
        };

        final Runnable saveAndFinish = () -> {
            state[0] = State.DONE;
            statusTv.setText("Carrera completada");
            statusTv.setTextColor(0xFF34D399);
            saveRun(sp, t60[0], t100[0], t402[0], peakKmh[0]);
            bestTv.setText(formatBests(sp));
            try {
                JSONObject run = new JSONObject()
                        .put("type", "drag_run")
                        .put("t60", t60[0] > 0f ? Math.round(t60[0] * 100f) / 100.0 : 0.0)
                        .put("t100", t100[0] > 0f ? Math.round(t100[0] * 100f) / 100.0 : 0.0)
                        .put("t402", t402[0] > 0f ? Math.round(t402[0] * 100f) / 100.0 : 0.0)
                        .put("maxKmh", peakKmh[0])
                        .put("ts", System.currentTimeMillis());
                SppRemoteService.sendBridgeJson(run);
            } catch (Exception ignored) { }
        };

        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                // Tomar mejor velocidad disponible (OBD si está conectado o GPS)
                float kmh = liveKmh[0];
                if (ObdScanner.isConnected()) {
                    float obdKmh = ObdScanner.snapshot().speedKmh;
                    if (obdKmh >= 0f && (kmh <= 0f || obdKmh > 0f)) kmh = obdKmh;
                } else if (kmh <= 0f) {
                    kmh = Odometer.lastSpeedKmh();
                }

                speedTv.setText(Math.round(kmh) + " km/h");
                long now = SystemClock.elapsedRealtime();

                if (state[0] == State.WAITING_STOP) {
                    if (kmh <= 2f) {
                        state[0] = State.ARMED;
                        statusTv.setText("LISTO — ACELERA");
                        statusTv.setTextColor(0xFF34D399);
                    }
                } else if (state[0] == State.ARMED) {
                    if (kmh >= 4f) {
                        state[0] = State.RUNNING;
                        startMs[0] = now;
                        lastTickMs[0] = now;
                        distM[0] = 0f;
                        statusTv.setText("MIDIENDO…");
                        statusTv.setTextColor(0xFFF59E0B);
                    }
                } else if (state[0] == State.RUNNING) {
                    float elapsedS = (now - startMs[0]) / 1000f;
                    float dtS = Math.max(0f, (now - lastTickMs[0]) / 1000f);
                    lastTickMs[0] = now;
                    distM[0] += (kmh / 3.6f) * dtS;
                    timerTv.setText(String.format(Locale.US, "%.2f s", elapsedS));

                    if (Math.round(kmh) > peakKmh[0]) {
                        peakKmh[0] = Math.round(kmh);
                        valMax.setText(peakKmh[0] + " km/h");
                    }
                    if (t60[0] < 0f && kmh >= 60f) {
                        t60[0] = elapsedS;
                        val60.setText(String.format(Locale.US, "%.2f s", elapsedS));
                    }
                    if (t100[0] < 0f && kmh >= 100f) {
                        t100[0] = elapsedS;
                        val100.setText(String.format(Locale.US, "%.2f s", elapsedS));
                    }
                    if (t402[0] < 0f && distM[0] >= QUARTER_MILE_M) {
                        t402[0] = elapsedS;
                        val402.setText(String.format(Locale.US, "%.2f s", elapsedS));
                        saveAndFinish.run();
                    } else if (elapsedS >= 45f || (t100[0] > 0f && kmh < 25f)) {
                        saveAndFinish.run();
                    }
                }

                handler.postDelayed(this, 100L);
            }
        };

        final LocationListener listener = new LocationListener() {
            @Override
            public void onLocationChanged(Location l) {
                liveKmh[0] = SpeedVolume.speedKmh(l, lastLoc[0]);
                lastLoc[0] = l;
            }
            @Override public void onStatusChanged(String p, int s, Bundle b) { }
            @Override public void onProviderEnabled(String p) { }
            @Override public void onProviderDisabled(String p) { }
        };

        if (lm != null && a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            try {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 200L, 0f, listener);
            } catch (Exception ignored) { }
        }

        LinearLayout btns = sd.row();
        sd.add(btns, sd.button("Reiniciar", 0xFF0284C7, v -> resetRun.run()));
        sd.add(btns, sd.button("Borrar récords", 0xFF334155, v -> {
            sp.edit().clear().apply();
            bestTv.setText(formatBests(sp));
            Toast.makeText(a, "Récords borrados", Toast.LENGTH_SHORT).show();
        }));
        sd.add(btns, sd.button("Cerrar", 0xFFFF2A54, v -> sd.dismiss()));

        sd.dialog.setOnDismissListener(d2 -> {
            handler.removeCallbacksAndMessages(null);
            if (lm != null) {
                try { lm.removeUpdates(listener); } catch (Exception ignored) { }
            }
        });

        handler.post(tick);
        sd.show();
    }

    private static TextView makeTv(Context c, String s, float sp, boolean bold, int color) {
        TextView tv = new TextView(c);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private static TextView metricTile(Context c, LinearLayout row, String label, String val, int accent, float d) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(Math.round(8 * d), Math.round(10 * d), Math.round(8 * d), Math.round(10 * d));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF0F172A);
        g.setCornerRadius(12 * d);
        g.setStroke(Math.max(1, Math.round(d)), (accent & 0x00FFFFFF) | 0x66000000);
        box.setBackground(g);

        TextView lTv = makeTv(c, label, 10f, true, 0xFF94A3B8);
        TextView vTv = makeTv(c, val, 16f, true, accent);
        box.addView(lTv);
        box.addView(vTv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMarginEnd(Math.round(6 * d));
        row.addView(box, lp);
        return vTv;
    }

    private static void saveRun(SharedPreferences sp, float t60, float t100, float t402, int maxKmh) {
        SharedPreferences.Editor ed = sp.edit();
        if (t60 > 0f) {
            float best = sp.getFloat("best_60", 999f);
            if (t60 < best) ed.putFloat("best_60", t60);
        }
        if (t100 > 0f) {
            float best = sp.getFloat("best_100", 999f);
            if (t100 < best) ed.putFloat("best_100", t100);
        }
        if (t402 > 0f) {
            float best = sp.getFloat("best_402", 999f);
            if (t402 < best) ed.putFloat("best_402", t402);
        }
        try {
            JSONArray old = new JSONArray(sp.getString("runs", "[]"));
            JSONArray next = new JSONArray();
            String dt = new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date());
            next.put(new JSONObject()
                    .put("fecha", dt)
                    .put("t60", t60 > 0f ? Math.round(t60 * 100f) / 100.0 : 0.0)
                    .put("t100", t100 > 0f ? Math.round(t100 * 100f) / 100.0 : 0.0)
                    .put("t402", t402 > 0f ? Math.round(t402 * 100f) / 100.0 : 0.0)
                    .put("max", maxKmh));
            for (int i = 0; i < old.length() && next.length() < 10; i++) next.put(old.get(i));
            ed.putString("runs", next.toString());
        } catch (Exception ignored) { }
        ed.apply();
    }

    private static String formatBests(SharedPreferences sp) {
        float b60 = sp.getFloat("best_60", -1f);
        float b100 = sp.getFloat("best_100", -1f);
        float b402 = sp.getFloat("best_402", -1f);
        return String.format(Locale.US, "RÉCORDS  ·  0–60: %s  ·  0–100: %s  ·  ¼ Milla: %s",
                b60 > 0f ? String.format(Locale.US, "%.2fs", b60) : "--",
                b100 > 0f ? String.format(Locale.US, "%.2fs", b100) : "--",
                b402 > 0f ? String.format(Locale.US, "%.2fs", b402) : "--");
    }
}
