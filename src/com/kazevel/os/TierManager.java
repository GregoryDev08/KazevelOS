package com.kazevel.os;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Fuente central de verdad para la separación Kazevel Free vs. Kazevel Pro.
 *  - Activación segura en línea mediante códigos de un solo uso validados en Google Sheets.
 *  - Sin claves maestras ni validaciones offline predecibles en el APK.
 *  - Mantiene Pro activo offline una vez canjeado y respeta revocaciones o expiraciones al sincronizar.
 */
final class TierManager {

    static final String WHATSAPP_BASE_URL = "https://wa.me/593999773926?text=";
    static final String PLANS_URL = "https://kazevel.vercel.app/planes";

    interface RedeemCallback {
        void onResult(boolean ok, String message);
    }

    private TierManager() { }

    static boolean isPro(Context ctx) {
        if (ctx == null) return false;
        LauncherPrefs prefs = new LauncherPrefs(ctx);
        String exp = prefs.proExpiresAt();
        if (exp != null && exp.matches("\\d{4}-\\d{2}-\\d{2}")) {
            String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
            if (today.compareTo(exp) > 0) {
                prefs.setProUnlocked(false);
                prefs.setPlanTier("FREE");
                prefs.setProCode("");
                prefs.setProExpiresAt("");
                return false;
            }
        }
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

    /** Clasificación de los 10 temas: 4 Free + 6 Pro (y Retro). */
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

    /** Clasificación de los 6 velocímetros: 2 Free (DIAL, DIGITAL) + 4 Pro. */
    static boolean isGaugeStylePro(SpeedometerView.Style s) {
        if (s == null) return false;
        return s != SpeedometerView.Style.DIAL && s != SpeedometerView.Style.DIGITAL;
    }

    static String normalizeCode(String raw) {
        if (raw == null) return "";
        String cleaned = raw.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
        if (cleaned.matches("^KZV[A-Z0-9]{8}$")) {
            return "KZV-" + cleaned.substring(3, 7) + "-" + cleaned.substring(7, 11);
        }
        return cleaned;
    }

    /** Canjea un código de un solo uso contra el backend de Google Apps Script. */
    static void redeemCodeAsync(Context ctx, String rawCode, final RedeemCallback cb) {
        if (ctx == null || cb == null) return;
        final Context app = ctx.getApplicationContext();
        final String code = normalizeCode(rawCode);
        if (!code.matches("^KZV-[A-Z0-9]{4}-[A-Z0-9]{4}$")) {
            cb.onResult(false, "Formato inválido. Usa KZV-XXXX-XXXX.");
            return;
        }
        if (!RemoteManager.isOnline(app)) {
            cb.onResult(false, "Conecta el radio a Wi-Fi para activar el código.");
            return;
        }

        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                LauncherPrefs prefs = new LauncherPrefs(app);
                String deviceId = prefs.deviceId(app);
                int verCode = RemoteManager.currentVersionCode(app);
                String verName = RemoteManager.currentVersionName(app);
                String base = prefs.remoteUrl();
                String sep = base.contains("?") ? "&" : "?";
                String fullUrl = base + sep
                        + "action=redeem"
                        + "&code=" + URLEncoder.encode(code, "UTF-8")
                        + "&id=" + URLEncoder.encode(deviceId, "UTF-8")
                        + "&v=" + verCode
                        + "&vn=" + URLEncoder.encode(verName, "UTF-8");

                String body = RemoteManager.httpGetString(fullUrl, 15000);
                JSONObject root = new JSONObject(body);
                boolean ok = root.optBoolean("ok", false);
                boolean redeemed = root.optBoolean("redeemed", false);

                if (ok && redeemed) {
                    String plan = root.optString("plan", "PRO").trim().toUpperCase(Locale.ROOT);
                    if (plan.isEmpty()) plan = "PRO";
                    String expira = root.optString("expira_en", "").trim();
                    String cliente = root.optString("cliente", "").trim();
                    String msg = root.optString("message", "¡Kazevel Pro activado en este vehículo!");

                    prefs.setProUnlocked(true);
                    prefs.setPlanTier(plan);
                    prefs.setLicenseStatus("ACTIVO");
                    prefs.setProCode(code);
                    prefs.setProExpiresAt(expira);
                    if (!cliente.isEmpty()) prefs.setClientName(cliente);

                    main.post(() -> cb.onResult(true, msg));
                } else if (ok) {
                    main.post(() -> cb.onResult(false,
                            "El servidor aún no tiene actualizado el módulo de códigos (Code.gs)."));
                } else {
                    String err = root.optString("error", "Código inválido o ya utilizado.");
                    main.post(() -> cb.onResult(false, err));
                }
            } catch (Exception e) {
                String msg = "No se pudo validar el código: " + (e.getMessage() != null ? e.getMessage() : "Error de red");
                main.post(() -> cb.onResult(false, msg));
            }
        }).start();
    }

    private static String whatsappUrlForDevice(String deviceId) {
        String text = "Hola GreSoft Automotive, quiero activar Kazevel Pro. Mi ID de equipo es: " + deviceId;
        try {
            return WHATSAPP_BASE_URL + URLEncoder.encode(text, "UTF-8");
        } catch (Exception e) {
            return WHATSAPP_BASE_URL + "Hola%20GreSoft%20Automotive%2C%20quiero%20activar%20Kazevel%20Pro.";
        }
    }

    /** Diálogo oscuro optimizado para pantallas horizontales (el campo de código siempre queda visible sobre el teclado). */
    static void showProDialog(final WebHomeActivity a, String featureName, final Runnable onUnlocked) {
        if (a == null || a.isFinishing()) return;
        final ScreenProfile sp = ScreenProfile.of(a);
        final LauncherPrefs prefs = new LauncherPrefs(a);
        final String deviceId = prefs.deviceId(a);
        final boolean alreadyPro = isPro(a);

        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout outer = new LinearLayout(a);
        outer.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF509101E);
        bg.setCornerRadius(sp.px(20));
        bg.setStroke(Math.max(2, sp.px(1.5f)), alreadyPro ? 0xFF10B981 : 0xFFF59E0B);
        outer.setBackground(bg);

        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(sp.px(20), sp.px(16), sp.px(20), sp.px(14));
        scroll.addView(box, new ScrollView.LayoutParams(-1, -2));
        outer.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout topRow = new LinearLayout(a);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = mkTxt(a, alreadyPro ? "★ KAZEVEL PRO ACTIVO" : "★ KAZEVEL PRO", 10.5f, true,
                alreadyPro ? 0xFF042F1E : 0xFF1A1200);
        badge.setPadding(sp.px(10), sp.px(4), sp.px(10), sp.px(4));
        GradientDrawable bb = new GradientDrawable();
        bb.setColor(alreadyPro ? 0xFF10B981 : 0xFFF59E0B);
        bb.setCornerRadius(sp.px(12));
        badge.setBackground(bb);
        topRow.addView(badge, new LinearLayout.LayoutParams(-2, -2));

        TextView idChip = mkTxt(a, "ID: " + deviceId, 10.5f, true, 0xFF38BDF8);
        idChip.setGravity(Gravity.END);
        LinearLayout.LayoutParams lpId = new LinearLayout.LayoutParams(0, -2, 1f);
        lpId.setMarginStart(sp.px(8));
        topRow.addView(idChip, lpId);
        box.addView(topRow, new LinearLayout.LayoutParams(-1, -2));

        TextView title = mkTxt(a, alreadyPro
                ? "Tu vehículo tiene Kazevel Pro"
                : (featureName != null && !featureName.isEmpty()
                    ? ("Desbloquea " + featureName)
                    : "Actualiza a Kazevel Pro"), 16.5f, true, Color.WHITE);
        LinearLayout.LayoutParams lpT = new LinearLayout.LayoutParams(-1, -2);
        lpT.topMargin = sp.px(8);
        box.addView(title, lpT);

        if (alreadyPro) {
            String boundCode = prefs.proCode();
            String exp = prefs.proExpiresAt();
            String info = "• Plan actual: " + prefs.planTier() + "\n"
                    + "• Código vinculado: " + (boundCode.isEmpty() ? "Asignado por servidor" : boundCode) + "\n"
                    + "• Vigencia: " + (exp.isEmpty() ? "Permanente" : ("Hasta " + exp)) + "\n"
                    + "• ID de equipo: " + deviceId;
            TextView body = mkTxt(a, info, 12.5f, false, 0xFFCBD5E1);
            body.setLineSpacing(sp.px(3), 1.18f);
            LinearLayout.LayoutParams lpB = new LinearLayout.LayoutParams(-1, -2);
            lpB.topMargin = sp.px(8);
            box.addView(body, lpB);

            final TextView statusTv = mkTxt(a, "", 11.5f, false, 0xFF94A3B8);
            LinearLayout.LayoutParams lpSt = new LinearLayout.LayoutParams(-1, -2);
            lpSt.topMargin = sp.px(10);
            box.addView(statusTv, lpSt);

            LinearLayout rowBtns = new LinearLayout(a);
            rowBtns.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lpR = new LinearLayout.LayoutParams(-1, -2);
            lpR.topMargin = sp.px(12);

            final TextView[] verifyHolder = new TextView[1];
            verifyHolder[0] = mkBtn(a, "↻ Verificar licencia", 0xFF0E7490, Color.WHITE, sp, () -> {
                verifyHolder[0].setEnabled(false);
                verifyHolder[0].setAlpha(0.6f);
                statusTv.setTextColor(0xFF38BDF8);
                statusTv.setText("Consultando servidor...");
                RemoteManager.syncNow(a, prefs, true, (ok, summary) -> {
                    verifyHolder[0].setEnabled(true);
                    verifyHolder[0].setAlpha(1f);
                    if (!ok) {
                        statusTv.setTextColor(0xFFFCA5A5);
                        statusTv.setText(summary != null ? summary : "No se pudo conectar.");
                        return;
                    }
                    if (!isPro(a)) {
                        Toast.makeText(a, "Tu licencia fue cambiada a FREE.", Toast.LENGTH_LONG).show();
                        d.dismiss();
                        a.reloadPackAndTheme();
                        if (onUnlocked != null) onUnlocked.run();
                    } else {
                        statusTv.setTextColor(0xFF6EE7B7);
                        statusTv.setText("✓ Licencia Pro verificada y activa.");
                    }
                });
            });
            TextView close = mkBtn(a, "Cerrar", 0xFF1E293B, 0xFFE2E8F0, sp, d::dismiss);
            rowBtns.addView(verifyHolder[0], lpW(1.3f, sp.px(8)));
            rowBtns.addView(close, lpW(1f, 0));
            box.addView(rowBtns, lpR);
        } else {
            // Bloque de entrada ARRIBA del todo para que el teclado nunca lo oculte en 1024×600
            final EditText input = new EditText(a);
            input.setHint("Código Pro (ej. KZV-XXXX-XXXX)");
            input.setHintTextColor(0xFF64748B);
            input.setTextColor(Color.WHITE);
            input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
            input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            input.setSingleLine(true);
            input.setPadding(sp.px(12), sp.px(11), sp.px(12), sp.px(11));
            GradientDrawable ib = new GradientDrawable();
            ib.setColor(0xCC0F172A);
            ib.setCornerRadius(sp.px(12));
            ib.setStroke(Math.max(2, sp.px(1.2f)), 0x88F59E0B);
            input.setBackground(ib);
            LinearLayout.LayoutParams lpIn = new LinearLayout.LayoutParams(-1, -2);
            lpIn.topMargin = sp.px(10);
            box.addView(input, lpIn);

            final TextView statusTv = mkTxt(a,
                    "Requiere Wi-Fi una sola vez para vincular el código a este vehículo.",
                    11f, false, 0xFF94A3B8);
            LinearLayout.LayoutParams lpSt = new LinearLayout.LayoutParams(-1, -2);
            lpSt.topMargin = sp.px(5);
            box.addView(statusTv, lpSt);

            LinearLayout row1 = new LinearLayout(a);
            row1.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lpR1 = new LinearLayout.LayoutParams(-1, -2);
            lpR1.topMargin = sp.px(9);

            final TextView[] activateHolder = new TextView[1];
            final Runnable doActivate = () -> {
                String raw = input.getText() != null ? input.getText().toString() : "";
                activateHolder[0].setEnabled(false);
                activateHolder[0].setAlpha(0.6f);
                activateHolder[0].setText("Validando...");
                statusTv.setTextColor(0xFF38BDF8);
                statusTv.setText("Validando código en el servidor...");

                redeemCodeAsync(a, raw, (ok, message) -> {
                    activateHolder[0].setEnabled(true);
                    activateHolder[0].setAlpha(1f);
                    activateHolder[0].setText("Activar código");
                    if (ok) {
                        Toast.makeText(a, message, Toast.LENGTH_LONG).show();
                        d.dismiss();
                        a.reloadPackAndTheme();
                        if (onUnlocked != null) onUnlocked.run();
                    } else {
                        statusTv.setTextColor(0xFFFCA5A5);
                        statusTv.setText(message);
                    }
                });
            };
            input.setOnEditorActionListener((tv, actionId, ev) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    doActivate.run();
                    return true;
                }
                return false;
            });

            activateHolder[0] = mkBtn(a, "Activar código", 0xFFF59E0B, 0xFF1A1200, sp, doActivate);
            TextView wa = mkBtn(a, "WhatsApp", 0xFF10B981, Color.WHITE, sp, () -> {
                try {
                    a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(whatsappUrlForDevice(deviceId))));
                } catch (Exception e) {
                    Toast.makeText(a, "Abre " + PLANS_URL, Toast.LENGTH_SHORT).show();
                }
            });
            row1.addView(activateHolder[0], lpW(1.25f, sp.px(8)));
            row1.addView(wa, lpW(1f, 0));
            box.addView(row1, lpR1);

            // Resumen compacto de beneficios DEBAJO de la entrada
            String perks = "• 6 temas Pro (Sound Stage, Highway, Modular, Cyber, Overland, JDM) y 6 velocímetros\n"
                    + "• Variantes automáticas por fecha · Valet · Historial · Voz neural opcional\n"
                    + "• Todos los modelos y colores de Garaje Ecuador siguen siendo GRATIS";
            TextView body = mkTxt(a, perks, 11f, false, 0xFF94A3B8);
            body.setLineSpacing(sp.px(1.5f), 1.15f);
            LinearLayout.LayoutParams lpB = new LinearLayout.LayoutParams(-1, -2);
            lpB.topMargin = sp.px(10);
            box.addView(body, lpB);

            LinearLayout row2 = new LinearLayout(a);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lpR2 = new LinearLayout.LayoutParams(-1, -2);
            lpR2.topMargin = sp.px(10);

            TextView web = mkBtn(a, "Ver planes", 0xFF1E293B, 0xFF38BDF8, sp, () -> {
                try {
                    a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PLANS_URL)));
                } catch (Exception ignored) { }
            });
            TextView close = mkBtn(a, "Cerrar", 0xFF1E293B, 0xFFE2E8F0, sp, d::dismiss);
            row2.addView(web, lpW(1f, sp.px(8)));
            row2.addView(close, lpW(1f, 0));
            box.addView(row2, lpR2);
        }

        d.setContentView(outer);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
            w.setLayout(Math.min(Math.round(sp.widthPx * 0.86f), sp.px(580)), -2);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.y = sp.px(12);
            w.setAttributes(lp);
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
