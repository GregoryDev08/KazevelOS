package com.kazevel.os;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;

import java.util.Calendar;

/**
 * Tokens reales de Modo Oscuro y Modo Claro para los 17 temas independientes de Kazevel OS.
 * La barra superior flotante usa Liquid Glass; los paneles secundarios respetan la materialidad
 * real de cada tema (carbono, metal mecanizado, ceramica/perla, tactico, cristal ahumado o AMOLED).
 */
final class ThemeTokens {

    enum CardMaterial {
        SMOKED_GLASS,
        PEARL_MATTE,
        TACTICAL_MATTE,
        CARBON_METAL,
        ANODIZED_RACK,
        AMOLED_PURE,
        SATIN_OEM
    }

    final String styleId;
    final boolean night;
    final CardMaterial material;
    final int bgBase;
    final int cardBg;
    final int cardBgElevated;
    final int cardBorder;
    final int textPrimary;
    final int textSecondary;
    final int textMuted;
    final int accent;
    final int accentSecondary;
    final int ok;
    final int warn;
    final int danger;
    final String bgAssetDark;
    final String bgAssetLight;

    private ThemeTokens(String styleId, boolean night, CardMaterial material,
                        int bgBase, int cardBg, int cardBgElevated, int cardBorder,
                        int textPrimary, int textSecondary, int textMuted,
                        int accent, int accentSecondary, int ok, int warn, int danger,
                        String bgAssetDark, String bgAssetLight) {
        this.styleId = styleId;
        this.night = night;
        this.material = material;
        this.bgBase = bgBase;
        this.cardBg = cardBg;
        this.cardBgElevated = cardBgElevated;
        this.cardBorder = cardBorder;
        this.textPrimary = textPrimary;
        this.textSecondary = textSecondary;
        this.textMuted = textMuted;
        this.accent = accent;
        this.accentSecondary = accentSecondary;
        this.ok = ok;
        this.warn = warn;
        this.danger = danger;
        this.bgAssetDark = bgAssetDark;
        this.bgAssetLight = bgAssetLight;
    }

    String bgAsset() {
        return night ? bgAssetDark : bgAssetLight;
    }

    /** Determina de forma consistente si el sistema debe pintar en Modo Oscuro o Modo Claro. */
    static boolean resolveNight(LauncherPrefs prefs, Boolean lightsOn) {
        if (prefs == null) return true;
        String mode = prefs.themeMode();
        if (LauncherPrefs.THEME_DAY.equals(mode)) return false;
        if (LauncherPrefs.THEME_NIGHT.equals(mode)) return true;
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        boolean clockNight = (hour < 6 || hour >= 18);
        if (LauncherPrefs.THEME_CLOCK.equals(mode)) return clockNight;
        if (LauncherPrefs.THEME_LIGHTS.equals(mode)) return lightsOn != null && lightsOn;
        return (lightsOn != null && lightsOn) || clockNight;
    }

    static boolean isLightMode(Context ctx) {
        if (ctx == null) return false;
        return !resolveNight(new LauncherPrefs(ctx), null);
    }

    static ThemeTokens forStyle(String rawStyleId, boolean night) {
        String id = ThemeConfig.normalizeStyleId(rawStyleId, "", "", "");
        int ok = night ? 0xFF10B981 : 0xFF059669;
        int warn = night ? 0xFFF59E0B : 0xFFD97706;
        int danger = night ? 0xFFEF4444 : 0xFFDC2626;

        switch (id) {
            case ThemeConfig.STYLE_LUXURY:
                return new ThemeTokens(id, night, night ? CardMaterial.SATIN_OEM : CardMaterial.PEARL_MATTE,
                        night ? 0xFF0A0F16 : 0xFFEEF2F6,
                        night ? 0xDC111926 : 0xE6FFFFFF,
                        night ? 0xEB182233 : 0xF5F8FAFC,
                        night ? 0xFF243244 : 0xFFD0DBE8,
                        night ? 0xFFF8FAFC : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFF38BDF8 : 0xFF0284C7,
                        night ? 0xFF10B981 : 0xFF059669,
                        ok, warn, danger,
                        "bg_luxury_dark.webp", "bg_luxury_light.webp");

            case ThemeConfig.STYLE_SPLIT:
                return new ThemeTokens(id, night, night ? CardMaterial.SMOKED_GLASS : CardMaterial.SATIN_OEM,
                        night ? 0xFF0B111A : 0xFFE9EFF5,
                        night ? 0xD9101826 : 0xE6FFFFFF,
                        night ? 0xEB152033 : 0xF5F1F5F9,
                        night ? 0xFF1F2E42 : 0xFFCBD5E1,
                        night ? 0xFFF1F5F9 : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFF38BDF8 : 0xFF0284C7,
                        night ? 0xFF10B981 : 0xFF0D9488,
                        ok, warn, danger,
                        "bg_split_dark.webp", "bg_split_light.webp");

            case ThemeConfig.STYLE_CYBER:
                return new ThemeTokens(id, night, CardMaterial.TACTICAL_MATTE,
                        night ? 0xFF060911 : 0xFFE8EDF3,
                        night ? 0xDC0B101B : 0xECFFFFFF,
                        night ? 0xEB121A2A : 0xF5F1F5F9,
                        night ? 0xFF1F2A3E : 0xFFCBD5E1,
                        night ? 0xFFF8FAFC : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFF00E5FF : 0xFF0284C7,
                        night ? 0xFFEF4444 : 0xFFDC2626,
                        ok, warn, danger,
                        "bg_cyber_dark.webp", "bg_cyber_light.webp");

            case ThemeConfig.STYLE_BENTO:
                return new ThemeTokens(id, night, night ? CardMaterial.AMOLED_PURE : CardMaterial.PEARL_MATTE,
                        night ? 0xFF000000 : 0xFFF1F5F9,
                        night ? 0xF5080B0F : 0xF5FFFFFF,
                        night ? 0xFA10161D : 0xFAE2E8F0,
                        night ? 0xFF1E293B : 0xFFCBD5E1,
                        night ? 0xFFFFFFFF : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFF10B981 : 0xFF059669,
                        night ? 0xFF38BDF8 : 0xFF0284C7,
                        ok, warn, danger,
                        "", "");

            case ThemeConfig.STYLE_OVERLAND:
                return new ThemeTokens(id, night, CardMaterial.TACTICAL_MATTE,
                        night ? 0xFF101210 : 0xFFECEAE4,
                        night ? 0xE0181B18 : 0xEBF7F5F0,
                        night ? 0xF0222622 : 0xF5EFECE4,
                        night ? 0xFF3A3E36 : 0xFFC7C1B2,
                        night ? 0xFFF5F3EC : 0xFF1C1917,
                        night ? 0xFFD6D3C7 : 0xFF44403C,
                        night ? 0xFFA8A29E : 0xFF78716C,
                        night ? 0xFFF97316 : 0xFFEA580C,
                        night ? 0xFF10B981 : 0xFF059669,
                        ok, warn, danger,
                        "bg_overland_dark.webp", "bg_overland_light.webp");

            case ThemeConfig.STYLE_JDM:
                return new ThemeTokens(id, night, CardMaterial.CARBON_METAL,
                        night ? 0xFF090C12 : 0xFFE9EDF2,
                        night ? 0xE310151E : 0xECFFFFFF,
                        night ? 0xF2171E2A : 0xF5F1F5F9,
                        night ? 0xFF283244 : 0xFFCBD5E1,
                        night ? 0xFFF8FAFC : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFFEF4444 : 0xFFDC2626,
                        night ? 0xFF38BDF8 : 0xFF0284C7,
                        ok, warn, danger,
                        "bg_jdm_dark.webp", "bg_jdm_light.webp");

            case ThemeConfig.STYLE_BENTO_MAP:
                return new ThemeTokens(id, night, night ? CardMaterial.SMOKED_GLASS : CardMaterial.PEARL_MATTE,
                        night ? 0xFF09101B : 0xFFEDF2F7,
                        night ? 0xD1101928 : 0xEBFFFFFF,
                        night ? 0xE8162235 : 0xF5F8FAFC,
                        night ? 0xFF25344A : 0xFFCBD5E1,
                        night ? 0xFFF8FAFC : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFF38BDF8 : 0xFF0284C7,
                        night ? 0xFF10B981 : 0xFF059669,
                        ok, warn, danger,
                        "bg_bento_map_dark.webp", "bg_bento_map_light.webp");

            case ThemeConfig.STYLE_TESLA_ROAD:
                return new ThemeTokens(id, night, night ? CardMaterial.SMOKED_GLASS : CardMaterial.PEARL_MATTE,
                        night ? 0xFF0A1019 : 0xFFEFF3F7,
                        night ? 0xCC111926 : 0xEBFFFFFF,
                        night ? 0xE6182334 : 0xF5F8FAFC,
                        night ? 0xFF263448 : 0xFFCBD5E1,
                        night ? 0xFFF8FAFC : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFF38BDF8 : 0xFF0284C7,
                        night ? 0xFF22D3EE : 0xFF0891B2,
                        ok, warn, danger,
                        "bg_highway_ev_dark.webp", "bg_highway_ev_light.webp");

            case ThemeConfig.STYLE_CLEAN_LIGHT:
                return new ThemeTokens(id, night, night ? CardMaterial.SATIN_OEM : CardMaterial.PEARL_MATTE,
                        night ? 0xFF0D1420 : 0xFFF2F5F8,
                        night ? 0xDC141E2E : 0xF0FFFFFF,
                        night ? 0xEC1B283C : 0xF8F8FAFC,
                        night ? 0xFF2A3950 : 0xFFD2DCE6,
                        night ? 0xFFF8FAFC : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFF0EA5E9 : 0xFF0284C7,
                        night ? 0xFF10B981 : 0xFF059669,
                        ok, warn, danger,
                        "bg_clean_light_dark.webp", "bg_clean_light_light.webp");

            case ThemeConfig.STYLE_CAR_AUDIO:
                return new ThemeTokens(id, night, CardMaterial.ANODIZED_RACK,
                        night ? 0xFF0D1016 : 0xFFEAECEF,
                        night ? 0xE8161B24 : 0xF0F4F6F9,
                        night ? 0xF21E2532 : 0xF8E8ECF2,
                        night ? 0xFF313B4C : 0xFFBCC6D3,
                        night ? 0xFFF8FAFC : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFF06B6D4 : 0xFF0891B2,
                        night ? 0xFFF59E0B : 0xFFD97706,
                        ok, warn, danger,
                        "bg_car_audio_dark.webp", "bg_car_audio_light.webp");

            case ThemeConfig.STYLE_SOUND_STAGE:
                return new ThemeTokens(id, night, CardMaterial.ANODIZED_RACK,
                        night ? 0xFF0C1014 : 0xFFE8ECEF,
                        night ? 0xEB151B22 : 0xF2F3F5F8,
                        night ? 0xF51D252F : 0xF8E6EBF0,
                        night ? 0xFF334152 : 0xFFB8C4D1,
                        night ? 0xFFF8FAFC : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFF10B981 : 0xFF059669,
                        night ? 0xFF38BDF8 : 0xFF0284C7,
                        ok, warn, danger,
                        "bg_sound_stage_dark.webp", "bg_sound_stage_light.webp");

            case ThemeConfig.STYLE_OPEN_SHOW:
                return new ThemeTokens(id, night, CardMaterial.ANODIZED_RACK,
                        night ? 0xFF070D17 : 0xFFE9EFF5,
                        night ? 0xE60E1826 : 0xF0F4F8FB,
                        night ? 0xF0152236 : 0xF8E7EEF5,
                        night ? 0xFF233955 : 0xFFB8C9DC,
                        night ? 0xFFF8FAFC : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFF00E5FF : 0xFF0284C7,
                        night ? 0xFF2563EB : 0xFF1D4ED8,
                        ok, warn, danger,
                        "bg_open_show_dark.webp", "bg_open_show_light.webp");

            case ThemeConfig.STYLE_SPL_CARBON:
                return new ThemeTokens(id, night, CardMaterial.CARBON_METAL,
                        night ? 0xFF0B0C0E : 0xFFE5E7EB,
                        night ? 0xF215171B : 0xF5ECEEF2,
                        night ? 0xF81E2127 : 0xF8E0E4EA,
                        night ? 0xFF3B3F47 : 0xFF9CA3AF,
                        night ? 0xFFF8FAFC : 0xFF111827,
                        night ? 0xFFD1D5DB : 0xFF374151,
                        night ? 0xFF9CA3AF : 0xFF6B7280,
                        night ? 0xFFEF4444 : 0xFFDC2626,
                        night ? 0xFF22C55E : 0xFF16A34A,
                        ok, warn, danger,
                        "bg_spl_carbon_dark.webp", "bg_spl_carbon_light.webp");

            case ThemeConfig.STYLE_HIGHWAY_EV_DARK:
                return new ThemeTokens(id, night, night ? CardMaterial.SMOKED_GLASS : CardMaterial.PEARL_MATTE,
                        night ? 0xFF070C16 : 0xFFEAF0F6,
                        night ? 0xC80F172A : 0xE6FFFFFF,
                        night ? 0xE0162238 : 0xF5F1F5F9,
                        night ? 0xFF25354E : 0xFFCBD5E1,
                        night ? 0xFFF8FAFC : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFF38BDF8 : 0xFF0284C7,
                        night ? 0xFF22D3EE : 0xFF0891B2,
                        ok, warn, danger,
                        "bg_highway_ev_dark.webp", "bg_highway_ev_light.webp");

            case ThemeConfig.STYLE_HIGHWAY_SYNTHWAVE:
                return new ThemeTokens(id, night, night ? CardMaterial.SMOKED_GLASS : CardMaterial.PEARL_MATTE,
                        night ? 0xFF090D1F : 0xFFEDF2F7,
                        night ? 0xCC111730 : 0xE8FFFFFF,
                        night ? 0xE6182242 : 0xF5F1F5F9,
                        night ? 0xFF2A3B63 : 0xFFCBD5E1,
                        night ? 0xFFF8FAFC : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFFF59E0B : 0xFFD97706,
                        night ? 0xFF22D3EE : 0xFF0891B2,
                        ok, warn, danger,
                        "bg_highway_synth_dark.webp", "bg_highway_synth_light.webp");

            case ThemeConfig.STYLE_HIGHWAY_DAY_PEARL:
                return new ThemeTokens(id, night, night ? CardMaterial.SMOKED_GLASS : CardMaterial.PEARL_MATTE,
                        night ? 0xFF0D1522 : 0xFFF2F6F9,
                        night ? 0xCC121E30 : 0xEDFFFFFF,
                        night ? 0xE6192840 : 0xF8F8FAFC,
                        night ? 0xFF273A54 : 0xFFD2DDE8,
                        night ? 0xFFF8FAFC : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFF38BDF8 : 0xFF0284C7,
                        night ? 0xFF10B981 : 0xFF059669,
                        ok, warn, danger,
                        "bg_highway_pearl_dark.webp", "bg_highway_pearl_light.webp");

            case ThemeConfig.STYLE_CLASSIC:
            default:
                return new ThemeTokens(ThemeConfig.STYLE_CLASSIC, night,
                        night ? CardMaterial.SMOKED_GLASS : CardMaterial.PEARL_MATTE,
                        night ? 0xFF0A101B : 0xFFECF2F7,
                        night ? 0xCC111929 : 0xE8FFFFFF,
                        night ? 0xE619253B : 0xF5F8FAFC,
                        night ? 0xFF26364D : 0xFFCBD5E1,
                        night ? 0xFFF8FAFC : 0xFF0F172A,
                        night ? 0xFFCBD5E1 : 0xFF334155,
                        night ? 0xFF94A3B8 : 0xFF64748B,
                        night ? 0xFF38BDF8 : 0xFF0284C7,
                        night ? 0xFF10B981 : 0xFF059669,
                        ok, warn, danger,
                        "bg_kazevel_dark.webp", "bg_kazevel_light.webp");
        }
    }

    /** Superficie de tarjeta acorde a la materialidad del tema (sin abusar de Liquid Glass). */
    Drawable cardDrawable(float radiusPx, float density) {
        int stroke = Math.max(1, Math.round((material == CardMaterial.CARBON_METAL ? 1.5f : 1.0f) * density));
        GradientDrawable base = new GradientDrawable();
        base.setCornerRadius(radiusPx);
        base.setColor(cardBg);
        base.setStroke(stroke, cardBorder);
        if (material == CardMaterial.ANODIZED_RACK || material == CardMaterial.CARBON_METAL) {
            int hi = night ? 0x16FFFFFF : 0x60FFFFFF;
            int lo = night ? 0x00000000 : 0x0D0F172A;
            GradientDrawable sheen = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM, new int[]{hi, lo});
            sheen.setCornerRadius(radiusPx);
            return new LayerDrawable(new Drawable[]{base, sheen});
        }
        return base;
    }

    /** Superficie sutil para paneles/botones internos. */
    Drawable pillDrawable(int fill, int stroke, float radiusPx, float density) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(radiusPx);
        gd.setColor(fill);
        if (stroke != 0) gd.setStroke(Math.max(1, Math.round(density)), stroke);
        return gd;
    }
}
