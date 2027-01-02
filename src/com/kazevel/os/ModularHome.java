package com.kazevel.os;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.Locale;

/**
 * Modular Grid 2.0 — reconstruido desde cero con 4 presets elegantes inspirados en tus 4 referencias:
 *  - Tesla Road  (Foto 1): carretera animada + auto hero + caratula alta
 *  - Bento Map   (Foto 2): musica + mapa vivo central + reloj/clima/velocidad
 *  - Clean Light (Foto 3): estilo claro diurno OEM + auto/velocidad + mapa vivo + musica limpia
 *  - Car Audio            : velocimetro SPL + espectro en vivo + consola AMP/VOL/EQ/LOUD real MCU
 *
 * Se adapta automaticamente a 1024x600, 1280x720, pantallas ultra-anchas y verticales via ScreenProfile.
 */
final class ModularHome extends FrameLayout implements ThemeOverlay, McuAudio.VolumeListener {

    private static final String PRESET_TESLA = "tesla_road";
    private static final String PRESET_BENTO = "bento_map";
    private static final String PRESET_CLEAN = "clean_light";
    private static final String PRESET_AUDIO = "car_audio";

    private final WebHomeActivity a;
    private final LauncherPrefs prefs;
    private final MiniMap miniMap;
    private final FrameLayout mapContainer;
    private final ImageView mapArrow;
    private final McuAudio mcu;
    private final ScreenProfile sp;

    private final LinearLayout shell;
    private final LinearLayout presetBar;
    private final LinearLayout bodyHost;
    private final LinearLayout dockBar;
    private final DockVolumePill dockVol;

    private String activePreset;
    private int topInsetPx;
    private boolean active;
    private boolean listenerAttached;

    // Vistas vivas del preset actual (se reconstruyen solo al cambiar de preset)
    private SpeedometerView gauge;
    private HighwayRoadView road;
    private SpectrumView spectrum;
    private InlineVideoView inlineVideo;
    private ImageView coverView, carHeroView;
    private ImageButton playBtn;
    private TextView songTv, artistTv, elapsedTv, remainTv, clockTv, dayTv, wxTv, tripTv, odoTv, voltTv;
    private LuxuryHome.Bar mediaProg, volBar;
    private View mediaSwipeRef, mapAnchorRef;
    private TextView ampLabelTv, ampSubTv, ampLedTv, volBigTv, muteBtnTv;
    private LinearLayout ampBtnRef;

    // Cache para repintar inmediatamente tras cambiar de preset
    private CharSequence lastTime = "--:--", lastDay = "";
    private int lastSpeed;
    private Weather lastWeather;
    private CharSequence lastSong = "Sin reproducción", lastArtist = "Kazevel Audio";
    private Bitmap lastArt;
    private boolean lastPlaying;
    private float lastFrac;
    private CharSequence lastElapsed = "00:00", lastRemain = "--:--";

    ModularHome(WebHomeActivity activity, MiniMap map, FrameLayout mapFrame, ImageView arrow) {
        super(activity);
        this.a = activity;
        this.prefs = new LauncherPrefs(activity);
        this.miniMap = map;
        this.mapContainer = mapFrame;
        this.mapArrow = arrow;
        this.mcu = McuAudio.get(activity);
        this.sp = ScreenProfile.of(activity);
        this.activePreset = normalizePreset(prefs.modularPreset());
        this.topInsetPx = TopStatusBar.reservedHeightPx(a);
        setClickable(true);

        shell = new LinearLayout(a);
        shell.setOrientation(LinearLayout.VERTICAL);
        addView(shell, new LayoutParams(-1, -1));

        presetBar = new LinearLayout(a);
        presetBar.setOrientation(LinearLayout.HORIZONTAL);
        presetBar.setGravity(Gravity.CENTER_VERTICAL);
        shell.addView(presetBar, new LinearLayout.LayoutParams(-1, -2));

        bodyHost = new LinearLayout(a);
        bodyHost.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpBody = new LinearLayout.LayoutParams(-1, 0, 1f);
        lpBody.topMargin = sp.gapPx;
        lpBody.bottomMargin = sp.gapPx;
        shell.addView(bodyHost, lpBody);

        dockBar = new LinearLayout(a);
        dockBar.setOrientation(LinearLayout.HORIZONTAL);
        dockBar.setGravity(Gravity.CENTER_VERTICAL);
        dockBar.setPadding(sp.px(10), sp.px(5), sp.px(10), sp.px(5));
        shell.addView(dockBar, new LinearLayout.LayoutParams(-1, sp.dockHeightPx));

        dockVol = new DockVolumePill(a);

        buildPreset(activePreset);
    }

    private static String normalizePreset(String p) {
        if (PRESET_TESLA.equals(p) || PRESET_BENTO.equals(p)
                || PRESET_CLEAN.equals(p) || PRESET_AUDIO.equals(p)) return p;
        return PRESET_BENTO;
    }

    void setContentTopInset(int insetPx) {
        if (this.topInsetPx == insetPx) return;
        this.topInsetPx = insetPx;
        applyShellPadding();
    }

    private void applyShellPadding() {
        int top = Math.max(sp.padPx, topInsetPx) + sp.safeTopPx;
        shell.setPadding(sp.padPx + sp.safeLeftPx, top, sp.padPx + sp.safeRightPx, sp.padPx + sp.safeBottomPx);
    }

    private void switchPreset(String preset) {
        String next = normalizePreset(preset);
        if (next.equals(activePreset)) return;
        activePreset = next;
        prefs.setModularPreset(next);
        buildPreset(next);
    }

    private void detachMap() {
        if (mapContainer.getParent() instanceof ViewGroup) {
            ((ViewGroup) mapContainer.getParent()).removeView(mapContainer);
        }
        if (mapArrow.getParent() instanceof ViewGroup) {
            ((ViewGroup) mapArrow.getParent()).removeView(mapArrow);
        }
    }

    private void resetRefs() {
        if (road != null) road.setActive(false);
        if (spectrum != null) spectrum.setPlaying(false);
        if (inlineVideo != null) {
            inlineVideo.pauseAndHide();
            if (inlineVideo.getParent() instanceof ViewGroup) {
                ((ViewGroup) inlineVideo.getParent()).removeView(inlineVideo);
            }
        }
        gauge = null;
        road = null;
        spectrum = null;
        inlineVideo = null;
        coverView = null;
        carHeroView = null;
        playBtn = null;
        songTv = artistTv = elapsedTv = remainTv = clockTv = dayTv = wxTv = tripTv = odoTv = voltTv = null;
        mediaProg = volBar = null;
        mediaSwipeRef = null;
        mapAnchorRef = null;
        ampLabelTv = ampSubTv = ampLedTv = volBigTv = muteBtnTv = null;
        ampBtnRef = null;
    }

    private void buildPreset(String preset) {
        detachMap();
        resetRefs();
        bodyHost.removeAllViews();
        presetBar.removeAllViews();
        dockBar.removeAllViews();
        if (dockVol.getParent() instanceof ViewGroup) ((ViewGroup) dockVol.getParent()).removeView(dockVol);

        boolean light = PRESET_CLEAN.equals(preset);
        int bgTop = light ? 0xFFF1F5F9 : (PRESET_AUDIO.equals(preset) ? 0xFF070A12 : 0xFF070C17);
        int bgBot = light ? 0xFFE2E8F0 : (PRESET_AUDIO.equals(preset) ? 0xFF120B1F : 0xFF0E1729);
        int cardFill = light ? 0xEEFFFFFF : 0xCC0F172A;
        int cardStroke = light ? 0xFFCBD5E1 : (PRESET_AUDIO.equals(preset) ? 0x55FF2E63 : 0x4438BDF8);
        int accent = PRESET_AUDIO.equals(preset) ? 0xFF06B6D4 : (light ? 0xFFDC2626 : 0xFF38BDF8);
        int secAccent = light ? 0xFF0284C7 : 0xFF22D3EE;
        int txtMain = light ? 0xFF0F172A : Color.WHITE;
        int txtSub = light ? 0xFF475569 : 0xFF94A3B8;

        setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{bgTop, bgBot}));
        applyShellPadding();

        // --- Barra superior limpia de 4 presets ---
        presetBar.addView(presetChip("Tesla Road", PRESET_TESLA, accent, light));
        presetBar.addView(spacer(sp.px(6)));
        presetBar.addView(presetChip("Bento Map", PRESET_BENTO, accent, light));
        presetBar.addView(spacer(sp.px(6)));
        presetBar.addView(presetChip("Clean Light", PRESET_CLEAN, accent, light));
        presetBar.addView(spacer(sp.px(6)));
        presetBar.addView(presetChip("Car Audio", PRESET_AUDIO, accent, light));
        presetBar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        voltTv = label("", 11.5f, true, 0xFF10B981);
        voltTv.setPadding(sp.px(10), sp.px(4), sp.px(10), sp.px(4));
        voltTv.setBackground(roundRect(cardFill, cardStroke, sp.px(14)));
        voltTv.setVisibility(GONE);
        presetBar.addView(voltTv);

        boolean portrait = (sp.mode == ScreenProfile.Mode.PORTRAIT);
        bodyHost.setOrientation(portrait ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);

        if (PRESET_TESLA.equals(preset)) {
            buildTeslaPreset(portrait, cardFill, cardStroke, accent, secAccent, txtMain, txtSub, light);
        } else if (PRESET_CLEAN.equals(preset)) {
            buildCleanLightPreset(portrait, cardFill, cardStroke, accent, secAccent, txtMain, txtSub);
        } else if (PRESET_AUDIO.equals(preset)) {
            buildCarAudioPreset(portrait, cardFill, cardStroke, accent, secAccent, txtMain, txtSub);
        } else {
            buildBentoMapPreset(portrait, cardFill, cardStroke, accent, secAccent, txtMain, txtSub);
        }

        // --- Dock inferior unificado ---
        dockBar.setBackground(roundRect(cardFill, cardStroke, sp.px(22)));
        int[] icons = {R.drawable.nv_phone, R.drawable.nv_equalizer, R.drawable.nv_radio, R.drawable.nv_music_bt, R.drawable.nv_grid, R.drawable.nv_gear};
        OnClickListener[] actions = {
                v -> a.openSlot(LauncherPrefs.SHORTCUT_PHONE, "Teléfono"),
                v -> a.openSlot(LauncherPrefs.SHORTCUT_EQ, "Ecualizador"),
                v -> a.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio FM"),
                v -> a.openSlot(LauncherPrefs.SHORTCUT_BT, "Bluetooth"),
                v -> HomeDialogs.showAppDrawer(a),
                v -> HomeDialogs.showSettings(a)
        };
        for (int i = 0; i < icons.length; i++) {
            ImageButton b = new ImageButton(a);
            b.setImageResource(icons[i]);
            b.setColorFilter(txtMain);
            b.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int sz = sp.px(40), pad = sp.px(9);
            b.setPadding(pad, pad, pad, pad);
            b.setBackground(roundRect(light ? 0x1A0F172A : 0x28FFFFFF, cardStroke, sp.px(12)));
            b.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
            b.setOnClickListener(actions[i]);
            dockBar.addView(b);
            if (i < icons.length - 1) dockBar.addView(spacer(sp.px(8)));
        }
        dockBar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        // Botones compactos de alarma dentro del dock si esta habilitada
        if (prefs.btAlarmEnabled()) {
            dockBar.addView(alarmDockBtn(R.drawable.tb_unlock, 0xFF10B981,
                    v -> {
                        if (!SppRemoteService.sendAlarmCommand("unlock")) {
                            Toast.makeText(a, SppRemoteService.alarmStatusReason(), Toast.LENGTH_SHORT).show();
                        }
                    }));
            dockBar.addView(spacer(sp.px(6)));
            dockBar.addView(alarmDockBtn(R.drawable.tb_lock, 0xFF38BDF8,
                    v -> {
                        if (!SppRemoteService.sendAlarmCommand("lock")) {
                            Toast.makeText(a, SppRemoteService.alarmStatusReason(), Toast.LENGTH_SHORT).show();
                        }
                    }));
            dockBar.addView(spacer(sp.px(8)));
        }
        dockVol.applyStyle(accent, light);
        dockVol.syncVisibility(prefs);
        dockBar.addView(dockVol);

        // Repintar estado vivo
        pushCachedState();
    }

    // ---------- PRESET 1: TESLA ROAD (Foto 1) ----------
    private void buildTeslaPreset(boolean portrait, int fill, int stroke, int accent, int secAccent,
                                  int txtMain, int txtSub, boolean light) {
        // Izquierda: carretera animada + velocidad/trip
        FrameLayout roadCard = new FrameLayout(a);
        roadCard.setBackground(roundRect(fill, stroke, sp.cardRadiusPx));
        clipRound(roadCard, sp.cardRadiusPx);
        road = new HighwayRoadView(a);
        road.setAtmosphere(HighwayRoadView.Atmosphere.EV_DARK);
        road.setShowSpeedOverlay(true, prefs.speedUnitMph());
        road.setCarRearBitmap(a.highwayCarBitmap(), a.highwayCarHasLightPad());
        road.setActive(active);
        roadCard.addView(road, new LayoutParams(-1, -1));
        roadCard.setOnClickListener(v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"));

        // Centro: auto hero + 2 acciones pastilla
        LinearLayout center = card(fill, stroke, sp.cardRadiusPx);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));

        LinearLayout hdr = new LinearLayout(a);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        clockTv = label(lastTime.toString(), sp.titleSp + 2f, true, txtMain);
        clockTv.setOnClickListener(v -> ClockToolsDialog.show(a));
        wxTv = label("", sp.bodySp, true, secAccent);
        wxTv.setGravity(Gravity.END);
        hdr.addView(clockTv, new LinearLayout.LayoutParams(0, -2, 1f));
        hdr.addView(wxTv);
        center.addView(hdr);

        carHeroView = new ImageView(a);
        carHeroView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        loadHeroCar(carHeroView);
        carHeroView.setOnClickListener(v -> HomeDialogs.showCarPicker(a));
        center.addView(carHeroView, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout pills = new LinearLayout(a);
        pills.setOrientation(LinearLayout.HORIZONTAL);
        pills.addView(actionBtn("Mapa / Waze", 0x3338BDF8, stroke, Color.WHITE,
                v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación")),
                new LinearLayout.LayoutParams(0, sp.px(40), 1f));
        pills.addView(spacer(sp.px(8)));
        pills.addView(actionBtn("Radio FM", 0x3322D3EE, stroke, Color.WHITE,
                v -> a.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio FM")),
                new LinearLayout.LayoutParams(0, sp.px(40), 1f));
        center.addView(pills);

        // Derecha: caratula alta
        LinearLayout media = buildMediaCard(true, fill, stroke, accent, txtMain, txtSub, light);
        addThreeCols(portrait, roadCard, 1.0f, center, 1.25f, media, 0.95f);
    }

    // ---------- PRESET 2: BENTO LIVE MAP (Foto 2) ----------
    private void buildBentoMapPreset(boolean portrait, int fill, int stroke, int accent, int secAccent,
                                     int txtMain, int txtSub) {
        LinearLayout media = buildMediaCard(false, fill, stroke, accent, txtMain, txtSub, false);
        FrameLayout mapCard = buildEmbeddedMapCard(fill, stroke, accent, "Mapa", "Radio");

        LinearLayout right = card(fill, stroke, sp.cardRadiusPx);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));
        clockTv = label(lastTime.toString(), sp.titleSp + 12f, true, txtMain);
        clockTv.setOnClickListener(v -> ClockToolsDialog.show(a));
        dayTv = label(lastDay.toString(), 11f, false, txtSub);
        wxTv = label("", 13.5f, true, secAccent);
        right.addView(clockTv);
        right.addView(dayTv);
        right.addView(wxTv);

        gauge = new SpeedometerView(a, ThemeConfig.STYLE_MODULAR);
        gauge.bindTheme(ThemeConfig.STYLE_MODULAR, SpeedometerView.Style.DIGITAL, accent, secAccent, false);
        gauge.setCompact(true);
        LinearLayout.LayoutParams lpG = new LinearLayout.LayoutParams(-1, 0, 1f);
        lpG.topMargin = sp.px(4);
        right.addView(gauge, lpG);

        LinearLayout quick = new LinearLayout(a);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        tripTv = label("TRIP 0.0", 11f, true, secAccent);
        tripTv.setOnClickListener(v -> HomeDialogs.confirmTripReset(a));
        odoTv = label("ODO --", 11f, true, 0xFFFFB703);
        odoTv.setGravity(Gravity.END);
        quick.addView(tripTv, new LinearLayout.LayoutParams(0, -2, 1f));
        quick.addView(odoTv);
        right.addView(quick);

        addThreeCols(portrait, media, 0.95f, mapCard, 1.35f, right, 0.95f);
    }

    // ---------- PRESET 3: CLEAN LIGHT (Foto 3) ----------
    private void buildCleanLightPreset(boolean portrait, int fill, int stroke, int accent, int secAccent,
                                       int txtMain, int txtSub) {
        LinearLayout left = card(fill, stroke, sp.cardRadiusPx);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));

        LinearLayout topRow = new LinearLayout(a);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        String vName = prefs.storedVehicleName();
        TextView carName = label(vName.isEmpty() ? "Mi Vehículo" : vName, sp.titleSp, true, txtMain);
        clockTv = label(lastTime.toString(), sp.bodySp + 1f, true, secAccent);
        clockTv.setOnClickListener(v -> ClockToolsDialog.show(a));
        topRow.addView(carName, new LinearLayout.LayoutParams(0, -2, 1f));
        topRow.addView(clockTv);
        left.addView(topRow);

        carHeroView = new ImageView(a);
        carHeroView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        loadHeroCar(carHeroView);
        carHeroView.setOnClickListener(v -> HomeDialogs.showCarPicker(a));
        left.addView(carHeroView, new LinearLayout.LayoutParams(-1, 0, 1.05f));

        gauge = new SpeedometerView(a, ThemeConfig.STYLE_MODULAR);
        gauge.bindTheme(ThemeConfig.STYLE_MODULAR, SpeedometerView.Style.GRADIENT, accent, secAccent, true);
        gauge.setCompact(true);
        left.addView(gauge, new LinearLayout.LayoutParams(-1, 0, 1.0f));

        FrameLayout mapCard = buildEmbeddedMapCard(fill, stroke, accent, "Waze / Nav", "Radio");
        LinearLayout media = buildMediaCard(true, fill, stroke, accent, txtMain, txtSub, true);

        addThreeCols(portrait, left, 0.98f, mapCard, 1.32f, media, 0.98f);
    }

    // ---------- PRESET 4: CAR AUDIO DECK ----------
    private void buildCarAudioPreset(boolean portrait, int fill, int stroke, int accent, int secAccent,
                                     int txtMain, int txtSub) {
        LinearLayout left = card(fill, stroke, sp.cardRadiusPx);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setPadding(sp.px(10), sp.px(8), sp.px(10), sp.px(8));
        clockTv = label(lastTime.toString(), sp.titleSp, true, txtMain);
        clockTv.setOnClickListener(v -> ClockToolsDialog.show(a));
        left.addView(clockTv);
        gauge = new SpeedometerView(a, ThemeConfig.STYLE_MODULAR);
        gauge.bindTheme(ThemeConfig.STYLE_MODULAR, SpeedometerView.Style.SPL_RING, secAccent, accent, false);
        gauge.setCompact(true);
        left.addView(gauge, new LinearLayout.LayoutParams(-1, 0, 1f));
        tripTv = label("TRIP 0.0 km", 11f, true, secAccent);
        tripTv.setOnClickListener(v -> HomeDialogs.confirmTripReset(a));
        left.addView(tripTv);

        LinearLayout center = buildMediaCard(false, fill, stroke, accent, txtMain, txtSub, false);
        spectrum = new SpectrumView(a);
        LinearLayout.LayoutParams lpSpec = new LinearLayout.LayoutParams(-1, sp.px(42));
        lpSpec.topMargin = sp.px(4);
        center.addView(spectrum, Math.min(2, center.getChildCount()), lpSpec);

        LinearLayout right = card(fill, stroke, sp.cardRadiusPx);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(sp.px(10), sp.px(10), sp.px(10), sp.px(10));
        right.addView(label("CONSOLA DE POTENCIA", 10.5f, true, secAccent));

        ampBtnRef = new LinearLayout(a);
        ampBtnRef.setOrientation(LinearLayout.HORIZONTAL);
        ampBtnRef.setGravity(Gravity.CENTER_VERTICAL);
        ampBtnRef.setPadding(sp.px(10), sp.px(10), sp.px(10), sp.px(10));
        ampLedTv = label("●", 20f, true, 0xFF10B981);
        LinearLayout ampTxt = new LinearLayout(a);
        ampTxt.setOrientation(LinearLayout.VERTICAL);
        ampTxt.setPadding(sp.px(8), 0, 0, 0);
        ampLabelTv = label("AMP ON", 13f, true, Color.WHITE);
        ampSubTv = label("Amplificador MCU", 10f, false, txtSub);
        ampTxt.addView(ampLabelTv);
        ampTxt.addView(ampSubTv);
        ampBtnRef.addView(ampLedTv);
        ampBtnRef.addView(ampTxt, new LinearLayout.LayoutParams(0, -2, 1f));
        ampBtnRef.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            boolean next = mcu.toggleExternalAmp();
            refreshAmpUi(next);
            Toast.makeText(a, next ? "Amplificador encendido" : "Amplificador apagado", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams lpAmp = new LinearLayout.LayoutParams(-1, -2);
        lpAmp.topMargin = sp.px(8);
        lpAmp.bottomMargin = sp.px(8);
        right.addView(ampBtnRef, lpAmp);

        LinearLayout vTop = new LinearLayout(a);
        vTop.setOrientation(LinearLayout.HORIZONTAL);
        vTop.addView(label("VOLUMEN", 10.5f, true, txtSub), new LinearLayout.LayoutParams(0, -2, 1f));
        volBigTv = label("0", 19f, true, Color.WHITE);
        vTop.addView(volBigTv);
        right.addView(vTop);

        volBar = new LuxuryHome.Bar(a, secAccent);
        volBar.setTrackColor(0x33FFFFFF);
        LinearLayout.LayoutParams lpVb = new LinearLayout.LayoutParams(-1, sp.px(6));
        lpVb.topMargin = sp.px(4);
        lpVb.bottomMargin = sp.px(8);
        right.addView(volBar, lpVb);

        LinearLayout vBtns = new LinearLayout(a);
        vBtns.setOrientation(LinearLayout.HORIZONTAL);
        vBtns.addView(actionBtn("−", 0xFF1E293B, stroke, Color.WHITE, v -> {
            mcu.stepVolume(-2);
            refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        }), new LinearLayout.LayoutParams(0, sp.px(38), 1f));
        vBtns.addView(spacer(sp.px(6)));
        muteBtnTv = actionBtn("MUTE", 0xFF334155, stroke, Color.WHITE, v -> {
            mcu.toggleMute();
            refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        });
        vBtns.addView(muteBtnTv, new LinearLayout.LayoutParams(0, sp.px(38), 1.3f));
        vBtns.addView(spacer(sp.px(6)));
        vBtns.addView(actionBtn("+", 0xFF1E293B, stroke, Color.WHITE, v -> {
            mcu.stepVolume(2);
            refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        }), new LinearLayout.LayoutParams(0, sp.px(38), 1f));
        right.addView(vBtns);

        LinearLayout qBtns = new LinearLayout(a);
        qBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpQ = new LinearLayout.LayoutParams(-1, -2);
        lpQ.topMargin = sp.px(8);
        qBtns.addView(actionBtn("EQ", 0xFF7C3AED, stroke, Color.WHITE,
                v -> a.openSlot(LauncherPrefs.SHORTCUT_EQ, "Ecualizador")),
                new LinearLayout.LayoutParams(0, sp.px(40), 1f));
        qBtns.addView(spacer(sp.px(6)));
        qBtns.addView(actionBtn("LOUD", 0xFF0E7490, stroke, Color.WHITE, v -> {
            LoudnessInit.apply(a);
            Toast.makeText(a, "Loudness activado en DSP", Toast.LENGTH_SHORT).show();
        }), new LinearLayout.LayoutParams(0, sp.px(40), 1f));
        right.addView(qBtns, lpQ);

        refreshAmpUi(mcu.isExternalAmpOn());
        refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        addThreeCols(portrait, left, 0.95f, center, 1.3f, right, 1.0f);
    }

    private FrameLayout buildEmbeddedMapCard(int fill, int stroke, int accent, String btn1, String btn2) {
        FrameLayout mapCard = new FrameLayout(a);
        mapCard.setBackground(roundRect(fill, stroke, sp.cardRadiusPx));
        clipRound(mapCard, sp.cardRadiusPx);
        mapAnchorRef = mapCard;
        mapContainer.setTag(null);
        mapContainer.setBackgroundColor(Color.TRANSPARENT);
        mapCard.addView(mapContainer, new LayoutParams(-1, -1));
        mapArrow.setTag(null);
        mapArrow.setColorFilter(accent);
        mapCard.addView(mapArrow, new LayoutParams(sp.px(28), sp.px(28), Gravity.CENTER));
        final View tap = new View(a);
        tap.setOnClickListener(v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"));
        mapCard.addView(tap, new LayoutParams(-1, -1));

        // Reproductor de video local embebido (alterna con Mapa/Waze en 1 toque)
        inlineVideo = new InlineVideoView(a);
        inlineVideo.setVisibility(GONE);
        mapCard.addView(inlineVideo, new LayoutParams(-1, -1));

        // Pills superiores: Mapa / Waze | Video | OBD-II
        LinearLayout topSwitch = new LinearLayout(a);
        topSwitch.setOrientation(LinearLayout.HORIZONTAL);
        topSwitch.setPadding(sp.px(8), sp.px(8), sp.px(8), 0);
        final TextView tabMap = actionBtn("🗺 Mapa / Waze", 0xDD0EA5E9, 0x66FFFFFF, Color.WHITE, null);
        final TextView tabVid = actionBtn("🎬 Video", 0xCC0F172A, stroke, Color.WHITE, null);
        final TextView tabObd = actionBtn("⚡ OBD-II", 0xCC0F172A, 0x66F59E0B, 0xFFFDE68A,
                v -> ObdDialog.show(a));
        tabMap.setOnClickListener(v -> {
            if (inlineVideo != null) inlineVideo.pauseAndHide();
            mapContainer.setVisibility(VISIBLE);
            mapArrow.setVisibility(VISIBLE);
            tap.setVisibility(VISIBLE);
            tabMap.setBackground(roundRect(0xDD0EA5E9, 0x66FFFFFF, sp.px(10)));
            tabVid.setBackground(roundRect(0xCC0F172A, stroke, sp.px(10)));
        });
        tabVid.setOnClickListener(v -> {
            mapContainer.setVisibility(GONE);
            mapArrow.setVisibility(GONE);
            tap.setVisibility(GONE);
            if (inlineVideo != null) inlineVideo.activate();
            tabVid.setBackground(roundRect(0xDD0284C7, 0x66FFFFFF, sp.px(10)));
            tabMap.setBackground(roundRect(0xCC0F172A, stroke, sp.px(10)));
        });
        topSwitch.addView(tabMap, new LinearLayout.LayoutParams(0, sp.px(32), 1.15f));
        topSwitch.addView(spacer(sp.px(6)));
        topSwitch.addView(tabVid, new LinearLayout.LayoutParams(0, sp.px(32), 0.9f));
        topSwitch.addView(spacer(sp.px(6)));
        topSwitch.addView(tabObd, new LinearLayout.LayoutParams(0, sp.px(32), 0.85f));
        mapCard.addView(topSwitch, new LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout bot = new LinearLayout(a);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        bot.setPadding(sp.px(10), 0, sp.px(10), sp.px(10));
        bot.addView(actionBtn(btn1, accent, 0x55FFFFFF, Color.WHITE,
                v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación")),
                new LinearLayout.LayoutParams(0, sp.px(34), 1f));
        bot.addView(spacer(sp.px(8)));
        bot.addView(actionBtn(btn2, 0xDD0F172A, stroke, Color.WHITE,
                v -> a.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio FM")),
                new LinearLayout.LayoutParams(0, sp.px(34), 0.85f));
        mapCard.addView(bot, new LayoutParams(-1, -2, Gravity.BOTTOM));
        return mapCard;
    }

    private LinearLayout buildMediaCard(boolean tall, int fill, int stroke, int accent,
                                        int txtMain, int txtSub, boolean light) {
        LinearLayout m = card(fill, stroke, sp.cardRadiusPx);
        m.setOrientation(LinearLayout.VERTICAL);
        m.setGravity(Gravity.CENTER_HORIZONTAL);
        m.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));
        mediaSwipeRef = m;

        coverView = new ImageView(a);
        coverView.setBackground(roundRect(light ? 0xFFE0F2FE : 0x2838BDF8, stroke, sp.px(16)));
        clipRound(coverView, sp.px(16));
        if (tall) {
            m.addView(coverView, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            int sz = sp.px(92);
            m.addView(coverView, new LinearLayout.LayoutParams(sz, sz));
        }

        songTv = label("Sin reproducción", sp.titleSp - 1f, true, txtMain);
        songTv.setSingleLine(true);
        songTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lpS = new LinearLayout.LayoutParams(-1, -2);
        lpS.topMargin = sp.px(8);
        m.addView(songTv, lpS);

        artistTv = label("Kazevel Audio", sp.bodySp - 1f, false, txtSub);
        artistTv.setSingleLine(true);
        artistTv.setGravity(Gravity.CENTER);
        m.addView(artistTv, new LinearLayout.LayoutParams(-1, -2));

        mediaProg = new LuxuryHome.Bar(a, accent);
        mediaProg.setTrackColor(light ? 0x220F172A : 0x33FFFFFF);
        LinearLayout.LayoutParams lpP = new LinearLayout.LayoutParams(-1, sp.px(5));
        lpP.topMargin = sp.px(7);
        m.addView(mediaProg, lpP);

        LinearLayout tr = new LinearLayout(a);
        tr.setOrientation(LinearLayout.HORIZONTAL);
        elapsedTv = label("00:00", 10.5f, false, txtSub);
        remainTv = label("--:--", 10.5f, false, txtSub);
        remainTv.setGravity(Gravity.END);
        tr.addView(elapsedTv, new LinearLayout.LayoutParams(0, -2, 1f));
        tr.addView(remainTv);
        m.addView(tr, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout ctrl = new LinearLayout(a);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setGravity(Gravity.CENTER);
        ctrl.setPadding(0, sp.px(6), 0, 0);
        int secBg = light ? 0x1E0F172A : 0x33FFFFFF;
        ctrl.addView(mediaBtn(R.drawable.ic_prev, false, secBg, txtMain, v -> a.nowPlayingControl(0)));
        ctrl.addView(spacer(sp.px(12)));
        playBtn = mediaBtn(R.drawable.ic_play, true, accent, Color.WHITE, v -> a.nowPlayingControl(1));
        ctrl.addView(playBtn);
        ctrl.addView(spacer(sp.px(12)));
        ctrl.addView(mediaBtn(R.drawable.ic_next, false, secBg, txtMain, v -> a.nowPlayingControl(2)));
        m.addView(ctrl);
        return m;
    }

    private void addThreeCols(boolean portrait, View v1, float w1, View v2, float w2, View v3, float w3) {
        if (portrait) {
            bodyHost.addView(v1, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, w1, 0, sp.gapPx));
            bodyHost.addView(v2, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, w2, 0, sp.gapPx));
            bodyHost.addView(v3, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, w3, 0, 0));
        } else {
            bodyHost.addView(v1, lp(0, ViewGroup.LayoutParams.MATCH_PARENT, w1, sp.gapPx, 0));
            bodyHost.addView(v2, lp(0, ViewGroup.LayoutParams.MATCH_PARENT, w2, sp.gapPx, 0));
            bodyHost.addView(v3, lp(0, ViewGroup.LayoutParams.MATCH_PARENT, w3, 0, 0));
        }
    }

    private void loadHeroCar(ImageView iv) {
        Bitmap bm = a.luxuryCarBitmap();
        if (bm != null) {
            iv.setImageBitmap(bm);
        } else {
            iv.setImageDrawable(null);
        }
    }

    private void pushCachedState() {
        setClock(lastTime, lastDay);
        setSpeed(lastSpeed);
        setWeather(lastWeather);
        setMusic(lastSong, lastArtist, lastArt, lastPlaying);
        setProgress(lastFrac, lastElapsed, lastRemain);
        refresh();
    }

    private void refreshAmpUi(boolean on) {
        if (ampBtnRef == null) return;
        ampLedTv.setTextColor(on ? 0xFF10B981 : 0xFFEF4444);
        ampLabelTv.setText(on ? "AMP ENCENDIDO" : "AMP APAGADO");
        ampSubTv.setText(mcu.isMcuAvailable() ? (on ? "Salida remota activa" : "Salida remota en pausa") : "Requiere MCU Jancar");
        ampBtnRef.setBackground(roundRect(on ? 0x3310B981 : 0x33EF4444, on ? 0xFF10B981 : 0xFFEF4444, sp.px(14)));
    }

    private void refreshVolumeUi(int vol, int max, boolean muted) {
        if (volBigTv == null) return;
        volBigTv.setText(muted ? "MUTE" : String.valueOf(Math.max(0, vol)));
        volBigTv.setTextColor(muted ? 0xFFEF4444 : Color.WHITE);
        if (volBar != null) volBar.setFraction(muted ? 0f : (vol / (float) Math.max(1, max)));
        if (muteBtnTv != null) muteBtnTv.setText(muted ? "UNMUTE" : "MUTE");
        if (gauge != null && PRESET_AUDIO.equals(activePreset)) {
            gauge.setAudioLevel(muted ? 0f : (vol / (float) Math.max(1, max)));
        }
    }

    private void updateVoltageOnlyIfReal() {
        if (voltTv == null) return;
        Float v = a.batteryVoltage();
        if (v != null) {
            voltTv.setVisibility(VISIBLE);
            voltTv.setText(String.format(Locale.US, "⚡ %.1f V", v));
            voltTv.setTextColor(v < 11.8f ? 0xFFEF4444 : (v < 12.6f ? 0xFFF59E0B : 0xFF10B981));
        } else {
            voltTv.setVisibility(GONE);
        }
    }

    // ---------- ThemeOverlay ----------

    @Override
    public View asView() {
        return this;
    }

    @Override
    public void refresh() {
        applyShellPadding();
        dockVol.syncVisibility(prefs);
        if (tripTv != null) tripTv.setText(String.format(Locale.US, "TRIP %.1f km", prefs.trip()));
        if (odoTv != null) odoTv.setText(String.format(Locale.US, "ODO %d km", Odometer.currentKm(a)));
        if (road != null) {
            road.setTripText(String.format(Locale.US, "TRIP %.1f km", prefs.trip()));
            road.setCarRearBitmap(a.highwayCarBitmap(), a.highwayCarHasLightPad());
        }
        updateVoltageOnlyIfReal();
        refreshAmpUi(mcu.isExternalAmpOn());
    }

    @Override
    public void invalidateCar() {
        if (carHeroView != null) loadHeroCar(carHeroView);
        if (road != null) road.setCarRearBitmap(a.highwayCarBitmap(), a.highwayCarHasLightPad());
    }

    @Override
    public void setSpeed(int kmh) {
        lastSpeed = kmh;
        if (gauge != null) gauge.setSpeed(kmh);
        if (road != null) road.setSpeed(kmh);
        updateVoltageOnlyIfReal();
    }

    @Override
    public void setClock(CharSequence time, CharSequence day) {
        lastTime = time != null ? time : "--:--";
        lastDay = day != null ? day : "";
        if (clockTv != null) clockTv.setText(lastTime);
        if (dayTv != null) dayTv.setText(lastDay);
    }

    @Override
    public void setNav(Drawable icon, CharSequence name) { }

    @Override
    public void setWeather(Weather w) {
        lastWeather = w;
        if (wxTv != null && w != null) wxTv.setText(w.temp + "°C");
    }

    @Override
    public void setMusic(CharSequence title, CharSequence subtitle, Bitmap art, boolean playing) {
        String clean = title != null ? title.toString().trim() : "";
        if (clean.isEmpty() || clean.equalsIgnoreCase("Not Provided")) clean = "Sin reproducción";
        lastSong = clean;
        lastArtist = subtitle != null && subtitle.length() > 0 ? subtitle : "Kazevel Audio";
        lastArt = art;
        lastPlaying = playing;
        if (songTv != null) songTv.setText(lastSong);
        if (artistTv != null) artistTv.setText(lastArtist);
        if (coverView != null) {
            boolean light = PRESET_CLEAN.equals(activePreset);
            if (art != null) {
                coverView.clearColorFilter();
                coverView.setPadding(0, 0, 0, 0);
                coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                coverView.setImageBitmap(art);
            } else {
                coverView.setPadding(sp.px(18), sp.px(18), sp.px(18), sp.px(18));
                coverView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                coverView.setColorFilter(light ? 0xFF0284C7 : Color.WHITE);
                coverView.setImageResource(R.drawable.ic_music);
            }
        }
        if (playBtn != null) playBtn.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        if (spectrum != null) spectrum.setPlaying(playing && active);
    }

    @Override
    public void setProgress(float fraction, CharSequence elapsed, CharSequence remaining) {
        lastFrac = fraction;
        lastElapsed = elapsed != null ? elapsed : "00:00";
        lastRemain = remaining != null ? remaining : "--:--";
        if (mediaProg != null) mediaProg.setFraction(fraction);
        if (elapsedTv != null) elapsedTv.setText(lastElapsed);
        if (remainTv != null) remainTv.setText(lastRemain);
    }

    @Override
    public void onLocation(Location l) { }

    @Override
    public View mediaSwipeView() {
        return mediaSwipeRef;
    }

    @Override
    public View embeddedWindowAnchor() {
        return mapAnchorRef;
    }

    @Override
    public void setActive(boolean on) {
        active = on;
        if (road != null) road.setActive(on);
        if (spectrum != null) spectrum.setPlaying(on && lastPlaying);
        if (on && !listenerAttached) {
            listenerAttached = true;
            mcu.addVolumeListener(this);
        } else if (!on && listenerAttached) {
            listenerAttached = false;
            mcu.removeVolumeListener(this);
        }
    }

    @Override
    public void release() {
        setActive(false);
        detachMap();
    }

    @Override
    public void onVolumeEvent(int vol, int max, boolean muted, boolean fromExternal) {
        refreshVolumeUi(vol, max, muted);
    }

    // ---------- Helpers UI ----------

    private TextView presetChip(String text, String presetId, int accent, boolean light) {
        boolean sel = presetId.equals(activePreset);
        TextView tv = label(text, 11.5f, true, sel ? Color.WHITE : (light ? 0xFF0F172A : 0xFFE2E8F0));
        tv.setPadding(sp.px(11), sp.px(5), sp.px(11), sp.px(5));
        tv.setBackground(roundRect(sel ? accent : (light ? 0xDDFFFFFF : 0x990F172A),
                sel ? Color.WHITE : (light ? 0xFFCBD5E1 : 0x44FFFFFF), sp.px(16)));
        tv.setOnClickListener(v -> switchPreset(presetId));
        return tv;
    }

    private LinearLayout card(int fill, int stroke, int radiusPx) {
        LinearLayout l = new LinearLayout(a);
        l.setBackground(roundRect(fill, stroke, radiusPx));
        return l;
    }

    private TextView actionBtn(String text, int bg, int stroke, int fg, OnClickListener l) {
        TextView tv = label(text, 12.5f, true, fg);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(roundRect(bg, stroke, sp.px(12)));
        tv.setOnClickListener(l);
        return tv;
    }

    private ImageButton mediaBtn(int iconRes, boolean primary, int bg, int fg, OnClickListener l) {
        ImageButton b = new ImageButton(a);
        b.setImageResource(iconRes);
        b.setColorFilter(fg);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int sz = sp.px(primary ? 48 : 38), pad = sp.px(primary ? 11 : 9);
        b.setPadding(pad, pad, pad, pad);
        b.setBackground(roundRect(bg, primary ? 0x66FFFFFF : 0x33FFFFFF, sz / 2));
        b.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
        b.setOnClickListener(l);
        return b;
    }

    private ImageButton alarmDockBtn(int iconRes, int tint, OnClickListener l) {
        ImageButton b = new ImageButton(a);
        b.setImageResource(iconRes);
        b.setColorFilter(tint);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int sz = sp.px(38), pad = sp.px(8);
        b.setPadding(pad, pad, pad, pad);
        b.setBackground(roundRect(0x22FFFFFF, tint, sz / 2));
        b.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
        b.setOnClickListener(l);
        return b;
    }

    private GradientDrawable roundRect(int fill, int stroke, int radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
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

    private TextView label(String text, float spSize, boolean bold, int color) {
        TextView tv = new TextView(a);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSize);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private View spacer(int pxSize) {
        View v = new View(a);
        v.setLayoutParams(new LinearLayout.LayoutParams(pxSize, 1));
        return v;
    }

    private LinearLayout.LayoutParams lp(int w, int h, float weight, int endM, int botM) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h, weight);
        lp.setMarginEnd(endM);
        lp.bottomMargin = botM;
        return lp;
    }
}
