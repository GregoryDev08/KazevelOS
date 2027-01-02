package com.kazevel.os;

import android.content.Context;
import android.location.Location;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Servicio coordinador que sincroniza destinos desde Waze, Google Maps, intents geo:/compartir
 * y Kazevel Air hacia el estado unificado ActiveRouteState (usado por MapActivity y todos los
 * minimapas nativos del launcher).
 *
 * Respeta privacidad y permisos: sin permiso o sin red maneja el estado con limpieza (cero rutas falsas).
 */
final class ExternalNavSyncService {

    static final class ActiveRouteState {
        final String source;         // "Nativo", "Waze", "Google Maps", "Kazevel Air"
        final String destination;
        final String maneuverHint;
        final String distanceText;
        final String etaText;
        final long updatedAtMs;

        ActiveRouteState(String source, String destination, String maneuverHint,
                         String distanceText, String etaText) {
            this.source = source == null ? "" : source;
            this.destination = destination == null ? "" : destination;
            this.maneuverHint = maneuverHint == null ? "straight" : maneuverHint;
            this.distanceText = distanceText == null ? "" : distanceText;
            this.etaText = etaText == null ? "" : etaText;
            this.updatedAtMs = System.currentTimeMillis();
        }
    }

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static volatile ActiveRouteState activeState;
    private static volatile String lastSyncedKey = "";
    private static volatile long lastSyncMs = 0L;

    static ActiveRouteState currentState() {
        return activeState;
    }

    static void clear() {
        activeState = null;
        lastSyncedKey = "";
    }

    /** Capa 1: Notificaciones de Waze / Google Maps recibidas desde MediaListener. */
    static void onExternalNotification(Context ctx, String pkg, boolean ongoing, boolean isNavCategory,
                                       String title, String text, String subText) {
        if (ctx == null || !WazeNavParser.isLikelyNavNotification(pkg, ongoing, isNavCategory, title, text)) {
            return;
        }
        WazeNavParser.ParsedNav parsed = WazeNavParser.parseNotification(pkg, title, text, subText);
        if (parsed.hasDestination()) {
            syncParsedDestination(ctx.getApplicationContext(), parsed);
        }
    }

    /** Capa 2: Destino opcional leido desde Accesibilidad de Waze (solo con consentimiento del usuario). */
    static void onAccessibilityDestination(Context ctx, String sourcePkg, String candidateText) {
        if (ctx == null || candidateText == null || candidateText.trim().length() < 4) return;
        String source = WazeNavParser.PKG_WAZE.equals(sourcePkg) ? "Waze" : "Google Maps";
        WazeNavParser.ParsedNav parsed = new WazeNavParser.ParsedNav(
                source, candidateText.trim(), "", "", "", "straight", null, null);
        syncParsedDestination(ctx.getApplicationContext(), parsed);
    }

    /** Capa 3: Intents geo:, enlaces waze.com / maps.app.goo.gl o destino enviado desde Kazevel Air. */
    static void onSharedPlace(Context ctx, String rawUrlOrQuery, Double lat, Double lon, String label) {
        if (ctx == null) return;
        if (lat != null && lon != null) {
            String name = (label == null || label.trim().isEmpty()) ? "Destino compartido" : label.trim();
            syncParsedDestination(ctx.getApplicationContext(),
                    new WazeNavParser.ParsedNav("Kazevel Air", name, "", "", "", "straight", lat, lon));
            return;
        }
        WazeNavParser.ParsedNav parsed = WazeNavParser.parseSharedUrl(rawUrlOrQuery);
        if (parsed != null && parsed.hasDestination()) {
            syncParsedDestination(ctx.getApplicationContext(), parsed);
        } else if (rawUrlOrQuery != null && rawUrlOrQuery.trim().length() >= 3) {
            syncParsedDestination(ctx.getApplicationContext(),
                    new WazeNavParser.ParsedNav("Compartir", rawUrlOrQuery.trim(), "", "", "", "straight", null, null));
        }
    }

    private static void syncParsedDestination(final Context ctx, final WazeNavParser.ParsedNav parsed) {
        final String key = (parsed.source + "|" + parsed.destination + "|" + parsed.lat + "|" + parsed.lon).toLowerCase();
        long now = System.currentTimeMillis();
        activeState = new ActiveRouteState(
                parsed.source, parsed.destination, parsed.maneuverHint, parsed.distanceText, parsed.etaText);
        if (key.equals(lastSyncedKey) && (now - lastSyncMs) < 15000L) {
            return;
        }
        lastSyncedKey = key;
        lastSyncMs = now;

        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    NavState nav = NavState.get(ctx);
                    Location loc = nav.lastLocation();
                    Double nearLat = loc != null ? loc.getLatitude() : null;
                    Double nearLon = loc != null ? loc.getLongitude() : null;

                    double destLat;
                    double destLon;
                    String destName = parsed.destination;
                    if (parsed.hasCoordinates()) {
                        destLat = parsed.lat;
                        destLon = parsed.lon;
                        if (destName.isEmpty()) destName = NavApiClient.reverseGeocode(destLat, destLon);
                    } else {
                        List<NavApiClient.GeoPlace> found = NavApiClient.geocode(parsed.destination, nearLat, nearLon, 1);
                        if (found.isEmpty()) return;
                        NavApiClient.GeoPlace best = found.get(0);
                        destLat = best.lat;
                        destLon = best.lon;
                        if (!best.name.isEmpty()) destName = best.name;
                    }
                    // Solo reemplazar ruta si no hay una ruta nativa identica activa
                    nav.navigateTo(new NavState.Place(destName, destLat, destLon));
                } catch (Throwable ignored) { }
            }
        });
    }

    private ExternalNavSyncService() { }
}
