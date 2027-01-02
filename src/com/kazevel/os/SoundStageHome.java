package com.kazevel.os;

import android.content.Context;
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

import java.util.Locale;

/**
 * Sound Stage Pro — Render 1:1 fotorealista con chasis 3D WebP y controles vivos alineados
 * por coordenadas proporcionales exactas:
 *  - "Open Show"  (Cyan / Magenta): ss_open_bg.webp + domo cromado AMP + subwoofer 3D + perilla cromada.
 *  - "SPL Carbon" (Red / Lime)    : ss_carbon_bg.webp + rack con remaches + SALIDA REMOTA + 3 botones DSP.
 *
 * 100% conectado al hardware REAL: McuAudio (AMP ON/OFF, volumen, mute), LoudnessInit, EQ nativo
 * y voltaje real de bateria (solo visible si LightsMonitor/OBD2 reporta valor valido).
 */
final class SoundStageHome extends FrameLayout implements ThemeOverlay, McuAudio.VolumeListener, ObdScanner.Listener {

    private static final String MOOD_OPEN = "open_show";
    private static final String MOOD_CARBON = "spl_carbon";

    // ----- Layout proporcional por fracciones (l, t, r, b) sobre chasis 1024x600 -----
    private static final class SlotLayout extends ViewGroup {
        SlotLayout(Context c) { super(c); }

        void addSlot(View v, float l, float t, float r, float b) {
            SlotLp lp = new SlotLp(l, t, r, b);
            addView(v, lp);
        }

        void setSlot(View v, float l, float t, float r, float b) {
            ViewGroup.LayoutParams raw = v.getLayoutParams();
            if (raw instanceof SlotLp) {
                SlotLp lp = (SlotLp) raw;
                lp.l = l; lp.t = t; lp.r = r; lp.b = b;
                requestLayout();
            }
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec);
            int h = MeasureSpec.getSize(heightSpec);
            setMeasuredDimension(w, h);
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i);
                if (ch.getVisibility() == GONE) continue;
                SlotLp lp = (SlotLp) ch.getLayoutParams();
                int cw = Math.max(0, Math.round((lp.r - lp.l) * w));
                int chH = Math.max(0, Math.round((lp.b - lp.t) * h));
                ch.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(chH, MeasureSpec.EXACTLY));
            }
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int w = right - left, h = bottom - top;
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i);
                if (ch.getVisibility() == GONE) continue;
                SlotLp lp = (SlotLp) ch.getLayoutParams();
                ch.layout(Math.round(lp.l * w), Math.round(lp.t * h),
                        Math.round(lp.r * w), Math.round(lp.b * h));
            }
        }

        static final class SlotLp extends LayoutParams {
            float l, t, r, b;
            SlotLp(float l, float t, float r, float b) {
                super(MATCH_PARENT, MATCH_PARENT);
                this.l = l; this.t = t; this.r = r; this.b = b;
            }
        }
    }

    private final WebHomeActivity a;
    private final LauncherPrefs prefs;
    private final McuAudio mcu;
    private final ScreenProfile sp;
    private final boolean portrait;

    private final ImageView bgView;
    private SlotLayout stage;

    // Controles comunes
    private final TextView titleBadge, moodOpenBtn, moodCarbonBtn, voltPill;
    private final SpeedometerView gauge;
    private final TextView odoLine, tripLine;
    private final ImageView cover;
    private final TextView songText, artistText;
    private final TuningDrawables.MatrixSpectrumView spectrum;
    private final LuxuryHome.Bar progressBar;
    private final ImageButton prevBtn, playBtn, nextBtn;
    private final TextView srcBt, srcUsb, srcFm;
    private final View mediaSwipeZone;

    // Panel derecho: AMP Open Show (domo cromado) + AMP Carbon (switch + LED bar)
    private final FrameLayout ampDomeWrap;
    private final ImageView ampDomeImg;
    private final TextView ampDomeTxt;
    private final LinearLayout ampStatusPill;
    private final TextView ampStatusTitle;

    private final TextView ampCarbonSwitch;
    private final LinearLayout ampCarbonLedsWrap;
    private final TuningDrawables.MiniLedBarView ampLedBar;

    private final TuningDrawables.GainKnobView gainKnob;
    private final TextView minusBtn, plusBtn, muteBtn;
    private final TextView eqBtn, loudBtn, radioExtraBtn;
    private final LinearLayout dockRow;
    private final DockVolumePill dockVol;
    private final LinearLayout[] dockItems = new LinearLayout[6];
    private final ImageView[] dockIcons = new ImageView[6];
    private final TextView[] dockLabels = new TextView[6];
    private final LinearLayout topStrip;
    private final LinearLayout odoRow;
    private final LinearLayout metaCol;
    private final LinearLayout transportRow;
    private final LinearLayout sourceRow;
    private final LinearLayout dspRow;
    private final LinearLayout carbonCtrlRow;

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
        this.portrait = (sp.mode == ScreenProfile.Mode.PORTRAIT);
        this.carbon = MOOD_CARBON.equals(prefs.soundStageMood());
        setClickable(true);
        setBackgroundColor(0xFF060A14);

        // Fondo 3D full-bleed
        bgView = new ImageView(a);
        bgView.setScaleType(ImageView.ScaleType.FIT_XY);
        addView(bgView, new LayoutParams(-1, -1));

        // --- Barra superior del tema ---
        topStrip = new LinearLayout(a);
        topStrip.setOrientation(LinearLayout.HORIZONTAL);
        topStrip.setGravity(Gravity.CENTER_VERTICAL);
        titleBadge = slantedLabel("SOUND STAGE PRO", 11.5f, Color.WHITE);
        titleBadge.setPadding(sp.px(12), sp.px(3), sp.px(12), sp.px(3));
        topStrip.addView(titleBadge);
        topStrip.addView(spacer(sp.px(8)));
        moodOpenBtn = moodChip("OPEN SHOW", MOOD_OPEN);
        moodCarbonBtn = moodChip("SPL CARBON", MOOD_CARBON);
        topStrip.addView(moodOpenBtn);
        topStrip.addView(spacer(sp.px(6)));
        topStrip.addView(moodCarbonBtn);
        topStrip.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        voltPill = slantedLabel("", 11.5f, 0xFF39FF14);
        voltPill.setPadding(sp.px(10), sp.px(3), sp.px(10), sp.px(3));
        voltPill.setVisibility(GONE);
        voltPill.setOnClickListener(v -> ObdDialog.show(a));
        topStrip.addView(voltPill);

        // --- Velocimetro deslizable sobre el subwoofer / aro ---
        gauge = new SpeedometerView(a, ThemeConfig.STYLE_SOUND_STAGE);
        gauge.setCompact(true);

        // --- ODO / TRIP ---
        odoRow = new LinearLayout(a);
        odoRow.setOrientation(LinearLayout.HORIZONTAL);
        odoRow.setGravity(Gravity.CENTER_VERTICAL);
        odoRow.setPadding(sp.px(6), 0, sp.px(6), 0);
        odoLine = slantedLabel("ODO --", 9.5f, 0xFFFFD166);
        odoLine.setSingleLine(true);
        odoLine.setPadding(sp.px(2), 0, sp.px(4), 0);
        tripLine = slantedLabel("TRIP --", 9.5f, 0xFF00F0FF);
        tripLine.setSingleLine(true);
        tripLine.setPadding(sp.px(2), 0, sp.px(5), 0);
        tripLine.setGravity(Gravity.END);
        tripLine.setOnClickListener(v -> HomeDialogs.confirmTripReset(a));
        odoRow.addView(odoLine, new LinearLayout.LayoutParams(0, -2, 1f));
        odoRow.addView(tripLine, new LinearLayout.LayoutParams(-2, -2));

        // --- Cover + Meta ---
        cover = new ImageView(a);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        clipRound(cover, sp.px(12));

        metaCol = new LinearLayout(a);
        metaCol.setOrientation(LinearLayout.VERTICAL);
        metaCol.setGravity(Gravity.CENTER_VERTICAL);
        metaCol.setPadding(sp.px(6), 0, sp.px(4), 0);
        songText = slantedLabel("SIN REPRODUCCIÓN", portrait ? 16f : 18f, Color.WHITE);
        songText.setMaxLines(2);
        songText.setShadowLayer(4f, 0f, 1.5f, 0xCC000000);
        artistText = label("BT · USB · Radio FM", 11.5f, false, 0xFFCBD5E1);
        artistText.setSingleLine(true);
        metaCol.addView(songText);
        LinearLayout.LayoutParams lpArtSub = new LinearLayout.LayoutParams(-1, -2);
        lpArtSub.topMargin = sp.px(3);
        metaCol.addView(artistText, lpArtSub);
        mediaSwipeZone = metaCol;

        // --- Matriz LED VU ---
        spectrum = new TuningDrawables.MatrixSpectrumView(a);
        progressBar = new LuxuryHome.Bar(a, 0xFF00F0FF);
        progressBar.setTrackColor(0x33FFFFFF);

        // --- Botones transporte (<, PLAY, >) ---
        transportRow = new LinearLayout(a);
        transportRow.setOrientation(LinearLayout.HORIZONTAL);
        transportRow.setGravity(Gravity.CENTER);
        prevBtn = mediaBtn(R.drawable.ic_prev, false, v -> a.nowPlayingControl(0));
        playBtn = mediaBtn(R.drawable.ic_play, true, v -> a.nowPlayingControl(1));
        nextBtn = mediaBtn(R.drawable.ic_next, false, v -> a.nowPlayingControl(2));
        transportRow.addView(prevBtn, new LinearLayout.LayoutParams(0, -1, 1f));
        transportRow.addView(spacer(sp.px(10)));
        transportRow.addView(playBtn, new LinearLayout.LayoutParams(0, -1, 1.25f));
        transportRow.addView(spacer(sp.px(10)));
        transportRow.addView(nextBtn, new LinearLayout.LayoutParams(0, -1, 1f));

        // --- Botones fuente (BT, USB, FM) ---
        sourceRow = new LinearLayout(a);
        sourceRow.setOrientation(LinearLayout.HORIZONTAL);
        sourceRow.setGravity(Gravity.CENTER);
        srcBt = metalBtn("BT", 12f, () -> a.openSlot(LauncherPrefs.SHORTCUT_BT, "Bluetooth"));
        srcUsb = metalBtn("USB", 12f, () -> a.openSlot(LauncherPrefs.SHORTCUT_LOCAL, "Música local"));
        srcFm = metalBtn("FM", 12f, () -> a.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio FM"));
        sourceRow.addView(srcBt, new LinearLayout.LayoutParams(0, -1, 1f));
        sourceRow.addView(spacer(sp.px(8)));
        sourceRow.addView(srcUsb, new LinearLayout.LayoutParams(0, -1, 1f));
        sourceRow.addView(spacer(sp.px(8)));
        sourceRow.addView(srcFm, new LinearLayout.LayoutParams(0, -1, 1f));

        // --- AMP Open Show (domo cromado 3D + pill POTENCIA ACTIVA) ---
        OnClickListener ampClick = v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            boolean next = mcu.toggleExternalAmp();
            refreshAmpUi(next);
            Toast.makeText(a, next ? "Amplificador encendido" : "Amplificador apagado", Toast.LENGTH_SHORT).show();
        };

        ampDomeWrap = new FrameLayout(a);
        ampDomeWrap.setClickable(true);
        ampDomeImg = new ImageView(a);
        ampDomeImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ampDomeWrap.addView(ampDomeImg, new LayoutParams(-1, -1));
        ampDomeTxt = slantedLabel("AMP\nON", 11f, Color.WHITE);
        ampDomeTxt.setGravity(Gravity.CENTER);
        ampDomeTxt.setShadowLayer(4f, 0f, 1f, 0xEE000000);
        ampDomeTxt.setLineSpacing(0f, 0.92f);
        ampDomeWrap.addView(ampDomeTxt, new LayoutParams(-1, -1));
        ampDomeWrap.setOnClickListener(ampClick);

        ampStatusPill = new LinearLayout(a);
        ampStatusPill.setOrientation(LinearLayout.VERTICAL);
        ampStatusPill.setGravity(Gravity.CENTER);
        ampStatusPill.setPadding(sp.px(10), sp.px(3), sp.px(10), sp.px(3));
        ampStatusTitle = slantedLabel("POTENCIA\nACTIVA", 8.5f, 0xFF39FF14);
        ampStatusTitle.setGravity(Gravity.CENTER);
        ampStatusTitle.setLineSpacing(0f, 0.95f);
        ampStatusPill.addView(ampStatusTitle);
        ampStatusPill.setOnClickListener(ampClick);

        // --- AMP SPL Carbon (switch rectangular + mini LED bar SALIDA REMOTA) ---
        ampCarbonSwitch = slantedLabel("AMP ON", 11f, Color.WHITE);
        ampCarbonSwitch.setGravity(Gravity.CENTER);
        ampCarbonSwitch.setOnClickListener(ampClick);

        ampCarbonLedsWrap = new LinearLayout(a);
        ampCarbonLedsWrap.setOrientation(LinearLayout.VERTICAL);
        ampCarbonLedsWrap.setGravity(Gravity.CENTER);
        ampCarbonLedsWrap.setPadding(sp.px(4), sp.px(2), sp.px(4), sp.px(2));
        ampLedBar = new TuningDrawables.MiniLedBarView(a);
        ampCarbonLedsWrap.addView(ampLedBar, new LinearLayout.LayoutParams(-1, sp.px(16)));
        TextView salidaLbl = label("SALIDA REMOTA", 7.8f, true, 0xFFCBD5E1);
        salidaLbl.setGravity(Gravity.CENTER);
        salidaLbl.setSingleLine(true);
        ampCarbonLedsWrap.addView(salidaLbl);

        // --- Perilla cromada real + botones - / + / MUTE ---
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
        minusBtn = metalBtn("−", 17f, () -> {
            mcu.stepVolume(-2);
            refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        });
        plusBtn = metalBtn("+", 17f, () -> {
            mcu.stepVolume(2);
            refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        });
        muteBtn = metalBtn("MUTE", 10.5f, () -> {
            mcu.toggleMute();
            refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
        });

        carbonCtrlRow = new LinearLayout(a);
        carbonCtrlRow.setOrientation(LinearLayout.HORIZONTAL);
        carbonCtrlRow.setGravity(Gravity.CENTER);

        // --- Botones inferiores DSP (EQ, LOUD, RADIO FM en Carbon) ---
        dspRow = new LinearLayout(a);
        dspRow.setOrientation(LinearLayout.HORIZONTAL);
        dspRow.setGravity(Gravity.CENTER);
        eqBtn = metalBtn("EQ", 11.5f, () -> a.openSlot(LauncherPrefs.SHORTCUT_EQ, "Ecualizador"));
        loudBtn = metalBtn("LOUD", 11.5f, () -> {
            LoudnessInit.apply(a);
            Toast.makeText(a, "Loudness activado en DSP", Toast.LENGTH_SHORT).show();
        });
        radioExtraBtn = metalBtn("RADIO", 9.5f, () -> a.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio FM"));

        // --- Dock inferior ---
        dockRow = new LinearLayout(a);
        dockRow.setOrientation(LinearLayout.HORIZONTAL);
        dockRow.setGravity(Gravity.CENTER);
        int[] icons = {R.drawable.nv_phone, R.drawable.nv_equalizer, R.drawable.nv_radio,
                R.drawable.nv_music_bt, R.drawable.nv_grid, R.drawable.nv_gear};
        String[] labels = {"TELÉFONO", "EQ", "RADIO", "BT AUDIO", "APPS", "AJUSTES"};
        OnClickListener[] actions = {
                v -> a.openSlot(LauncherPrefs.SHORTCUT_PHONE, "Teléfono"),
                v -> a.openSlot(LauncherPrefs.SHORTCUT_EQ, "Ecualizador"),
                v -> a.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio FM"),
                v -> a.openSlot(LauncherPrefs.SHORTCUT_BT, "Bluetooth"),
                v -> HomeDialogs.showAppDrawer(a),
                v -> HomeDialogs.showSettings(a)
        };
        for (int i = 0; i < icons.length; i++) {
            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER);
            col.setClickable(true);
            col.setOnClickListener(actions[i]);
            ImageView iv = new ImageView(a);
            iv.setImageResource(icons[i]);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int isz = sp.px(22);
            col.addView(iv, new LinearLayout.LayoutParams(isz, isz));
            TextView lv = label(labels[i], 8.2f, true, 0xFFE2E8F0);
            lv.setSingleLine(true);
            LinearLayout.LayoutParams lpLbl = new LinearLayout.LayoutParams(-2, -2);
            lpLbl.topMargin = sp.px(1);
            col.addView(lv, lpLbl);
            dockItems[i] = col;
            dockIcons[i] = iv;
            dockLabels[i] = lv;
            dockRow.addView(col, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        dockVol = new DockVolumePill(a);

        if (portrait) {
            buildPortraitLayout();
        } else {
            buildLandscapeStage();
        }

        applyMood(carbon);
        refresh();
    }

    private void buildLandscapeStage() {
        stage = new SlotLayout(a);
        addView(stage, new LayoutParams(-1, -1));

        stage.addSlot(topStrip, 0.025f, 0.098f, 0.975f, 0.160f);
        stage.addSlot(gauge, 0.055f, 0.305f, 0.255f, 0.625f);
        stage.addSlot(odoRow, 0.042f, 0.706f, 0.230f, 0.785f);
        stage.addSlot(cover, 0.369f, 0.244f, 0.466f, 0.410f);
        stage.addSlot(metaCol, 0.482f, 0.244f, 0.688f, 0.410f);
        stage.addSlot(spectrum, 0.368f, 0.468f, 0.634f, 0.580f);
        stage.addSlot(progressBar, 0.362f, 0.594f, 0.638f, 0.606f);
        stage.addSlot(transportRow, 0.352f, 0.622f, 0.634f, 0.708f);
        stage.addSlot(sourceRow, 0.340f, 0.728f, 0.636f, 0.798f);

        stage.addSlot(ampDomeWrap, 0.782f, 0.273f, 0.862f, 0.404f);
        stage.addSlot(ampStatusPill, 0.866f, 0.296f, 0.968f, 0.382f);
        stage.addSlot(ampCarbonSwitch, 0.754f, 0.258f, 0.840f, 0.326f);
        stage.addSlot(ampCarbonLedsWrap, 0.846f, 0.254f, 0.946f, 0.330f);

        stage.addSlot(minusBtn, 0.716f, 0.506f, 0.768f, 0.586f);
        stage.addSlot(gainKnob, 0.768f, 0.432f, 0.908f, 0.656f);
        stage.addSlot(plusBtn, 0.908f, 0.506f, 0.960f, 0.586f);
        stage.addSlot(muteBtn, 0.790f, 0.660f, 0.888f, 0.708f);
        stage.addSlot(carbonCtrlRow, 0.754f, 0.586f, 0.944f, 0.646f);
        stage.addSlot(dspRow, 0.722f, 0.722f, 0.954f, 0.788f);
        stage.addSlot(dockRow, 0.268f, 0.905f, 0.742f, 0.992f);
        stage.addSlot(dockVol, 0.805f, 0.916f, 0.975f, 0.986f);
    }

    private void buildPortraitLayout() {
        LinearLayout shell = new LinearLayout(a);
        shell.setOrientation(LinearLayout.VERTICAL);
        int p = sp.px(10);
        shell.setPadding(p, TopStatusBar.reservedHeightPx(a) + sp.px(8), p, p);
        addView(shell, new LayoutParams(-1, -1));
        shell.addView(topStrip, new LinearLayout.LayoutParams(-1, sp.px(36)));

        LinearLayout pLeft = new LinearLayout(a);
        pLeft.setOrientation(LinearLayout.VERTICAL);
        pLeft.setPadding(p, p, p, p);
        pLeft.setBackground(new TuningDrawables.PanelDrawable(carbon, false, carbon, 0xEE182030, 0xEE0B0E16, 0xFF00F0FF, 0xFF0EA5E9, sp.px(14)));
        pLeft.addView(gauge, new LinearLayout.LayoutParams(-1, 0, 1f));
        pLeft.addView(odoRow, new LinearLayout.LayoutParams(-1, sp.px(24)));
        shell.addView(pLeft, lpMargin(0, 1.0f, sp.px(8)));

        LinearLayout pMid = new LinearLayout(a);
        pMid.setOrientation(LinearLayout.VERTICAL);
        pMid.setPadding(p, p, p, p);
        pMid.setBackground(new TuningDrawables.PanelDrawable(carbon, false, carbon, 0xEE182030, 0xEE0B0E16, 0xFF0EA5E9, 0xFF00F0FF, sp.px(14)));
        LinearLayout topM = new LinearLayout(a);
        topM.setOrientation(LinearLayout.HORIZONTAL);
        topM.addView(cover, new LinearLayout.LayoutParams(sp.px(74), sp.px(74)));
        topM.addView(metaCol, new LinearLayout.LayoutParams(0, sp.px(74), 1f));
        pMid.addView(topM);
        pMid.addView(spectrum, new LinearLayout.LayoutParams(-1, sp.px(52)));
        pMid.addView(progressBar, new LinearLayout.LayoutParams(-1, sp.px(4)));
        pMid.addView(transportRow, new LinearLayout.LayoutParams(-1, sp.px(46)));
        pMid.addView(sourceRow, new LinearLayout.LayoutParams(-1, sp.px(34)));
        shell.addView(pMid, lpMargin(0, 1.1f, sp.px(8)));

        LinearLayout pRight = new LinearLayout(a);
        pRight.setOrientation(LinearLayout.VERTICAL);
        pRight.setPadding(p, p, p, p);
        pRight.setBackground(new TuningDrawables.PanelDrawable(carbon, false, carbon, 0xEE182030, 0xEE0B0E16, 0xFFFF1E42, 0xFF39FF14, sp.px(14)));
        LinearLayout aRow = new LinearLayout(a);
        aRow.setGravity(Gravity.CENTER_VERTICAL);
        aRow.addView(ampDomeWrap, new LinearLayout.LayoutParams(sp.px(56), sp.px(56)));
        aRow.addView(ampStatusPill, new LinearLayout.LayoutParams(0, sp.px(48), 1f));
        pRight.addView(aRow);
        LinearLayout kRow = new LinearLayout(a);
        kRow.setGravity(Gravity.CENTER_VERTICAL);
        kRow.addView(minusBtn, new LinearLayout.LayoutParams(sp.px(44), sp.px(44)));
        kRow.addView(gainKnob, new LinearLayout.LayoutParams(0, sp.px(110), 1f));
        kRow.addView(plusBtn, new LinearLayout.LayoutParams(sp.px(44), sp.px(44)));
        pRight.addView(kRow);
        pRight.addView(dspRow, new LinearLayout.LayoutParams(-1, sp.px(38)));
        shell.addView(pRight, lpMargin(0, 0.9f, sp.px(8)));

        shell.addView(dockRow, new LinearLayout.LayoutParams(-1, sp.dockHeightPx));
    }

    private void applyMood(boolean isCarbon) {
        this.carbon = isCarbon;
        prefs.setSoundStageMood(isCarbon ? MOOD_CARBON : MOOD_OPEN);

        Bitmap bg = ThemeAssets.load(a, isCarbon ? "ss_carbon_bg.webp" : "ss_open_bg.webp");
        if (bg != null) bgView.setImageBitmap(bg);

        int glowA = isCarbon ? 0xFFFF1E42 : 0xFF00F0FF;
        int glowB = isCarbon ? 0xFF39FF14 : 0xFF0EA5E9;
        int amber = 0xFFFFB703;
        boolean slanted = !isCarbon;

        titleBadge.setBackground(new TuningDrawables.MetalButtonDrawable(true, 0xCC1E2634, 0xEE0B1018, glowA, glowB, glowA, sp.px(6), 0.7f));
        styleChip(moodOpenBtn, !isCarbon, 0xFF00F0FF);
        styleChip(moodCarbonBtn, isCarbon, 0xFFFF1E42);

        gainKnob.setCarbon(isCarbon);
        spectrum.setCarbon(isCarbon);
        progressBar.setColor(isCarbon ? 0xFFFF1E42 : 0xFF00F0FF);
        odoLine.setTextColor(isCarbon ? amber : 0xFFE2E8F0);
        tripLine.setTextColor(isCarbon ? 0xFFFFD166 : 0xFF00F0FF);

        gauge.bindTheme(ThemeConfig.STYLE_SOUND_STAGE,
                isCarbon ? SpeedometerView.Style.DIAL : SpeedometerView.Style.SPL_RING,
                isCarbon ? 0xFFFFB703 : 0xFF00F0FF,
                isCarbon ? 0xFFFF1E42 : 0xFF0EA5E9,
                false);

        if (!hasArt) {
            Bitmap defArt = ThemeAssets.load(a, isCarbon ? "ss_art_carbon.webp" : "ss_art_open.webp");
            if (defArt != null) {
                cover.setPadding(0, 0, 0, 0);
                cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                cover.setImageBitmap(defArt);
            }
        }

        // Botones metalicos transporte & fuente
        prevBtn.setBackground(new TuningDrawables.MetalButtonDrawable(slanted, 0xEE2B3340, 0xEE11161F, 0xAAFFFFFF, glowA, glowA, sp.px(8), 0.35f));
        playBtn.setBackground(new TuningDrawables.MetalButtonDrawable(slanted, isCarbon ? 0xFFFF2E55 : 0xFFFF1E8C, isCarbon ? 0xFFA60D2A : 0xFF7B0C5E, 0xFFFFFFFF, glowA, isCarbon ? 0xFFFF1E42 : 0xFF0EA5E9, sp.px(10), 0.9f));
        nextBtn.setBackground(new TuningDrawables.MetalButtonDrawable(slanted, 0xEE2B3340, 0xEE11161F, glowB, 0xAAFFFFFF, glowB, sp.px(8), 0.35f));

        srcBt.setBackground(new TuningDrawables.MetalButtonDrawable(slanted, 0xEE252C38, 0xEE11151D, glowA, 0x66FFFFFF, glowA, sp.px(8), 0.25f));
        srcUsb.setBackground(new TuningDrawables.MetalButtonDrawable(slanted, 0xEE252C38, 0xEE11151D, isCarbon ? 0xFFFF1E42 : glowB, isCarbon ? 0xFFFF7A90 : 0x66FFFFFF, isCarbon ? 0xFFFF1E42 : glowB, sp.px(8), 0.65f));
        srcFm.setBackground(new TuningDrawables.MetalButtonDrawable(slanted, 0xEE252C38, 0xEE11151D, isCarbon ? amber : glowA, 0x66FFFFFF, isCarbon ? amber : glowA, sp.px(8), 0.25f));

        // Botones volumen - / + / MUTE
        minusBtn.setBackground(new TuningDrawables.MetalButtonDrawable(false, 0xEE2A313D, 0xEE12161E, 0x66FFFFFF, 0x44FFFFFF, 0x00000000, sp.px(8), 0f));
        plusBtn.setBackground(new TuningDrawables.MetalButtonDrawable(false, 0xEE2A313D, 0xEE12161E, 0x66FFFFFF, 0x44FFFFFF, 0x00000000, sp.px(8), 0f));

        // Reacomoda slots exactos para Open Show vs SPL Carbon (landscape)
        if (!portrait && stage != null) {
            if (isCarbon) {
                stage.setSlot(gauge, 0.068f, 0.326f, 0.272f, 0.676f);
                stage.setSlot(odoRow, 0.056f, 0.706f, 0.258f, 0.768f);
                stage.setSlot(cover, 0.354f, 0.252f, 0.448f, 0.415f);
                stage.setSlot(metaCol, 0.462f, 0.254f, 0.668f, 0.414f);
                stage.setSlot(spectrum, 0.350f, 0.456f, 0.650f, 0.556f);
                stage.setSlot(progressBar, 0.350f, 0.568f, 0.650f, 0.580f);
                stage.setSlot(transportRow, 0.370f, 0.594f, 0.630f, 0.682f);
                stage.setSlot(sourceRow, 0.350f, 0.692f, 0.650f, 0.758f);

                ampDomeWrap.setVisibility(GONE);
                ampStatusPill.setVisibility(GONE);
                ampCarbonSwitch.setVisibility(VISIBLE);
                ampCarbonLedsWrap.setVisibility(VISIBLE);
                carbonCtrlRow.setVisibility(VISIBLE);
                minusBtn.setVisibility(VISIBLE);
                plusBtn.setVisibility(VISIBLE);
                muteBtn.setVisibility(VISIBLE);

                reparentCtrlRow(true);
                reparentDspRow(true);

                stage.setSlot(odoRow, 0.056f, 0.706f, 0.258f, 0.768f);
                stage.setSlot(gainKnob, 0.775f, 0.340f, 0.922f, 0.580f);
                stage.setSlot(carbonCtrlRow, 0.754f, 0.586f, 0.944f, 0.646f);
                stage.setSlot(dspRow, 0.754f, 0.664f, 0.944f, 0.742f);
                stage.setSlot(dockRow, 0.215f, 0.870f, 0.785f, 0.985f);

                eqBtn.setText("EQ");
                eqBtn.setBackground(new TuningDrawables.MetalButtonDrawable(false, 0xFFB45309, 0xFF78350F, amber, 0xFFFDE68A, amber, sp.px(8), 0.75f));
                loudBtn.setText("LOUD");
                loudBtn.setBackground(new TuningDrawables.MetalButtonDrawable(false, 0xFF22C55E, 0xFF15803D, 0xFF39FF14, 0xFFBBF7D0, 0xFF39FF14, sp.px(8), 0.75f));
                radioExtraBtn.setBackground(new TuningDrawables.MetalButtonDrawable(false, 0xEE2A313D, 0xEE11161E, 0x88FFFFFF, 0x44FFFFFF, 0x00000000, sp.px(8), 0f));
                odoLine.setVisibility(GONE);
                tripLine.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
                tripLine.setGravity(Gravity.CENTER);
            } else {
                stage.setSlot(gauge, 0.055f, 0.305f, 0.255f, 0.625f);
                stage.setSlot(odoRow, 0.036f, 0.706f, 0.218f, 0.788f);
                stage.setSlot(cover, 0.369f, 0.244f, 0.466f, 0.410f);
                stage.setSlot(metaCol, 0.482f, 0.244f, 0.688f, 0.410f);
                stage.setSlot(spectrum, 0.368f, 0.468f, 0.634f, 0.580f);
                stage.setSlot(progressBar, 0.362f, 0.594f, 0.638f, 0.606f);
                stage.setSlot(transportRow, 0.352f, 0.622f, 0.634f, 0.708f);
                stage.setSlot(sourceRow, 0.340f, 0.728f, 0.636f, 0.798f);

                ampDomeWrap.setVisibility(VISIBLE);
                ampStatusPill.setVisibility(VISIBLE);
                ampCarbonSwitch.setVisibility(GONE);
                ampCarbonLedsWrap.setVisibility(GONE);
                reparentCtrlRow(false);
                carbonCtrlRow.setVisibility(GONE);
                minusBtn.setVisibility(VISIBLE);
                plusBtn.setVisibility(VISIBLE);
                muteBtn.setVisibility(VISIBLE);
                reparentDspRow(false);

                stage.setSlot(gainKnob, 0.768f, 0.432f, 0.908f, 0.656f);
                stage.setSlot(dspRow, 0.722f, 0.722f, 0.954f, 0.788f);
                stage.setSlot(dockRow, 0.268f, 0.905f, 0.742f, 0.992f);

                eqBtn.setText("EQ");
                eqBtn.setBackground(new TuningDrawables.MetalButtonDrawable(true, 0xCC7E22CE, 0xEE3B0764, 0xFFFF00FF, 0xFF00F0FF, 0xFFD946EF, sp.px(8), 0.75f));
                loudBtn.setText("LOUD");
                loudBtn.setBackground(new TuningDrawables.MetalButtonDrawable(true, 0xCC0E7490, 0xEE083344, 0xFF00F0FF, 0xFFFFFFFF, 0xFF00F0FF, sp.px(8), 0.75f));
                odoLine.setVisibility(VISIBLE);
                tripLine.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
                tripLine.setGravity(Gravity.END);
            }
        } else {
            reparentDspRow(false);
            eqBtn.setBackground(new TuningDrawables.MetalButtonDrawable(!isCarbon, isCarbon ? 0xFFB45309 : 0xCC7E22CE, isCarbon ? 0xFF78350F : 0xEE3B0764, isCarbon ? amber : 0xFFFF00FF, 0xFFFFFFFF, isCarbon ? amber : 0xFFD946EF, sp.px(8), 0.7f));
            loudBtn.setBackground(new TuningDrawables.MetalButtonDrawable(!isCarbon, isCarbon ? 0xFF22C55E : 0xCC0E7490, isCarbon ? 0xFF15803D : 0xEE083344, isCarbon ? 0xFF39FF14 : 0xFF00F0FF, 0xFFFFFFFF, isCarbon ? 0xFF39FF14 : 0xFF00F0FF, sp.px(8), 0.7f));
        }

        for (int i = 0; i < dockIcons.length; i++) {
            int tint = (i == 3 && !isCarbon) ? 0xFF00F0FF : 0xFFF1F5F9;
            dockIcons[i].setColorFilter(tint);
            dockLabels[i].setTextColor(0xFFE2E8F0);
        }
        dockVol.applyStyle(glowA, false);

        refreshAmpUi(mcu.isExternalAmpOn());
        refreshVolumeUi(mcu.getVolume(), mcu.getMaxVolume(), mcu.isMuted());
    }

    private void reparentCtrlRow(boolean insideCarbonRow) {
        if (insideCarbonRow) {
            removeFromParent(minusBtn);
            removeFromParent(muteBtn);
            removeFromParent(plusBtn);
            carbonCtrlRow.removeAllViews();
            carbonCtrlRow.addView(minusBtn, new LinearLayout.LayoutParams(0, -1, 0.85f));
            carbonCtrlRow.addView(spacer(sp.px(5)));
            carbonCtrlRow.addView(muteBtn, new LinearLayout.LayoutParams(0, -1, 1.35f));
            carbonCtrlRow.addView(spacer(sp.px(5)));
            carbonCtrlRow.addView(plusBtn, new LinearLayout.LayoutParams(0, -1, 0.85f));
        } else if (stage != null && minusBtn.getParent() != stage) {
            removeFromParent(minusBtn);
            removeFromParent(muteBtn);
            removeFromParent(plusBtn);
            stage.addSlot(minusBtn, 0.716f, 0.506f, 0.768f, 0.586f);
            stage.addSlot(muteBtn, 0.790f, 0.660f, 0.888f, 0.708f);
            stage.addSlot(plusBtn, 0.908f, 0.506f, 0.960f, 0.586f);
        }
    }

    private void reparentDspRow(boolean threeButtons) {
        dspRow.removeAllViews();
        removeFromParent(eqBtn);
        removeFromParent(loudBtn);
        removeFromParent(radioExtraBtn);
        if (threeButtons) {
            dspRow.addView(eqBtn, new LinearLayout.LayoutParams(0, -1, 1f));
            dspRow.addView(spacer(sp.px(5)));
            dspRow.addView(loudBtn, new LinearLayout.LayoutParams(0, -1, 1f));
            dspRow.addView(spacer(sp.px(5)));
            dspRow.addView(radioExtraBtn, new LinearLayout.LayoutParams(0, -1, 1f));
        } else {
            dspRow.addView(eqBtn, new LinearLayout.LayoutParams(0, -1, 1f));
            dspRow.addView(spacer(sp.px(10)));
            dspRow.addView(loudBtn, new LinearLayout.LayoutParams(0, -1, 1f));
        }
    }

    private void removeFromParent(View v) {
        if (v.getParent() instanceof ViewGroup) {
            ((ViewGroup) v.getParent()).removeView(v);
        }
    }

    private void styleChip(TextView tv, boolean sel, int accent) {
        tv.setTextColor(sel ? Color.WHITE : 0xFFCBD5E1);
        tv.setBackground(new TuningDrawables.MetalButtonDrawable(true,
                sel ? accent : 0xAA161D2A,
                sel ? darken(accent, 0.55f) : 0xCC0C1118,
                sel ? Color.WHITE : 0x55FFFFFF,
                sel ? accent : 0x33FFFFFF,
                sel ? accent : 0x00000000,
                sp.px(8), sel ? 0.7f : 0f));
    }

    private int darken(int c, float f) {
        return Color.argb(Color.alpha(c),
                Math.round(Color.red(c) * f),
                Math.round(Color.green(c) * f),
                Math.round(Color.blue(c) * f));
    }

    private void refreshAmpUi(boolean on) {
        boolean hw = mcu.isMcuAvailable();
        Bitmap dome = ThemeAssets.load(a, on ? "ss_amp_dome_on.webp" : "ss_amp_dome_off.webp");
        if (dome != null) ampDomeImg.setImageBitmap(dome);
        ampDomeTxt.setText(on ? "AMP\nON" : "AMP\nOFF");

        int statusCol = on ? 0xFF39FF14 : 0xFFFF1E42;
        ampStatusTitle.setTextColor(statusCol);
        ampStatusTitle.setText(hw ? (on ? "POTENCIA\nACTIVA" : "POTENCIA\nAPAGADA") : "SIN MCU\nJANCAR");
        ampStatusPill.setBackground(new TuningDrawables.MetalButtonDrawable(true,
                on ? 0x3310B981 : 0x33FF1E42, 0xCC090E16, statusCol, 0x66FFFFFF, statusCol, sp.px(6), 0.55f));

        ampCarbonSwitch.setText(on ? "AMP ON" : "AMP OFF");
        ampCarbonSwitch.setBackground(new TuningDrawables.MetalButtonDrawable(false,
                on ? 0xFFD9264A : 0xEE2B323D, on ? 0xFF7F122A : 0xEE14181F,
                on ? 0xFFFF5C7C : 0x66FFFFFF, on ? 0xFFFF1E42 : 0x44FFFFFF,
                on ? 0xFFFF1E42 : 0x00000000, sp.px(7), on ? 0.85f : 0.1f));
        ampCarbonLedsWrap.setBackground(roundRect(0x99090D12, 0x44FFFFFF, sp.px(6)));
        ampLedBar.setActive(on);
    }

    private void refreshVolumeUi(int vol, int max, boolean muted) {
        gainKnob.setState(vol, max, muted);
        muteBtn.setText(muted ? "UNMUTE" : "MUTE");
        muteBtn.setBackground(new TuningDrawables.MetalButtonDrawable(false,
                muted ? 0xFFDC2626 : 0xEE2A313D, muted ? 0xFF7F1D1D : 0xEE12161E,
                muted ? Color.WHITE : 0x66FFFFFF, muted ? 0xFFFF1E42 : 0x44FFFFFF,
                muted ? 0xFFFF1E42 : 0x00000000, sp.px(8), muted ? 0.65f : 0f));
        float e = muted ? 0f : (vol / (float) Math.max(1, max));
        gauge.setAudioLevel(e);
    }

    private void updateVoltageOnlyIfReal() {
        if (ObdScanner.isConnected()) {
            ObdScanner.Snapshot s = ObdScanner.snapshot();
            StringBuilder sb = new StringBuilder();
            if (s.voltageV > 5f) sb.append(String.format(Locale.US, "⚡ %.1fV", s.voltageV));
            if (s.coolantC > -100) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(s.coolantC).append("°C");
            }
            if (s.rpm > 0) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(s.rpm).append(" RPM");
            }
            if (sb.length() > 0) {
                boolean warn = s.coolantC >= 102 || (s.voltageV > 5f && s.voltageV < 11.8f);
                int vc = warn ? 0xFFFF1E42 : 0xFF39FF14;
                voltPill.setVisibility(VISIBLE);
                voltPill.setText(sb.toString());
                voltPill.setTextColor(vc);
                voltPill.setBackground(roundRect(0xCC0D131E, vc, sp.px(8)));
                return;
            }
        }
        Float v = a.batteryVoltage();
        if (v != null) {
            voltPill.setVisibility(VISIBLE);
            voltPill.setText(String.format(Locale.US, "%.1f V", v));
            int vc = v < 11.8f ? 0xFFFF1E42 : (v < 12.6f ? 0xFFFFB703 : 0xFF39FF14);
            voltPill.setTextColor(vc);
            voltPill.setBackground(roundRect(0xCC0D131E, vc, sp.px(8)));
        } else {
            voltPill.setVisibility(GONE);
        }
    }

    @Override public View asView() { return this; }

    @Override
    public void refresh() {
        if (!portrait && stage != null) {
            float topBarF = Math.max(0.088f, (TopStatusBar.reservedHeightPx(a) + sp.px(4)) / (float) Math.max(1, sp.heightPx));
            stage.setSlot(topStrip, 0.025f, topBarF, 0.975f, Math.min(0.168f, topBarF + 0.064f));
        }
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

    @Override public void setClock(CharSequence time, CharSequence day) { }
    @Override public void setNav(Drawable icon, CharSequence name) { }
    @Override public void setWeather(Weather w) { }

    @Override
    public void setMusic(CharSequence title, CharSequence subtitle, Bitmap art, boolean playing) {
        musicPlaying = playing;
        String clean = title != null ? title.toString().trim() : "";
        if (clean.isEmpty() || clean.equalsIgnoreCase("Not Provided")) clean = "SIN REPRODUCCIÓN";
        songText.setText(clean.toUpperCase(Locale.ROOT));
        artistText.setText(subtitle != null && subtitle.length() > 0 ? subtitle : "BT · USB · Radio FM");
        if (art != null) {
            hasArt = true;
            cover.setPadding(0, 0, 0, 0);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(art);
        } else {
            hasArt = false;
            Bitmap defArt = ThemeAssets.load(a, carbon ? "ss_art_carbon.webp" : "ss_art_open.webp");
            if (defArt != null) {
                cover.setPadding(0, 0, 0, 0);
                cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                cover.setImageBitmap(defArt);
            } else {
                cover.setImageResource(R.drawable.ic_music);
            }
        }
        playBtn.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        spectrum.setPlaying(playing && active);
    }

    @Override
    public void setProgress(float fraction, CharSequence elapsed, CharSequence remaining) {
        progressBar.setFraction(fraction);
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
            ObdScanner.addListener(this);
        } else if (!on && listenerAttached) {
            listenerAttached = false;
            mcu.removeVolumeListener(this);
            ObdScanner.removeListener(this);
        }
    }

    @Override
    public void onObdUpdate(ObdScanner.Snapshot snap) {
        updateVoltageOnlyIfReal();
    }

    @Override public void release() { setActive(false); }

    @Override
    public void onVolumeEvent(int vol, int max, boolean muted, boolean fromExternal) {
        refreshVolumeUi(vol, max, muted);
    }

    // ---------- Helpers UI ----------
    private TextView moodChip(String text, String id) {
        TextView tv = slantedLabel(text, 10.5f, Color.WHITE);
        tv.setPadding(sp.px(11), sp.px(4), sp.px(11), sp.px(4));
        tv.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            applyMood(MOOD_CARBON.equals(id));
        });
        return tv;
    }

    private TextView metalBtn(String text, float spSz, Runnable r) {
        TextView tv = slantedLabel(text, spSz, Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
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
        int pad = sp.px(primary ? 8 : 9);
        b.setPadding(pad, pad, pad, pad);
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

    private LinearLayout.LayoutParams lpMargin(int h, float weight, int botM) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, h, weight);
        lp.bottomMargin = botM;
        return lp;
    }
}
