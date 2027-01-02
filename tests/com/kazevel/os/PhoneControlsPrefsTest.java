package com.kazevel.os;

/** Pruebas unitarias de PhoneControlsCatalog (catalogo completo, reordenamiento, paginacion 2x3/2x4, JSON). */
public final class PhoneControlsPrefsTest {

    private static void check(boolean c, String msg) {
        if (!c) throw new AssertionError("FALLO PhoneControls: " + msg);
    }

    public static void main(String[] args) {
        check(PhoneControlsCatalog.ALL_CONTROLS.size() >= 20, "catalog >= 20 controls: " + PhoneControlsCatalog.ALL_CONTROLS.size());
        PhoneControlsCatalog.Config def = PhoneControlsCatalog.Config.defaults();
        check(def.enabledIds.size() == 6 && def.pageSize == PhoneControlsCatalog.GRID_2X3 && def.pageCount() == 1, "default 2x3");

        // Habilitar Wi-Fi, Hotspot y Datos moviles -> 9 controles -> 2 paginas en 2x3 o 2x4
        PhoneControlsCatalog.Config c = def.toggleEnabled("wifi").toggleEnabled("hotspot").toggleEnabled("mobile_data");
        check(c.enabledIds.size() == 9, "9 enabled");
        check(c.pageCount() == 2, "2 pages in 2x3");
        check(c.itemsForPage(0).size() == 6 && c.itemsForPage(1).size() == 3, "page items 6+3");

        PhoneControlsCatalog.Config c8 = c.withPageSize(PhoneControlsCatalog.GRID_2X4);
        check(c8.itemsForPage(0).size() == 8 && c8.itemsForPage(1).size() == 1, "page items 8+1 in 2x4");

        // Reordenar
        PhoneControlsCatalog.Config moved = c8.moveUp("wifi").moveUp("wifi");
        check(moved.enabledIds.indexOf("wifi") == 4, "wifi moved up 2 slots: " + moved.enabledIds.indexOf("wifi"));

        // Serializacion / deserializacion round-trip
        String json = moved.serialize();
        PhoneControlsCatalog.Config restored = PhoneControlsCatalog.Config.deserialize(json);
        check(restored.pageSize == PhoneControlsCatalog.GRID_2X4, "roundtrip pageSize");
        check(restored.enabledIds.equals(moved.enabledIds), "roundtrip order");

        // Verificar degradacion segura Play para ajustes restringidos
        check(PhoneControlsCatalog.findById("wifi").isRestrictedSetting(), "wifi must be restricted");
        check(PhoneControlsCatalog.findById("hotspot").isRestrictedSetting(), "hotspot must be restricted");
        check(PhoneControlsCatalog.findById("airplane").isRestrictedSetting(), "airplane must be restricted");
        check(!PhoneControlsCatalog.findById("torch").isRestrictedSetting(), "torch must be direct");

        System.out.println("RESULTADO PhoneControlsPrefsTest: TODAS las pruebas aprobadas (" + PhoneControlsCatalog.ALL_CONTROLS.size() + " controles).");
    }
}
