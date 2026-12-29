package com.gresoft.carlauncher;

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
    public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override
    public void onInterrupt() { }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }
}
