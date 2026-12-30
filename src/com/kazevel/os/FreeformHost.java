package com.kazevel.os;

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
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.util.Size;

import java.util.Locale;

/**
 * Motor multiventana robusto que combina las mejores técnicas verificadas de StradaOS (MapWin/HaloWin)
 * y LiteDash (AppWindow):
 *   - Soporta hasta 2 ventanas libres simultáneas (slot 0 = mapa/app principal, slot 1 = app 2).
 *   - TaskMarkActivity sin excludeFromRecents para que addAppTask funcione en Android 10+.
 *   - Detecta por fabricante windowingMode (estándar=5, Huawei/Honor=102, Oppo/Realme/OnePlus=100).
 *   - Al esconder en Android 10–14 (marcas con ventanas siempre encima), usa corner() o full()
 *     y cover() con REORDER_TO_FRONT para cubrir sin parpadeos.
 *   - Recuerda apps que abren a pantalla completa tras 2 intentos seguidos (FAILS_TO_KEEP) para
 *     no tapar el inicio en cada arranque; ofrece clearFailures() desde Ajustes.
 *   - Maneja onHomePressed(), onHostStart(), onHostStop(), onHostTopChanged() y syncBounds().
 *   - En Android 7/8 (API 24–27) informa que freeform no es seguro y usa Split-Screen (si Accesibilidad
 *     está activa en edición Full) o apertura normal en pantalla completa.
 */
final class FreeformHost {

    private static final String TAG = "KazevelMultiWin";
    /** Margen táctil de Android alrededor de una ventana libre (~30 dp). */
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

    private static final int WINDOWING_FULLSCREEN = 1;
    private static final int FAILS_TO_KEEP = 2;
    private static final long OPEN_LEARN_MS = 1_300L;
    private static final long SETTLE_MS = 450L;
    private static final long AGAIN_MS = 220L;
    private static final long HOME_BLOCK_MS = 5_500L;
    private static final long PROVED_MS = 12_000L;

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

    static boolean isSplitCapable(Context c) {
        return Build.VERSION.SDK_INT >= 24
                && EditionCapabilities.hasAccessibility(c)
                && NavAccessibilityService.isRunning();
    }

    static boolean isSplitCapable() {
        return Build.VERSION.SDK_INT >= 24 && NavAccessibilityService.isRunning();
    }

    static int effectiveCapability(Context c, int userMode) {
        if (userMode == MODE_OFF) return CAP_FULLSCREEN;
        if (userMode == MODE_FORCE_FREEFORM && Build.VERSION.SDK_INT >= 24) return CAP_FREEFORM;
        if (isFreeformCapable(c)) return CAP_FREEFORM;
        if (Build.VERSION.SDK_INT >= 24 && EditionCapabilities.hasAccessibility(c)) return CAP_SPLIT;
        return CAP_FULLSCREEN;
    }

    static String capabilitySummary(Context c, int userMode) {
        int sdk = Build.VERSION.SDK_INT;
        String rel = Build.VERSION.RELEASE;
        boolean ff = isFreeformCapable(c);
        boolean accDeclared = EditionCapabilities.hasAccessibility(c);
        String splitTxt = sdk < 24 ? "No"
                : !accDeclared ? "Solo edición Full"
                : NavAccessibilityService.isRunning() ? "Listo" : "Activa Accesibilidad";
        String modeName = userMode == MODE_OFF ? "Desactivado"
                : userMode == MODE_FORCE_FREEFORM ? "Forzado (experimental)" : "Automático";
        return String.format(Locale.US,
                "SDK real: API %d (Android %s) · Freeform: %s · Split-Screen: %s · Modo: %s",
                sdk, rel,
                ff ? "Soportado" : (sdk < 28 ? "Requiere API 28+ (Android 9)" : "Desactivado en sistema"),
                splitTxt,
                modeName);
    }

    static int preferredForm(Context c) {
        String brand = (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(Locale.US);
        if (!hasSystemFreeformFeature(c) && (brand.contains("huawei") || brand.contains("honor"))) {
            return FORM_HUAWEI;
        }
        if (brand.contains("oppo") || brand.contains("realme") || brand.contains("oneplus")) {
            return FORM_ZOOM;
        }
        return FORM_FREE;
    }

    private static boolean floatsAlwaysOnTop() {
        String brand = (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(Locale.US);
        return brand.matches(".*(samsung|xiaomi|redmi|poco|oppo|realme|oneplus|vivo|iqoo|huawei|honor|tecno|infinix|nubia|meizu).*");
    }

    private static boolean cornerHidePreferred() {
        int sdk = Build.VERSION.SDK_INT;
        if (sdk < 29 || sdk >= 35) return false;
        String brand = (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(Locale.US);
        return brand.matches(".*(huawei|honor).*") || !floatsAlwaysOnTop();
    }

    // ---------- Persistencia de task IDs aprendidos y apps que fallaron ----------

    private static SharedPreferences store(Context c) {
        SharedPreferences p = c.getSharedPreferences("freeform_host", Context.MODE_PRIVATE);
        int boot = globalInt(c, "boot_count");
        if (p.getInt("boot", -2) != boot || p.getInt("v", 0) != 2) {
            // Conserva solo el registro de fallos persistentes si cambió el boot_count
            SharedPreferences.Editor ed = p.edit();
            for (String k : p.getAll().keySet()) {
                if (!k.startsWith("fail:")) ed.remove(k);
            }
            ed.putInt("boot", boot).putInt("v", 2).apply();
        }
        return p;
    }

    static void clearFailures(Context c) {
        SharedPreferences p = store(c);
        SharedPreferences.Editor ed = p.edit();
        for (String k : p.getAll().keySet()) {
            if (k.startsWith("fail:")) ed.remove(k);
        }
        ed.apply();
    }

    static void clearFailureFor(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        store(c).edit().remove("fail:" + pkg).apply();
    }

    static boolean keepsFailing(Context c, String pkg) {
        return pkg != null && store(c).getInt("fail:" + pkg, 0) >= FAILS_TO_KEEP;
    }

    private static void recordFailure(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        SharedPreferences p = store(c);
        p.edit().putInt("fail:" + pkg, p.getInt("fail:" + pkg, 0) + 1).apply();
    }

    private static void recordSuccess(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        SharedPreferences p = store(c);
        if (p.contains("fail:" + pkg)) p.edit().remove("fail:" + pkg).apply();
    }

    static String savedTasks(Context c, String pkg) {
        return pkg == null ? "" : store(c).getString("t:" + pkg, "");
    }

    static boolean hasKnownTask(Context c, String pkg) {
        return !savedTasks(c, pkg).isEmpty();
    }

    private static void forgetTask(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        store(c).edit().remove("t:" + pkg).apply();
    }

    private static int markTask(Activity a) {
        try {
            ActivityManager am = (ActivityManager) a.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return -1;
            Size z = am.getAppTaskThumbnailSize();
            Intent i = new Intent(Intent.ACTION_VIEW)
                    .setClass(a, TaskMarkActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
            Bitmap bmp = Bitmap.createBitmap(
                    Math.max(1, z.getWidth()), Math.max(1, z.getHeight()), Bitmap.Config.ALPHA_8);
            int id = am.addAppTask(a, i, null, bmp);
            for (ActivityManager.AppTask t : am.getAppTasks()) {
                ActivityManager.RecentTaskInfo ti = t.getTaskInfo();
                if (ti == null) continue;
                int tid = (Build.VERSION.SDK_INT >= 29) ? ti.taskId : ti.persistentId;
                if ((tid == id || ti.persistentId == id) && tid != a.getTaskId()) {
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
        store(a).edit().putString("t:" + pkg, s.toString()).apply();
        return 1;
    }

    private static void applyToKnownTasks(Context c, String pkg, Bundle b) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return;
        for (String r : savedTasks(c, pkg).split(",")) {
            int dash = r.indexOf('-');
            if (dash <= 0) continue;
            try {
                int from = Integer.parseInt(r.substring(0, dash));
                int to = Integer.parseInt(r.substring(dash + 1));
                for (int t = from; t <= to; t++) {
                    try {
                        am.moveTaskToFront(t, ActivityManager.MOVE_TASK_NO_USER_ACTION, b);
                    } catch (Throwable ignored) { }
                }
            } catch (NumberFormatException ignored) { }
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

    private static void coverLauncher(Activity a) {
        try {
            ActivityManager am = (ActivityManager) a.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) am.moveTaskToFront(a.getTaskId(), ActivityManager.MOVE_TASK_NO_USER_ACTION);
        } catch (Throwable ignored) { }
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                Intent self = new Intent(a, a.getClass()).addFlags(
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                                | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                a.startActivity(self);
            } catch (Throwable ignored) { }
        }
    }

    @SuppressWarnings("deprecation")
    static Rect screenBounds(Activity a) {
        Point sz = new Point();
        a.getWindowManager().getDefaultDisplay().getRealSize(sz);
        return new Rect(0, 0, Math.max(1, sz.x), Math.max(1, sz.y));
    }

    private static boolean sameRect(Rect x, Rect y) {
        if (x == null || y == null) return false;
        return Math.abs(x.left - y.left)
                + Math.abs(x.top - y.top)
                + Math.abs(x.right - y.right)
                + Math.abs(x.bottom - y.bottom) < 10;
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
    private final boolean[] parkedCorner = {false, false};
    private final String[] activePkg = {null, null};
    private final Rect[] activeBounds = {null, null};
    private final long[] openedAt = {0L, 0L};
    private boolean hostStarted = true;
    private boolean hostTop = true;
    private boolean placing;
    private boolean dead;
    private long homeAt;
    private long otherLaunchAt;

    FreeformHost(Activity a, HostCallbacks cb) {
        this.activity = a;
        this.callbacks = cb;
    }

    boolean isSlotShown(int slot) {
        return slot >= 0 && slot < 2 && shown[slot];
    }

    boolean hasAnyShown() {
        return shown[0] || shown[1];
    }

    boolean isFreeformEnabledForSession() {
        int mode = new LauncherPrefs(activity).freeformMode();
        return effectiveCapability(activity, mode) == CAP_FREEFORM;
    }

    void onHostStart() {
        hostStarted = true;
    }

    void onHostTopChanged(boolean isTop) {
        hostTop = isTop;
    }

    void onHostStop() {
        hostStarted = false;
        if (!hasAnyShown()) return;
        long now = SystemClock.elapsedRealtime();
        boolean interactive = true;
        try {
            PowerManager pm = (PowerManager) activity.getSystemService(Context.POWER_SERVICE);
            if (pm != null) interactive = pm.isInteractive();
        } catch (Throwable ignored) { }

        // Si acabamos de abrir una ventana y tapó el inicio entero sin haber salido voluntariamente,
        // registramos el fallo para no repetir el bloqueo en el próximo arranque.
        for (int s = 0; s < 2; s++) {
            if (interactive && shown[s] && openedAt[s] > 0
                    && now - openedAt[s] < 5_000L
                    && otherLaunchAt < openedAt[s]
                    && homeAt < openedAt[s]) {
                String pkg = activePkg[s];
                Log.w(TAG, "App tapó el launcher (pantalla completa): " + pkg);
                recordFailure(activity, pkg);
                shown[s] = false;
                activeBounds[s] = null;
                if (pkg != null) callbacks.onSlotFallbackFullscreen(s, pkg);
            }
        }
        shown[0] = false;
        shown[1] = false;
        placing = false;
    }

    void onHomePressed() {
        homeAt = SystemClock.elapsedRealtime();
        if (!hasAnyShown()) return;
        handler.postDelayed(() -> {
            if (dead || !hasAnyShown() || placing) return;
            if (!callbacks.canShowWindows()) {
                hideAll();
                return;
            }
            syncBounds();
        }, 320L);
    }

    void onLeavingToOtherApp() {
        otherLaunchAt = SystemClock.elapsedRealtime();
        hideAll();
    }

    /** Reubica las ventanas que ya estén visibles si cambió la orientación o el tamaño de una tarjeta. */
    void syncBounds() {
        if (dead || !hostStarted || !callbacks.canShowWindows()) return;
        int form = preferredForm(activity);
        for (int s = 0; s < 2; s++) {
            if (!shown[s] || activePkg[s] == null) continue;
            Rect next = callbacks.getSlotBoundsOnScreen(s);
            if (next == null || next.width() < 120 || next.height() < 120) {
                hideSlot(s);
                continue;
            }
            if (!sameRect(next, activeBounds[s]) && hasKnownTask(activity, activePkg[s])) {
                applyToKnownTasks(activity, activePkg[s], buildOptions(form, next));
                activeBounds[s] = new Rect(next);
            }
        }
    }

    private boolean homeRecent() {
        return homeAt > 0 && SystemClock.elapsedRealtime() - homeAt < HOME_BLOCK_MS;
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
            otherLaunchAt = SystemClock.elapsedRealtime();
            openFullscreen(activity, pkg);
            return false;
        }
        if (!callbacks.canShowWindows() || !hostStarted) return false;

        // Si esta app ya falló varias veces seguidas abriendo a pantalla completa (y no se forzó),
        // ir directo a pantalla completa en vez de tapar el inicio con un flash.
        int userMode = new LauncherPrefs(activity).freeformMode();
        if (userMode != MODE_FORCE_FREEFORM && keepsFailing(activity, pkg)) {
            callbacks.onSlotFallbackFullscreen(slot, pkg);
            otherLaunchAt = SystemClock.elapsedRealtime();
            openFullscreen(activity, pkg);
            return false;
        }

        final int form = preferredForm(activity);
        final boolean first = !pkg.equals(activePkg[slot]) || !hasKnownTask(activity, pkg);
        final int before = first ? markTask(activity) : -1;

        try {
            Intent i = activity.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            Bundle opts = buildOptions(form, bounds);

            placing = true;
            if (!first && hasKnownTask(activity, pkg)) {
                applyToKnownTasks(activity, pkg, opts);
                if (Build.VERSION.SDK_INT < 34) {
                    handler.postDelayed(() -> {
                        if (!dead && shown[slot] && pkg.equals(activePkg[slot]) && activeBounds[slot] != null) {
                            applyToKnownTasks(activity, pkg, buildOptions(form, activeBounds[slot]));
                        }
                    }, AGAIN_MS);
                }
            } else {
                activity.startActivity(i, opts);
            }

            activePkg[slot] = pkg;
            activeBounds[slot] = new Rect(bounds);
            parkedCorner[slot] = false;
            shown[slot] = true;
            final long openToken = SystemClock.elapsedRealtime();
            openedAt[slot] = openToken;

            handler.postDelayed(() -> {
                if (dead) return;
                if (first) {
                    int learned = learnTask(activity, pkg, before);
                    Log.i(TAG, "slot=" + slot + " pkg=" + pkg + " learn=" + learned + " tasks=" + savedTasks(activity, pkg));
                    if (learned > 0 && shown[slot] && activeBounds[slot] != null) {
                        applyToKnownTasks(activity, pkg, buildOptions(form, activeBounds[slot]));
                    } else if (learned == 0 && !hasKnownTask(activity, pkg)) {
                        // La app ya estaba abierta fuera del launcher; no podemos controlar su ventana
                        Log.i(TAG, "App ya abierta externamente: " + pkg);
                    }
                }
                handler.postDelayed(() -> {
                    placing = false;
                    if (!dead && hostStarted && shown[slot] && hostTop && pkg.equals(activePkg[slot])) {
                        // El launcher sigue arriba sin nada encima -> ese taskId murió (cerrada con X)
                        forgetTask(activity, pkg);
                        shown[slot] = false;
                    }
                }, SETTLE_MS);
            }, first ? (homeRecent() ? OPEN_LEARN_MS + 1200L : OPEN_LEARN_MS) : AGAIN_MS);

            // Si permanece estable durante 12 s con el launcher vivo, limpiamos fallos previos
            handler.postDelayed(() -> {
                if (!dead && hostStarted && shown[slot] && pkg.equals(activePkg[slot]) && openedAt[slot] == openToken) {
                    recordSuccess(activity, pkg);
                }
            }, PROVED_MS);

            return true;
        } catch (Throwable e) {
            placing = false;
            Log.w(TAG, "showSlot fallo: " + e.getMessage());
            shown[slot] = false;
            recordFailure(activity, pkg);
            callbacks.onSlotFallbackFullscreen(slot, pkg);
            otherLaunchAt = SystemClock.elapsedRealtime();
            openFullscreen(activity, pkg);
            return false;
        }
    }

    void hideSlot(int slot) {
        if (slot < 0 || slot > 1 || !shown[slot]) return;
        String pkg = activePkg[slot];
        if (pkg != null && hasKnownTask(activity, pkg)) {
            hideTask(pkg, slot);
        }
        shown[slot] = false;
        coverLauncher(activity);
    }

    private void hideTask(String pkg, int slot) {
        try {
            if (cornerHidePreferred()) {
                Rect scr = screenBounds(activity);
                Rect corner = new Rect(scr.right - 1, scr.bottom - 1,
                        scr.right - 1 + Math.max(120, scr.width() / 2),
                        scr.bottom - 1 + Math.max(120, scr.height() / 2));
                applyToKnownTasks(activity, pkg, buildOptions(preferredForm(activity), corner));
                parkedCorner[slot] = true;
            } else if (floatsAlwaysOnTop()) {
                Rect scr = screenBounds(activity);
                Bundle full = buildOptions(FORM_FREE, scr);
                full.putInt("android.activity.windowingMode", WINDOWING_FULLSCREEN);
                applyToKnownTasks(activity, pkg, full);
                parkedCorner[slot] = false;
            }
        } catch (Throwable ignored) { }
    }

    /** Esconde todas las ventanas libres (obligatorio antes de abrir diálogos propios). */
    void hideAll() {
        boolean hadAny = shown[0] || shown[1] || parkedCorner[0] || parkedCorner[1];
        if (!hadAny) return;
        placing = false;
        try {
            for (int s = 0; s < 2; s++) {
                if ((shown[s] || parkedCorner[s]) && activePkg[s] != null && hasKnownTask(activity, activePkg[s])) {
                    hideTask(activePkg[s], s);
                }
            }
            coverLauncher(activity);
        } catch (Throwable ignored) { }
        shown[0] = false;
        shown[1] = false;
    }

    /** Abre la app en pantalla dividida junto con el launcher (Android 7/8 en edición Full). */
    static boolean openInSplitScreen(Activity a, String pkg) {
        if (!isSplitCapable(a)) return false;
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
