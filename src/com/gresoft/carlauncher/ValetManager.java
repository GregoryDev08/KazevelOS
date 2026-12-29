package com.gresoft.carlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;

import org.json.JSONObject;

/**
 * Modo Estacionamiento / Valet con PIN de 4 dígitos:
 * - Mientras está activo, bloquea cambios críticos en Ajustes.
 * - Supervisa velocidad máxima y distancia recorrida desde que se activó.
 * - Dispara alertas en el radio y hacia GreSoft Remote (SPP) si se excede el límite.
 */
final class ValetManager {

    private static final String PREF = "valet_mode";
    private static final long ALERT_COOLDOWN_MS = 60_000L;

    private static long lastSpeedAlertMs;
    private static long lastDistAlertMs;

    private ValetManager() { }

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static boolean isActive(Context c) {
        return p(c).getBoolean("active", false);
    }

    static String pin(Context c) {
        return p(c).getString("pin", "1234");
    }

    static void setPin(Context c, String newPin) {
        if (newPin != null && newPin.matches("\\d{4}")) {
            p(c).edit().putString("pin", newPin).apply();
        }
    }

    static float maxSpeedLimit(Context c) {
        return p(c).getFloat("max_speed", 50f);
    }

    static void setMaxSpeedLimit(Context c, float kmh) {
        p(c).edit().putFloat("max_speed", Math.max(20f, Math.min(180f, kmh))).apply();
    }

    static float maxDistLimitKm(Context c) {
        return p(c).getFloat("max_dist_km", 2f);
    }

    static void setMaxDistLimitKm(Context c, float km) {
        p(c).edit().putFloat("max_dist_km", Math.max(0.5f, Math.min(50f, km))).apply();
    }

    static float recordedMaxSpeed(Context c) {
        return p(c).getFloat("rec_max_speed", 0f);
    }

    static float recordedDistKm(Context c) {
        return p(c).getFloat("rec_dist_km", 0f);
    }

    static void activate(Context c) {
        p(c).edit()
                .putBoolean("active", true)
                .putLong("started_ms", System.currentTimeMillis())
                .putFloat("rec_max_speed", 0f)
                .putFloat("rec_dist_km", 0f)
                .apply();
        lastSpeedAlertMs = 0L;
        lastDistAlertMs = 0L;
        sendAlert(c, "valet_state", "Modo Valet activado");
    }

    static boolean deactivate(Context c, String enteredPin) {
        if (!pin(c).equals(enteredPin)) return false;
        p(c).edit().putBoolean("active", false).apply();
        sendAlert(c, "valet_state", "Modo Valet desactivado");
        return true;
    }

    static void checkTelemetry(Context c, float tripDistKm, float speedKmh) {
        if (!isActive(c)) return;
        SharedPreferences prefs = p(c);
        float prevMax = prefs.getFloat("rec_max_speed", 0f);
        if (speedKmh > prevMax) prefs.edit().putFloat("rec_max_speed", speedKmh).apply();
        if (tripDistKm > prefs.getFloat("rec_dist_km", 0f)) {
            prefs.edit().putFloat("rec_dist_km", tripDistKm).apply();
        }

        long now = System.currentTimeMillis();
        float limSpd = maxSpeedLimit(c);
        if (speedKmh > limSpd && now - lastSpeedAlertMs > ALERT_COOLDOWN_MS) {
            lastSpeedAlertMs = now;
            String msg = "Alerta Valet: velocidad " + Math.round(speedKmh) + " km/h (límite " + Math.round(limSpd) + ")";
            sendAlert(c, "valet_alert", msg);
            Toast.makeText(c.getApplicationContext(), msg, Toast.LENGTH_LONG).show();
        }

        float limDist = maxDistLimitKm(c);
        if (tripDistKm > limDist && now - lastDistAlertMs > ALERT_COOLDOWN_MS) {
            lastDistAlertMs = now;
            String msg = String.format(java.util.Locale.US,
                    "Alerta Valet: recorrió %.1f km (límite %.1f km)", tripDistKm, limDist);
            sendAlert(c, "valet_alert", msg);
        }
    }

    private static void sendAlert(Context c, String kind, String message) {
        try {
            JSONObject obj = new JSONObject()
                    .put("type", kind)
                    .put("message", message)
                    .put("active", isActive(c))
                    .put("maxSpeed", Math.round(recordedMaxSpeed(c)))
                    .put("distKm", Math.round(recordedDistKm(c) * 10f) / 10f);
            SppRemoteService.sendBridgeJson(obj);
        } catch (Exception ignored) { }
    }
}
