package com.kazevel.os;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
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
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Centro de Control v3 (Kazevel OS v11): Cockpit automotriz visual de bajo texto.
 *  - Cabecera persistente con controles en vivo: AMP ON/OFF, MUTE/VOL, Día/Noche y búsqueda rápida.
 *  - Carrusel horizontal deslizable con miniaturas REALES de los 10 temas (cero párrafos).
 *  - Barra contextual de variantes (Open Show / SPL Carbon, EV / Synthwave / Day Pearl, presets Modular).
 *  - Consola visual de Velocímetro (slider 0–200 km/h en vivo) y Car Audio (domo AMP + perilla cromada).
 */
final class ControlCenterDialog {

    private static final int BG_DARK = 0xF4060B16;
    private static final int SIDEBAR_BG = 0xD80A1120;
    private static final int CARD_BG = 0xCC0E182C;
    private static final int CARD_STROKE = 0x3338BDF8;
    private static final int ACCENT = 0xFF0EA5E9;
    private static final int CYAN = 0xFF00F0FF;
    private static final int GREEN = 0xFF10B981;
    private static final int LIME = 0xFF39FF14;
    private static final int PINK = 0xFFFF007A;
    private static final int RED = 0xFFFF1E42;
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
    private final View[] tabBars = new View[CAT_NAMES.length];
    private final TextView[] tabLabels = new TextView[CAT_NAMES.length];
    private final ImageView[] tabIcons = new ImageView[CAT_NAMES.length];
    private final LinearLayout contentHost;
    private final ScrollView contentScroll;
    private final EditText searchInput;

    // Pills persistentes en la cabecera cockpit
    private final TextView hdrAmpPill;
    private final TextView hdrVolPill;
    private final TextView hdrDayNightPill;
    private final TextView hdrTierPill;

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
        root.setPadding(sp.px(14), sp.px(10), sp.px(14), sp.px(10));
        shell.addView(root, new FrameLayout.LayoutParams(-1, -1));

        // ----- Cabecera cockpit persistente con quick-toggles en vivo -----
        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        View brandBar = new View(a);
        brandBar.setBackground(roundRect(CYAN, CYAN, sp.px(3)));
        LinearLayout.LayoutParams lpBb = new LinearLayout.LayoutParams(sp.px(4), sp.px(28));
        lpBb.setMarginEnd(sp.px(9));
        header.addView(brandBar, lpBb);

        LinearLayout titleCol = new LinearLayout(a);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(txt("Centro de Control", 16.5f, true, Color.WHITE));
        titleCol.addView(txt("Kazevel OS · " + EditionCapabilities.editionLabel(a), 10f, false, MUTED));
        header.addView(titleCol, new LinearLayout.LayoutParams(-2, -2));

        // Quick toggles centrales (AMP / VOL / DIA-NOCHE)
        LinearLayout quickStrip = new LinearLayout(a);
        quickStrip.setOrientation(LinearLayout.HORIZONTAL);
        quickStrip.setGravity(Gravity.CENTER);
        hdrAmpPill = quickPill("AMP", GREEN, () -> {
            boolean next = mcu.toggleExternalAmp();
            refreshHeaderPills();
            Toast.makeText(a, next ? "AMP encendido" : "AMP apagado", Toast.LENGTH_SHORT).show();
            if (currentTab == 2) selectTab(2);
        });
        hdrVolPill = quickPill("VOL", CYAN, () -> {
            mcu.toggleMute();
            refreshHeaderPills();
            if (currentTab == 2) selectTab(2);
        });
        hdrDayNightPill = quickPill("AUTO", AMBER, () -> {
            String tm = prefs.themeMode();
            String next = LauncherPrefs.THEME_AUTO.equals(tm) ? LauncherPrefs.THEME_DAY
                    : (LauncherPrefs.THEME_DAY.equals(tm) ? LauncherPrefs.THEME_NIGHT : LauncherPrefs.THEME_AUTO);
            prefs.setThemeMode(next);
            a.applyTheme();
            refreshHeaderPills();
            if (currentTab == 0) selectTab(0);
        });
        hdrTierPill = quickPill("FREE", 0xFFF59E0B, () -> TierManager.showProDialog(a, null, () -> {
            refreshHeaderPills();
            selectTab(currentTab);
        }));
        quickStrip.addView(hdrAmpPill, lpMarginEnd(sp.px(5)));
        quickStrip.addView(hdrVolPill, lpMarginEnd(sp.px(5)));
        quickStrip.addView(hdrDayNightPill, lpMarginEnd(sp.px(5)));
        quickStrip.addView(hdrTierPill);
        LinearLayout.LayoutParams lpQs = new LinearLayout.LayoutParams(0, -2, 1f);
        lpQs.setMarginStart(sp.px(10));
        lpQs.setMarginEnd(sp.px(10));
        header.addView(quickStrip, lpQs);

        searchInput = new EditText(a);
        searchInput.setHint("Buscar...");
        searchInput.setHintTextColor(0xFF64748B);
        searchInput.setTextColor(Color.WHITE);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        searchInput.setSingleLine(true);
        searchInput.setPadding(sp.px(12), sp.px(6), sp.px(12), sp.px(6));
        searchInput.setBackground(roundRect(0xCC0F172A, 0x4438BDF8, sp.px(18)));
        LinearLayout.LayoutParams lpSearch = new LinearLayout.LayoutParams(
                sp.mode == ScreenProfile.Mode.COMPACT_LAND ? sp.px(170) : sp.px(220), sp.px(36));
        lpSearch.setMarginEnd(sp.px(8));
        header.addView(searchInput, lpSearch);

        ImageButton closeBtn = new ImageButton(a);
        closeBtn.setImageResource(android.R.drawable.ic_menu_close_clear_cancel);
        closeBtn.setColorFilter(Color.WHITE);
        closeBtn.setBackground(roundRect(0x28FFFFFF, 0x44FFFFFF, sp.px(19)));
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        header.addView(closeBtn, new LinearLayout.LayoutParams(sp.px(38), sp.px(38)));
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));

        // ----- Cuerpo: riel lateral con indicador luminoso + escenario de contenido -----
        boolean portrait = (sp.mode == ScreenProfile.Mode.PORTRAIT);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(portrait ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpBody = new LinearLayout.LayoutParams(-1, 0, 1f);
        lpBody.topMargin = sp.px(10);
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
            item.setPadding(sp.px(6), sp.px(6), sp.px(10), sp.px(6));
            item.setClickable(true);
            item.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                searchQuery = "";
                searchInput.setText("");
                selectTab(idx);
            });

            View ind = new View(a);
            ind.setBackground(roundRect(CYAN, CYAN, sp.px(2)));
            LinearLayout.LayoutParams lpInd = new LinearLayout.LayoutParams(sp.px(3), sp.px(22));
            lpInd.setMarginEnd(sp.px(7));
            item.addView(ind, lpInd);

            ImageView ic = new ImageView(a);
            ic.setImageResource(CAT_ICONS[i]);
            ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams lpIc = new LinearLayout.LayoutParams(sp.px(18), sp.px(18));
            lpIc.setMarginEnd(sp.px(8));
            item.addView(ic, lpIc);

            TextView tv = txt(CAT_NAMES[i], 12f, true, MUTED);
            tv.setSingleLine(true);
            item.addView(tv);

            tabViews[i] = item;
            tabBars[i] = ind;
            tabIcons[i] = ic;
            tabLabels[i] = tv;
            LinearLayout.LayoutParams lpIt = new LinearLayout.LayoutParams(
                    portrait ? -2 : -1, sp.px(portrait ? 40 : 44));
            if (portrait) lpIt.setMarginEnd(sp.px(6));
            else lpIt.bottomMargin = sp.px(3);
            nav.addView(item, lpIt);
        }

        if (portrait) {
            HorizontalScrollView hsv = new HorizontalScrollView(a);
            hsv.setHorizontalScrollBarEnabled(false);
            hsv.addView(nav);
            LinearLayout.LayoutParams lpN = new LinearLayout.LayoutParams(-1, -2);
            lpN.bottomMargin = sp.px(8);
            body.addView(hsv, lpN);
        } else {
            ScrollView nsv = new ScrollView(a);
            nsv.setVerticalScrollBarEnabled(false);
            nsv.addView(nav);
            LinearLayout.LayoutParams lpN = new LinearLayout.LayoutParams(sp.px(178), -1);
            lpN.setMarginEnd(sp.px(12));
            body.addView(nsv, lpN);
        }

        contentScroll = new ScrollView(a);
        contentScroll.setVerticalScrollBarEnabled(false);
        contentHost = new LinearLayout(a);
        contentHost.setOrientation(LinearLayout.VERTICAL);
        contentHost.setPadding(0, 0, sp.px(2), sp.px(10));
        contentScroll.addView(contentHost);
        body.addView(contentScroll, new LinearLayout.LayoutParams(0, -1, 1f));

        dialog.setContentView(shell);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.setLayout(Math.round(sp.widthPx * 0.95f), Math.round(sp.heightPx * 0.92f));
        }

        buildSearchIndex();
        refreshHeaderPills();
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

    private void refreshHeaderPills() {
        boolean amp = mcu.isExternalAmpOn();
        hdrAmpPill.setText(amp ? "● AMP ON" : "○ AMP OFF");
        hdrAmpPill.setTextColor(amp ? LIME : 0xFFFF6B81);
        hdrAmpPill.setBackground(roundRect(amp ? 0x2610B981 : 0x26FF1E42, amp ? GREEN : RED, sp.px(14)));

        boolean muted = mcu.isMuted();
        int vol = mcu.getVolume();
        hdrVolPill.setText(muted ? "MUTE" : ("VOL " + vol));
        hdrVolPill.setTextColor(muted ? 0xFFFF6B81 : CYAN);
        hdrVolPill.setBackground(roundRect(muted ? 0x26FF1E42 : 0x2200F0FF, muted ? RED : 0x6600F0FF, sp.px(14)));

        String tm = prefs.themeMode();
        String tl = LauncherPrefs.THEME_DAY.equals(tm) ? "☀ DÍA"
                : (LauncherPrefs.THEME_NIGHT.equals(tm) ? "☾ NOCHE" : "◐ AUTO");
        hdrDayNightPill.setText(tl);
        hdrDayNightPill.setTextColor(LauncherPrefs.THEME_DAY.equals(tm) ? 0xFFFDE68A : Color.WHITE);
        hdrDayNightPill.setBackground(roundRect(0x28334155, 0x55F59E0B, sp.px(14)));

        boolean pro = TierManager.isPro(a);
        hdrTierPill.setText(pro ? "★ PRO" : "FREE");
        hdrTierPill.setTextColor(pro ? 0xFF1A1200 : 0xFFFDE68A);
        hdrTierPill.setBackground(roundRect(pro ? 0xFFF59E0B : 0x26F59E0B, 0xFFF59E0B, sp.px(14)));
    }

    private TextView quickPill(String label, int color, Runnable r) {
        TextView tv = txt(label, 10.5f, true, color);
        tv.setSingleLine(true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(sp.px(11), sp.px(6), sp.px(11), sp.px(6));
        tv.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            r.run();
        });
        return tv;
    }

    private void buildSearchIndex() {
        searchIndex.add(new SearchItem("Temas", "Carrusel visual", "tema estilo diseño sound stage highway modular luxury split cyber bento overland jdm", 0, () -> selectTab(0)));
        searchIndex.add(new SearchItem("Iluminación", "Auto / Luces / Hora / Día / Noche", "dia noche iluminacion brillo oscuro claro", 0, () -> selectTab(0)));
        searchIndex.add(new SearchItem("Vehículo / Foto", "Cambiar auto o importar ZIP", "carro auto foto imagen variante zip", 0, () -> { dialog.dismiss(); HomeDialogs.showCarPicker(a); }));
        searchIndex.add(new SearchItem("Velocímetro", "6 estilos + probador en vivo", "velocimetro dial aguja hud digital shift bar spl ring", 1, () -> selectTab(1)));
        searchIndex.add(new SearchItem("Unidades", "km/h · mph · escala 160 / 200 / 240", "kmh mph unidad escala velocidad", 1, () -> selectTab(1)));
        searchIndex.add(new SearchItem("Amplificador (AMP)", "Control MCU real", "amp amplificador potencia externo on off", 2, () -> selectTab(2)));
        searchIndex.add(new SearchItem("Volumen / EQ / Loudness", "Perilla cromada y DSP", "volumen mute eq ecualizador loudness dsp audio sonido scv", 2, () -> selectTab(2)));
        searchIndex.add(new SearchItem("Navegación y Mapa", "Waze, Maps y Multiventana", "mapa waze google maps offline freeform ventana multiventana", 3, () -> selectTab(3)));
        searchIndex.add(new SearchItem("Alarma Bluetooth", "Opcional · Kazevel Air", "alarma bt bluetooth puertas abrir cerrar", 4, () -> selectTab(4)));
        searchIndex.add(new SearchItem("Celular y Valet", "Puente Air, llamadas y QR", "celular air telefono qr notificaciones llamadas valet viajes", 4, () -> selectTab(4)));
        searchIndex.add(new SearchItem("Odómetro y Combustible", "Telemetría del tanque", "odometro kilometraje combustible tanque litros gasolina", 5, () -> selectTab(5)));
        searchIndex.add(new SearchItem("Barra Liquid Glass y Pantalla", "Orientación y accesos", "barra estado liquid glass orientacion horizontal vertical accesos", 6, () -> selectTab(6)));
        searchIndex.add(new SearchItem("Sistema y OTA", "Actualizaciones, voces y soporte", "ota actualizar version voces respaldo soporte qr clasico", 7, () -> selectTab(7)));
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
            contentHost.addView(card("Sin resultados", "Prueba: tema, amp, vol, mapa, alarma o ota"), lpCard());
        }
    }

    private void selectTab(int idx) {
        currentTab = idx;
        for (int i = 0; i < CAT_NAMES.length; i++) {
            boolean sel = (i == idx);
            tabViews[i].setBackground(sel ? roundRect(0x2800F0FF, 0x6600F0FF, sp.px(12)) : null);
            tabBars[i].setVisibility(sel ? View.VISIBLE : View.INVISIBLE);
            tabLabels[i].setTextColor(sel ? Color.WHITE : MUTED);
            tabIcons[i].setColorFilter(sel ? CYAN : MUTED);
        }
        contentHost.removeAllViews();
        contentScroll.scrollTo(0, 0);
        switch (idx) {
            case 0: buildThemesCarouselTab(); break;
            case 1: buildGaugeTab(); break;
            case 2: buildAudioConsoleTab(); break;
            case 3: buildNavTab(); break;
            case 4: buildPhoneAirTab(); break;
            case 5: buildVehicleTab(); break;
            case 6: buildDisplayTab(); break;
            case 7: buildSystemTab(); break;
        }
    }

    // ---------- 0: TEMAS — CARRUSEL VISUAL DESLIZABLE (CERO PARRAFOS) ----------
    private void buildThemesCarouselTab() {
        final ThemeConfig.StyleInfo[] styles = ThemeConfig.AVAILABLE_STYLES;
        String currentRaw = prefs.themeStyle();
        final String current = ThemeConfig.STYLE_RETRO.equals(currentRaw) ? ThemeConfig.STYLE_HIGHWAY : currentRaw;
        final String mood = prefs.soundStageMood();

        int activeIdx = 0;
        for (int i = 0; i < styles.length; i++) {
            if (styles[i].id.equals(current)) { activeIdx = i; break; }
        }

        // Contenedor carrusel con flechas flotantes
        FrameLayout carouselWrap = new FrameLayout(a);
        final HorizontalScrollView hsv = new HorizontalScrollView(a);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);

        LinearLayout track = new LinearLayout(a);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setPadding(sp.px(4), sp.px(4), sp.px(4), sp.px(4));

        final int cardW = sp.px(sp.mode == ScreenProfile.Mode.COMPACT_LAND ? 268 : 292);
        final int cardH = sp.px(sp.mode == ScreenProfile.Mode.COMPACT_LAND ? 162 : 178);
        final int gap = sp.px(12);

        for (int i = 0; i < styles.length; i++) {
            final ThemeConfig.StyleInfo info = styles[i];
            final boolean isSel = info.id.equals(current);
            View card = buildCarouselCard(info, isSel, mood, cardW, cardH);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW, cardH);
            if (i < styles.length - 1) lp.setMarginEnd(gap);
            track.addView(card, lp);
        }
        hsv.addView(track);
        carouselWrap.addView(hsv, new FrameLayout.LayoutParams(-1, cardH + sp.px(10)));

        // Botones flotantes < y > para navegar facilmente conduciendo
        TextView leftArr = floatArrow("‹", () -> hsv.smoothScrollBy(-(cardW + gap), 0));
        TextView rightArr = floatArrow("›", () -> hsv.smoothScrollBy(cardW + gap, 0));
        FrameLayout.LayoutParams lpL = new FrameLayout.LayoutParams(sp.px(36), sp.px(54), Gravity.START | Gravity.CENTER_VERTICAL);
        lpL.setMarginStart(sp.px(4));
        FrameLayout.LayoutParams lpR = new FrameLayout.LayoutParams(sp.px(36), sp.px(54), Gravity.END | Gravity.CENTER_VERTICAL);
        lpR.setMarginEnd(sp.px(4));
        carouselWrap.addView(leftArr, lpL);
        carouselWrap.addView(rightArr, lpR);

        contentHost.addView(carouselWrap, lpGap(6));

        // Auto-scroll hacia el tema activo al abrir
        final int targetScroll = Math.max(0, activeIdx * (cardW + gap) - sp.px(40));
        hsv.post(() -> hsv.scrollTo(targetScroll, 0));

        // Indicadores de pagina (dots)
        LinearLayout dots = new LinearLayout(a);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER);
        for (int i = 0; i < styles.length; i++) {
            boolean sel = (i == activeIdx);
            View d = new View(a);
            d.setBackground(roundRect(sel ? CYAN : 0x44FFFFFF, Color.TRANSPARENT, sp.px(4)));
            LinearLayout.LayoutParams lpD = new LinearLayout.LayoutParams(sp.px(sel ? 20 : 7), sp.px(5));
            lpD.setMarginEnd(sp.px(4));
            dots.addView(d, lpD);
        }
        contentHost.addView(dots, lpGap(10));

        // Barra contextual inteligente de variantes segun el tema activo
        LinearLayout variantBar = new LinearLayout(a);
        variantBar.setOrientation(LinearLayout.VERTICAL);
        variantBar.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));
        variantBar.setBackground(roundRect(CARD_BG, 0x3300F0FF, sp.px(14)));

        if (ThemeConfig.STYLE_SOUND_STAGE.equals(current)) {
            variantBar.addView(txt("ESTÉTICA SOUND STAGE PRO", 10.5f, true, CYAN));
            LinearLayout r = row();
            boolean isCarb = "spl_carbon".equals(mood);
            addColorChip(r, "OPEN SHOW · Cyan / Magenta", !isCarb, CYAN, () -> {
                prefs.setSoundStageMood("open_show");
                a.reloadPackAndTheme();
                selectTab(0);
            });
            addColorChip(r, "SPL CARBON · Red / Lime", isCarb, RED, () -> {
                prefs.setSoundStageMood("spl_carbon");
                a.reloadPackAndTheme();
                selectTab(0);
            });
            variantBar.addView(r);
            contentHost.addView(variantBar, lpCard());
        } else if (ThemeConfig.STYLE_HIGHWAY.equals(current)) {
            variantBar.addView(txt("ATMÓSFERA HIGHWAY MOTION", 10.5f, true, CYAN));
            LinearLayout r = row();
            String atm = prefs.roadAtmosphere();
            addColorChip(r, "EV Dark", "ev_dark".equals(atm), CYAN, () -> { prefs.setRoadAtmosphere("ev_dark"); a.reloadPackAndTheme(); selectTab(0); });
            addColorChip(r, "Synthwave 80s", "synthwave_80s".equals(atm), PINK, () -> { prefs.setRoadAtmosphere("synthwave_80s"); a.reloadPackAndTheme(); selectTab(0); });
            addColorChip(r, "Day Pearl", "day_pearl".equals(atm), AMBER, () -> { prefs.setRoadAtmosphere("day_pearl"); a.reloadPackAndTheme(); selectTab(0); });
            variantBar.addView(r);
            contentHost.addView(variantBar, lpCard());
        } else if (ThemeConfig.STYLE_MODULAR.equals(current)) {
            variantBar.addView(txt("DISEÑO MODULAR GRID 2.0", 10.5f, true, CYAN));
            LinearLayout r = row();
            String mp = prefs.modularPreset();
            addColorChip(r, "Tesla Road", "tesla_road".equals(mp), CYAN, () -> { prefs.setModularPreset("tesla_road"); a.reloadPackAndTheme(); selectTab(0); });
            addColorChip(r, "Bento Map", "bento_map".equals(mp), ACCENT, () -> { prefs.setModularPreset("bento_map"); a.reloadPackAndTheme(); selectTab(0); });
            addColorChip(r, "Clean Light", "clean_light".equals(mp), AMBER, () -> { prefs.setModularPreset("clean_light"); a.reloadPackAndTheme(); selectTab(0); });
            addColorChip(r, "Car Audio", "car_audio".equals(mp), PINK, () -> { prefs.setModularPreset("car_audio"); a.reloadPackAndTheme(); selectTab(0); });
            variantBar.addView(r);
            contentHost.addView(variantBar, lpCard());
        }

        // Franja visual compacta inferior: Vehiculo + Iluminacion Dia/Noche
        LinearLayout bottomRow = new LinearLayout(a);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);

        // Mini tarjeta vehiculo
        LinearLayout carCard = new LinearLayout(a);
        carCard.setOrientation(LinearLayout.HORIZONTAL);
        carCard.setGravity(Gravity.CENTER_VERTICAL);
        carCard.setPadding(sp.px(10), sp.px(8), sp.px(10), sp.px(8));
        carCard.setBackground(roundRect(CARD_BG, 0x26FFFFFF, sp.px(14)));
        ImageView carIv = new ImageView(a);
        Bitmap carBmp = a.luxuryCarBitmap();
        if (carBmp != null) carIv.setImageBitmap(carBmp);
        else carIv.setImageResource(R.mipmap.ic_launcher);
        carIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        carCard.addView(carIv, new LinearLayout.LayoutParams(sp.px(74), sp.px(44)));
        LinearLayout carBtns = new LinearLayout(a);
        carBtns.setOrientation(LinearLayout.HORIZONTAL);
        carBtns.setPadding(sp.px(8), 0, 0, 0);
        addActionBtn(carBtns, "Garaje", ACCENT, () -> { dialog.dismiss(); HomeDialogs.showCarPicker(a); });
        addActionBtn(carBtns, "ZIP", 0xFF1E293B, () -> { dialog.dismiss(); HomeDialogs.showZipImporter(a); });
        carCard.addView(carBtns, new LinearLayout.LayoutParams(0, -2, 1f));
        bottomRow.addView(carCard, lpWeight(0.95f, sp.px(8)));

        // Mini tarjeta Iluminacion
        LinearLayout lightCard = new LinearLayout(a);
        lightCard.setOrientation(LinearLayout.VERTICAL);
        lightCard.setPadding(sp.px(10), sp.px(6), sp.px(10), sp.px(8));
        lightCard.setBackground(roundRect(CARD_BG, 0x26FFFFFF, sp.px(14)));
        lightCard.addView(txt("ILUMINACIÓN", 10f, true, MUTED));
        LinearLayout rL = row();
        String tm = prefs.themeMode();
        addChip(rL, "Auto", LauncherPrefs.THEME_AUTO.equals(tm), () -> { prefs.setThemeMode(LauncherPrefs.THEME_AUTO); a.applyTheme(); refreshHeaderPills(); selectTab(0); });
        addChip(rL, "Luces", LauncherPrefs.THEME_LIGHTS.equals(tm), () -> { prefs.setThemeMode(LauncherPrefs.THEME_LIGHTS); a.applyTheme(); refreshHeaderPills(); selectTab(0); });
        addChip(rL, "Hora", LauncherPrefs.THEME_CLOCK.equals(tm), () -> { prefs.setThemeMode(LauncherPrefs.THEME_CLOCK); a.applyTheme(); refreshHeaderPills(); selectTab(0); });
        addChip(rL, "Día", LauncherPrefs.THEME_DAY.equals(tm), () -> { prefs.setThemeMode(LauncherPrefs.THEME_DAY); a.applyTheme(); refreshHeaderPills(); selectTab(0); });
        addChip(rL, "Noche", LauncherPrefs.THEME_NIGHT.equals(tm), () -> { prefs.setThemeMode(LauncherPrefs.THEME_NIGHT); a.applyTheme(); refreshHeaderPills(); selectTab(0); });
        lightCard.addView(rL);
        bottomRow.addView(lightCard, lpWeight(1.25f, 0));

        contentHost.addView(bottomRow, lpCard());
    }

    private View buildCarouselCard(ThemeConfig.StyleInfo info, boolean selected, String mood, int w, int h) {
        final boolean isProTheme = TierManager.isThemePro(info.id);
        final boolean locked = isProTheme && !TierManager.isPro(a);
        FrameLayout card = new FrameLayout(a);
        card.setClickable(true);
        clipRound(card, sp.px(16));
        card.setBackground(roundRect(0xFF0A111F, selected ? CYAN : (isProTheme ? 0x66F59E0B : 0x33FFFFFF), sp.px(16)));
        card.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (locked) {
                TierManager.showProDialog(a, shortThemeName(info.name), () -> {
                    prefs.setThemeStyle(info.id);
                    a.reloadPackAndTheme();
                    refreshHeaderPills();
                    selectTab(0);
                });
                return;
            }
            prefs.setThemeStyle(info.id);
            a.reloadPackAndTheme();
            selectTab(0);
        });

        // Miniatura real full-bleed
        ImageView iv = new ImageView(a);
        Bitmap thumb = ThemeAssets.thumbForTheme(a, info.id, mood);
        if (thumb != null) {
            iv.setImageBitmap(thumb);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        } else {
            iv.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{0xFF0F172A, 0xFF1E293B}));
            iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            iv.setImageResource(R.mipmap.ic_launcher);
        }
        card.addView(iv, new FrameLayout.LayoutParams(-1, -1));

        // Badge superior GRATIS / PRO
        TextView tierBadge = txt(isProTheme ? (locked ? "★ PRO" : "PRO") : "GRATIS", 8.5f, true,
                isProTheme ? 0xFF1A1200 : 0xFF04101A);
        tierBadge.setPadding(sp.px(8), sp.px(3), sp.px(8), sp.px(3));
        tierBadge.setBackground(roundRect(isProTheme ? 0xFFF59E0B : 0xFF10B981, Color.TRANSPARENT, sp.px(10)));
        FrameLayout.LayoutParams lpTb = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        lpTb.topMargin = sp.px(8);
        lpTb.setMarginEnd(sp.px(8));
        card.addView(tierBadge, lpTb);

        // Scrim degradado inferior para legibilidad limpia del nombre
        LinearLayout scrim = new LinearLayout(a);
        scrim.setOrientation(LinearLayout.HORIZONTAL);
        scrim.setGravity(Gravity.CENTER_VERTICAL);
        scrim.setPadding(sp.px(12), sp.px(18), sp.px(10), sp.px(10));
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0xCC060A14, 0xF0050811}));
        TextView name = txt(shortThemeName(info.name), 13.5f, true, Color.WHITE);
        name.setSingleLine(true);
        name.setShadowLayer(4f, 0f, 1f, 0xCC000000);
        scrim.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        if (selected) {
            TextView badge = txt("ACTIVO", 9f, true, 0xFF04101A);
            badge.setPadding(sp.px(8), sp.px(3), sp.px(8), sp.px(3));
            badge.setBackground(roundRect(CYAN, CYAN, sp.px(10)));
            scrim.addView(badge);
        }
        card.addView(scrim, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        // Borde luminoso encima de la imagen
        View border = new View(a);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.TRANSPARENT);
        bg.setCornerRadius(sp.px(16));
        bg.setStroke(sp.px(selected ? 3 : 1), selected ? CYAN : 0x44FFFFFF);
        border.setBackground(bg);
        card.addView(border, new FrameLayout.LayoutParams(-1, -1));

        return card;
    }

    private String shortThemeName(String full) {
        int p = full.indexOf('(');
        if (p > 0) return full.substring(0, p).trim();
        return full;
    }

    private TextView floatArrow(String glyph, Runnable onClick) {
        TextView tv = txt(glyph, 28f, true, Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(roundRect(0xAA08101E, 0x6600F0FF, sp.px(14)));
        tv.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });
        return tv;
    }

    // ---------- 1: VELOCIMETRO CON SLIDER DE PRUEBA EN VIVO ----------
    private void buildGaugeTab() {
        String activeTheme = prefs.themeStyle();
        if (ThemeConfig.STYLE_RETRO.equals(activeTheme)) activeTheme = ThemeConfig.STYLE_HIGHWAY;
        final String themeKey = activeTheme;

        LinearLayout stage = new LinearLayout(a);
        stage.setOrientation(LinearLayout.VERTICAL);
        stage.setPadding(sp.px(14), sp.px(12), sp.px(14), sp.px(12));
        stage.setBackground(roundRect(CARD_BG, 0x3300F0FF, sp.px(16)));

        final SpeedometerView preview = new SpeedometerView(a, themeKey);
        preview.bindTheme(themeKey, SpeedometerView.Style.DIAL, CYAN, PINK, false);
        preview.setSpeed(92);
        preview.setAudioLevel(0.68f);
        stage.addView(preview, new LinearLayout.LayoutParams(-1, sp.px(168)));

        // Slider interactivo 0-200 km/h para probar agujas/barras/LED en vivo
        LinearLayout revRow = new LinearLayout(a);
        revRow.setOrientation(LinearLayout.HORIZONTAL);
        revRow.setGravity(Gravity.CENTER_VERTICAL);
        final TextView revLbl = txt("92 km/h", 12f, true, CYAN);
        SeekBar revBar = new SeekBar(a);
        revBar.setMax(prefs.gaugeMaxKmh());
        revBar.setProgress(92);
        revBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                preview.setSpeed(p);
                revLbl.setText(p + (prefs.speedUnitMph() ? " mph" : " km/h"));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        revRow.addView(txt("PRUEBA EN VIVO", 10f, true, MUTED));
        LinearLayout.LayoutParams lpSb = new LinearLayout.LayoutParams(0, -2, 1f);
        lpSb.setMarginStart(sp.px(8));
        lpSb.setMarginEnd(sp.px(8));
        revRow.addView(revBar, lpSb);
        revRow.addView(revLbl);
        stage.addView(revRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout rStyles = row();
        String[] shortNames = {"Esfera", "Aguja", "HUD", "Shift", "Arco", "SPL"};
        SpeedometerView.Style[] all = SpeedometerView.Style.values();
        for (int i = 0; i < all.length; i++) {
            final SpeedometerView.Style st = all[i];
            final String sn = shortNames[i];
            final boolean stLocked = TierManager.isGaugeStylePro(st) && !TierManager.isPro(a);
            addChip(rStyles, sn + (stLocked ? " ★" : ""), preview.style() == st, () -> {
                if (stLocked) {
                    TierManager.showProDialog(a, "Velocímetro " + sn, () -> {
                        preview.setStyle(st, true, true);
                        a.reloadPackAndTheme();
                        selectTab(1);
                    });
                    return;
                }
                preview.setStyle(st, true, true);
                a.reloadPackAndTheme();
                selectTab(1);
            });
        }
        stage.addView(rStyles);
        contentHost.addView(stage, lpCard());

        LinearLayout cUnit = new LinearLayout(a);
        cUnit.setOrientation(LinearLayout.VERTICAL);
        cUnit.setPadding(sp.px(14), sp.px(10), sp.px(14), sp.px(10));
        cUnit.setBackground(roundRect(CARD_BG, 0x26FFFFFF, sp.px(14)));
        cUnit.addView(txt("UNIDAD Y ESCALA", 10f, true, MUTED));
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
    }

    // ---------- 2: CAR AUDIO — CONSOLA VISUAL (DOMO AMP + PERILLA CROMADA) ----------
    private void buildAudioConsoleTab() {
        LinearLayout consoleRow = new LinearLayout(a);
        consoleRow.setOrientation(LinearLayout.HORIZONTAL);

        // Tarjeta izquierda: Domo AMP ON/OFF gigante
        LinearLayout ampCard = new LinearLayout(a);
        ampCard.setOrientation(LinearLayout.VERTICAL);
        ampCard.setGravity(Gravity.CENTER);
        ampCard.setPadding(sp.px(14), sp.px(14), sp.px(14), sp.px(14));
        ampCard.setBackground(roundRect(CARD_BG, 0x3310B981, sp.px(16)));
        ampCard.addView(txt("AMPLIFICADOR EXTERNO", 10.5f, true, MUTED));

        final FrameLayout domeWrap = new FrameLayout(a);
        final ImageView domeImg = new ImageView(a);
        domeImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        final TextView domeTxt = txt("AMP\nON", 13.5f, true, Color.WHITE);
        domeTxt.setGravity(Gravity.CENTER);
        domeTxt.setShadowLayer(5f, 0f, 1.5f, 0xEE000000);
        domeWrap.addView(domeImg, new FrameLayout.LayoutParams(-1, -1));
        domeWrap.addView(domeTxt, new FrameLayout.LayoutParams(-1, -1));
        final TextView ampState = txt("", 10.5f, true, LIME);
        ampState.setPadding(0, sp.px(8), 0, 0);

        Runnable syncAmp = () -> {
            boolean on = mcu.isExternalAmpOn();
            Bitmap bmp = ThemeAssets.load(a, on ? "ss_amp_dome_on.webp" : "ss_amp_dome_off.webp");
            if (bmp != null) domeImg.setImageBitmap(bmp);
            domeTxt.setText(on ? "AMP\nON" : "AMP\nOFF");
            ampState.setText(mcu.isMcuAvailable() ? (on ? "POTENCIA ACTIVA" : "APAGADO") : "REQUIERE MCU JANCAR");
            ampState.setTextColor(on ? LIME : 0xFFFF6B81);
            refreshHeaderPills();
        };
        syncAmp.run();
        domeWrap.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            boolean next = mcu.toggleExternalAmp();
            syncAmp.run();
            Toast.makeText(a, next ? "Amplificador encendido" : "Amplificador apagado", Toast.LENGTH_SHORT).show();
            a.reloadPackAndTheme();
        });
        LinearLayout.LayoutParams lpDw = new LinearLayout.LayoutParams(sp.px(116), sp.px(116));
        lpDw.topMargin = sp.px(10);
        ampCard.addView(domeWrap, lpDw);
        ampCard.addView(ampState);
        consoleRow.addView(ampCard, lpWeight(0.95f, sp.px(10)));

        // Tarjeta derecha: Perilla cromada real + botones - / MUTE / +
        LinearLayout volCard = new LinearLayout(a);
        volCard.setOrientation(LinearLayout.VERTICAL);
        volCard.setGravity(Gravity.CENTER);
        volCard.setPadding(sp.px(14), sp.px(12), sp.px(14), sp.px(12));
        volCard.setBackground(roundRect(CARD_BG, 0x3300F0FF, sp.px(16)));
        volCard.addView(txt("VOLUMEN MAESTRO MCU", 10.5f, true, MUTED));

        final TuningDrawables.GainKnobView knob = new TuningDrawables.GainKnobView(a);
        knob.setCarbon(false);
        knob.setState(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        knob.setListener(new TuningDrawables.GainKnobView.OnChange() {
            @Override public void onVolume(int vol) {
                mcu.setVolume(vol);
                refreshHeaderPills();
            }
            @Override public void onToggleMute() {
                mcu.toggleMute();
                knob.setState(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
                refreshHeaderPills();
            }
        });
        LinearLayout kRow = new LinearLayout(a);
        kRow.setOrientation(LinearLayout.HORIZONTAL);
        kRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView mBtn = iconRoundBtn("−", () -> {
            mcu.stepVolume(-2);
            knob.setState(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
            refreshHeaderPills();
        });
        TextView pBtn = iconRoundBtn("+", () -> {
            mcu.stepVolume(2);
            knob.setState(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
            refreshHeaderPills();
        });
        kRow.addView(mBtn, new LinearLayout.LayoutParams(sp.px(44), sp.px(44)));
        kRow.addView(knob, new LinearLayout.LayoutParams(0, sp.px(124), 1f));
        kRow.addView(pBtn, new LinearLayout.LayoutParams(sp.px(44), sp.px(44)));
        volCard.addView(kRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout vOpt = row();
        addActionBtn(vOpt, "MUTE", 0xFF334155, () -> {
            mcu.toggleMute();
            knob.setState(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
            refreshHeaderPills();
        });
        volCard.addView(vOpt);
        consoleRow.addView(volCard, lpWeight(1.15f, 0));

        contentHost.addView(consoleRow, lpCard());

        // Tiles de accion DSP
        LinearLayout dspRow = new LinearLayout(a);
        dspRow.setOrientation(LinearLayout.HORIZONTAL);
        dspRow.addView(tileBtn(R.drawable.nv_equalizer, "Ecualizador", 0xFF7C3AED, () -> { dialog.dismiss(); a.openSlot(LauncherPrefs.SHORTCUT_EQ, "Ecualizador"); }), lpWeight(1f, sp.px(8)));
        dspRow.addView(tileBtn(R.drawable.nv_radio, "Loudness DSP", 0xFF0E7490, () -> { LoudnessInit.apply(a); Toast.makeText(a, "Loudness activado en DSP", Toast.LENGTH_SHORT).show(); }), lpWeight(1f, sp.px(8)));
        dspRow.addView(tileBtn(R.drawable.nv_gear, "SCV / Avanzado", 0xFF334155, () -> { dialog.dismiss(); SettingsDialog.showClassic(a, 1); }), lpWeight(1f, 0));
        contentHost.addView(dspRow, lpCard());

        LinearLayout opts = card("Opciones de audio", null);
        addSwitchRow(opts, "Mostrar volumen − [N] + en el dock inferior", prefs.dockVolumeEnabled(), on -> {
            prefs.setDockVolumeEnabled(on);
            a.reloadPackAndTheme();
        });
        addSwitchRow(opts, "HUD flotante al cambiar volumen", prefs.volumeHudEnabled(), prefs::setVolumeHudEnabled);
        contentHost.addView(opts, lpCard());
    }

    // ---------- 3: NAVEGACION ----------
    private void buildNavTab() {
        boolean installed = MapDownloader.get(a).installed();
        LinearLayout tiles = new LinearLayout(a);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        tiles.addView(tileBtn(R.drawable.ic_nav, "Elegir Navegador", ACCENT, () -> { dialog.dismiss(); HomeDialogs.showNavChooser(a); }), lpWeight(1f, sp.px(8)));
        tiles.addView(tileBtn(R.drawable.tb_gps, installed ? "Mapa Offline ✓" : "Descargar Mapa", installed ? GREEN : 0xFF334155, () -> { dialog.dismiss(); SettingsDialog.showClassic(a, 1); }), lpWeight(1f, 0));
        contentHost.addView(tiles, lpCard());

        LinearLayout cWin = card("Multiventana / Freeform", FreeformHost.capabilitySummary(a, prefs.freeformMode()));
        LinearLayout rW = row();
        int fm = prefs.freeformMode();
        addChip(rW, "Automático", fm == FreeformHost.MODE_AUTO, () -> { prefs.setFreeformMode(FreeformHost.MODE_AUTO); a.syncThemeWindow(); selectTab(3); });
        addChip(rW, "Desactivado", fm == FreeformHost.MODE_OFF, () -> { prefs.setFreeformMode(FreeformHost.MODE_OFF); a.syncThemeWindow(); selectTab(3); });
        addChip(rW, "Forzar Freeform", fm == FreeformHost.MODE_FORCE_FREEFORM, () -> { prefs.setFreeformMode(FreeformHost.MODE_FORCE_FREEFORM); a.syncThemeWindow(); selectTab(3); });
        cWin.addView(rW);
        if (EditionCapabilities.hasAccessibility(a)) {
            boolean accOn = NavAccessibilityService.isRunning();
            LinearLayout rA = row();
            addActionBtn(rA, accOn ? "Accesibilidad: ACTIVA" : "Activar Accesibilidad", accOn ? GREEN : AMBER, () -> {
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
        LinearLayout tiles = new LinearLayout(a);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        tiles.addView(tileBtn(R.drawable.nv_phone, "Mi Celular", ACCENT, () -> { dialog.dismiss(); PhoneHubDialog.show(a, 0); }), lpWeight(1f, sp.px(8)));
        tiles.addView(tileBtn(R.drawable.tb_gps, "Viajes y Valet", PINK, () -> { dialog.dismiss(); TripValetDialog.show(a); }), lpWeight(1f, sp.px(8)));
        tiles.addView(tileBtn(R.drawable.nv_grid, "QR / Vincular Air", GREEN, () -> { dialog.dismiss(); SettingsDialog.showClassic(a, 3); }), lpWeight(1f, 0));
        contentHost.addView(tiles, lpCard());

        LinearLayout cAlarm = card("Alarma vehicular Bluetooth (Opcional)",
                "Desactivada de fábrica: actívala solo si tu auto usa alarma BLE compatible.");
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
    }

    // ---------- 5: VEHICULO ----------
    private void buildVehicleTab() {
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout carBox = new LinearLayout(a);
        carBox.setOrientation(LinearLayout.VERTICAL);
        carBox.setGravity(Gravity.CENTER);
        carBox.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));
        carBox.setBackground(roundRect(CARD_BG, 0x3300F0FF, sp.px(16)));
        ImageView carIv = new ImageView(a);
        Bitmap cb = a.luxuryCarBitmap();
        if (cb != null) carIv.setImageBitmap(cb);
        else carIv.setImageResource(R.mipmap.ic_launcher);
        carIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        carBox.addView(carIv, new LinearLayout.LayoutParams(-1, sp.px(110)));
        carBox.setOnClickListener(v -> { dialog.dismiss(); HomeDialogs.showCarPicker(a); });
        carBox.addView(txt("Toca para cambiar auto / foto", 10.5f, false, MUTED));
        top.addView(carBox, lpWeight(0.95f, sp.px(10)));

        LinearLayout stats = new LinearLayout(a);
        stats.setOrientation(LinearLayout.VERTICAL);
        stats.addView(statTile("ODÓMETRO", Odometer.currentKm(a) + " km", AMBER, () -> { dialog.dismiss(); HomeDialogs.showOdometer(a); }), lpGap(8));
        stats.addView(statTile("COMBUSTIBLE", String.format(Locale.US, "%.1f / %.0f L", prefs.liters(), prefs.tankCapacity()), GREEN, () -> { dialog.dismiss(); HomeDialogs.showFuel(a); }), lpGap(8));
        stats.addView(statTile("VIAJE · TRIP", String.format(Locale.US, "%.1f km", prefs.trip()), CYAN, () -> { dialog.dismiss(); HomeDialogs.confirmTripReset(a); }));
        top.addView(stats, lpWeight(1.1f, 0));

        contentHost.addView(top, lpCard());

        LinearLayout rCap = new LinearLayout(a);
        rCap.setOrientation(LinearLayout.HORIZONTAL);
        addActionBtn(rCap, "Tanque −1 L", 0xFF1E293B, () -> { prefs.setTankCapacity(prefs.tankCapacity() - 1f); selectTab(5); });
        addActionBtn(rCap, "Tanque +1 L", 0xFF1E293B, () -> { prefs.setTankCapacity(prefs.tankCapacity() + 1f); selectTab(5); });
        addActionBtn(rCap, "Conductores", 0xFF334155, () -> { dialog.dismiss(); SettingsDialog.showClassic(a, 2); });
        contentHost.addView(rCap, lpCard());
    }

    // ---------- 6: PANTALLA ----------
    private void buildDisplayTab() {
        LinearLayout oriRow = new LinearLayout(a);
        oriRow.setOrientation(LinearLayout.HORIZONTAL);
        boolean lockLand = prefs.forceLandscape();
        oriRow.addView(selectableCard("Horizontal (Fija)", "Ideal para radios 1024×600", lockLand, () -> { prefs.setForceLandscape(true); a.applyOrientation(); selectTab(6); }), lpWeight(1f, sp.px(8)));
        oriRow.addView(selectableCard("Adaptable (H / V)", "Para tablets y celulares", !lockLand, () -> { prefs.setForceLandscape(false); a.applyOrientation(); selectTab(6); }), lpWeight(1f, 0));
        contentHost.addView(oriRow, lpCard());

        LinearLayout cBar = card("Barra superior Liquid Glass", null);
        LinearLayout rB = row();
        int bm = prefs.topBarMode();
        addChip(rB, "Barra + Reloj", bm == LauncherPrefs.TOPBAR_ALWAYS, () -> { prefs.setTopBarMode(LauncherPrefs.TOPBAR_ALWAYS); TopStatusBar.update(a); selectTab(6); });
        addChip(rB, "Solo inicio", bm == LauncherPrefs.TOPBAR_OUTSIDE, () -> { prefs.setTopBarMode(LauncherPrefs.TOPBAR_OUTSIDE); TopStatusBar.update(a); selectTab(6); });
        addChip(rB, "Desactivada", bm == LauncherPrefs.TOPBAR_OFF, () -> { prefs.setTopBarMode(LauncherPrefs.TOPBAR_OFF); TopStatusBar.update(a); selectTab(6); });
        cBar.addView(rB);
        contentHost.addView(cBar, lpCard());

        LinearLayout scRow = new LinearLayout(a);
        scRow.setOrientation(LinearLayout.HORIZONTAL);
        scRow.addView(tileBtn(R.drawable.nv_phone, "Teléfono", 0xFF1E293B, () -> { dialog.dismiss(); HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_PHONE, "Teléfono", null); }), lpWeight(1f, sp.px(8)));
        scRow.addView(tileBtn(R.drawable.nv_equalizer, "Ecualizador", 0xFF1E293B, () -> { dialog.dismiss(); HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_EQ, "Ecualizador", null); }), lpWeight(1f, sp.px(8)));
        scRow.addView(tileBtn(R.drawable.nv_radio, "Radio FM", 0xFF1E293B, () -> { dialog.dismiss(); HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_RADIO, "Radio FM", null); }), lpWeight(1f, sp.px(8)));
        scRow.addView(tileBtn(R.drawable.nv_music_bt, "Bluetooth", 0xFF1E293B, () -> { dialog.dismiss(); HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_BT, "Bluetooth", null); }), lpWeight(1f, 0));
        contentHost.addView(scRow, lpCard());
    }

    // ---------- 7: SISTEMA Y OTA ----------
    private void buildSystemTab() {
        int curCode = RemoteManager.currentVersionCode(a);
        String curName = RemoteManager.currentVersionName(a);
        int avail = prefs.otaAvailableCode();

        LinearLayout hero = new LinearLayout(a);
        hero.setOrientation(LinearLayout.HORIZONTAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setPadding(sp.px(16), sp.px(14), sp.px(16), sp.px(14));
        hero.setBackground(roundRect(CARD_BG, 0x4400F0FF, sp.px(16)));

        ImageView logo = new ImageView(a);
        logo.setImageResource(R.mipmap.ic_launcher);
        clipRound(logo, sp.px(14));
        hero.addView(logo, new LinearLayout.LayoutParams(sp.px(56), sp.px(56)));

        LinearLayout info = new LinearLayout(a);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(sp.px(14), 0, sp.px(12), 0);
        info.addView(txt("Kazevel OS v" + curName, 16f, true, Color.WHITE));
        info.addView(txt("Build " + curCode + " · " + EditionCapabilities.editionLabel(a)
                + (avail > curCode ? (" · ¡Nueva v" + prefs.otaAvailableName() + "!") : ""), 11f, false, avail > curCode ? LIME : MUTED));
        hero.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

        final boolean otaDownloading = RemoteManager.isOtaDownloading();
        final boolean otaReady = RemoteManager.isOtaReadyFor(a);
        final boolean otaAvailable = avail > curCode && !prefs.otaApkUrl().isEmpty();
        String otaLabel = otaDownloading ? "VER DESCARGA"
                : otaReady ? ("INSTALAR v" + prefs.otaAvailableName())
                : otaAvailable ? ("ACTUALIZAR v" + prefs.otaAvailableName())
                : "BUSCAR OTA";
        int otaColor = (otaDownloading || otaAvailable) ? 0xFF0E7490 : otaReady ? GREEN : ACCENT;

        TextView otaBtn = txt(otaLabel, 11.5f, true, Color.WHITE);
        otaBtn.setPadding(sp.px(14), sp.px(10), sp.px(14), sp.px(10));
        otaBtn.setBackground(roundRect(otaColor, 0x66FFFFFF, sp.px(12)));
        otaBtn.setOnClickListener(v -> {
            if (otaDownloading || otaReady || otaAvailable) {
                OtaProgressDialog.show(a, prefs, null);
            } else {
                Toast.makeText(a, "Comprobando...", Toast.LENGTH_SHORT).show();
                RemoteManager.syncNow(a, prefs, true, (ok, summary) -> {
                    Toast.makeText(a, summary != null ? summary : (ok ? "Actualizado" : "Sin conexión"), Toast.LENGTH_SHORT).show();
                    if (prefs.otaAvailableCode() > curCode) selectTab(7);
                });
            }
        });
        hero.addView(otaBtn);
        contentHost.addView(hero, lpCard());

        LinearLayout tiles = new LinearLayout(a);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        tiles.addView(tileBtn(R.drawable.tb_bell, "Voces / TTS", 0xFF334155, () -> { dialog.dismiss(); SettingsDialog.showClassic(a, 1); }), lpWeight(1f, sp.px(8)));
        tiles.addView(tileBtn(R.drawable.nv_phone, "Licencia y QR", 0xFF0E7490, () -> { dialog.dismiss(); SettingsDialog.showClassic(a, 4); }), lpWeight(1f, sp.px(8)));
        tiles.addView(tileBtn(R.drawable.nv_gear, "Ajustes Clásicos", 0xFF1E293B, () -> { dialog.dismiss(); SettingsDialog.showClassic(a, 0); }), lpWeight(1f, 0));
        contentHost.addView(tiles, lpCard());

        LinearLayout planCard = card(TierManager.isPro(a) ? "★ Kazevel Pro activo" : "Plan Free · Actualiza a Kazevel Pro",
                TierManager.isPro(a)
                        ? "Todos los temas, velocímetros, Garaje Ecuador y variantes por fecha desbloqueados."
                        : "Desbloquea los 6 temas Pro, 6 velocímetros, temporadas por fecha, Valet y voz neural opcional.");
        LinearLayout rPlan = row();
        addActionBtn(rPlan, TierManager.isPro(a) ? "Gestionar licencia" : "★ Activar Kazevel Pro", 0xFFF59E0B,
                () -> TierManager.showProDialog(a, null, () -> { refreshHeaderPills(); selectTab(7); }));
        planCard.addView(rPlan);
        contentHost.addView(planCard, lpCard());
    }

    // ---------- Helpers UI ----------
    private LinearLayout card(String title, String sub) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(sp.px(14), sp.px(11), sp.px(14), sp.px(11));
        c.setBackground(roundRect(CARD_BG, 0x26FFFFFF, sp.px(15)));
        c.addView(txt(title, 13f, true, Color.WHITE));
        if (sub != null && !sub.isEmpty()) {
            TextView s = txt(sub, 10.5f, false, MUTED);
            LinearLayout.LayoutParams lpS = new LinearLayout.LayoutParams(-1, -2);
            lpS.topMargin = sp.px(2);
            c.addView(s, lpS);
        }
        return c;
    }

    private View tileBtn(int iconRes, String label, int bg, Runnable r) {
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setPadding(sp.px(10), sp.px(14), sp.px(10), sp.px(14));
        t.setBackground(roundRect(bg, 0x44FFFFFF, sp.px(14)));
        t.setClickable(true);
        t.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            r.run();
        });
        ImageView iv = new ImageView(a);
        iv.setImageResource(iconRes);
        iv.setColorFilter(Color.WHITE);
        t.addView(iv, new LinearLayout.LayoutParams(sp.px(26), sp.px(26)));
        TextView tv = txt(label, 11.5f, true, Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = sp.px(6);
        t.addView(tv, lp);
        return t;
    }

    private View statTile(String label, String val, int accent, Runnable r) {
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.HORIZONTAL);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(sp.px(14), sp.px(11), sp.px(14), sp.px(11));
        t.setBackground(roundRect(CARD_BG, 0x33FFFFFF, sp.px(13)));
        t.setClickable(true);
        t.setOnClickListener(v -> r.run());
        t.addView(txt(label, 10f, true, MUTED), new LinearLayout.LayoutParams(0, -2, 1f));
        t.addView(txt(val, 14f, true, accent));
        return t;
    }

    private View selectableCard(String title, String sub, boolean sel, Runnable r) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(sp.px(14), sp.px(14), sp.px(14), sp.px(14));
        c.setBackground(roundRect(sel ? 0x2A00F0FF : CARD_BG, sel ? CYAN : 0x33FFFFFF, sp.px(14)));
        c.setClickable(true);
        c.setOnClickListener(v -> r.run());
        c.addView(txt((sel ? "● " : "") + title, 13f, true, sel ? Color.WHITE : 0xFFE2E8F0));
        c.addView(txt(sub, 10.5f, false, MUTED));
        return c;
    }

    private TextView iconRoundBtn(String glyph, Runnable r) {
        TextView tv = txt(glyph, 20f, true, Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(roundRect(0xFF1E293B, 0x55FFFFFF, sp.px(22)));
        tv.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            r.run();
        });
        return tv;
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
        TextView tv = txt(label, 11.5f, true, sel ? Color.WHITE : 0xFFE2E8F0);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(sp.px(8), sp.px(7), sp.px(8), sp.px(7));
        tv.setBackground(roundRect(sel ? ACCENT : 0xFF1E293B, sel ? CYAN : 0x33FFFFFF, sp.px(11)));
        tv.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, sp.px(36), 1f);
        if (r.getChildCount() > 0) lp.setMarginStart(sp.px(5));
        r.addView(tv, lp);
    }

    private void addColorChip(LinearLayout r, String label, boolean sel, int accent, Runnable onClick) {
        TextView tv = txt(label, 11.5f, true, sel ? Color.WHITE : 0xFFCBD5E1);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(sp.px(10), sp.px(8), sp.px(10), sp.px(8));
        tv.setBackground(roundRect(sel ? withAlpha(accent, 0x66) : 0xFF141D2E, sel ? accent : 0x33FFFFFF, sp.px(12)));
        tv.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, sp.px(38), 1f);
        if (r.getChildCount() > 0) lp.setMarginStart(sp.px(6));
        r.addView(tv, lp);
    }

    private void addActionBtn(LinearLayout r, String label, int bg, Runnable onClick) {
        TextView tv = txt(label, 11.5f, true, Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(sp.px(8), sp.px(7), sp.px(8), sp.px(7));
        tv.setBackground(roundRect(bg, 0x44FFFFFF, sp.px(11)));
        tv.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, sp.px(38), 1f);
        if (r.getChildCount() > 0) lp.setMarginStart(sp.px(5));
        r.addView(tv, lp);
    }

    private interface BoolCb { void onChanged(boolean value); }

    private void addSwitchRow(LinearLayout parent, String label, boolean checked, BoolCb cb) {
        LinearLayout r = row();
        TextView tv = txt(label, 12f, false, 0xFFE2E8F0);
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

    private void clipRound(View v, int radiusPx) {
        v.setClipToOutline(true);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
    }

    private int withAlpha(int c, int alpha) {
        return Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c));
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

    private LinearLayout.LayoutParams lpWeight(float w, int endMarginPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, w);
        lp.setMarginEnd(endMarginPx);
        return lp;
    }

    private LinearLayout.LayoutParams lpMarginEnd(int px) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(px);
        return lp;
    }
}
