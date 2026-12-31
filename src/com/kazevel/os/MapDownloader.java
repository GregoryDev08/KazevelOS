package com.kazevel.os;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Descargador multi-país de mapas vectoriales offline (Mapsforge / OpenStreetMap).
 * Mantiene compatibilidad total con los métodos clásicos (start(), installed(), cancel())
 * y permite instalar, reanudar y borrar múltiples países en {@code maps/<id>.map}.
 */
final class MapDownloader {

    static final String URL_ECUADOR = "https://download.mapsforge.org/maps/v5/south-america/ecuador.map";

    static final class Region {
        final String id;
        final String name;
        final String group;
        final String sizeLabel;
        final String url;

        Region(String id, String name, String group, String sizeLabel, String url) {
            this.id = id;
            this.name = name;
            this.group = group;
            this.sizeLabel = sizeLabel;
            this.url = url;
        }
    }

    static final Region[] REGIONS = {
            new Region("ecuador", "Ecuador", "Sudamérica", "~130 MB",
                    "https://download.mapsforge.org/maps/v5/south-america/ecuador.map"),
            new Region("colombia", "Colombia", "Sudamérica", "~220 MB",
                    "https://download.mapsforge.org/maps/v5/south-america/colombia.map"),
            new Region("peru", "Perú", "Sudamérica", "~185 MB",
                    "https://download.mapsforge.org/maps/v5/south-america/peru.map"),
            new Region("chile", "Chile", "Sudamérica", "~165 MB",
                    "https://download.mapsforge.org/maps/v5/south-america/chile.map"),
            new Region("bolivia", "Bolivia", "Sudamérica", "~75 MB",
                    "https://download.mapsforge.org/maps/v5/south-america/bolivia.map"),
            new Region("argentina", "Argentina", "Sudamérica", "~310 MB",
                    "https://download.mapsforge.org/maps/v5/south-america/argentina.map"),
            new Region("panama", "Panamá", "Centroamérica", "~35 MB",
                    "https://download.mapsforge.org/maps/v5/central-america/panama.map"),
            new Region("costa_rica", "Costa Rica", "Centroamérica", "~45 MB",
                    "https://download.mapsforge.org/maps/v5/central-america/costa-rica.map"),
            new Region("mexico", "México", "Norteamérica", "~490 MB",
                    "https://download.mapsforge.org/maps/v5/north-america/mexico.map"),
            new Region("spain", "España", "Europa", "~680 MB",
                    "https://download.mapsforge.org/maps/v5/europe/spain.map")
    };

    interface Listener {
        /** done/total en bytes (total puede ser -1); msg no vacio = estado o error. */
        void onProgress(long done, long total, String msg, boolean finished);
    }

    private static MapDownloader instance;

    static synchronized MapDownloader get(Context c) {
        if (instance == null) instance = new MapDownloader(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean running, cancel;
    private volatile Listener listener;
    private volatile String activeId = "ecuador";
    private long done, total = -1;
    private String msg = "";

    private MapDownloader(Context c) {
        ctx = c;
    }

    File target() {
        return regionFile("ecuador");
    }

    File legacyEcuadorFile() {
        File dir = ctx.getExternalFilesDir(null);
        if (dir == null) dir = ctx.getFilesDir();
        return new File(dir, "ecuador.map");
    }

    File regionFile(String id) {
        return new File(MapStyles.vectorMapsDir(ctx), id + ".map");
    }

    boolean isRegionInstalled(String id) {
        File f = regionFile(id);
        if (f.isFile() && f.length() > 10_000_000L) return true;
        if ("ecuador".equals(id)) {
            File leg = legacyEcuadorFile();
            return leg.isFile() && leg.length() > 10_000_000L;
        }
        return false;
    }

    long regionSizeBytes(String id) {
        File f = regionFile(id);
        if (f.isFile() && f.length() > 0L) return f.length();
        if ("ecuador".equals(id)) {
            File leg = legacyEcuadorFile();
            if (leg.isFile()) return leg.length();
        }
        return 0L;
    }

    boolean deleteRegion(String id) {
        boolean ok = false;
        File f = regionFile(id);
        if (f.exists()) ok = f.delete();
        File part = new File(f.getPath() + ".part");
        if (part.exists()) part.delete();
        if ("ecuador".equals(id)) {
            File leg = legacyEcuadorFile();
            if (leg.exists()) ok = leg.delete() || ok;
        }
        return ok;
    }

    int installedCount() {
        int n = 0;
        for (Region r : REGIONS) {
            if (isRegionInstalled(r.id)) n++;
        }
        return n;
    }

    boolean installed() {
        return installedCount() > 0;
    }

    boolean running() {
        return running;
    }

    String activeRegionId() {
        return activeId;
    }

    void setListener(Listener l) {
        listener = l;
        if (l != null) l.onProgress(done, total, msg, false);
    }

    void cancel() {
        cancel = true;
    }

    void start() {
        startRegion(REGIONS[0]);
    }

    void startRegion(final Region region) {
        if (running || region == null) return;
        running = true;
        cancel = false;
        activeId = region.id;
        done = 0;
        total = -1;
        msg = "Iniciando " + region.name + "…";
        post(false);
        new Thread(() -> runRegion(region), "MapDownload-" + region.id).start();
    }

    private void post(boolean finished) {
        final Listener l = listener;
        final long d = done, t = total;
        final String m = msg;
        if (l != null) main.post(() -> l.onProgress(d, t, m, finished));
    }

    private static long parseLen(String h) {
        try {
            return h == null ? -1 : Long.parseLong(h.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void runRegion(Region region) {
        File dest = regionFile(region.id);
        File part = new File(dest.getPath() + ".part");
        try {
            long have = part.isFile() ? part.length() : 0;
            HttpURLConnection c = (HttpURLConnection) new URL(region.url).openConnection();
            c.setConnectTimeout(20_000);
            c.setReadTimeout(30_000);
            c.setRequestProperty("User-Agent", ctx.getPackageName());
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            int code = c.getResponseCode();
            boolean resumed = code == 206;
            if (code != 200 && !resumed) throw new IOException("el servidor respondió " + code);
            long len = c.getContentLength() > 0 ? c.getContentLength() : parseLen(c.getHeaderField("Content-Length"));
            total = len > 0 ? len + (resumed ? have : 0) : -1;
            done = resumed ? have : 0;
            msg = region.name + ": descargando…";
            byte[] buf = new byte[64 * 1024];
            long lastPost = 0;
            try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(part, resumed)) {
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (cancel) throw new IOException("cancelada");
                    out.write(buf, 0, n);
                    done += n;
                    long now = System.currentTimeMillis();
                    if (now - lastPost > 500) {
                        lastPost = now;
                        post(false);
                    }
                }
            }
            if (total > 0 && done < total) throw new IOException("descarga incompleta");
            //noinspection ResultOfMethodCallIgnored
            dest.delete();
            if (!part.renameTo(dest)) throw new IOException("no se pudo guardar el mapa");
            msg = region.name + " listo offline ✓";
            running = false;
            post(true);
        } catch (IOException e) {
            Log.w("MapDownloader", "descarga " + region.id, e);
            msg = "Se cortó (" + e.getMessage() + "). Toca de nuevo para reanudar";
            running = false;
            post(true);
        }
    }
}
