package com.kazevel.os;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;

/**
 * Detecta en tiempo de ejecución las capacidades declaradas en el manifiesto del APK instalado.
 * Permite compartir un único código base entre las ediciones Full y Safe (Play Protect)
 * sin generar botones muertos ni avisos engañosos.
 */
final class EditionCapabilities {

    private static volatile Boolean cachedNotifListener;
    private static volatile Boolean cachedAccessibility;
    private static volatile Boolean cachedRecordAudio;
    private static volatile Boolean cachedInAppInstaller;

    private EditionCapabilities() { }

    static boolean hasNotifListener(Context c) {
        Boolean v = cachedNotifListener;
        if (v != null) return v;
        boolean ok = isServiceDeclared(c, MediaListener.class);
        cachedNotifListener = ok;
        return ok;
    }

    static boolean hasAccessibility(Context c) {
        Boolean v = cachedAccessibility;
        if (v != null) return v;
        boolean ok = isServiceDeclared(c, NavAccessibilityService.class);
        cachedAccessibility = ok;
        return ok;
    }

    static boolean hasRecordAudio(Context c) {
        Boolean v = cachedRecordAudio;
        if (v != null) return v;
        boolean ok = hasRequestedPermission(c, "android.permission.RECORD_AUDIO");
        cachedRecordAudio = ok;
        return ok;
    }

    static boolean hasInAppInstaller(Context c) {
        Boolean v = cachedInAppInstaller;
        if (v != null) return v;
        boolean ok = hasRequestedPermission(c, "android.permission.REQUEST_INSTALL_PACKAGES");
        cachedInAppInstaller = ok;
        return ok;
    }

    static boolean isSafeEdition(Context c) {
        return !hasNotifListener(c) && !hasAccessibility(c);
    }

    static String editionLabel(Context c) {
        return isSafeEdition(c) ? "Safe (Play Protect)" : "Full";
    }

    private static boolean isServiceDeclared(Context c, Class<?> serviceCls) {
        try {
            PackageManager pm = c.getPackageManager();
            ServiceInfo si = pm.getServiceInfo(new ComponentName(c, serviceCls), 0);
            return si != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean hasRequestedPermission(Context c, String perm) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(
                    c.getPackageName(), PackageManager.GET_PERMISSIONS);
            if (pi.requestedPermissions == null) return false;
            for (String p : pi.requestedPermissions) {
                if (perm.equals(p)) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }
}
