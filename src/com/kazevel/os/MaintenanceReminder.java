package com.gresoft.carlauncher;

import android.content.Context;

import org.json.JSONObject;

/**
 * Recordatorio inteligente de mantenimiento:
 * - Evalúa km restantes de cambio de aceite (y puede extenderse a RTV/SOAT).
 * - Avisa por voz offline (una vez por sesión) y manda notificación al celular por SPP.
 */
final class MaintenanceReminder {

    private static boolean announcedThisSession;

    private MaintenanceReminder() { }

    static void checkAndNotify(Context c, boolean allowVoice) {
        if (announcedThisSession) return;
        int remKm = Odometer.remainingKm(c);
        String title = null;
        String msg = null;

        if (remKm <= 0) {
            title = "Mantenimiento vencido";
            msg = "El cambio de aceite ya está vencido. Programa tu mantenimiento pronto.";
        } else if (remKm <= 300) {
            title = "Mantenimiento urgente";
            msg = "Faltan solo " + remKm + " km para tu cambio de aceite.";
        } else if (remKm <= 1000) {
            title = "Próximo mantenimiento";
            msg = "Faltan " + remKm + " km para el próximo cambio de aceite.";
        }

        if (title == null) return;
        announcedThisSession = true;

        try {
            JSONObject obj = new JSONObject()
                    .put("type", "maintenance_alert")
                    .put("title", title)
                    .put("message", msg)
                    .put("remainingKm", remKm);
            SppRemoteService.sendBridgeJson(obj);
        } catch (Exception ignored) { }

        if (allowVoice) {
            LauncherPrefs prefs = new LauncherPrefs(c);
            new VoiceAnnouncer(c).speak(msg, prefs.selectedVoiceId(), prefs.voiceSpeed(), null);
        }
    }

    static void resetSessionFlag() {
        announcedThisSession = false;
    }
}
