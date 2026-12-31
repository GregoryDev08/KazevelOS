package com.kazevel.os;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Pantalla completa de bloqueo "MODO ROBO ACTIVADO" (similar a la referencia del usuario).
 * Solo se desbloquea con el PIN del dueño o enviando UNLOCK desde el rastreo remoto.
 */
final class TheftLockOverlay {

    private static Dialog activeDialog;

    private TheftLockOverlay() { }

    static void show(final WebHomeActivity a) {
        if (a == null || a.isFinishing()) return;
        if (activeDialog != null && activeDialog.isShowing()) return;

        final ScreenProfile sp = ScreenProfile.of(a);
        final Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        d.setCancelable(false);
        d.setCanceledOnTouchOutside(false);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(sp.px(28), sp.px(24), sp.px(28), sp.px(24));
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF0A0205, 0xFF020408, 0xFF140208}));

        TextView title = new TextView(a);
        title.setText("MODO ROBO ACTIVADO");
        title.setTextColor(0xFFFF2A3B);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setShadowLayer(18f, 0f, 0f, 0xCCFF1E32);
        root.addView(title);

        String extra = AntiTheftManager.lockMessage(a);
        TextView sub = new TextView(a);
        sub.setText("Este vehículo está bloqueado y su ubicación está siendo rastreada."
                + (extra.isEmpty() ? "" : ("\n\n" + extra)));
        sub.setTextColor(0xFFE2E8F0);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, sp.px(12), 0, sp.px(22));
        root.addView(sub);

        final EditText pinInput = new EditText(a);
        pinInput.setHint("PIN de dueño para desbloquear");
        pinInput.setHintTextColor(0xFF64748B);
        pinInput.setTextColor(Color.WHITE);
        pinInput.setGravity(Gravity.CENTER);
        pinInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pinInput.setPadding(sp.px(14), sp.px(10), sp.px(14), sp.px(10));
        GradientDrawable ib = new GradientDrawable();
        ib.setColor(0xCC0F172A);
        ib.setCornerRadius(sp.px(12));
        ib.setStroke(sp.px(1), 0x88FF2A3B);
        pinInput.setBackground(ib);
        root.addView(pinInput, new LinearLayout.LayoutParams(sp.px(280), -2));

        TextView btn = new TextView(a);
        btn.setText("Desbloquear");
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(sp.px(18), sp.px(10), sp.px(18), sp.px(10));
        GradientDrawable bb = new GradientDrawable();
        bb.setColor(0xFF334155);
        bb.setCornerRadius(sp.px(12));
        btn.setBackground(bb);
        btn.setOnClickListener(v -> {
            String pin = pinInput.getText() != null ? pinInput.getText().toString().trim() : "";
            if (AntiTheftManager.verifyPin(a, pin)) {
                AntiTheftManager.unlockLocally(a);
                Toast.makeText(a, "Vehículo desbloqueado", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(a, "PIN incorrecto", Toast.LENGTH_SHORT).show();
                pinInput.setText("");
            }
        });
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(sp.px(200), -2);
        bLp.topMargin = sp.px(12);
        root.addView(btn, bLp);

        d.setContentView(root);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        activeDialog = d;
        d.show();
    }

    static void dismiss() {
        if (activeDialog != null) {
            try {
                if (activeDialog.isShowing()) activeDialog.dismiss();
            } catch (Exception ignored) { }
            activeDialog = null;
        }
    }
}
