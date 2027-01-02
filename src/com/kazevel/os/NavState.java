package com.kazevel.os;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.osmdroid.util.GeoPoint;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Motor de navegación Pro de Kazevel OS:
 * - Rutas alternativas (hasta 3) desde OSRM con ETA real, maniobras e íconos direccionales.
 * - Guía por voz automática (400 m, 120 m y llegada) usando VoiceAnnouncer / SystemTts.
 * - Reportes viales estilo Waze (Policía, Tráfico, Accidente, Peligro, Bache) con alerta a 300 m.
 * - Búsqueda de lugares y categorías (Nominatim) + Casa/Trabajo + persistencia offline.
 */
final class NavState {

    static final class Place {
        final String name;
        final double lat, lon;

        Place(String name, double lat, double lon) {
            this.name = name;
            this.lat = lat;
            this.lon = lon;
        }

        GeoPoint point() {
            return new GeoPoint(lat, lon);
        }
    }

    static final class Step {
        final String text;
        final String street;
        final String icon;
        final String lanesHint;
        final int index;

        Step(String text, String street, String icon, int index) {
            this(text, street, icon, "↑ ↑ ↑", index);
        }

        Step(String text, String street, String icon, String lanesHint, int index) {
            this.text = text;
            this.street = street;
            this.icon = icon;
            this.lanesHint = lanesHint == null ? "↑ ↑ ↑" : lanesHint;
            this.index = index;
        }
    }

    static final class RouteOption {
        final List<GeoPoint> points;
        final List<Step> steps;
        final double meters;
        final double seconds;
        final String viaLabel;

        RouteOption(List<GeoPoint> points, List<Step> steps, double meters, double seconds, String viaLabel) {
            this.points = points;
            this.steps = steps;
            this.meters = meters;
            this.seconds = seconds;
            this.viaLabel = viaLabel;
        }
    }

    static final class Incident {
        final String id, type, label;
        final double lat, lon;
        final long createdAt;

        Incident(String id, String type, String label, double lat, double lon, long createdAt) {
            this.id = id;
            this.type = type;
            this.label = label;
            this.lat = lat;
            this.lon = lon;
            this.createdAt = createdAt;
        }

        GeoPoint point() {
            return new GeoPoint(lat, lon);
        }
    }

    interface Listener {
        void onNavChanged();
    }

    interface Results {
        void onResults(List<Place> places, String error);
    }

    private static final String SEARCH_URL = "https://nominatim.openstreetmap.org/search";
    private static final String ROUTE_URL = "https://router.project-osrm.org/route/v1/driving/";
    private static final String TAG = "NavState";
    private static final long INCIDENT_TTL_MS = 2L * 60 * 60_000L;

    private static NavState instance;

    static NavState get(Context c) {
        if (instance == null) instance = new NavState(c.getApplicationContext());
        return instance;
    }

    private final Context appCtx;
    private final SharedPreferences p;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();
    private final List<RouteOption> alternatives = new ArrayList<>();
    private int selectedIdx = 0;

    private final List<GeoPoint> route = new ArrayList<>();
    private final List<Step> steps = new ArrayList<>();
    private Place destination;
    private double routeSeconds, routeMeters;
    private double remainingMeters = -1;
    private double remainingSeconds = -1;
    private String instruction = "";
    private String followingInst = "";
    private String nextIcon = "⬆";
    private String nextDist = "";
    private String nextStreet = "";
    private String nextLanes = "↑ ↑ ↑";
    private String status = "";
    private Location last;
    private long lastRouteRequest;
    private int requestId;
    private boolean routing;

    private final Set<String> spokenStepKeys = new HashSet<>();
    private final Set<String> alertedIncidents = new HashSet<>();

    private NavState(Context c) {
        appCtx = c.getApplicationContext();
        p = appCtx.getSharedPreferences("nav", Context.MODE_PRIVATE);
        restore();
    }

    void addListener(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
    }

    void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void changed() {
        for (Listener l : new ArrayList<>(listeners)) l.onNavChanged();
    }

    Place destination() { return destination; }
    List<GeoPoint> route() { return route; }
    List<RouteOption> alternatives() { return alternatives; }
    int selectedRouteIndex() { return selectedIdx; }

    String instruction() { return instruction; }
    String followingInstruction() { return followingInst; }
    String nextManeuverIcon() { return nextIcon; }
    String nextManeuverDistance() { return nextDist; }
    String nextManeuverStreet() { return nextStreet; }
    String nextManeuverLanes() { return nextLanes; }

    Location lastLocation() {
        if (last != null) return last;
        if (p.contains("last_lat") && p.contains("last_lon")) {
            double lat = Double.longBitsToDouble(p.getLong("last_lat", 0L));
            double lon = Double.longBitsToDouble(p.getLong("last_lon", 0L));
            if (Math.abs(lat) > 0.0001 || Math.abs(lon) > 0.0001) {
                Location l = new Location("cached");
                l.setLatitude(lat);
                l.setLongitude(lon);
                return l;
            }
        }
        return null;
    }
    double remainingMeters() { return remainingMeters >= 0 ? remainingMeters : routeMeters; }
    double remainingSeconds() { return remainingSeconds >= 0 ? remainingSeconds : routeSeconds; }

    String remainingDistance() {
        if (destination == null || route.isEmpty()) return "";
        return distance(remainingMeters());
    }

    String remainingDuration() {
        if (destination == null || route.isEmpty()) return "";
        long min = Math.max(1, Math.round(remainingSeconds() / 60));
        return min >= 60 ? (min / 60) + " h " + (min % 60) + " min" : min + " min";
    }

    String etaClock() {
        if (destination == null || route.isEmpty() || remainingSeconds() <= 0) return "--:--";
        long etaMs = System.currentTimeMillis() + Math.round(remainingSeconds() * 1000.0);
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(etaMs));
    }

    /** "3,2 km · 7 min" hasta el destino; vacio sin destino. */
    String summary() {
        if (destination == null) return "";
        if (routing) return "Calculando ruta…";
        if (route.isEmpty()) {
            if (last == null) return status;
            float[] d = new float[2];
            Location.distanceBetween(last.getLatitude(), last.getLongitude(), destination.lat, destination.lon, d);
            return distance(d[0]) + " en línea recta" + (status.isEmpty() ? "" : " · " + status);
        }
        return remainingDistance() + " · " + remainingDuration();
    }

    static String distance(double meters) {
        if (meters < 950) return (Math.round(meters / 10) * 10) + " m";
        return String.format(new Locale("es"), "%.1f km", meters / 1000);
    }

    void selectAlternative(int idx) {
        if (idx < 0 || idx >= alternatives.size()) return;
        selectedIdx = idx;
        RouteOption opt = alternatives.get(idx);
        route.clear();
        route.addAll(opt.points);
        steps.clear();
        steps.addAll(opt.steps);
        routeMeters = opt.meters;
        routeSeconds = opt.seconds;
        remainingMeters = opt.meters;
        remainingSeconds = opt.seconds;
        spokenStepKeys.clear();
        save();
        if (last != null) updateProgress(last);
        changed();
    }

    // ---------- Destino y ruta ----------

    void navigateTo(Place place) {
        destination = place;
        alternatives.clear();
        selectedIdx = 0;
        route.clear();
        steps.clear();
        spokenStepKeys.clear();
        instruction = "";
        followingInst = "";
        nextIcon = "⬆";
        nextDist = "";
        nextStreet = "";
        status = "";
        remainingMeters = -1;
        remainingSeconds = -1;
        addRecent(place);
        save();
        requestRoute();
        changed();
    }

    void stop() {
        destination = null;
        requestId++;
        routing = false;
        alternatives.clear();
        selectedIdx = 0;
        route.clear();
        steps.clear();
        spokenStepKeys.clear();
        instruction = "";
        followingInst = "";
        nextIcon = "⬆";
        nextDist = "";
        nextStreet = "";
        status = "";
        remainingMeters = -1;
        remainingSeconds = -1;
        save();
        changed();
    }

    /** Posicion nueva del GPS: avanza maniobras, voz, alertas de incidentes y recalcula fuera de ruta. */
    void onLocation(Location l) {
        if (l == null) return;
        boolean first = last == null;
        last = new Location(l);
        p.edit()
                .putLong("last_lat", Double.doubleToRawLongBits(l.getLatitude()))
                .putLong("last_lon", Double.doubleToRawLongBits(l.getLongitude()))
                .apply();
        checkNearbyIncidents(l);
        if (destination == null) return;

        float[] d = new float[2];
        Location.distanceBetween(l.getLatitude(), l.getLongitude(), destination.lat, destination.lon, d);
        if (d[0] < 38) {
            String name = destination.name;
            stop();
            int comma = name.indexOf(',');
            final String arrived = "Llegaste a " + (comma > 0 ? name.substring(0, comma) : name);
            instruction = arrived;
            nextIcon = "🏁";
            speakIfEnabled(arrived);
            changed();
            main.postDelayed(() -> {
                if (instruction.equals(arrived)) {
                    instruction = "";
                    nextIcon = "⬆";
                    changed();
                }
            }, 15_000L);
            return;
        }
        if (route.size() < 2) {
            if (first || SystemClock.elapsedRealtime() - lastRouteRequest > 30_000L) requestRoute();
            changed();
            return;
        }
        updateProgress(l);
        changed();
    }

    private void updateProgress(Location l) {
        int nearest = 0;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < route.size() - 1; i++) {
            double m = segmentMeters(l.getLatitude(), l.getLongitude(), route.get(i), route.get(i + 1));
            if (m < best) {
                best = m;
                nearest = i;
            }
        }
        if (best > 70 && SystemClock.elapsedRealtime() - lastRouteRequest > 20_000L) {
            speakIfEnabled("Recalculando ruta");
            requestRoute();
        }
        double meters = meters(l.getLatitude(), l.getLongitude(), route.get(nearest + 1));
        for (int i = nearest + 1; i < route.size() - 1; i++) {
            meters += meters(route.get(i).getLatitude(), route.get(i).getLongitude(), route.get(i + 1));
        }
        remainingMeters = meters;
        remainingSeconds = routeMeters > 0 ? routeSeconds * (meters / routeMeters) : routeSeconds;

        instruction = "";
        followingInst = "";
        nextDist = "";
        nextStreet = "";
        nextIcon = "⬆";

        for (int sIdx = 0; sIdx < steps.size(); sIdx++) {
            Step s = steps.get(sIdx);
            if (s.index > nearest) {
                double to = meters(l.getLatitude(), l.getLongitude(), route.get(nearest + 1));
                for (int i = nearest + 1; i < Math.min(s.index, route.size() - 1); i++) {
                    to += meters(route.get(i).getLatitude(), route.get(i).getLongitude(), route.get(i + 1));
                }
                nextDist = distance(to);
                nextIcon = s.icon;
                nextStreet = s.street.isEmpty() ? s.text : s.street;
                instruction = "En " + nextDist + ": " + s.text;
                if (sIdx + 1 < steps.size()) {
                    followingInst = "Después: " + steps.get(sIdx + 1).text;
                }
                maybeSpeakStep(sIdx, s, to);
                break;
            }
        }
    }

    private void maybeSpeakStep(int stepIdx, Step step, double distMeters) {
        if (distMeters <= 400 && distMeters > 160) {
            String key = stepIdx + "_400";
            if (spokenStepKeys.add(key)) {
                speakIfEnabled("En " + distance(distMeters) + ", " + step.text);
            }
        } else if (distMeters <= 120) {
            String key = stepIdx + "_120";
            if (spokenStepKeys.add(key)) {
                speakIfEnabled("Ahora, " + step.text);
            }
        }
    }

    private void speakIfEnabled(String text) {
        try {
            LauncherPrefs lp = new LauncherPrefs(appCtx);
            if (!lp.navVoiceEnabled()) return;
            new VoiceAnnouncer(appCtx).speak(text, lp.selectedVoiceId(), lp.voiceSpeed(), null);
        } catch (Throwable ignored) { }
    }

    private void checkNearbyIncidents(Location l) {
        List<Incident> inc = activeIncidents();
        for (Incident item : inc) {
            if (alertedIncidents.contains(item.id)) continue;
            float[] d = new float[1];
            Location.distanceBetween(l.getLatitude(), l.getLongitude(), item.lat, item.lon, d);
            if (d[0] <= 300f) {
                alertedIncidents.add(item.id);
                final String msg = "Alerta cercana: " + item.label + " a " + Math.round(d[0]) + " m";
                main.post(() -> Toast.makeText(appCtx, "⚠ " + msg, Toast.LENGTH_LONG).show());
                speakIfEnabled(msg);
            }
        }
    }

    private static double meters(double lat, double lon, GeoPoint b) {
        float[] d = new float[1];
        Location.distanceBetween(lat, lon, b.getLatitude(), b.getLongitude(), d);
        return d[0];
    }

    private static double segmentMeters(double lat, double lon, GeoPoint a, GeoPoint b) {
        double kx = 111320 * Math.cos(Math.toRadians(lat));
        double ax = (a.getLongitude() - lon) * kx, ay = (a.getLatitude() - lat) * 110540;
        double bx = (b.getLongitude() - lon) * kx, by = (b.getLatitude() - lat) * 110540;
        double dx = bx - ax, dy = by - ay;
        double len = dx * dx + dy * dy;
        double t = len == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len));
        return Math.hypot(ax + t * dx, ay + t * dy);
    }

    private void requestRoute() {
        final Place to = destination;
        if (to == null || routing) return;
        Location origin = lastLocation();
        final double startLat;
        final double startLon;
        final boolean approxOrigin;
        if (origin != null) {
            startLat = origin.getLatitude();
            startLon = origin.getLongitude();
            approxOrigin = "cached".equals(origin.getProvider());
        } else {
            // Ultimo respaldo para no bloquear el trazado si el radio aun no fija GPS en frio
            startLat = -0.9352;
            startLon = -78.6155;
            approxOrigin = true;
        }
        lastRouteRequest = SystemClock.elapsedRealtime();
        routing = true;
        status = approxOrigin ? "calculando ruta (ubicación aproximada)…" : "calculando ruta…";
        final int id = ++requestId;
        new Thread(() -> {
            final List<RouteOption> foundRoutes = new ArrayList<>();
            String error = "";
            try {
                List<NavApiClient.RouteResult> apiRoutes =
                        NavApiClient.fetchRoutes(startLat, startLon, to.lat, to.lon);
                int max = Math.min(3, apiRoutes.size());
                for (int ri = 0; ri < max; ri++) {
                    NavApiClient.RouteResult rr = apiRoutes.get(ri);
                    List<GeoPoint> points = new ArrayList<>();
                    for (NavApiClient.LatLon ll : rr.points) {
                        points.add(new GeoPoint(ll.lat, ll.lon));
                    }
                    List<Step> foundSteps = new ArrayList<>();
                    for (int k = 0; k < rr.steps.size(); k++) {
                        NavApiClient.RouteStep st = rr.steps.get(k);
                        int approxIdx = rr.steps.size() <= 1 ? 0
                                : Math.min(points.size() - 1, (k * points.size()) / rr.steps.size());
                        String icon = maneuverIconFor(st.maneuverType, st.modifier);
                        foundSteps.add(new Step(st.instruction, st.roadName, icon, st.lanesHint, approxIdx));
                    }
                    String via = (rr.steps.size() > 1 && !rr.steps.get(1).roadName.isEmpty())
                            ? rr.steps.get(1).roadName
                            : rr.provider;
                    if (points.size() >= 2) {
                        foundRoutes.add(new RouteOption(points, foundSteps, rr.distanceM, rr.durationS, via));
                    }
                }
                if (foundRoutes.isEmpty()) {
                    error = "no se encontró ruta vehicular";
                }
            } catch (Throwable e) {
                Log.w(TAG, "error ruteo real", e);
                error = "sin conexión de ruteo";
            }
            final String err = error;
            main.post(() -> {
                if (id != requestId) return;
                routing = false;
                status = err;
                if (err.isEmpty() && !foundRoutes.isEmpty()) {
                    alternatives.clear();
                    alternatives.addAll(foundRoutes);
                    selectAlternative(0);
                    if (!foundRoutes.get(0).steps.isEmpty()) {
                        nextLanes = foundRoutes.get(0).steps.get(0).lanesHint;
                    }
                } else {
                    changed();
                }
            });
        }, "route").start();
        changed();
    }

    private static String maneuverIconFor(String type, String mod) {
        if ("arrive".equals(type)) return "🏁";
        if ("roundabout".equals(type) || "rotary".equals(type)) return "↺";
        if (mod != null) {
            if (mod.contains("uturn")) return "↩";
            if (mod.contains("left")) return "↰";
            if (mod.contains("right")) return "↱";
        }
        return "⬆";
    }

    /** Devuelve {texto completo, nombre de calle, ícono direccional}. */
    private static String[] describeDetailed(JSONObject step) throws JSONException {
        JSONObject m = step.getJSONObject("maneuver");
        String type = m.optString("type");
        String mod = m.optString("modifier");
        String street = step.optString("name").trim();
        String side = mod.contains("left") ? "a la izquierda" : mod.contains("right") ? "a la derecha" : "";
        String icon = "⬆";
        String text;
        if (type.equals("arrive")) return new String[]{"llegas a tu destino", street, "🏁"};
        if (type.startsWith("roundabout") || type.equals("rotary")) {
            int exit = m.optInt("exit", 0);
            icon = "↺";
            text = exit > 0 ? "en la rotonda toma la salida " + exit : "entra a la rotonda";
        } else if (mod.equals("uturn")) {
            icon = "↺";
            text = "da la vuelta en U";
        } else if (side.isEmpty()) {
            icon = "⬆";
            text = "sigue recto";
        } else if (mod.startsWith("slight") || type.equals("fork") || type.equals("merge")) {
            icon = mod.contains("left") ? "↖" : "↗";
            text = "mantente " + side;
        } else {
            icon = mod.contains("left") ? "↰" : "↱";
            text = (mod.startsWith("sharp") ? "gira cerrado " : "gira ") + side;
        }
        String full = street.isEmpty() ? text : (text + " en " + street);
        return new String[]{full, street, icon};
    }

    // ---------- Incidentes viales estilo Waze ----------

    void addIncident(String type, double lat, double lon) {
        String label;
        switch (type) {
            case "policia": label = "Policía / Control"; break;
            case "trafico": label = "Tráfico pesado"; break;
            case "accidente": label = "Accidente"; break;
            case "peligro": label = "Peligro en vía"; break;
            case "bache": label = "Bache / Obra"; break;
            default: label = "Reporte vial"; break;
        }
        List<Incident> all = activeIncidents();
        all.add(0, new Incident(UUID.randomUUID().toString(), type, label, lat, lon, System.currentTimeMillis()));
        while (all.size() > 40) all.remove(all.size() - 1);
        saveIncidents(all);
        changed();
    }

    List<Incident> activeIncidents() {
        List<Incident> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        try {
            JSONArray a = new JSONArray(p.getString("incidents", "[]"));
            boolean pruned = false;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                long ts = o.optLong("ts", 0L);
                if (now - ts > INCIDENT_TTL_MS) { pruned = true; continue; }
                out.add(new Incident(
                        o.optString("id"),
                        o.optString("type"),
                        o.optString("label"),
                        o.optDouble("lat"),
                        o.optDouble("lon"),
                        ts
                ));
            }
            if (pruned) saveIncidents(out);
        } catch (JSONException ignored) { }
        return out;
    }

    private void saveIncidents(List<Incident> list) {
        JSONArray a = new JSONArray();
        for (Incident inc : list) {
            try {
                a.put(new JSONObject()
                        .put("id", inc.id)
                        .put("type", inc.type)
                        .put("label", inc.label)
                        .put("lat", inc.lat)
                        .put("lon", inc.lon)
                        .put("ts", inc.createdAt));
            } catch (JSONException ignored) { }
        }
        p.edit().putString("incidents", a.toString()).apply();
    }

    // ---------- Busqueda y categorias POI ----------

    void searchCategory(String categoryQuery, Location near, Results out) {
        search(categoryQuery, near, out);
    }

    void search(final String query, final Location near, final Results out) {
        final Location bias = near != null ? near : lastLocation();
        new Thread(() -> {
            final List<Place> places = new ArrayList<>();
            String error = null;
            try {
                Double nLat = bias != null ? bias.getLatitude() : null;
                Double nLon = bias != null ? bias.getLongitude() : null;
                List<NavApiClient.GeoPlace> found = NavApiClient.geocode(query, nLat, nLon, 10);
                for (NavApiClient.GeoPlace gp : found) {
                    String full = gp.subtitle.isEmpty() ? gp.name : (gp.name + ", " + gp.subtitle);
                    boolean repeated = false;
                    for (Place pl : places) repeated |= pl.name.equalsIgnoreCase(full);
                    if (!repeated) places.add(new Place(full, gp.lat, gp.lon));
                }
                if (places.isEmpty()) {
                    error = "Sin resultados para \"" + query + "\".";
                }
            } catch (Throwable e) {
                error = "Sin conexión: usa un lugar guardado, mapa offline o mantén pulsado el mapa.";
            }
            final String err = error;
            main.post(() -> out.onResults(places, err));
        }, "search").start();
    }

    private static String download(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(12000);
        c.setRequestProperty("User-Agent", "com.kazevel.os");
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    // ---------- Lugares guardados y recientes ----------

    Place findSavedByName(String name) {
        if (name == null) return null;
        for (Place pl : saved()) {
            if (pl.name.equalsIgnoreCase(name)) return pl;
        }
        return null;
    }

    List<Place> saved() { return read("saved"); }
    List<Place> recent() { return read("recent"); }

    void addSaved(Place place) {
        List<Place> l = saved();
        remove(l, place.name);
        l.add(0, place);
        write("saved", l);
        changed();
    }

    void removeSaved(String name) {
        List<Place> l = saved();
        remove(l, name);
        write("saved", l);
        changed();
    }

    private void addRecent(Place place) {
        List<Place> l = recent();
        remove(l, place.name);
        l.add(0, place);
        while (l.size() > 15) l.remove(l.size() - 1);
        write("recent", l);
    }

    private static void remove(List<Place> l, String name) {
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).name.equalsIgnoreCase(name)) l.remove(i);
        }
    }

    private List<Place> read(String key) {
        List<Place> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(place(a.getJSONObject(i)));
        } catch (JSONException e) {
            Log.w(TAG, "lista de lugares dañada: " + key, e);
        }
        return out;
    }

    private void write(String key, List<Place> places) {
        JSONArray a = new JSONArray();
        for (Place pl : places) a.put(json(pl));
        p.edit().putString(key, a.toString()).apply();
    }

    private static Place place(JSONObject o) throws JSONException {
        return new Place(o.getString("n"), o.getDouble("a"), o.getDouble("o"));
    }

    private static JSONObject json(Place pl) {
        JSONObject o = new JSONObject();
        try {
            o.put("n", pl.name).put("a", pl.lat).put("o", pl.lon);
        } catch (JSONException e) {
            Log.w(TAG, "lugar no valido", e);
        }
        return o;
    }

    private void save() {
        if (destination == null) {
            p.edit().remove("dest").remove("route").apply();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (GeoPoint g : route) sb.append(g.getLatitude()).append(',').append(g.getLongitude()).append(';');
        p.edit().putString("dest", json(destination).toString()).putString("route", sb.toString())
                .putFloat("route_m", (float) routeMeters).putFloat("route_s", (float) routeSeconds).apply();
    }

    private void restore() {
        try {
            String d = p.getString("dest", "");
            if (d.isEmpty()) return;
            destination = place(new JSONObject(d));
            for (String pair : p.getString("route", "").split(";")) {
                int comma = pair.indexOf(',');
                if (comma > 0) {
                    route.add(new GeoPoint(Double.parseDouble(pair.substring(0, comma)),
                            Double.parseDouble(pair.substring(comma + 1))));
                }
            }
            routeMeters = p.getFloat("route_m", 0);
            routeSeconds = p.getFloat("route_s", 0);
            remainingMeters = routeMeters;
            remainingSeconds = routeSeconds;
        } catch (JSONException | NumberFormatException e) {
            Log.w(TAG, "ruta guardada no valida", e);
            destination = null;
        }
    }
}
