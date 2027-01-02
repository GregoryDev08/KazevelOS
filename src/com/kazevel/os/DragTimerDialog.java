package com.kazevel.os;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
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
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Modo Racing / Cronometro 1/4 de milla y 0-100 km/h de alto contraste (Modo Oscuro y Modo Claro).
 * Respaldado por DragPhysicsEngine (integracion trapezoidal, parciales, trap speed, fuerza G,
 * arbol de salida opcional, grafica velocidad vs. tiempo e historial persistente por vehiculo).
 */
final class DragTimerDialog {

    private static final String PREF = "drag_racing_v2";

    private DragTimerDialog() { }

    static void show(final Activity a) {
        if (a == null || a.isFinishing()) return;
        final LauncherPrefs prefs = new LauncherPrefs(a);
        final VehicleProfile vp = prefs.activeVehicleProfile();
        final boolean night = ThemeTokens.resolveNight(prefs, null);
        final boolean light = !night;
        final int bgShell = light ? 0xF8F1F5F9 : 0xF8070B12;
        final int cardBg = light ? 0xFFFFFFFF : 0xFF101724;
        final int cardBorder = light ? 0xFFCBD5E1 : 0xFF233046;
        final int txtMain = light ? 0xFF0F172A : 0xFFF8FAFC;
        final int txtMuted = light ? 0xFF64748B : 0xFF94A3B8;
        final int accent = 0xFF0EA5E9;
        final int green = 0xFF10B981;
        final int amber = 0xFFF59E0B;
        final int red = 0xFFEF4444;

        final SharedPreferences sp = a.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        final DragPhysicsEngine engine = new DragPhysicsEngine();
        final List<DragPhysicsEngine.RunResult> history = loadHistory(sp, vp.vehicleId);
        final boolean[] useTree = {false};

        final Dialog dlg = new Dialog(a);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final ScreenProfile spf = ScreenProfile.of(a);

        LinearLayout shell = new LinearLayout(a);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(px(a, 18), px(a, 14), px(a, 18), px(a, 14));
        shell.setBackground(pill(bgShell, cardBorder, px(a, 22), px(a, 1.5f)));

        // Header
        LinearLayout hdr = new LinearLayout(a);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleWrap = new LinearLayout(a);
        titleWrap.setOrientation(LinearLayout.VERTICAL);
        titleWrap.addView(mkTxt(a, "Modo Racing · Telemetría", 19f, true, txtMain));
        final TextView gpsTv = mkTxt(a, "Verificando precisión GPS/OBD…", 11.5f, false, amber);
        titleWrap.addView(gpsTv);
        hdr.addView(titleWrap, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView closeTv = SakuraDialog.closeButton(a, dlg);
        hdr.addView(closeTv, new LinearLayout.LayoutParams(px(a, 38), px(a, 38)));
        shell.addView(hdr);

        // Selector de modos
        final LinearLayout modesRow = new LinearLayout(a);
        modesRow.setOrientation(LinearLayout.HORIZONTAL);
        modesRow.setPadding(0, px(a, 8), 0, px(a, 8));
        final DragPhysicsEngine.Mode[] modes = DragPhysicsEngine.Mode.values();
        final Button[] modeBtns = new Button[modes.length];
        final Runnable[] refreshUi = new Runnable[1];
        for (int i = 0; i < modes.length; i++) {
            final DragPhysicsEngine.Mode m = modes[i];
            Button mb = new Button(a);
            mb.setAllCaps(false);
            mb.setText(m.label);
            mb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            mb.setTypeface(Typeface.DEFAULT_BOLD);
            mb.setPadding(px(a, 10), px(a, 4), px(a, 10), px(a, 4));
            mb.setOnClickListener(v -> {
                engine.setMode(m);
                if (refreshUi[0] != null) refreshUi[0].run();
            });
            modeBtns[i] = mb;
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-2, px(a, 34));
            mlp.setMarginEnd(px(a, 6));
            modesRow.addView(mb, mlp);
        }
        android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(a);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.addView(modesRow);
        shell.addView(hsv);

        // Cuerpo principal: Velocimetro/Crono + Arbol de salida + Grafica + Historial
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.HORIZONTAL);

        // Izquierda: Velocidad gigante + Crono ms + Metricas + Botones
        LinearLayout left = new LinearLayout(a);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER_HORIZONTAL);
        left.setPadding(px(a, 16), px(a, 14), px(a, 16), px(a, 14));
        left.setBackground(pill(cardBg, cardBorder, px(a, 18), px(a, 1)));

        final TextView stateTv = mkTxt(a, "DETENIDO · LISTO PARA ARMAR", 12f, true, accent);
        left.addView(stateTv);

        // Arbol de salida (3 luces ambar + verde)
        final LinearLayout treeRow = new LinearLayout(a);
        treeRow.setOrientation(LinearLayout.HORIZONTAL);
        treeRow.setGravity(Gravity.CENTER);
        treeRow.setPadding(0, px(a, 6), 0, px(a, 4));
        final View[] lights = new View[4];
        for (int i = 0; i < 4; i++) {
            View dot = new View(a);
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            dg.setColor(0x33475569);
            dot.setBackground(dg);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(px(a, 14), px(a, 14));
            dlp.leftMargin = px(a, 6);
            dlp.rightMargin = px(a, 6);
            treeRow.addView(dot, dlp);
            lights[i] = dot;
        }
        left.addView(treeRow);

        final TextView speedTv = mkTxt(a, "0 " + vp.unitLabel(), 48f, true, txtMain);
        speedTv.setFontFeatureSettings("tnum");
        left.addView(speedTv);

        final TextView chronoTv = mkTxt(a, "0.000 s", 34f, true, green);
        chronoTv.setFontFeatureSettings("tnum");
        left.addView(chronoTv);

        LinearLayout metricsRow = new LinearLayout(a);
        metricsRow.setOrientation(LinearLayout.HORIZONTAL);
        metricsRow.setPadding(0, px(a, 10), 0, px(a, 10));
        final TextView mTop = miniMetric(a, metricsRow, "TOP SPEED", "0", accent, cardBorder, txtMuted);
        final TextView mTrap = miniMetric(a, metricsRow, "TRAP", "0", green, cardBorder, txtMuted);
        final TextView m60 = miniMetric(a, metricsRow, "0–60", "--", amber, cardBorder, txtMuted);
        final TextView m100 = miniMetric(a, metricsRow, "0–100", "--", amber, cardBorder, txtMuted);
        final TextView mG = miniMetric(a, metricsRow, "FUERZA G", "0.00 g", red, cardBorder, txtMuted);
        left.addView(metricsRow, new LinearLayout.LayoutParams(-1, -2));

        // Botones de control
        LinearLayout ctrlRow = new LinearLayout(a);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
        final TextView armBtn = mkBtn(a, "ARMAR", green, Color.WHITE);
        final TextView treeBtn = mkBtn(a, "Árbol: OFF", light ? 0xFFE2E8F0 : 0xFF1E293B, txtMain);
        final TextView resetBtn = mkBtn(a, "REINICIAR", light ? 0xFFE2E8F0 : 0xFF1E293B, txtMain);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, px(a, 44), 1f);
        clp.setMarginEnd(px(a, 6));
        ctrlRow.addView(armBtn, clp);
        ctrlRow.addView(treeBtn, clp);
        ctrlRow.addView(resetBtn, new LinearLayout.LayoutParams(0, px(a, 44), 1f));
        left.addView(ctrlRow, new LinearLayout.LayoutParams(-1, -2));

        TextView noteTv = mkTxt(a, "Uso exclusivo en pista cerrada o entorno seguro.", 10.5f, false, txtMuted);
        noteTv.setPadding(0, px(a, 8), 0, 0);
        left.addView(noteTv);

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, -1, 0.56f);
        leftLp.setMarginEnd(px(a, 12));
        body.addView(left, leftLp);

        // Derecha: Grafica velocidad vs tiempo + Historial por vehiculo
        LinearLayout right = new LinearLayout(a);
        right.setOrientation(LinearLayout.VERTICAL);

        final SpeedGraphView graph = new SpeedGraphView(a, accent, green, txtMuted, light);
        LinearLayout graphCard = new LinearLayout(a);
        graphCard.setOrientation(LinearLayout.VERTICAL);
        graphCard.setPadding(px(a, 12), px(a, 10), px(a, 12), px(a, 10));
        graphCard.setBackground(pill(cardBg, cardBorder, px(a, 18), px(a, 1)));
        graphCard.addView(mkTxt(a, "Curva velocidad vs. tiempo", 12f, true, txtMain));
        graphCard.addView(graph, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(-1, 0, 0.52f);
        gLp.bottomMargin = px(a, 10);
        right.addView(graphCard, gLp);

        LinearLayout histCard = new LinearLayout(a);
        histCard.setOrientation(LinearLayout.VERTICAL);
        histCard.setPadding(px(a, 12), px(a, 10), px(a, 12), px(a, 10));
        histCard.setBackground(pill(cardBg, cardBorder, px(a, 18), px(a, 1)));
        final TextView histTitle = mkTxt(a, "Historial · " + prefs.vehicleName(), 12.5f, true, txtMain);
        histCard.addView(histTitle);
        final TextView statsTv = mkTxt(a, "", 11.5f, false, txtMuted);
        statsTv.setPadding(0, px(a, 6), 0, 0);
        histCard.addView(statsTv);
        right.addView(histCard, new LinearLayout.LayoutParams(-1, 0, 0.48f));

        body.addView(right, new LinearLayout.LayoutParams(0, -1, 0.44f));
        shell.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));

        final Handler handler = new Handler(Looper.getMainLooper());
        final LocationManager lm = (LocationManager) a.getSystemService(Context.LOCATION_SERVICE);
        final float[] liveKmh = {0f};
        final float[] gpsAccuracyM = {999f};
        final long[] countdownStartMs = {0L};
        final DragPhysicsEngine.RunResult[] savedRef = {null};

        final Runnable updateHist = () -> {
            DragPhysicsEngine.HistoryStats hs = DragPhysicsEngine.HistoryStats.compute(history, engine.getMode());
            if (hs.count == 0) {
                statsTv.setText("Sin corridas guardadas para " + engine.getMode().label + ".");
                return;
            }
            String deltaStr = hs.count >= 2 ? "  (Δ " + DragPhysicsEngine.formatDelta(hs.deltaVsBestMs) + ")" : "";
            String text = "Última: " + DragPhysicsEngine.formatTime(hs.lastMs) + deltaStr
                    + "\nMejor tiempo (PB): " + DragPhysicsEngine.formatTime(hs.bestMs)
                    + "\nPromedio: " + DragPhysicsEngine.formatTime(hs.averageMs)
                    + "\nTop Speed histórica: " + Math.round(vp.toDisplayUnit(hs.bestTopSpeedKmh)) + " " + vp.unitLabel()
                    + "\nCorridas registradas: " + hs.count;
            statsTv.setText(text);
        };

        refreshUi[0] = () -> {
            for (int i = 0; i < modes.length; i++) {
                boolean sel = modes[i] == engine.getMode();
                modeBtns[i].setBackground(pill(sel ? accent : (light ? 0xFFE2E8F0 : 0xFF1A2436),
                        sel ? accent : cardBorder, px(a, 12), px(a, 1)));
                modeBtns[i].setTextColor(sel ? Color.WHITE : txtMain);
            }
            treeBtn.setText(useTree[0] ? "Árbol: ON" : "Árbol: OFF");
            treeRow.setVisibility(useTree[0] ? View.VISIBLE : View.INVISIBLE);
            updateHist.run();
        };

        armBtn.setOnClickListener(v -> {
            if (engine.getState() == DragPhysicsEngine.State.RUNNING) {
                engine.stopManual(SystemClock.elapsedRealtime());
            } else {
                savedRef[0] = null;
                countdownStartMs[0] = SystemClock.elapsedRealtime();
                engine.arm(useTree[0], countdownStartMs[0]);
            }
        });
        treeBtn.setOnClickListener(v -> {
            useTree[0] = !useTree[0];
            refreshUi[0].run();
        });
        resetBtn.setOnClickListener(v -> {
            savedRef[0] = null;
            engine.reset();
            graph.setSamples(engine.getSamples(), vp.maxSpeed);
            chronoTv.setText("0.000 s");
            mTop.setText("0");
            mTrap.setText("0");
            m60.setText("--");
            m100.setText("--");
            mG.setText("0.00 g");
        });

        final LocationListener gpsListener = new LocationListener() {
            @Override
            public void onLocationChanged(Location l) {
                if (l == null) return;
                if (l.hasAccuracy()) gpsAccuracyM[0] = l.getAccuracy();
                if (l.hasSpeed()) liveKmh[0] = l.getSpeed() * 3.6f;
            }
            @Override public void onStatusChanged(String p, int s, Bundle e) { }
            @Override public void onProviderEnabled(String p) { }
            @Override public void onProviderDisabled(String p) { }
        };

        if (a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED && lm != null) {
            try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 150, 0, gpsListener); } catch (Exception ignored) { }
        }

        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (!dlg.isShowing()) return;
                boolean obd = ObdScanner.isConnected();
                float obdKmh = obd ? ObdScanner.snapshot().speedKmh : -1f;
                float rawKmh = vp.pickRawSpeedKmh(liveKmh[0], obdKmh, obd);
                if (rawKmh <= 0f) rawKmh = Odometer.lastSpeedKmh();
                float calKmh = vp.applyCalibrationKmh(rawKmh);
                float disp = vp.toDisplayUnit(calKmh);
                speedTv.setText(Math.round(disp) + " " + vp.unitLabel());

                if (obd) {
                    gpsTv.setText("OBD-II conectado · Alta precisión");
                    gpsTv.setTextColor(green);
                } else if (gpsAccuracyM[0] <= 12f) {
                    gpsTv.setText(String.format(Locale.US, "GPS Alta precisión (±%.0f m)", gpsAccuracyM[0]));
                    gpsTv.setTextColor(green);
                } else {
                    gpsTv.setText("Señal GPS débil o en espera — precisión reducida");
                    gpsTv.setTextColor(amber);
                }

                long now = SystemClock.elapsedRealtime();
                engine.feed(calKmh, now);
                DragPhysicsEngine.State st = engine.getState();

                if (st == DragPhysicsEngine.State.COUNTDOWN) {
                    long dt = now - countdownStartMs[0];
                    setDot(lights[0], dt >= 0 ? amber : 0x33475569);
                    setDot(lights[1], dt >= 700 ? amber : 0x33475569);
                    setDot(lights[2], dt >= 1400 ? amber : 0x33475569);
                    setDot(lights[3], 0x33475569);
                    stateTv.setText("CUENTA REGRESIVA…");
                    stateTv.setTextColor(amber);
                } else if (st == DragPhysicsEngine.State.ARMED) {
                    setDot(lights[3], green);
                    stateTv.setText("ARMADO · ACELERA");
                    stateTv.setTextColor(green);
                } else if (st == DragPhysicsEngine.State.RUNNING) {
                    stateTv.setText("MIDIENDO · " + String.format(Locale.US, "%.0f m", engine.getDistanceM()));
                    stateTv.setTextColor(amber);
                } else if (st == DragPhysicsEngine.State.FINISHED) {
                    stateTv.setText("CORRIDA FINALIZADA");
                    stateTv.setTextColor(green);
                    DragPhysicsEngine.RunResult rr = engine.getLastResult();
                    if (rr != null && rr != savedRef[0]) {
                        savedRef[0] = rr;
                        history.add(rr);
                        saveHistory(sp, vp.vehicleId, history);
                        updateHist.run();
                    }
                } else {
                    stateTv.setText("DETENIDO · LISTO PARA ARMAR");
                    stateTv.setTextColor(accent);
                }

                chronoTv.setText(DragPhysicsEngine.formatTime(engine.getElapsedMs()));
                mTop.setText(String.valueOf(Math.round(vp.toDisplayUnit(engine.getTopSpeedKmh()))));
                mTrap.setText(String.valueOf(Math.round(vp.toDisplayUnit(engine.getTrapSpeedKmh()))));
                if (engine.getSplit60Ms() > 0) m60.setText(DragPhysicsEngine.formatTime(engine.getSplit60Ms()));
                if (engine.getSplit100Ms() > 0) m100.setText(DragPhysicsEngine.formatTime(engine.getSplit100Ms()));
                mG.setText(String.format(Locale.US, "%.2f g", engine.getCurrentG()));
                graph.setSamples(engine.getSamples(), vp.maxSpeed);

                handler.postDelayed(this, 60L);
            }
        };

        dlg.setOnDismissListener(d -> {
            handler.removeCallbacks(tick);
            if (lm != null) try { lm.removeUpdates(gpsListener); } catch (Exception ignored) { }
        });

        refreshUi[0].run();
        dlg.setContentView(shell);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (spf.widthPx * 0.94f), (int) (spf.heightPx * 0.90f));
            w.setDimAmount(light ? 0.38f : 0.70f);
        }
        dlg.show();
        handler.post(tick);
    }

    private static void setDot(View v, int col) {
        GradientDrawable dg = new GradientDrawable();
        dg.setShape(GradientDrawable.OVAL);
        dg.setColor(col);
        v.setBackground(dg);
    }

    private static TextView miniMetric(Activity a, LinearLayout row, String lbl, String val,
                                       int col, int border, int muted) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(px(a, 4), px(a, 6), px(a, 4), px(a, 6));
        box.setBackground(pill((col & 0x00FFFFFF) | 0x16000000, border, px(a, 10), px(a, 1)));
        box.addView(mkTxt(a, lbl, 8.5f, true, muted));
        TextView vTv = mkTxt(a, val, 12.5f, true, col);
        box.addView(vTv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.leftMargin = px(a, 3);
        lp.rightMargin = px(a, 3);
        row.addView(box, lp);
        return vTv;
    }

    private static TextView mkBtn(Activity a, String text, int fill, int fg) {
        TextView tv = mkTxt(a, text, 12f, true, fg);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(pill(fill, fill, px(a, 12), 0));
        tv.setClickable(true);
        return tv;
    }

    private static List<DragPhysicsEngine.RunResult> loadHistory(SharedPreferences sp, String vehicleId) {
        List<DragPhysicsEngine.RunResult> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp.getString("runs_" + vehicleId, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                DragPhysicsEngine.Mode m = DragPhysicsEngine.Mode.valueOf(
                        o.optString("mode", DragPhysicsEngine.Mode.ZERO_TO_100.name()));
                out.add(new DragPhysicsEngine.RunResult(m,
                        o.optLong("totalMs", -1), o.optLong("s60", -1), o.optLong("s100", -1),
                        o.optLong("s8", -1), o.optLong("s4", -1),
                        (float) o.optDouble("top", 0), (float) o.optDouble("trap", 0),
                        (float) o.optDouble("dist", 0), o.optLong("rx", -1),
                        (float) o.optDouble("g", 0), o.optLong("ts", 0)));
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static void saveHistory(SharedPreferences sp, String vehicleId, List<DragPhysicsEngine.RunResult> list) {
        try {
            JSONArray arr = new JSONArray();
            int start = Math.max(0, list.size() - 30);
            for (int i = start; i < list.size(); i++) {
                DragPhysicsEngine.RunResult r = list.get(i);
                arr.put(new JSONObject()
                        .put("mode", r.mode.name())
                        .put("totalMs", r.totalMs)
                        .put("s60", r.split60Ms)
                        .put("s100", r.split100Ms)
                        .put("s8", r.splitEighthMs)
                        .put("s4", r.splitQuarterMs)
                        .put("top", r.topSpeedKmh)
                        .put("trap", r.trapSpeedKmh)
                        .put("dist", r.distanceM)
                        .put("rx", r.reactionMs)
                        .put("g", r.peakG)
                        .put("ts", r.timestampMs));
            }
            sp.edit().putString("runs_" + vehicleId, arr.toString()).apply();
        } catch (Exception ignored) { }
    }

    private static final class SpeedGraphView extends View {
        private final int accent, green, muted;
        private final boolean light;
        private final Paint pGrid = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private List<DragPhysicsEngine.Sample> samples = new ArrayList<>();
        private float maxSpd = 200f;

        SpeedGraphView(Context c, int accent, int green, int muted, boolean light) {
            super(c);
            this.accent = accent;
            this.green = green;
            this.muted = muted;
            this.light = light;
            pGrid.setColor(light ? 0x220F172A : 0x22FFFFFF);
            pGrid.setStrokeWidth(1f);
            pLine.setStyle(Paint.Style.STROKE);
            pLine.setStrokeWidth(3f);
            pLine.setStrokeCap(Paint.Cap.ROUND);
            pLine.setColor(accent);
        }

        void setSamples(List<DragPhysicsEngine.Sample> s, float max) {
            this.samples = new ArrayList<>(s);
            this.maxSpd = Math.max(80f, max);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            for (int i = 1; i <= 3; i++) {
                float y = h * (i / 4f);
                c.drawLine(0, y, w, y, pGrid);
            }
            if (samples.size() < 2) return;
            long maxT = Math.max(1000L, samples.get(samples.size() - 1).elapsedMs);
            path.reset();
            for (int i = 0; i < samples.size(); i++) {
                DragPhysicsEngine.Sample s = samples.get(i);
                float x = (s.elapsedMs / (float) maxT) * (w - 8f) + 4f;
                float y = h - 6f - Math.min(1f, s.speedKmh / maxSpd) * (h - 14f);
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            c.drawPath(path, pLine);
        }
    }

    private static TextView mkTxt(Activity a, String s, float sp, boolean bold, int col) {
        TextView tv = new TextView(a);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(col);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private static GradientDrawable pill(int fill, int stroke, int rad, int strokePx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(rad);
        if (stroke != 0 && strokePx > 0) g.setStroke(strokePx, stroke);
        return g;
    }

    private static int px(Activity a, float dp) {
        return Math.round(dp * a.getResources().getDisplayMetrics().density);
    }
}
