package com.kazevel.os;

import android.app.Dialog;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/**
 * Consola visual profesional de diagnóstico OBD-II (ELM327) integrada en Kazevel OS.
 */
final class ObdDialog {

    private static final int BG = 0xF5060B16;
    private static final int CARD = 0xCC0F172A;
    private static final int CYAN = 0xFF00E5FF;
    private static final int GREEN = 0xFF10B981;
    private static final int AMBER = 0xFFF59E0B;
    private static final int RED = 0xFFFF2A54;
    private static final int MUTED = 0xFF94A3B8;

    private ObdDialog() { }

    static void show(final WebHomeActivity a) {
        if (a == null || a.isFinishing()) return;
        a.hideAllEmbeddedWindows();
        final ScreenProfile sp = ScreenProfile.of(a);
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout shell = new LinearLayout(a);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(sp.px(16), sp.px(14), sp.px(16), sp.px(12));
        shell.setBackground(round(BG, 0x5500E5FF, sp.px(20), Math.max(2, sp.px(1.5f))));

        LinearLayout hdr = new LinearLayout(a);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleCol = new LinearLayout(a);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(txt(a, "Escáner OBD-II Pro · ELM327", 16f, true, Color.WHITE));
        final TextView statusTv = txt(a, "Desconectado", 11f, true, AMBER);
        titleCol.addView(statusTv);
        hdr.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView close = btn(a, sp, "✕", 0x33FFFFFF, Color.WHITE, d::dismiss);
        hdr.addView(close, new LinearLayout.LayoutParams(sp.px(38), sp.px(34)));
        shell.addView(hdr, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        svLp.topMargin = sp.px(10);
        shell.addView(sv, svLp);

        // Fila 1 de indicadores en vivo
        LinearLayout r1 = row(a, sp.px(8));
        final TextView vRpm = gaugeCard(a, sp, r1, "RPM MOTOR", CYAN);
        final TextView vCool = gaugeCard(a, sp, r1, "TEMP. MOTOR", AMBER);
        final TextView vVolt = gaugeCard(a, sp, r1, "VOLTAJE", GREEN);
        final TextView vSpd = gaugeCard(a, sp, r1, "VELOCIDAD ECU", 0xFF38BDF8);
        body.addView(r1);

        // Fila 2 de indicadores
        LinearLayout r2 = row(a, sp.px(8));
        final TextView vLoad = gaugeCard(a, sp, r2, "CARGA MOTOR", 0xFFA855F7);
        final TextView vThr = gaugeCard(a, sp, r2, "ACELERADOR", 0xFFEC4899);
        final TextView vInt = gaugeCard(a, sp, r2, "ADMISIÓN", CYAN);
        final TextView vFuel = gaugeCard(a, sp, r2, "TANQUE ECU", GREEN);
        body.addView(r2);

        // Botones de acción
        LinearLayout actions = row(a, sp.px(10));
        final TextView btnConn = btn(a, sp, "Conectar OBD", CYAN, 0xFF04242E, () -> {
            if (ObdScanner.isConnected()) {
                ObdScanner.disconnect();
            } else {
                showAdapterPicker(a);
            }
        });
        final TextView btnScan = btn(a, sp, "Escanear fallas (DTC)", AMBER, 0xFF1A1200, () -> {
            if (!ObdScanner.isConnected()) {
                Toast.makeText(a, "Conecta primero tu adaptador OBD-II", Toast.LENGTH_SHORT).show();
                return;
            }
            ObdScanner.requestScanDtcs();
            Toast.makeText(a, "Escaneando códigos de falla…", Toast.LENGTH_SHORT).show();
        });
        final TextView btnClear = btn(a, sp, "Borrar DTC", RED, Color.WHITE, () -> {
            if (!ObdScanner.isConnected()) return;
            final SakuraDialog sd = new SakuraDialog(a, "Confirmar borrado de fallas", 0.5f);
            sd.label("Esto enviará el comando Modo 04 para apagar la luz Check Engine. ¿Continuar?");
            LinearLayout rr = sd.row();
            sd.add(rr, sd.button("Cancelar", 0xFF334155, v -> sd.dismiss()));
            sd.add(rr, sd.button("Sí, borrar", RED, v -> {
                ObdScanner.requestClearDtcs();
                sd.dismiss();
            }));
            sd.show();
        });
        final TextView btnReprobe = btn(a, sp, "Re-probar ECU", 0xFF334155, Color.WHITE, () -> {
            if (!ObdScanner.isConnected()) {
                Toast.makeText(a, "Conecta primero tu adaptador OBD-II", Toast.LENGTH_SHORT).show();
                return;
            }
            ObdScanner.requestReprobe();
            Toast.makeText(a, "Re-probando protocolos ELM327 / Corsa…", Toast.LENGTH_SHORT).show();
        });
        actions.addView(btnConn, lpW(1f, sp.px(8)));
        actions.addView(btnScan, lpW(1.2f, sp.px(8)));
        actions.addView(btnClear, lpW(0.9f, sp.px(8)));
        actions.addView(btnReprobe, lpW(1f, 0));
        body.addView(actions);

        // Panel de DTCs
        final LinearLayout dtcHost = new LinearLayout(a);
        dtcHost.setOrientation(LinearLayout.VERTICAL);
        dtcHost.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));
        dtcHost.setBackground(round(CARD, 0x33FFFFFF, sp.px(14), sp.px(1)));
        LinearLayout.LayoutParams dtcLp = new LinearLayout.LayoutParams(-1, -2);
        dtcLp.topMargin = sp.px(10);
        body.addView(dtcHost, dtcLp);

        // Panel de Diagnóstico ELM327 / Corsa
        final LinearLayout diagHost = new LinearLayout(a);
        diagHost.setOrientation(LinearLayout.VERTICAL);
        diagHost.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));
        diagHost.setBackground(round(CARD, 0x3300E5FF, sp.px(14), sp.px(1)));
        LinearLayout.LayoutParams diagLp = new LinearLayout.LayoutParams(-1, -2);
        diagLp.topMargin = sp.px(10);
        body.addView(diagHost, diagLp);

        final ObdScanner.Listener listener = snap -> {
            if (a.isFinishing() || !d.isShowing()) return;
            statusTv.setText(snap.connected ? ("● " + snap.status + " · " + snap.deviceName) : ("○ " + snap.status));
            statusTv.setTextColor(snap.ecuReady ? GREEN : (snap.connected ? CYAN : AMBER));
            btnConn.setText(snap.connected ? "Desconectar" : "Conectar OBD");

            vRpm.setText(snap.ecuReady ? String.valueOf(snap.rpm) : "--");
            vCool.setText(snap.coolantC > -100 ? (snap.coolantC + " °C") : "--");
            vVolt.setText(snap.voltageV > 0 ? String.format(Locale.US, "%.1f V", snap.voltageV) : "--");
            vSpd.setText((snap.ecuReady && snap.speedKmh >= 0) ? (snap.speedKmh + " km/h") : "--");
            vLoad.setText(snap.engineLoadPct >= 0 ? (snap.engineLoadPct + "%") : "--");
            vThr.setText(snap.throttlePct >= 0 ? (snap.throttlePct + "%") : "--");
            vInt.setText(snap.intakeC > -100 ? (snap.intakeC + " °C") : "--");
            vFuel.setText(snap.fuelPct >= 0 ? (snap.fuelPct + "%") : "--");

            dtcHost.removeAllViews();
            dtcHost.addView(txt(a, "CÓDIGOS DE FALLA (DTC)", 10.5f, true, MUTED));
            if (snap.dtcCodes.isEmpty()) {
                dtcHost.addView(txt(a, snap.ecuReady
                        ? "Sin fallas registradas en la ECU (o pulsa Escanear fallas)."
                        : (snap.connected
                            ? "Adaptador conectado en modo solo voltaje (sin respuesta ECU OBD-II)."
                            : "Conecta un adaptador Bluetooth ELM327 para diagnosticar la ECU."),
                        12f, false, snap.ecuReady ? GREEN : MUTED));
            } else {
                for (String code : snap.dtcCodes) {
                    TextView row = txt(a, "⚠ " + code + " — " + ObdScanner.describeDtc(code), 12f, true, 0xFFFCA5A5);
                    row.setPadding(0, sp.px(4), 0, 0);
                    dtcHost.addView(row);
                }
            }

            diagHost.removeAllViews();
            diagHost.addView(txt(a, "DIAGNÓSTICO ELM327 / CORSA", 10.5f, true, CYAN));
            TextView logTv = new TextView(a);
            logTv.setTypeface(Typeface.MONOSPACE);
            logTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            logTv.setTextColor(0xFFE2E8F0);
            logTv.setPadding(0, sp.px(6), 0, 0);
            logTv.setText(snap.diagLog.isEmpty()
                    ? "Vincula tu ELM327 en Bluetooth (PIN 1234 o 0000), gira el switch a ON y pulsa Conectar OBD para detectar chip, voltaje y protocolos Corsa/GM."
                    : snap.diagLog);
            diagHost.addView(logTv);
        };

        d.setOnDismissListener(dialog -> ObdScanner.removeListener(listener));
        d.setContentView(shell);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(Math.round(sp.widthPx * 0.92f), Math.round(sp.heightPx * 0.88f));
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        d.show();
        if (w != null) {
            FullscreenHelper.apply(w);
            w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        ObdScanner.addListener(listener);
        listener.onObdUpdate(ObdScanner.snapshot());
    }

    private static void showAdapterPicker(final WebHomeActivity a) {
        List<BluetoothDevice> list = ObdScanner.listPairedAdapters();
        final SakuraDialog sd = new SakuraDialog(a, "Elegir adaptador OBD-II Bluetooth", 0.6f);
        if (list.isEmpty()) {
            sd.label("No hay dispositivos Bluetooth emparejados.\nVincula tu adaptador ELM327 / OBD-II en Ajustes de Bluetooth.");
        } else {
            for (final BluetoothDevice dev : list) {
                final String name = (dev.getName() == null || dev.getName().isEmpty()) ? dev.getAddress() : dev.getName();
                boolean likely = ObdScanner.isLikelyObd(name);
                sd.fullButton((likely ? "⚡ " : "") + name + " (" + dev.getAddress() + ")",
                        likely ? GREEN : 0xFF334155, v -> {
                            ObdScanner.connect(a, dev.getAddress(), name);
                            sd.dismiss();
                        });
            }
        }
        sd.fullButton("Cerrar", RED, v -> sd.dismiss());
        sd.show();
    }

    private static TextView gaugeCard(Context c, ScreenProfile sp, LinearLayout row, String label, int accent) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(sp.px(10), sp.px(10), sp.px(10), sp.px(10));
        card.setBackground(round(CARD, 0x33FFFFFF, sp.px(14), sp.px(1)));
        card.addView(txt(c, label, 9.5f, true, MUTED));
        TextView val = txt(c, "--", 18f, true, accent);
        val.setPadding(0, sp.px(3), 0, 0);
        card.addView(val);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        if (row.getChildCount() > 0) lp.setMarginStart(sp.px(8));
        row.addView(card, lp);
        return val;
    }

    private static LinearLayout row(Context c, int topPx) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = topPx;
        r.setLayoutParams(lp);
        return r;
    }

    private static TextView txt(Context c, String s, float sp, boolean bold, int col) {
        TextView tv = new TextView(c);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(col);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private static TextView btn(Context c, ScreenProfile sp, String s, int bg, int fg, Runnable r) {
        TextView tv = txt(c, s, 12f, true, fg);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(sp.px(12), sp.px(9), sp.px(12), sp.px(9));
        tv.setBackground(round(bg, 0x44FFFFFF, sp.px(12), sp.px(1)));
        tv.setOnClickListener(v -> r.run());
        return tv;
    }

    private static GradientDrawable round(int fill, int stroke, int r, int sw) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(r);
        if (sw > 0) g.setStroke(sw, stroke);
        return g;
    }

    private static LinearLayout.LayoutParams lpW(float w, int endPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, w);
        lp.setMarginEnd(endPx);
        return lp;
    }
}
