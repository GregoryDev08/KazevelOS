package com.kazevel.os;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Menú separado con todas las funciones del control de la alarma Bluetooth
 * (Cerrar, Abrir, Maletero, Sonar alarma, Modo silencio), accesible manteniendo pulsado
 * cualquiera de los 2 botones de la pantalla de inicio o desde Ajustes.
 */
final class AlarmMenuDialog {

    private static final int GREEN = 0xFF10B981;
    private static final int PINK = 0xFF38BDF8;
    private static final int CYAN = 0xFF06B6D4;
    private static final int AMBER = 0xFFF59E0B;
    private static final int SLATE = 0xFF94A3B8;

    private AlarmMenuDialog() { }

    static void show(final WebHomeActivity a) {
        a.hideAllEmbeddedWindows();
        final SakuraDialog sd = new SakuraDialog(a, "Control de Alarma", 0.66f);

        boolean ready = SppRemoteService.alarmReady();
        String statusText = SppRemoteService.alarmStatusReason();

        TextView statusBadge = new TextView(a);
        statusBadge.setText(ready ? "● " + statusText : "○ " + statusText);
        statusBadge.setTextColor(ready ? 0xFF6EE7B7 : 0xFFFCD34D);
        statusBadge.setTextSize(13.5f);
        statusBadge.setTypeface(Typeface.DEFAULT_BOLD);
        statusBadge.setGravity(Gravity.CENTER);
        statusBadge.setPadding(sd.px(12), sd.px(8), sd.px(12), sd.px(8));
        statusBadge.setBackground(SakuraDialog.pill(
                ready ? 0x2810B981 : 0x28F59E0B,
                ready ? GREEN : AMBER,
                sd.px(12), sd.px(1)));
        LinearLayout.LayoutParams lpBadge = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpBadge.setMargins(0, 0, 0, sd.px(12));
        sd.content.addView(statusBadge, lpBadge);

        // Fila 1: Cerrar / Abrir
        LinearLayout r1 = sd.row();
        sd.add(r1, actionTile(a, sd, R.drawable.tb_lock, "Cerrar puertas", "lock", PINK, ready));
        sd.add(r1, actionTile(a, sd, R.drawable.tb_unlock, "Abrir puertas", "unlock", GREEN, ready));

        // Fila 2: Maletero / Sonar alarma
        LinearLayout r2 = sd.row();
        sd.add(r2, actionTile(a, sd, R.drawable.ic_alarm_trunk, "Maletero", "trunk", CYAN, ready));
        sd.add(r2, actionTile(a, sd, R.drawable.ic_alarm_siren, "Sonar alarma", "find", AMBER, ready));

        // Fila 3: Modo silencio
        LinearLayout r3 = sd.row();
        sd.add(r3, actionTile(a, sd, R.drawable.ic_alarm_mute, "Modo silencio", "mute", SLATE, ready));

        sd.label("La alarma Bluetooth es unidireccional: \"Señal enviada\" confirma que el celular transmitió la ráfaga BLE, pero el carro no devuelve estado real de puertas.");

        LinearLayout foot = sd.row();
        sd.add(foot, sd.button("Cerrar menú", 0xFF334155, v -> sd.dismiss()));
        sd.show();
    }

    private static View actionTile(
            final Context ctx,
            final SakuraDialog sd,
            int iconRes,
            final String label,
            final String action,
            int accent,
            boolean ready
    ) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(sd.px(12), sd.px(14), sd.px(12), sd.px(14));
        tile.setBackground(SakuraDialog.pill(
                (accent & 0x00FFFFFF) | (ready ? 0x33000000 : 0x18000000),
                ready ? accent : 0x44FFFFFF,
                sd.px(16), sd.px(1.5f)));
        tile.setAlpha(ready ? 1f : 0.62f);
        tile.setClickable(true);

        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setColorFilter(ready ? accent : 0xAAFFFFFF);
        LinearLayout.LayoutParams lpIv = new LinearLayout.LayoutParams(sd.px(34), sd.px(34));
        lpIv.setMargins(0, 0, 0, sd.px(6));
        tile.addView(iv, lpIv);

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(15f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tile.addView(tv);

        tile.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (!SppRemoteService.sendAlarmCommand(action)) {
                Toast.makeText(ctx, SppRemoteService.alarmStatusReason(), Toast.LENGTH_SHORT).show();
            }
        });
        return tile;
    }
}
