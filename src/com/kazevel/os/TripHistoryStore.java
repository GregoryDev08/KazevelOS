package com.gresoft.carlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Registra automáticamente el historial de viajes usando GPS:
 * - Un viaje inicia cuando la velocidad supera 8 km/h.
 * - Finaliza si el vehículo permanece detenido > 3 minutos o al cerrar la app en pausa larga.
 * - Guarda los últimos 40 viajes localmente y los sincroniza como respaldo con GreSoft Remote.
 */
final class TripHistoryStore {

    private static final String PREF = "trip_history";
    private static final int MAX_TRIPS = 40;
    private static final float START_SPEED_KMH = 8f;
    private static final long STOP_TIMEOUT_MS = 3L * 60_000L;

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
    private static float distKm;
    private static float maxSpeed;
    private static Location lastLoc;
    private static double sLat, sLon, eLat, eLon;

    private TripHistoryStore() { }

    static synchronized void onLocation(Context ctx, Location l, float speedKmh) {
        if (l == null) return;
        long now = System.currentTimeMillis();

        if (!active) {
            if (speedKmh >= START_SPEED_KMH) {
                active = true;
                startMs = now;
                lastMoveMs = now;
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
            float deltaM = lastLoc.distanceTo(l);
            if (deltaM > 3f && deltaM < 1500f) {
                distKm += deltaM / 1000f;
                eLat = l.getLatitude();
                eLon = l.getLongitude();
            }
        }
        lastLoc = l;
        if (speedKmh > maxSpeed) maxSpeed = speedKmh;

        // Evaluar alertas del Modo Valet en tiempo real
        ValetManager.checkTelemetry(ctx, distKm, speedKmh);

        if (speedKmh >= 4f) {
            lastMoveMs = now;
        } else if (now - lastMoveMs >= STOP_TIMEOUT_MS) {
            finishCurrent(ctx);
        }
    }

    static synchronized void finishCurrent(Context ctx) {
        if (!active) return;
        active = false;
        if (distKm >= 0.25f) {
            Trip t = new Trip(startMs, System.currentTimeMillis(), distKm, maxSpeed, sLat, sLon, eLat, eLon);
            saveTrip(ctx, t);
            // Notificar resumen al celular por SPP si está conectado
            try {
                JSONObject ev = new JSONObject()
                        .put("type", "trip_summary")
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
        return String.format(Locale.US, "%s  ·  %.1f km  ·  %d min  ·  Máx %.0f km/h",
                fmt.format(new Date(t.startMs)), t.distanceKm, t.durationMin(), t.maxSpeedKmh);
    }
}
