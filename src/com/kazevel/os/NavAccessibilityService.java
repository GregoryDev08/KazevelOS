package com.kazevel.os;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;

/**
 * Servicio de accesibilidad minimo para que los botones "Atras" y "Recientes" de la barra superior
 * universal funcionen sobre cualquier aplicacion externa.
 */
public class NavAccessibilityService extends AccessibilityService {

    private static volatile NavAccessibilityService instance;

    static boolean isRunning() {
        return instance != null;
    }

    static boolean isEnabledInSettings(Context c) {
        try {
            String flat = Settings.Secure.getString(c.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return flat != null && flat.contains(c.getPackageName() + "/" + NavAccessibilityService.class.getName());
        } catch (Exception e) {
            return false;
        }
    }

    static boolean back() {
        NavAccessibilityService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_BACK);
    }

    static boolean recents() {
        NavAccessibilityService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_RECENTS);
    }

    static boolean home() {
        NavAccessibilityService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_HOME);
    }

    /** Activa/alterna pantalla dividida nativa de Android (disponible desde Android 7 / API 24). */
    static boolean splitScreen() {
        if (android.os.Build.VERSION.SDK_INT < 24) return false;
        NavAccessibilityService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        String pkg = event.getPackageName().toString();
        if (!WazeNavParser.PKG_WAZE.equals(pkg)) return;
        if (!new LauncherPrefs(this).externalNavAccessibilityConsent()) return;
        // Solo cuando el usuario activo explicitamente la lectura de destino desde Waze
        android.view.accessibility.AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            String candidate = findDestinationHint(root, 0);
            if (candidate != null && candidate.length() >= 4) {
                ExternalNavSyncService.onAccessibilityDestination(this, pkg, candidate);
            }
        } catch (Throwable ignored) {
        } finally {
            try { root.recycle(); } catch (Throwable ignored) { }
        }
    }

    private String findDestinationHint(android.view.accessibility.AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 5) return null;
        CharSequence desc = node.getContentDescription();
        if (desc != null) {
            String s = desc.toString().trim();
            if (s.toLowerCase().contains("destino:") || s.toLowerCase().contains("hacia ")) {
                return s.replaceFirst("(?i)^destino:\\s*", "").trim();
            }
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            android.view.accessibility.AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            try {
                String res = findDestinationHint(child, depth + 1);
                if (res != null) return res;
            } finally {
                try { child.recycle(); } catch (Throwable ignored) { }
            }
        }
        return null;
    }

    @Override
    public void onInterrupt() { }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }
}
