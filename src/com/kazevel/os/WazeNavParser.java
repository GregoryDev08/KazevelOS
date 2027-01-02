package com.kazevel.os;

import java.net.URLDecoder;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser puro (100% testeable en JVM) para extraer destino, calle, maniobra, distancia y ETA
 * desde notificaciones de Waze / Google Maps y enlaces geo: / waze.com / maps.google.com.
 */
public final class WazeNavParser {

    public static final String PKG_WAZE = "com.waze";
    public static final String PKG_MAPS = "com.google.android.apps.maps";

    public static final class ParsedNav {
        public final String source;
        public final String destination;
        public final String street;
        public final String distanceText;
        public final String etaText;
        public final String maneuverHint;
        public final Double lat;
        public final Double lon;
        public final long parsedAtMs;

        public ParsedNav(String source, String destination, String street,
                         String distanceText, String etaText, String maneuverHint,
                         Double lat, Double lon) {
            this.source = source == null ? "" : source;
            this.destination = destination == null ? "" : destination.trim();
            this.street = street == null ? "" : street.trim();
            this.distanceText = distanceText == null ? "" : distanceText.trim();
            this.etaText = etaText == null ? "" : etaText.trim();
            this.maneuverHint = maneuverHint == null ? "straight" : maneuverHint;
            this.lat = lat;
            this.lon = lon;
            this.parsedAtMs = System.currentTimeMillis();
        }

        public boolean hasCoordinates() {
            return lat != null && lon != null;
        }

        public boolean hasDestination() {
            return !destination.isEmpty() || hasCoordinates();
        }
    }

    private static final Pattern DIST_PATTERN = Pattern.compile(
            "\\b(\\d+(?:[.,]\\d+)?\\s*(?:km|m|mi|ft))\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern ETA_TIME_PATTERN = Pattern.compile(
            "\\b(\\d{1,2}:\\d{2})\\b");
    private static final Pattern ETA_DUR_PATTERN = Pattern.compile(
            "\\b(\\d+\\s*(?:h|hr|hrs|hora|horas|min|mins)\\b(?:\\s*\\d+\\s*min)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern COORD_PATTERN = Pattern.compile(
            "(-?\\d{1,2}\\.\\d{3,})\\s*,\\s*(-?\\d{1,3}\\.\\d{3,})");

    private static final String[] IGNORE_KEYWORDS = {
            "califica", "reseña", "review", "oferta", "novedad", "promoción", "promo",
            "actualiza", "inicia sesión", "bienvenido", "descubre", "compartir ubicación con"
    };

    public static boolean isNavPackage(String pkg) {
        return PKG_WAZE.equals(pkg) || PKG_MAPS.equals(pkg);
    }

    /** Filtra notificaciones no relacionadas con navegacion activa (promos, reseñas, alertas vacias). */
    public static boolean isLikelyNavNotification(String pkg, boolean ongoing, boolean isNavCategory,
                                                  String title, String text) {
        if (!isNavPackage(pkg)) return false;
        String combined = ((title == null ? "" : title) + " " + (text == null ? "" : text)).toLowerCase(Locale.ROOT);
        if (combined.trim().isEmpty()) return false;
        for (String kw : IGNORE_KEYWORDS) {
            if (combined.contains(kw)) return false;
        }
        if (isNavCategory || ongoing) return true;
        // Sin ongoing, solo aceptar si contiene distancia o palabra clara de giro/navegacion
        return DIST_PATTERN.matcher(combined).find()
                || combined.contains("hacia ")
                || combined.contains("gir")
                || combined.contains("turn ")
                || combined.contains("llegada")
                || combined.contains("destino");
    }

    /** Extrae informacion estructurada de una notificacion de Waze o Google Maps. */
    public static ParsedNav parseNotification(String pkg, String title, String text, String subText) {
        String source = PKG_WAZE.equals(pkg) ? "Waze" : (PKG_MAPS.equals(pkg) ? "Google Maps" : "Externa");
        String t = title == null ? "" : title.trim();
        String b = text == null ? "" : text.trim();
        String s = subText == null ? "" : subText.trim();
        String all = (t + " · " + b + " · " + s).trim();

        String dist = "";
        Matcher dm = DIST_PATTERN.matcher(all);
        if (dm.find()) dist = dm.group(1).trim();

        String eta = "";
        Matcher tm = ETA_TIME_PATTERN.matcher(s + " " + b);
        if (tm.find()) eta = tm.group(1);
        else {
            Matcher durM = ETA_DUR_PATTERN.matcher(s + " " + b);
            if (durM.find()) eta = durM.group(1).trim();
        }

        String maneuver = detectManeuver(t + " " + b);

        // Detectar calle actual vs destino
        String street = t;
        String dest = "";
        if (street.contains(" - ")) {
            String[] p = street.split(" - ", 2);
            if (DIST_PATTERN.matcher(p[0]).find()) {
                if (dist.isEmpty()) dist = p[0].trim();
                street = p[1].trim();
            }
        }
        // Limpiar prefijos tipo "En 200 m " o "Gira a la derecha en "
        String lowerB = b.toLowerCase(Locale.ROOT);
        if (lowerB.startsWith("hacia ") || lowerB.startsWith("toward ")) {
            dest = b.substring(b.indexOf(' ') + 1).trim();
        } else if (lowerB.startsWith("destino:")) {
            dest = b.substring(8).trim();
        } else if (!s.isEmpty() && !s.matches(".*\\d+:\\d+.*") && s.length() > 3) {
            dest = s;
        } else if (dest.isEmpty() && street.length() > 2 && !street.toLowerCase(Locale.ROOT).startsWith("en ")) {
            // Si Waze solo reporta el destino en el titulo ("Coral Hipermercados Ambato")
            dest = cleanDestinationLine(street);
        }

        if (dest.isEmpty() && !b.isEmpty()) {
            dest = cleanDestinationLine(b);
        }
        dest = stripTrailingEtaTokens(dest);

        Double lat = null, lon = null;
        Matcher cm = COORD_PATTERN.matcher(all);
        if (cm.find()) {
            try {
                lat = Double.parseDouble(cm.group(1));
                lon = Double.parseDouble(cm.group(2));
            } catch (NumberFormatException ignored) { }
        }

        return new ParsedNav(source, dest, street, dist, eta, maneuver, lat, lon);
    }

    /** Extrae destino/coordenadas desde geo:, waze.com/ul o enlaces de Google Maps. */
    public static ParsedNav parseSharedUrl(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        String s = raw.trim();
        String source = "Compartir";
        if (s.toLowerCase(Locale.ROOT).contains("waze")) source = "Waze";
        else if (s.toLowerCase(Locale.ROOT).contains("maps") || s.toLowerCase(Locale.ROOT).contains("goo.gl")) source = "Google Maps";

        // Caso geo:lat,lon?q=label
        if (s.toLowerCase(Locale.ROOT).startsWith("geo:")) {
            String rest = s.substring(4);
            String label = extractQueryParam(rest, "q");
            Matcher cm = COORD_PATTERN.matcher(rest);
            Double lat = null, lon = null;
            if (cm.find()) {
                lat = safeDouble(cm.group(1));
                lon = safeDouble(cm.group(2));
            }
            if (lat != null && lon != null && Math.abs(lat) < 0.0001 && Math.abs(lon) < 0.0001) {
                lat = null;
                lon = null;
            }
            String dest = label != null ? cleanLabel(label) : "";
            return new ParsedNav(source, dest, "", "", "", "straight", lat, lon);
        }

        // Caso waze.com/ul?ll=lat,lon&q=...
        String ll = extractQueryParam(s, "ll");
        if (ll == null) ll = extractQueryParam(s, "destination");
        String q = extractQueryParam(s, "q");
        if (q == null) q = extractQueryParam(s, "query");

        Double lat = null, lon = null;
        if (ll != null) {
            Matcher cm = COORD_PATTERN.matcher(ll);
            if (cm.find()) {
                lat = safeDouble(cm.group(1));
                lon = safeDouble(cm.group(2));
            }
        }
        if (lat == null) {
            Matcher cm = COORD_PATTERN.matcher(s);
            if (cm.find()) {
                lat = safeDouble(cm.group(1));
                lon = safeDouble(cm.group(2));
            }
        }
        String dest = q != null ? cleanLabel(q) : "";
        if (dest.isEmpty() && lat == null) return null;
        return new ParsedNav(source, dest, "", "", "", "straight", lat, lon);
    }

    private static String extractQueryParam(String url, String key) {
        int qIdx = url.indexOf('?');
        if (qIdx < 0) return null;
        String query = url.substring(qIdx + 1);
        int hash = query.indexOf('#');
        if (hash >= 0) query = query.substring(0, hash);
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String k = pair.substring(0, eq).trim();
            if (key.equalsIgnoreCase(k)) {
                try {
                    return URLDecoder.decode(pair.substring(eq + 1), "UTF-8");
                } catch (Exception e) {
                    return pair.substring(eq + 1);
                }
            }
        }
        return null;
    }

    private static String cleanLabel(String raw) {
        if (raw == null) return "";
        String out = raw.trim();
        Matcher cm = COORD_PATTERN.matcher(out);
        if (cm.matches()) return "";
        int paren = out.indexOf('(');
        if (paren >= 0 && out.endsWith(")")) {
            return out.substring(paren + 1, out.length() - 1).trim();
        }
        return out;
    }

    private static String cleanDestinationLine(String raw) {
        String s = raw.trim();
        if (s.contains("·")) s = s.split("·")[0].trim();
        if (s.contains("•")) s = s.split("•")[0].trim();
        return s;
    }

    private static String stripTrailingEtaTokens(String s) {
        if (s == null) return "";
        return s.replaceAll("\\s*[·•|]\\s*\\d{1,2}:\\d{2}.*$", "")
                .replaceAll("\\s*\\(\\d+\\s*min.*\\)$", "")
                .trim();
    }

    private static String detectManeuver(String text) {
        String l = text.toLowerCase(Locale.ROOT);
        if (l.contains("rotonda") || l.contains("glorieta") || l.contains("roundabout")) return "roundabout";
        if (l.contains("vuelta en u") || l.contains("retorno") || l.contains("u-turn")) return "uturn";
        if (l.contains("izquierda") || l.contains("left")) return "left";
        if (l.contains("derecha") || l.contains("right")) return "right";
        if (l.contains("salida") || l.contains("rampa") || l.contains("exit")) return "exit";
        if (l.contains("llegaste") || l.contains("destino") || l.contains("arrive")) return "arrive";
        return "straight";
    }

    private static Double safeDouble(String s) {
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private WazeNavParser() { }
}
