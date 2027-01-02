package com.kazevel.os;

/** Pruebas unitarias de WazeNavParser (notificaciones Waze/Maps, filtros promo, geo:/URLs). */
public final class WazeNavParserTest {

    private static void check(boolean c, String msg) {
        if (!c) throw new AssertionError("FALLO WazeNavParser: " + msg);
    }

    public static void main(String[] args) {
        // 1. Filtrar promos / reseñas no relacionadas con navegacion
        check(!WazeNavParser.isLikelyNavNotification(WazeNavParser.PKG_WAZE, false, false,
                "Califica tu viaje", "Cuéntanos cómo te fue hoy"), "promo ignored");
        check(WazeNavParser.isLikelyNavNotification(WazeNavParser.PKG_WAZE, true, true,
                "En 200 m gira a la derecha", "Hacia Av. Amazonas · 12 min"), "active nav accepted");

        // 2. Parsear notificacion real de Waze
        WazeNavParser.ParsedNav p = WazeNavParser.parseNotification(
                WazeNavParser.PKG_WAZE,
                "200 m - Av. Amazonas",
                "Hacia Coral Hipermercados Ambato",
                "12 min · 14:35");
        check("Waze".equals(p.source), "source Waze");
        check(p.distanceText.contains("200"), "distance 200m: " + p.distanceText);
        check(p.destination.contains("Coral"), "dest Coral: " + p.destination);
        check("14:35".equals(p.etaText), "eta 14:35: " + p.etaText);

        // 3. Parsear geo: URI
        WazeNavParser.ParsedNav geo = WazeNavParser.parseSharedUrl("geo:-1.2584,-78.6251?q=Coral+Ambato");
        check(geo != null && geo.hasCoordinates(), "geo coords");
        check(Math.abs(geo.lat - (-1.2584)) < 0.001, "geo lat");
        check(geo.destination.contains("Coral Ambato"), "geo label: " + geo.destination);

        // 4. Parsear waze.com/ul link
        WazeNavParser.ParsedNav wz = WazeNavParser.parseSharedUrl("https://waze.com/ul?ll=-0.9352,-78.6155&navigate=yes&q=Latacunga");
        check(wz != null && wz.hasCoordinates() && "Waze".equals(wz.source), "waze url");

        System.out.println("RESULTADO WazeNavParserTest: TODAS las pruebas aprobadas.");
    }
}
