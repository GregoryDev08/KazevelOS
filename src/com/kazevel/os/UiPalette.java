package com.kazevel.os;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

/**
 * Paleta unificada satinada para modales y menus flotantes de Kazevel OS (Modo Oscuro y Modo Claro).
 * Sin flores de cerezo ni tonos rosados en ningun tema.
 */
final class UiPalette {

    /** Acento, fondo satinado y modo vigente para dialogos del sistema. */
    static int accent = 0xFF0EA5E9;
    static int panel = 0xF5141B26;
    static int border = 0xFF2A3648;
    static int textPrimary = 0xFFF8FAFC;
    static int textSecondary = 0xFF94A3B8;
    static int surfaceMuted = 0xFF1E293B;
    static boolean lightMode = false;
    static boolean sakura = false; // permanentemente desactivado (cero flores de cerezo)

    private UiPalette() { }

    static void apply(String styleId) {
        apply(styleId, false);
    }

    static void apply(String styleId, boolean isLight) {
        sakura = false;
        lightMode = isLight;
        ThemeTokens t = ThemeTokens.forStyle(styleId, !isLight);
        accent = t.accent;
        if (isLight) {
            panel = 0xF7F8FAFC;
            border = 0xFFCBD5E1;
            textPrimary = 0xFF0F172A;
            textSecondary = 0xFF475569;
            surfaceMuted = 0xFFE2E8F0;
        } else {
            panel = t.material == ThemeTokens.CardMaterial.AMOLED_PURE ? 0xF7080B0F : 0xF5141B26;
            border = t.cardBorder;
            textPrimary = 0xFFF8FAFC;
            textSecondary = 0xFF94A3B8;
            surfaceMuted = 0xFF1F2A3A;
        }
    }

    /** Fondo satinado limpio para ventanas flotantes (referencia entana_flotante.jpeg). */
    static Drawable dialogBackground(int radiusPx, float density) {
        int stroke = Math.max(1, Math.round(1.5f * density));
        GradientDrawable core = new GradientDrawable();
        core.setCornerRadius(radiusPx);
        core.setColor(panel);
        core.setStroke(stroke, border);
        return core;
    }

    static int accentWithAlpha(int alpha) {
        return ((alpha & 0xFF) << 24) | (accent & 0x00FFFFFF);
    }
}
