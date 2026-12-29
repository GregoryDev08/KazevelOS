package com.gresoft.carlauncher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.util.Size;

import java.util.Locale;

/**
 * Motor multiventana modular inspirado en StradaOS (MapWin / HaloWin):
 * - En Android 9+ (API 28+) con soporte de ventanas libres (freeform), permite abrir hasta 2 apps
 *   directamente sobre los huecos de las tarjetas (p. ej. Waze en slot 0).
 * - En Android 7/8 (API 24-27, como radios MT8227L con API 27 real), reporta correctamente que
 *   freeform ocultaria al launcher y habilita pantalla dividida nativa (Split-Screen) o fallback
 *   limpio a pantalla completa.
 * - No usa APIs ocultas ni root: usa ActivityOptions.setLaunchBounds + android.activity.windowingMode
 *   y ActivityManager.addAppTask (TaskMarkActivity) para aprender los task IDs.
 */
final class FreeformHost {

    private static final String TAG = "GreSoftMultiWin";
    /** Margen táctil alrededor de la ventana libre (Android captura ~30 dp fuera para redimensionar). */
    static final int AIR_DP = 34;

    static final int MODE_AUTO = 0;
    static final int MODE_OFF = 1;
    static final int MODE_FORCE_FREEFORM = 2;

    static final int FORM_FREE = 0;    // windowingMode = 5 (estándar Android)
    static final int FORM_HUAWEI = 1;  // windowingMode = 102
    static final int FORM_ZOOM = 2;    // windowingMode = 100 (Oppo/Realme/OnePlus)
    static final int FORM_BOUNDS = 3;  // solo setLaunchBounds

    static final int CAP_FREEFORM = 2;
    static final int CAP_SPLIT = 1;
    static final int CAP_FULLSCREEN = 0;

    static boolean hasSystemFreeformFeature(Context c) {
        try {
            return c.getPackageManager().hasSystemFeature("android.software.freeform_window_management");
        } catch (Throwable e) {
            return false;
        }
    }

    static int globalInt(Context c, String key) {
        try {
            return Settings.Global.getInt(c.getContentResolver(), key, -1);
        } catch (Throwable e) {
            return -1;
        }
    }

    static boolean isFreeformCapable(Context c) {
        return Build.VERSION.SDK_INT >= 28
                && (hasSystemFreeformFeature(c) || globalInt(c, "enable_freeform_support") == 1);
    }

    static boolean isSplitCapable() {
        return Build.VERSION.SDK_INT >= 24 && NavAccessibilityService.isRunning();
    }

    static int effectiveCapability(Context c, int userMode) {
        if (userMode == MODE_OFF) return CAP_FULLSCREEN;
        if (userMode == MODE_FORCE_FREEFORM && Build.VERSION.SDK_INT >= 24) return CAP_FREEFORM;
        if (isFreeformCapable(c)) return CAP_FREEFORM;
        if (Build.VERSION.SDK_INT >= 24) return CAP_SPLIT;
        return CAP_FULLSCREEN;
    }

    static String capabilitySummary(Context c, int userMode) {
        int sdk = Build.VERSION.SDK_INT;
        String rel = Build.VERSION.RELEASE;
        boolean ff = isFreeformCapable(c);
        boolean split = Build.VERSION.SDK_INT >= 24;
        String modeName = userMode == MODE_OFF ? "Desactivado"
                : userMode == MODE_FORCE_FREEFORM ? "Forzado (experimental)" : "Automático";
        return String.format(Locale.US,
                "SDK real: API %d (reporta Android %s) · Freeform: %s · Split-Screen: %s · Modo: %s",
                sdk, rel,
                ff ? "Soportado" : (sdk < 28 ? "Requiere API 28+ (Android 9)" : "No habilitado en sistema"),
                split ? (NavAccessibilityService.isRunning() ? "Listo" : "Activa Accesibilidad") : "No",
                modeName);
    }

    static int preferredForm() {
        String brand = (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(Locale.US);
        if (brand.contains("huawei") || brand.contains("honor")) return FORM_HUAWEI;
        if (brand.contains("oppo") || brand.contains("realme") || brand.contains("oneplus")) return FORM_ZOOM;
        return FORM_FREE;
    }

    private static boolean floatsAlwaysOnTop() {
        String brand = (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(Locale.US);
        return brand.matches(".*(samsung|xiaomi|redmi|poco|oppo|realme|oneplus|vivo|iqoo|huawei|honor|tecno|infinix|nubia|meizu).*");
    }

    // ---------- Persistencia de task IDs aprendidos ----------

    private static SharedPreferences store(Context c) {
        SharedPreferences p = c.getSharedPreferences("freeform_host", Context.MODE_PRIVATE);
        int boot = globalInt(c, "boot_count");
        if (p.getInt("boot", -2) != boot || p.getInt("v", 0) != 1) {
            p.edit().clear().putInt("boot", boot).putInt("v", 1).apply();
        }
        return p;
    }

    static String savedTasks(Context c, String pkg) {
        return pkg == null ? "" : store(c).getString(pkg, "");
    }

    static boolean hasKnownTask(Context c, String pkg) {
        return !savedTasks(c, pkg).isEmpty();
    }

    private static int markTask(Activity a) {
        try {
            ActivityManager am = (ActivityManager) a.getSystemService(Context.ACTIVITY_SERVICE);
            Size z = am.getAppTaskThumbnailSize();
            Intent i = new Intent(Intent.ACTION_VIEW)
                    .setClass(a, TaskMarkActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
            Bitmap bmp = Bitmap.createBitmap(
                    Math.max(1, z.getWidth()), Math.max(1, z.getHeight()), Bitmap.Config.ARGB_8888);
            int id = am.addAppTask(a, i, null, bmp);
            for (ActivityManager.AppTask t : am.getAppTasks()) {
                ActivityManager.RecentTaskInfo ti = t.getTaskInfo();
                if (ti != null && ti.persistentId == id && id != a.getTaskId()) {
                    t.finishAndRemoveTask();
                }
            }
            return id;
        } catch (Throwable e) {
            Log.w(TAG, "markTask fallo: " + e.getMessage());
            return -1;
        }
    }

    private static int learnTask(Activity a, String pkg, int before) {
        int after = markTask(a);
        if (before <= 0 || after <= before || after > before + 4) return -1;
        if (after == before + 1) return 0;
        StringBuilder s = new StringBuilder().append(before + 1).append('-').append(after - 1);
        int n = 1;
        for (String r : savedTasks(a, pkg).split(",")) {
            if (!r.isEmpty() && n++ < 6) s.append(',').append(r);
        }
        store(a).edit().putString(pkg, s.toString()).apply();
        return 1;
    }

    private static void applyToKnownTasks(Context c, String pkg, Bundle b) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        for (String r : savedTasks(c, pkg).split(",")) {
            int dash = r.indexOf('-');
            if (dash <= 0) continue;
            int from = Integer.parseInt(r.substring(0, dash));
            int to = Integer.parseInt(r.substring(dash + 1));
            for (int t = from; t <= to; t++) {
                try {
                    am.moveTaskToFront(t, ActivityManager.MOVE_TASK_NO_USER_ACTION, b);
                } catch (Throwable ignored) { }
            }
        }
    }

    static Bundle buildOptions(int form, Rect bounds) {
        ActivityOptions opts = ActivityOptions.makeBasic();
        opts.setLaunchBounds(bounds);
        Bundle b = opts.toBundle();
        if (b == null) b = new Bundle();
        if (form == FORM_BOUNDS) return b;
        int mode = (form == FORM_HUAWEI) ? 102 : (form == FORM_ZOOM) ? 100 : 5;
        b.putInt("android.activity.windowingMode", mode);
        return b;
    }

    // ---------- Instancia de orquestación para hasta 2 slots ----------

    interface HostCallbacks {
        Rect getSlotBoundsOnScreen(int slot);
        String getSlotPackage(int slot);
        boolean canShowWindows();
        void onSlotFallbackFullscreen(int slot, String pkg);
    }

    private final Activity activity;
    private final HostCallbacks callbacks;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final boolean[] shown = {false, false};
    private final String[] activePkg = {null, null};
    private final Rect[] activeBounds = {null, null};
    private boolean dead;

    FreeformHost(Activity a, HostCallbacks cb) {
        this.activity = a;
        this.callbacks = cb;
    }

    boolean isSlotShown(int slot) {
        return slot >= 0 && slot < 2 && shown[slot];
    }

    boolean isFreeformEnabledForSession() {
        int mode = new LauncherPrefs(activity).freeformMode();
        return effectiveCapability(activity, mode) == CAP_FREEFORM;
    }

    /** Intenta abrir o reubicar la app del slot en su rectángulo de pantalla. */
    boolean showSlot(final int slot) {
        if (dead || slot < 0 || slot > 1) return false;
        final String pkg = callbacks.getSlotPackage(slot);
        final Rect bounds = callbacks.getSlotBoundsOnScreen(slot);
        if (pkg == null || pkg.isEmpty() || bounds == null || bounds.width() < 120 || bounds.height() < 120) {
            return false;
        }
        if (!isFreeformEnabledForSession()) {
            openFullscreen(activity, pkg);
            return false;
        }
        if (!callbacks.canShowWindows()) return false;

        final int form = preferredForm();
        final boolean first = !pkg.equals(activePkg[slot]) || !hasKnownTask(activity, pkg);
        final int before = first ? markTask(activity) : -1;

        try {
            Intent i = activity.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            Bundle opts = buildOptions(form, bounds);
            if (!first && hasKnownTask(activity, pkg)) {
                applyToKnownTasks(activity, pkg, opts);
            } else {
                activity.startActivity(i, opts);
            }
            activePkg[slot] = pkg;
            activeBounds[slot] = new Rect(bounds);
            shown[slot] = true;

            if (first) {
                handler.postDelayed(() -> {
                    if (dead) return;
                    int learned = learnTask(activity, pkg, before);
                    Log.i(TAG, "slot=" + slot + " pkg=" + pkg + " learn=" + learned + " tasks=" + savedTasks(activity, pkg));
                    if (learned > 0 && shown[slot] && activeBounds[slot] != null) {
                        applyToKnownTasks(activity, pkg, buildOptions(form, activeBounds[slot]));
                    }
                }, 1200L);
            }
            return true;
        } catch (Throwable e) {
            Log.w(TAG, "showSlot fallo: " + e.getMessage());
            shown[slot] = false;
            callbacks.onSlotFallbackFullscreen(slot, pkg);
            openFullscreen(activity, pkg);
            return false;
        }
    }

    /** Esconde todas las ventanas libres (obligatorio antes de abrir diálogos propios). */
    void hideAll() {
        boolean hadAny = shown[0] || shown[1];
        if (!hadAny) return;
        try {
            if (floatsAlwaysOnTop()) {
                Point sz = new Point();
                activity.getWindowManager().getDefaultDisplay().getRealSize(sz);
                Bundle full = buildOptions(FORM_FREE, new Rect(0, 0, sz.x, sz.y));
                full.putInt("android.activity.windowingMode", 1);
                for (int s = 0; s < 2; s++) {
                    if (shown[s] && activePkg[s] != null && hasKnownTask(activity, activePkg[s])) {
                        applyToKnownTasks(activity, activePkg[s], full);
                    }
                }
            }
            ActivityManager am = (ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE);
            am.moveTaskToFront(activity.getTaskId(), ActivityManager.MOVE_TASK_NO_USER_ACTION);
        } catch (Throwable ignored) { }
        shown[0] = false;
        shown[1] = false;
    }

    /** Abre la app en pantalla dividida junto con el launcher (útil en Android 7/8 como 8227L). */
    static boolean openInSplitScreen(Activity a, String pkg) {
        if (!NavAccessibilityService.isRunning()) {
            return false;
        }
        if (pkg == null || pkg.isEmpty()) return false;
        openFullscreen(a, pkg);
        new Handler(Looper.getMainLooper()).postDelayed(NavAccessibilityService::splitScreen, 450L);
        return true;
    }

    static boolean openFullscreen(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        try {
            PackageManager pm = c.getPackageManager();
            Intent i = pm.getLaunchIntentForPackage(pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    void destroy() {
        dead = true;
        hideAll();
        handler.removeCallbacksAndMessages(null);
    }
}
