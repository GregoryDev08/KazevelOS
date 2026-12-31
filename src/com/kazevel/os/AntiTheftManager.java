package com.kazevel.os;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Rastreo GPS remoto y Modo Robo (opt-in, desactivado de fábrica).
 * Envía pings periódicos a Google Apps Script (pestaña Rastreo) y obedece
 * órdenes del dueño autenticado con PIN: LOCK, UNLOCK, ALERT y SIREN.
 */
final class AntiTheftManager {

    private static final String TAG = "AntiTheft";
    private static final String PREF = "anti_theft";
    private static final long PING_INTERVAL_MS = 60_000L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean loopRunning;
    private static volatile boolean theftLocked;
    private static volatile boolean ignitionPingSent;
    private static volatile String theftMessage = "";
    private static java.lang.ref.WeakReference<WebHomeActivity> hostRef = new java.lang.ref.WeakReference<>(null);

    private static final Runnable pingTick = new Runnable() {
        @Override
        public void run() {
            WebHomeActivity a = hostRef.get();
            if (a == null || a.isFinishing() || !isEnabled(a)) {
                loopRunning = false;
                return;
            }
            sendPingAsync(a, "");
            MAIN.postDelayed(this, PING_INTERVAL_MS);
        }
    };

    private AntiTheftManager() { }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static boolean isEnabled(Context c) {
        return sp(c).getBoolean("enabled", false);
    }

    static boolean isLocked(Context c) {
        return theftLocked || sp(c).getBoolean("locked", false);
    }

    static String lockMessage(Context c) {
        return !theftMessage.isEmpty() ? theftMessage : sp(c).getString("lock_msg", "");
    }

    static String ownerPinHash(Context c) {
        return sp(c).getString("pin_hash", "");
    }

    static boolean verifyPin(Context c, String pin) {
        String saved = ownerPinHash(c);
        return !saved.isEmpty() && saved.equalsIgnoreCase(sha256(pin));
    }

    static void configureAndRegister(final WebHomeActivity a, final boolean enabled, final String newPin,
                                     final RemoteManager.SyncCallback cb) {
        SharedPreferences.Editor ed = sp(a).edit().putBoolean("enabled", enabled);
        if (newPin != null && newPin.length() >= 4) {
            ed.putString("pin_hash", sha256(newPin));
        }
        ed.apply();

        if (!enabled) {
            loopRunning = false;
            MAIN.removeCallbacks(pingTick);
            if (cb != null) cb.onComplete(true, "Rastreo remoto desactivado");
            return;
        }

        final String pinHash = ownerPinHash(a);
        if (pinHash.isEmpty()) {
            if (cb != null) cb.onComplete(false, "Define un PIN de dueño (mínimo 4 dígitos)");
            return;
        }

        if (!RemoteManager.isOnline(a)) {
            start(a);
            if (cb != null) cb.onComplete(true, "Activado localmente (se registrará al tener internet)");
            return;
        }

        new Thread(() -> {
            try {
                LauncherPrefs prefs = new LauncherPrefs(a);
                String url = prefs.remoteUrl()
                        + (prefs.remoteUrl().contains("?") ? "&" : "?")
                        + "action=track_register"
                        + "&id=" + URLEncoder.encode(prefs.deviceId(a), "UTF-8")
                        + "&pin_hash=" + URLEncoder.encode(pinHash, "UTF-8");
                String body = RemoteManager.httpGetString(url, 15000);
                JSONObject o = new JSONObject(body);
                boolean ok = o.optBoolean("ok", false);
                String msg = ok ? "Rastreo GPS y PIN registrados" : o.optString("error", "Error al registrar");
                MAIN.post(() -> {
                    if (ok) start(a);
                    if (cb != null) cb.onComplete(ok, msg);
                });
            } catch (Exception e) {
                MAIN.post(() -> {
                    start(a);
                    if (cb != null) cb.onComplete(false, "Error de red: " + e.getMessage());
                });
            }
        }).start();
    }

    static boolean isGeofenceEnabled(Context c) {
        return sp(c).getBoolean("geofence_enabled", true);
    }

    static int geofenceRadiusM(Context c) {
        return Math.max(50, sp(c).getInt("geofence_radius_m", 150));
    }

    static void setGeofenceEnabled(Context c, boolean enabled, int radiusM) {
        sp(c).edit()
                .putBoolean("geofence_enabled", enabled)
                .putInt("geofence_radius_m", Math.max(50, radiusM))
                .putBoolean("geofence_alerted", false)
                .apply();
    }

    static void setGeofenceAnchor(Context c, double lat, double lon) {
        if (Double.isNaN(lat) || Double.isNaN(lon)) return;
        sp(c).edit()
                .putString("anchor_lat", String.valueOf(lat))
                .putString("anchor_lon", String.valueOf(lon))
                .putBoolean("geofence_alerted", false)
                .apply();
    }

    static boolean hasGeofenceAnchor(Context c) {
        return !sp(c).getString("anchor_lat", "").isEmpty() && !sp(c).getString("anchor_lon", "").isEmpty();
    }

    static void start(WebHomeActivity a) {
        if (a == null) return;
        hostRef = new java.lang.ref.WeakReference<>(a);
        if (isLocked(a)) {
            TheftLockOverlay.show(a);
        }
        if (!isEnabled(a) || loopRunning) return;
        loopRunning = true;
        MAIN.removeCallbacks(pingTick);
        if (!ignitionPingSent) {
            ignitionPingSent = true;
            sendPingAsync(a, "IGNITION");
            MAIN.postDelayed(pingTick, PING_INTERVAL_MS);
        } else {
            MAIN.post(pingTick);
        }
    }

    static void unlockLocally(WebHomeActivity a) {
        theftLocked = false;
        theftMessage = "";
        sp(a).edit().putBoolean("locked", false).putString("lock_msg", "").apply();
        TheftLockOverlay.dismiss();
    }

    static void lockLocally(WebHomeActivity a, String message) {
        theftLocked = true;
        theftMessage = message == null ? "" : message;
        sp(a).edit().putBoolean("locked", true).putString("lock_msg", theftMessage).apply();
        TheftLockOverlay.show(a);
    }

    static void sendPingAsync(final Context c) {
        sendPingAsync(c, "");
    }

    static void sendPingAsync(final Context c, final String explicitEvent) {
        if (!RemoteManager.isOnline(c)) return;
        new Thread(() -> {
            try {
                LauncherPrefs prefs = new LauncherPrefs(c);
                double lat = TripHistoryStore.lastValidLat();
                double lon = TripHistoryStore.lastValidLon();
                int spd = Odometer.lastSpeedKmh();
                String eventTag = explicitEvent == null ? "" : explicitEvent.trim();

                // Evaluar geocerca antirrobo si está habilitada y hay ancla guardada
                if (isGeofenceEnabled(c) && !Double.isNaN(lat) && !Double.isNaN(lon)) {
                    SharedPreferences p = sp(c);
                    String aLatStr = p.getString("anchor_lat", "");
                    String aLonStr = p.getString("anchor_lon", "");
                    if (aLatStr.isEmpty() || aLonStr.isEmpty()) {
                        if (spd <= 2) setGeofenceAnchor(c, lat, lon);
                    } else {
                        double aLat = Double.parseDouble(aLatStr);
                        double aLon = Double.parseDouble(aLonStr);
                        float[] res = new float[1];
                        Location.distanceBetween(aLat, aLon, lat, lon, res);
                        int distM = Math.round(res[0]);
                        int rad = geofenceRadiusM(c);
                        if (distM > rad && !p.getBoolean("geofence_alerted", false)) {
                            p.edit().putBoolean("geofence_alerted", true).apply();
                            eventTag = "GEOFENCE_MOVED:" + distM + "m";
                        }
                    }
                }

                String base = prefs.remoteUrl();
                String url = base + (base.contains("?") ? "&" : "?")
                        + "action=track_ping"
                        + "&id=" + URLEncoder.encode(prefs.deviceId(c), "UTF-8")
                        + "&spd=" + spd
                        + "&ign=1"
                        + (!Double.isNaN(lat) && !Double.isNaN(lon) ? ("&lat=" + lat + "&lon=" + lon) : "")
                        + (!eventTag.isEmpty() ? ("&event=" + URLEncoder.encode(eventTag, "UTF-8")) : "");
                String body = RemoteManager.httpGetString(url, 12000);
                JSONObject o = new JSONObject(body);
                if (!o.optBoolean("ok", false)) return;

                final String st = o.optString("estado_robo", "NORMAL").toUpperCase(Locale.ROOT);
                final String msg = o.optString("mensaje_alerta", "").trim();
                final String cmd = o.optString("comando", "").toUpperCase(Locale.ROOT);

                MAIN.post(() -> {
                    WebHomeActivity act = hostRef.get();
                    if ("LOCKED".equals(st)) {
                        if (act != null && !act.isFinishing()) lockLocally(act, msg);
                    } else if ("NORMAL".equals(st) && isLocked(c)) {
                        if (act != null) unlockLocally(act);
                    }
                    if ("SIREN".equals(cmd)) {
                        playAlertTone();
                    } else if ("ALERT".equals(cmd) && !msg.isEmpty() && act != null) {
                        android.widget.Toast.makeText(act, "⚠ " + msg, android.widget.Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Exception e) {
                Log.w(TAG, "ping fallo: " + e.getMessage());
            }
        }).start();
    }

    private static void playAlertTone() {
        new Thread(() -> {
            try {
                ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_ALARM, 100);
                for (int i = 0; i < 4; i++) {
                    tg.startTone(ToneGenerator.TONE_SUP_ERROR, 350);
                    Thread.sleep(450L);
                }
                tg.release();
            } catch (Exception ignored) { }
        }).start();
    }

    static String sha256(String input) {
        if (input == null) return "";
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest(("KZV_TRACK:" + input.trim()).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(h.length * 2);
            for (byte b : h) sb.append(String.format(Locale.US, "%02x", b & 0xFF));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
