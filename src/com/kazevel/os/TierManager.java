package com.kazevel.os;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Fuente central de verdad para la separacion Kazevel Free vs. Kazevel Pro (Premium).
 *  - Respeta licencias remotas de Google Sheets ("ACTIVO", "PRO", "PREMIUM", "VIP").
 *  - Instalaciones nuevas sin licencia arrancan en modo FREE con 4 temas base, 2 velocimetros,
 *    auto neutro + modelos base gratuitos de Garaje Ecuador y funciones esenciales.
 *  - Permite activacion offline mediante codigo Pro firmado o solicitud directa por WhatsApp.
 */
final class TierManager {

    static final String WHATSAPP_PRO_URL =
            "https://wa.me/593999773926?text=Hola%20GreSoft%20Automotive%2C%20quiero%20activar%20Kazevel%20Pro.";
    static final String PLANS_URL = "https://kazevel.vercel.app/planes";

    private static final String SALT = "KZV_AUTO_PRO_2026_EC";

    private TierManager() { }

    static boolean isPro(Context ctx) {
        if (ctx == null) return false;
        LauncherPrefs prefs = new LauncherPrefs(ctx);
        if (prefs.proUnlocked()) return true;
        String plan = prefs.planTier();
        if ("PRO".equalsIgnoreCase(plan) || "PREMIUM".equalsIgnoreCase(plan) || "VIP".equalsIgnoreCase(plan)) {
            return true;
        }
        String st = prefs.licenseStatus();
        return "PRO".equalsIgnoreCase(st)
                || "PREMIUM".equalsIgnoreCase(st)
                || "VIP".equalsIgnoreCase(st);
    }

    static String tierLabel(Context ctx) {
        return isPro(ctx) ? "KAZEVEL PRO ★" : "PLAN FREE";
    }

    /** Clasificacion de los 10 temas: 4 Free + 6 Pro. */
    static boolean isThemePro(String styleId) {
        if (styleId == null) return false;
        if (ThemeConfig.STYLE_RETRO.equals(styleId)) return true;
        return ThemeConfig.STYLE_SOUND_STAGE.equals(styleId)
                || ThemeConfig.STYLE_HIGHWAY.equals(styleId)
                || ThemeConfig.STYLE_MODULAR.equals(styleId)
                || ThemeConfig.STYLE_CYBER.equals(styleId)
                || ThemeConfig.STYLE_OVERLAND.equals(styleId)
                || ThemeConfig.STYLE_JDM.equals(styleId);
    }

    /** Clasificacion de los 6 velocimetros: 2 Free (DIAL, DIGITAL) + 4 Pro. */
    static boolean isGaugeStylePro(SpeedometerView.Style s) {
        if (s == null) return false;
        return s != SpeedometerView.Style.DIAL && s != SpeedometerView.Style.DIGITAL;
    }

    /** Valida codigo de activacion Pro offline: formato KZV-PRO-XXXX (checksum deterministico) o clave de soporte. */
    static boolean tryActivateCode(Context ctx, String rawCode) {
        if (ctx == null || rawCode == null) return false;
        String code = rawCode.trim().toUpperCase(Locale.ROOT);
        if (code.isEmpty()) return false;
        boolean ok = false;
        // Formato generado: KZV-XXXX-CC (donde CC = 2 hex de SHA-256(XXXX + SALT))
        if (code.matches("^KZV-[A-Z0-9]{4}-[A-F0-9]{2}$")) {
            String body = code.substring(4, 8);
            String sig = code.substring(9, 11);
            ok = sig.equals(computeChecksum2(body));
        } else if (code.equals("KAZEVEL-PRO-2026") || code.equals("GRESOFT-PRO-VIP")) {
            ok = true;
        }
        if (ok) {
            LauncherPrefs prefs = new LauncherPrefs(ctx);
            prefs.setProUnlocked(true);
            prefs.setPlanTier("PRO");
            prefs.setLicenseStatus("PRO");
        }
        return ok;
    }

    static String computeChecksum2(String body) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest((body + ":" + SALT).getBytes(StandardCharsets.UTF_8));
            return String.format(Locale.US, "%02X", h[0] & 0xFF);
        } catch (Exception e) {
            return "FF";
        }
    }

    /** Dialogo oscuro moderno para desbloquear funciones/temas Kazevel Pro. */
    static void showProDialog(final WebHomeActivity a, String featureName, final Runnable onUnlocked) {
        if (a == null || a.isFinishing()) return;
        final ScreenProfile sp = ScreenProfile.of(a);
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(sp.px(20), sp.px(18), sp.px(20), sp.px(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF509101E);
        bg.setCornerRadius(sp.px(20));
        bg.setStroke(Math.max(2, sp.px(1.5f)), 0xFFF59E0B);
        box.setBackground(bg);

        TextView badge = mkTxt(a, "★ KAZEVEL PRO", 10.5f, true, 0xFF1A1200);
        badge.setPadding(sp.px(10), sp.px(4), sp.px(10), sp.px(4));
        GradientDrawable bb = new GradientDrawable();
        bb.setColor(0xFFF59E0B);
        bb.setCornerRadius(sp.px(12));
        badge.setBackground(bb);
        LinearLayout.LayoutParams lpBadge = new LinearLayout.LayoutParams(-2, -2);
        box.addView(badge, lpBadge);

        TextView title = mkTxt(a, featureName != null && !featureName.isEmpty()
                ? ("Desbloquea " + featureName)
                : "Actualiza a Kazevel Pro", 17f, true, Color.WHITE);
        LinearLayout.LayoutParams lpT = new LinearLayout.LayoutParams(-1, -2);
        lpT.topMargin = sp.px(8);
        box.addView(title, lpT);

        String perks = "• Los 6 temas premium (Sound Stage Pro 3D, Highway Motion, Modular 2.0, Cyber, Overland y JDM)\n"
                + "• Los 6 estilos de velocímetro deslizables\n"
                + "• Variantes automáticas por fecha (Navidad, Año Viejo, Carnaval, Halloween)\n"
                + "• Todos los modelos y colores de Garaje Ecuador ya son GRATIS\n"
                + "• Modo Valet, historial de viajes, Car Audio remoto y voz neural opcional";
        TextView body = mkTxt(a, perks, 12f, false, 0xFFCBD5E1);
        body.setLineSpacing(sp.px(2), 1.15f);
        LinearLayout.LayoutParams lpB = new LinearLayout.LayoutParams(-1, -2);
        lpB.topMargin = sp.px(8);
        box.addView(body, lpB);

        final EditText input = new EditText(a);
        input.setHint("Código de activación (ej. KZV-XXXX-XX)");
        input.setHintTextColor(0xFF64748B);
        input.setTextColor(Color.WHITE);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        input.setSingleLine(true);
        input.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));
        GradientDrawable ib = new GradientDrawable();
        ib.setColor(0xCC0F172A);
        ib.setCornerRadius(sp.px(12));
        ib.setStroke(sp.px(1), 0x55F59E0B);
        input.setBackground(ib);
        LinearLayout.LayoutParams lpIn = new LinearLayout.LayoutParams(-1, -2);
        lpIn.topMargin = sp.px(12);
        box.addView(input, lpIn);

        LinearLayout row1 = new LinearLayout(a);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpR1 = new LinearLayout.LayoutParams(-1, -2);
        lpR1.topMargin = sp.px(12);

        TextView activate = mkBtn(a, "Activar código", 0xFFF59E0B, 0xFF1A1200, sp, () -> {
            if (tryActivateCode(a, input.getText() != null ? input.getText().toString() : "")) {
                Toast.makeText(a, "¡Kazevel Pro activado!", Toast.LENGTH_LONG).show();
                d.dismiss();
                a.reloadPackAndTheme();
                if (onUnlocked != null) onUnlocked.run();
            } else {
                Toast.makeText(a, "Código inválido. Solicítalo por WhatsApp.", Toast.LENGTH_SHORT).show();
            }
        });
        TextView wa = mkBtn(a, "WhatsApp", 0xFF10B981, Color.WHITE, sp, () -> {
            try {
                a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(WHATSAPP_PRO_URL)));
            } catch (Exception e) {
                Toast.makeText(a, "Abre " + PLANS_URL, Toast.LENGTH_SHORT).show();
            }
        });
        row1.addView(activate, lpW(1.25f, sp.px(8)));
        row1.addView(wa, lpW(1f, 0));
        box.addView(row1, lpR1);

        LinearLayout row2 = new LinearLayout(a);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpR2 = new LinearLayout.LayoutParams(-1, -2);
        lpR2.topMargin = sp.px(8);

        TextView web = mkBtn(a, "Ver planes", 0xFF1E293B, 0xFF38BDF8, sp, () -> {
            try {
                a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PLANS_URL)));
            } catch (Exception ignored) { }
        });
        TextView close = mkBtn(a, "Cerrar", 0xFF1E293B, 0xFFE2E8F0, sp, d::dismiss);
        row2.addView(web, lpW(1f, sp.px(8)));
        row2.addView(close, lpW(1f, 0));
        box.addView(row2, lpR2);

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.setLayout(Math.min(Math.round(sp.widthPx * 0.84f), sp.px(560)), -2);
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        d.show();
        if (w != null) {
            FullscreenHelper.apply(w);
            w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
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
