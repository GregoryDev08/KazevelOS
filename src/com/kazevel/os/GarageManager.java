package com.kazevel.os;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Garaje Ecuador: catalogo cloud ligero (~30-42 KB por auto WebP sin fondo) con:
 *  - TODOS los modelos y el cambio de color automotriz HSV GRATIS.
 *  - Auto neutro incluido en el APK (assets/kazevel_default.webp, 0 autos personales por defecto).
 *  - Variantes automaticas por fecha (Navidad, Año Viejo, Halloween, Carnaval, San Valentin) SOLO Pro.
 *  - Luces volumetricas reales (haces proyectados, destellos LED/xenon, neblineros y stop).
 *  - Render trasero opcional para Highway Motion (cars/<id>_rear.webp) con fallback al auto activo.
 */
final class GarageManager {

    private static final String TAG = "GarageManager";
    static final String CATALOG_URL = "https://kazevel.vercel.app/garage/catalog.json";
    static final String CATALOG_FALLBACK_URL =
            "https://raw.githubusercontent.com/GregoryDev08/KazevelOS/main/garage/catalog.json";
    static final String BASE_WEB_URL = "https://kazevel.vercel.app/garage/";
    static final String DEFAULT_CAR_ID = "kazevel_default";

    /** Padding relativo agregado por {@link #applyNightHeadlights} alrededor de la carroceria. */
    static final float LIGHT_PAD_L = 0.22f;
    static final float LIGHT_PAD_R = 0.04f;
    static final float LIGHT_PAD_T = 0.04f;
    static final float LIGHT_PAD_B = 0.09f;

    /** Paleta oficial gratuita de pintura automotriz. */
    static final int[] PAINT_COLORS = {
            0,          // Original
            0xFFDC2626, // Rojo Racing
            0xFF2563EB, // Azul Eléctrico
            0xFFF1F5F9, // Blanco Perla
            0xFF181C24, // Negro Obsidiana
            0xFFF59E0B, // Ámbar Tuning
            0xFF10B981, // Verde Esmeralda
            0xFF9333EA  // Morado Neon
    };

    static final String[] PAINT_LABELS = {
            "Original",
            "Rojo Racing",
            "Azul Eléctrico",
            "Blanco Perla",
            "Negro Obsidiana",
            "Ámbar Tuning",
            "Verde Esmeralda",
            "Morado Neon"
    };

    static final class CarModel {
        final String id;
        final String name;
        final String brand;
        final String category; // Sedan, Hatch, SUV, 4x4, Tuning
        final boolean pro;     // reservado (todos los modelos base son gratis)
        final boolean ready;
        final boolean hasSeasonalPack;
        final String file;     // cars/<id>.webp
        final String rearFile; // opcional: cars/<id>_rear.webp

        CarModel(String id, String name, String brand, String category,
                 boolean pro, boolean ready, boolean hasSeasonalPack, String file, String rearFile) {
            this.id = id;
            this.name = name;
            this.brand = brand;
            this.category = category;
            this.pro = pro;
            this.ready = ready;
            this.hasSeasonalPack = hasSeasonalPack;
            this.file = file;
            this.rearFile = rearFile == null ? "" : rearFile;
        }
    }

    interface Callback {
        void onDone(boolean ok, String msg);
    }

    private static final List<CarModel> OFFLINE_CATALOG = new ArrayList<>();
    static {
        OFFLINE_CATALOG.add(new CarModel("kazevel_default", "Kazevel Concept", "Kazevel", "Sedán", false, true, false, "asset:kazevel_default.webp", ""));
        OFFLINE_CATALOG.add(new CarModel("chevrolet_sail", "Chevrolet Sail", "Chevrolet", "Sedán", false, true, false, "cars/chevrolet_sail.webp", ""));
        OFFLINE_CATALOG.add(new CarModel("kia_picanto", "Kia Picanto", "Kia", "Hatch", false, true, false, "cars/kia_picanto.webp", ""));
        OFFLINE_CATALOG.add(new CarModel("chevrolet_corsa", "Chevrolet Corsa Evolution", "Chevrolet", "Sedán", false, true, true, "cars/chevrolet_corsa.webp", ""));
        OFFLINE_CATALOG.add(new CarModel("toyota_hilux", "Toyota Hilux 4×4", "Toyota", "4×4", false, true, false, "cars/toyota_hilux.webp", ""));
        OFFLINE_CATALOG.add(new CarModel("chevrolet_aveo", "Chevrolet Aveo Family", "Chevrolet", "Sedán", false, true, false, "cars/chevrolet_aveo.webp", ""));
        OFFLINE_CATALOG.add(new CarModel("chevrolet_spark_gt", "Chevrolet Spark GT", "Chevrolet", "Hatch", false, true, false, "cars/chevrolet_spark_gt.webp", ""));
        OFFLINE_CATALOG.add(new CarModel("hyundai_grand_i10", "Hyundai Grand i10", "Hyundai", "Hatch", false, true, false, "cars/hyundai_grand_i10.webp", ""));
        OFFLINE_CATALOG.add(new CarModel("kia_rio", "Kia Rio / Soluto", "Kia", "Sedán", false, true, false, "cars/kia_rio.webp", ""));
        OFFLINE_CATALOG.add(new CarModel("suzuki_swift", "Suzuki Swift Sport", "Suzuki", "Hatch", false, true, false, "cars/suzuki_swift.webp", ""));
        OFFLINE_CATALOG.add(new CarModel("kia_sportage", "Kia Sportage", "Kia", "SUV", false, true, false, "cars/kia_sportage.webp", ""));
        OFFLINE_CATALOG.add(new CarModel("hyundai_tucson", "Hyundai Tucson", "Hyundai", "SUV", false, true, false, "cars/hyundai_tucson.webp", ""));
        OFFLINE_CATALOG.add(new CarModel("suzuki_grand_vitara", "Grand Vitara SZ", "Suzuki", "SUV", false, true, false, "cars/suzuki_grand_vitara.webp", ""));
        OFFLINE_CATALOG.add(new CarModel("chevrolet_dmax", "Chevrolet D-Max 4×4", "Chevrolet", "4×4", false, true, false, "cars/chevrolet_dmax.webp", ""));
        OFFLINE_CATALOG.add(new CarModel("honda_civic", "Honda Civic Tuning", "Honda", "Tuning", false, true, false, "cars/honda_civic.webp", ""));
    }

    /** Cache LRU pequeño para evitar recalcular el repintado HSV en cada redraw. */
    private static final int MAX_CACHE = 8;
    private static final LinkedHashMap<String, Bitmap> PROCESSED_CACHE =
            new LinkedHashMap<String, Bitmap>(MAX_CACHE + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
                    return size() > MAX_CACHE;
                }
            };

    private static final java.util.concurrent.ExecutorService PREVIEW_POOL =
            java.util.concurrent.Executors.newFixedThreadPool(2);
    private static final java.util.Set<String> IN_FLIGHT_PREVIEWS =
            java.util.Collections.synchronizedSet(new java.util.HashSet<>());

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

    static File carRearFile(Context c, String id) {
        return new File(garageDir(c), id + "_rear.webp");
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

    static synchronized void clearCache() {
        PROCESSED_CACHE.clear();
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

    /**
     * Descarga en segundo plano (max 2 hilos) la miniatura/modelo (~30 KB) para que Garaje Ecuador
     * muestre fotos reales de todos los autos sin aumentar el peso del APK.
     */
    static void ensurePreviewAsync(final Context ctx, final CarModel model, final Callback cb) {
        if (model == null || !model.ready || DEFAULT_CAR_ID.equals(model.id) || isDownloaded(ctx, model)) {
            return;
        }
        if (!IN_FLIGHT_PREVIEWS.add(model.id)) return;
        final Context app = ctx.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        PREVIEW_POOL.execute(() -> {
            boolean ok = false;
            try {
                ok = downloadFile(BASE_WEB_URL + model.file, carFile(app, model.id));
                if (!ok) {
                    ok = downloadFile("https://raw.githubusercontent.com/GregoryDev08/KazevelOS/main/garage/" + model.file,
                            carFile(app, model.id));
                }
            } finally {
                IN_FLIGHT_PREVIEWS.remove(model.id);
            }
            final boolean done = ok;
            if (cb != null) main.post(() -> cb.onDone(done, model.id));
        });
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
            if (ok && model.rearFile != null && !model.rearFile.isEmpty()) {
                boolean rok = downloadFile(BASE_WEB_URL + model.rearFile, carRearFile(app, model.id));
                if (!rok) {
                    downloadFile("https://raw.githubusercontent.com/GregoryDev08/KazevelOS/main/garage/" + model.rearFile,
                            carRearFile(app, model.id));
                }
            }
            clearCache();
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
            clearCache();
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
     * 3. Modelo descargado de Garaje Ecuador (TODOS GRATIS)
     * 4. Auto neutro base (assets/kazevel_default.webp)
     * Aplica repintado automotriz HSV (GRATIS para todos) y faros volumetricos LED/xenon si headlightsOn == true.
     */
    static Bitmap loadActiveCarBitmap(Context ctx, boolean headlightsOn) {
        LauncherPrefs prefs = new LauncherPrefs(ctx);
        if (prefs.useCustomCarPhoto()) {
            File f = LauncherPrefs.customCarPhotoFile(ctx);
            if (f.isFile()) {
                String k = "custom#" + f.lastModified() + "#" + prefs.carTintColor() + "#" + headlightsOn;
                Bitmap hit = getCached(k);
                if (hit != null) return hit;
                Bitmap c = decodeSafe(f.getAbsolutePath());
                if (c != null) {
                    Bitmap res = processCar(c, DEFAULT_CAR_ID, prefs.carTintColor(), headlightsOn);
                    putCached(k, res);
                    return res;
                }
            }
        }
        String carId = prefs.garageCarId();
        boolean isPro = TierManager.isPro(ctx);
        boolean useSeasonal = isPro && prefs.seasonalVariantsEnabled();
        String variant = useSeasonal ? prefs.effectiveCarVariant() : "";
        int tint = prefs.carTintColor();

        if (useSeasonal) {
            File sf = seasonalFile(ctx, carId, variant, headlightsOn);
            if (!sf.isFile()) sf = seasonalFile(ctx, carId, variant, false);
            if (sf.isFile()) {
                String k = "seas#" + carId + "#" + variant + "#" + headlightsOn + "#" + tint + "#" + sf.lastModified();
                Bitmap hit = getCached(k);
                if (hit != null) return hit;
                Bitmap sb = decodeSafe(sf.getAbsolutePath());
                if (sb != null) {
                    // Los packs de temporada ya incluyen luces horneadas cuando existe _on.webp
                    Bitmap res = (tint != 0) ? applyPaintColor(sb, carId, tint) : sb;
                    putCached(k, res);
                    return res;
                }
            }
        }

        File df = !DEFAULT_CAR_ID.equals(carId) ? carFile(ctx, carId) : null;
        long stamp = (df != null && df.isFile()) ? df.lastModified() : 0L;
        String resolvedId = (df != null && df.isFile()) ? carId : DEFAULT_CAR_ID;
        String key = "active#" + resolvedId + "#" + stamp + "#" + tint + "#" + (headlightsOn ? "on" : "off");
        Bitmap hit = getCached(key);
        if (hit != null) return hit;

        Bitmap base = (df != null && df.isFile()) ? decodeSafe(df.getAbsolutePath()) : null;
        if (base == null) base = loadDefaultAsset(ctx);
        if (base == null) return null;

        Bitmap res = processCar(base, resolvedId, tint, headlightsOn);
        putCached(key, res);
        return res;
    }

    /**
     * Carga el auto elegido para Highway Motion / Tesla Road:
     * prefiere render trasero dedicado (filesDir/garage/<id>_rear.webp) si existe;
     * de lo contrario usa el auto activo con pintura y luces reales.
     */
    static Bitmap loadHighwayCarBitmap(Context ctx, boolean headlightsOn) {
        return loadRearCarBitmap(ctx, false);
    }

    /**
     * Carga vista trasera recta dedicada para Highway Motion / Tesla Road:
     * prefiere <id>_rear_brake.webp / <id>_rear.webp si existen.
     * Devuelve null si no hay sprite trasero real para que HighwayRoadView dibuje
     * la silueta trasera sombreada en perspectiva (nunca un auto 3/4 de frente en la carretera).
     */
    static Bitmap loadRearCarBitmap(Context ctx, boolean brakeLightsOn) {
        LauncherPrefs prefs = new LauncherPrefs(ctx);
        String carId = prefs.garageCarId();
        int tint = prefs.carTintColor();
        File brakeFile = new File(garageDir(ctx), carId + "_rear_brake.webp");
        File normalFile = carRearFile(ctx, carId);
        File target = (brakeLightsOn && brakeFile.isFile()) ? brakeFile : (normalFile.isFile() ? normalFile : null);
        if (target == null) return null;
        String key = "rear#" + carId + "#" + (brakeLightsOn ? "brk" : "off") + "#" + target.lastModified() + "#" + tint;
        Bitmap hit = getCached(key);
        if (hit != null) return hit;
        Bitmap rear = decodeSafe(target.getAbsolutePath());
        if (rear != null) {
            Bitmap res = tint != 0 ? applyPaintColor(rear, carId, tint) : rear;
            putCached(key, res);
            return res;
        }
        return null;
    }

    /** Preview limpio de un modelo (con su color actual si aplica) para el catalogo de Garaje Ecuador. */
    static Bitmap loadCarPreview(Context ctx, CarModel m) {
        if (m == null || DEFAULT_CAR_ID.equals(m.id)) return loadDefaultAsset(ctx);
        File f = carFile(ctx, m.id);
        if (f.isFile()) return decodeSafe(f.getAbsolutePath());
        return null;
    }

    /** Preview en vivo del auto activo (opcionalmente con un color/luces especificos) para el panel superior. */
    static Bitmap loadPreviewStyled(Context ctx, CarModel m, int tintColor, boolean headlightsOn) {
        String id = (m == null) ? DEFAULT_CAR_ID : m.id;
        Bitmap base = loadCarPreview(ctx, m);
        if (base == null) return null;
        String key = "prev#" + id + "#" + tintColor + "#" + (headlightsOn ? "on" : "off");
        Bitmap hit = getCached(key);
        if (hit != null) return hit;
        Bitmap res = processCar(base, id, tintColor, headlightsOn);
        putCached(key, res);
        return res;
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

    private static Bitmap processCar(Bitmap base, String carId, int tintColor, boolean headlightsOn) {
        Bitmap out = base;
        if (tintColor != 0) out = applyPaintColor(out, carId, tintColor);
        if (headlightsOn) out = applyNightHeadlights(out, carId);
        return out;
    }

    private static synchronized Bitmap getCached(String key) {
        Bitmap b = PROCESSED_CACHE.get(key);
        if (b != null && b.isRecycled()) {
            PROCESSED_CACHE.remove(key);
            return null;
        }
        return b;
    }

    private static synchronized void putCached(String key, Bitmap bmp) {
        if (bmp != null && !bmp.isRecycled()) {
            PROCESSED_CACHE.put(key, bmp);
        }
    }

    /**
     * Cambio de color automotriz HSV real:
     *  - Preserva llantas, aros, parrilla negra, vidrios, faros y calcomanias.
     *  - Soporta colores cromaticos (Rojo, Azul, Ambar, Verde, Morado),
     *    Negro Obsidiana (0xFF181C24) y Blanco Perla (0xFFF1F5F9).
     *  - Mantiene los brillos metalicos y sombras de la carroceria original.
     */
    private static Bitmap applyPaintColor(Bitmap src, String carId, int targetColor) {
        if (src == null || targetColor == 0) return src;
        try {
            int w = src.getWidth(), h = src.getHeight();
            int[] px = new int[w * h];
            src.getPixels(px, 0, w, 0, 0, w, h);

            float[] targetHsv = new float[3];
            Color.colorToHSV(targetColor, targetHsv);
            boolean isBlack = (targetHsv[2] < 0.25f && targetHsv[1] < 0.35f);
            boolean isWhite = (targetHsv[2] > 0.88f && targetHsv[1] < 0.12f);

            // Detectar si el auto base es cromatico (ej. Corsa/Picanto rojo) o neutro (Concept/Sail/Hilux)
            int opaque = 0, chromatic = 0;
            double sinSum = 0, cosSum = 0;
            float[] tmp = new float[3];
            for (int i = 0; i < px.length; i += 7) {
                int c = px[i];
                int a = (c >>> 24) & 0xFF;
                if (a < 180) continue;
                opaque++;
                Color.RGBToHSV((c >>> 16) & 0xFF, (c >>> 8) & 0xFF, c & 0xFF, tmp);
                if (tmp[1] >= 0.30f && tmp[2] >= 0.18f) {
                    chromatic++;
                    double rad = Math.toRadians(tmp[0]);
                    sinSum += Math.sin(rad) * tmp[1];
                    cosSum += Math.cos(rad) * tmp[1];
                }
            }
            boolean baseIsChromatic = opaque > 0 && (chromatic / (float) opaque) > 0.08f;
            float domHue = 0f;
            if (baseIsChromatic) {
                domHue = (float) Math.toDegrees(Math.atan2(sinSum, cosSum));
                if (domHue < 0f) domHue += 360f;
            }

            // Zonas de ruedas/aros y cabina/vidrios para modelos conocidos (cx, cy, rx, ry)
            float[][] wheels = wheelMasksFor(carId);
            float[][] headlights = headlightMasksFor(carId);
            float[] glassBox = glassBoxFor(carId); // {x0, y0, x1, y1}

            for (int y = 0; y < h; y++) {
                float ny = y / (float) h;
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    int c = px[row + x];
                    int a = (c >>> 24) & 0xFF;
                    if (a < 24) continue;
                    int r = (c >>> 16) & 0xFF;
                    int g = (c >>> 8) & 0xFF;
                    int b = c & 0xFF;
                    Color.RGBToHSV(r, g, b, tmp);
                    float hue = tmp[0], sat = tmp[1], val = tmp[2];

                    // Nunca pintar negros profundos (llantas, parrilla, sombra inferior)
                    if (val < 0.16f) continue;

                    float mask;
                    if (baseIsChromatic) {
                        float hd = hueDistance(hue, domHue);
                        if (hd <= 34f && sat >= 0.18f) {
                            mask = Math.min(1f, (sat - 0.14f) / 0.22f);
                        } else if (hd <= 46f && sat >= 0.10f && val >= 0.65f) {
                            // Brillos especulares sobre pintura roja/color
                            mask = 0.55f * ((val - 0.60f) / 0.40f);
                        } else {
                            continue;
                        }
                    } else {
                        float nx = x / (float) w;
                        // Excluir solo aros/llantas/discos de freno (sin morder guardabarros pintados)
                        if (insideAnyEllipse(nx, ny, wheels) && val < 0.72f) continue;
                        // Excluir cristal de faros (sin filtrar cuña blanca al capó)
                        if (insideAnyEllipse(nx, ny, headlights)) continue;
                        // Excluir ventanas/parabrisas con trapecio inclinado limpio (preservando pilares A pintados)
                        boolean isTall = isTallBody(carId);
                        float gBot = isTall ? 0.34f : 0.29f;
                        if (ny >= 0.075f && ny <= gBot) {
                            float glassLeft = (isTall ? 0.23f : 0.27f) + (gBot - ny) * 0.56f;
                            float glassRight = ("toyota_hilux".equals(carId) || "chevrolet_dmax".equals(carId)) ? 0.76f : 0.87f;
                            if (nx >= glassLeft && nx <= glassRight && val < 0.62f) continue;
                        }
                        // Excluir sombra/franja semitransparente bajo las llantas
                        if (ny > 0.72f && a < 170) continue;
                        // Excluir zonas oscuras de parrilla / tomas de aire frontales sin cortar el bumper
                        if (nx < 0.36f && ny > 0.54f && ny < 0.84f && val < 0.38f) continue;
                        // Excluir logos/pinzas con saturacion propia
                        if (sat > 0.24f) continue;
                        // Excluir reflejo de vidrio/cromo azulado dentro del parabrisas
                        if (ny < 0.36f && sat >= 0.075f && val < 0.66f) continue;
                        // Carroceria metalica neutra completa (incluye puertas sombreadas V~0.30+)
                        float lumFactor = clamp01((val - 0.17f) / 0.10f);
                        float satFactor = clamp01(1f - (sat - 0.12f) / 0.14f);
                        float alphaFactor = clamp01((a - 165f) / 80f);
                        mask = lumFactor * satFactor * alphaFactor;
                        if (mask <= 0.04f) continue;
                    }

                    // Calcular nuevo color preservando sombreado y reflejos metalicos
                    float nh, ns, nv;
                    if (isBlack) {
                        nh = 220f;
                        ns = 0.14f;
                        // Negro obsidiana brillante: conserva reflejos altos, oscurece planos medios
                        float spec = val > 0.80f ? (val - 0.80f) * 1.45f : 0f;
                        nv = clamp01(0.06f + val * 0.26f + spec);
                    } else if (isWhite) {
                        nh = 215f;
                        ns = 0.03f;
                        nv = clamp01(0.56f + val * 0.42f);
                    } else {
                        nh = targetHsv[0];
                        // Menos saturacion en highlights extremos para acabado barniz real
                        float glossFade = val > 0.80f ? (1f - (val - 0.80f) * 2.2f) : 1f;
                        ns = clamp01(targetHsv[1] * (0.68f + 0.32f * Math.min(1f, val + 0.15f)) * Math.max(0.28f, glossFade));
                        if (baseIsChromatic) {
                            nv = clamp01(val * (0.45f + 0.58f * targetHsv[2]));
                        } else {
                            // Autos neutros (Concept gris, Sail plata, Hilux blanco): tonos ricos y profundos
                            nv = clamp01(val * (0.48f + 0.56f * targetHsv[2]) + (val > 0.84f ? 0.05f : 0f));
                        }
                    }

                    tmp[0] = nh;
                    tmp[1] = ns;
                    tmp[2] = nv;
                    int recolored = Color.HSVToColor(a, tmp);
                    if (mask >= 0.96f) {
                        px[row + x] = recolored;
                    } else {
                        int nr = Math.round(r + (((recolored >>> 16) & 0xFF) - r) * mask);
                        int ng = Math.round(g + (((recolored >>> 8) & 0xFF) - g) * mask);
                        int nb = Math.round(b + ((recolored & 0xFF) - b) * mask);
                        px[row + x] = (a << 24) | (nr << 16) | (ng << 8) | nb;
                    }
                }
            }

            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            out.setPixels(px, 0, w, 0, 0, w, h);
            return out;
        } catch (Throwable t) {
            Log.w(TAG, "applyPaintColor fallback", t);
            return src;
        }
    }

    /**
     * Dibuja luces volumetricas reales sobre un lienzo expandido:
     *  - 2 haces trapezoidales proyectados hacia adelante-izquierda.
     *  - Charco de luz ovalado sobre el asfalto frente al bumper.
     *  - Nucleos xenon/LED calidos-blancos + destello horizontal anamorfico.
     *  - Neblineros encendidos y sutil brillo rojo en luces traseras.
     */
    private static Bitmap applyNightHeadlights(Bitmap src, String carId) {
        if (src == null) return null;
        try {
            int sw = src.getWidth(), sh = src.getHeight();
            int padL = Math.round(sw * LIGHT_PAD_L);
            int padR = Math.round(sw * LIGHT_PAD_R);
            int padT = Math.round(sh * LIGHT_PAD_T);
            int padB = Math.round(sh * LIGHT_PAD_B);
            int cw = sw + padL + padR;
            int ch = sh + padT + padB;

            Bitmap out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);

            // 1. Coordenadas exactas de faros, neblineros y stop calibradas por modelo
            LampSpec spec = lampSpecFor(carId);
            float lx1 = padL + sw * spec.farX,  ly1 = padT + sh * spec.farY;
            float lx2 = padL + sw * spec.nearX, ly2 = padT + sh * spec.nearY;
            float tailX = padL + sw * spec.tailX, tailY = padT + sh * spec.tailY;

            // 2. Charco de luz suave sobre el asfalto delante del auto (bajo el vehiculo)
            Paint poolPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            float poolCx = padL - sw * 0.01f;
            float poolCy = padT + sh * 0.87f;
            float poolRx = sw * 0.30f;
            float poolRy = sh * 0.14f;
            c.save();
            c.translate(poolCx, poolCy);
            c.scale(1f, poolRy / Math.max(1f, poolRx));
            poolPaint.setShader(new RadialGradient(0, 0, poolRx,
                    new int[]{0x88FFF6D6, 0x38DDF4FF, 0x00DDF4FF},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(0, 0, poolRx, poolPaint);
            c.restore();

            // 3. Auto encima del charco de luz
            Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(src, padL, padT, bmpPaint);

            // 4. Haces volumetricos trapezoidales proyectados hacia adelante-izquierda (modo SCREEN)
            Paint beamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            beamPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));

            drawVolumetricBeam(c, beamPaint, lx1, ly1,
                    lx1 - sw * 0.24f, ly1 + sh * 0.14f,
                    lx1 - sw * 0.23f, ly1 + sh * 0.44f,
                    sw * 0.018f, sw * 0.24f, 0xCCFFF9E6, 0x50DCEEFF);

            drawVolumetricBeam(c, beamPaint, lx2, ly2,
                    lx2 - sw * 0.33f, ly2 + sh * 0.16f,
                    lx2 - sw * 0.30f, ly2 + sh * 0.48f,
                    sw * 0.024f, sw * 0.33f, 0xDDFFFBEA, 0x5CE0F2FE);

            // 5. Halo + nucleo LED/xenon + destello horizontal anamorfico ajustado al faro
            drawLensFlare(c, beamPaint, lx1, ly1, sw * 0.068f, 0.78f);
            drawLensFlare(c, beamPaint, lx2, ly2, sw * 0.082f, 0.96f);

            // 6. Neblineros inferiores si el modelo los tiene
            if (spec.fogNearX > 0f) {
                float fx = padL + sw * spec.fogNearX, fy = padT + sh * spec.fogNearY;
                drawLensFlare(c, beamPaint, fx, fy, sw * 0.055f, 0.62f);
            }
            if (spec.fogFarX > 0f) {
                float fx = padL + sw * spec.fogFarX, fy = padT + sh * spec.fogFarY;
                drawLensFlare(c, beamPaint, fx, fy, sw * 0.045f, 0.50f);
            }

            // 7. Sutil brillo rojo en luz trasera visible
            float tailR = sw * 0.052f;
            beamPaint.setShader(new RadialGradient(tailX, tailY, tailR,
                    new int[]{0xCCFF2A4A, 0x55FF1E3C, 0x00FF1E3C},
                    new float[]{0f, 0.40f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(tailX, tailY, tailR, beamPaint);
            beamPaint.setShader(null);
            beamPaint.setXfermode(null);

            return out;
        } catch (Throwable t) {
            Log.w(TAG, "applyNightHeadlights fallback", t);
            return src;
        }
    }

    private static void drawVolumetricBeam(Canvas c, Paint p,
                                           float ox, float oy,
                                           float topEndX, float topEndY,
                                           float botEndX, float botEndY,
                                           float startHalfH, float len,
                                           int coreColor, int midColor) {
        Path path = new Path();
        path.moveTo(ox, oy - startHalfH * 0.65f);
        path.lineTo(topEndX, topEndY);
        path.lineTo(botEndX, botEndY);
        path.lineTo(ox, oy + startHalfH * 0.85f);
        path.close();

        float endMidX = (topEndX + botEndX) * 0.5f;
        float endMidY = (topEndY + botEndY) * 0.5f;
        p.setShader(new LinearGradient(ox, oy, endMidX, endMidY,
                new int[]{coreColor, midColor, 0x00CFE8FF},
                new float[]{0f, 0.36f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(path, p);
        p.setShader(null);
    }

    private static void drawLensFlare(Canvas c, Paint p, float cx, float cy, float radius, float power) {
        int aCore = Math.round(255 * Math.min(1f, power));
        int aMid = Math.round(170 * Math.min(1f, power));
        int aEdge = Math.round(90 * Math.min(1f, power));

        // Halo circular suave
        p.setShader(new RadialGradient(cx, cy, radius,
                new int[]{Color.argb(aCore, 255, 254, 240),
                        Color.argb(aMid, 224, 242, 254),
                        Color.argb(0, 186, 230, 253)},
                new float[]{0f, 0.30f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, radius, p);

        // Destello horizontal anamorfico
        float sx = radius * 1.45f;
        float sy = radius * 0.14f;
        c.save();
        c.translate(cx, cy);
        c.scale(1f, sy / Math.max(1f, sx));
        p.setShader(new RadialGradient(0, 0, sx,
                new int[]{Color.argb(aCore, 255, 255, 255),
                        Color.argb(aEdge, 190, 232, 255),
                        0x00BEE8FF},
                new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(0, 0, sx, p);
        c.restore();

        // Nucleo brillante concentrado
        p.setShader(new RadialGradient(cx, cy, radius * 0.24f,
                new int[]{Color.argb(aCore, 255, 255, 255), 0x00FFFFFF},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, radius * 0.24f, p);
        p.setShader(null);
    }

    private static final class LampSpec {
        final float farX, farY, nearX, nearY, fogFarX, fogFarY, fogNearX, fogNearY, tailX, tailY;

        LampSpec(float farX, float farY, float nearX, float nearY,
                 float fogFarX, float fogFarY, float fogNearX, float fogNearY,
                 float tailX, float tailY) {
            this.farX = farX;
            this.farY = farY;
            this.nearX = nearX;
            this.nearY = nearY;
            this.fogFarX = fogFarX;
            this.fogFarY = fogFarY;
            this.fogNearX = fogNearX;
            this.fogNearY = fogNearY;
            this.tailX = tailX;
            this.tailY = tailY;
        }
    }

    private static boolean isTallBody(String carId) {
        return "toyota_hilux".equals(carId)
                || "chevrolet_dmax".equals(carId)
                || "kia_sportage".equals(carId)
                || "hyundai_tucson".equals(carId)
                || "suzuki_grand_vitara".equals(carId);
    }

    private static LampSpec lampSpecFor(String carId) {
        if ("chevrolet_sail".equals(carId) || "chevrolet_aveo".equals(carId)) {
            return new LampSpec(0.042f, 0.456f, 0.375f, 0.460f, 0f, 0f, 0.355f, 0.728f, 0.974f, 0.455f);
        }
        if ("kia_picanto".equals(carId)) {
            return new LampSpec(0.068f, 0.448f, 0.396f, 0.452f, 0.056f, 0.725f, 0.284f, 0.742f, 0.922f, 0.435f);
        }
        if ("chevrolet_corsa".equals(carId)) {
            return new LampSpec(0.048f, 0.488f, 0.366f, 0.505f, 0f, 0f, 0.350f, 0.735f, 0.975f, 0.445f);
        }
        if ("toyota_hilux".equals(carId)) {
            return new LampSpec(0.032f, 0.452f, 0.308f, 0.448f, 0f, 0f, 0.308f, 0.655f, 0.976f, 0.432f);
        }
        if ("chevrolet_dmax".equals(carId)) {
            return new LampSpec(0.036f, 0.442f, 0.312f, 0.448f, 0f, 0f, 0.300f, 0.675f, 0.978f, 0.445f);
        }
        if ("chevrolet_spark_gt".equals(carId)) {
            return new LampSpec(0.042f, 0.448f, 0.392f, 0.456f, 0f, 0f, 0.340f, 0.695f, 0.958f, 0.420f);
        }
        if ("hyundai_grand_i10".equals(carId)) {
            return new LampSpec(0.046f, 0.448f, 0.376f, 0.460f, 0f, 0f, 0.316f, 0.715f, 0.968f, 0.378f);
        }
        if ("kia_rio".equals(carId)) {
            return new LampSpec(0.036f, 0.448f, 0.338f, 0.456f, 0f, 0f, 0.296f, 0.652f, 0.976f, 0.405f);
        }
        if ("suzuki_swift".equals(carId)) {
            return new LampSpec(0.048f, 0.455f, 0.378f, 0.462f, 0f, 0f, 0.330f, 0.720f, 0.962f, 0.415f);
        }
        if ("kia_sportage".equals(carId)) {
            return new LampSpec(0.040f, 0.458f, 0.348f, 0.465f, 0f, 0f, 0.312f, 0.698f, 0.980f, 0.405f);
        }
        if ("hyundai_tucson".equals(carId)) {
            return new LampSpec(0.042f, 0.468f, 0.388f, 0.478f, 0f, 0f, 0.402f, 0.625f, 0.978f, 0.378f);
        }
        if ("suzuki_grand_vitara".equals(carId)) {
            return new LampSpec(0.048f, 0.482f, 0.318f, 0.492f, 0f, 0f, 0.268f, 0.690f, 0.976f, 0.440f);
        }
        if ("honda_civic".equals(carId)) {
            return new LampSpec(0.042f, 0.488f, 0.365f, 0.495f, 0f, 0f, 0.330f, 0.748f, 0.978f, 0.382f);
        }
        // kazevel_default y fallback para futuros modelos 3/4 mirando a la izquierda
        return new LampSpec(0.048f, 0.440f, 0.362f, 0.456f, 0f, 0f, 0f, 0f, 0.972f, 0.400f);
    }

    private static float[][] wheelMasksFor(String carId) {
        if ("chevrolet_sail".equals(carId) || "chevrolet_aveo".equals(carId)) {
            return new float[][]{
                    {0.525f, 0.778f, 0.088f, 0.185f},
                    {0.905f, 0.680f, 0.064f, 0.155f},
                    {0.130f, 0.785f, 0.065f, 0.105f}
            };
        }
        if ("toyota_hilux".equals(carId) || "chevrolet_dmax".equals(carId)) {
            return new float[][]{
                    {0.448f, 0.772f, 0.095f, 0.195f},
                    {0.875f, 0.692f, 0.075f, 0.165f},
                    {0.118f, 0.790f, 0.068f, 0.105f}
            };
        }
        if (isTallBody(carId)) {
            return new float[][]{
                    {0.492f, 0.768f, 0.094f, 0.195f},
                    {0.906f, 0.678f, 0.068f, 0.168f},
                    {0.125f, 0.788f, 0.068f, 0.112f}
            };
        }
        if ("chevrolet_spark_gt".equals(carId) || "hyundai_grand_i10".equals(carId) || "suzuki_swift".equals(carId)) {
            return new float[][]{
                    {0.505f, 0.775f, 0.086f, 0.188f},
                    {0.922f, 0.715f, 0.062f, 0.165f},
                    {0.125f, 0.805f, 0.065f, 0.105f}
            };
        }
        if ("honda_civic".equals(carId)) {
            return new float[][]{
                    {0.500f, 0.758f, 0.072f, 0.205f},
                    {0.918f, 0.652f, 0.048f, 0.165f},
                    {0.125f, 0.810f, 0.056f, 0.088f}
            };
        }
        // kazevel_default, kia_rio y fallback
        return new float[][]{
                {0.532f, 0.718f, 0.072f, 0.200f},
                {0.916f, 0.618f, 0.048f, 0.165f},
                {0.132f, 0.805f, 0.058f, 0.088f}
        };
    }

    private static float[][] headlightMasksFor(String carId) {
        if ("chevrolet_sail".equals(carId) || "chevrolet_aveo".equals(carId)) {
            return new float[][]{
                    {0.378f, 0.466f, 0.078f, 0.042f},
                    {0.042f, 0.460f, 0.036f, 0.038f}
            };
        }
        if ("toyota_hilux".equals(carId) || "chevrolet_dmax".equals(carId) || "suzuki_grand_vitara".equals(carId)) {
            return new float[][]{
                    {0.308f, 0.462f, 0.074f, 0.042f},
                    {0.038f, 0.460f, 0.034f, 0.038f}
            };
        }
        if ("honda_civic".equals(carId)) {
            return new float[][]{
                    {0.360f, 0.508f, 0.066f, 0.026f},
                    {0.042f, 0.494f, 0.030f, 0.024f}
            };
        }
        return new float[][]{
                {0.362f, 0.466f, 0.072f, 0.028f},
                {0.046f, 0.452f, 0.032f, 0.028f}
        };
    }

    private static float[] glassBoxFor(String carId) {
        if ("toyota_hilux".equals(carId)) {
            return new float[]{0.22f, 0.08f, 0.74f, 0.34f};
        }
        if ("chevrolet_sail".equals(carId)) {
            return new float[]{0.24f, 0.08f, 0.86f, 0.34f};
        }
        return new float[]{0.26f, 0.06f, 0.86f, 0.33f};
    }

    private static boolean insideAnyEllipse(float x, float y, float[][] ellipses) {
        for (float[] e : ellipses) {
            float dx = (x - e[0]) / e[2];
            float dy = (y - e[1]) / e[3];
            if (dx * dx + dy * dy <= 1f) return true;
        }
        return false;
    }

    private static float hueDistance(float h1, float h2) {
        float d = Math.abs(h1 - h2) % 360f;
        return d > 180f ? 360f - d : d;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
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
                        false, // TODOS los modelos base de Garaje Ecuador son GRATIS
                        o.optBoolean("ready", false),
                        o.optBoolean("hasSeasonalPack", false),
                        o.optString("file", ""),
                        o.optString("rearFile", "")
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
