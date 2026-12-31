package com.kazevel.os;

import android.content.Context;

import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase;
import org.osmdroid.tileprovider.tilesource.XYTileSource;
import org.osmdroid.util.MapTileIndex;

import java.io.File;

/**
 * Estilos de mapa de Kazevel Navegador (noche nativa Carto Dark, día Voyager, satélite Esri y vector offline Mapsforge)
 * más las carpetas persistentes donde se guardan las zonas y países descargados sin internet.
 */
final class MapStyles {

    static final String STYLE_AUTO = "auto";
    static final String STYLE_NIGHT = "kazevel_night";
    static final String STYLE_DAY = "kazevel_day";
    static final String STYLE_SATELLITE = "kazevel_sat";
    static final String STYLE_VECTOR = "kazevel_vector";

    static final String[] CYCLE = {STYLE_AUTO, STYLE_NIGHT, STYLE_DAY, STYLE_SATELLITE, STYLE_VECTOR};

    private MapStyles() { }

    static OnlineTileSourceBase nightSource() {
        return new XYTileSource(
                "KazevelDark",
                2, 19, 256, ".png",
                new String[]{
                        "https://a.basemaps.cartocdn.com/dark_all/",
                        "https://b.basemaps.cartocdn.com/dark_all/",
                        "https://c.basemaps.cartocdn.com/dark_all/",
                        "https://d.basemaps.cartocdn.com/dark_all/"
                },
                "© OpenStreetMap © CARTO"
        );
    }

    static OnlineTileSourceBase daySource() {
        return new XYTileSource(
                "KazevelVoyager",
                2, 19, 256, ".png",
                new String[]{
                        "https://a.basemaps.cartocdn.com/rastertiles/voyager/",
                        "https://b.basemaps.cartocdn.com/rastertiles/voyager/",
                        "https://c.basemaps.cartocdn.com/rastertiles/voyager/",
                        "https://d.basemaps.cartocdn.com/rastertiles/voyager/"
                },
                "© OpenStreetMap © CARTO"
        );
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
        if (STYLE_DAY.equals(styleId)) return daySource();
        if (STYLE_SATELLITE.equals(styleId)) return satelliteSource();
        if (STYLE_NIGHT.equals(styleId)) return nightSource();
        return isNight ? nightSource() : daySource();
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
        if (STYLE_SATELLITE.equals(styleId)) return "Satélite";
        if (STYLE_VECTOR.equals(styleId)) return "Vector Offline";
        return "Auto";
    }

    static String shortIcon(String styleId) {
        if (STYLE_NIGHT.equals(styleId)) return "🌙";
        if (STYLE_DAY.equals(styleId)) return "☀";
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
