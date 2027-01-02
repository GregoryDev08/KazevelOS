package com.kazevel.os;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Catalogo amplio y personalizable de controles para "Mi Celular" (Kazevel OS <-> Kazevel Air).
 * Pure Java para pruebas unitarias JVM completas.
 *
 * Respeta compatibilidad realista con Android 10-15+ y Google Play:
 * - DIRECT: ejecucion directa en segundo plano con permisos estandar del usuario.
 * - SETTINGS_PANEL: abre el panel oficial de ajustes del sistema en el telefono (sin hacks).
 * - SETTINGS_SCREEN: abre la pantalla exacta de ajuste del SO en el telefono.
 * - LOCAL_RADIO: preferencia local del radio (sin requerir permiso en el telefono).
 * - INFO_TILE: indicador informativo en vivo (solo lectura).
 */
public final class PhoneControlsCatalog {

    public static final String CAT_CONNECTIVITY = "Conectividad y red";
    public static final String CAT_UTILITIES = "Utilidades rápidas";
    public static final String CAT_AUDIO = "Audio y llamadas";
    public static final String CAT_DISPLAY = "Pantalla y energía";
    public static final String CAT_LIVE = "Indicadores en vivo";

    public static final String MODE_DIRECT = "DIRECT";
    public static final String MODE_SETTINGS_PANEL = "SETTINGS_PANEL";
    public static final String MODE_SETTINGS_SCREEN = "SETTINGS_SCREEN";
    public static final String MODE_LOCAL_RADIO = "LOCAL_RADIO";
    public static final String MODE_INFO_TILE = "INFO_TILE";

    public static final int GRID_2X3 = 6;
    public static final int GRID_2X4 = 8;

    public static final class ControlDef {
        public final String id;
        public final String title;
        public final String category;
        public final String actionMode;
        public final String sppCmd;
        public final int accentColor;
        public final boolean defaultEnabled;

        public ControlDef(String id, String title, String category, String actionMode,
                          String sppCmd, int accentColor, boolean defaultEnabled) {
            this.id = id;
            this.title = title;
            this.category = category;
            this.actionMode = actionMode;
            this.sppCmd = sppCmd;
            this.accentColor = accentColor;
            this.defaultEnabled = defaultEnabled;
        }

        public boolean isRestrictedSetting() {
            return MODE_SETTINGS_PANEL.equals(actionMode) || MODE_SETTINGS_SCREEN.equals(actionMode);
        }
    }

    public static final List<ControlDef> ALL_CONTROLS;
    private static final Map<String, ControlDef> BY_ID;
    public static final List<String> DEFAULT_ORDER;

    static {
        List<ControlDef> list = new ArrayList<ControlDef>();
        // Seleccion por defecto (6 controles, igual a referencia mi_celular.jpeg)
        list.add(new ControlDef("torch", "Linterna", CAT_UTILITIES, MODE_DIRECT, "torch_toggle", 0xFFF59E0B, true));
        list.add(new ControlDef("dnd", "No Molestar", CAT_AUDIO, MODE_DIRECT, "dnd_toggle", 0xFF6366F1, true));
        list.add(new ControlDef("find_phone", "Buscar Celular", CAT_UTILITIES, MODE_DIRECT, "find_phone", 0xFFEF4444, true));
        list.add(new ControlDef("ringer", "Timbre", CAT_AUDIO, MODE_DIRECT, "ringer_cycle", 0xFF06B6D4, true));
        list.add(new ControlDef("voice_read", "Lectura Voz", CAT_AUDIO, MODE_LOCAL_RADIO, "", 0xFF10B981, true));
        list.add(new ControlDef("privacy", "Privacidad", CAT_AUDIO, MODE_LOCAL_RADIO, "", 0xFF64748B, true));

        // Conectividad y red (compatibles con Android 10-15+ y Google Play)
        list.add(new ControlDef("wifi", "Wi-Fi", CAT_CONNECTIVITY, MODE_SETTINGS_PANEL, "wifi_panel", 0xFF38BDF8, false));
        list.add(new ControlDef("mobile_data", "Datos móviles", CAT_CONNECTIVITY, MODE_SETTINGS_PANEL, "internet_panel", 0xFF0EA5E9, false));
        list.add(new ControlDef("hotspot", "Hotspot Wi-Fi", CAT_CONNECTIVITY, MODE_SETTINGS_SCREEN, "hotspot_settings", 0xFF14B8A6, false));
        list.add(new ControlDef("airplane", "Modo avión", CAT_CONNECTIVITY, MODE_SETTINGS_SCREEN, "airplane_settings", 0xFFF97316, false));
        list.add(new ControlDef("bluetooth", "Bluetooth", CAT_CONNECTIVITY, MODE_SETTINGS_SCREEN, "bt_settings", 0xFF3B82F6, false));
        list.add(new ControlDef("nfc", "NFC", CAT_CONNECTIVITY, MODE_SETTINGS_SCREEN, "nfc_settings", 0xFF8B5CF6, false));
        list.add(new ControlDef("location", "Ubicación / GPS", CAT_CONNECTIVITY, MODE_SETTINGS_SCREEN, "location_settings", 0xFF22C55E, false));
        list.add(new ControlDef("auto_sync", "Sincronización", CAT_CONNECTIVITY, MODE_SETTINGS_SCREEN, "sync_settings", 0xFF06B6D4, false));

        // Utilidades rapidas
        list.add(new ControlDef("send_location", "Enviar ubicación", CAT_UTILITIES, MODE_DIRECT, "send_location", 0xFF0EA5E9, false));
        list.add(new ControlDef("screen_lock", "Bloquear pantalla", CAT_UTILITIES, MODE_SETTINGS_SCREEN, "screen_lock", 0xFF64748B, false));
        list.add(new ControlDef("camera_quick", "Cámara rápida", CAT_UTILITIES, MODE_DIRECT, "camera_quick", 0xFF38BDF8, false));

        // Audio y llamadas extra
        list.add(new ControlDef("media_vol", "Volumen media", CAT_AUDIO, MODE_DIRECT, "media_vol_step", 0xFF0284C7, false));

        // Pantalla y energia
        list.add(new ControlDef("battery_saver", "Ahorro batería", CAT_DISPLAY, MODE_SETTINGS_SCREEN, "battery_saver_settings", 0xFFEAB308, false));
        list.add(new ControlDef("brightness", "Brillo celular", CAT_DISPLAY, MODE_DIRECT, "brightness_step", 0xFFF59E0B, false));
        list.add(new ControlDef("auto_rotate", "Rotación auto", CAT_DISPLAY, MODE_DIRECT, "auto_rotate_toggle", 0xFF14B8A6, false));
        list.add(new ControlDef("dark_mode", "Modo oscuro", CAT_DISPLAY, MODE_SETTINGS_SCREEN, "display_settings", 0xFF475569, false));
        list.add(new ControlDef("keep_awake", "Pantalla activa", CAT_DISPLAY, MODE_SETTINGS_SCREEN, "display_settings", 0xFF06B6D4, false));

        // Indicadores en vivo
        list.add(new ControlDef("live_battery", "Batería / Carga", CAT_LIVE, MODE_INFO_TILE, "", 0xFF10B981, false));
        list.add(new ControlDef("live_signal", "Señal / Red", CAT_LIVE, MODE_INFO_TILE, "", 0xFF38BDF8, false));
        list.add(new ControlDef("live_hotspot", "Estado Hotspot", CAT_LIVE, MODE_INFO_TILE, "", 0xFF14B8A6, false));

        ALL_CONTROLS = Collections.unmodifiableList(list);
        Map<String, ControlDef> map = new LinkedHashMap<String, ControlDef>();
        for (ControlDef d : list) {
            map.put(d.id, d);
        }
        BY_ID = Collections.unmodifiableMap(map);
        DEFAULT_ORDER = Collections.unmodifiableList(
                Arrays.asList("torch", "dnd", "find_phone", "ringer", "voice_read", "privacy"));
    }

    public static ControlDef findById(String id) {
        if (id == null) return null;
        return BY_ID.get(id.trim());
    }

    /** Configuracion serializable de controles habilitados, orden y densidad de cuadricula. */
    public static final class Config {
        public final List<String> enabledIds;
        public final int pageSize;

        public Config(List<String> enabledIds, int pageSize) {
            List<String> clean = new ArrayList<String>();
            if (enabledIds != null) {
                for (String id : enabledIds) {
                    if (id != null && BY_ID.containsKey(id) && !clean.contains(id)) {
                        clean.add(id);
                    }
                }
            }
            if (clean.isEmpty()) {
                clean.addAll(DEFAULT_ORDER);
            }
            this.enabledIds = Collections.unmodifiableList(clean);
            this.pageSize = (pageSize == GRID_2X4) ? GRID_2X4 : GRID_2X3;
        }

        public static Config defaults() {
            return new Config(DEFAULT_ORDER, GRID_2X3);
        }

        public int pageCount() {
            return Math.max(1, (enabledIds.size() + pageSize - 1) / pageSize);
        }

        public List<ControlDef> itemsForPage(int pageIndex) {
            int p = Math.max(0, Math.min(pageCount() - 1, pageIndex));
            int start = p * pageSize;
            int end = Math.min(enabledIds.size(), start + pageSize);
            List<ControlDef> out = new ArrayList<ControlDef>();
            for (int i = start; i < end; i++) {
                ControlDef d = BY_ID.get(enabledIds.get(i));
                if (d != null) out.add(d);
            }
            return out;
        }

        public Config toggleEnabled(String id) {
            if (!BY_ID.containsKey(id)) return this;
            List<String> next = new ArrayList<String>(enabledIds);
            if (next.contains(id)) {
                if (next.size() <= 1) return this;
                next.remove(id);
            } else {
                next.add(id);
            }
            return new Config(next, pageSize);
        }

        public Config moveUp(String id) {
            List<String> next = new ArrayList<String>(enabledIds);
            int idx = next.indexOf(id);
            if (idx > 0) {
                String tmp = next.get(idx - 1);
                next.set(idx - 1, id);
                next.set(idx, tmp);
            }
            return new Config(next, pageSize);
        }

        public Config moveDown(String id) {
            List<String> next = new ArrayList<String>(enabledIds);
            int idx = next.indexOf(id);
            if (idx >= 0 && idx < next.size() - 1) {
                String tmp = next.get(idx + 1);
                next.set(idx + 1, id);
                next.set(idx, tmp);
            }
            return new Config(next, pageSize);
        }

        public Config withPageSize(int newSize) {
            return new Config(enabledIds, newSize == GRID_2X4 ? GRID_2X4 : GRID_2X3);
        }

        /** Serializa sin dependencias de org.json para mantener compatibilidad JVM pura. */
        public String serialize() {
            StringBuilder sb = new StringBuilder();
            sb.append("{\"pageSize\":").append(pageSize).append(",\"ids\":[");
            for (int i = 0; i < enabledIds.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append('"').append(escapeJson(enabledIds.get(i))).append('"');
            }
            sb.append("]}");
            return sb.toString();
        }

        /** Deserializa JSON de configuracion de controles con fallback seguro a los 6 por defecto. */
        public static Config deserialize(String json) {
            if (json == null || json.trim().isEmpty()) return defaults();
            int size = GRID_2X3;
            if (json.contains("\"pageSize\":8") || json.contains("\"pageSize\": 8")) {
                size = GRID_2X4;
            }
            List<String> ids = new ArrayList<String>();
            int arrStart = json.indexOf('[');
            int arrEnd = json.indexOf(']', arrStart >= 0 ? arrStart : 0);
            if (arrStart >= 0 && arrEnd > arrStart) {
                String body = json.substring(arrStart + 1, arrEnd);
                String[] parts = body.split(",");
                for (String p : parts) {
                    String s = p.trim();
                    if (s.startsWith("\"") && s.endsWith("\"") && s.length() >= 2) {
                        s = s.substring(1, s.length() - 1).trim();
                    }
                    if (!s.isEmpty() && BY_ID.containsKey(s) && !ids.contains(s)) {
                        ids.add(s);
                    }
                }
            }
            return new Config(ids, size);
        }
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private PhoneControlsCatalog() { }
}
