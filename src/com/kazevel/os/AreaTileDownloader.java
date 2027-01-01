package com.kazevel.os;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;
import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.modules.SqlTileWriter;
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase;
import org.osmdroid.util.MapTileIndex;

import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Descargador de zonas offline por ciudad o por radio circular elegido en el mapa.
 * Guarda las teselas directamente en SqlTileWriter de osmdroid (caché persistente de 400 MB)
 * para que funcionen sin internet inmediatamente al activar el modo offline o perder señal.
 */
final class AreaTileDownloader {

    private static final String TAG = "AreaTileDownloader";
    private static final String PREF = "offline_zones";
    private static final int MIN_ZOOM = 11;
    private static final int MAX_TILES_SAFE = 6000;

    static final class CityPreset {
        final String id, name;
        final double lat, lon;
        final float radiusKm;

        CityPreset(String id, String name, double lat, double lon, float radiusKm) {
            this.id = id;
            this.name = name;
            this.lat = lat;
            this.lon = lon;
            this.radiusKm = radiusKm;
        }
    }

    static final class SavedZone {
        final String id, name, styleId;
        final double lat, lon;
        final float radiusKm;
        final int tiles;
        final long ts;

        SavedZone(String id, String name, double lat, double lon, float radiusKm, int tiles, String styleId, long ts) {
            this.id = id;
            this.name = name;
            this.lat = lat;
            this.lon = lon;
            this.radiusKm = radiusKm;
            this.tiles = tiles;
            this.styleId = styleId;
            this.ts = ts;
        }
    }

    static final CityPreset[] CITY_PRESETS = {
            new CityPreset("quito", "Quito Metropolitano", -0.1807, -78.4678, 18f),
            new CityPreset("guayaquil", "Guayaquil", -2.1710, -79.9224, 18f),
            new CityPreset("cuenca", "Cuenca", -2.9001, -79.0059, 12f),
            new CityPreset("latacunga_ambato", "Latacunga / Ambato", -1.0800, -78.6180, 22f),
            new CityPreset("manta", "Manta / Portoviejo", -0.9677, -80.7089, 12f),
            new CityPreset("santo_domingo", "Santo Domingo", -0.2530, -79.1754, 12f),
            new CityPreset("ibarra", "Ibarra / Otavalo", 0.3517, -78.1223, 12f),
            new CityPreset("loja", "Loja", -3.9931, -79.2042, 12f),
            new CityPreset("machala", "Machala", -3.2581, -79.9554, 12f),
            new CityPreset("riobamba", "Riobamba", -1.6636, -78.6546, 12f)
    };

    interface Listener {
        void onZoneProgress(String zoneName, int done, int total, String msg, boolean finished);
    }

    private static AreaTileDownloader instance;

    static synchronized AreaTileDownloader get(Context ctx) {
        if (instance == null) instance = new AreaTileDownloader(ctx.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private volatile Listener listener;
    private volatile String activeZoneName = "";
    private volatile int lastDone, lastTotal;
    private volatile String lastMsg = "";

    private AreaTileDownloader(Context ctx) {
        this.ctx = ctx;
    }

    boolean isRunning() {
        return running.get();
    }

    String activeZoneName() {
        return activeZoneName;
    }

    void setListener(Listener l) {
        listener = l;
        if (l != null && running.get()) {
            l.onZoneProgress(activeZoneName, lastDone, lastTotal, lastMsg, false);
        }
    }

    void cancel() {
        cancelled.set(true);
    }

    static int maxZoomForRadius(float radiusKm) {
        return radiusKm <= 10f ? 16 : (radiusKm <= 20f ? 15 : 14);
    }

    static int estimateTileCount(double lat, double lon, float radiusKm) {
        int maxZ = maxZoomForRadius(radiusKm);
        int count = 0;
        for (int z = MIN_ZOOM; z <= maxZ; z++) {
            int[] bounds = tileBounds(lat, lon, radiusKm, z);
            count += (bounds[2] - bounds[0] + 1) * (bounds[3] - bounds[1] + 1);
        }
        return count;
    }

    static int estimateSizeMb(int tiles) {
        return Math.max(1, Math.round(tiles * 16f / 1024f));
    }

    void startZone(final String name, final double lat, final double lon, final float radiusKm, final String styleId) {
        if (!running.compareAndSet(false, true)) {
            post(activeZoneName, lastDone, lastTotal, "Ya hay una descarga de zona en curso", false);
            return;
        }
        cancelled.set(false);
        activeZoneName = (name == null || name.trim().isEmpty()) ? "Zona offline" : name.trim();
        lastDone = 0;
        lastTotal = 0;
        lastMsg = "Preparando teselas…";
        post(activeZoneName, 0, 0, lastMsg, false);

        new Thread(() -> downloadInternal(activeZoneName, lat, lon, radiusKm, styleId), "AreaTileDownload").start();
    }

    private void downloadInternal(String zoneName, double lat, double lon, float radiusKm, String styleId) {
        ExecutorService pool = null;
        SqlTileWriter writer = null;
        try {
            File cacheDir = MapStyles.tileCacheDir(ctx);
            Configuration.getInstance().setUserAgentValue("com.kazevel.os/11.5 (GreSoft Automotive)");
            Configuration.getInstance().setOsmdroidBasePath(cacheDir.getParentFile());
            Configuration.getInstance().setOsmdroidTileCache(cacheDir);
            Configuration.getInstance().setTileFileSystemCacheMaxBytes(400L * 1024 * 1024);
            Configuration.getInstance().setTileFileSystemCacheTrimBytes(350L * 1024 * 1024);

            OnlineTileSourceBase source = MapStyles.sourceForStyle(
                    MapStyles.STYLE_VECTOR.equals(styleId) ? MapStyles.STYLE_NIGHT : styleId,
                    true);

            int maxZ = maxZoomForRadius(radiusKm);
            List<long[]> indices = new ArrayList<>();
            for (int z = MIN_ZOOM; z <= maxZ; z++) {
                int[] b = tileBounds(lat, lon, radiusKm, z);
                for (int x = b[0]; x <= b[2]; x++) {
                    for (int y = b[1]; y <= b[3]; y++) {
                        if (indices.size() >= MAX_TILES_SAFE) break;
                        indices.add(new long[]{MapTileIndex.getTileIndex(z, x, y)});
                    }
                    if (indices.size() >= MAX_TILES_SAFE) break;
                }
            }

            final int total = indices.size();
            lastTotal = total;
            post(zoneName, 0, total, "Descargando " + total + " teselas…", false);

            writer = new SqlTileWriter();
            final SqlTileWriter safeWriter = writer;
            final AtomicInteger done = new AtomicInteger(0);
            final AtomicInteger saved = new AtomicInteger(0);
            final AtomicInteger failed = new AtomicInteger(0);
            final long expiresAt = System.currentTimeMillis() + 365L * 86_400_000L;
            final long[] lastPostMs = {0L};

            pool = Executors.newFixedThreadPool(3);
            for (final long[] item : indices) {
                final long idx = item[0];
                pool.submit(() -> {
                    if (cancelled.get()) return;
                    try {
                        if (!safeWriter.exists(source, idx)) {
                            String urlStr = source.getTileURLString(idx);
                            HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
                            c.setConnectTimeout(10_000);
                            c.setReadTimeout(12_000);
                            c.setRequestProperty("User-Agent", "com.kazevel.os/11.5 (GreSoft Automotive)");
                            int code = c.getResponseCode();
                            if (code == 200) {
                                try (InputStream in = c.getInputStream()) {
                                    safeWriter.saveFile(source, idx, in, expiresAt);
                                    saved.incrementAndGet();
                                }
                            } else {
                                failed.incrementAndGet();
                            }
                            c.disconnect();
                        } else {
                            saved.incrementAndGet();
                        }
                    } catch (Exception e) {
                        failed.incrementAndGet();
                    } finally {
                        int d = done.incrementAndGet();
                        long now = System.currentTimeMillis();
                        synchronized (lastPostMs) {
                            if (d == total || now - lastPostMs[0] > 350L) {
                                lastPostMs[0] = now;
                                lastDone = d;
                                int pct = total > 0 ? (d * 100 / total) : 0;
                                lastMsg = String.format(Locale.US, "%d%% (%d/%d)", pct, d, total);
                                post(zoneName, d, total, lastMsg, false);
                            }
                        }
                    }
                });
            }

            pool.shutdown();
            pool.awaitTermination(20, TimeUnit.MINUTES);

            if (cancelled.get()) {
                lastMsg = "Descarga cancelada (" + saved.get() + " teselas guardadas)";
            } else {
                saveZoneMeta(ctx, new SavedZone(
                        UUID.randomUUID().toString(),
                        zoneName, lat, lon, radiusKm, saved.get(), styleId, System.currentTimeMillis()
                ));
                lastMsg = failed.get() > 0
                        ? String.format(Locale.US, "Lista (%d guardadas, %d sin conexión)", saved.get(), failed.get())
                        : String.format(Locale.US, "Zona lista offline ✓ (%d teselas)", saved.get());
            }
            running.set(false);
            post(zoneName, done.get(), total, lastMsg, true);
        } catch (Throwable t) {
            Log.w(TAG, "Error descargando zona", t);
            lastMsg = "Error: " + t.getMessage();
            running.set(false);
            post(zoneName, lastDone, lastTotal, lastMsg, true);
        } finally {
            if (pool != null && !pool.isTerminated()) pool.shutdownNow();
            if (writer != null) {
                try { writer.onDetach(); } catch (Throwable ignored) { }
            }
        }
    }

    private void post(String name, int done, int total, String msg, boolean finished) {
        final Listener l = listener;
        if (l != null) main.post(() -> l.onZoneProgress(name, done, total, msg, finished));
    }

    /** Calcula {minX, minY, maxX, maxY} de teselas WebMercator para un círculo de radioKm. */
    static int[] tileBounds(double lat, double lon, float radiusKm, int zoom) {
        double latDelta = radiusKm / 111.0;
        double cosLat = Math.max(0.2, Math.cos(Math.toRadians(lat)));
        double lonDelta = radiusKm / (111.32 * cosLat);

        int maxIdx = (1 << zoom) - 1;
        int minX = Math.max(0, Math.min(maxIdx, lonToX(lon - lonDelta, zoom)));
        int maxX = Math.max(0, Math.min(maxIdx, lonToX(lon + lonDelta, zoom)));
        int minY = Math.max(0, Math.min(maxIdx, latToY(lat + latDelta, zoom)));
        int maxY = Math.max(0, Math.min(maxIdx, latToY(lat - latDelta, zoom)));
        if (minX > maxX) { int t = minX; minX = maxX; maxX = t; }
        if (minY > maxY) { int t = minY; minY = maxY; maxY = t; }
        return new int[]{minX, minY, maxX, maxY};
    }

    private static int lonToX(double lon, int zoom) {
        return (int) Math.floor((lon + 180.0) / 360.0 * (1 << zoom));
    }

    private static int latToY(double lat, int zoom) {
        double clamped = Math.max(-85.0511, Math.min(85.0511, lat));
        double rad = Math.toRadians(clamped);
        return (int) Math.floor((1.0 - Math.log(Math.tan(rad) + 1.0 / Math.cos(rad)) / Math.PI) / 2.0 * (1 << zoom));
    }

    // ---------- Persistencia de zonas descargadas ----------

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static List<SavedZone> listZones(Context c) {
        List<SavedZone> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp(c).getString("zones", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                out.add(new SavedZone(
                        o.optString("id"),
                        o.optString("name"),
                        o.optDouble("lat"),
                        o.optDouble("lon"),
                        (float) o.optDouble("radiusKm", 10.0),
                        o.optInt("tiles", 0),
                        o.optString("styleId", MapStyles.STYLE_NIGHT),
                        o.optLong("ts", 0L)
                ));
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static void saveZoneMeta(Context c, SavedZone z) {
        try {
            List<SavedZone> all = listZones(c);
            JSONArray arr = new JSONArray();
            arr.put(toJson(z));
            for (SavedZone old : all) {
                if (old.name.equalsIgnoreCase(z.name)) continue;
                arr.put(toJson(old));
                if (arr.length() >= 30) break;
            }
            sp(c).edit().putString("zones", arr.toString()).apply();
        } catch (Exception ignored) { }
    }

    static void deleteZone(Context c, String id) {
        try {
            List<SavedZone> all = listZones(c);
            JSONArray arr = new JSONArray();
            for (SavedZone z : all) {
                if (!z.id.equals(id)) arr.put(toJson(z));
            }
            sp(c).edit().putString("zones", arr.toString()).apply();
        } catch (Exception ignored) { }
    }

    private static JSONObject toJson(SavedZone z) throws Exception {
        return new JSONObject()
                .put("id", z.id)
                .put("name", z.name)
                .put("lat", z.lat)
                .put("lon", z.lon)
                .put("radiusKm", z.radiusKm)
                .put("tiles", z.tiles)
                .put("styleId", z.styleId)
                .put("ts", z.ts);
    }
}
