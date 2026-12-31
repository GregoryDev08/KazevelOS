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
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Tema "Highway Motion" (fusiona tus Fotos 1 y 4 + el antiguo tema Retro 80s Synthwave):
 * - Carretera en perspectiva animada con la velocidad GPS real (0 FPS parado).
 * - Selector instantaneo de 3 atmosferas: EV Dark | Synthwave 80s | Day Pearl.
 * - Velocimetro intercambiable por swipe (6 estilos).
 * - Tarjeta multimedia alta con caratula protagonista + dock limpio con volumen opcional.
 * - Voltaje real en cabecera solo si el hardware/OBD2 reporta valor valido.
 */
final class HighwayMotionHome extends FrameLayout implements ThemeOverlay, ObdScanner.Listener {

    private final WebHomeActivity a;
    private final LauncherPrefs prefs;
    private final ScreenProfile sp;

    private final HighwayRoadView road;
    private final LinearLayout shell;
    private final LinearLayout leftCard, clockCard, mediaCard, dockBar;
    private final SpeedometerView gauge;
    private final TextView clockText, dateText, weatherText, voltChip, tripText, navTitle;
    private final TextView songText, artistText, elapsedText, remainText;
    private final ImageView cover;
    private final LuxuryHome.Bar progress;
    private final ImageButton prevBtn, playBtn, nextBtn;
    private final DockVolumePill dockVol;
    private final TextView atmEv, atmSynth, atmDay;
    private final ImageButton[] dockBtns = new ImageButton[5];
    private boolean hasAlbumArt;

    private HighwayRoadView.Atmosphere atmosphere;

    HighwayMotionHome(WebHomeActivity activity) {
        this(activity, null);
    }

    HighwayMotionHome(WebHomeActivity activity, HighwayRoadView.Atmosphere forceAtmosphere) {
        super(activity);
        this.a = activity;
        this.prefs = new LauncherPrefs(activity);
        this.sp = ScreenProfile.of(activity);
        this.atmosphere = forceAtmosphere != null
                ? forceAtmosphere
                : HighwayRoadView.Atmosphere.fromId(prefs.roadAtmosphere());
        if (forceAtmosphere != null) prefs.setRoadAtmosphere(forceAtmosphere.id);
        setClickable(true);
        setBackgroundColor(0xFF060B15);

        // Fondo: carretera en perspectiva a pantalla completa
        road = new HighwayRoadView(a);
        road.setAtmosphere(atmosphere);
        road.setShowSpeedOverlay(false, prefs.speedUnitMph());
        addView(road, new LayoutParams(-1, -1));

        // Capa principal respetando barra superior e insets
        shell = new LinearLayout(a);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(
                sp.padPx + sp.safeLeftPx,
                Math.max(sp.padPx, TopStatusBar.reservedHeightPx(a)) + sp.safeTopPx,
                sp.padPx + sp.safeRightPx,
                sp.padPx + sp.safeBottomPx);
        addView(shell, new LayoutParams(-1, -1));

        // Fila superior: selector de atmosfera + voltaje real (si existe)
        LinearLayout topChips = new LinearLayout(a);
        topChips.setOrientation(LinearLayout.HORIZONTAL);
        topChips.setGravity(Gravity.CENTER_VERTICAL);
        atmEv = moodChip("EV Dark", HighwayRoadView.Atmosphere.EV_DARK);
        atmSynth = moodChip("Synthwave 80s", HighwayRoadView.Atmosphere.SYNTHWAVE_80S);
        atmDay = moodChip("Day Pearl", HighwayRoadView.Atmosphere.DAY_PEARL);
        topChips.addView(atmEv);
        topChips.addView(spacer(sp.px(6)));
        topChips.addView(atmSynth);
        topChips.addView(spacer(sp.px(6)));
        topChips.addView(atmDay);
        topChips.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        TextView garageChip = label("🚗 Garaje", 11f, true, Color.WHITE);
        garageChip.setPadding(sp.px(10), sp.px(4), sp.px(10), sp.px(4));
        garageChip.setBackground(roundRect(0x990F172A, 0x5538BDF8, sp.px(14)));
        garageChip.setOnClickListener(v -> GarageDialog.show(a));
        topChips.addView(garageChip);
        topChips.addView(spacer(sp.px(6)));
        voltChip = label("", 12f, true, 0xFF34D399);
        voltChip.setPadding(sp.px(10), sp.px(4), sp.px(10), sp.px(4));
        voltChip.setVisibility(GONE);
        voltChip.setOnClickListener(v -> ObdDialog.show(a));
        topChips.addView(voltChip);
        shell.addView(topChips, new LinearLayout.LayoutParams(-1, -2));

        // Zona media: columna izquierda (velocidad/reloj/navi) | carretera visible al centro | reproductor alto derecha
        boolean portrait = (sp.mode == ScreenProfile.Mode.PORTRAIT);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(portrait ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpBody = new LinearLayout.LayoutParams(-1, 0, 1f);
        lpBody.topMargin = sp.gapPx;
        lpBody.bottomMargin = sp.gapPx;
        shell.addView(body, lpBody);

        // Columna izquierda
        LinearLayout leftWrap = new LinearLayout(a);
        leftWrap.setOrientation(LinearLayout.VERTICAL);

        leftCard = new LinearLayout(a);
        leftCard.setOrientation(LinearLayout.VERTICAL);
        leftCard.setGravity(Gravity.CENTER_HORIZONTAL);
        leftCard.setPadding(sp.px(8), sp.px(6), sp.px(8), sp.px(6));
        gauge = new SpeedometerView(a, ThemeConfig.STYLE_HIGHWAY);
        gauge.setCompact(true);
        leftCard.addView(gauge, new LinearLayout.LayoutParams(-1, 0, 1f));
        tripText = label("TRIP 0.0 km", 11.5f, true, Color.WHITE);
        tripText.setOnClickListener(v -> HomeDialogs.confirmTripReset(a));
        leftCard.addView(tripText);
        leftWrap.addView(leftCard, new LinearLayout.LayoutParams(-1, 0, 1.3f));

        clockCard = new LinearLayout(a);
        clockCard.setOrientation(LinearLayout.VERTICAL);
        clockCard.setPadding(sp.px(12), sp.px(8), sp.px(12), sp.px(8));
        clockCard.setOnClickListener(v -> ClockToolsDialog.show(a));
        clockText = label("--:--", sp.titleSp + 8f, true, Color.WHITE);
        dateText = label("", 11f, false, 0xFF94A3B8);
        LinearLayout wxNavRow = new LinearLayout(a);
        wxNavRow.setOrientation(LinearLayout.HORIZONTAL);
        wxNavRow.setGravity(Gravity.CENTER_VERTICAL);
        weatherText = label("", 12f, true, 0xFF38BDF8);
        navTitle = label("Mapa ↗", 12f, true, 0xFF38BDF8);
        navTitle.setGravity(Gravity.END);
        navTitle.setOnClickListener(v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"));
        wxNavRow.addView(weatherText, new LinearLayout.LayoutParams(0, -2, 1f));
        wxNavRow.addView(navTitle, new LinearLayout.LayoutParams(-2, -2));
        clockCard.addView(clockText);
        clockCard.addView(dateText);
        LinearLayout.LayoutParams lpWn = new LinearLayout.LayoutParams(-1, -2);
        lpWn.topMargin = sp.px(4);
        clockCard.addView(wxNavRow, lpWn);

        LinearLayout.LayoutParams lpClk = new LinearLayout.LayoutParams(-1, 0, 0.9f);
        lpClk.topMargin = sp.gapPx;
        leftWrap.addView(clockCard, lpClk);

        // Hueco central para disfrutar la carretera animada + auto real elegido
        View roadWindow = new View(a);
        roadWindow.setOnClickListener(v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"));
        roadWindow.setOnLongClickListener(v -> {
            GarageDialog.show(a);
            return true;
        });

        // Columna derecha: tarjeta musical alta (estilo Foto 1)
        mediaCard = new LinearLayout(a);
        mediaCard.setOrientation(LinearLayout.VERTICAL);
        mediaCard.setGravity(Gravity.CENTER_HORIZONTAL);
        mediaCard.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));

        cover = new ImageView(a);
        cover.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        cover.setPadding(sp.px(26), sp.px(26), sp.px(26), sp.px(26));
        cover.setImageResource(R.drawable.ic_music);
        cover.setBackground(roundRect(0x2838BDF8, 0x4438BDF8, sp.px(16)));
        clipRound(cover, sp.px(16));
        mediaCard.addView(cover, new LinearLayout.LayoutParams(-1, 0, 1f));

        songText = label("Sin reproducción", sp.titleSp - 1f, true, Color.WHITE);
        songText.setSingleLine(true);
        songText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lpSong = new LinearLayout.LayoutParams(-1, -2);
        lpSong.topMargin = sp.px(8);
        mediaCard.addView(songText, lpSong);

        artistText = label("Kazevel Audio", sp.bodySp - 1f, false, 0xFF94A3B8);
        artistText.setSingleLine(true);
        artistText.setGravity(Gravity.CENTER);
        mediaCard.addView(artistText, new LinearLayout.LayoutParams(-1, -2));

        progress = new LuxuryHome.Bar(a, 0xFF38BDF8);
        progress.setTrackColor(0x33FFFFFF);
        LinearLayout.LayoutParams lpProg = new LinearLayout.LayoutParams(-1, sp.px(4));
        lpProg.topMargin = sp.px(7);
        mediaCard.addView(progress, lpProg);

        LinearLayout tRow = new LinearLayout(a);
        tRow.setOrientation(LinearLayout.HORIZONTAL);
        elapsedText = label("00:00", 10.5f, false, 0xFF94A3B8);
        remainText = label("--:--", 10.5f, false, 0xFF94A3B8);
        remainText.setGravity(Gravity.END);
        tRow.addView(elapsedText, new LinearLayout.LayoutParams(0, -2, 1f));
        tRow.addView(remainText, new LinearLayout.LayoutParams(-2, -2));
        mediaCard.addView(tRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout ctrl = new LinearLayout(a);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setGravity(Gravity.CENTER);
        ctrl.setPadding(0, sp.px(6), 0, 0);
        ctrl.addView(prevBtn = mediaBtn(R.drawable.ic_prev, false, v -> a.nowPlayingControl(0)));
        ctrl.addView(spacer(sp.px(12)));
        playBtn = mediaBtn(R.drawable.ic_play, true, v -> a.nowPlayingControl(1));
        ctrl.addView(playBtn);
        ctrl.addView(spacer(sp.px(12)));
        ctrl.addView(nextBtn = mediaBtn(R.drawable.ic_next, false, v -> a.nowPlayingControl(2)));
        mediaCard.addView(ctrl, new LinearLayout.LayoutParams(-1, -2));

        if (portrait) {
            body.addView(roadWindow, new LinearLayout.LayoutParams(-1, 0, 0.9f));
            LinearLayout rowBot = new LinearLayout(a);
            rowBot.setOrientation(LinearLayout.HORIZONTAL);
            rowBot.addView(leftWrap, new LinearLayout.LayoutParams(0, -1, 1f));
            rowBot.addView(spacer(sp.gapPx));
            rowBot.addView(mediaCard, new LinearLayout.LayoutParams(0, -1, 1.05f));
            body.addView(rowBot, new LinearLayout.LayoutParams(-1, 0, 1.35f));
        } else {
            body.addView(leftWrap, new LinearLayout.LayoutParams(0, -1, 0.95f));
            body.addView(roadWindow, new LinearLayout.LayoutParams(0, -1, 1.35f));
            body.addView(mediaCard, new LinearLayout.LayoutParams(0, -1, 0.95f));
        }

        // Dock inferior limpio + volumen opcional
        dockBar = new LinearLayout(a);
        dockBar.setOrientation(LinearLayout.HORIZONTAL);
        dockBar.setGravity(Gravity.CENTER_VERTICAL);
        dockBar.setPadding(sp.px(10), sp.px(5), sp.px(10), sp.px(5));

        int[] icons = {R.drawable.nv_phone, R.drawable.nv_equalizer, R.drawable.nv_radio, R.drawable.nv_grid, R.drawable.nv_gear};
        OnClickListener[] actions = {
                v -> a.openSlot(LauncherPrefs.SHORTCUT_PHONE, "Teléfono"),
                v -> a.openSlot(LauncherPrefs.SHORTCUT_EQ, "Ecualizador"),
                v -> a.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio FM"),
                v -> HomeDialogs.showAppDrawer(a),
                v -> HomeDialogs.showSettings(a)
        };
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
            if (i < icons.length - 1) dockBar.addView(spacer(sp.px(8)));
        }
        dockBar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        dockVol = new DockVolumePill(a);
        dockBar.addView(dockVol);
        shell.addView(dockBar, new LinearLayout.LayoutParams(-1, sp.dockHeightPx));

        applyAtmosphere(atmosphere);
        refresh();
    }

    private void applyAtmosphere(HighwayRoadView.Atmosphere atm) {
        this.atmosphere = atm;
        prefs.setRoadAtmosphere(atm.id);
        road.setAtmosphere(atm);

        boolean light = (atm == HighwayRoadView.Atmosphere.DAY_PEARL);
        boolean synth = (atm == HighwayRoadView.Atmosphere.SYNTHWAVE_80S);
        int accent = synth ? 0xFFEC4899 : (light ? 0xFF0284C7 : 0xFF38BDF8);
        int secAccent = synth ? 0xFF22D3EE : (light ? 0xFF0EA5E9 : 0xFF818CF8);
        int cardFill = light ? 0xE6FFFFFF : (synth ? 0xCC190B32 : 0xCC0A1324);
        int cardStroke = light ? 0xFFCBD5E1 : (synth ? 0x66EC4899 : 0x4438BDF8);
        int txtMain = light ? 0xFF0F172A : Color.WHITE;
        int txtSub = light ? 0xFF475569 : 0xCC94A3B8;

        leftCard.setBackground(roundRect(cardFill, cardStroke, sp.cardRadiusPx));
        clockCard.setBackground(roundRect(cardFill, cardStroke, sp.cardRadiusPx));
        mediaCard.setBackground(roundRect(cardFill, cardStroke, sp.cardRadiusPx));
        dockBar.setBackground(roundRect(cardFill, cardStroke, sp.px(22)));
        voltChip.setBackground(roundRect(cardFill, cardStroke, sp.px(14)));

        clockText.setTextColor(txtMain);
        tripText.setTextColor(accent);
        dateText.setTextColor(txtSub);
        weatherText.setTextColor(accent);
        navTitle.setTextColor(secAccent);
        songText.setTextColor(txtMain);
        artistText.setTextColor(txtSub);
        elapsedText.setTextColor(txtSub);
        remainText.setTextColor(txtSub);

        gauge.bindTheme(ThemeConfig.STYLE_HIGHWAY,
                synth ? SpeedometerView.Style.BAR : (light ? SpeedometerView.Style.GRADIENT : SpeedometerView.Style.DIGITAL),
                accent, secAccent, light);
        dockVol.applyStyle(accent, light);

        for (ImageButton b : dockBtns) {
            b.setColorFilter(txtMain);
            b.setBackground(roundRect(light ? 0x220F172A : 0x28FFFFFF, cardStroke, sp.px(12)));
        }
        int secBtnBg = light ? 0x1F0F172A : 0x33FFFFFF;
        int secBtnStroke = light ? 0x330F172A : 0x44FFFFFF;
        prevBtn.setColorFilter(txtMain);
        prevBtn.setBackground(roundRect(secBtnBg, secBtnStroke, sp.px(19)));
        nextBtn.setColorFilter(txtMain);
        nextBtn.setBackground(roundRect(secBtnBg, secBtnStroke, sp.px(19)));
        playBtn.setBackground(roundRect(accent, 0x66FFFFFF, sp.px(24)));
        if (!hasAlbumArt) {
            cover.setColorFilter(light ? 0xFF0284C7 : Color.WHITE);
            cover.setBackground(roundRect(light ? 0xFFE0F2FE : 0x2838BDF8,
                    light ? 0xFFBAE6FD : cardStroke, sp.px(16)));
        } else {
            cover.clearColorFilter();
        }

        styleMoodChip(atmEv, atm == HighwayRoadView.Atmosphere.EV_DARK, accent, light);
        styleMoodChip(atmSynth, atm == HighwayRoadView.Atmosphere.SYNTHWAVE_80S, accent, light);
        styleMoodChip(atmDay, atm == HighwayRoadView.Atmosphere.DAY_PEARL, accent, light);
    }

    private void styleMoodChip(TextView tv, boolean selected, int accent, boolean light) {
        int bg = selected ? accent : (light ? 0xCCFFFFFF : 0x990F172A);
        int stroke = selected ? Color.WHITE : (light ? 0xFFCBD5E1 : 0x44FFFFFF);
        int fg = selected ? Color.WHITE : (light ? 0xFF0F172A : 0xFFE2E8F0);
        tv.setTextColor(fg);
        tv.setBackground(roundRect(bg, stroke, sp.px(16)));
    }

    private TextView moodChip(String label, HighwayRoadView.Atmosphere atm) {
        TextView tv = label(label, 11.5f, true, Color.WHITE);
        tv.setPadding(sp.px(11), sp.px(5), sp.px(11), sp.px(5));
        tv.setOnClickListener(v -> applyAtmosphere(atm));
        return tv;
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
                voltChip.setVisibility(VISIBLE);
                voltChip.setText(sb.toString());
                voltChip.setTextColor(warn ? 0xFFEF4444 : 0xFF34D399);
                return;
            }
        }
        Float v = a.batteryVoltage();
        if (v != null) {
            voltChip.setVisibility(VISIBLE);
            voltChip.setText(String.format(Locale.US, "⚡ %.1f V", v));
            voltChip.setTextColor(v < 11.8f ? 0xFFEF4444 : (v < 12.6f ? 0xFFF59E0B : 0xFF34D399));
        } else {
            voltChip.setVisibility(GONE);
        }
    }

    @Override
    public View asView() {
        return this;
    }

    @Override
    public void refresh() {
        int topPad = Math.max(sp.padPx, TopStatusBar.reservedHeightPx(a)) + sp.safeTopPx;
        shell.setPadding(sp.padPx + sp.safeLeftPx, topPad, sp.padPx + sp.safeRightPx, sp.padPx + sp.safeBottomPx);
        tripText.setText(String.format(Locale.US, "TRIP %.1f km", prefs.trip()));
        dockVol.syncVisibility(prefs);
        road.setCarRearBitmap(a.highwayCarBitmap(), a.highwayCarHasLightPad());
        updateVoltageOnlyIfReal();
    }

    @Override
    public void invalidateCar() {
        road.setCarRearBitmap(a.highwayCarBitmap(), a.highwayCarHasLightPad());
    }

    @Override
    public void setSpeed(int kmh) {
        gauge.setSpeed(kmh);
        road.setSpeed(kmh);
        updateVoltageOnlyIfReal();
    }

    @Override
    public void setClock(CharSequence time, CharSequence day) {
        clockText.setText(time);
        dateText.setText(day);
    }

    @Override
    public void setNav(Drawable icon, CharSequence name) {
        if (name != null && name.length() > 0) navTitle.setText(name + " ↗");
    }

    @Override
    public void setWeather(Weather w) {
        if (w != null) weatherText.setText(w.temp + "°C");
    }

    @Override
    public void setMusic(CharSequence title, CharSequence subtitle, Bitmap art, boolean playing) {
        String cleanTitle = title != null ? title.toString().trim() : "";
        if (cleanTitle.isEmpty() || cleanTitle.equalsIgnoreCase("Not Provided")) {
            cleanTitle = "Sin reproducción";
        }
        songText.setText(cleanTitle);
        artistText.setText(subtitle != null && subtitle.length() > 0 ? subtitle : "Kazevel Audio");
        if (art != null) {
            hasAlbumArt = true;
            cover.clearColorFilter();
            cover.setPadding(0, 0, 0, 0);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(art);
        } else {
            hasAlbumArt = false;
            boolean light = (atmosphere == HighwayRoadView.Atmosphere.DAY_PEARL);
            cover.setPadding(sp.px(18), sp.px(18), sp.px(18), sp.px(18));
            cover.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            cover.setColorFilter(light ? 0xFF0284C7 : Color.WHITE);
            cover.setImageResource(R.drawable.ic_music);
        }
        playBtn.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    @Override
    public void setProgress(float fraction, CharSequence elapsed, CharSequence remaining) {
        progress.setFraction(fraction);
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
        road.setActive(on);
        if (on) ObdScanner.addListener(this);
        else ObdScanner.removeListener(this);
    }

    @Override
    public void onObdUpdate(ObdScanner.Snapshot snap) {
        updateVoltageOnlyIfReal();
    }

    @Override
    public void release() {
        road.setActive(false);
        ObdScanner.removeListener(this);
    }

    // ---------- Helpers UI ----------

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

    private ImageButton mediaBtn(int iconRes, boolean primary, OnClickListener l) {
        ImageButton b = new ImageButton(a);
        b.setImageResource(iconRes);
        b.setColorFilter(Color.WHITE);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int sz = sp.px(primary ? 48 : 38);
        int pad = sp.px(primary ? 11 : 9);
        b.setPadding(pad, pad, pad, pad);
        int bg = primary ? 0xFF0284C7 : 0x33FFFFFF;
        b.setBackground(roundRect(bg, 0x44FFFFFF, sz / 2));
        b.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
        b.setOnClickListener(l);
        return b;
    }

    private View spacer(int pxSize) {
        View v = new View(a);
        v.setLayoutParams(new LinearLayout.LayoutParams(pxSize, 1));
        return v;
    }
}
