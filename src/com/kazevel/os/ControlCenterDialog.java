package com.kazevel.os;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Centro de Control v2 (Kazevel OS v11): diseño limpio estilo One UI / CarPlay oscuro,
 * barra de busqueda instantanea en todas las categorias, 8 secciones cortas sin scroll eterno
 * y vista previa interactiva del velocimetro deslizable.
 */
final class ControlCenterDialog {

    private static final int BG_DARK = 0xF2080E1B;
    private static final int SIDEBAR_BG = 0xCC0C1425;
    private static final int CARD_BG = 0xCC111C31;
    private static final int CARD_STROKE = 0x4438BDF8;
    private static final int ACCENT = 0xFF38BDF8;
    private static final int CYAN = 0xFF22D3EE;
    private static final int GREEN = 0xFF10B981;
    private static final int PINK = 0xFFEC4899;
    private static final int AMBER = 0xFFF59E0B;
    private static final int MUTED = 0xFF94A3B8;

    private static final String[] CAT_NAMES = {
            "Temas", "Velocímetro", "Car Audio", "Navegación",
            "Celular y Air", "Vehículo", "Pantalla", "Sistema y OTA"
    };
    private static final int[] CAT_ICONS = {
            R.drawable.nv_grid, R.drawable.tb_gps, R.drawable.nv_equalizer, R.drawable.ic_nav,
            R.drawable.nv_phone, R.drawable.tb_home, R.drawable.nv_gear, R.drawable.tb_bell
    };

    private final WebHomeActivity a;
    private final LauncherPrefs prefs;
    private final McuAudio mcu;
    private final ScreenProfile sp;
    private final Dialog dialog;

    private final LinearLayout[] tabViews = new LinearLayout[CAT_NAMES.length];
    private final TextView[] tabLabels = new TextView[CAT_NAMES.length];
    private final ImageView[] tabIcons = new ImageView[CAT_NAMES.length];
    private final LinearLayout contentHost;
    private final ScrollView contentScroll;
    private final EditText searchInput;
    private int currentTab;
    private String searchQuery = "";

    private static final class SearchItem {
        final String title, sub, keywords;
        final int tab;
        final Runnable action;

        SearchItem(String title, String sub, String keywords, int tab, Runnable action) {
            this.title = title;
            this.sub = sub;
            this.keywords = keywords.toLowerCase(Locale.ROOT);
            this.tab = tab;
            this.action = action;
        }
    }

    private final List<SearchItem> searchIndex = new ArrayList<>();

    static void show(WebHomeActivity a, int initialTab) {
        new ControlCenterDialog(a, initialTab).open();
    }

    private ControlCenterDialog(WebHomeActivity activity, int initialTab) {
        this.a = activity;
        this.prefs = activity.prefs;
        this.mcu = McuAudio.get(activity);
        this.sp = ScreenProfile.of(activity);
        this.currentTab = Math.max(0, Math.min(CAT_NAMES.length - 1, initialTab));

        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout shell = new FrameLayout(a);
        shell.setBackground(roundRect(BG_DARK, CARD_STROKE, sp.px(22)));

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(sp.px(16), sp.px(12), sp.px(16), sp.px(12));
        shell.addView(root, new FrameLayout.LayoutParams(-1, -1));

        // ----- Cabecera con titulo + busqueda rapida + cerrar -----
        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(a);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(txt("Centro de Control", sp.titleSp + 2f, true, Color.WHITE));
        titleCol.addView(txt("Kazevel OS v11 · " + EditionCapabilities.editionLabel(a), 11f, false, MUTED));
        header.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1f));

        searchInput = new EditText(a);
        searchInput.setHint("Buscar ajuste (amp, alarma, tema, vol...)");
        searchInput.setHintTextColor(0xFF64748B);
        searchInput.setTextColor(Color.WHITE);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        searchInput.setSingleLine(true);
        searchInput.setPadding(sp.px(14), sp.px(8), sp.px(14), sp.px(8));
        searchInput.setBackground(roundRect(0xCC0F172A, 0x5538BDF8, sp.px(18)));
        LinearLayout.LayoutParams lpSearch = new LinearLayout.LayoutParams(
                sp.mode == ScreenProfile.Mode.COMPACT_LAND ? sp.px(260) : sp.px(320), sp.px(40));
        lpSearch.setMarginEnd(sp.px(10));
        header.addView(searchInput, lpSearch);

        ImageButton closeBtn = new ImageButton(a);
        closeBtn.setImageResource(android.R.drawable.ic_menu_close_clear_cancel);
        closeBtn.setColorFilter(Color.WHITE);
        closeBtn.setBackground(roundRect(0x33FFFFFF, 0x44FFFFFF, sp.px(20)));
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        header.addView(closeBtn, new LinearLayout.LayoutParams(sp.px(42), sp.px(42)));
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));

        // ----- Cuerpo: barra lateral (o pills en vertical) + contenido -----
        boolean portrait = (sp.mode == ScreenProfile.Mode.PORTRAIT);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(portrait ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpBody = new LinearLayout.LayoutParams(-1, 0, 1f);
        lpBody.topMargin = sp.px(12);
        root.addView(body, lpBody);

        LinearLayout nav = new LinearLayout(a);
        nav.setOrientation(portrait ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        nav.setPadding(sp.px(6), sp.px(6), sp.px(6), sp.px(6));
        nav.setBackground(roundRect(SIDEBAR_BG, 0x22FFFFFF, sp.px(16)));

        for (int i = 0; i < CAT_NAMES.length; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(a);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(sp.px(10), sp.px(8), sp.px(10), sp.px(8));
            item.setClickable(true);
            item.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                searchQuery = "";
                searchInput.setText("");
                selectTab(idx);
            });

            ImageView ic = new ImageView(a);
            ic.setImageResource(CAT_ICONS[i]);
            ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams lpIc = new LinearLayout.LayoutParams(sp.px(18), sp.px(18));
            lpIc.setMarginEnd(sp.px(9));
            item.addView(ic, lpIc);

            TextView tv = txt(CAT_NAMES[i], 12.5f, true, MUTED);
            tv.setSingleLine(true);
            item.addView(tv);

            tabViews[i] = item;
            tabIcons[i] = ic;
            tabLabels[i] = tv;
            LinearLayout.LayoutParams lpIt = new LinearLayout.LayoutParams(
                    portrait ? -2 : -1, sp.px(portrait ? 38 : 42));
            if (portrait) lpIt.setMarginEnd(sp.px(6));
            else lpIt.bottomMargin = sp.px(4);
            nav.addView(item, lpIt);
        }

        if (portrait) {
            android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(a);
            hsv.setHorizontalScrollBarEnabled(false);
            hsv.addView(nav);
            LinearLayout.LayoutParams lpN = new LinearLayout.LayoutParams(-1, -2);
            lpN.bottomMargin = sp.px(8);
            body.addView(hsv, lpN);
        } else {
            ScrollView nsv = new ScrollView(a);
            nsv.setVerticalScrollBarEnabled(false);
            nsv.addView(nav);
            LinearLayout.LayoutParams lpN = new LinearLayout.LayoutParams(sp.px(188), -1);
            lpN.setMarginEnd(sp.px(12));
            body.addView(nsv, lpN);
        }

        contentScroll = new ScrollView(a);
        contentScroll.setVerticalScrollBarEnabled(false);
        contentHost = new LinearLayout(a);
        contentHost.setOrientation(LinearLayout.VERTICAL);
        contentHost.setPadding(0, 0, sp.px(2), sp.px(16));
        contentScroll.addView(contentHost);
        body.addView(contentScroll, new LinearLayout.LayoutParams(0, -1, 1f));

        dialog.setContentView(shell);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            int dw = Math.round(sp.widthPx * 0.94f);
            int dh = Math.round(sp.heightPx * 0.92f);
            w.setLayout(dw, dh);
        }

        buildSearchIndex();
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                searchQuery = s != null ? s.toString().trim().toLowerCase(Locale.ROOT) : "";
                if (searchQuery.isEmpty()) selectTab(currentTab);
                else renderSearchResults(searchQuery);
            }
        });
        selectTab(currentTab);
    }

    private void open() {
        if (a.isFinishing()) return;
        Window w = dialog.getWindow();
        if (w != null) w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        dialog.show();
        if (w != null) {
            FullscreenHelper.apply(w);
            w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
    }

    private void buildSearchIndex() {
        searchIndex.add(new SearchItem("Temas y diseño", "Sound Stage Pro, Highway Motion, Modular Grid 2.0, Luxury...", "tema estilo diseño sound stage highway modular retro luxury split bento overland jdm", 0, () -> selectTab(0)));
        searchIndex.add(new SearchItem("Iluminación Día / Noche", "Automático, luces, hora, día o noche", "dia noche iluminacion brillo oscuro claro tema", 0, () -> selectTab(0)));
        searchIndex.add(new SearchItem("Foto del vehículo", "Cambiar variante o cargar tu propia imagen", "carro auto foto imagen variante", 0, () -> { dialog.dismiss(); HomeDialogs.showCarPicker(a); }));
        searchIndex.add(new SearchItem("Estilo de velocímetro", "6 diseños intercambiables por deslizamiento", "velocimetro dial aguja hud digital shift bar spl ring", 1, () -> selectTab(1)));
        searchIndex.add(new SearchItem("Unidades y escala", "km/h o mph, escala máxima 160 / 200 / 240", "kmh mph unidad escala velocidad maxima", 1, () -> selectTab(1)));
        searchIndex.add(new SearchItem("Atmósfera de carretera", "EV Dark, Synthwave 80s o Day Pearl", "carretera road ev synthwave 80s day pearl", 1, () -> selectTab(1)));
        searchIndex.add(new SearchItem("Preset Modular Grid 2.0", "Tesla Road, Bento Map, Clean Light o Car Audio", "modular preset tesla bento clean light", 1, () -> selectTab(1)));
        searchIndex.add(new SearchItem("Amplificador externo (AMP)", "Encender o apagar salida remota MCU", "amp amplificador potencia externo on off", 2, () -> selectTab(2)));
        searchIndex.add(new SearchItem("Volumen maestro y Mute", "Control directo MCU y HUD", "volumen mute silencio audio sonido", 2, () -> selectTab(2)));
        searchIndex.add(new SearchItem("Volumen en el dock (− N +)", "Mostrar u ocultar control rápido en la barra inferior", "dock volumen barra inferior inline", 2, () -> selectTab(2)));
        searchIndex.add(new SearchItem("Ecualizador y Loudness", "Abrir EQ nativo y activar Loudness DSP", "eq ecualizador loudness dsp bajos sonido", 2, () -> selectTab(2)));
        searchIndex.add(new SearchItem("Mapa y Navegación", "Waze, Google Maps y descarga offline", "mapa waze google maps offline descarga", 3, () -> selectTab(3)));
        searchIndex.add(new SearchItem("Multiventana / Freeform", "Ventana sobrepuesta y diagnóstico SDK", "ventana multiventana freeform split pantalla dividida", 3, () -> selectTab(3)));
        searchIndex.add(new SearchItem("Alarma Bluetooth (Opcional)", "Activar/desactivar control de alarma con Kazevel Air", "alarma bt bluetooth puertas abrir cerrar", 4, () -> selectTab(4)));
        searchIndex.add(new SearchItem("Kazevel Air / Celular", "Código QR, notificaciones, llamadas y Viajes/Valet", "celular air telefono qr notificaciones llamadas valet viajes", 4, () -> selectTab(4)));
        searchIndex.add(new SearchItem("Odómetro y combustible", "Kilometraje actual, litros y capacidad del tanque", "odometro kilometraje combustible tanque litros gasolina", 5, () -> selectTab(5)));
        searchIndex.add(new SearchItem("Barra Liquid Glass", "Barra superior dinámica y reloj flotante", "barra estado liquid glass reloj flotante", 6, () -> selectTab(6)));
        searchIndex.add(new SearchItem("Orientación de pantalla", "Horizontal fija o adaptable (tablet/celular)", "orientacion horizontal vertical rotar tablet celular", 6, () -> selectTab(6)));
        searchIndex.add(new SearchItem("Accesos rápidos", "Teléfono, EQ, Radio, BT y Música local", "accesos botones shortcuts telefono radio", 6, () -> selectTab(6)));
        searchIndex.add(new SearchItem("Actualización OTA", "Buscar e instalar nueva versión de Kazevel OS", "ota actualizar version nube release", 7, () -> selectTab(7)));
        searchIndex.add(new SearchItem("Voces, respaldo y soporte", "Ajustes clásicos avanzados y QR de GreSoft", "voz voces respaldo soporte qr clasico licencia", 7, () -> { dialog.dismiss(); SettingsDialog.showClassic(a, 4); }));
    }

    private void renderSearchResults(String q) {
        contentHost.removeAllViews();
        contentScroll.scrollTo(0, 0);
        int hits = 0;
        for (SearchItem item : searchIndex) {
            if (item.title.toLowerCase(Locale.ROOT).contains(q)
                    || item.sub.toLowerCase(Locale.ROOT).contains(q)
                    || item.keywords.contains(q)) {
                hits++;
                LinearLayout c = card(item.title, item.sub + " · " + CAT_NAMES[item.tab]);
                c.setClickable(true);
                c.setOnClickListener(v -> {
                    searchInput.setText("");
                    item.action.run();
                });
                contentHost.addView(c, lpCard());
            }
        }
        if (hits == 0) {
            contentHost.addView(card("Sin resultados", "Prueba con: tema, amp, vol, mapa, alarma, ota o barra."), lpCard());
        }
    }

    private void selectTab(int idx) {
        currentTab = idx;
        for (int i = 0; i < CAT_NAMES.length; i++) {
            boolean sel = (i == idx);
            tabViews[i].setBackground(sel ? roundRect(0x3338BDF8, ACCENT, sp.px(12)) : null);
            tabLabels[i].setTextColor(sel ? Color.WHITE : MUTED);
            tabIcons[i].setColorFilter(sel ? CYAN : MUTED);
        }
        contentHost.removeAllViews();
        contentScroll.scrollTo(0, 0);
        switch (idx) {
            case 0: buildThemesTab(); break;
            case 1: buildGaugeRoadTab(); break;
            case 2: buildAudioTab(); break;
            case 3: buildNavTab(); break;
            case 4: buildPhoneAirTab(); break;
            case 5: buildVehicleTab(); break;
            case 6: buildDisplayTab(); break;
            case 7: buildSystemTab(); break;
        }
    }

    // ---------- 0: TEMAS ----------
    private void buildThemesTab() {
        contentHost.addView(sectionHeader("Elige tu tablero"), lpGap(4));
        ThemeConfig.StyleInfo[] styles = ThemeConfig.AVAILABLE_STYLES;
        String current = prefs.themeStyle();
        if (ThemeConfig.STYLE_RETRO.equals(current)) current = ThemeConfig.STYLE_HIGHWAY;

        for (int i = 0; i < styles.length; i += 2) {
            LinearLayout r = new LinearLayout(a);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.addView(themeCard(styles[i], styles[i].id.equals(current)), lpHalf(sp.px(8)));
            if (i + 1 < styles.length) {
                r.addView(themeCard(styles[i + 1], styles[i + 1].id.equals(current)), lpHalf(0));
            } else {
                r.addView(new View(a), lpHalf(0));
            }
            contentHost.addView(r, lpCard());
        }

        LinearLayout cLight = card("Iluminación Día / Noche", "Afecta a los temas adaptables y al mapa.");
        LinearLayout rL = row();
        String tm = prefs.themeMode();
        addChip(rL, "Auto", LauncherPrefs.THEME_AUTO.equals(tm), () -> { prefs.setThemeMode(LauncherPrefs.THEME_AUTO); a.applyTheme(); selectTab(0); });
        addChip(rL, "Luces", LauncherPrefs.THEME_LIGHTS.equals(tm), () -> { prefs.setThemeMode(LauncherPrefs.THEME_LIGHTS); a.applyTheme(); selectTab(0); });
        addChip(rL, "Hora", LauncherPrefs.THEME_CLOCK.equals(tm), () -> { prefs.setThemeMode(LauncherPrefs.THEME_CLOCK); a.applyTheme(); selectTab(0); });
        addChip(rL, "Día", LauncherPrefs.THEME_DAY.equals(tm), () -> { prefs.setThemeMode(LauncherPrefs.THEME_DAY); a.applyTheme(); selectTab(0); });
        addChip(rL, "Noche", LauncherPrefs.THEME_NIGHT.equals(tm), () -> { prefs.setThemeMode(LauncherPrefs.THEME_NIGHT); a.applyTheme(); selectTab(0); });
        cLight.addView(rL);
        contentHost.addView(cLight, lpCard());

        LinearLayout cCar = card("Vehículo en pantalla", "Elige variante visual o importa tu propia foto.");
        LinearLayout rC = row();
        addActionBtn(rC, "Elegir auto / foto", ACCENT, () -> { dialog.dismiss(); HomeDialogs.showCarPicker(a); });
        addActionBtn(rC, "Importar pack ZIP", 0xFF334155, () -> { dialog.dismiss(); HomeDialogs.showZipImporter(a); });
        cCar.addView(rC);
        contentHost.addView(cCar, lpCard());
    }

    private View themeCard(ThemeConfig.StyleInfo info, boolean selected) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));
        c.setBackground(roundRect(selected ? 0x3322D3EE : CARD_BG,
                selected ? CYAN : 0x33FFFFFF, sp.px(14)));
        c.setClickable(true);
        c.setOnClickListener(v -> {
            prefs.setThemeStyle(info.id);
            a.reloadPackAndTheme();
            selectTab(0);
        });
        TextView t = txt((selected ? "● " : "") + info.name, 13.5f, true, selected ? Color.WHITE : 0xFFE2E8F0);
        TextView d = txt(info.description, 10.5f, false, MUTED);
        d.setMaxLines(2);
        c.addView(t);
        LinearLayout.LayoutParams lpD = new LinearLayout.LayoutParams(-1, -2);
        lpD.topMargin = sp.px(3);
        c.addView(d, lpD);
        return c;
    }

    // ---------- 1: VELOCIMETRO Y CARRETERA ----------
    private void buildGaugeRoadTab() {
        String activeTheme = prefs.themeStyle();
        if (ThemeConfig.STYLE_RETRO.equals(activeTheme)) activeTheme = ThemeConfig.STYLE_HIGHWAY;
        final String themeKey = activeTheme;

        LinearLayout cPrev = card("Vista previa en vivo (puedes deslizarlo)",
                "Tu estilo favorito se guarda independientemente para cada tema.");
        SpeedometerView preview = new SpeedometerView(a, themeKey);
        preview.bindTheme(themeKey, SpeedometerView.Style.DIAL, CYAN, PINK, false);
        preview.setSpeed(92);
        preview.setAudioLevel(0.65f);
        LinearLayout.LayoutParams lpPv = new LinearLayout.LayoutParams(-1, sp.px(170));
        lpPv.topMargin = sp.px(6);
        cPrev.addView(preview, lpPv);

        LinearLayout rStyles1 = row();
        LinearLayout rStyles2 = row();
        SpeedometerView.Style[] all = SpeedometerView.Style.values();
        for (int i = 0; i < all.length; i++) {
            final SpeedometerView.Style st = all[i];
            LinearLayout target = i < 3 ? rStyles1 : rStyles2;
            addChip(target, st.label, preview.style() == st, () -> {
                preview.setStyle(st, true, true);
                a.reloadPackAndTheme();
                selectTab(1);
            });
        }
        cPrev.addView(rStyles1);
        cPrev.addView(rStyles2);
        contentHost.addView(cPrev, lpCard());

        LinearLayout cUnit = card("Unidad y escala máxima", "Se aplica a todos los velocímetros y a la carretera animada.");
        LinearLayout rU = row();
        boolean mph = prefs.speedUnitMph();
        addChip(rU, "km/h", !mph, () -> { prefs.setSpeedUnitMph(false); a.reloadPackAndTheme(); selectTab(1); });
        addChip(rU, "mph", mph, () -> { prefs.setSpeedUnitMph(true); a.reloadPackAndTheme(); selectTab(1); });
        int max = prefs.gaugeMaxKmh();
        addChip(rU, "160", max == 160, () -> { prefs.setGaugeMaxKmh(160); a.reloadPackAndTheme(); selectTab(1); });
        addChip(rU, "200", max == 200, () -> { prefs.setGaugeMaxKmh(200); a.reloadPackAndTheme(); selectTab(1); });
        addChip(rU, "240", max == 240, () -> { prefs.setGaugeMaxKmh(240); a.reloadPackAndTheme(); selectTab(1); });
        cUnit.addView(rU);
        contentHost.addView(cUnit, lpCard());

        LinearLayout cRoad = card("Highway Motion y Modular Grid 2.0", "Elige la atmósfera de carretera y tu preset favorito.");
        LinearLayout rR = row();
        String atm = prefs.roadAtmosphere();
        addChip(rR, "EV Dark", "ev_dark".equals(atm), () -> { prefs.setRoadAtmosphere("ev_dark"); a.reloadPackAndTheme(); selectTab(1); });
        addChip(rR, "Synthwave 80s", "synthwave_80s".equals(atm), () -> { prefs.setRoadAtmosphere("synthwave_80s"); a.reloadPackAndTheme(); selectTab(1); });
        addChip(rR, "Day Pearl", "day_pearl".equals(atm), () -> { prefs.setRoadAtmosphere("day_pearl"); a.reloadPackAndTheme(); selectTab(1); });
        cRoad.addView(rR);
        LinearLayout rP = row();
        String mp = prefs.modularPreset();
        addChip(rP, "Tesla Road", "tesla_road".equals(mp), () -> { prefs.setModularPreset("tesla_road"); a.reloadPackAndTheme(); selectTab(1); });
        addChip(rP, "Bento Map", "bento_map".equals(mp), () -> { prefs.setModularPreset("bento_map"); a.reloadPackAndTheme(); selectTab(1); });
        addChip(rP, "Clean Light", "clean_light".equals(mp), () -> { prefs.setModularPreset("clean_light"); a.reloadPackAndTheme(); selectTab(1); });
        addChip(rP, "Car Audio", "car_audio".equals(mp), () -> { prefs.setModularPreset("car_audio"); a.reloadPackAndTheme(); selectTab(1); });
        cRoad.addView(rP);
        contentHost.addView(cRoad, lpCard());
    }

    // ---------- 2: CAR AUDIO ----------
    private void buildAudioTab() {
        LinearLayout cAmp = card("Amplificador externo (MCU Jancar)",
                mcu.isMcuAvailable() ? "Control real por ISystem (TX 36) sincronizado con Configuración del coche."
                        : "Requiere radio con hardware MCU Jancar.");
        addSwitchRow(cAmp, "Habilitar amplificador de potencia externo", mcu.isExternalAmpOn(), on -> {
            mcu.setExternalAmp(on);
            Toast.makeText(a, on ? "Amplificador encendido" : "Amplificador apagado", Toast.LENGTH_SHORT).show();
            a.reloadPackAndTheme();
        });
        contentHost.addView(cAmp, lpCard());

        LinearLayout cVol = card("Volumen maestro y Dock", "Controla el volumen real desde aquí o desde el dock inferior.");
        LinearLayout rV = row();
        final TextView volLabel = txt(mcu.isMuted() ? "MUTE" : ("Vol: " + mcu.getVolume() + " / " + mcu.getMaxVolume()), 15f, true, CYAN);
        volLabel.setGravity(Gravity.CENTER);
        addActionBtn(rV, "−", 0xFF1E293B, () -> {
            int v = mcu.stepVolume(-2);
            volLabel.setText(mcu.isMuted() ? "MUTE" : ("Vol: " + v + " / " + mcu.getMaxVolume()));
        });
        rV.addView(volLabel, new LinearLayout.LayoutParams(0, sp.px(40), 1.3f));
        addActionBtn(rV, "MUTE", 0xFF334155, () -> {
            int v = mcu.toggleMute();
            volLabel.setText(mcu.isMuted() ? "MUTE" : ("Vol: " + v + " / " + mcu.getMaxVolume()));
        });
        addActionBtn(rV, "+", 0xFF1E293B, () -> {
            int v = mcu.stepVolume(2);
            volLabel.setText(mcu.isMuted() ? "MUTE" : ("Vol: " + v + " / " + mcu.getMaxVolume()));
        });
        cVol.addView(rV);
        addSwitchRow(cVol, "Mostrar control − [N] + en el dock inferior", prefs.dockVolumeEnabled(), on -> {
            prefs.setDockVolumeEnabled(on);
            a.reloadPackAndTheme();
        });
        addSwitchRow(cVol, "HUD flotante al cambiar volumen", prefs.volumeHudEnabled(), prefs::setVolumeHudEnabled);
        contentHost.addView(cVol, lpCard());

        LinearLayout cDsp = card("DSP, Ecualizador y SCV", "Ajustes avanzados de sonido automotriz.");
        LinearLayout rD = row();
        addActionBtn(rD, "Abrir Ecualizador", 0xFF7C3AED, () -> { dialog.dismiss(); a.openSlot(LauncherPrefs.SHORTCUT_EQ, "Ecualizador"); });
        addActionBtn(rD, "Activar Loudness", 0xFF0E7490, () -> { LoudnessInit.apply(a); Toast.makeText(a, "Loudness activado en DSP", Toast.LENGTH_SHORT).show(); });
        addActionBtn(rD, "Configurar SCV", 0xFF334155, () -> { dialog.dismiss(); SettingsDialog.showClassic(a, 1); });
        cDsp.addView(rD);
        contentHost.addView(cDsp, lpCard());
    }

    // ---------- 3: NAVEGACION ----------
    private void buildNavTab() {
        LinearLayout cNav = card("App de navegación y mapa offline", "Usa Waze, Google Maps o el mapa propio sin conexión.");
        LinearLayout rN = row();
        addActionBtn(rN, "Elegir navegador", ACCENT, () -> { dialog.dismiss(); HomeDialogs.showNavChooser(a); });
        boolean installed = MapDownloader.get(a).installed();
        addActionBtn(rN, installed ? "Mapa offline ✓" : "Descargar mapa", installed ? GREEN : 0xFF334155, () -> {
            dialog.dismiss();
            SettingsDialog.showClassic(a, 1);
        });
        cNav.addView(rN);
        contentHost.addView(cNav, lpCard());

        LinearLayout cWin = card("Multiventana / Ventana sobrepuesta", FreeformHost.capabilitySummary(a, prefs.freeformMode()));
        LinearLayout rW = row();
        int fm = prefs.freeformMode();
        addChip(rW, "Automático", fm == FreeformHost.MODE_AUTO, () -> { prefs.setFreeformMode(FreeformHost.MODE_AUTO); a.syncThemeWindow(); selectTab(3); });
        addChip(rW, "Desactivado", fm == FreeformHost.MODE_OFF, () -> { prefs.setFreeformMode(FreeformHost.MODE_OFF); a.syncThemeWindow(); selectTab(3); });
        addChip(rW, "Forzar Freeform", fm == FreeformHost.MODE_FORCE_FREEFORM, () -> { prefs.setFreeformMode(FreeformHost.MODE_FORCE_FREEFORM); a.syncThemeWindow(); selectTab(3); });
        cWin.addView(rW);
        if (EditionCapabilities.hasAccessibility(a)) {
            boolean accOn = NavAccessibilityService.isRunning();
            LinearLayout rA = row();
            addActionBtn(rA, accOn ? "Accesibilidad: ON" : "Activar Accesibilidad", accOn ? GREEN : AMBER, () -> {
                dialog.dismiss();
                try { a.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception ignored) { }
            });
            addActionBtn(rA, "Reintentar ventanas", 0xFF334155, () -> {
                FreeformHost.clearFailures(a);
                Toast.makeText(a, "Historial reiniciado", Toast.LENGTH_SHORT).show();
            });
            cWin.addView(rA);
        }
        contentHost.addView(cWin, lpCard());
    }

    // ---------- 4: CELULAR Y KAZEVEL AIR ----------
    private void buildPhoneAirTab() {
        LinearLayout cAlarm = card("Alarma vehicular Bluetooth (Opcional)",
                "Desactivada por defecto: actívala solo si tu carro usa alarma BLE compatible.");
        addSwitchRow(cAlarm, "Activar módulo de alarma Bluetooth", prefs.btAlarmEnabled(), on -> {
            prefs.setBtAlarmEnabled(on);
            if (on) prefs.setShowAlarmButtons(true);
            a.syncAlarmWidget();
            a.reloadPackAndTheme();
        });
        addSwitchRow(cAlarm, "Mostrar botones en pantalla", prefs.showAlarmButtons(), on -> {
            prefs.setShowAlarmButtons(on);
            a.syncAlarmWidget();
            a.reloadPackAndTheme();
        });
        contentHost.addView(cAlarm, lpCard());

        LinearLayout cAir = card("Kazevel Air · Puente Celular → Radio",
                "Notificaciones, llamadas entrantes, búsqueda del celular, viajes y código QR.");
        LinearLayout rA = row();
        addActionBtn(rA, "Mi Celular", ACCENT, () -> { dialog.dismiss(); PhoneHubDialog.show(a, 0); });
        addActionBtn(rA, "Viajes y Valet", PINK, () -> { dialog.dismiss(); TripValetDialog.show(a); });
        addActionBtn(rA, "QR / Vincular Air", GREEN, () -> { dialog.dismiss(); SettingsDialog.showClassic(a, 3); });
        cAir.addView(rA);
        contentHost.addView(cAir, lpCard());
    }

    // ---------- 5: VEHICULO ----------
    private void buildVehicleTab() {
        LinearLayout cVeh = card("Odómetro y combustible",
                String.format(Locale.US, "Odómetro: %d km · Trip: %.1f km · Tanque: %.1f / %.0f L",
                        Odometer.currentKm(a), prefs.trip(), prefs.liters(), prefs.tankCapacity()));
        LinearLayout rV = row();
        addActionBtn(rV, "Editar Odómetro", AMBER, () -> { dialog.dismiss(); HomeDialogs.showOdometer(a); });
        addActionBtn(rV, "Editar Combustible", GREEN, () -> { dialog.dismiss(); HomeDialogs.showFuel(a); });
        addActionBtn(rV, "Reiniciar Trip", 0xFF334155, () -> { dialog.dismiss(); HomeDialogs.confirmTripReset(a); });
        cVeh.addView(rV);

        LinearLayout rCap = row();
        addActionBtn(rCap, "Tanque −1 L", 0xFF1E293B, () -> { prefs.setTankCapacity(prefs.tankCapacity() - 1f); selectTab(5); });
        addActionBtn(rCap, "Tanque +1 L", 0xFF1E293B, () -> { prefs.setTankCapacity(prefs.tankCapacity() + 1f); selectTab(5); });
        addActionBtn(rCap, "Nombre / Conductores", 0xFF334155, () -> { dialog.dismiss(); SettingsDialog.showClassic(a, 2); });
        cVeh.addView(rCap);
        contentHost.addView(cVeh, lpCard());
    }

    // ---------- 6: PANTALLA Y BARRA ----------
    private void buildDisplayTab() {
        LinearLayout cBar = card("Barra superior Liquid Glass", "Controla cuándo se muestra la barra y el reloj flotante.");
        LinearLayout rB = row();
        int bm = prefs.topBarMode();
        addChip(rB, "Barra + Reloj", bm == LauncherPrefs.TOPBAR_ALWAYS, () -> { prefs.setTopBarMode(LauncherPrefs.TOPBAR_ALWAYS); TopStatusBar.update(a); selectTab(6); });
        addChip(rB, "Solo inicio", bm == LauncherPrefs.TOPBAR_OUTSIDE, () -> { prefs.setTopBarMode(LauncherPrefs.TOPBAR_OUTSIDE); TopStatusBar.update(a); selectTab(6); });
        addChip(rB, "Desactivada", bm == LauncherPrefs.TOPBAR_OFF, () -> { prefs.setTopBarMode(LauncherPrefs.TOPBAR_OFF); TopStatusBar.update(a); selectTab(6); });
        cBar.addView(rB);
        contentHost.addView(cBar, lpCard());

        LinearLayout cOri = card("Orientación de pantalla", "Por defecto horizontal; activa 'Adaptable' en celulares o tablets verticales.");
        LinearLayout rO = row();
        boolean lockLand = prefs.forceLandscape();
        addChip(rO, "Horizontal (fija)", lockLand, () -> { prefs.setForceLandscape(true); a.applyOrientation(); selectTab(6); });
        addChip(rO, "Adaptable (H / V)", !lockLand, () -> { prefs.setForceLandscape(false); a.applyOrientation(); selectTab(6); });
        cOri.addView(rO);
        contentHost.addView(cOri, lpCard());

        LinearLayout cSc = card("Accesos directos del Dock", "Configura qué app abre cada botón.");
        LinearLayout rS = row();
        addActionBtn(rS, "Teléfono", 0xFF1E293B, () -> { dialog.dismiss(); HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_PHONE, "Teléfono", null); });
        addActionBtn(rS, "Ecualizador", 0xFF1E293B, () -> { dialog.dismiss(); HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_EQ, "Ecualizador", null); });
        addActionBtn(rS, "Radio FM", 0xFF1E293B, () -> { dialog.dismiss(); HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_RADIO, "Radio FM", null); });
        addActionBtn(rS, "Bluetooth", 0xFF1E293B, () -> { dialog.dismiss(); HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_BT, "Bluetooth", null); });
        cSc.addView(rS);
        contentHost.addView(cSc, lpCard());
    }

    // ---------- 7: SISTEMA Y OTA ----------
    private void buildSystemTab() {
        int curCode = RemoteManager.currentVersionCode(a);
        String curName = RemoteManager.currentVersionName(a);
        int avail = prefs.otaAvailableCode();
        LinearLayout cOta = card("Versión y Actualizaciones OTA",
                "Instalada: v" + curName + " (" + curCode + ") · Edición " + EditionCapabilities.editionLabel(a)
                        + (avail > curCode ? (" · ¡Disponible v" + prefs.otaAvailableName() + "!") : ""));
        LinearLayout rO = row();
        addActionBtn(rO, "Buscar actualización", ACCENT, () -> {
            Toast.makeText(a, "Comprobando...", Toast.LENGTH_SHORT).show();
            RemoteManager.syncNow(a, prefs, true, (ok, summary) ->
                    Toast.makeText(a, summary != null ? summary : (ok ? "Actualizado" : "Sin conexión"), Toast.LENGTH_SHORT).show());
        });
        if (avail > curCode) {
            addActionBtn(rO, "Instalar v" + prefs.otaAvailableName(), GREEN, () ->
                    RemoteManager.downloadAndInstallOta(a, prefs, (ok, msg) ->
                            Toast.makeText(a, msg != null ? msg : "", Toast.LENGTH_SHORT).show()));
        }
        cOta.addView(rO);
        contentHost.addView(cOta, lpCard());

        LinearLayout cAdv = card("Avanzado, Voces y Soporte",
                "Accede a herramientas detalladas: catálogo de voces, reportes, licencia y QR de GreSoft Automotive.");
        LinearLayout rA = row();
        addActionBtn(rA, "Voces / Conductores", 0xFF334155, () -> { dialog.dismiss(); SettingsDialog.showClassic(a, 1); });
        addActionBtn(rA, "Licencia y Soporte QR", 0xFF0E7490, () -> { dialog.dismiss(); SettingsDialog.showClassic(a, 4); });
        cAdv.addView(rA);
        contentHost.addView(cAdv, lpCard());
    }

    // ---------- Helpers UI ----------
    private LinearLayout card(String title, String sub) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(sp.px(14), sp.px(11), sp.px(14), sp.px(11));
        c.setBackground(roundRect(CARD_BG, 0x2AFFFFFF, sp.px(15)));
        c.addView(txt(title, 13.5f, true, Color.WHITE));
        if (sub != null && !sub.isEmpty()) {
            TextView s = txt(sub, 11f, false, MUTED);
            LinearLayout.LayoutParams lpS = new LinearLayout.LayoutParams(-1, -2);
            lpS.topMargin = sp.px(2);
            c.addView(s, lpS);
        }
        return c;
    }

    private TextView sectionHeader(String text) {
        return txt(text.toUpperCase(Locale.ROOT), 11f, true, CYAN);
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = sp.px(8);
        r.setLayoutParams(lp);
        return r;
    }

    private void addChip(LinearLayout r, String label, boolean sel, Runnable onClick) {
        TextView tv = txt(label, 12f, true, sel ? Color.WHITE : 0xFFE2E8F0);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(sp.px(10), sp.px(8), sp.px(10), sp.px(8));
        tv.setBackground(roundRect(sel ? ACCENT : 0xFF1E293B, sel ? CYAN : 0x33FFFFFF, sp.px(12)));
        tv.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, sp.px(38), 1f);
        if (r.getChildCount() > 0) lp.setMarginStart(sp.px(6));
        r.addView(tv, lp);
    }

    private void addActionBtn(LinearLayout r, String label, int bg, Runnable onClick) {
        TextView tv = txt(label, 12f, true, Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(sp.px(10), sp.px(8), sp.px(10), sp.px(8));
        tv.setBackground(roundRect(bg, 0x44FFFFFF, sp.px(12)));
        tv.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, sp.px(40), 1f);
        if (r.getChildCount() > 0) lp.setMarginStart(sp.px(6));
        r.addView(tv, lp);
    }

    private interface BoolCb { void onChanged(boolean value); }

    private void addSwitchRow(LinearLayout parent, String label, boolean checked, BoolCb cb) {
        LinearLayout r = row();
        TextView tv = txt(label, 12.5f, false, 0xFFE2E8F0);
        r.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch sw = new Switch(a);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener((btn, isChecked) -> cb.onChanged(isChecked));
        r.addView(sw);
        parent.addView(r);
    }

    private GradientDrawable roundRect(int fill, int stroke, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(r);
        g.setStroke(Math.max(1, sp.px(1)), stroke);
        return g;
    }

    private TextView txt(String s, float spSz, boolean bold, int color) {
        TextView tv = new TextView(a);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSz);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private LinearLayout.LayoutParams lpCard() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = sp.px(8);
        return lp;
    }

    private LinearLayout.LayoutParams lpGap(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = sp.px(dp);
        return lp;
    }

    private LinearLayout.LayoutParams lpHalf(int endMarginPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMarginEnd(endMarginPx);
        return lp;
    }
}
