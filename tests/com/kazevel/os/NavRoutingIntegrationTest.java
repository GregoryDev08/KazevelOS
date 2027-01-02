package com.kazevel.os;

import java.util.List;

/**
 * Prueba de integracion real + unitaria del motor de geocodificacion y ruteo NavApiClient.
 * Verifica la busqueda y trazado real Latacunga -> "Ambato, Coral Hipermercados".
 */
public final class NavRoutingIntegrationTest {

    private static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError("FALLO NavRouting: " + msg);
    }

    public static void main(String[] args) {
        int passed = 0;

        // 1. Prueba unitaria offline del parser Photon
        String photonSample = "{\"features\":[{\"geometry\":{\"coordinates\":[-78.625,-1.258]},\"properties\":{\"name\":\"Coral Hipermercados\",\"city\":\"Ambato\",\"country\":\"Ecuador\"}}]}";
        List<NavApiClient.GeoPlace> pp = NavApiClient.parsePhotonFeatures(photonSample);
        check(pp.size() == 1 && pp.get(0).name.contains("Coral"), "parsePhotonFeatures");
        System.out.println("PASS [1/4] Parser offline Photon");
        passed++;

        // 2. Prueba unitaria offline del parser OSRM + pasos en español
        String osrmSample = "{\"routes\":[{\"distance\":42500,\"duration\":2800,\"geometry\":{\"coordinates\":[[-78.615,-0.935],[-78.620,-1.100],[-78.625,-1.258]]},\"legs\":[{\"steps\":[{\"distance\":42500,\"duration\":2800,\"name\":\"Panamericana Sur\",\"maneuver\":{\"type\":\"depart\",\"modifier\":\"straight\",\"location\":[-78.615,-0.935]}}]}]}]}";
        List<NavApiClient.RouteResult> or = NavApiClient.parseOsrmRoutes(osrmSample, "test");
        check(or.size() == 1 && or.get(0).points.size() == 3 && or.get(0).distanceM > 40000, "parseOsrmRoutes");
        System.out.println("PASS [2/4] Parser offline OSRM + instrucciones");
        passed++;

        // 3. Decodificador polyline6 Valhalla
        List<NavApiClient.LatLon> poly = NavApiClient.decodePolyline6("_izlhA~rlgdF_{geC~ywl@_kwzCn`{nI");
        check(poly.size() >= 2, "decodePolyline6 size=" + poly.size());
        System.out.println("PASS [3/4] Decodificador polyline6 (Valhalla)");
        passed++;

        // 4. Prueba real en vivo: Latacunga (-0.9352, -78.6155) -> "Ambato, Coral Hipermercados"
        try {
            List<NavApiClient.GeoPlace> found = NavApiClient.geocode("Ambato, Coral Hipermercados", -0.9352, -78.6155, 5);
            check(!found.isEmpty(), "geocode devolvio vacio para Ambato, Coral Hipermercados");
            NavApiClient.GeoPlace dest = found.get(0);
            System.out.println("   Destino encontrado (" + dest.source + "): " + dest.name + " [" + dest.lat + ", " + dest.lon + "]");
            check(dest.lat < -1.10 && dest.lat > -1.40, "latitud fuera de Ambato: " + dest.lat);
            check(dest.lon < -78.45 && dest.lon > -78.80, "longitud fuera de Ambato: " + dest.lon);

            NavApiClient.RouteResult route = NavApiClient.fetchBestRoute(-0.9352, -78.6155, dest.lat, dest.lon);
            check(route != null, "fetchBestRoute devolvio null");
            check(route.points.size() > 20, "polilinea muy corta: " + route.points.size());
            double km = route.distanceM / 1000.0;
            double min = route.durationS / 60.0;
            System.out.println(String.format(java.util.Locale.US,
                    "   Ruta real (%s): %d puntos, %.1f km, %.0f min, %d pasos",
                    route.provider, route.points.size(), km, min, route.steps.size()));
            check(km >= 25.0 && km <= 75.0, "distancia inesperada Latacunga->Ambato: " + km + " km");
            check(min >= 15.0 && min <= 150.0, "duracion inesperada: " + min + " min");
            check(!route.steps.isEmpty(), "sin instrucciones paso a paso");
            System.out.println("PASS [4/4] Geocodificacion y ruteo REAL Latacunga -> Ambato, Coral Hipermercados");
            passed++;
        } catch (Throwable t) {
            System.out.println("WARN [4/4] Prueba en vivo no pudo completar (" + t.getMessage() + ")");
            throw t;
        }

        System.out.println("RESULTADO NavRoutingIntegrationTest: " + passed + "/4 pruebas aprobadas.");
    }
}
