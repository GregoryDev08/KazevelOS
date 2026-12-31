package com.kazevel.os;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Agente remoto de produccion:
 * - Sincroniza configuracion, licencia y packs de vehiculos (.zip) desde Google Apps Script.
 * - Descarga e instala actualizaciones del launcher (.apk) desde GitHub Releases.
 */
final class RemoteManager {

    static final String TAG = "RemoteOTA";
    static final String DEFAULT_ENDPOINT =
            "https://script.google.com/macros/s/AKfycbzKMo5S6xx3bFqt4SheAmo7yauGh_pzmT225jFoCsK-B7qBA56TCKNIXdKaZ_GLjiHgxw/exec";
    static final String GITHUB_LATEST_API =
            "https://api.github.com/repos/GregoryDev08/KazevelOS/releases/latest";
    private static final long AUTO_SYNC_INTERVAL_MS = 6L * 60L * 60L * 1000L; // 6 horas

    static final int OTA_IDLE = 0;
    static final int OTA_CONNECTING = 1;
    static final int OTA_DOWNLOADING = 2;
    static final int OTA_READY = 3;
    static final int OTA_ERROR = 4;

    static final class OtaProgress {
        final int state;
        final int versionCode;
        final String versionName;
        final String notes;
        final long downloadedBytes;
        final long totalBytes;
        final long speedBps;
        final long etaSeconds;
        final String errorMessage;
        final File readyFile;

        OtaProgress(int state, int versionCode, String versionName, String notes,
                    long downloadedBytes, long totalBytes, long speedBps, long etaSeconds,
                    String errorMessage, File readyFile) {
            this.state = state;
            this.versionCode = versionCode;
            this.versionName = versionName == null ? "" : versionName;
            this.notes = notes == null ? "" : notes;
            this.downloadedBytes = Math.max(0L, downloadedBytes);
            this.totalBytes = totalBytes;
            this.speedBps = Math.max(0L, speedBps);
            this.etaSeconds = etaSeconds;
            this.errorMessage = errorMessage == null ? "" : errorMessage;
            this.readyFile = readyFile;
        }

        int percent() {
            if (state == OTA_READY) return 100;
            if (totalBytes <= 0L) return -1;
            int pct = (int) Math.round((downloadedBytes * 100.0) / totalBytes);
            return Math.max(0, Math.min(100, pct));
        }

        static OtaProgress idle() {
            return new OtaProgress(OTA_IDLE, 0, "", "", 0, -1, 0, -1, "", null);
        }
    }

    interface OtaProgressListener {
        void onOtaProgress(OtaProgress p);
    }

    private static volatile boolean syncing;
    private static volatile boolean otaCancelRequested;
    private static volatile OtaProgress currentOta = OtaProgress.idle();
    private static final CopyOnWriteArrayList<OtaProgressListener> otaListeners = new CopyOnWriteArrayList<>();
    private static volatile WeakReference<WebHomeActivity> otaBannerActivityRef = new WeakReference<>(null);
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    interface SyncCallback {
        void onComplete(boolean ok, String summary);
    }

    private RemoteManager() { }

    static File baseDir() {
        return new File(Environment.getExternalStorageDirectory(), "KazevelOS");
    }

    static File packDir() {
        return new File(baseDir(), "pack");
    }

    static File otaDir() {
        return new File(baseDir(), "ota");
    }

    static int currentVersionCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionCode;
        } catch (Exception e) {
            return 7;
        }
    }

    static String currentVersionName(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "7.0";
        } catch (Exception e) {
            return "7.0";
        }
    }

    /** Carga imagen del pack externo (/sdcard/CarLauncher/pack/) si existe; null si debe usar assets. */
    static Bitmap loadPackBitmap(String fileName, Bitmap.Config cfg) {
        try {
            File f = new File(packDir(), fileName);
            if (!f.isFile()) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = cfg;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        } catch (Throwable t) {
            return null;
        }
    }

    static boolean hasExternalPack() {
        File d = packDir();
        if (!d.isDirectory()) return false;
        File[] files = d.listFiles();
        return files != null && files.length > 0;
    }

    static void clearExternalPack(LauncherPrefs prefs) {
        deleteRecursive(packDir());
        prefs.setPackVersion(0);
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) deleteRecursive(c);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    static boolean isOnline(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Exception e) {
            return false;
        }
    }

    /** Sincronizacion silenciosa cada 6 horas si hay Wi-Fi. */
    static void syncIfDue(WebHomeActivity activity, LauncherPrefs prefs) {
        long now = System.currentTimeMillis();
        if (now - prefs.lastSyncTime() < AUTO_SYNC_INTERVAL_MS) return;
        if (!isOnline(activity)) return;
        syncNow(activity, prefs, false, null);
    }

    /** Sincroniza inmediatamente con Google Sheets y aplica configuracion / pack / aviso OTA. */
    static void syncNow(final WebHomeActivity activity, final LauncherPrefs prefs,
                        final boolean manual, final SyncCallback cb) {
        final Context app = activity.getApplicationContext();
        if (!isOnline(app)) {
            if (cb != null) cb.onComplete(false, "Sin conexión a internet");
            return;
        }
        if (syncing) {
            if (cb != null) cb.onComplete(false, "Sincronización en curso...");
            return;
        }
        syncing = true;

        new Thread(() -> {
            final Handler main = new Handler(Looper.getMainLooper());
            try {
                String id = prefs.deviceId(app);
                int ver = currentVersionCode(app);
                String base = prefs.remoteUrl();
                String sep = base.contains("?") ? "&" : "?";
                String fullUrl = base + sep + "id=" + URLEncoder.encode(id, "UTF-8") + "&v=" + ver
                        + "&vn=" + URLEncoder.encode(currentVersionName(app), "UTF-8");

                String body = httpGetString(fullUrl, 15000);
                JSONObject root = new JSONObject(body);
                if (root.has("error")) {
                    throw new Exception("Servidor: " + root.getString("error"));
                }

                prefs.setLastSyncTime(System.currentTimeMillis());

                String estado = root.optString("estado", "FREE").toUpperCase(Locale.ROOT);
                String plan = root.optString("plan", "").toUpperCase(Locale.ROOT);
                String codigoPro = root.optString("codigo_pro", "").trim().toUpperCase(Locale.ROOT);
                String proExpira = root.optString("pro_expira", "").trim();
                String cliente = root.optString("cliente", "");

                boolean wasPro = prefs.proUnlocked()
                        || "PRO".equalsIgnoreCase(prefs.planTier())
                        || "PREMIUM".equalsIgnoreCase(prefs.planTier())
                        || "VIP".equalsIgnoreCase(prefs.planTier());
                boolean revokedState = "REVOCADO".equals(estado)
                        || "SUSPENDIDO".equals(estado)
                        || "BLOQUEADO".equals(estado);
                boolean serverPro = !revokedState && (
                        "PRO".equals(plan) || "PREMIUM".equals(plan) || "VIP".equals(plan)
                        || "PRO".equals(estado) || "PREMIUM".equals(estado) || "VIP".equals(estado));
                boolean serverFreeOrRevoked = revokedState || "FREE".equals(plan);

                prefs.setLicenseStatus(estado);
                if (!cliente.isEmpty()) prefs.setClientName(cliente);

                boolean uiChanged = false;
                if (serverPro) {
                    String effPlan = ("PRO".equals(plan) || "PREMIUM".equals(plan) || "VIP".equals(plan)) ? plan : "PRO";
                    prefs.setPlanTier(effPlan);
                    prefs.setProUnlocked(true);
                    if (!codigoPro.isEmpty()) prefs.setProCode(codigoPro);
                    prefs.setProExpiresAt(proExpira);
                    if (!wasPro) uiChanged = true;
                } else if (serverFreeOrRevoked) {
                    prefs.setPlanTier("FREE");
                    prefs.setProUnlocked(false);
                    prefs.setProCode("");
                    prefs.setProExpiresAt("");
                    if (wasPro) uiChanged = true;
                }

                JSONObject cfg = root.optJSONObject("config");
                if (cfg != null) {
                    double tank = cfg.optDouble("tanque_litros", -1);
                    if (tank > 5 && tank <= 200) {
                        prefs.setTankCapacity((float) tank);
                        uiChanged = true;
                    }
                    int placa = cfg.optInt("placa_digito", -1);
                    if (placa >= 0 && placa <= 9) {
                        prefs.setPicoDigit(placa);
                    }
                    if (!cfg.isNull("scv_activo")) {
                        prefs.setScvEnabled(cfg.optBoolean("scv_activo", true));
                        SpeedVolume.get(app).onSettingChanged();
                    }
                    String c1 = cfg.optString("conductor_1", "").trim();
                    String c2 = cfg.optString("conductor_2", "").trim();
                    if (!c1.isEmpty()) prefs.setDriverName(0, c1);
                    if (!c2.isEmpty()) prefs.setDriverName(1, c2);

                    String msg = cfg.optString("mensaje", "").trim();
                    String prevMsg = prefs.remoteMessage();
                    prefs.setRemoteMessage(msg);
                    if (!msg.isEmpty() && (!msg.equals(prevMsg) || manual)) {
                        final String toastMsg = msg;
                        main.post(() -> Toast.makeText(app, toastMsg, Toast.LENGTH_LONG).show());
                    }
                }

                // Pack externo (.zip) asignado en la hoja
                boolean packUpdated = false;
                JSONObject pack = root.optJSONObject("pack");
                if (pack != null) {
                    String packUrl = pack.optString("url", "").trim();
                    int packVer = pack.optInt("version", 0);
                    if (!packUrl.isEmpty() && packVer > prefs.packVersion()) {
                        File zipTmp = new File(otaDir(), "pack_dl.zip");
                        if (downloadBinary(packUrl, zipTmp, 45000) && extractZipToPack(zipTmp)) {
                            //noinspection ResultOfMethodCallIgnored
                            zipTmp.delete();
                            prefs.setPackVersion(packVer);
                            packUpdated = true;
                            uiChanged = true;
                        }
                    }
                }

                // Verificar nueva version OTA
                String otaNote = "";
                JSONObject ota = root.optJSONObject("ota");
                if (ota != null) {
                    int otaCode = ota.optInt("version_code", 0);
                    String otaName = ota.optString("version_name", "");
                    String apkUrl = ota.optString("apk_url", "").trim();
                    String notas = ota.optString("notas", "").trim();
                    prefs.setOtaInfo(otaCode, otaName, apkUrl, notas);
                    if (otaCode > ver && !apkUrl.isEmpty()) {
                        otaNote = " · Nueva v" + otaName + " disponible";
                        if (!manual) {
                            final String aviso = "Actualización v" + otaName + " disponible en Ajustes";
                            main.post(() -> Toast.makeText(app, aviso, Toast.LENGTH_LONG).show());
                        }
                    }
                }

                final boolean refreshTheme = uiChanged;
                final String summary = "Sincronizado (" + estado + ")"
                        + (packUpdated ? " · Pack v" + prefs.packVersion() + " aplicado" : "")
                        + otaNote;
                Log.i(TAG, summary);

                main.post(() -> {
                    if (refreshTheme && !activity.isFinishing()) {
                        activity.reloadPackAndTheme();
                    }
                    activity.refreshBanner();
                    if (cb != null) cb.onComplete(true, summary);
                });
            } catch (Exception e) {
                Log.w(TAG, "Error sincronizando con la nube, intentando GitHub Releases", e);
                int curVer = currentVersionCode(app);
                boolean ghOk = checkGithubReleaseFallback(prefs, curVer);
                final boolean foundUpdate = ghOk && prefs.otaAvailableCode() > curVer;
                final String msg = foundUpdate
                        ? "Nueva versión v" + prefs.otaAvailableName() + " disponible (GitHub)"
                        : "Error de red: " + e.getMessage();
                main.post(() -> {
                    activity.refreshBanner();
                    if (cb != null) cb.onComplete(foundUpdate, msg);
                });
            } finally {
                syncing = false;
            }
        }).start();
    }

    /** Consulta GitHub Releases directamente si Google Sheets no responde o no tiene la última versión. */
    static boolean checkGithubReleaseFallback(LauncherPrefs prefs, int curCode) {
        try {
            String raw = httpGetString(GITHUB_LATEST_API, 12000);
            JSONObject rel = new JSONObject(raw);
            String tag = rel.optString("tag_name", "").replaceFirst("^[vV]", "");
            if (tag.isEmpty()) return false;
            String body = rel.optString("body", "").trim();
            org.json.JSONArray assets = rel.optJSONArray("assets");
            String apkUrl = "";
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.getJSONObject(i);
                    String name = a.optString("name", "").toLowerCase(Locale.ROOT);
                    if (name.endsWith(".apk") && (name.contains("kazevelos") || name.contains("launcher"))) {
                        apkUrl = a.optString("browser_download_url", "");
                        break;
                    }
                    if (apkUrl.isEmpty() && name.endsWith(".apk") && !name.contains("air") && !name.contains("remote")) {
                        apkUrl = a.optString("browser_download_url", "");
                    }
                }
            }
            if (apkUrl.isEmpty()) return false;
            // Si la hoja no reportó versión o el tag es distinto, lo usamos con code = curCode + 1 cuando cambia el nombre
            int guessedCode = parseVersionCodeFromTag(tag, curCode);
            if (guessedCode > prefs.otaAvailableCode()) {
                prefs.setOtaInfo(guessedCode, tag, apkUrl, body);
                return true;
            }
            return false;
        } catch (Exception ex) {
            Log.w(TAG, "GitHub fallback fallo: " + ex.getMessage());
            return false;
        }
    }

    private static int parseVersionCodeFromTag(String tag, int curCode) {
        try {
            String[] parts = tag.split("[^0-9]+");
            if (parts.length >= 1 && !parts[0].isEmpty()) {
                int major = Integer.parseInt(parts[0]);
                int minor = (parts.length >= 2 && !parts[1].isEmpty()) ? Integer.parseInt(parts[1]) : 0;
                int score = major * 10 + minor;
                return Math.max(score, curCode);
            }
        } catch (Exception ignored) { }
        return curCode;
    }

    static void addOtaListener(OtaProgressListener l) {
        if (l != null && !otaListeners.contains(l)) otaListeners.add(l);
    }

    static void removeOtaListener(OtaProgressListener l) {
        if (l != null) otaListeners.remove(l);
    }

    static OtaProgress currentOtaProgress() {
        OtaProgress p = currentOta;
        if (p.state == OTA_READY && (p.readyFile == null || !p.readyFile.isFile())) {
            p = OtaProgress.idle();
            currentOta = p;
        }
        return p;
    }

    static boolean isOtaDownloading() {
        int st = currentOta.state;
        return st == OTA_CONNECTING || st == OTA_DOWNLOADING;
    }

    static boolean isOtaReadyFor(Context ctx) {
        OtaProgress p = currentOtaProgress();
        return p.state == OTA_READY
                && p.readyFile != null
                && p.readyFile.isFile()
                && p.versionCode > currentVersionCode(ctx);
    }

    static void cancelOtaDownload() {
        if (isOtaDownloading()) {
            otaCancelRequested = true;
        } else {
            publishOtaProgress(OtaProgress.idle(), true);
        }
    }

    static boolean launchOtaInstaller(WebHomeActivity activity, File apkFile) {
        if (activity == null || apkFile == null || !apkFile.isFile()) return false;
        try {
            Uri contentUri = ApkFileProvider.uriForOtaFile(apkFile.getName());
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(contentUri, "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(install);
            return true;
        } catch (Exception ex) {
            Log.e(TAG, "No se pudo abrir el instalador", ex);
            Toast.makeText(activity, "Error al abrir instalador: " + ex.getMessage(), Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private static void publishOtaProgress(final OtaProgress p, final boolean refreshBanner) {
        currentOta = p;
        MAIN_HANDLER.post(() -> {
            for (OtaProgressListener l : otaListeners) {
                try {
                    l.onOtaProgress(p);
                } catch (Exception ignored) { }
            }
            if (refreshBanner) {
                WebHomeActivity act = otaBannerActivityRef.get();
                if (act != null && !act.isFinishing()) {
                    act.refreshBanner();
                }
            }
        });
    }

    /** Abre el diálogo de progreso OTA e inicia (o continúa) la descarga con barra en vivo. */
    static void downloadAndInstallOta(final WebHomeActivity activity, final LauncherPrefs prefs,
                                      final SyncCallback cb) {
        if (activity == null || activity.isFinishing()) return;
        otaBannerActivityRef = new WeakReference<>(activity);
        MAIN_HANDLER.post(() -> OtaProgressDialog.show(activity, prefs, cb));
    }

    /** Inicia la descarga OTA reportando bytes, porcentaje, velocidad y ETA. */
    static void startOtaDownload(final WebHomeActivity activity, final LauncherPrefs prefs,
                                 final SyncCallback cb) {
        if (activity != null) otaBannerActivityRef = new WeakReference<>(activity);
        final String apkUrl = prefs.otaApkUrl();
        final String verName = prefs.otaAvailableName();
        final int otaCode = prefs.otaAvailableCode();
        final String notes = prefs.otaNotes();

        if (apkUrl.isEmpty()) {
            OtaProgress err = new OtaProgress(OTA_ERROR, otaCode, verName, notes,
                    0, -1, 0, -1, "No hay URL de actualización configurada.", null);
            publishOtaProgress(err, true);
            if (cb != null) MAIN_HANDLER.post(() -> cb.onComplete(false, err.errorMessage));
            return;
        }

        if (isOtaDownloading()) {
            publishOtaProgress(currentOta, false);
            return;
        }

        OtaProgress existing = currentOtaProgress();
        if (existing.state == OTA_READY && existing.versionCode == otaCode
                && existing.readyFile != null && existing.readyFile.isFile()) {
            publishOtaProgress(existing, true);
            if (cb != null) MAIN_HANDLER.post(() -> cb.onComplete(true, "v" + verName + " lista para instalar"));
            return;
        }

        otaCancelRequested = false;
        publishOtaProgress(new OtaProgress(OTA_CONNECTING, otaCode, verName, notes,
                0, -1, 0, -1, "", null), true);

        new Thread(() -> {
            File partFile = null;
            HttpURLConnection conn = null;
            try {
                File dir = otaDir();
                if (!dir.isDirectory() && !dir.mkdirs()) {
                    throw new Exception("No se pudo crear carpeta OTA");
                }
                String apkName = "kazevel_v" + otaCode + ".apk";
                File apkFile = new File(dir, apkName);
                partFile = new File(dir, apkName + ".part");
                File[] oldFiles = dir.listFiles();
                if (oldFiles != null) {
                    for (File old : oldFiles) {
                        String nm = old.getName().toLowerCase(Locale.ROOT);
                        if (nm.endsWith(".apk") || nm.endsWith(".part")) {
                            //noinspection ResultOfMethodCallIgnored
                            old.delete();
                        }
                    }
                }

                conn = openFollowingRedirects(apkUrl, 90000);
                long totalBytes = parseContentLength(conn);

                publishOtaProgress(new OtaProgress(OTA_DOWNLOADING, otaCode, verName, notes,
                        0, totalBytes, 0, -1, "", null), true);

                long downloaded = 0L;
                long sampleStartMs = System.currentTimeMillis();
                long sampleStartBytes = 0L;
                long smoothSpeedBps = 0L;
                long lastEmitMs = 0L;
                long lastBannerMs = 0L;

                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(partFile))) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (otaCancelRequested) {
                            throw new InterruptedException("Descarga cancelada");
                        }
                        out.write(buf, 0, n);
                        downloaded += n;

                        long now = System.currentTimeMillis();
                        long sampleElapsed = now - sampleStartMs;
                        if (sampleElapsed >= 350L) {
                            long instBps = ((downloaded - sampleStartBytes) * 1000L) / sampleElapsed;
                            smoothSpeedBps = smoothSpeedBps == 0L
                                    ? instBps
                                    : (long) (smoothSpeedBps * 0.65 + instBps * 0.35);
                            sampleStartMs = now;
                            sampleStartBytes = downloaded;
                        }

                        if (now - lastEmitMs >= 250L || (totalBytes > 0L && downloaded >= totalBytes)) {
                            long eta = (totalBytes > downloaded && smoothSpeedBps > 0L)
                                    ? Math.max(1L, (totalBytes - downloaded) / smoothSpeedBps)
                                    : -1L;
                            boolean refreshBanner = (now - lastBannerMs >= 500L)
                                    || (totalBytes > 0L && downloaded >= totalBytes);
                            publishOtaProgress(new OtaProgress(OTA_DOWNLOADING, otaCode, verName, notes,
                                    downloaded, totalBytes, smoothSpeedBps, eta, "", null), refreshBanner);
                            lastEmitMs = now;
                            if (refreshBanner) lastBannerMs = now;
                        }
                    }
                    out.flush();
                }

                if (otaCancelRequested) {
                    throw new InterruptedException("Descarga cancelada");
                }
                if (!partFile.isFile() || partFile.length() < 100000L) {
                    throw new Exception("Descarga incompleta del paquete APK");
                }
                if (apkFile.exists()) //noinspection ResultOfMethodCallIgnored
                    apkFile.delete();
                if (!partFile.renameTo(apkFile)) {
                    throw new Exception("No se pudo guardar el paquete APK descargado");
                }

                long finalSize = apkFile.length();
                Log.i(TAG, "APK OTA descargado (" + finalSize + " bytes): " + apkFile.getAbsolutePath());

                OtaProgress ready = new OtaProgress(OTA_READY, otaCode, verName, notes,
                        finalSize, finalSize, smoothSpeedBps, 0L, "", apkFile);
                publishOtaProgress(ready, true);
                if (cb != null) {
                    MAIN_HANDLER.post(() -> cb.onComplete(true, "v" + verName + " lista para instalar"));
                }
            } catch (InterruptedException cancelEx) {
                if (partFile != null && partFile.exists()) //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                publishOtaProgress(OtaProgress.idle(), true);
                if (cb != null) MAIN_HANDLER.post(() -> cb.onComplete(false, "Descarga cancelada"));
            } catch (Exception e) {
                if (partFile != null && partFile.exists()) //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                Log.w(TAG, "Fallo descarga OTA", e);
                final String msg = "Fallo al descargar: " + (e.getMessage() != null ? e.getMessage() : "Error de red");
                publishOtaProgress(new OtaProgress(OTA_ERROR, otaCode, verName, notes,
                        0, -1, 0, -1, msg, null), true);
                if (cb != null) MAIN_HANDLER.post(() -> cb.onComplete(false, msg));
            } finally {
                if (conn != null) conn.disconnect();
                otaCancelRequested = false;
            }
        }).start();
    }

    private static long parseContentLength(HttpURLConnection conn) {
        try {
            String h = conn.getHeaderField("Content-Length");
            if (h != null && !h.trim().isEmpty()) {
                long v = Long.parseLong(h.trim());
                if (v > 0L) return v;
            }
        } catch (Exception ignored) { }
        try {
            int c = conn.getContentLength();
            if (c > 0) return c;
        } catch (Exception ignored) { }
        return -1L;
    }

    static String formatBytes(long bytes) {
        if (bytes < 0L) return "?";
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.0f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
    }

    static String formatSpeed(long bps) {
        if (bps <= 0L) return "";
        if (bps < 1024L * 1024L) return String.format(Locale.US, "%.0f KB/s", bps / 1024.0);
        return String.format(Locale.US, "%.2f MB/s", bps / (1024.0 * 1024.0));
    }

    static String formatEta(long sec) {
        if (sec < 0L) return "Calculando tiempo…";
        if (sec == 0L) return "Casi listo…";
        if (sec < 60L) return "Falta ~" + sec + " s";
        long min = sec / 60L;
        long rem = sec % 60L;
        return "Falta ~" + min + " min " + rem + " s";
    }

    /** Busca archivos .zip de packs en Descargas, memoria interna y pendrives USB. */
    static List<File> findAvailableZipPacks() {
        List<File> found = new ArrayList<>();
        List<File> roots = new ArrayList<>();
        File ext = Environment.getExternalStorageDirectory();
        roots.add(new File(ext, "Download"));
        roots.add(new File(ext, "KazevelOS"));
        roots.add(ext);

        File storage = new File("/storage");
        File[] mounts = storage.listFiles();
        if (mounts != null) {
            for (File m : mounts) {
                String n = m.getName();
                if ("emulated".equals(n) || "self".equals(n)) continue;
                roots.add(m);
                roots.add(new File(m, "KazevelOS"));
            }
        }

        for (File dir : roots) {
            if (dir == null || !dir.isDirectory()) continue;
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
                    boolean dup = false;
                    for (File existing : found) {
                        if (existing.getAbsolutePath().equals(f.getAbsolutePath())) {
                            dup = true;
                            break;
                        }
                    }
                    if (!dup) found.add(f);
                }
            }
        }
        return found;
    }

    /** Descomprime un archivo .zip local en /sdcard/CarLauncher/pack/ y aplica car.json si existe. */
    static boolean importLocalZip(File zipFile, LauncherPrefs prefs) {
        if (!extractZipToPack(zipFile)) return false;
        applyPackJsonIfPresent(prefs);
        if (prefs.packVersion() <= 0) prefs.setPackVersion(1);
        return true;
    }

    private static boolean extractZipToPack(File zipFile) {
        File dest = packDir();
        deleteRecursive(dest);
        if (!dest.mkdirs()) return false;

        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zipFile)))) {
            String canonicalDest = dest.getCanonicalPath() + File.separator;
            ZipEntry entry;
            byte[] buf = new byte[8192];
            int count = 0;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                // Aplanar subcarpetas si el ZIP traia una carpeta raiz (ej. corsa_pack/fondo_dia.jpg)
                String entryName = new File(entry.getName()).getName();
                if (entryName.isEmpty() || entryName.startsWith(".")) continue;

                File outFile = new File(dest, entryName);
                if (!outFile.getCanonicalPath().startsWith(canonicalDest)) continue;

                try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(outFile))) {
                    int n;
                    while ((n = zis.read(buf)) > 0) bos.write(buf, 0, n);
                }
                count++;
            }
            return count > 0;
        } catch (Exception e) {
            Log.w(TAG, "Error descomprimiendo pack ZIP", e);
            return false;
        }
    }

    private static void applyPackJsonIfPresent(LauncherPrefs prefs) {
        File cfgFile = new File(packDir(), "car.json");
        if (!cfgFile.isFile()) return;
        try (FileInputStream fis = new FileInputStream(cfgFile)) {
            byte[] raw = new byte[(int) cfgFile.length()];
            int read = fis.read(raw);
            if (read <= 0) return;
            JSONObject obj = new JSONObject(new String(raw, 0, read, StandardCharsets.UTF_8));
            double tank = obj.optDouble("tanque_litros", -1);
            if (tank > 5 && tank <= 200) prefs.setTankCapacity((float) tank);
            String c1 = obj.optString("conductor_1", "").trim();
            String c2 = obj.optString("conductor_2", "").trim();
            if (!c1.isEmpty()) prefs.setDriverName(0, c1);
            if (!c2.isEmpty()) prefs.setDriverName(1, c2);
        } catch (Exception e) {
            Log.w(TAG, "car.json invalido", e);
        }
    }

    // ---------- Utilidades HTTP con soporte de redirecciones 301/302/307/308 ----------

    private static HttpURLConnection openFollowingRedirects(String urlStr, int timeoutMs) throws Exception {
        String current = urlStr;
        for (int hops = 0; hops < 6; hops++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 7.1.2) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36");
            conn.setRequestProperty("Accept", "application/json, text/plain, */*");
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.isEmpty()) throw new Exception("Redireccion vacia");
                current = new URL(new URL(current), loc).toString();
                continue;
            }
            if (code >= 200 && code < 300) return conn;
            conn.disconnect();
            throw new Exception("HTTP " + code);
        }
        throw new Exception("Demasiadas redirecciones");
    }

    static String httpGetString(String urlStr, int timeoutMs) throws Exception {
        HttpURLConnection conn = openFollowingRedirects(urlStr, timeoutMs);
        try (InputStream in = new BufferedInputStream(conn.getInputStream());
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            conn.disconnect();
        }
    }

    private static boolean downloadBinary(String urlStr, File target, int timeoutMs) {
        try {
            File parent = target.getParentFile();
            if (parent != null && !parent.isDirectory()) //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            HttpURLConnection conn = openFollowingRedirects(urlStr, timeoutMs);
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(target))) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return true;
            } finally {
                conn.disconnect();
            }
        } catch (Exception e) {
            Log.w(TAG, "Error descargando archivo: " + urlStr, e);
            return false;
        }
    }
}
