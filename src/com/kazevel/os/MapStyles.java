package com.kazevel.os;

import android.content.Context;

import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase;
import org.osmdroid.tileprovider.tilesource.XYTileSource;
import org.osmdroid.util.MapTileIndex;

import java.io.File;

/**
 * Estilos de mapa de Kazevel Navegador sin clave API (Esri World Street Map, OpenStreetMap Standard,
 * Esri World Imagery satélite y vector offline Mapsforge) más las carpetas persistentes donde se
 * guardan las zonas y países descargados sin internet.
 */
final class MapStyles {

    static final String STYLE_AUTO = "auto";
    static final String STYLE_NIGHT = "kazevel_night";
    static final String STYLE_DAY = "kazevel_day";
    static final String STYLE_OSM = "kazevel_osm";
    static final String STYLE_SATELLITE = "kazevel_sat";
    static final String STYLE_VECTOR = "kazevel_vector";

    static final String[] CYCLE = {STYLE_AUTO, STYLE_NIGHT, STYLE_DAY, STYLE_OSM, STYLE_SATELLITE, STYLE_VECTOR};

    private MapStyles() { }

    static OnlineTileSourceBase streetSource() {
        return new OnlineTileSourceBase(
                "KazevelStreet",
                2, 19, 256, ".jpg",
                new String[]{
                        "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/"
                }
        ) {
            @Override
            public String getTileURLString(long pMapTileIndex) {
                return getBaseUrl()
                        + MapTileIndex.getZoom(pMapTileIndex) + "/"
                        + MapTileIndex.getY(pMapTileIndex) + "/"
                        + MapTileIndex.getX(pMapTileIndex);
            }
        };
    }

    static OnlineTileSourceBase osmSource() {
        return new XYTileSource(
                "KazevelOSM",
                2, 19, 256, ".png",
                new String[]{
                        "https://tile.openstreetmap.org/"
                },
                "© OpenStreetMap contributors"
        );
    }

    static OnlineTileSourceBase nightSource() {
        return streetSource();
    }

    static OnlineTileSourceBase daySource() {
        return streetSource();
    }

    static OnlineTileSourceBase satelliteSource() {
        return new OnlineTileSourceBase(
                "KazevelSat",
                2, 18, 256, ".jpg",
                new String[]{
                        "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/"
                }
        ) {
            @Override
            public String getTileURLString(long pMapTileIndex) {
                return getBaseUrl()
                        + MapTileIndex.getZoom(pMapTileIndex) + "/"
                        + MapTileIndex.getY(pMapTileIndex) + "/"
                        + MapTileIndex.getX(pMapTileIndex);
            }
        };
    }

    static OnlineTileSourceBase sourceForStyle(String styleId, boolean isNight) {
        if (STYLE_OSM.equals(styleId)) return osmSource();
        if (STYLE_SATELLITE.equals(styleId)) return satelliteSource();
        return streetSource();
    }

    /** Aplica filtro oscuro en MiniMap cuando el mapa base es claro y el usuario/modo pide Noche. */
    static boolean needsDarkFilter(String styleId, boolean isNight) {
        if (STYLE_NIGHT.equals(styleId)) return true;
        if (STYLE_DAY.equals(styleId) || STYLE_OSM.equals(styleId) || STYLE_SATELLITE.equals(styleId)) return false;
        // STYLE_AUTO y STYLE_VECTOR siguen el modo día/noche actual.
        return isNight;
    }

    static String nextStyle(String current) {
        for (int i = 0; i < CYCLE.length; i++) {
            if (CYCLE[i].equals(current)) return CYCLE[(i + 1) % CYCLE.length];
        }
        return STYLE_NIGHT;
    }

    static String label(String styleId) {
        if (STYLE_NIGHT.equals(styleId)) return "Noche";
        if (STYLE_DAY.equals(styleId)) return "Día";
        if (STYLE_OSM.equals(styleId)) return "OSM";
        if (STYLE_SATELLITE.equals(styleId)) return "Satélite";
        if (STYLE_VECTOR.equals(styleId)) return "Vector Offline";
        return "Auto";
    }

    static String shortIcon(String styleId) {
        if (STYLE_NIGHT.equals(styleId)) return "🌙";
        if (STYLE_DAY.equals(styleId)) return "☀";
        if (STYLE_OSM.equals(styleId)) return "🧭";
        if (STYLE_SATELLITE.equals(styleId)) return "🛰";
        if (STYLE_VECTOR.equals(styleId)) return "🗺";
        return "🌓";
    }

    /** Caché persistente de teselas para zonas descargadas por radio o ciudad. */
    static File tileCacheDir(Context ctx) {
        File base = ctx.getExternalFilesDir(null);
        if (base == null) base = ctx.getFilesDir();
        File dir = new File(base, "osmdroid_tiles");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }

    /** Carpeta persistente para múltiples mapas vectoriales (.map) por país. */
    static File vectorMapsDir(Context ctx) {
        File base = ctx.getExternalFilesDir(null);
        if (base == null) base = ctx.getFilesDir();
        File dir = new File(base, "maps");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }
}
