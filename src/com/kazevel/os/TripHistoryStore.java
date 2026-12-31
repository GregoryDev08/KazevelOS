package com.kazevel.os;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Registra automáticamente el historial de viajes usando GPS real (Doppler + respaldo por cuerda):
 * - Inicia al superar 6 km/h.
 * - Acumula distancia con precisión 1 Hz (sin perder desplazamientos cortos en ciudad).
 * - Finaliza tras 2 min detenido, al desconectar Bluetooth SPP o al cerrar el servicio.
 * - Guarda los últimos 40 viajes y expone la última coordenada GPS válida para estacionamiento.
 */
final class TripHistoryStore {

    private static final String PREF = "trip_history";
    private static final int MAX_TRIPS = 40;
    private static final float START_SPEED_KMH = 6f;
    private static final float MIN_MOVING_MS = 1.0f;
    private static final float MAX_ACCURACY_M = 45f;
    private static final long STOP_TIMEOUT_MS = 2L * 60_000L;
    private static final long DEDUPE_MS = 400L;

    static final class Trip {
        final long startMs;
        final long endMs;
        final float distanceKm;
        final float maxSpeedKmh;
        final double startLat, startLon, endLat, endLon;

        Trip(long startMs, long endMs, float distanceKm, float maxSpeedKmh,
             double startLat, double startLon, double endLat, double endLon) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.distanceKm = distanceKm;
            this.maxSpeedKmh = maxSpeedKmh;
            this.startLat = startLat;
            this.startLon = startLon;
            this.endLat = endLat;
            this.endLon = endLon;
        }

        long durationMin() {
            return Math.max(1L, (endMs - startMs) / 60_000L);
        }

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("s", startMs).put("e", endMs)
                        .put("km", Math.round(distanceKm * 100f) / 100f)
                        .put("max", Math.round(maxSpeedKmh))
                        .put("slat", startLat).put("slon", startLon)
                        .put("elat", endLat).put("elon", endLon);
            } catch (Exception ignored) { }
            return o;
        }

        static Trip fromJson(JSONObject o) {
            return new Trip(
                    o.optLong("s"), o.optLong("e"),
                    (float) o.optDouble("km", 0),
                    (float) o.optDouble("max", 0),
                    o.optDouble("slat", 0), o.optDouble("slon", 0),
                    o.optDouble("elat", 0), o.optDouble("elon", 0)
            );
        }
    }

    private static boolean active;
    private static long startMs;
    private static long lastMoveMs;
    private static long lastFixWallMs;
    private static long lastFixElapsedMs;
    private static float distKm;
    private static float maxSpeed;
    private static Location lastLoc;
    private static double sLat, sLon, eLat, eLon;
    private static volatile double lastValidLat = Double.NaN;
    private static volatile double lastValidLon = Double.NaN;

    private TripHistoryStore() { }

    static double lastValidLat() { return lastValidLat; }
    static double lastValidLon() { return lastValidLon; }
    static boolean hasLastValidLocation() { return !Double.isNaN(lastValidLat) && !Double.isNaN(lastValidLon); }

    static synchronized void onLocation(Context ctx, Location l, float speedKmh) {
        if (l == null) return;
        if (l.hasAccuracy() && l.getAccuracy() > MAX_ACCURACY_M) return;

        long nowWall = System.currentTimeMillis();
        long nowElapsed = SystemClock.elapsedRealtime();

        // Deduplicar si Odometer y WebHomeActivity envían el mismo fix GPS
        if (lastFixElapsedMs > 0L && (nowElapsed - lastFixElapsedMs) < DEDUPE_MS) {
            return;
        }
        lastFixElapsedMs = nowElapsed;
        lastFixWallMs = nowWall;

        lastValidLat = l.getLatitude();
        lastValidLon = l.getLongitude();

        if (!active) {
            if (speedKmh >= START_SPEED_KMH) {
                active = true;
                startMs = nowWall;
                lastMoveMs = nowWall;
                distKm = 0f;
                maxSpeed = speedKmh;
                lastLoc = l;
                sLat = l.getLatitude();
                sLon = l.getLongitude();
                eLat = sLat;
                eLon = sLon;
            }
            return;
        }

        if (lastLoc != null) {
            float dt = (l.getElapsedRealtimeNanos() - lastLoc.getElapsedRealtimeNanos()) / 1e9f;
            if (dt <= 0f) dt = Math.max(0.5f, (l.getTime() - lastLoc.getTime()) / 1000f);
            float straight = lastLoc.distanceTo(l);
            float meters = 0f;
            boolean moving;
            if (l.hasSpeed() && dt <= 5f) {
                moving = l.getSpeed() >= MIN_MOVING_MS;
                meters = moving ? (l.getSpeed() * dt) : 0f;
            } else {
                float v = straight / Math.max(dt, 0.5f);
                moving = v >= 1.2f;
                meters = moving ? straight : 0f;
            }
            // Ignorar saltos imposibles (> 200 km/h)
            if (moving && (meters / Math.max(dt, 0.5f)) * 3.6f < 200f && meters > 0.3f) {
                distKm += meters / 1000f;
                eLat = l.getLatitude();
                eLon = l.getLongitude();
            }
        }
        lastLoc = l;
        if (speedKmh > maxSpeed) maxSpeed = speedKmh;

        // Evaluar alertas del Modo Valet en tiempo real
        ValetManager.checkTelemetry(ctx, distKm, speedKmh);

        if (speedKmh >= 4f) {
            lastMoveMs = nowWall;
        } else if (nowWall - lastMoveMs >= STOP_TIMEOUT_MS) {
            finishCurrent(ctx);
        }
    }

    static synchronized void checkTimeout(Context ctx) {
        if (!active) return;
        long now = System.currentTimeMillis();
        if (now - Math.max(lastMoveMs, lastFixWallMs) >= STOP_TIMEOUT_MS) {
            finishCurrent(ctx);
        }
    }

    static synchronized void finishCurrent(Context ctx) {
        if (!active) return;
        active = false;
        long endMs = System.currentTimeMillis();
        if (distKm >= 0.10f) {
            Trip t = new Trip(startMs, endMs, distKm, maxSpeed, sLat, sLon, eLat, eLon);
            saveTrip(ctx, t);
            // Notificar resumen al celular por SPP (incluye campos planos + objeto trip para compatibilidad)
            try {
                JSONObject ev = new JSONObject()
                        .put("type", "trip_summary")
                        .put("distanceKm", Math.round(t.distanceKm * 100f) / 100f)
                        .put("durationMin", t.durationMin())
                        .put("maxSpeedKmh", Math.round(t.maxSpeedKmh))
                        .put("trip", t.toJson());
                SppRemoteService.sendBridgeJson(ev);
            } catch (Exception ignored) { }
        }
        lastLoc = null;
        distKm = 0f;
        maxSpeed = 0f;
    }

    static boolean isActive() { return active; }
    static float activeDistanceKm() { return distKm; }
    static float activeMaxSpeed() { return maxSpeed; }

    private static void saveTrip(Context ctx, Trip t) {
        SharedPreferences p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        try {
            JSONArray old = new JSONArray(p.getString("items", "[]"));
            JSONArray next = new JSONArray();
            next.put(t.toJson());
            for (int i = 0; i < old.length() && next.length() < MAX_TRIPS; i++) {
                next.put(old.getJSONObject(i));
            }
            p.edit().putString("items", next.toString()).apply();
        } catch (Exception ignored) { }
    }

    static List<Trip> list(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        List<Trip> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(p.getString("items", "[]"));
            for (int i = 0; i < arr.length(); i++) out.add(Trip.fromJson(arr.getJSONObject(i)));
        } catch (Exception ignored) { }
        return out;
    }

    static JSONArray toJsonArray(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        try {
            return new JSONArray(p.getString("items", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    static void clear(Context ctx) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().remove("items").apply();
    }

    static String formatTripLine(Trip t) {
        SimpleDateFormat fmt = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault());
        return String.format(Locale.US, "%s  ·  %.2f km  ·  %d min  ·  Máx %.0f km/h",
                fmt.format(new Date(t.startMs)), t.distanceKm, t.durationMin(), t.maxSpeedKmh);
    }
}
