package com.gresoft.carlauncher;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/**
 * Diálogo de Historial de Viajes + Modo Estacionamiento / Valet (con PIN de 4 dígitos).
 */
final class TripValetDialog {

    private static final int GREEN = 0xFF10B981;
    private static final int AMBER = 0xFFF59E0B;
    private static final int CYAN = 0xFF06B6D4;
    private static final int RED = 0xFFEF4444;
    private static final int SLATE = 0xFF334155;

    private TripValetDialog() { }

    static void show(final Activity a) {
        final SakuraDialog sd = new SakuraDialog(a, "Viajes y Modo Valet", 0.74f);
        final boolean valetOn = ValetManager.isActive(a);

        // ----- Sección Valet -----
        String valetStatus = valetOn
                ? String.format(Locale.US, "MODO VALET ACTIVO\nMáx: %.0f km/h  ·  Recorrido: %.2f km  (límite %.0f km/h / %.1f km)",
                ValetManager.recordedMaxSpeed(a), ValetManager.recordedDistKm(a),
                ValetManager.maxSpeedLimit(a), ValetManager.maxDistLimitKm(a))
                : String.format(Locale.US, "Modo Valet inactivo · Límites actuales: %.0f km/h y %.1f km (PIN configurable)",
                ValetManager.maxSpeedLimit(a), ValetManager.maxDistLimitKm(a));

        TextView box = new TextView(a);
        box.setText(valetStatus);
        box.setTextColor(Color.WHITE);
        box.setTextSize(14f);
        box.setGravity(Gravity.CENTER);
        box.setPadding(sd.px(12), sd.px(10), sd.px(12), sd.px(10));
        box.setBackground(SakuraDialog.pill(valetOn ? 0x33EF4444 : 0x2206B6D4, valetOn ? RED : CYAN, sd.px(14), sd.px(1.2f)));
        sd.content.addView(box);

        LinearLayout vRow = sd.row();
        if (valetOn) {
            sd.add(vRow, sd.button("Desactivar Valet (PIN)", GREEN, v -> {
                sd.dismiss();
                showPinDialog(a, true);
            }));
        } else {
            sd.add(vRow, sd.button("Activar Modo Valet", AMBER, v -> {
                ValetManager.activate(a);
                Toast.makeText(a, "Modo Valet activado", Toast.LENGTH_SHORT).show();
                sd.dismiss();
                show(a);
            }));
            sd.add(vRow, sd.button("Cambiar PIN", SLATE, v -> {
                sd.dismiss();
                showPinDialog(a, false);
            }));
        }

        // ----- Historial de viajes -----
        TextView hTitle = sd.text("Historial reciente de viajes", 16f, true);
        hTitle.setPadding(0, sd.px(10), 0, sd.px(4));
        sd.content.addView(hTitle);

        if (TripHistoryStore.isActive()) {
            sd.label(String.format(Locale.US, "En curso: %.2f km · Máx %.0f km/h",
                    TripHistoryStore.activeDistanceKm(), TripHistoryStore.activeMaxSpeed()));
        }

        List<TripHistoryStore.Trip> trips = TripHistoryStore.list(a);
        if (trips.isEmpty()) {
            sd.label("Aún no hay viajes registrados. Se guardan automáticamente al conducir (> 8 km/h).");
        } else {
            int max = Math.min(trips.size(), 12);
            for (int i = 0; i < max; i++) {
                TextView row = new TextView(a);
                row.setText(TripHistoryStore.formatTripLine(trips.get(i)));
                row.setTextColor(0xE6FFFFFF);
                row.setTextSize(13.5f);
                row.setPadding(sd.px(10), sd.px(6), sd.px(10), sd.px(6));
                row.setBackground(SakuraDialog.pill(0x1EFFFFFF, 0x33FFFFFF, sd.px(10), sd.px(1)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.topMargin = sd.px(5);
                sd.content.addView(row, lp);
            }
            LinearLayout cRow = sd.row();
            sd.add(cRow, sd.button("Limpiar historial", RED, v -> {
                if (ValetManager.isActive(a)) {
                    Toast.makeText(a, "Desactiva el Modo Valet primero", Toast.LENGTH_SHORT).show();
                    return;
                }
                TripHistoryStore.clear(a);
                sd.dismiss();
                show(a);
            }));
        }

        sd.fullButton("Cerrar", SLATE, v -> sd.dismiss());
        sd.show();
    }

    private static void showPinDialog(final Activity a, final boolean deactivate) {
        final SakuraDialog sd = new SakuraDialog(a,
                deactivate ? "PIN para desactivar Valet" : "Nuevo PIN (4 dígitos)", 0.52f);
        final EditText input = sd.input("Ej: 1234", "", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        Button ok = sd.fullButton(deactivate ? "Confirmar" : "Guardar PIN", GREEN, v -> {
            String p = input.getText().toString().trim();
            if (deactivate) {
                if (ValetManager.deactivate(a, p)) {
                    Toast.makeText(a, "Modo Valet desactivado", Toast.LENGTH_SHORT).show();
                    sd.dismiss();
                } else {
                    Toast.makeText(a, "PIN incorrecto", Toast.LENGTH_SHORT).show();
                }
            } else if (p.matches("\\d{4}")) {
                ValetManager.setPin(a, p);
                Toast.makeText(a, "PIN actualizado", Toast.LENGTH_SHORT).show();
                sd.dismiss();
                show(a);
            } else {
                Toast.makeText(a, "Ingresa exactamente 4 dígitos", Toast.LENGTH_SHORT).show();
            }
        });
        ok.setTextSize(16f);
        sd.fullButton("Cancelar", SLATE, v -> sd.dismiss());
        sd.show();
    }
}
