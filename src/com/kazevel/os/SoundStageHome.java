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
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Tema estrella "Sound Stage Pro" (Car Audio / SPL Edition).
 * Aprovecha el hardware REAL de McuAudio en radios Jancar:
 * - Boton AMP ON/OFF (ISystem.setExternalPowerAmplifier + external_amp_switch)
 * - Volumen maestro real, Mute hardware y eventos en vivo
 * - Loudness (AudioParam 27) y acceso directo al ecualizador nativo
 * - Velocimetro intercambiable por swipe (default: Anillo Audio SPL)
 * - Voltaje de bateria UNICAMENTE si LightsMonitor/OBD2 reporta valor real
 */
final class SoundStageHome extends FrameLayout implements ThemeOverlay, McuAudio.VolumeListener {

    private static final int BG_TOP = 0xFF060A12;
    private static final int BG_BOT = 0xFF100B1D;
    private static final int CARD_FILL = 0xD90E1626;
    private static final int CARD_STROKE = 0x44FF3366;
    private static final int ACCENT_SPL = 0xFFFF2E63;
    private static final int ACCENT_CYAN = 0xFF22D3EE;
    private static final int GREEN_ON = 0xFF10B981;
    private static final int MUTED_TXT = 0xFF94A3B8;

    private final WebHomeActivity a;
    private final LauncherPrefs prefs;
    private final McuAudio mcu;
    private final ScreenProfile sp;

    private final LinearLayout mainShell;
    private final SpeedometerView gauge;
    private final TextView voltCardTitle, voltValue;
    private final View voltCard;
    private final TextView odoLine, tripLine, clockText, weatherText;

    private final View mediaCard;
    private final ImageView cover;
    private final TextView songText, artistText, elapsedText, remainText;
    private final SpectrumView spectrum;
    private final LuxuryHome.Bar progressBar;
    private final ImageButton playBtn;

    private final TextView ampLed, ampLabel, ampSub;
    private final LinearLayout ampBtn;
    private final TextView volBig, muteBtn;
    private final LuxuryHome.Bar volBar;
    private final DockVolumePill dockVol;

    private boolean active;
    private boolean musicPlaying;
    private boolean listenerAttached;
    private int lastVol;
    private int lastMax = 30;
    private boolean lastMuted;

    SoundStageHome(WebHomeActivity activity) {
        super(activity);
        this.a = activity;
        this.prefs = new LauncherPrefs(activity);
        this.mcu = McuAudio.get(activity);
        this.sp = ScreenProfile.of(activity);
        setClickable(true);
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{BG_TOP, BG_BOT}));

        mainShell = new LinearLayout(a);
        mainShell.setOrientation(LinearLayout.VERTICAL);
        mainShell.setPadding(
                sp.padPx + sp.safeLeftPx,
                Math.max(sp.padPx, TopStatusBar.reservedHeightPx(a)) + sp.safeTopPx,
                sp.padPx + sp.safeRightPx,
                sp.padPx + sp.safeBottomPx);
        addView(mainShell, new LayoutParams(-1, -1));

        // --- Fila principal de 3 zonas (en vertical se apila limpiamente) ---
        boolean portrait = (sp.mode == ScreenProfile.Mode.PORTRAIT);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(portrait ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        mainShell.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));

        // ========== ZONA 1: Velocimetro SPL + Voltaje real + ODO ==========
        LinearLayout leftCol = card(CARD_FILL, CARD_STROKE, sp.cardRadiusPx);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        leftCol.setGravity(Gravity.CENTER_HORIZONTAL);
        leftCol.setPadding(sp.px(10), sp.px(8), sp.px(10), sp.px(8));

        LinearLayout hdrLeft = new LinearLayout(a);
        hdrLeft.setOrientation(LinearLayout.HORIZONTAL);
        hdrLeft.setGravity(Gravity.CENTER_VERTICAL);
        clockText = label("--:--", sp.titleSp, true, Color.WHITE);
        clockText.setOnClickListener(v -> ClockToolsDialog.show(a));
        weatherText = label("", sp.bodySp - 1f, false, ACCENT_CYAN);
        weatherText.setGravity(Gravity.END);
        hdrLeft.addView(clockText, new LinearLayout.LayoutParams(0, -2, 1f));
        hdrLeft.addView(weatherText, new LinearLayout.LayoutParams(-2, -2));
        leftCol.addView(hdrLeft, new LinearLayout.LayoutParams(-1, -2));

        gauge = new SpeedometerView(a, ThemeConfig.STYLE_SOUND_STAGE);
        gauge.bindTheme(ThemeConfig.STYLE_SOUND_STAGE, SpeedometerView.Style.SPL_RING,
                ACCENT_CYAN, ACCENT_SPL, false);
        gauge.setCompact(sp.mode == ScreenProfile.Mode.COMPACT_LAND);
        leftCol.addView(gauge, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Voltaje de bateria (OCULTO si no existe dato real del hardware/OBD2)
        LinearLayout voltBox = card(0x331E293B, 0x5522D3EE, sp.px(12));
        voltBox.setOrientation(LinearLayout.HORIZONTAL);
        voltBox.setGravity(Gravity.CENTER_VERTICAL);
        voltBox.setPadding(sp.px(10), sp.px(5), sp.px(10), sp.px(5));
        voltCardTitle = label("BATERÍA", 10.5f, true, MUTED_TXT);
        voltValue = label("", 17f, true, 0xFF34D399);
        voltValue.setGravity(Gravity.END);
        voltBox.addView(voltCardTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        voltBox.addView(voltValue, new LinearLayout.LayoutParams(-2, -2));
        voltCard = voltBox;
        voltCard.setVisibility(GONE);
        LinearLayout.LayoutParams lpVolt = new LinearLayout.LayoutParams(-1, -2);
        lpVolt.topMargin = sp.px(4);
        leftCol.addView(voltBox, lpVolt);

        LinearLayout odoRow = new LinearLayout(a);
        odoRow.setOrientation(LinearLayout.HORIZONTAL);
        odoRow.setPadding(sp.px(2), sp.px(6), sp.px(2), 0);
        odoLine = label("ODO --", sp.bodySp - 1.5f, true, 0xFFFFB703);
        tripLine = label("TRIP --", sp.bodySp - 1.5f, true, ACCENT_CYAN);
        tripLine.setGravity(Gravity.END);
        tripLine.setOnClickListener(v -> HomeDialogs.confirmTripReset(a));
        odoRow.addView(odoLine, new LinearLayout.LayoutParams(0, -2, 1f));
        odoRow.addView(tripLine, new LinearLayout.LayoutParams(-2, -2));
        leftCol.addView(odoRow, new LinearLayout.LayoutParams(-1, -2));

        // ========== ZONA 2: Escenario Multimedia + Espectro ==========
        LinearLayout centerCol = card(0xEE111324, 0x5522D3EE, sp.cardRadiusPx);
        centerCol.setOrientation(LinearLayout.VERTICAL);
        centerCol.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));
        mediaCard = centerCol;

        LinearLayout tagRow = new LinearLayout(a);
        tagRow.setOrientation(LinearLayout.HORIZONTAL);
        tagRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView stageTag = label("SOUND STAGE PRO", 10.5f, true, ACCENT_SPL);
        tagRow.addView(stageTag, new LinearLayout.LayoutParams(0, -2, 1f));
        tagRow.addView(sourcePill("BT", () -> a.openSlot(LauncherPrefs.SHORTCUT_BT, "Bluetooth")));
        tagRow.addView(spacer(sp.px(5)));
        tagRow.addView(sourcePill("USB", () -> a.openSlot(LauncherPrefs.SHORTCUT_LOCAL, "Música local")));
        tagRow.addView(spacer(sp.px(5)));
        tagRow.addView(sourcePill("FM", () -> a.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio FM")));
        centerCol.addView(tagRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout artRow = new LinearLayout(a);
        artRow.setOrientation(LinearLayout.HORIZONTAL);
        artRow.setGravity(Gravity.CENTER_VERTICAL);
        artRow.setPadding(0, sp.px(8), 0, sp.px(6));

        int artSz = portrait ? sp.px(86) : sp.px(sp.mode == ScreenProfile.Mode.COMPACT_LAND ? 92 : 124);
        cover = new ImageView(a);
        cover.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        cover.setPadding(sp.px(14), sp.px(14), sp.px(14), sp.px(14));
        cover.setImageResource(R.drawable.ic_music);
        cover.setBackground(roundRect(0xFF1E1B3A, ACCENT_SPL, sp.px(16)));
        clipRound(cover, sp.px(16));
        artRow.addView(cover, new LinearLayout.LayoutParams(artSz, artSz));

        LinearLayout meta = new LinearLayout(a);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.setPadding(sp.px(12), 0, 0, 0);
        songText = label("Sin reproducción", sp.titleSp + 1f, true, Color.WHITE);
        songText.setMaxLines(2);
        artistText = label("Conecta BT, USB o Radio", sp.bodySp, false, MUTED_TXT);
        artistText.setSingleLine(true);
        meta.addView(songText);
        LinearLayout.LayoutParams lpArtSub = new LinearLayout.LayoutParams(-1, -2);
        lpArtSub.topMargin = sp.px(3);
        meta.addView(artistText, lpArtSub);
        artRow.addView(meta, new LinearLayout.LayoutParams(0, -2, 1f));
        centerCol.addView(artRow, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Espectro de audio real / reactivo
        spectrum = new SpectrumView(a);
        LinearLayout.LayoutParams lpSpec = new LinearLayout.LayoutParams(-1, sp.px(portrait ? 46 : 54));
        lpSpec.bottomMargin = sp.px(6);
        centerCol.addView(spectrum, lpSpec);

        progressBar = new LuxuryHome.Bar(a, ACCENT_SPL);
        progressBar.setTrackColor(0x33FFFFFF);
        centerCol.addView(progressBar, new LinearLayout.LayoutParams(-1, sp.px(5)));

        LinearLayout timeRow = new LinearLayout(a);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setPadding(0, sp.px(3), 0, sp.px(4));
        elapsedText = label("00:00", 11f, false, MUTED_TXT);
        remainText = label("--:--", 11f, false, MUTED_TXT);
        remainText.setGravity(Gravity.END);
        timeRow.addView(elapsedText, new LinearLayout.LayoutParams(0, -2, 1f));
        timeRow.addView(remainText, new LinearLayout.LayoutParams(-2, -2));
        centerCol.addView(timeRow);

        LinearLayout ctrlRow = new LinearLayout(a);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
        ctrlRow.setGravity(Gravity.CENTER);
        ctrlRow.addView(mediaBtn(R.drawable.ic_prev, false, v -> a.nowPlayingControl(0)));
        ctrlRow.addView(spacer(sp.px(18)));
        playBtn = mediaBtn(R.drawable.ic_play, true, v -> a.nowPlayingControl(1));
        ctrlRow.addView(playBtn);
        ctrlRow.addView(spacer(sp.px(18)));
        ctrlRow.addView(mediaBtn(R.drawable.ic_next, false, v -> a.nowPlayingControl(2)));
        centerCol.addView(ctrlRow, new LinearLayout.LayoutParams(-1, -2));

        // ========== ZONA 3: Consola Car Audio (AMP ON/OFF, VOL, MUTE, LOUD, EQ) ==========
        LinearLayout rightCol = card(CARD_FILL, CARD_STROKE, sp.cardRadiusPx);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setPadding(sp.px(11), sp.px(10), sp.px(11), sp.px(10));

        TextView ampTitle = label("CONSOLA DE POTENCIA", 10.5f, true, ACCENT_CYAN);
        rightCol.addView(ampTitle);

        // Boton principal AMP ON/OFF real (MCU Jancar)
        ampBtn = new LinearLayout(a);
        ampBtn.setOrientation(LinearLayout.HORIZONTAL);
        ampBtn.setGravity(Gravity.CENTER_VERTICAL);
        ampBtn.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));
        ampBtn.setClickable(true);
        ampLed = label("●", 22f, true, GREEN_ON);
        LinearLayout ampTxtCol = new LinearLayout(a);
        ampTxtCol.setOrientation(LinearLayout.VERTICAL);
        ampTxtCol.setPadding(sp.px(10), 0, 0, 0);
        ampLabel = label("AMP ENCENDIDO", 13.5f, true, Color.WHITE);
        ampSub = label("Amplificador externo MCU", 10.5f, false, MUTED_TXT);
        ampTxtCol.addView(ampLabel);
        ampTxtCol.addView(ampSub);
        ampBtn.addView(ampLed);
        ampBtn.addView(ampTxtCol, new LinearLayout.LayoutParams(0, -2, 1f));
        ampBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            boolean next = mcu.toggleExternalAmp();
            refreshAmpUi(next);
            Toast.makeText(a, next ? "Amplificador encendido" : "Amplificador apagado", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams lpAmp = new LinearLayout.LayoutParams(-1, -2);
        lpAmp.topMargin = sp.px(8);
        lpAmp.bottomMargin = sp.px(8);
        rightCol.addView(ampBtn, lpAmp);

        // Volumen maestro real + Mute
        LinearLayout volBox = card(0x330F172A, 0x44334155, sp.px(14));
        volBox.setOrientation(LinearLayout.VERTICAL);
        volBox.setPadding(sp.px(10), sp.px(8), sp.px(10), sp.px(8));

        LinearLayout volTop = new LinearLayout(a);
        volTop.setOrientation(LinearLayout.HORIZONTAL);
        volTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView volLbl = label("VOLUMEN", 10.5f, true, MUTED_TXT);
        volBig = label("15", 22f, true, Color.WHITE);
        volTop.addView(volLbl, new LinearLayout.LayoutParams(0, -2, 1f));
        volTop.addView(volBig);
        volBox.addView(volTop);

        volBar = new LuxuryHome.Bar(a, ACCENT_CYAN);
        volBar.setTrackColor(0x33FFFFFF);
        LinearLayout.LayoutParams lpVb = new LinearLayout.LayoutParams(-1, sp.px(6));
        lpVb.topMargin = sp.px(5);
        lpVb.bottomMargin = sp.px(8);
        volBox.addView(volBar, lpVb);

        LinearLayout volBtns = new LinearLayout(a);
        volBtns.setOrientation(LinearLayout.HORIZONTAL);
        volBtns.addView(actionChip("−", 0xFF1E293B, v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            mcu.stepVolume(-2);
            refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        }), new LinearLayout.LayoutParams(0, sp.px(40), 1f));
        volBtns.addView(spacer(sp.px(6)));
        muteBtn = actionChip("MUTE", 0xFF334155, v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            mcu.toggleMute();
            refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        });
        volBtns.addView(muteBtn, new LinearLayout.LayoutParams(0, sp.px(40), 1.3f));
        volBtns.addView(spacer(sp.px(6)));
        volBtns.addView(actionChip("+", 0xFF1E293B, v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            mcu.stepVolume(2);
            refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        }), new LinearLayout.LayoutParams(0, sp.px(40), 1f));
        volBox.addView(volBtns);
        rightCol.addView(volBox, new LinearLayout.LayoutParams(-1, -2));

        // Acciones rapidas Car Audio: Ecualizador y Loudness
        LinearLayout audioQuick = new LinearLayout(a);
        audioQuick.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpAq = new LinearLayout.LayoutParams(-1, -2);
        lpAq.topMargin = sp.px(8);
        audioQuick.addView(actionChip("ECUALIZADOR", 0xFF7C3AED,
                v -> a.openSlot(LauncherPrefs.SHORTCUT_EQ, "Ecualizador")),
                new LinearLayout.LayoutParams(0, sp.px(44), 1.35f));
        audioQuick.addView(spacer(sp.px(6)));
        audioQuick.addView(actionChip("LOUD", 0xFF0E7490, v -> {
            LoudnessInit.apply(a);
            Toast.makeText(a, "Loudness activado en DSP", Toast.LENGTH_SHORT).show();
        }), new LinearLayout.LayoutParams(0, sp.px(44), 0.9f));
        rightCol.addView(audioQuick, lpAq);

        LinearLayout audioExtra = new LinearLayout(a);
        audioExtra.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpEx = new LinearLayout.LayoutParams(-1, -2);
        lpEx.topMargin = sp.px(8);
        audioExtra.addView(actionChip("RADIO FM", 0xFF1E293B,
                v -> a.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio FM")),
                new LinearLayout.LayoutParams(0, sp.px(40), 1f));
        audioExtra.addView(spacer(sp.px(6)));
        audioExtra.addView(actionChip("MI CELULAR", 0xFF1E293B,
                v -> PhoneHubDialog.show(a, 0)),
                new LinearLayout.LayoutParams(0, sp.px(40), 1f));
        rightCol.addView(audioExtra, lpEx);

        rightCol.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 1f));
        TextView hintCar = label("Desliza el velocímetro para cambiar estilo", 10.5f, false, 0xFF64748B);
        hintCar.setGravity(Gravity.CENTER);
        rightCol.addView(hintCar, new LinearLayout.LayoutParams(-1, -2));

        // Pesos de las 3 columnas
        if (portrait) {
            body.addView(leftCol, lpCol(-1, 0, 1.05f, 0, sp.gapPx));
            body.addView(centerCol, lpCol(-1, 0, 1.35f, 0, sp.gapPx));
            body.addView(rightCol, lpCol(-1, 0, 1.1f, 0, 0));
        } else {
            body.addView(leftCol, lpCol(0, -1, 1.0f, sp.gapPx, 0));
            body.addView(centerCol, lpCol(0, -1, 1.38f, sp.gapPx, 0));
            body.addView(rightCol, lpCol(0, -1, 1.02f, 0, 0));
        }

        // ========== DOCK INFERIOR UNIFICADO ==========
        LinearLayout dock = new LinearLayout(a);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(sp.px(10), sp.px(6), sp.px(10), sp.px(6));
        dock.setBackground(roundRect(0xC90A101E, 0x33FFFFFF, sp.px(22)));
        LinearLayout.LayoutParams lpDock = new LinearLayout.LayoutParams(-1, sp.dockHeightPx);
        lpDock.topMargin = sp.gapPx;

        dock.addView(dockIcon(R.drawable.nv_phone, "Tel", v -> a.openSlot(LauncherPrefs.SHORTCUT_PHONE, "Teléfono")));
        dock.addView(spacer(sp.px(8)));
        dock.addView(dockIcon(R.drawable.nv_equalizer, "EQ", v -> a.openSlot(LauncherPrefs.SHORTCUT_EQ, "Ecualizador")));
        dock.addView(spacer(sp.px(8)));
        dock.addView(dockIcon(R.drawable.nv_radio, "Radio", v -> a.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio FM")));
        dock.addView(spacer(sp.px(8)));
        dock.addView(dockIcon(R.drawable.nv_music_bt, "BT", v -> a.openSlot(LauncherPrefs.SHORTCUT_BT, "Bluetooth")));
        dock.addView(spacer(sp.px(8)));
        dock.addView(dockIcon(R.drawable.nv_grid, "Apps", v -> HomeDialogs.showAppDrawer(a)));
        dock.addView(spacer(sp.px(8)));
        dock.addView(dockIcon(R.drawable.nv_gear, "Ajustes", v -> HomeDialogs.showSettings(a)));

        dock.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        dockVol = new DockVolumePill(a);
        dockVol.applyStyle(ACCENT_CYAN, false);
        dockVol.syncVisibility(prefs);
        dock.addView(dockVol);

        mainShell.addView(dock, lpDock);

        refreshAmpUi(mcu.isExternalAmpOn());
        refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        refresh();
    }

    private void refreshAmpUi(boolean on) {
        boolean hwOk = mcu.isMcuAvailable();
        if (!hwOk) {
            ampBtn.setAlpha(0.70f);
            ampSub.setText("Requiere radio Jancar MCU");
        } else {
            ampBtn.setAlpha(1f);
            ampSub.setText(on ? "Salida remota activa" : "Salida remota en pausa");
        }
        ampLed.setTextColor(on ? GREEN_ON : 0xFFEF4444);
        ampLabel.setText(on ? "AMP ENCENDIDO" : "AMP APAGADO");
        ampBtn.setBackground(roundRect(on ? 0x3310B981 : 0x33EF4444, on ? GREEN_ON : 0xFFEF4444, sp.px(16)));
    }

    private void refreshVolumeUi(int vol, int max, boolean muted) {
        lastVol = Math.max(0, vol);
        lastMax = Math.max(1, max);
        lastMuted = muted;
        volBig.setText(muted ? "MUTE" : String.valueOf(lastVol));
        volBig.setTextColor(muted ? 0xFFEF4444 : Color.WHITE);
        volBar.setFraction(muted ? 0f : (lastVol / (float) lastMax));
        muteBtn.setText(muted ? "UNMUTE" : "MUTE");
        muteBtn.setBackground(roundRect(muted ? 0xFFEF4444 : 0xFF1E293B, muted ? 0xFFFF8888 : 0x44FFFFFF, sp.px(12)));
        gauge.setAudioLevel(muted ? 0f : (lastVol / (float) lastMax));
    }

    private void updateVoltageOnlyIfReal() {
        Float v = a.batteryVoltage();
        if (v != null) {
            voltCard.setVisibility(VISIBLE);
            voltValue.setText(String.format(Locale.US, "%.1f V", v));
            voltValue.setTextColor(v < 11.8f ? 0xFFEF4444 : (v < 12.6f ? 0xFFF59E0B : 0xFF34D399));
        } else {
            voltCard.setVisibility(GONE);
        }
    }

    @Override
    public View asView() {
        return this;
    }

    @Override
    public void refresh() {
        int topPad = Math.max(sp.padPx, TopStatusBar.reservedHeightPx(a)) + sp.safeTopPx;
        mainShell.setPadding(sp.padPx + sp.safeLeftPx, topPad, sp.padPx + sp.safeRightPx, sp.padPx + sp.safeBottomPx);
        odoLine.setText(String.format(Locale.US, "ODO %d km", Odometer.currentKm(a)));
        tripLine.setText(String.format(Locale.US, "TRIP %.1f km", prefs.trip()));
        dockVol.syncVisibility(prefs);
        updateVoltageOnlyIfReal();
        refreshAmpUi(mcu.isExternalAmpOn());
        refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
    }

    @Override
    public void invalidateCar() { }

    @Override
    public void setSpeed(int kmh) {
        gauge.setSpeed(kmh);
        updateVoltageOnlyIfReal();
    }

    @Override
    public void setClock(CharSequence time, CharSequence day) {
        clockText.setText(time);
    }

    @Override
    public void setNav(Drawable icon, CharSequence name) { }

    @Override
    public void setWeather(Weather w) {
        if (w != null) {
            weatherText.setText(w.temp + "°C");
        }
    }

    @Override
    public void setMusic(CharSequence title, CharSequence subtitle, Bitmap art, boolean playing) {
        musicPlaying = playing;
        String cleanTitle = title != null ? title.toString().trim() : "";
        if (cleanTitle.isEmpty() || cleanTitle.equalsIgnoreCase("Not Provided")) {
            cleanTitle = "Sin reproducción";
        }
        songText.setText(cleanTitle);
        artistText.setText(subtitle != null && subtitle.length() > 0 ? subtitle : "Conecta BT, USB o Radio");
        if (art != null) {
            cover.setPadding(0, 0, 0, 0);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(art);
        } else {
            cover.setPadding(sp.px(14), sp.px(14), sp.px(14), sp.px(14));
            cover.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            cover.setImageResource(R.drawable.ic_music);
        }
        playBtn.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        spectrum.setPlaying(playing && active);
    }

    @Override
    public void setProgress(float fraction, CharSequence elapsed, CharSequence remaining) {
        progressBar.setFraction(fraction);
        elapsedText.setText(elapsed);
        remainText.setText(remaining);
    }

    @Override
    public void onLocation(Location l) { }

    @Override
    public View mediaSwipeView() {
        return mediaCard;
    }

    @Override
    public void setActive(boolean on) {
        active = on;
        spectrum.setPlaying(on && musicPlaying);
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
    }

    @Override
    public void onVolumeEvent(int vol, int max, boolean muted, boolean fromExternal) {
        refreshVolumeUi(vol, max, muted);
    }

    // ---------- Helpers UI ----------

    private LinearLayout card(int fill, int stroke, int radiusPx) {
        LinearLayout l = new LinearLayout(a);
        l.setBackground(roundRect(fill, stroke, radiusPx));
        return l;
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

    private TextView sourcePill(String text, Runnable onClick) {
        TextView tv = label(text, 10.5f, true, Color.WHITE);
        tv.setPadding(sp.px(10), sp.px(4), sp.px(10), sp.px(4));
        tv.setBackground(roundRect(0x3322D3EE, 0x7722D3EE, sp.px(12)));
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    private TextView actionChip(String text, int bgColor, OnClickListener listener) {
        TextView tv = label(text, 13f, true, Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(roundRect(bgColor, 0x44FFFFFF, sp.px(12)));
        tv.setOnClickListener(listener);
        return tv;
    }

    private ImageButton mediaBtn(int iconRes, boolean primary, OnClickListener l) {
        ImageButton b = new ImageButton(a);
        b.setImageResource(iconRes);
        b.setColorFilter(Color.WHITE);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int sz = sp.px(primary ? 54 : 44);
        int pad = sp.px(primary ? 13 : 11);
        b.setPadding(pad, pad, pad, pad);
        b.setBackground(roundRect(primary ? ACCENT_SPL : 0x33FFFFFF, primary ? 0x99FFFFFF : 0x33FFFFFF, sz / 2));
        b.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
        b.setOnClickListener(l);
        return b;
    }

    private ImageButton dockIcon(int iconRes, String desc, OnClickListener l) {
        ImageButton b = new ImageButton(a);
        b.setImageResource(iconRes);
        b.setContentDescription(desc);
        b.setColorFilter(Color.WHITE);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int sz = sp.px(40);
        int pad = sp.px(9);
        b.setPadding(pad, pad, pad, pad);
        b.setBackground(roundRect(0x28FFFFFF, 0x33FFFFFF, sp.px(12)));
        b.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
        b.setOnClickListener(l);
        return b;
    }

    private View spacer(int pxSize) {
        View v = new View(a);
        v.setLayoutParams(new LinearLayout.LayoutParams(pxSize, 1));
        return v;
    }

    private LinearLayout.LayoutParams lpCol(int w, int h, float weight, int endMargin, int botMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h, weight);
        lp.setMarginEnd(endMargin);
        lp.bottomMargin = botMargin;
        return lp;
    }
}
