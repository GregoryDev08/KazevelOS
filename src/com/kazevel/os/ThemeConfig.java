package com.kazevel.os;

/**
 * Configuracion visual modular de los 17 temas independientes de primer nivel de Kazevel OS.
 * Sin sub-variantes ocultas, sin flores de cerezo y sin acentos rosados.
 */
final class ThemeConfig {

    // 17 temas independientes de primer nivel
    static final String STYLE_CLASSIC = "gresoft_classic";                // 1. Kazevel OS
    static final String STYLE_LUXURY = "luxury_oem_minimalist";           // 2. Luxury OEM Minimalist
    static final String STYLE_SPLIT = "split_drive_pro";                  // 3. Split Drive 70/30
    static final String STYLE_CYBER = "cyber_motorsport_hud";             // 4. Cyber Motorsport HUD
    static final String STYLE_BENTO = "bento_amoled_pure_black";          // 5. Bento AMOLED Pure Black
    static final String STYLE_OVERLAND = "overland_tactical_4x4";         // 6. Overland Tactical 4x4
    static final String STYLE_JDM = "jdm_midnight_street";                // 7. JDM Midnight Street
    static final String STYLE_BENTO_MAP = "bento_map";                    // 8. Bento Map
    static final String STYLE_TESLA_ROAD = "tesla_road";                  // 9. Tesla Road
    static final String STYLE_CLEAN_LIGHT = "clean_light";                // 10. Clean Light
    static final String STYLE_CAR_AUDIO = "car_audio";                    // 11. Car Audio
    static final String STYLE_SOUND_STAGE = "sound_stage_pro";            // 12. Sound Stage Pro (base rack/DSP)
    static final String STYLE_OPEN_SHOW = "open_show";                    // 13. Open Show
    static final String STYLE_SPL_CARBON = "spl_carbon";                  // 14. SPL Carbon
    static final String STYLE_HIGHWAY_EV_DARK = "highway_ev_dark";        // 15. Highway Motion — EV Dark
    static final String STYLE_HIGHWAY_SYNTHWAVE = "highway_synthwave_80s";// 16. Highway Motion — Synthwave 80s
    static final String STYLE_HIGHWAY_DAY_PEARL = "highway_day_pearl";    // 17. Highway Motion — Day Pearl

    // Alias heredados (solo para migracion automatica al actualizar)
    static final String STYLE_HIGHWAY = "highway_motion";
    static final String STYLE_RETRO = "retro_80s_synthwave";
    static final String STYLE_MODULAR = "modular_adaptive_glass";

    // Paleta "Split-Drive Pro 70/30"
    static final int SPL_BG = 0xFF0B111A;
    static final int SPL_CARD = 0xD9101826;
    static final int SPL_BORDER = 0xFF1E293B;
    static final int SPL_TEXT = 0xFFF1F5F9;
    static final int SPL_MUTED = 0xFF94A3B8;
    static final int SPL_ACCENT = 0xFF38BDF8;
    static final int SPL_WARN = 0xFFEF4444;

    // Paleta "Luxury OEM Minimalist" (diurna, perlada)
    static final int LUX_BG_TOP = 0xFFF5F8FB;
    static final int LUX_BG = 0xFFEEF2F6;
    static final int LUX_BG_BOTTOM = 0xFFE4EBF2;
    static final int LUX_CARD = 0xE6FFFFFF;
    static final int LUX_BORDER = 0xFFD5DEE8;
    static final int LUX_TEXT = 0xFF0F172A;
    static final int LUX_MUTED = 0xFF64748B;
    static final int LUX_ACCENT = 0xFF0284C7;
    static final int LUX_OK = 0xFF16A34A;
    static final int LUX_WARN = 0xFFDC2626;

    static final class StyleInfo {
        final String id;
        final String name;
        final String description;
        final String category;
        final boolean hasRacingButton;

        StyleInfo(String id, String name, String description, String category, boolean hasRacingButton) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.category = category;
            this.hasRacingButton = hasRacingButton;
        }
    }

    static final StyleInfo[] AVAILABLE_STYLES = {
            new StyleInfo(STYLE_CLASSIC, "Kazevel OS",
                    "Tablero insignia con fondo panorámico limpio, tarjetas nativas, mapa real, clima y velocímetro adaptable.",
                    "Principal", true),
            new StyleInfo(STYLE_LUXURY, "Luxury OEM Minimalist",
                    "Estética de salón automotriz en modo claro y oscuro con dock lateral y estado del vehículo.",
                    "Elegancia y Conducción", false),
            new StyleInfo(STYLE_SPLIT, "Split Drive 70/30",
                    "Mapa táctico dominante a la izquierda con telemetría, audio y controles limpios a la derecha.",
                    "Elegancia y Conducción", false),
            new StyleInfo(STYLE_CYBER, "Cyber Motorsport HUD",
                    "Cabina de competición con barra LED de velocidad, hexágonos de telemetría y crono Racing.",
                    "Deportivos y HUD", true),
            new StyleInfo(STYLE_BENTO, "Bento AMOLED Pure Black",
                    "Negro puro real en modo oscuro y contraste cerámico en modo claro con tarjetas precisas.",
                    "Minimalista", false),
            new StyleInfo(STYLE_OVERLAND, "Overland Tactical 4x4",
                    "Instrumentos de expedición con brújula, altitud, odometría y acabados tácticos mate.",
                    "Todoterreno", false),
            new StyleInfo(STYLE_JDM, "JDM Midnight Street",
                    "Montaña nocturna y diurna con acentos carbono/rojo deportivo, relojes analógicos Defi y acceso Racing.",
                    "Deportivos y HUD", true),
            new StyleInfo(STYLE_BENTO_MAP, "Bento Map",
                    "Tres módulos equilibrados: reproductor reactivo, mapa nativo con modo video/OBD y estado/velocímetro.",
                    "Modular", false),
            new StyleInfo(STYLE_TESLA_ROAD, "Tesla Road",
                    "Carril vertical infinito con vista trasera del vehículo, exhibición 3/4 y acceso Racing.",
                    "Carretera en Movimiento", true),
            new StyleInfo(STYLE_CLEAN_LIGHT, "Clean Light",
                    "Paisaje sereno con tarjetas cerámicas limpias, mapa nativo, vehículo y reproductor.",
                    "Elegancia y Conducción", false),
            new StyleInfo(STYLE_CAR_AUDIO, "Car Audio",
                    "Consola de potencia con velocímetro de arco, espectro real, control AMP/MUTE/EQ/LOUD y acceso Racing.",
                    "Car Audio", true),
            new StyleInfo(STYLE_SOUND_STAGE, "Sound Stage Pro",
                    "Rack DSP en aluminio anodizado con analizador real, controles de potencia y acceso Racing.",
                    "Car Audio", true),
            new StyleInfo(STYLE_OPEN_SHOW, "Open Show",
                    "Cabina de audio de exhibición exterior con iluminación cian/cobalto, AMP dedicado y acceso Racing.",
                    "Car Audio", true),
            new StyleInfo(STYLE_SPL_CARBON, "SPL Carbon",
                    "Fibra de carbono real y metal mecanizado, velocímetro en cono subwoofer, perilla rotativa y salida remota.",
                    "Car Audio", true),
            new StyleInfo(STYLE_HIGHWAY_EV_DARK, "Highway Motion — EV Dark",
                    "Autopista eléctrica infinita en perspectiva con vista trasera reactiva, minimapa nativo y Racing.",
                    "Carretera en Movimiento", true),
            new StyleInfo(STYLE_HIGHWAY_SYNTHWAVE, "Highway Motion — Synthwave 80s",
                    "Carretera retro-futurista infinita en ámbar, índigo y cian con vista trasera, minimapa y Racing.",
                    "Carretera en Movimiento", true),
            new StyleInfo(STYLE_HIGHWAY_DAY_PEARL, "Highway Motion — Day Pearl",
                    "Autopista diurna luminosa entre colinas verdes con paneles perla, vista trasera y minimapa nativo.",
                    "Carretera en Movimiento", false)
    };

    final String styleId;
    final int primaryDay;
    final int primaryNight;
    final int secondaryDay;
    final int secondaryNight;
    final int fuelDay;
    final int fuelNight;
    final int odoDay;
    final int odoNight;
    final int tripDay;
    final int tripNight;
    final int alertDay;
    final int alertNight;
    final int dockPhoneColor;
    final int dockEqColor;
    final int dockRadioColor;
    final int dockLocalColor;
    final int dockBtColor;
    final int accentPrimary;
    final int accentPink; // conservado solo por compatibilidad de nombre; apunta a cian automotriz
    final float cornerRadiusDp;
    final float mapCornerFraction;
    final float coverCornerFraction;
    final float odoValueSp;
    final float odoLabelSp;
    final float tripValueSp;
    final float tripLabelSp;

    private ThemeConfig(String styleId) {
        this.styleId = normalizeStyleId(styleId, "", "", "");
        this.primaryDay = 0xFF0F172A;
        this.primaryNight = 0xFFF8FAFC;
        this.secondaryDay = 0xFF475569;
        this.secondaryNight = 0xBFFFFFFF;
        this.fuelDay = 0xFF0369A1;
        this.fuelNight = 0xFF38BDF8;
        this.odoDay = 0xFFB45309;
        this.odoNight = 0xFFF59E0B;
        this.tripDay = 0xFF0284C7;
        this.tripNight = 0xFF38BDF8;
        this.alertDay = 0xFFB91C1C;
        this.alertNight = 0xFFEF4444;
        this.dockPhoneColor = 0xFF10B981;
        this.dockEqColor = 0xFFF59E0B;
        this.dockRadioColor = 0xFFF97316;
        this.dockLocalColor = 0xFF06B6D4;
        this.dockBtColor = 0xFF3B82F6;
        this.accentPrimary = 0xFF38BDF8;
        this.accentPink = 0xFF38BDF8;
        this.cornerRadiusDp = 14f;
        this.mapCornerFraction = 0.08f;
        this.coverCornerFraction = 0.14f;
        this.odoValueSp = 22f;
        this.odoLabelSp = 14f;
        this.tripValueSp = 20f;
        this.tripLabelSp = 13f;
    }

    /** Convierte IDs heredados (con sub-variantes) al tema independiente equivalente. */
    static String normalizeStyleId(String id, String modularPreset, String soundMood, String roadAtmo) {
        if (id == null || id.isEmpty()) return STYLE_CLASSIC;
        if (STYLE_RETRO.equals(id)) return STYLE_HIGHWAY_SYNTHWAVE;
        if (STYLE_MODULAR.equals(id)) {
            if ("tesla_road".equals(modularPreset)) return STYLE_TESLA_ROAD;
            if ("clean_light".equals(modularPreset)) return STYLE_CLEAN_LIGHT;
            if ("car_audio".equals(modularPreset)) return STYLE_CAR_AUDIO;
            return STYLE_BENTO_MAP;
        }
        if (STYLE_HIGHWAY.equals(id)) {
            if ("synthwave_80s".equals(roadAtmo)) return STYLE_HIGHWAY_SYNTHWAVE;
            if ("day_pearl".equals(roadAtmo)) return STYLE_HIGHWAY_DAY_PEARL;
            return STYLE_HIGHWAY_EV_DARK;
        }
        if (STYLE_SOUND_STAGE.equals(id)) {
            if ("spl_carbon".equals(soundMood)) return STYLE_SPL_CARBON;
            if ("open_show".equals(soundMood)) return STYLE_OPEN_SHOW;
            return STYLE_SOUND_STAGE;
        }
        for (StyleInfo s : AVAILABLE_STYLES) {
            if (s.id.equals(id)) return id;
        }
        return STYLE_CLASSIC;
    }

    /** Migra preferencias persistidas antiguas a temas independientes de primer nivel. */
    static String migrateLegacyStyleId(LauncherPrefs prefs) {
        if (prefs == null) return STYLE_CLASSIC;
        String raw = prefs.themeStyle();
        String migrated = normalizeStyleId(raw, prefs.modularPreset(), prefs.soundStageMood(), prefs.roadAtmosphere());
        if (!migrated.equals(raw)) {
            prefs.setThemeStyle(migrated);
        }
        return migrated;
    }

    static ThemeConfig forPrefs(LauncherPrefs prefs) {
        String id = prefs != null ? migrateLegacyStyleId(prefs) : STYLE_CLASSIC;
        return new ThemeConfig(id);
    }

    static StyleInfo findStyle(String id) {
        String norm = normalizeStyleId(id, "", "", "");
        for (StyleInfo s : AVAILABLE_STYLES) {
            if (s.id.equals(norm)) return s;
        }
        return AVAILABLE_STYLES[0];
    }

    static boolean hasRacingButton(String id) {
        return findStyle(id).hasRacingButton;
    }

    boolean isClassic() { return STYLE_CLASSIC.equals(styleId); }
    boolean isLuxury() { return STYLE_LUXURY.equals(styleId); }
    boolean isSplit() { return STYLE_SPLIT.equals(styleId); }
    boolean isCyber() { return STYLE_CYBER.equals(styleId); }
    boolean isBento() { return STYLE_BENTO.equals(styleId); }
    boolean isOverland() { return STYLE_OVERLAND.equals(styleId); }
    boolean isJdm() { return STYLE_JDM.equals(styleId); }
    boolean isBentoMap() { return STYLE_BENTO_MAP.equals(styleId); }
    boolean isTeslaRoad() { return STYLE_TESLA_ROAD.equals(styleId); }
    boolean isCleanLight() { return STYLE_CLEAN_LIGHT.equals(styleId); }
    boolean isCarAudio() { return STYLE_CAR_AUDIO.equals(styleId); }
    boolean isSoundStageBase() { return STYLE_SOUND_STAGE.equals(styleId); }
    boolean isOpenShow() { return STYLE_OPEN_SHOW.equals(styleId); }
    boolean isSplCarbon() { return STYLE_SPL_CARBON.equals(styleId); }
    boolean isHighwayEvDark() { return STYLE_HIGHWAY_EV_DARK.equals(styleId); }
    boolean isHighwaySynthwave() { return STYLE_HIGHWAY_SYNTHWAVE.equals(styleId); }
    boolean isHighwayDayPearl() { return STYLE_HIGHWAY_DAY_PEARL.equals(styleId); }

    boolean isModular() {
        return isBentoMap() || isTeslaRoad() || isCleanLight() || isCarAudio();
    }

    boolean isSoundStage() {
        return isSoundStageBase() || isOpenShow() || isSplCarbon();
    }

    boolean isHighway() {
        return isHighwayEvDark() || isHighwaySynthwave() || isHighwayDayPearl();
    }

    boolean isRetro() {
        return isHighwaySynthwave();
    }

    boolean usesDarkMap() {
        return isSplit() || isCyber() || isBento() || isOverland() || isJdm()
                || isHighwayEvDark() || isHighwaySynthwave();
    }

    int primaryText(boolean night) { return night ? primaryNight : primaryDay; }
    int secondaryText(boolean night) { return night ? secondaryNight : secondaryDay; }
    int fuelText(boolean night) { return night ? fuelNight : fuelDay; }
    int odoText(boolean night) { return night ? odoNight : odoDay; }
    int tripText(boolean night) { return night ? tripNight : tripDay; }
    int alertText(boolean night) { return night ? alertNight : alertDay; }
}
