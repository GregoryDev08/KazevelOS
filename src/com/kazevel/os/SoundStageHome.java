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
 * Sound Stage Pro — Edicion Tuning con AMBAS esteticas seleccionables en 1 toque:
 *  - "Open Show"  (Cyan / Magenta): paneles diagonales desfasados, subwoofer LED dual, boton redondo cromado AMP ON.
 *  - "SPL Carbon" (Red / Lime)    : fibra de carbono, paneles octogonales con remaches, matriz VU verde/ambar/rojo.
 *
 * 100% conectado al hardware REAL: McuAudio (AMP ON/OFF, volumen rotativo, mute), LoudnessInit, EQ nativo
 * y voltaje de bateria real (solo si LightsMonitor/OBD2 reporta valor valido).
 */
final class SoundStageHome extends FrameLayout implements ThemeOverlay, McuAudio.VolumeListener {

    private static final String MOOD_OPEN = "open_show";
    private static final String MOOD_CARBON = "spl_carbon";

    private final WebHomeActivity a;
    private final LauncherPrefs prefs;
    private final McuAudio mcu;
    private final ScreenProfile sp;

    private final TuningDrawables.BackdropView backdrop;
    private final LinearLayout mainShell;
    private final LinearLayout leftPanel, centerPanel, rightPanel, dockBar;
    private final TuningDrawables.SubwooferView subwoofer;
    private final SpeedometerView gauge;
    private final TextView moodOpenBtn, moodCarbonBtn, titleBadge;
    private final TextView clockText, weatherText, odoLine, tripLine, voltPill;

    private final View mediaSwipeZone;
    private final ImageView cover;
    private final TextView songText, artistText, elapsedText, remainText;
    private final TuningDrawables.MatrixSpectrumView spectrum;
    private final LuxuryHome.Bar progressBar;
    private final ImageButton prevBtn, playBtn, nextBtn;
    private final TextView srcBt, srcUsb, srcFm;

    private final FrameLayout ampRoundFrame;
    private final LinearLayout ampBtn;
    private final TextView ampLedText, ampTitle, ampSub;
    private final TuningDrawables.GainKnobView gainKnob;
    private final TextView muteBtn, eqBtn, loudBtn;
    private final DockVolumePill dockVol;
    private final ImageButton[] dockBtns = new ImageButton[6];

    private boolean carbon;
    private boolean active;
    private boolean musicPlaying;
    private boolean hasArt;
    private boolean listenerAttached;

    SoundStageHome(WebHomeActivity activity) {
        super(activity);
        this.a = activity;
        this.prefs = new LauncherPrefs(activity);
        this.mcu = McuAudio.get(activity);
        this.sp = ScreenProfile.of(activity);
        this.carbon = MOOD_CARBON.equals(prefs.soundStageMood());
        setClickable(true);
        setBackgroundColor(0xFF060A14);

        backdrop = new TuningDrawables.BackdropView(a);
        addView(backdrop, new LayoutParams(-1, -1));

        mainShell = new LinearLayout(a);
        mainShell.setOrientation(LinearLayout.VERTICAL);
        addView(mainShell, new LayoutParams(-1, -1));

        // --- Barra superior del tema: badge SOUND STAGE PRO + selector OPEN SHOW / SPL CARBON + voltaje real ---
        LinearLayout topStrip = new LinearLayout(a);
        topStrip.setOrientation(LinearLayout.HORIZONTAL);
        topStrip.setGravity(Gravity.CENTER_VERTICAL);
        titleBadge = slantedLabel("SOUND STAGE PRO", 12f, Color.WHITE);
        titleBadge.setPadding(sp.px(12), sp.px(4), sp.px(12), sp.px(4));
        topStrip.addView(titleBadge);
        topStrip.addView(spacer(sp.px(8)));
        moodOpenBtn = moodChip("OPEN SHOW", MOOD_OPEN);
        moodCarbonBtn = moodChip("SPL CARBON", MOOD_CARBON);
        topStrip.addView(moodOpenBtn);
        topStrip.addView(spacer(sp.px(6)));
        topStrip.addView(moodCarbonBtn);
        topStrip.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        voltPill = slantedLabel("", 12f, 0xFF34D399);
        voltPill.setPadding(sp.px(10), sp.px(4), sp.px(10), sp.px(4));
        voltPill.setVisibility(GONE);
        topStrip.addView(voltPill);
        mainShell.addView(topStrip, new LinearLayout.LayoutParams(-1, -2));

        // --- Cuerpo de 3 paneles biselados / en angulo ---
        boolean portrait = (sp.mode == ScreenProfile.Mode.PORTRAIT);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(portrait ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpBody = new LinearLayout.LayoutParams(-1, 0, 1f);
        lpBody.topMargin = sp.px(6);
        lpBody.bottomMargin = sp.px(8);
        mainShell.addView(body, lpBody);

        // ========== ZONA 1: Subwoofer + Velocimetro deslizable + ODO/TRIP ==========
        leftPanel = new LinearLayout(a);
        leftPanel.setOrientation(LinearLayout.VERTICAL);
        leftPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        leftPanel.setPadding(sp.px(16), sp.px(10), sp.px(16), sp.px(10));

        LinearLayout lHdr = new LinearLayout(a);
        lHdr.setOrientation(LinearLayout.HORIZONTAL);
        clockText = slantedLabel("--:--", sp.titleSp - 1f, Color.WHITE);
        clockText.setOnClickListener(v -> ClockToolsDialog.show(a));
        weatherText = slantedLabel("", 12f, 0xFF00F0FF);
        weatherText.setGravity(Gravity.END);
        lHdr.addView(clockText, new LinearLayout.LayoutParams(0, -2, 1f));
        lHdr.addView(weatherText);
        leftPanel.addView(lHdr, new LinearLayout.LayoutParams(-1, -2));

        // Stack subwoofer 3D detras del SpeedometerView deslizable!
        FrameLayout subStack = new FrameLayout(a);
        subwoofer = new TuningDrawables.SubwooferView(a);
        subStack.addView(subwoofer, new LayoutParams(-1, -1));
        gauge = new SpeedometerView(a, ThemeConfig.STYLE_SOUND_STAGE);
        gauge.setCompact(true);
        subStack.addView(gauge, new LayoutParams(-1, -1));
        leftPanel.addView(subStack, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout odoRow = new LinearLayout(a);
        odoRow.setOrientation(LinearLayout.HORIZONTAL);
        odoLine = slantedLabel("ODO --", 10.5f, 0xFFFFB703);
        tripLine = slantedLabel("TRIP --", 10.5f, 0xFF00F0FF);
        tripLine.setGravity(Gravity.END);
        tripLine.setOnClickListener(v -> HomeDialogs.confirmTripReset(a));
        odoRow.addView(odoLine, new LinearLayout.LayoutParams(0, -2, 1f));
        odoRow.addView(tripLine);
        leftPanel.addView(odoRow, new LinearLayout.LayoutParams(-1, -2));

        // ========== ZONA 2: Escenario Central (Caratula + Matriz VU + Controles) ==========
        centerPanel = new LinearLayout(a);
        centerPanel.setOrientation(LinearLayout.VERTICAL);
        centerPanel.setPadding(sp.px(18), sp.px(12), sp.px(18), sp.px(10));
        mediaSwipeZone = centerPanel;

        LinearLayout artRow = new LinearLayout(a);
        artRow.setOrientation(LinearLayout.HORIZONTAL);
        artRow.setGravity(Gravity.CENTER_VERTICAL);

        int artSz = sp.px(portrait ? 78 : (sp.mode == ScreenProfile.Mode.COMPACT_LAND ? 84 : 112));
        cover = new ImageView(a);
        cover.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        cover.setPadding(sp.px(14), sp.px(14), sp.px(14), sp.px(14));
        cover.setImageResource(R.drawable.ic_music);
        clipRound(cover, sp.px(14));
        artRow.addView(cover, new LinearLayout.LayoutParams(artSz, artSz));

        LinearLayout meta = new LinearLayout(a);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.setPadding(sp.px(12), 0, 0, 0);
        songText = slantedLabel("SIN REPRODUCCIÓN", sp.titleSp + 2f, Color.WHITE);
        songText.setMaxLines(2);
        artistText = label("Conecta BT, USB o Radio", 12f, false, 0xFFCBD5E1);
        artistText.setSingleLine(true);
        meta.addView(songText);
        LinearLayout.LayoutParams lpSub = new LinearLayout.LayoutParams(-1, -2);
        lpSub.topMargin = sp.px(3);
        meta.addView(artistText, lpSub);
        artRow.addView(meta, new LinearLayout.LayoutParams(0, -2, 1f));
        centerPanel.addView(artRow, new LinearLayout.LayoutParams(-1, 0, 1.05f));

        spectrum = new TuningDrawables.MatrixSpectrumView(a);
        LinearLayout.LayoutParams lpSp = new LinearLayout.LayoutParams(-1, sp.px(portrait ? 48 : 56));
        lpSp.topMargin = sp.px(6);
        lpSp.bottomMargin = sp.px(6);
        centerPanel.addView(spectrum, lpSp);

        progressBar = new LuxuryHome.Bar(a, 0xFF00F0FF);
        progressBar.setTrackColor(0x33FFFFFF);
        centerPanel.addView(progressBar, new LinearLayout.LayoutParams(-1, sp.px(5)));

        LinearLayout timeRow = new LinearLayout(a);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setPadding(0, sp.px(2), 0, sp.px(4));
        elapsedText = label("00:00", 10.5f, false, 0xFF94A3B8);
        remainText = label("--:--", 10.5f, false, 0xFF94A3B8);
        remainText.setGravity(Gravity.END);
        timeRow.addView(elapsedText, new LinearLayout.LayoutParams(0, -2, 1f));
        timeRow.addView(remainText);
        centerPanel.addView(timeRow);

        LinearLayout ctrlRow = new LinearLayout(a);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
        ctrlRow.setGravity(Gravity.CENTER);
        ctrlRow.addView(prevBtn = mediaBtn(R.drawable.ic_prev, false, v -> a.nowPlayingControl(0)));
        ctrlRow.addView(spacer(sp.px(14)));
        ctrlRow.addView(playBtn = mediaBtn(R.drawable.ic_play, true, v -> a.nowPlayingControl(1)));
        ctrlRow.addView(spacer(sp.px(14)));
        ctrlRow.addView(nextBtn = mediaBtn(R.drawable.ic_next, false, v -> a.nowPlayingControl(2)));
        centerPanel.addView(ctrlRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout srcRow = new LinearLayout(a);
        srcRow.setOrientation(LinearLayout.HORIZONTAL);
        srcRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lpSrc = new LinearLayout.LayoutParams(-1, -2);
        lpSrc.topMargin = sp.px(6);
        srcBt = chipBtn("BT", () -> a.openSlot(LauncherPrefs.SHORTCUT_BT, "Bluetooth"));
        srcUsb = chipBtn("USB", () -> a.openSlot(LauncherPrefs.SHORTCUT_LOCAL, "Música local"));
        srcFm = chipBtn("FM", () -> a.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio FM"));
        srcRow.addView(srcBt, lpEqBtn());
        srcRow.addView(spacer(sp.px(8)));
        srcRow.addView(srcUsb, lpEqBtn());
        srcRow.addView(spacer(sp.px(8)));
        srcRow.addView(srcFm, lpEqBtn());
        centerPanel.addView(srcRow, lpSrc);

        // ========== ZONA 3: Consola Rack (AMP ON cromado, Perilla VOL, EQ, LOUD) ==========
        rightPanel = new LinearLayout(a);
        rightPanel.setOrientation(LinearLayout.VERTICAL);
        rightPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        rightPanel.setPadding(sp.px(16), sp.px(10), sp.px(16), sp.px(10));

        ampBtn = new LinearLayout(a);
        ampBtn.setOrientation(LinearLayout.HORIZONTAL);
        ampBtn.setGravity(Gravity.CENTER_VERTICAL);
        ampBtn.setPadding(sp.px(8), sp.px(6), sp.px(10), sp.px(6));
        ampBtn.setClickable(true);

        ampRoundFrame = new FrameLayout(a);
        ampLedText = slantedLabel("AMP", 12f, Color.WHITE);
        ampLedText.setGravity(Gravity.CENTER);
        ampRoundFrame.addView(ampLedText, new LayoutParams(-1, -1));
        ampBtn.addView(ampRoundFrame, new LinearLayout.LayoutParams(sp.px(48), sp.px(48)));

        LinearLayout ampTxtCol = new LinearLayout(a);
        ampTxtCol.setOrientation(LinearLayout.VERTICAL);
        ampTxtCol.setPadding(sp.px(10), 0, 0, 0);
        ampTitle = slantedLabel("AMP ON", 13.5f, Color.WHITE);
        ampSub = label("POTENCIA ACTIVA", 9.5f, true, 0xFF34D399);
        ampTxtCol.addView(ampTitle);
        ampTxtCol.addView(ampSub);
        ampBtn.addView(ampTxtCol, new LinearLayout.LayoutParams(0, -2, 1f));
        ampBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            boolean next = mcu.toggleExternalAmp();
            refreshAmpUi(next);
            Toast.makeText(a, next ? "Amplificador encendido" : "Amplificador apagado", Toast.LENGTH_SHORT).show();
        });
        rightPanel.addView(ampBtn, new LinearLayout.LayoutParams(-1, -2));

        // Perilla cromada interactiva de volumen MCU
        LinearLayout knobRow = new LinearLayout(a);
        knobRow.setOrientation(LinearLayout.HORIZONTAL);
        knobRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView minusBtn = chipBtn("−", () -> {
            mcu.stepVolume(-2);
            refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        });
        gainKnob = new TuningDrawables.GainKnobView(a);
        gainKnob.setListener(new TuningDrawables.GainKnobView.OnChange() {
            @Override public void onVolume(int vol) {
                mcu.setVolume(vol);
                refreshVolumeUi(vol, mcu.getMaxVolume(), false);
            }
            @Override public void onToggleMute() {
                mcu.toggleMute();
                refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
            }
        });
        TextView plusBtn = chipBtn("+", () -> {
            mcu.stepVolume(2);
            refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        });
        knobRow.addView(minusBtn, new LinearLayout.LayoutParams(sp.px(42), sp.px(42)));
        knobRow.addView(gainKnob, new LinearLayout.LayoutParams(0, -1, 1f));
        knobRow.addView(plusBtn, new LinearLayout.LayoutParams(sp.px(42), sp.px(42)));
        LinearLayout.LayoutParams lpKnob = new LinearLayout.LayoutParams(-1, 0, 1f);
        lpKnob.topMargin = sp.px(4);
        lpKnob.bottomMargin = sp.px(4);
        rightPanel.addView(knobRow, lpKnob);

        muteBtn = chipBtn("MUTE", () -> {
            mcu.toggleMute();
            refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        });
        LinearLayout.LayoutParams lpMute = new LinearLayout.LayoutParams(sp.px(110), sp.px(30));
        lpMute.bottomMargin = sp.px(6);
        rightPanel.addView(muteBtn, lpMute);

        LinearLayout botActions = new LinearLayout(a);
        botActions.setOrientation(LinearLayout.HORIZONTAL);
        eqBtn = chipBtn("EQ", () -> a.openSlot(LauncherPrefs.SHORTCUT_EQ, "Ecualizador"));
        loudBtn = chipBtn("LOUD", () -> {
            LoudnessInit.apply(a);
            Toast.makeText(a, "Loudness activado en DSP", Toast.LENGTH_SHORT).show();
        });
        botActions.addView(eqBtn, new LinearLayout.LayoutParams(0, sp.px(38), 1f));
        botActions.addView(spacer(sp.px(8)));
        botActions.addView(loudBtn, new LinearLayout.LayoutParams(0, sp.px(38), 1f));
        rightPanel.addView(botActions, new LinearLayout.LayoutParams(-1, -2));

        // Layout de las 3 zonas (desfasado visualmente con margenes sutiles)
        if (portrait) {
            body.addView(leftPanel, lpCol(-1, 0, 1.0f, 0, sp.px(8)));
            body.addView(centerPanel, lpCol(-1, 0, 1.35f, 0, sp.px(8)));
            body.addView(rightPanel, lpCol(-1, 0, 1.05f, 0, 0));
        } else {
            LinearLayout.LayoutParams lpL = lpCol(0, -1, 1.0f, sp.px(6), 0);
            lpL.topMargin = sp.px(10);
            lpL.bottomMargin = sp.px(4);
            LinearLayout.LayoutParams lpC = lpCol(0, -1, 1.35f, sp.px(6), 0);
            LinearLayout.LayoutParams lpR = lpCol(0, -1, 1.02f, 0, 0);
            lpR.topMargin = sp.px(10);
            lpR.bottomMargin = sp.px(4);
            body.addView(leftPanel, lpL);
            body.addView(centerPanel, lpC);
            body.addView(rightPanel, lpR);
        }

        // ========== DOCK INFERIOR ANGULADO ==========
        dockBar = new LinearLayout(a);
        dockBar.setOrientation(LinearLayout.HORIZONTAL);
        dockBar.setGravity(Gravity.CENTER_VERTICAL);
        dockBar.setPadding(sp.px(20), sp.px(4), sp.px(20), sp.px(4));

        int[] icons = {R.drawable.nv_phone, R.drawable.nv_equalizer, R.drawable.nv_radio,
                R.drawable.nv_music_bt, R.drawable.nv_grid, R.drawable.nv_gear};
        OnClickListener[] actions = {
                v -> a.openSlot(LauncherPrefs.SHORTCUT_PHONE, "Teléfono"),
                v -> a.openSlot(LauncherPrefs.SHORTCUT_EQ, "Ecualizador"),
                v -> a.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio FM"),
                v -> a.openSlot(LauncherPrefs.SHORTCUT_BT, "Bluetooth"),
                v -> HomeDialogs.showAppDrawer(a),
                v -> HomeDialogs.showSettings(a)
        };
        dockBar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        for (int i = 0; i < icons.length; i++) {
            ImageButton b = new ImageButton(a);
            b.setImageResource(icons[i]);
            b.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int sz = sp.px(40), pad = sp.px(9);
            b.setPadding(pad, pad, pad, pad);
            b.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
            b.setOnClickListener(actions[i]);
            dockBtns[i] = b;
            dockBar.addView(b);
            if (i < icons.length - 1) dockBar.addView(spacer(sp.px(12)));
        }
        dockBar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        dockVol = new DockVolumePill(a);
        dockBar.addView(dockVol);

        mainShell.addView(dockBar, new LinearLayout.LayoutParams(-1, sp.dockHeightPx));

        applyMood(carbon);
        refresh();
    }

    private void applyMood(boolean isCarbon) {
        this.carbon = isCarbon;
        prefs.setSoundStageMood(isCarbon ? MOOD_CARBON : MOOD_OPEN);

        int glowA = isCarbon ? 0xFFFF1E42 : 0xFF00F0FF;
        int glowB = isCarbon ? 0xFF39FF14 : 0xFFFF007A;
        int fillTop = isCarbon ? 0xEE1F2329 : 0xEA172033;
        int fillBot = isCarbon ? 0xF20D0F13 : 0xEE0B101C;
        float cut = sp.px(16);

        backdrop.setCarbon(isCarbon);
        subwoofer.setCarbon(isCarbon);
        gainKnob.setCarbon(isCarbon);
        spectrum.setCarbon(isCarbon);

        leftPanel.setBackground(new TuningDrawables.PanelDrawable(isCarbon, !isCarbon, isCarbon, fillTop, fillBot, glowA, isCarbon ? 0xFFFFB703 : glowB, cut));
        centerPanel.setBackground(new TuningDrawables.PanelDrawable(isCarbon, !isCarbon, isCarbon, fillTop, fillBot, glowA, glowB, cut + 2f));
        rightPanel.setBackground(new TuningDrawables.PanelDrawable(isCarbon, !isCarbon, isCarbon, fillTop, fillBot, isCarbon ? 0xFFFF1E42 : glowB, isCarbon ? 0xFF39FF14 : glowA, cut));
        dockBar.setBackground(new TuningDrawables.PanelDrawable(isCarbon, false, false, 0xE6141822, 0xEE090C12, glowA, glowB, sp.px(18)));

        titleBadge.setBackground(roundRect(isCarbon ? 0x44FF1E42 : 0x3300F0FF, glowA, sp.px(8)));
        styleChip(moodOpenBtn, !isCarbon, 0xFF00F0FF);
        styleChip(moodCarbonBtn, isCarbon, 0xFFFF1E42);

        weatherText.setTextColor(glowA);
        tripLine.setTextColor(glowA);
        progressBar.setColor(glowA);
        voltPill.setBackground(roundRect(0xAA0F172A, isCarbon ? 0xFFFFB703 : glowA, sp.px(10)));

        gauge.bindTheme(ThemeConfig.STYLE_SOUND_STAGE,
                isCarbon ? SpeedometerView.Style.NEEDLE : SpeedometerView.Style.SPL_RING,
                glowA, isCarbon ? 0xFFFFB703 : glowB, false);

        cover.setBackground(roundRect(0xFF141825, glowB, sp.px(14)));
        playBtn.setBackground(roundRect(isCarbon ? 0xFFFF1E42 : 0xFFEC4899, 0xAAFFFFFF, sp.px(24)));
        prevBtn.setBackground(roundRect(0xFF1E2532, glowA, sp.px(12)));
        nextBtn.setBackground(roundRect(0xFF1E2532, glowB, sp.px(12)));
        srcBt.setBackground(roundRect(0x331E293B, glowA, sp.px(10)));
        srcUsb.setBackground(roundRect(0x331E293B, glowB, sp.px(10)));
        srcFm.setBackground(roundRect(0x331E293B, isCarbon ? 0xFFFFB703 : glowA, sp.px(10)));
        eqBtn.setBackground(roundRect(isCarbon ? 0x55FFB703 : 0x559333EA, isCarbon ? 0xFFFFB703 : 0xFFD946EF, sp.px(10)));
        loudBtn.setBackground(roundRect(isCarbon ? 0x4439FF14 : 0x4400F0FF, isCarbon ? 0xFF39FF14 : 0xFF00F0FF, sp.px(10)));

        for (ImageButton b : dockBtns) {
            b.setColorFilter(Color.WHITE);
            b.setBackground(roundRect(0x22FFFFFF, 0x44FFFFFF, sp.px(11)));
        }
        dockVol.applyStyle(glowA, false);

        refreshAmpUi(mcu.isExternalAmpOn());
        refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
    }

    private void styleChip(TextView tv, boolean sel, int accent) {
        tv.setTextColor(sel ? Color.WHITE : 0xFFCBD5E1);
        tv.setBackground(roundRect(sel ? accent : 0x88101622, sel ? Color.WHITE : 0x44FFFFFF, sp.px(12)));
    }

    private void refreshAmpUi(boolean on) {
        int col = on ? (carbon ? 0xFF39FF14 : 0xFF10B981) : 0xFFFF1E42;
        ampRoundFrame.setBackground(roundRect(on ? 0x6610B981 : 0x55FF1E42, col, sp.px(carbon ? 10 : 24)));
        ampLedText.setText(on ? "ON" : "OFF");
        ampTitle.setText(on ? "AMP ON" : "AMP OFF");
        ampSub.setTextColor(col);
        ampSub.setText(mcu.isMcuAvailable()
                ? (on ? (carbon ? "SALIDA REMOTA" : "POTENCIA ACTIVA") : "SALIDA EN PAUSA")
                : "REQUIERE MCU JANCAR");
        ampBtn.setBackground(roundRect(on ? 0x2810B981 : 0x28FF1E42, col, sp.px(14)));
    }

    private void refreshVolumeUi(int vol, int max, boolean muted) {
        gainKnob.setState(vol, max, muted);
        muteBtn.setText(muted ? "UNMUTE" : "MUTE");
        muteBtn.setBackground(roundRect(muted ? 0xFFFF1E42 : 0xFF1E2532, muted ? Color.WHITE : 0x66FFFFFF, sp.px(10)));
        float e = muted ? 0f : (vol / (float) Math.max(1, max));
        gauge.setAudioLevel(e);
        subwoofer.setEnergy(e);
    }

    private void updateVoltageOnlyIfReal() {
        Float v = a.batteryVoltage();
        if (v != null) {
            voltPill.setVisibility(VISIBLE);
            voltPill.setText(String.format(Locale.US, "%.1f V", v));
            voltPill.setTextColor(v < 11.8f ? 0xFFFF1E42 : (v < 12.6f ? 0xFFFFB703 : 0xFF39FF14));
        } else {
            voltPill.setVisibility(GONE);
        }
    }

    @Override
    public View asView() { return this; }

    @Override
    public void refresh() {
        int topPad = Math.max(sp.px(8), TopStatusBar.reservedHeightPx(a)) + sp.safeTopPx;
        mainShell.setPadding(sp.px(10) + sp.safeLeftPx, topPad, sp.px(10) + sp.safeRightPx, sp.px(8) + sp.safeBottomPx);
        odoLine.setText(String.format(Locale.US, "ODO %d km", Odometer.currentKm(a)));
        tripLine.setText(String.format(Locale.US, "TRIP %.1f km", prefs.trip()));
        dockVol.syncVisibility(prefs);
        updateVoltageOnlyIfReal();
        refreshAmpUi(mcu.isExternalAmpOn());
        refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
    }

    @Override public void invalidateCar() { }

    @Override
    public void setSpeed(int kmh) {
        gauge.setSpeed(kmh);
        updateVoltageOnlyIfReal();
    }

    @Override
    public void setClock(CharSequence time, CharSequence day) {
        clockText.setText(time);
    }

    @Override public void setNav(Drawable icon, CharSequence name) { }

    @Override
    public void setWeather(Weather w) {
        if (w != null) weatherText.setText(w.temp + "°C");
    }

    @Override
    public void setMusic(CharSequence title, CharSequence subtitle, Bitmap art, boolean playing) {
        musicPlaying = playing;
        String clean = title != null ? title.toString().trim() : "";
        if (clean.isEmpty() || clean.equalsIgnoreCase("Not Provided")) clean = "SIN REPRODUCCIÓN";
        songText.setText(clean.toUpperCase(Locale.ROOT));
        artistText.setText(subtitle != null && subtitle.length() > 0 ? subtitle : "Conecta BT, USB o Radio");
        if (art != null) {
            hasArt = true;
            cover.setPadding(0, 0, 0, 0);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(art);
        } else {
            hasArt = false;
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

    @Override public void onLocation(Location l) { }
    @Override public View mediaSwipeView() { return mediaSwipeZone; }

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

    @Override public void release() { setActive(false); }

    @Override
    public void onVolumeEvent(int vol, int max, boolean muted, boolean fromExternal) {
        refreshVolumeUi(vol, max, muted);
    }

    // ---------- Helpers UI ----------
    private TextView moodChip(String text, String id) {
        TextView tv = slantedLabel(text, 10.5f, Color.WHITE);
        tv.setPadding(sp.px(10), sp.px(4), sp.px(10), sp.px(4));
        tv.setOnClickListener(v -> applyMood(MOOD_CARBON.equals(id)));
        return tv;
    }

    private TextView chipBtn(String text, Runnable r) {
        TextView tv = slantedLabel(text, 12f, Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(roundRect(0xFF1E2532, 0x55FFFFFF, sp.px(10)));
        tv.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            r.run();
        });
        return tv;
    }

    private TextView slantedLabel(String s, float spSz, int color) {
        TextView tv = new TextView(a);
        tv.setText(s);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSz);
        tv.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        return tv;
    }

    private TextView label(String s, float spSz, boolean bold, int color) {
        TextView tv = new TextView(a);
        tv.setText(s);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSz);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private ImageButton mediaBtn(int iconRes, boolean primary, OnClickListener l) {
        ImageButton b = new ImageButton(a);
        b.setImageResource(iconRes);
        b.setColorFilter(Color.WHITE);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int sz = sp.px(primary ? 52 : 42), pad = sp.px(primary ? 12 : 10);
        b.setPadding(pad, pad, pad, pad);
        b.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
        b.setOnClickListener(l);
        return b;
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

    private View spacer(int px) {
        View v = new View(a);
        v.setLayoutParams(new LinearLayout.LayoutParams(px, 1));
        return v;
    }

    private LinearLayout.LayoutParams lpEqBtn() {
        return new LinearLayout.LayoutParams(0, sp.px(32), 1f);
    }

    private LinearLayout.LayoutParams lpCol(int w, int h, float weight, int endM, int botM) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h, weight);
        lp.setMarginEnd(endM);
        lp.bottomMargin = botM;
        return lp;
    }
}
