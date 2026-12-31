package com.kazevel.os;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Garaje Ecuador: catalogo cloud ligero (~30-42 KB por auto WebP sin fondo) con:
 *  - 1 auto neutro incluido en el APK (assets/kazevel_default.webp, 0 autos personales por defecto).
 *  - Modelos ecuatorianos descargables bajo demanda (Free y Pro) desde kazevel.vercel.app/garage/.
 *  - Variantes automaticas por fecha (Navidad, Año Viejo, Halloween, Carnaval, San Valentin) SOLO Pro.
 *  - Tinte de color opcional y efecto dinamico de faros encendidos de noche.
 */
final class GarageManager {

    private static final String TAG = "GarageManager";
    static final String CATALOG_URL = "https://kazevel.vercel.app/garage/catalog.json";
    static final String CATALOG_FALLBACK_URL =
            "https://raw.githubusercontent.com/GregoryDev08/KazevelOS/main/garage/catalog.json";
    static final String BASE_WEB_URL = "https://kazevel.vercel.app/garage/";
    static final String DEFAULT_CAR_ID = "kazevel_default";

    static final class CarModel {
        final String id;
        final String name;
        final String brand;
        final String category; // Sedan, Hatch, SUV, 4x4, Tuning
        final boolean pro;
        final boolean ready;
        final boolean hasSeasonalPack;
        final String file; // cars/<id>.webp

        CarModel(String id, String name, String brand, String category,
                 boolean pro, boolean ready, boolean hasSeasonalPack, String file) {
            this.id = id;
            this.name = name;
            this.brand = brand;
            this.category = category;
            this.pro = pro;
            this.ready = ready;
            this.hasSeasonalPack = hasSeasonalPack;
            this.file = file;
        }
    }

    interface Callback {
        void onDone(boolean ok, String msg);
    }

    private static final List<CarModel> OFFLINE_CATALOG = new ArrayList<>();
    static {
        OFFLINE_CATALOG.add(new CarModel("kazevel_default", "Kazevel Concept", "Kazevel", "Sedán", false, true, false, "asset:kazevel_default.webp"));
        OFFLINE_CATALOG.add(new CarModel("chevrolet_sail", "Chevrolet Sail", "Chevrolet", "Sedán", false, true, false, "cars/chevrolet_sail.webp"));
        OFFLINE_CATALOG.add(new CarModel("kia_picanto", "Kia Picanto", "Kia", "Hatch", false, true, false, "cars/kia_picanto.webp"));
        OFFLINE_CATALOG.add(new CarModel("chevrolet_corsa", "Chevrolet Corsa", "Chevrolet", "Sedán", true, true, true, "cars/chevrolet_corsa.webp"));
        OFFLINE_CATALOG.add(new CarModel("toyota_hilux", "Toyota Hilux 4×4", "Toyota", "4×4", true, true, false, "cars/toyota_hilux.webp"));
        OFFLINE_CATALOG.add(new CarModel("chevrolet_aveo", "Chevrolet Aveo Family", "Chevrolet", "Sedán", false, false, false, "cars/chevrolet_aveo.webp"));
        OFFLINE_CATALOG.add(new CarModel("chevrolet_spark_gt", "Chevrolet Spark GT", "Chevrolet", "Hatch", false, false, false, "cars/chevrolet_spark_gt.webp"));
        OFFLINE_CATALOG.add(new CarModel("hyundai_grand_i10", "Hyundai Grand i10", "Hyundai", "Hatch", false, false, false, "cars/hyundai_grand_i10.webp"));
        OFFLINE_CATALOG.add(new CarModel("kia_rio", "Kia Rio / Soluto", "Kia", "Sedán", true, false, false, "cars/kia_rio.webp"));
        OFFLINE_CATALOG.add(new CarModel("suzuki_swift", "Suzuki Swift Sport", "Suzuki", "Hatch", true, false, false, "cars/suzuki_swift.webp"));
        OFFLINE_CATALOG.add(new CarModel("kia_sportage", "Kia Sportage", "Kia", "SUV", true, false, false, "cars/kia_sportage.webp"));
        OFFLINE_CATALOG.add(new CarModel("hyundai_tucson", "Hyundai Tucson", "Hyundai", "SUV", true, false, false, "cars/hyundai_tucson.webp"));
        OFFLINE_CATALOG.add(new CarModel("suzuki_grand_vitara", "Grand Vitara SZ", "Suzuki", "SUV", true, false, false, "cars/suzuki_grand_vitara.webp"));
        OFFLINE_CATALOG.add(new CarModel("chevrolet_dmax", "Chevrolet D-Max 4×4", "Chevrolet", "4×4", true, false, false, "cars/chevrolet_dmax.webp"));
        OFFLINE_CATALOG.add(new CarModel("honda_civic", "Honda Civic Tuning", "Honda", "Tuning", true, false, false, "cars/honda_civic.webp"));
    }

    private static List<CarModel> cachedCatalog;

    private GarageManager() { }

    static File garageDir(Context c) {
        File d = new File(c.getFilesDir(), "garage");
        if (!d.isDirectory()) //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
        return d;
    }

    static File carFile(Context c, String id) {
        return new File(garageDir(c), id + ".webp");
    }

    static File seasonalFile(Context c, String id, String variant, boolean on) {
        File d = new File(new File(garageDir(c), "seasonal"), id);
        return new File(d, variant + (on ? "_on.webp" : "_off.webp"));
    }

    static boolean isDownloaded(Context c, CarModel m) {
        if (m == null) return false;
        if (DEFAULT_CAR_ID.equals(m.id)) return true;
        return carFile(c, m.id).isFile();
    }

    static boolean hasSeasonalPack(Context c, String id) {
        return seasonalFile(c, id, "navidad", false).isFile();
    }

    static List<CarModel> catalog(Context c) {
        if (cachedCatalog != null && !cachedCatalog.isEmpty()) return cachedCatalog;
        File f = new File(garageDir(c), "catalog.json");
        if (f.isFile()) {
            try {
                byte[] buf = readAllBytes(new java.io.FileInputStream(f));
                List<CarModel> parsed = parseCatalog(new String(buf, StandardCharsets.UTF_8));
                if (!parsed.isEmpty()) {
                    cachedCatalog = parsed;
                    return parsed;
                }
            } catch (Exception ignored) { }
        }
        return Collections.unmodifiableList(OFFLINE_CATALOG);
    }

    static CarModel findModel(Context c, String id) {
        for (CarModel m : catalog(c)) {
            if (m.id.equals(id)) return m;
        }
        return OFFLINE_CATALOG.get(0);
    }

    static void refreshCatalogAsync(final Context ctx, final Callback cb) {
        final Context app = ctx.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String json = httpGet(CATALOG_URL);
            if (json == null || json.trim().isEmpty()) {
                json = httpGet(CATALOG_FALLBACK_URL);
            }
            if (json != null && !json.trim().isEmpty()) {
                List<CarModel> parsed = parseCatalog(json);
                if (!parsed.isEmpty()) {
                    cachedCatalog = parsed;
                    try (FileOutputStream fos = new FileOutputStream(new File(garageDir(app), "catalog.json"))) {
                        fos.write(json.getBytes(StandardCharsets.UTF_8));
                    } catch (Exception ignored) { }
                    if (cb != null) main.post(() -> cb.onDone(true, "Catálogo actualizado"));
                    return;
                }
            }
            if (cb != null) main.post(() -> cb.onDone(false, "Mostrando catálogo local"));
        }, "GarageCatalog").start();
    }

    static void downloadCarAsync(final Context ctx, final CarModel model, final Callback cb) {
        final Context app = ctx.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            boolean ok = downloadFile(BASE_WEB_URL + model.file, carFile(app, model.id));
            if (!ok) {
                ok = downloadFile("https://raw.githubusercontent.com/GregoryDev08/KazevelOS/main/garage/" + model.file,
                        carFile(app, model.id));
            }
            final boolean done = ok;
            if (cb != null) main.post(() -> cb.onDone(done, done ? (model.name + " listo") : "Error descargando modelo"));
        }, "GarageDownload").start();
    }

    static void downloadSeasonalPackAsync(final Context ctx, final String carId, final Callback cb) {
        final Context app = ctx.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final String folder = "chevrolet_corsa".equals(carId) ? "corsa" : carId;
        final String[] variants = {"navidad", "anio_viejo", "anio_nuevo", "carnaval", "amor", "halloween", "corsa"};
        new Thread(() -> {
            int okCount = 0;
            for (String v : variants) {
                for (boolean on : new boolean[]{false, true}) {
                    String rel = "seasonal/" + folder + "/" + v + (on ? "_on.webp" : "_off.webp");
                    File dst = seasonalFile(app, carId, v, on);
                    if (dst.getParentFile() != null) //noinspection ResultOfMethodCallIgnored
                        dst.getParentFile().mkdirs();
                    if (downloadFile(BASE_WEB_URL + rel, dst)
                            || downloadFile("https://raw.githubusercontent.com/GregoryDev08/KazevelOS/main/garage/" + rel, dst)) {
                        okCount++;
                    }
                }
            }
            final int count = okCount;
            final boolean done = count >= 2;
            if (cb != null) main.post(() -> cb.onDone(done,
                    done ? ("Pack de temporadas instalado (" + count + " archivos)") : "No se pudo descargar el pack"));
        }, "GarageSeasonal").start();
    }

    /**
     * Carga el bitmap del vehiculo activo respetando:
     * 1. Foto propia del usuario
     * 2. Variante por fecha (SOLO Pro + pack descargado + toggle activo)
     * 3. Modelo descargado de Garaje Ecuador
     * 4. Auto neutro base (assets/kazevel_default.webp)
     * Aplica tinte de color opcional y efecto dinamico de faros cuando headlightsOn == true.
     */
    static Bitmap loadActiveCarBitmap(Context ctx, boolean headlightsOn) {
        LauncherPrefs prefs = new LauncherPrefs(ctx);
        if (prefs.useCustomCarPhoto()) {
            File f = LauncherPrefs.customCarPhotoFile(ctx);
            if (f.isFile()) {
                Bitmap c = decodeSafe(f.getAbsolutePath());
                if (c != null) return c;
            }
        }
        String carId = prefs.garageCarId();
        boolean isPro = TierManager.isPro(ctx);

        // Variantes de temporada (solo Pro)
        if (isPro && prefs.seasonalVariantsEnabled()) {
            String variant = prefs.effectiveCarVariant();
            File sf = seasonalFile(ctx, carId, variant, headlightsOn);
            if (!sf.isFile()) sf = seasonalFile(ctx, carId, variant, false);
            if (sf.isFile()) {
                Bitmap sb = decodeSafe(sf.getAbsolutePath());
                if (sb != null) return sb;
            }
        }

        Bitmap base = null;
        if (!DEFAULT_CAR_ID.equals(carId)) {
            File df = carFile(ctx, carId);
            if (df.isFile()) base = decodeSafe(df.getAbsolutePath());
        }
        if (base == null) {
            base = loadDefaultAsset(ctx);
        }
        if (base == null) return null;

        int tint = isPro ? prefs.carTintColor() : 0;
        if (tint != 0) base = applyTint(base, tint);
        if (headlightsOn) base = applyNightHeadlights(base);
        return base;
    }

    static Bitmap loadDefaultAsset(Context ctx) {
        try (InputStream is = ctx.getAssets().open("kazevel_default.webp")) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeStream(is, null, o);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Bitmap loadCarPreview(Context ctx, CarModel m) {
        if (m == null || DEFAULT_CAR_ID.equals(m.id)) return loadDefaultAsset(ctx);
        File f = carFile(ctx, m.id);
        if (f.isFile()) return decodeSafe(f.getAbsolutePath());
        return null;
    }

    private static Bitmap applyTint(Bitmap src, int tintColor) {
        try {
            Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            c.drawBitmap(src, 0, 0, p);
            int soft = Color.argb(62, Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor));
            ColorFilter cf = new PorterDuffColorFilter(soft, PorterDuff.Mode.SRC_ATOP);
            p.setColorFilter(cf);
            c.drawBitmap(src, 0, 0, p);
            return out;
        } catch (Throwable t) {
            return src;
        }
    }

    /** Dibuja un sutil haz de faros LED nocturno sobre cualquier render 3/4 mirando a la izquierda. */
    private static Bitmap applyNightHeadlights(Bitmap src) {
        try {
            Bitmap out = src.copy(Bitmap.Config.ARGB_8888, true);
            Canvas c = new Canvas(out);
            int w = out.getWidth(), h = out.getHeight();
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            float[][] lamps = {{w * 0.14f, h * 0.54f, w * 0.14f}, {w * 0.34f, h * 0.56f, w * 0.16f}};
            for (float[] l : lamps) {
                p.setShader(new RadialGradient(l[0], l[1], l[2],
                        0xBBFFF9DB, 0x00FFF9DB, Shader.TileMode.CLAMP));
                c.drawCircle(l[0], l[1], l[2], p);
            }
            p.setShader(null);
            return out;
        } catch (Throwable t) {
            return src;
        }
    }

    private static Bitmap decodeSafe(String path) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(path, o);
        } catch (Throwable t) {
            return null;
        }
    }

    private static List<CarModel> parseCatalog(String json) {
        List<CarModel> list = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(json);
            JSONArray arr = root.optJSONArray("cars");
            if (arr == null) return list;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                list.add(new CarModel(
                        o.optString("id"),
                        o.optString("name"),
                        o.optString("brand"),
                        o.optString("category", "Sedán"),
                        "pro".equalsIgnoreCase(o.optString("tier", "free")),
                        o.optBoolean("ready", false),
                        o.optBoolean("hasSeasonalPack", false),
                        o.optString("file", "")
                ));
            }
        } catch (Exception e) {
            Log.w(TAG, "Error parseando catalog.json", e);
        }
        return list;
    }

    private static String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            if (conn.getResponseCode() != 200) return null;
            return new String(readAllBytes(conn.getInputStream()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static boolean downloadFile(String urlStr, File dst) {
        HttpURLConnection conn = null;
        File tmp = new File(dst.getParentFile(), dst.getName() + ".part");
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(15000);
            if (conn.getResponseCode() != 200) return false;
            try (InputStream is = new BufferedInputStream(conn.getInputStream());
                 FileOutputStream fos = new FileOutputStream(tmp)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
            }
            if (tmp.length() < 1024) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return false;
            }
            return tmp.renameTo(dst);
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static byte[] readAllBytes(InputStream is) throws Exception {
        try (InputStream in = is; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }
}
