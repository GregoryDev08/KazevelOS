package com.kazevel.os;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Cliente HTTP puro Java (100% testeable en JVM sin Android SDK ni mocks) para:
 * - Geocodificacion real: Photon (primario) -> Nominatim (respaldo)
 * - Geocodificacion inversa real: Photon -> Nominatim
 * - Ruteo vehicular real: FOSSGIS OSRM (primario) -> OSRM Demo (respaldo) -> Valhalla (respaldo)
 */
public final class NavApiClient {

    public static final String USER_AGENT = "KazevelOS/12.0 (https://kazevel.vercel.app; contact@gresoft.ec)";
    private static final String PHOTON_SEARCH = "https://photon.komoot.io/api/";
    private static final String PHOTON_REVERSE = "https://photon.komoot.io/reverse";
    private static final String NOMINATIM_SEARCH = "https://nominatim.openstreetmap.org/search";
    private static final String NOMINATIM_REVERSE = "https://nominatim.openstreetmap.org/reverse";
    private static final String OSRM_FOSSGIS = "https://routing.openstreetmap.de/routed-car/route/v1/driving/";
    private static final String OSRM_DEMO = "https://router.project-osrm.org/route/v1/driving/";
    private static final String VALHALLA_URL = "https://valhalla1.openstreetmap.de/route";

    public static final class LatLon {
        public final double lat;
        public final double lon;

        public LatLon(double lat, double lon) {
            this.lat = lat;
            this.lon = lon;
        }
    }

    public static final class GeoPlace {
        public final String name;
        public final String subtitle;
        public final double lat;
        public final double lon;
        public final String source;

        public GeoPlace(String name, String subtitle, double lat, double lon, String source) {
            this.name = name == null ? "" : name.trim();
            this.subtitle = subtitle == null ? "" : subtitle.trim();
            this.lat = lat;
            this.lon = lon;
            this.source = source == null ? "" : source;
        }
    }

    public static final class RouteStep {
        public final String instruction;
        public final String roadName;
        public final String maneuverType;
        public final String modifier;
        public final double distanceM;
        public final double durationS;
        public final double lat;
        public final double lon;
        public final String lanesHint; // p. ej. "↑ ↑ ↗"

        public RouteStep(String instruction, String roadName, String maneuverType, String modifier,
                         double distanceM, double durationS, double lat, double lon, String lanesHint) {
            this.instruction = instruction;
            this.roadName = roadName == null ? "" : roadName;
            this.maneuverType = maneuverType == null ? "continue" : maneuverType;
            this.modifier = modifier == null ? "" : modifier;
            this.distanceM = distanceM;
            this.durationS = durationS;
            this.lat = lat;
            this.lon = lon;
            this.lanesHint = lanesHint == null ? "" : lanesHint;
        }
    }

    public static final class RouteResult {
        public final List<LatLon> points;
        public final List<RouteStep> steps;
        public final double distanceM;
        public final double durationS;
        public final String provider;

        public RouteResult(List<LatLon> points, List<RouteStep> steps,
                           double distanceM, double durationS, String provider) {
            this.points = points;
            this.steps = steps;
            this.distanceM = distanceM;
            this.durationS = durationS;
            this.provider = provider;
        }
    }

    /** Busqueda real de destinos/direcciones/PDIs sesgada por ubicacion GPS. */
    public static List<GeoPlace> geocode(String query, Double nearLat, Double nearLon, int limit) {
        if (query == null || query.trim().isEmpty()) return Collections.emptyList();
        int lim = Math.max(1, Math.min(12, limit));

        // 1. Photon (rapido, sesgado por proximidad sin bloqueos agresivos 403)
        List<GeoPlace> res = geocodePhoton(query.trim(), nearLat, nearLon, lim);
        if (!res.isEmpty()) return res;

        // 2. Nominatim con User-Agent RFC valido
        res = geocodeNominatim(query.trim(), nearLat, nearLon, lim);
        return res;
    }

    /** Geocodificacion inversa real para mostrar direccion real en el modal "Este punto". */
    public static String reverseGeocode(double lat, double lon) {
        try {
            String url = String.format(Locale.US, "%s?lat=%.6f&lon=%.6f&lang=es", PHOTON_REVERSE, lat, lon);
            String json = httpGet(url, 6000, 8000);
            List<GeoPlace> parsed = parsePhotonFeatures(json);
            if (!parsed.isEmpty()) {
                GeoPlace p = parsed.get(0);
                if (!p.name.isEmpty() && !p.subtitle.isEmpty()) return p.name + ", " + p.subtitle;
                if (!p.name.isEmpty()) return p.name;
            }
        } catch (Exception ignored) { }
        try {
            String url = String.format(Locale.US, "%s?format=json&lat=%.6f&lon=%.6f&zoom=18&addressdetails=1",
                    NOMINATIM_REVERSE, lat, lon);
            String json = httpGet(url, 6000, 8000);
            String disp = extractJsonString(json, "display_name");
            if (disp != null && !disp.trim().isEmpty()) return disp.trim();
        } catch (Exception ignored) { }
        return String.format(Locale.US, "%.5f, %.5f", lat, lon);
    }

    /** Calcula rutas reales por carretera (con alternativas cuando el proveedor lo soporta). */
    public static List<RouteResult> fetchRoutes(double startLat, double startLon,
                                                double endLat, double endLon) {
        List<RouteResult> routes = fetchOsrm(OSRM_FOSSGIS, "OSRM-FOSSGIS", startLat, startLon, endLat, endLon);
        if (!routes.isEmpty()) return routes;

        routes = fetchOsrm(OSRM_DEMO, "OSRM-Demo", startLat, startLon, endLat, endLon);
        if (!routes.isEmpty()) return routes;

        RouteResult valhalla = fetchValhalla(startLat, startLon, endLat, endLon);
        if (valhalla != null) {
            List<RouteResult> single = new ArrayList<RouteResult>();
            single.add(valhalla);
            return single;
        }
        return Collections.emptyList();
    }

    public static RouteResult fetchBestRoute(double startLat, double startLon,
                                             double endLat, double endLon) {
        List<RouteResult> list = fetchRoutes(startLat, startLon, endLat, endLon);
        return list.isEmpty() ? null : list.get(0);
    }

    private static List<GeoPlace> geocodePhoton(String q, Double nearLat, Double nearLon, int limit) {
        try {
            StringBuilder sb = new StringBuilder(PHOTON_SEARCH);
            sb.append("?q=").append(URLEncoder.encode(q, "UTF-8"));
            sb.append("&limit=").append(limit);
            if (nearLat != null && nearLon != null) {
                sb.append(String.format(Locale.US, "&lat=%.5f&lon=%.5f", nearLat, nearLon));
            }
            String json = httpGet(sb.toString(), 7000, 9000);
            return parsePhotonFeatures(json);
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private static List<GeoPlace> geocodeNominatim(String q, Double nearLat, Double nearLon, int limit) {
        try {
            StringBuilder sb = new StringBuilder(NOMINATIM_SEARCH);
            sb.append("?format=json&addressdetails=1&limit=").append(limit);
            sb.append("&accept-language=es");
            sb.append("&q=").append(URLEncoder.encode(q, "UTF-8"));
            if (nearLat != null && nearLon != null) {
                double d = 0.6;
                sb.append(String.format(Locale.US, "&viewbox=%.4f,%.4f,%.4f,%.4f",
                        nearLon - d, nearLat + d, nearLon + d, nearLat - d));
            }
            String json = httpGet(sb.toString(), 7000, 10000);
            return parseNominatimArray(json);
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private static List<RouteResult> fetchOsrm(String baseUrl, String provider,
                                               double sLat, double sLon, double eLat, double eLon) {
        try {
            String url = String.format(Locale.US,
                    "%s%.6f,%.6f;%.6f,%.6f?alternatives=true&overview=full&geometries=geojson&steps=true",
                    baseUrl, sLon, sLat, eLon, eLat);
            String json = httpGet(url, 8000, 12000);
            return parseOsrmRoutes(json, provider);
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private static RouteResult fetchValhalla(double sLat, double sLon, double eLat, double eLon) {
        try {
            String body = String.format(Locale.US,
                    "{\"locations\":[{\"lat\":%.6f,\"lon\":%.6f},{\"lat\":%.6f,\"lon\":%.6f}],"
                            + "\"costing\":\"auto\",\"directions_options\":{\"language\":\"es-ES\",\"units\":\"kilometers\"}}",
                    sLat, sLon, eLat, eLon);
            String json = httpPostJson(VALHALLA_URL, body, 8000, 12000);
            return parseValhallaRoute(json);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- Lightweight pure-Java JSON parsing (zero external deps, Java 8 compatible) ----------

    static List<GeoPlace> parsePhotonFeatures(String json) {
        List<GeoPlace> out = new ArrayList<GeoPlace>();
        if (json == null || json.isEmpty()) return out;
        int fIdx = json.indexOf("\"features\"");
        if (fIdx < 0) return out;
        int pos = json.indexOf('[', fIdx);
        if (pos < 0) return out;
        List<String> objs = splitTopLevelObjects(json, pos);
        for (String feat : objs) {
            int coordIdx = feat.indexOf("\"coordinates\"");
            if (coordIdx < 0) continue;
            int a0 = feat.indexOf('[', coordIdx);
            int a1 = feat.indexOf(']', a0);
            if (a0 < 0 || a1 < 0) continue;
            String[] pair = feat.substring(a0 + 1, a1).split(",");
            if (pair.length < 2) continue;
            double lon = parseDoubleSafe(pair[0].trim(), Double.NaN);
            double lat = parseDoubleSafe(pair[1].trim(), Double.NaN);
            if (Double.isNaN(lat) || Double.isNaN(lon)) continue;

            int propIdx = feat.indexOf("\"properties\"");
            String props = propIdx >= 0 ? feat.substring(propIdx) : feat;
            String name = nonNull(extractJsonString(props, "name"));
            String street = nonNull(extractJsonString(props, "street"));
            String city = nonNull(extractJsonString(props, "city"));
            if (city.isEmpty()) city = nonNull(extractJsonString(props, "county"));
            String state = nonNull(extractJsonString(props, "state"));
            String country = nonNull(extractJsonString(props, "country"));
            if (name.isEmpty()) name = !street.isEmpty() ? street : city;
            StringBuilder sub = new StringBuilder();
            appendComma(sub, street.equals(name) ? "" : street);
            appendComma(sub, city.equals(name) ? "" : city);
            appendComma(sub, state);
            appendComma(sub, country);
            if (!name.isEmpty()) {
                out.add(new GeoPlace(name, sub.toString(), lat, lon, "Photon"));
            }
        }
        return out;
    }

    static List<GeoPlace> parseNominatimArray(String json) {
        List<GeoPlace> out = new ArrayList<GeoPlace>();
        if (json == null || json.isEmpty()) return out;
        int pos = json.indexOf('[');
        if (pos < 0) return out;
        for (String obj : splitTopLevelObjects(json, pos)) {
            double lat = parseDoubleSafe(extractJsonString(obj, "lat"), Double.NaN);
            double lon = parseDoubleSafe(extractJsonString(obj, "lon"), Double.NaN);
            String disp = nonNull(extractJsonString(obj, "display_name"));
            if (Double.isNaN(lat) || Double.isNaN(lon) || disp.isEmpty()) continue;
            String[] parts = disp.split(",");
            String name = parts[0].trim();
            String sub = disp.length() > name.length() + 1 ? disp.substring(name.length() + 1).trim() : "";
            out.add(new GeoPlace(name, sub, lat, lon, "Nominatim"));
        }
        return out;
    }

    static List<RouteResult> parseOsrmRoutes(String json, String provider) {
        List<RouteResult> out = new ArrayList<RouteResult>();
        if (json == null || !json.contains("\"routes\"")) return out;
        int rIdx = json.indexOf("\"routes\"");
        int arrPos = json.indexOf('[', rIdx);
        if (arrPos < 0) return out;
        for (String routeObj : splitTopLevelObjects(json, arrPos)) {
            double dist = extractJsonNumber(routeObj, "distance", 0.0);
            double dur = extractJsonNumber(routeObj, "duration", 0.0);
            List<LatLon> points = parseGeoJsonCoords(routeObj);
            if (points.size() < 2) continue;
            List<RouteStep> steps = parseOsrmSteps(routeObj);
            // Recalcular dist/dur top-level desde geometry/summary si estan al final del objeto
            int legIdx = routeObj.indexOf("\"legs\"");
            String topPart = legIdx > 0 ? routeObj.substring(0, legIdx) : routeObj;
            int tailIdx = routeObj.lastIndexOf("\"weight_name\"");
            String checkDist = (dist > 0) ? null : topPart;
            if (tailIdx > 0 && dist <= 0) {
                dist = extractJsonNumber(routeObj.substring(tailIdx), "distance", 0.0);
                dur = extractJsonNumber(routeObj.substring(tailIdx), "duration", 0.0);
            }
            if (dist <= 0 && !steps.isEmpty()) {
                for (RouteStep st : steps) {
                    dist += st.distanceM;
                    dur += st.durationS;
                }
            }
            if (checkDist != null && dist <= 0) {
                dist = estimatePolylineLength(points);
            }
            out.add(new RouteResult(points, steps, dist, dur, provider));
        }
        return out;
    }

    private static List<LatLon> parseGeoJsonCoords(String routeObj) {
        List<LatLon> pts = new ArrayList<LatLon>();
        int gIdx = routeObj.indexOf("\"geometry\"");
        if (gIdx < 0) return pts;
        int cIdx = routeObj.indexOf("\"coordinates\"", gIdx);
        if (cIdx < 0) return pts;
        int start = routeObj.indexOf('[', cIdx);
        if (start < 0) return pts;
        int depth = 0;
        int end = -1;
        for (int i = start; i < routeObj.length(); i++) {
            char ch = routeObj.charAt(i);
            if (ch == '[') depth++;
            else if (ch == ']') {
                depth--;
                if (depth == 0) {
                    end = i;
                    break;
                }
            }
        }
        if (end <= start) return pts;
        String raw = routeObj.substring(start + 1, end);
        int i = 0;
        while (i < raw.length()) {
            int p0 = raw.indexOf('[', i);
            if (p0 < 0) break;
            int p1 = raw.indexOf(']', p0);
            if (p1 < 0) break;
            String[] pair = raw.substring(p0 + 1, p1).split(",");
            if (pair.length >= 2) {
                double lon = parseDoubleSafe(pair[0].trim(), Double.NaN);
                double lat = parseDoubleSafe(pair[1].trim(), Double.NaN);
                if (!Double.isNaN(lat) && !Double.isNaN(lon)) {
                    pts.add(new LatLon(lat, lon));
                }
            }
            i = p1 + 1;
        }
        return pts;
    }

    private static List<RouteStep> parseOsrmSteps(String routeObj) {
        List<RouteStep> out = new ArrayList<RouteStep>();
        int sIdx = routeObj.indexOf("\"steps\"");
        if (sIdx < 0) return out;
        int arrPos = routeObj.indexOf('[', sIdx);
        if (arrPos < 0) return out;
        for (String stepObj : splitTopLevelObjects(routeObj, arrPos)) {
            double d = extractJsonNumber(stepObj, "distance", 0.0);
            double t = extractJsonNumber(stepObj, "duration", 0.0);
            String road = nonNull(extractJsonString(stepObj, "name"));
            int mIdx = stepObj.indexOf("\"maneuver\"");
            String man = mIdx >= 0 ? stepObj.substring(mIdx) : stepObj;
            String mType = nonNull(extractJsonString(man, "type"));
            String mMod = nonNull(extractJsonString(man, "modifier"));
            double lat = 0.0, lon = 0.0;
            int locIdx = man.indexOf("\"location\"");
            if (locIdx >= 0) {
                int a0 = man.indexOf('[', locIdx);
                int a1 = man.indexOf(']', a0);
                if (a0 >= 0 && a1 > a0) {
                    String[] pair = man.substring(a0 + 1, a1).split(",");
                    if (pair.length >= 2) {
                        lon = parseDoubleSafe(pair[0].trim(), 0.0);
                        lat = parseDoubleSafe(pair[1].trim(), 0.0);
                    }
                }
            }
            String lanes = parseLaneHint(stepObj, mMod);
            String instr = buildSpanishInstruction(mType, mMod, road);
            out.add(new RouteStep(instr, road, mType, mMod, d, t, lat, lon, lanes));
        }
        return out;
    }

    private static String parseLaneHint(String stepObj, String modifier) {
        int lIdx = stepObj.indexOf("\"lanes\"");
        if (lIdx >= 0) {
            int a0 = stepObj.indexOf('[', lIdx);
            if (a0 >= 0) {
                List<String> laneObjs = splitTopLevelObjects(stepObj, a0);
                if (!laneObjs.isEmpty()) {
                    StringBuilder sb = new StringBuilder();
                    int limit = Math.min(4, laneObjs.size());
                    for (int i = 0; i < limit; i++) {
                        String lo = laneObjs.get(i);
                        boolean valid = lo.contains("\"valid\":true") || lo.contains("\"valid\": true");
                        String arrow = arrowForModifier(extractJsonString(lo, "indications"));
                        if (sb.length() > 0) sb.append(' ');
                        sb.append(valid ? arrow : "·");
                    }
                    return sb.toString();
                }
            }
        }
        if (modifier.contains("right")) return "↑ ↑ ↗";
        if (modifier.contains("left")) return "↖ ↑ ↑";
        return "↑ ↑ ↑";
    }

    private static String arrowForModifier(String mod) {
        if (mod == null) return "↑";
        if (mod.contains("left")) return "↖";
        if (mod.contains("right")) return "↗";
        if (mod.contains("uturn")) return "↩";
        return "↑";
    }

    static String buildSpanishInstruction(String type, String modifier, String road) {
        String r = (road == null || road.trim().isEmpty()) ? "" : " por " + road.trim();
        if ("depart".equals(type)) return "Sal" + r;
        if ("arrive".equals(type)) return "Llegaste a tu destino";
        if ("roundabout".equals(type) || "rotary".equals(type)) return "Entra a la rotonda" + r;
        if ("off ramp".equals(type) || "on ramp".equals(type)) {
            if (modifier.contains("left")) return "Toma la salida a la izquierda" + r;
            return "Toma la salida a la derecha" + r;
        }
        if (modifier.contains("sharp left")) return "Gira fuerte a la izquierda" + r;
        if (modifier.contains("sharp right")) return "Gira fuerte a la derecha" + r;
        if (modifier.contains("slight left")) return "Mantente a la izquierda" + r;
        if (modifier.contains("slight right")) return "Mantente a la derecha" + r;
        if (modifier.contains("left")) return "Gira a la izquierda" + r;
        if (modifier.contains("right")) return "Gira a la derecha" + r;
        if (modifier.contains("uturn")) return "Haz un retorno en U" + r;
        return "Continúa recto" + r;
    }

    private static RouteResult parseValhallaRoute(String json) {
        if (json == null || !json.contains("\"shape\"")) return null;
        String shape = extractJsonString(json, "shape");
        if (shape == null || shape.isEmpty()) return null;
        List<LatLon> pts = decodePolyline6(shape);
        if (pts.size() < 2) return null;
        double distKm = extractJsonNumber(json, "length", 0.0);
        double durS = extractJsonNumber(json, "time", 0.0);
        List<RouteStep> steps = new ArrayList<RouteStep>();
        int mIdx = json.indexOf("\"maneuvers\"");
        if (mIdx >= 0) {
            int a0 = json.indexOf('[', mIdx);
            if (a0 >= 0) {
                for (String mo : splitTopLevelObjects(json, a0)) {
                    String instr = nonNull(extractJsonString(mo, "instruction"));
                    double lenKm = extractJsonNumber(mo, "length", 0.0);
                    double sec = extractJsonNumber(mo, "time", 0.0);
                    if (!instr.isEmpty()) {
                        steps.add(new RouteStep(instr, "", "continue", "", lenKm * 1000.0, sec, 0, 0, "↑ ↑ ↑"));
                    }
                }
            }
        }
        return new RouteResult(pts, steps, distKm * 1000.0, durS, "Valhalla");
    }

    /** Decodificador polyline precision 6 usado por Valhalla. */
    static List<LatLon> decodePolyline6(String encoded) {
        List<LatLon> poly = new ArrayList<LatLon>();
        int index = 0, len = encoded.length();
        long lat = 0, lng = 0;
        while (index < len) {
            long result = 0;
            int shift = 0, b;
            do {
                b = encoded.charAt(index++) - 63;
                result |= (long) (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20 && index < len);
            lat += ((result & 1) != 0 ? ~(result >> 1) : (result >> 1));

            result = 0;
            shift = 0;
            do {
                b = encoded.charAt(index++) - 63;
                result |= (long) (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20 && index < len);
            lng += ((result & 1) != 0 ? ~(result >> 1) : (result >> 1));
            poly.add(new LatLon(lat / 1e6, lng / 1e6));
        }
        return poly;
    }

    private static List<String> splitTopLevelObjects(String json, int arrayOpenPos) {
        List<String> out = new ArrayList<String>();
        int i = arrayOpenPos + 1;
        int n = json.length();
        boolean inStr = false;
        int braceDepth = 0;
        int bracketDepth = 1;
        int objStart = -1;
        while (i < n && bracketDepth > 0) {
            char c = json.charAt(i);
            if (inStr) {
                if (c == '\\') i++;
                else if (c == '"') inStr = false;
            } else {
                if (c == '"') inStr = true;
                else if (c == '[') bracketDepth++;
                else if (c == ']') bracketDepth--;
                else if (c == '{') {
                    if (braceDepth == 0 && bracketDepth == 1) objStart = i;
                    braceDepth++;
                } else if (c == '}') {
                    braceDepth--;
                    if (braceDepth == 0 && bracketDepth == 1 && objStart >= 0) {
                        out.add(json.substring(objStart, i + 1));
                        objStart = -1;
                    }
                }
            }
            i++;
        }
        return out;
    }

    private static String extractJsonString(String json, String key) {
        String token = "\"" + key + "\"";
        int k = json.indexOf(token);
        if (k < 0) return null;
        int colon = json.indexOf(':', k + token.length());
        if (colon < 0) return null;
        int i = colon + 1;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) i++;
        if (i >= json.length() || json.charAt(i) != '"') return null;
        i++;
        StringBuilder sb = new StringBuilder();
        while (i < json.length()) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                char nx = json.charAt(i + 1);
                if (nx == 'u' && i + 5 < json.length()) {
                    try {
                        sb.append((char) Integer.parseInt(json.substring(i + 2, i + 6), 16));
                        i += 6;
                        continue;
                    } catch (NumberFormatException ignored) { }
                }
                sb.append(nx);
                i += 2;
                continue;
            }
            if (c == '"') break;
            sb.append(c);
            i++;
        }
        return sb.toString();
    }

    private static double extractJsonNumber(String json, String key, double fallback) {
        String token = "\"" + key + "\"";
        int k = json.indexOf(token);
        if (k < 0) return fallback;
        int colon = json.indexOf(':', k + token.length());
        if (colon < 0) return fallback;
        int i = colon + 1;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) i++;
        int end = i;
        while (end < json.length()) {
            char c = json.charAt(end);
            if ((c >= '0' && c <= '9') || c == '-' || c == '.' || c == 'e' || c == 'E' || c == '+') {
                end++;
            } else {
                break;
            }
        }
        if (end <= i) return fallback;
        return parseDoubleSafe(json.substring(i, end), fallback);
    }

    private static double parseDoubleSafe(String s, double fb) {
        try { return Double.parseDouble(s); } catch (Exception e) { return fb; }
    }

    private static double estimatePolylineLength(List<LatLon> pts) {
        double sum = 0.0;
        for (int i = 1; i < pts.size(); i++) {
            sum += haversineMeters(pts.get(i - 1).lat, pts.get(i - 1).lon, pts.get(i).lat, pts.get(i).lon);
        }
        return sum;
    }

    public static double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        double R = 6371000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2.0 * R * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
    }

    private static void appendComma(StringBuilder sb, String part) {
        if (part == null || part.trim().isEmpty()) return;
        if (sb.length() > 0) sb.append(", ");
        sb.append(part.trim());
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }

    private static String httpGet(String urlStr, int connectMs, int readMs) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(connectMs);
        conn.setReadTimeout(readMs);
        conn.setRequestProperty("User-Agent", USER_AGENT);
        conn.setRequestProperty("Accept", "application/json");
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            throw new IllegalStateException("HTTP " + code + " desde " + urlStr);
        }
        return readAll(conn.getInputStream());
    }

    private static String httpPostJson(String urlStr, String jsonBody, int connectMs, int readMs) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setConnectTimeout(connectMs);
        conn.setReadTimeout(readMs);
        conn.setRequestProperty("User-Agent", USER_AGENT);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("Accept", "application/json");
        byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
        OutputStream os = conn.getOutputStream();
        try { os.write(bytes); } finally { os.close(); }
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            throw new IllegalStateException("HTTP " + code + " desde " + urlStr);
        }
        return readAll(conn.getInputStream());
    }

    private static String readAll(InputStream is) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        try {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            return sb.toString();
        } finally {
            br.close();
        }
    }

    private NavApiClient() { }
}
