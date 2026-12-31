package com.kazevel.os;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.graphics.drawable.StateListDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.provider.Settings;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Pantalla de inicio 100% nativa (layout res/layout/activity_web_home.xml, antes era un WebView).
 *
 * - Fondos dia/noche y auto (corsa_off / corsa_on) desde assets/, estirados a toda la pantalla.
 * - Luces reales: {@link LightsMonitor} (servicio de sistema de Jancar). En modo Automatico las
 *   luces cambian el fondo; el auto cambia siempre con las luces.
 * - Minimapa osmdroid, reloj, clima, reproductor con onda, velocimetro y combustible/odometro.
 * - Dialogos grandes con tematica de cerezos en {@link HomeDialogs}.
 * El odometro sigue siendo el servicio {@link Odometer}; aqui solo se aplican sus incrementos al
 * trip y al combustible estimado (1 litro cada 8.5 km).
 */
public class WebHomeActivity extends Activity implements NowPlaying.Listener, LocationListener {

    private static final String TAG = "WebHome";

    private static final int REQ_LOCATION = 1;
    private static final int REQ_PICK_CAR_PHOTO = 2;
    private static final int REQ_AUDIO = 3;
    private boolean audioAsked;

    private static final long TICK_MS = 500;
    private static final long WEATHER_EVERY_MS = 30 * 60 * 1000;
    private static final long FIX_STALE_MS = 5000;

    private static final float NEEDLE_MIN_DEG = -130f;
    private static final float NEEDLE_MAX_DEG = 130f;
    private static final float MAX_SPEED_KMH = 200f;

    // Tamanos (sp) del bloque ODOMETRO y del boton TRIP; fitTexts() los reduce solo si el valor no cabe.
    private static final float ODO_VALUE_SP = 22f;
    private static final float ODO_LABEL_SP = 14f;
    private static final float TRIP_VALUE_SP = 20f;
    private static final float TRIP_LABEL_SP = 13f;

    private static final String PAIS = "ECUADOR";
    private static final String[] DIAS = {"DOMINGO", "LUNES", "MARTES", "MIÉRCOLES", "JUEVES", "VIERNES", "SÁBADO"};
    private static final String[] MESES = {"ENE", "FEB", "MAR", "ABR", "MAY", "JUN", "JUL", "AGO", "SEP", "OCT", "NOV", "DIC"};

    // Estado compartido con los dialogos
    LauncherPrefs prefs;
    ThemeConfig themeCfg;
    private Runnable pendingCarPhotoCallback;

    private final Handler handler = new Handler();
    private NowPlaying nowPlaying;
    private LocationManager lm;
    private LightsMonitor lights;
    private MiniMap miniMap;
    private Banner banner;
    private View dimOverlay;
    private ThemeOverlay overlay; // estilo alterno (Luxury / Split-Drive): capa que cubre la pantalla clasica
    private String overlayStyle;
    private ThemeWindowController themeWindow;
    private AlarmHomeWidget alarmWidget;
    private NotificationBanner notifBanner;
    private IncomingCallBanner callBanner;
    private View topBarView;
    private int mapIdx, mapArrowIdx;

    // Vistas
    private View root, needle, carTouch, mapTouch, playerTouch, fuelTouch, navBadge;
    private FrameLayout mapContainer;
    private ImageView bg, car, mapArrow, navIcon, wxIcon, cover;
    private TextView navName, clock, date, city, temp, song, artist, tElapsed, tRemaining;
    private TextView speed, kmh, fuelLiters, odo, trip, oilAlert, volt;
    private View dateTouch;
    private TextView lblPhone, lblEq, lblRadio, lblLocal, lblBt;
    private ImageButton btnPhone, btnEq, btnRadio, btnLocal, btnBt, btnApps, btnSettings;
    private ImageButton btnPrev, btnPlay, btnNext;
    private WaveformProgressView wave;
    private FuelBarView fuelBar;
    private TextView[] primaryTexts, secondaryTexts;
    private View odoTouch;
    private final TextView[] fcHour = new TextView[5];
    private final TextView[] fcTemp = new TextView[5];
    private final ImageView[] fcIcon = new ImageView[5];

    // Estado de la pantalla
    private Boolean bgNight;
    private String carKey;
    private boolean currentNight = true;
    private boolean currentCarLightsOn = true;
    private int lastSpeed = -1;
    private long lastFixAt;
    private long lastWeatherFetch;
    private int tickCount;

    // Estadisticas de velocidad del mes (se vuelcan a LauncherPrefs cada ~10 s)
    private float spdSum, spdMax;
    private int spdN;

    // Ultimo fix de GPS (velocidad por distancia/tiempo si el chip no da hasSpeed). El SCV vive en SpeedVolume.
    private Location prevFix;

    // Conductor y saludo
    private static boolean promptedThisProcess;
    private SakuraDialog driverDialog;
    private VoiceAnnouncer announcer;
    private boolean resumed;
    private long pendingPromptAt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FullscreenHelper.apply(this);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
        setContentView(R.layout.activity_web_home);
        prefs = new LauncherPrefs(this);
        applyOrientation();
        prefs.ensureDefaultShortcuts(this);
        themeCfg = ThemeConfig.forPrefs(prefs);
        UiPalette.apply(themeCfg.styleId);
        VoiceAnnouncer.warmupAsync(this);
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        nowPlaying = NowPlaying.get(this);

        bindViews();
        styleControls();
        setClicks();
        setupDimOverlay();
        applyDisplayComfort();

        miniMap = new MiniMap(this, mapContainer);

        // Odometro: 184530 km la primera vez; luego solo suma incrementos relativos del servicio.
        if (!Odometer.isConfigured(this)) Odometer.setCurrentKm(this, LauncherPrefs.DEFAULT_ODOMETER);
        if (prefs.seenGps() < 0) prefs.setSeenGps(Odometer.prefs(this).getFloat("gps_km", 0f));

        // Servicio de odometro GPS y SCV en segundo plano + servidor SPP remoto + HUD volumen / Barra superior
        startService(new Intent(this, Odometer.class));
        SppRemoteService.sync(this);
        VolumeHud.start(this);
        TopStatusBar.update(this);
        LoudnessInit.apply(this); // "Volumen" (loudness) de com.jancar.audiosettings activado al encender

        lights = new LightsMonitor(this, on -> applyTheme());
        lights.start();

        syncStyle();
        applyTheme();
        TopStatusBar.update(this);
        updateNavBadge();
        updateClock();
        updateOdo();
        MonthlyReportExporter.autoExportPreviousMonth(this, prefs);
        RemoteManager.syncIfDue(this, prefs);
        updateTrip();
        updateFuel();
        setSpeed(0);
        updateMusic();
        showWeather(Weather.cached(this));

        // Selector de conductor: al arrancar en frio y cada vez que la pantalla se enciende tras el reposo ACC.
        registerReceiver(screenOnReceiver, new IntentFilter(Intent.ACTION_SCREEN_ON));
        if (!promptedThisProcess) {
            promptedThisProcess = true;
            if (prefs.tutorialDone() && prefs.setupDone()) {
                root.post(this::showDriverPrompt);
            } else if (prefs.tutorialDone()) {
                root.post(() -> SetupDialog.start(this, this::showDriverPrompt)); // instalacion previa sin nombres
            } else {
                // Primera instalacion: tutorial de bienvenida y despues el selector de conductor
                root.post(() -> TutorialDialog.show(this, () -> SetupDialog.start(this, () -> {
                    requestMissingPermissions();
                    showDriverPrompt();
                })));
            }
        }
    }

    // ---------- Vistas ----------

    private void bindViews() {
        root = findViewById(R.id.root);
        bg = (ImageView) findViewById(R.id.bg);
        car = (ImageView) findViewById(R.id.car);
        carTouch = findViewById(R.id.car_touch);
        // El auto no debe invadir la tarjeta del reloj ni los accesos (variantes altas como la de Navidad)
        car.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            v.setPivotX((r - l) * 0.46f);
            v.setPivotY((b - t) * 0.80f);
            v.setScaleX(0.8f);
            v.setScaleY(0.8f);
        });
        mapContainer = (FrameLayout) findViewById(R.id.map_container);
        mapArrow = (ImageView) findViewById(R.id.map_arrow);
        mapTouch = findViewById(R.id.map_touch);
        mapIdx = ((ViewGroup) root).indexOfChild(mapContainer);
        mapArrowIdx = ((ViewGroup) root).indexOfChild(mapArrow);
        navBadge = findViewById(R.id.nav_badge);
        navIcon = (ImageView) findViewById(R.id.nav_icon);
        navName = (TextView) findViewById(R.id.nav_name);
        clock = (TextView) findViewById(R.id.clock);
        date = (TextView) findViewById(R.id.date);
        city = (TextView) findViewById(R.id.city);
        temp = (TextView) findViewById(R.id.temp);
        wxIcon = (ImageView) findViewById(R.id.wx_icon);
        btnPhone = (ImageButton) findViewById(R.id.btn_phone);
        btnEq = (ImageButton) findViewById(R.id.btn_eq);
        btnRadio = (ImageButton) findViewById(R.id.btn_radio);
        btnLocal = (ImageButton) findViewById(R.id.btn_local);
        btnBt = (ImageButton) findViewById(R.id.btn_bt);
        lblPhone = (TextView) findViewById(R.id.lbl_phone);
        lblEq = (TextView) findViewById(R.id.lbl_eq);
        lblRadio = (TextView) findViewById(R.id.lbl_radio);
        lblLocal = (TextView) findViewById(R.id.lbl_local);
        lblBt = (TextView) findViewById(R.id.lbl_bt);
        btnApps = (ImageButton) findViewById(R.id.btn_apps);
        btnSettings = (ImageButton) findViewById(R.id.btn_settings);
        playerTouch = findViewById(R.id.player_touch);
        cover = (ImageView) findViewById(R.id.cover);
        song = (TextView) findViewById(R.id.song);
        artist = (TextView) findViewById(R.id.artist);
        tElapsed = (TextView) findViewById(R.id.t_elapsed);
        tRemaining = (TextView) findViewById(R.id.t_remaining);
        wave = (WaveformProgressView) findViewById(R.id.wave);
        btnPrev = (ImageButton) findViewById(R.id.btn_prev);
        btnPlay = (ImageButton) findViewById(R.id.btn_play);
        btnNext = (ImageButton) findViewById(R.id.btn_next);
        needle = findViewById(R.id.needle);
        speed = (TextView) findViewById(R.id.speed);
        kmh = (TextView) findViewById(R.id.kmh);
        fuelTouch = findViewById(R.id.fuel_touch);
        fuelBar = (FuelBarView) findViewById(R.id.fuel_bar);
        fuelLiters = (TextView) findViewById(R.id.fuel_liters);
        odo = (TextView) findViewById(R.id.odo);
        trip = (TextView) findViewById(R.id.trip);
        oilAlert = (TextView) findViewById(R.id.oil_alert);
        odoTouch = findViewById(R.id.odo_touch);
        volt = (TextView) findViewById(R.id.volt);
        dateTouch = findViewById(R.id.date_touch);
        for (int i = 0; i < 5; i++) {
            fcHour[i] = (TextView) findViewById(idOf("fc_h" + i));
            fcIcon[i] = (ImageView) findViewById(idOf("fc_i" + i));
            fcTemp[i] = (TextView) findViewById(idOf("fc_t" + i));
        }

        primaryTexts = new TextView[]{clock, date, city, temp, song, tElapsed, tRemaining, speed, fuelLiters,
                lblPhone, lblEq, lblRadio, lblLocal, lblBt,
                fcHour[0], fcHour[1], fcHour[2], fcHour[3], fcHour[4],
                fcTemp[0], fcTemp[1], fcTemp[2], fcTemp[3], fcTemp[4]};
        secondaryTexts = new TextView[]{artist, kmh, volt};
    }

    private int idOf(String name) {
        return getResources().getIdentifier(name, "id", getPackageName());
    }

    private int px(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    /** Botones neon, aguja, insignia y esquinas redondeadas segun ThemeConfig. */
    private void styleControls() {
        styleDock(btnPhone, themeCfg.dockPhoneColor);
        styleDock(btnEq, themeCfg.dockEqColor);
        styleDock(btnRadio, themeCfg.dockRadioColor);
        styleDock(btnLocal, themeCfg.dockLocalColor);
        styleDock(btnBt, themeCfg.dockBtColor);
        styleRound(btnApps);
        styleRound(btnSettings);
        styleRound(btnPrev);
        styleRound(btnPlay);
        styleRound(btnNext);
        btnPrev.setColorFilter(Color.WHITE);
        btnPlay.setColorFilter(Color.WHITE);
        btnNext.setColorFilter(Color.WHITE);

        GradientDrawable n = new GradientDrawable();
        n.setColor(0xFFFF1E1E);
        n.setCornerRadius(px(2));
        needle.setBackground(n);

        navBadge.setBackground(SakuraDialog.pill(0x99000000, 0x55FFFFFF, px(themeCfg.cornerRadiusDp), px(1)));
        mapArrow.setColorFilter(themeCfg.accentPink);

        roundOutline(mapContainer, themeCfg.mapCornerFraction);
        roundOutline(cover, themeCfg.coverCornerFraction);

        odo.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        odo.setTextSize(TypedValue.COMPLEX_UNIT_SP, themeCfg.odoValueSp);
        odo.setShadowLayer(px(3), 0, px(1), 0xE6000000);
        trip.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        trip.setTextSize(TypedValue.COMPLEX_UNIT_SP, themeCfg.tripValueSp);
        trip.setShadowLayer(px(3), 0, px(1), 0xE6000000);
        trip.setMinHeight(px(48));
        root.addOnLayoutChangeListener((v, left, top, right, bottom, oldL, oldT, oldR, oldB) -> {
            positionNeedle();
            fitTexts();
        });
        wave.setOnSeekListener(f -> {
            long dur = nowPlaying.durationMs();
            if (dur > 0) nowPlaying.seekTo((long) (f * dur));
        });
    }

    private void styleDock(ImageButton b, int color) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed},
                SakuraDialog.pill((color & 0x00FFFFFF) | 0xDD000000, color, px(14), px(3)));
        s.addState(new int[]{},
                SakuraDialog.pill((color & 0x00FFFFFF) | 0x77000000, color, px(14), px(3)));
        b.setBackground(s);
    }

    private void styleRound(ImageButton b) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, oval(0xCCFF4D8D));
        s.addState(new int[]{}, oval(0xCC101534));
        b.setBackground(s);
    }

    private GradientDrawable oval(int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        g.setStroke(px(3), SakuraDialog.PINK);
        return g;
    }

    private static void roundOutline(View v, final float fraction) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                int w = view.getWidth();
                int h = view.getHeight();
                outline.setRoundRect(0, 0, w, h, Math.min(w, h) * fraction);
            }
        });
        v.setClipToOutline(true);
    }

    private void setClicks() {
        bindShortcutButton(btnPhone, LauncherPrefs.SHORTCUT_PHONE, "Teléfono", null);
        bindShortcutButton(btnEq, LauncherPrefs.SHORTCUT_EQ, "Ecualizador", null);
        bindShortcutButton(btnRadio, LauncherPrefs.SHORTCUT_RADIO, "Radio", null);
        bindShortcutButton(btnLocal, LauncherPrefs.SHORTCUT_LOCAL, "Música local", null);
        bindShortcutButton(btnBt, LauncherPrefs.SHORTCUT_BT, "Música Bluetooth", null);
        View[] icons = {btnPhone, btnEq, btnRadio, btnLocal, btnBt};
        String[] ids = {"lbl_phone", "lbl_eq", "lbl_radio", "lbl_local", "lbl_bt"};
        String[] slots = {LauncherPrefs.SHORTCUT_PHONE, LauncherPrefs.SHORTCUT_EQ, LauncherPrefs.SHORTCUT_RADIO,
                LauncherPrefs.SHORTCUT_LOCAL, LauncherPrefs.SHORTCUT_BT};
        for (int i = 0; i < slots.length; i++) {
            Shortcuts.bind(this, icons[i], slots[i]);
            Shortcuts.bind(this, findViewById(idOf(ids[i])), slots[i]);
        }
        btnApps.setOnClickListener(v -> HomeDialogs.showAppDrawer(this));
        btnSettings.setOnClickListener(v -> HomeDialogs.showSettings(this));

        mapTouch.setOnClickListener(v -> openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"));
        mapTouch.setOnLongClickListener(v -> {
            HomeDialogs.showShortcutPicker(this, LauncherPrefs.SHORTCUT_NAV, "Navegación", this::updateNavBadge);
            return true;
        });
        carTouch.setOnClickListener(v -> HomeDialogs.showCarPicker(this));
        dateTouch.setOnClickListener(v -> CalendarDialog.show(this)); // fecha = calendario con notas y reporte
        clock.setClickable(true);
        clock.setOnClickListener(v -> ClockToolsDialog.show(this));

        playerTouch.setOnClickListener(v -> openPlayerSource());
        btnPrev.setOnClickListener(v -> nowPlaying.skip(false));
        btnPlay.setOnClickListener(v -> nowPlaying.playPause());
        btnNext.setOnClickListener(v -> nowPlaying.skip(true));

        View.OnClickListener fuel = v -> HomeDialogs.showFuel(this);
        fuelTouch.setOnClickListener(fuel);
        fuelBar.setOnClickListener(fuel);
        fuelLiters.setOnClickListener(fuel);
        odoTouch.setOnClickListener(v -> HomeDialogs.showOdometer(this));
        trip.setOnClickListener(v -> HomeDialogs.confirmTripReset(this));
    }

    void openMap() {
        startActivity(new Intent(this, MapActivity.class));
    }

    /** Repinta todo tras cambiar nombres o accesos. */
    void refreshBanner() {
        if (banner == null) banner = new Banner(this);
        banner.refresh();
    }

    void refreshHome() {
        Shortcuts.refresh(this);
        if (overlay != null) overlay.refresh();
    }

    private void bindShortcutButton(View btn, final String slot, final String label, final Runnable afterChange) {
        btn.setOnClickListener(v -> openSlot(slot, label));
        btn.setOnLongClickListener(v -> {
            HomeDialogs.showShortcutPicker(this, slot, label, afterChange);
            return true;
        });
    }

    // ---------- Tema, fondos y auto ----------

    private static boolean clockIsNight() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return h < 6 || h >= 18;
    }

    /**
     * Calcula dia/noche y luces. Modo Automatico: las luces reales (Jancar) mandan y, si no hay senal,
     * la hora. El auto (off/on) sigue siempre a las luces; sin senal sigue al tema.
     */
    void applyTheme() {
        Boolean lightsOn = lights != null ? lights.lightsOn() : null;
        String mode = prefs.themeMode();
        boolean night;
        if (LauncherPrefs.THEME_DAY.equals(mode)) night = false;
        else if (LauncherPrefs.THEME_NIGHT.equals(mode)) night = true;
        else if (LauncherPrefs.THEME_CLOCK.equals(mode)) night = clockIsNight();
        else if (LauncherPrefs.THEME_LIGHTS.equals(mode)) night = lightsOn != null && lightsOn;
        else night = (lightsOn != null && lightsOn) || clockIsNight(); // automatico: luces encendidas O de noche segun la hora
        boolean carOn = lightsOn != null ? lightsOn : night;

        currentNight = night;
        currentCarLightsOn = carOn;
        showBackground(night);
        showCar(carOn);
        recolor(night);
        if (miniMap != null) miniMap.setNight(night || themeCfg.usesDarkMap());
        positionNeedle();
        updateMusic();
        if (overlay != null) {
            overlay.invalidateCar();
            overlay.refresh();
        }
    }

    void applyOrientation() {
        int desired = prefs.forceLandscape()
                ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR;
        if (getRequestedOrientation() != desired) {
            setRequestedOrientation(desired);
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (root != null) {
            root.post(() -> {
                root.requestLayout();
                TopStatusBar.update(this);
                if (overlay != null) overlay.onOrientationChanged();
                syncThemeWindow();
                if (themeWindow != null) themeWindow.onOrientationChanged();
                syncAlarmWidget();
                applyTheme();
            });
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && intent.getBooleanExtra("reload_display", false)) {
            intent.removeExtra("reload_display");
            applyDisplayComfort();
        }
        if (intent != null && intent.getBooleanExtra("reload_car", false)) {
            intent.removeExtra("reload_car");
            refreshCar();
        }
        if (intent != null && intent.getBooleanExtra("reload_theme", false)) {
            intent.removeExtra("reload_theme");
            reloadPackAndTheme();
            return;
        }
        if (intent != null && intent.hasCategory(Intent.CATEGORY_HOME)) {
            if (overlay != null) overlay.onHomePressed();
            if (themeWindow != null) themeWindow.onHomePressed();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (overlay != null) overlay.onHostStart();
        if (themeWindow != null) themeWindow.onHostStart();
        AntiTheftManager.start(this);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (overlay != null) overlay.onHostStop();
        if (themeWindow != null) themeWindow.onHostStop();
    }

    @Override
    public void onTopResumedActivityChanged(boolean isTopResumedActivity) {
        super.onTopResumedActivityChanged(isTopResumedActivity);
        if (overlay != null) overlay.onHostTopChanged(isTopResumedActivity);
        if (themeWindow != null) themeWindow.onHostTopChanged(isTopResumedActivity);
    }

    void hideAllEmbeddedWindows() {
        if (overlay != null) overlay.hideEmbeddedWindows();
        if (themeWindow != null) themeWindow.hide();
    }

    void syncThemeWindow() {
        if (!(root instanceof ViewGroup)) return;
        if (themeWindow == null) themeWindow = new ThemeWindowController(this);
        String activeStyle = overlayStyle != null ? overlayStyle : ThemeConfig.STYLE_CLASSIC;
        boolean isModular = ThemeConfig.STYLE_MODULAR.equals(activeStyle);
        View anchor = isModular ? null : (overlay != null ? overlay.embeddedWindowAnchor() : mapContainer);
        themeWindow.attach((ViewGroup) root, anchor, !isModular, activeStyle);
    }

    void reloadPackAndTheme() {
        applyOrientation();
        themeCfg = ThemeConfig.forPrefs(prefs);
        UiPalette.apply(themeCfg.styleId);
        bgNight = null;
        carKey = null;
        syncStyle();
        if (themeCfg.isRetro() && resumed && needsAudioPermission()) {
            audioAsked = true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
        }
        applyTheme();
        TopStatusBar.update(this);
        updateNavBadge();
        updateClock();
        updateOdo();
        updateTrip();
        updateFuel();
        updateMusic();
        showWeather(Weather.cached(this));
        if (overlay != null) overlay.setSpeed(Math.max(lastSpeed, 0));
        applyDisplayComfort();
    }

    private void setupDimOverlay() {
        if (dimOverlay != null || !(root instanceof ViewGroup)) return;
        dimOverlay = new View(this);
        dimOverlay.setClickable(false);
        dimOverlay.setFocusable(false);
        dimOverlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        dimOverlay.setBackgroundColor(Color.TRANSPARENT);
        ((ViewGroup) root).addView(dimOverlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    void applyDisplayComfort() {
        if (prefs == null) return;
        int dimPct = prefs.screenDimPct();
        if (dimOverlay != null) {
            int alpha = Math.round(dimPct * 2.55f);
            dimOverlay.setBackgroundColor(Color.argb(alpha, 0, 0, 0));
            dimOverlay.setVisibility(dimPct > 0 ? View.VISIBLE : View.GONE);
            dimOverlay.bringToFront();
        }
        int brPct = prefs.screenBrightnessPct();
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        float target = brPct < 0 ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : (brPct / 100f);
        if (Math.abs(lp.screenBrightness - target) > 0.005f) {
            lp.screenBrightness = target;
            getWindow().setAttributes(lp);
        }
    }

    private static void detachFromParent(View v) {
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
    }

    /** Muestra, cambia u oculta la capa del estilo elegido en Ajustes (sin reiniciar la actividad). */
    private void syncStyle() {
        String want = themeCfg.isSoundStage() ? ThemeConfig.STYLE_SOUND_STAGE
                : themeCfg.isHighway() ? ThemeConfig.STYLE_HIGHWAY
                : themeCfg.isRetro() ? ThemeConfig.STYLE_HIGHWAY // fusionado -> Highway Motion (Synthwave 80s)
                : themeCfg.isLuxury() ? ThemeConfig.STYLE_LUXURY
                : themeCfg.isSplit() ? ThemeConfig.STYLE_SPLIT
                : themeCfg.isCyber() ? ThemeConfig.STYLE_CYBER
                : themeCfg.isBento() ? ThemeConfig.STYLE_BENTO
                : themeCfg.isOverland() ? ThemeConfig.STYLE_OVERLAND
                : themeCfg.isJdm() ? ThemeConfig.STYLE_JDM
                : themeCfg.isModular() ? ThemeConfig.STYLE_MODULAR : null;
        if (want == null ? overlay == null : want.equals(overlayStyle)) return;
        ViewGroup rootGroup = (ViewGroup) root;
        if (overlay != null) {
            overlay.setActive(false);
            overlay.release();
            rootGroup.removeView(overlay.asView());
            overlay = null;
            overlayStyle = null;
            // El mapa vuelve a su marco de la pantalla clasica (marco, flecha y orden originales).
            mapContainer.setTag("3.0,11.2,24.2,32.8");
            mapArrow.setTag("13.8,25.25,2.6,4.7");
            mapContainer.setBackgroundColor(0x22000000);
            // Si el estilo saliente no tomo el mapa (p. ej. Luxury) sigue en la raiz: se recoloca sin duplicarlo.
            detachFromParent(mapContainer);
            detachFromParent(mapArrow);
            rootGroup.addView(mapContainer, Math.min(mapIdx, rootGroup.getChildCount()));
            rootGroup.addView(mapArrow, Math.min(mapArrowIdx, rootGroup.getChildCount()));
            mapArrow.setColorFilter(themeCfg.accentPink);
            roundOutline(mapContainer, themeCfg.mapCornerFraction);
        }
        if (want == null) {
            carKey = null; // el auto del tema clasico se vuelve a mostrar
            syncThemeWindow();
            syncAlarmWidget(ThemeConfig.STYLE_CLASSIC);
            applyTopStatusBarState(prefs.topBarMode() != LauncherPrefs.TOPBAR_OFF, TopStatusBar.reservedHeightPx(this));
            return;
        }
        if (ThemeConfig.STYLE_SOUND_STAGE.equals(want)) {
            overlay = new SoundStageHome(this);
        } else if (ThemeConfig.STYLE_HIGHWAY.equals(want)) {
            overlay = new HighwayMotionHome(this,
                    themeCfg.isRetro() ? HighwayRoadView.Atmosphere.SYNTHWAVE_80S : null);
        } else if (ThemeConfig.STYLE_SPLIT.equals(want)) {
            detachFromParent(mapContainer);
            detachFromParent(mapArrow);
            overlay = new SplitDriveHome(this, miniMap, mapContainer, mapArrow);
        } else if (ThemeConfig.STYLE_CYBER.equals(want)) {
            detachFromParent(mapContainer);
            detachFromParent(mapArrow);
            overlay = new CyberHudHome(this, miniMap, mapContainer, mapArrow);
        } else if (ThemeConfig.STYLE_BENTO.equals(want)) {
            detachFromParent(mapContainer);
            detachFromParent(mapArrow);
            overlay = new BentoAmoledHome(this, miniMap, mapContainer, mapArrow);
        } else if (ThemeConfig.STYLE_OVERLAND.equals(want)) {
            detachFromParent(mapContainer);
            detachFromParent(mapArrow);
            overlay = new OverlandTacticalHome(this, miniMap, mapContainer, mapArrow);
        } else if (ThemeConfig.STYLE_JDM.equals(want)) {
            detachFromParent(mapContainer);
            detachFromParent(mapArrow);
            overlay = new JdmMidnightHome(this, miniMap, mapContainer, mapArrow);
        } else if (ThemeConfig.STYLE_MODULAR.equals(want)) {
            detachFromParent(mapContainer);
            detachFromParent(mapArrow);
            overlay = new ModularHome(this, miniMap, mapContainer, mapArrow);
        } else {
            overlay = new LuxuryHome(this);
        }
        overlayStyle = want;
        rootGroup.addView(overlay.asView());
        // Salida de emergencia en cualquier estilo: mantener pulsado un fondo vacio abre Ajustes.
        overlay.asView().setOnLongClickListener(v -> {
            HomeDialogs.showSettings(this);
            return true;
        });
        overlay.setActive(resumed);
        syncThemeWindow();
        syncAlarmWidget(want);
        applyTopStatusBarState(prefs.topBarMode() != LauncherPrefs.TOPBAR_OFF, TopStatusBar.reservedHeightPx(this));
        if (dimOverlay != null) dimOverlay.bringToFront();
    }

    void applyTopStatusBarState(boolean visible, int insetPx) {
        if (!(root instanceof PctLayout)) return;
        PctLayout rootPct = (PctLayout) root;
        // En el tema Clásico las tarjetas están horneadas en la imagen de fondo (0..100%),
        // y la barra Liquid Glass cabe limpia en la franja superior de cielo (0..10%).
        // En los otros 7 temas (dinámicos), SÍ reservamos topInset para no tapar nada.
        boolean isOverlayPct = overlay != null && overlay.asView() instanceof PctLayout;
        rootPct.setContentTopInset(0);
        if (isOverlayPct) {
            ((PctLayout) overlay.asView()).setContentTopInset(visible ? insetPx : 0);
        } else if (overlay instanceof ModularHome) {
            ((ModularHome) overlay).setContentTopInset(visible ? insetPx : 0);
        }
        if (visible) {
            if (topBarView == null) {
                topBarView = TopStatusBar.get(this).obtainInWindowBar(this);
            }
            if (topBarView.getParent() != rootPct) {
                detachFromParent(topBarView);
                rootPct.addView(topBarView);
            }
            topBarView.setVisibility(View.VISIBLE);
            topBarView.bringToFront();
        } else if (topBarView != null) {
            topBarView.setVisibility(View.GONE);
        }
    }

    void syncAlarmWidget() {
        String activeStyle = overlayStyle != null ? overlayStyle : ThemeConfig.STYLE_CLASSIC;
        syncAlarmWidget(activeStyle);
    }

    private void syncAlarmWidget(String styleKey) {
        if (!(root instanceof ViewGroup)) return;
        ViewGroup rootGroup = (ViewGroup) root;
        if (alarmWidget == null) {
            alarmWidget = new AlarmHomeWidget(this);
            rootGroup.addView(alarmWidget);
        } else if (alarmWidget.getParent() != rootGroup) {
            detachFromParent(alarmWidget);
            rootGroup.addView(alarmWidget);
        }
        alarmWidget.applyTheme(styleKey);
        boolean hideExternalAlarm = ThemeConfig.STYLE_MODULAR.equals(styleKey)
                || ThemeConfig.STYLE_SOUND_STAGE.equals(styleKey)
                || ThemeConfig.STYLE_HIGHWAY.equals(styleKey)
                || !prefs.btAlarmEnabled();
        if (hideExternalAlarm) alarmWidget.setVisibility(View.GONE);
        else alarmWidget.syncVisibility();
        alarmWidget.bringToFront();
        if (topBarView != null && topBarView.getVisibility() == View.VISIBLE) {
            topBarView.bringToFront();
        }
    }

    /** El espectro del tema Retro usa android.media.audiofx.Visualizer, que exige RECORD_AUDIO (solo en edición Full). */
    private boolean needsAudioPermission() {
        return EditionCapabilities.hasRecordAudio(this)
                && !audioAsked
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED;
    }

    /** Controles del reproductor para la capa Luxury: 0 = anterior, 1 = play/pausa, 2 = siguiente. */
    void nowPlayingControl(int action) {
        if (action == 0) nowPlaying.skip(false);
        else if (action == 1) nowPlaying.playPause();
        else nowPlaying.skip(true);
    }

    /** Fuente de audio actual en mayusculas para los temas (Bluetooth / Musica local / Aplicacion). */
    String musicSourceLabel() {
        NowPlaying.Source s = nowPlaying.current();
        if (s == NowPlaying.Source.APP) return "APLICACIÓN";
        if (s == NowPlaying.Source.BT) return "BLUETOOTH";
        if (s == NowPlaying.Source.LOCAL) return "MÚSICA LOCAL";
        return LauncherPrefs.SRC_BT.equals(prefs.lastSource()) ? "BLUETOOTH" : "MÚSICA LOCAL";
    }

    void openPlayerSourceFromTheme() {
        openPlayerSource();
    }

    boolean isCarLightsOn() {
        return currentCarLightsOn;
    }

    /** Imagen del vehiculo activo (Garaje Ecuador / foto propia / auto neutro) recortada al contorno. */
    Bitmap luxuryCarBitmap() {
        Bitmap bm = GarageManager.loadActiveCarBitmap(this, currentCarLightsOn);
        return bm == null ? null : cropToContent(bm);
    }

    /** Auto elegido para Highway Motion / Tesla Road (prefiere render trasero si existe). */
    Bitmap highwayCarBitmap() {
        return GarageManager.loadHighwayCarBitmap(this, currentCarLightsOn);
    }

    /** true si el bitmap de carretera trae margen extra izquierdo para haces volumetricos de faros. */
    boolean highwayCarHasLightPad() {
        if (!currentCarLightsOn) return false;
        if (GarageManager.carRearFile(this, prefs.garageCarId()).isFile()) return false;
        boolean seasonalOn = TierManager.isPro(this) && prefs.seasonalVariantsEnabled()
                && GarageManager.seasonalFile(this, prefs.garageCarId(), prefs.effectiveCarVariant(), true).isFile();
        return !seasonalOn;
    }

    /** Recorta los bordes transparentes de un PNG (los autos son lienzos 16:9 completos). */
    private static Bitmap cropToContent(Bitmap src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int step = Math.max(1, Math.min(w, h) / 200);
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                if ((src.getPixel(x, y) >>> 24) > 40) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < 0) return src;
        minX = Math.max(0, minX - step);
        minY = Math.max(0, minY - step);
        maxX = Math.min(w - 1, maxX + step);
        maxY = Math.min(h - 1, maxY + step);
        try {
            return Bitmap.createBitmap(src, minX, minY, maxX - minX + 1, maxY - minY + 1);
        } catch (RuntimeException e) {
            return src;
        }
    }

    private void showBackground(boolean night) {
        if (bgNight != null && bgNight == night) return;
        String baseName = night ? "fondo_corsa_noche.jpg" : "fondo_corsa_dia.jpg";
        String altName = night ? "fondo_noche.jpg" : "fondo_dia.jpg";
        Bitmap bm = RemoteManager.loadPackBitmap(baseName, Bitmap.Config.RGB_565);
        if (bm == null) bm = RemoteManager.loadPackBitmap(altName, Bitmap.Config.RGB_565);
        if (bm == null) bm = loadAsset(baseName, Bitmap.Config.RGB_565);
        if (bm != null) {
            bg.setImageBitmap(bm);
            bgNight = night;
        } else {
            bg.setImageDrawable(null);
        }
    }

    private void showCar(boolean on) {
        String key = (prefs.useCustomCarPhoto() ? ("custom#" + LauncherPrefs.customCarPhotoFile(this).lastModified())
                : (prefs.garageCarId() + "#" + prefs.carTintColor() + "#" + prefs.seasonalVariantsEnabled()
                + "#" + (TierManager.isPro(this) ? "pro" : "free") + "#" + (on ? "on" : "off")));
        if (key.equals(carKey)) return;
        Bitmap bm = GarageManager.loadActiveCarBitmap(this, on);
        if (bm != null) {
            boolean lightsExpanded = on && !(TierManager.isPro(this) && prefs.seasonalVariantsEnabled()
                    && GarageManager.seasonalFile(this, prefs.garageCarId(), prefs.effectiveCarVariant(), true).isFile());
            car.setImageBitmap(fitIntoClassicCanvas(bm, lightsExpanded));
            carKey = key;
        } else {
            car.setImageDrawable(null);
        }
    }

    /** Centra cualquier render de Garaje Ecuador en el lienzo 16:9 clasico sin mover el auto al encender luces. */
    private static Bitmap fitIntoClassicCanvas(Bitmap src, boolean lightsExpanded) {
        int sw = src.getWidth(), sh = src.getHeight();
        if (sw <= 0 || sh <= 0) return src;
        // Si ya viene como lienzo 16:9 con margenes amplios (packs antiguos de temporada), dejar tal cual.
        float ar = sw / (float) sh;
        if (!lightsExpanded && ar >= 1.65f && sw >= 900) return src;
        int cw = 1024, ch = 576;
        Bitmap out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(out);
        float maxW = cw * 0.44f, maxH = ch * 0.48f;
        float bodyW = lightsExpanded ? (sw / (1f + GarageManager.LIGHT_PAD_L + GarageManager.LIGHT_PAD_R)) : sw;
        float bodyH = lightsExpanded ? (sh / (1f + GarageManager.LIGHT_PAD_T + GarageManager.LIGHT_PAD_B)) : sh;
        float sc = Math.min(maxW / bodyW, maxH / bodyH);
        int dw = Math.max(1, Math.round(sw * sc));
        int dh = Math.max(1, Math.round(sh * sc));
        int bdw = Math.round(bodyW * sc);
        int bdh = Math.round(bodyH * sc);
        int bodyLeft = Math.round((cw - bdw) * 0.47f);
        int bodyTop = Math.round(ch * 0.77f - bdh);
        int left = lightsExpanded ? Math.round(bodyLeft - bodyW * GarageManager.LIGHT_PAD_L * sc) : bodyLeft;
        int top = lightsExpanded ? Math.round(bodyTop - bodyH * GarageManager.LIGHT_PAD_T * sc) : bodyTop;
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(src, null, new android.graphics.Rect(left, top, left + dw, top + dh), p);
        return out;
    }

    private void recolor(boolean night) {
        int primary = themeCfg.primaryText(night);
        int secondary = themeCfg.secondaryText(night);
        for (TextView t : primaryTexts) t.setTextColor(primary);
        for (TextView t : secondaryTexts) t.setTextColor(secondary);
        updateFuelColor(night);
        odo.setTextColor(themeCfg.odoText(night));
        trip.setTextColor(themeCfg.tripText(night));
        styleTripButton(night);
        oilAlert.setTextColor(themeCfg.alertText(night));
        btnPrev.setColorFilter(Color.WHITE);
        btnNext.setColorFilter(Color.WHITE);
        fuelBar.setOffColor(night ? 0x40FFFFFF : 0x331B2340);
    }

    private void updateFuelColor(boolean night) {
        boolean reserve = prefs.liters() <= prefs.fuelReserveLiters();
        fuelLiters.setTextColor(reserve ? themeCfg.alertText(night) : themeCfg.fuelText(night));
    }

    /** El texto TRIP es el boton: borde luminoso estilo HUD (azul del TRIP) que se rellena al presionar. */
    private void styleTripButton(boolean night) {
        int color = night ? 0xFF3AA7FF : 0xFF1565C0;
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, hud((color & 0x00FFFFFF) | 0xDD000000, color));
        s.addState(new int[]{}, hud(night ? 0x99101534 : 0x66FFFFFF, color));
        // trip.setBackground(s);
        trip.setPadding(px(10), px(10), px(10), px(10)); // setBackground puede pisar el relleno
    }

    private Drawable hud(int fill, int color) {
        GradientDrawable glow = new GradientDrawable();
        glow.setCornerRadius(px(17));
        glow.setColor(Color.TRANSPARENT);
        glow.setStroke(px(5), (color & 0x00FFFFFF) | 0x44000000);
        GradientDrawable core = new GradientDrawable();
        core.setCornerRadius(px(14));
        core.setColor(fill);
        core.setStroke(px(2), color);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{glow, core});
        ld.setLayerInset(1, px(2), px(2), px(2), px(2));
        return ld;
    }

    /** Ajusta (hacia abajo) el tamano en sp del valor de ODOMETRO y TRIP si no cabe en su caja. */
    private void fitTexts() {
        fitSp(odo, Odometer.currentKm(this) + " km", ODO_VALUE_SP, 15f);
        fitSp(trip, one(prefs.trip()) + " km", TRIP_VALUE_SP, 14f);
    }

    private void fitSp(TextView tv, String sample, float maxSp, float minSp) {
        int avail = tv.getWidth() - tv.getPaddingLeft() - tv.getPaddingRight();
        if (avail <= 0) return; // aun sin medir: se repite en el siguiente layout
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        Paint p = new Paint(tv.getPaint());
        float sp = maxSp;
        while (sp > minSp) {
            p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, dm));
            if (p.measureText(sample) <= avail) break;
            sp -= 0.5f;
        }
        float wantPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, dm);
        if (Math.abs(tv.getTextSize() - wantPx) > 0.5f) tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
    }

    /** Pivote en la base de la aguja; en el fondo de dia el dial queda ~0.55% mas a la derecha. */
    private void positionNeedle() {
        if (needle.getWidth() == 0) return;
        needle.setPivotX(needle.getWidth() / 2f);
        needle.setPivotY(needle.getHeight());
        needle.setTranslationX(currentNight ? 0f : root.getWidth() * 0.0055f);
        fuelBar.setTranslationX(currentNight ? 0f : root.getWidth() * 0.0055f);
        fuelLiters.setTranslationX(currentNight ? 0f : root.getWidth() * 0.0055f);
    }

    private int sampleFor(int imageWidth) {
        int target = getResources().getDisplayMetrics().widthPixels;
        int s = 1;
        while (imageWidth / (s * 2) >= target) s *= 2;
        return s;
    }

    private Bitmap loadAsset(String name, Bitmap.Config cfg) {
        String webpName = name.replaceFirst("\\.(png|jpg|jpeg)$", ".webp");
        String[] candidates = webpName.equals(name) ? new String[]{name} : new String[]{webpName, name};
        for (String candidate : candidates) {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                try (InputStream in = getAssets().open(candidate)) {
                    BitmapFactory.decodeStream(in, null, o);
                }
                o.inJustDecodeBounds = false;
                o.inSampleSize = sampleFor(o.outWidth);
                o.inPreferredConfig = cfg;
                try (InputStream in = getAssets().open(candidate)) {
                    return BitmapFactory.decodeStream(in, null, o);
                }
            } catch (IOException ignored) { }
        }
        Log.w(TAG, "no se pudo cargar assets/" + name);
        return null;
    }

    private Bitmap loadFile(File f) {
        if (!f.exists()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0) return null;
        o.inJustDecodeBounds = false;
        o.inSampleSize = sampleFor(o.outWidth);
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    // ---------- Variante del auto (usada por HomeDialogs) ----------

    /** Carga una miniatura de una variante (o pack externo / foto propia) para mostrarla en selectores y ajustes. */
    Bitmap loadCarPreviewBitmap(String variant, boolean lightsOn) {
        if ("custom".equals(variant)) {
            return loadFile(LauncherPrefs.customCarPhotoFile(this));
        }
        String suffix = lightsOn ? "_on.png" : "_off.png";
        String file = variant + suffix;
        try {
            File ext = new File(RemoteManager.packDir(), file);
            if (!ext.isFile()) ext = new File(RemoteManager.packDir(), "corsa" + suffix);
            if (ext.isFile()) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 4;
                o.inPreferredConfig = Bitmap.Config.ARGB_8888;
                return BitmapFactory.decodeFile(ext.getAbsolutePath(), o);
            }
        } catch (Throwable ignored) { }
        String webpFile = variant + (lightsOn ? "_on.webp" : "_off.webp");
        for (String candidate : new String[]{webpFile, file}) {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 4;
                o.inPreferredConfig = Bitmap.Config.ARGB_8888;
                try (InputStream in = getAssets().open(candidate)) {
                    return BitmapFactory.decodeStream(in, null, o);
                }
            } catch (IOException ignored) { }
        }
        return null;
    }

    void pickCustomCarPhoto(Runnable onPicked) {
        pendingCarPhotoCallback = onPicked;
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            startActivityForResult(intent, REQ_PICK_CAR_PHOTO);
        } catch (Exception e) {
            pendingCarPhotoCallback = null;
            toast("No se pudo abrir el selector de imágenes");
        }
    }

    /** Vuelve a cargar el auto tras cambiar la variante o el modo automatico por fecha. */
    /** Voltaje real de bateria reportado por MCU/hardware u OBD-II (10.0-16.0 V), o null si no existe. */
    Float batteryVoltage() {
        Float hw = lights != null ? lights.voltage() : null;
        if (hw != null) return hw;
        if (ObdScanner.isConnected()) {
            float v = ObdScanner.snapshot().voltageV;
            if (v > 5f && v < 25f) return v;
        }
        return null;
    }

    void refreshCar() {
        carKey = null;
        if (overlay != null) overlay.invalidateCar();
        applyTheme();
    }

    // ---------- Navegacion, apps y reproductor ----------

    void updateNavBadge() {
        String target = prefs.shortcutTarget(LauncherPrefs.SHORTCUT_NAV);
        if (target.isEmpty()) target = prefs.navPackage();
        if (LauncherPrefs.TARGET_MAP.equals(target)) {
            navIcon.setImageResource(R.drawable.ic_nav);
            navName.setText("Mapa");
            if (overlay != null) overlay.setNav(navIcon.getDrawable(), navName.getText());
            return;
        }
        String pkg = target.contains("/") ? target.substring(0, target.indexOf('/')) : target;
        String fallback = LauncherPrefs.PKG_MAPS.equals(pkg) ? "Google Maps" : "Navegación";
        try {
            PackageManager pm = getPackageManager();
            navIcon.setImageDrawable(pm.getApplicationIcon(pkg));
            navName.setText(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (PackageManager.NameNotFoundException e) {
            navIcon.setImageResource(R.drawable.ic_nav);
            navName.setText(fallback);
        }
        if (overlay != null) overlay.setNav(navIcon.getDrawable(), navName.getText());
    }

    /** Abre el acceso configurado de un slot; si aun no tiene app asignada, abre el selector para asignarla. */
    void openSlot(String slot, String label) {
        String target = prefs.shortcutTarget(slot);
        if (target == null || target.isEmpty()) {
            HomeDialogs.showShortcutPicker(this, slot, label,
                    LauncherPrefs.SHORTCUT_NAV.equals(slot) ? this::updateNavBadge : null);
            return;
        }
        openApp(target);
    }

    /**
     * Abre una app por paquete ("com.jancar.radio") o una pantalla concreta ("paquete/clase").
     * Si no se puede, busca por la ultima palabra del paquete en las apps instaladas y, si tampoco,
     * avisa en pantalla y en Logcat (etiqueta WebHome).
     */
    void openApp(String destino) {
        if (destino == null || destino.isEmpty()) return;
        if (LauncherPrefs.TARGET_MAP.equals(destino)) {
            openMap();
            return;
        }
        if (LauncherPrefs.TARGET_BT.equals(destino) || LauncherPrefs.TARGET_RADIO.equals(destino)) {
            startActivity(new Intent(this, LauncherPrefs.TARGET_BT.equals(destino)
                    ? BtMusicActivity.class : RadioActivity.class));
            return;
        }
        if (LauncherPrefs.TARGET_PLAYER.equals(destino)) {
            startActivity(new Intent(this, PlayerActivity.class));
            return;
        }
        String pkg = destino;
        int slash = destino.indexOf('/');
        if (slash > 0) {
            pkg = destino.substring(0, slash);
            ComponentName cn = ComponentName.unflattenFromString(destino);
            if (cn != null && safeStart(new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER).setComponent(cn))) return;
            Log.w(TAG, "No se pudo abrir " + destino + "; se prueba el paquete " + pkg);
        }
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch != null && safeStart(launch)) return;

        String key = pkg.substring(pkg.lastIndexOf('.') + 1);
        if (!key.isEmpty() && launchByKeyword(key)) {
            Log.w(TAG, pkg + " no esta instalado; se abrio una app que contiene \"" + key + "\"");
            return;
        }
        Log.w(TAG, "App no encontrada: " + destino);
        toast("No se encontró la app: " + pkg);
    }

    void launchComponent(ComponentName cn) {
        safeStart(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(cn)
                .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
    }

    private boolean launchByKeyword(String keyword) {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            if (ri.activityInfo.packageName.equals(getPackageName())) continue;
            String label = (ri.loadLabel(pm) + " " + ri.activityInfo.packageName).toLowerCase(Locale.ROOT);
            if (label.contains(keyword.toLowerCase(Locale.ROOT))) {
                return safeStart(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setClassName(ri.activityInfo.packageName, ri.activityInfo.name));
            }
        }
        return false;
    }

    private boolean safeStart(Intent i) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Tarjeta del reproductor: abre Musica BT si la ultima fuente activa fue Bluetooth, o Musica Local si fue
     * USB/nativa. Si ahora suena una app con sesion de medios (Spotify...), abre esa app.
     */
    private void openPlayerSource() {
        String last = prefs.lastSource();
        if (last.isEmpty() && !listenerEnabled()) {
            HomeDialogs.showNotificationAccess(this, this::openPlayerTarget);
            return;
        }
        openPlayerTarget();
    }

    private void openPlayerTarget() {
        NowPlaying.Source cur = nowPlaying.current();
        if (cur == NowPlaying.Source.APP && nowPlaying.track(cur).playing) {
            nowPlaying.open(this);
        } else if (LauncherPrefs.SRC_BT.equals(prefs.lastSource())) {
            openApp(prefs.shortcutTarget(LauncherPrefs.SHORTCUT_BT));
        } else {
            openApp(prefs.shortcutTarget(LauncherPrefs.SHORTCUT_LOCAL));
        }
    }

    /** true si el NotificationListenerService de esta app esta activo en Settings.Secure. */
    private boolean listenerEnabled() {
        try {
            String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            return flat != null && flat.contains(getPackageName() + "/");
        } catch (RuntimeException e) {
            return true; // sin poder comprobarlo, no molestar
        }
    }

    void openNotificationListenerSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Log.w(TAG, "no se pudo abrir el acceso a notificaciones", e);
            toast("Abre Ajustes > Acceso a notificaciones y activa esta app");
        }
    }

    // ---------- Conductor y saludo por voz ----------

    private final BroadcastReceiver screenOnReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            LoudnessInit.apply(c); // al despertar del reposo ACC, "Volumen" (loudness) vuelve a quedar activo
            if (resumed) showDriverPrompt();
            else pendingPromptAt = SystemClock.elapsedRealtime(); // se muestra al volver al inicio
        }
    };

    void showDriverPrompt() {
        if (isFinishing()) return;
        if (LauncherPrefs.getDriverCount(this) <= 1) {
            LauncherPrefs.setActiveDriver(this, 0);
            onDriverChosen(0);
            return;
        }
        if (driverDialog != null && driverDialog.dialog.isShowing()) return;
        driverDialog = HomeDialogs.showDriverPrompt(this);
    }

    /**
     * Guarda el conductor y su fuente preferida, dispara el VoiceAnnouncer (clips MP3 de res/raw) y da Play en
     * SEGUNDO PLANO a su musica al terminar el saludo. No se abre ninguna app externa.
     */
    void onDriverChosen(int driverIdx) {
        String name = prefs.driverName(driverIdx);
        boolean useBt = LauncherPrefs.SRC_BT.equals(prefs.driverSource(driverIdx));
        prefs.setDriver(name);
        prefs.setLastSource(useBt ? LauncherPrefs.SRC_BT : LauncherPrefs.SRC_LOCAL);
        final Runnable startMusic = () -> nowPlaying.autoplay(useBt);
        try {
            if (announcer != null) announcer.stop();
            announcer = new VoiceAnnouncer(this);
            announcer.play(name, useBt, startMusic); // la musica arranca justo cuando termina el saludo
        } catch (RuntimeException e) {
            Log.w(TAG, "no se pudo reproducir el saludo", e);
            startMusic.run();
        }
    }

    void onDriverChosen(String name) {
        int idx = prefs.driverIndexForName(name);
        if (idx >= 0) {
            onDriverChosen(idx);
            return;
        }
        prefs.setDriver(name);
        boolean useBt = LauncherPrefs.SRC_BT.equals(prefs.lastSource());
        final Runnable startMusic = () -> nowPlaying.autoplay(useBt);
        try {
            if (announcer != null) announcer.stop();
            announcer = new VoiceAnnouncer(this);
            announcer.play(name, useBt, startMusic);
        } catch (RuntimeException e) {
            Log.w(TAG, "no se pudo reproducir el saludo", e);
            startMusic.run();
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ---------- Reloj, clima y musica ----------

    private void updateClock() {
        Calendar c = Calendar.getInstance();
        clock.setText(String.format(Locale.US, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)));
        date.setText(DIAS[c.get(Calendar.DAY_OF_WEEK) - 1] + ", " + c.get(Calendar.DAY_OF_MONTH) + " "
                + MESES[c.get(Calendar.MONTH)] + " " + c.get(Calendar.YEAR));
        if (overlay != null) overlay.setClock(clock.getText(), date.getText());
        // Modo por hora (y automatico sin senal de luces): cambia solo al llegar a las 6:00 / 18:00.
        String tm = prefs.themeMode();
        boolean byClock = LauncherPrefs.THEME_CLOCK.equals(tm)
                || LauncherPrefs.THEME_AUTO.equals(tm);
        if (byClock && (clockIsNight() || (lights != null && Boolean.TRUE.equals(lights.lightsOn()))) != currentNight) applyTheme();
    }

    private void showWeather(Weather w) {
        if (w == null) return;
        if (overlay != null) overlay.setWeather(w);
        prefs.addRouteCity(w.city); // ruta del mes para el reporte (ignora repetidas)
        city.setText(w.city.isEmpty() ? "" : w.city.toUpperCase(Locale.getDefault()) + ",\n" + PAIS);
        temp.setText(w.temp + "°C " + w.description());
        wxIcon.setImageResource(w.iconVector());
        // Proximas 5 horas: hora, mini icono y temperatura
        for (int i = 0; i < 5; i++) {
            boolean has = i < w.fcCount;
            int vis = has ? View.VISIBLE : View.INVISIBLE;
            fcHour[i].setVisibility(vis);
            fcIcon[i].setVisibility(vis);
            fcTemp[i].setVisibility(vis);
            if (has) {
                fcHour[i].setText(w.fcHour[i]);
                fcIcon[i].setImageResource(w.forecastIcon(i));
                fcTemp[i].setText(w.fcTemp[i] + "°C");
            }
        }
    }

    private void fetchWeather(boolean force) {
        long now = SystemClock.elapsedRealtime();
        if (!force && !Weather.needsSync(this)) return;
        if (!force && lastWeatherFetch != 0 && now - lastWeatherFetch < 30_000L) return;
        lastWeatherFetch = now;
        Weather.fetch(this, w -> runOnUiThread(() -> showWeather(w)));
    }

    @Override
    public void onNowPlayingChanged() {
        runOnUiThread(this::updateMusic);
    }

    private void updateMusic() {
        NowPlaying.Source s = nowPlaying.current();
        NowPlaying.Track t = s == null ? null : nowPlaying.track(s);
        String rawTitle = (t == null || t.title == null) ? "" : t.title.trim();
        boolean empty = rawTitle.isEmpty() || rawTitle.equalsIgnoreCase("Not Provided");
        song.setText(empty ? "Nada sonando" : rawTitle);
        artist.setText(empty
                ? (listenerEnabled() ? "Toca para abrir la música" : "Toca: falta acceso a notificaciones")
                : t.artist);
        if (t != null && t.art != null) {
            cover.clearColorFilter();
            cover.setImageBitmap(t.art);
        } else {
            cover.setImageResource(R.drawable.ic_music);
            cover.setColorFilter(currentNight ? 0xFFFFFFFF : 0xFF1B2340);
        }
        boolean playing = s != null && nowPlaying.isPlaying(s);
        btnPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        wave.setPlaying(playing);
        if (overlay != null) {
            overlay.setMusic(song.getText(), artist.getText(), t != null ? t.art : null, playing);
        }
        updateProgress();
    }

    private static String mmss(long ms) {
        long s = Math.max(0, ms) / 1000;
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    /** Onda de progreso y tiempos (transcurrido a la izquierda, restante a la derecha). */
    private void updateProgress() {
        wave.setCanSeek(nowPlaying.canSeek());
        long pos = nowPlaying.positionMs();
        long dur = nowPlaying.durationMs();
        if (pos >= 0 && dur > 0) {
            wave.setSeekable(true);
            wave.setProgress(Math.min(1f, pos / (float) dur));
            tElapsed.setText(mmss(pos));
            tRemaining.setText("-" + mmss(dur - pos));
        } else if (pos >= 0) { // se conoce el tiempo transcurrido pero la fuente aun no informa la duracion
            wave.setSeekable(false);
            wave.setProgress(0f);
            tElapsed.setText(mmss(pos));
            tRemaining.setText("--:--");
        } else {
            wave.setSeekable(false);
            wave.setProgress(0f);
            tElapsed.setText("--:--");
            tRemaining.setText("--:--");
        }
        if (overlay != null) {
            float frac = pos >= 0 && dur > 0 ? Math.min(1f, pos / (float) dur) : 0f;
            overlay.setProgress(frac, tElapsed.getText(), tRemaining.getText());
        }
    }

    // ---------- Velocimetro, combustible, odometro ----------

    private boolean touchInMediaZone;
    private boolean mediaSwiped;
    private float mediaDownX;
    private float mediaDownY;

    private static boolean isViewHit(View v, float rawX, float rawY) {
        if (v == null || v.getVisibility() != View.VISIBLE || v.getWidth() <= 0 || v.getHeight() <= 0) {
            return false;
        }
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        return rawX >= loc[0] && rawX <= loc[0] + v.getWidth()
                && rawY >= loc[1] && rawY <= loc[1] + v.getHeight();
    }

    /**
     * Deslizar horizontalmente sobre el reproductor (en cualquiera de los temas): siguiente / anterior cancion.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        float density = getResources().getDisplayMetrics().density;

        if (action == MotionEvent.ACTION_DOWN) {
            touchInMediaZone = false;
            mediaSwiped = false;
            View mZone = (overlay != null && overlay.mediaSwipeView() != null)
                    ? overlay.mediaSwipeView() : playerTouch;
            View wZone = (overlay != null) ? overlay.mediaWaveView() : wave;
            if (isViewHit(mZone, ev.getRawX(), ev.getRawY())) {
                boolean onSeekableWave = wZone != null && nowPlaying != null && nowPlaying.canSeek()
                        && isViewHit(wZone, ev.getRawX(), ev.getRawY());
                if (!onSeekableWave) {
                    touchInMediaZone = true;
                    mediaDownX = ev.getRawX();
                    mediaDownY = ev.getRawY();
                }
            }
        } else if (action == MotionEvent.ACTION_MOVE && touchInMediaZone && !mediaSwiped) {
            float dx = ev.getRawX() - mediaDownX;
            float dy = ev.getRawY() - mediaDownY;
            if (Math.abs(dx) > 48 * density && Math.abs(dx) > 1.35f * Math.abs(dy)) {
                mediaSwiped = true;
                nowPlayingControl(dx < 0 ? 2 : 0);
                MotionEvent cancel = MotionEvent.obtain(ev);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                return true;
            }
        } else if (mediaSwiped && (action == MotionEvent.ACTION_MOVE
                || action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
            if (action != MotionEvent.ACTION_MOVE) {
                touchInMediaZone = false;
                mediaSwiped = false;
            }
            return true;
        }

        boolean handled = super.dispatchTouchEvent(ev);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            touchInMediaZone = false;
            mediaSwiped = false;
        }
        return handled;
    }

    private void setSpeed(int kmhValue) {
        if (kmhValue == lastSpeed) return;
        lastSpeed = kmhValue;
        speed.setText(String.valueOf(kmhValue));
        if (overlay != null) overlay.setSpeed(kmhValue);
        float f = Math.min(Math.max(kmhValue, 0f), MAX_SPEED_KMH) / MAX_SPEED_KMH;
        needle.animate().rotation(NEEDLE_MIN_DEG + f * (NEEDLE_MAX_DEG - NEEDLE_MIN_DEG)).setDuration(250).start();
    }

    private static String one(float v) {
        return String.format(Locale.US, "%.1f", v);
    }

    void updateFuel() {
        float l = prefs.liters();
        fuelBar.setLevel(l, prefs.tankCapacity());
        fuelLiters.setText(one(l) + " L");
        updateFuelColor(currentNight);
        if (overlay != null) overlay.refresh();
    }

    /** TRIP: etiqueta (13sp) y valor (20sp, negrita) en dos lineas; el texto completo es el boton de reinicio. */
    private void updateTrip() {
        SpannableStringBuilder tb = new SpannableStringBuilder("TRIP\n" + one(prefs.trip()) + " km");
        tb.setSpan(new RelativeSizeSpan(TRIP_LABEL_SP / TRIP_VALUE_SP), 0, 4, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        trip.setText(tb);
        fitTexts();
        if (overlay != null) overlay.refresh();
    }

    /** Odometro y aviso de aceite (bajo el TRIP) cuando faltan 1000 km o menos. */
    private void updateOdo() {
        SpannableStringBuilder ob = new SpannableStringBuilder("ODÓMETRO\n" + Odometer.currentKm(this) + " km");
        ob.setSpan(new RelativeSizeSpan(ODO_LABEL_SP / ODO_VALUE_SP), 0, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        odo.setText(ob);
        fitTexts();
        int remaining = Odometer.remainingKm(this);
        if (remaining <= LauncherPrefs.OIL_WARN_KM) {
            oilAlert.setText(remaining >= 0
                    ? "⚠ Cambio de aceite en " + remaining + " km"
                    : "⚠ Aceite vencido hace " + (-remaining) + " km");
            oilAlert.setVisibility(View.VISIBLE);
        } else {
            oilAlert.setVisibility(View.GONE);
        }
        if (overlay != null) overlay.refresh();
    }

    /** Aplica al trip y al combustible lo que el servicio Odometer sumo desde la ultima revision. */
    private void feedDistance() {
        float gps = Odometer.prefs(this).getFloat("gps_km", 0f);
        float seen = prefs.seenGps();
        if (seen < 0f || gps < seen - 0.001f) {
            // Primera vez, o el usuario recalibro el odometro (gps_km vuelve a 0).
            prefs.setSeenGps(gps);
        } else if (gps > seen) {
            float km = gps - seen;
            prefs.setSeenGps(gps);
            prefs.setTrip(prefs.trip() + km);
            prefs.addDistance(km, prefs.driver()); // km del mes, por conductor (reporte mensual)
            prefs.setLiters(Math.max(0f, prefs.liters() - km / prefs.kmPerLiter()));
            updateTrip();
            updateFuel();
        }
        updateOdo();
    }

    // Llamados por los dialogos

    float liters() {
        return prefs.liters();
    }

    void addFuel(float litersAdded, float price, float dollars) {
        float newTotal = Math.min(prefs.tankCapacity(), prefs.liters() + litersAdded);
        addFuel(litersAdded, price, dollars, newTotal >= prefs.tankCapacity() * 0.90f);
    }

    void addFuel(float litersAdded, float price, float dollars, boolean fullTank) {
        float newTotal = Math.min(prefs.tankCapacity(), prefs.liters() + litersAdded);
        prefs.setLiters(newTotal);
        prefs.setPrice(price);
        FuelIntelligence.recordFillAndLearn(this, prefs, dollars, litersAdded, Odometer.currentKm(this), fullTank);
        updateFuel();
    }

    void setFuelLevel(float liters) {
        float clamped = Math.max(0f, Math.min(prefs.tankCapacity(), liters));
        prefs.setLiters(clamped);
        updateFuel();
    }

    void onOdometerEdited() {
        prefs.setSeenGps(0f); // setCurrentKm deja gps_km en 0
        updateOdo();
    }

    void resetTrip() {
        prefs.setTrip(0f);
        updateTrip();
    }

    // ---------- GPS ----------

    private void startLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
            Location last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (last != null) miniMap.onLocation(last);
        } catch (Exception e) {
            Log.w(TAG, "no GPS", e);
        }
    }

    private int prevValidSpeed = -1;
    private int pendingHighSpeed = -1;

    @Override
    public void onLocationChanged(Location l) {
        lastFixAt = SystemClock.elapsedRealtime();
        boolean goodFix = !l.hasAccuracy() || l.getAccuracy() <= 25f;
        if (goodFix) Weather.saveLocation(this, l.getLatitude(), l.getLongitude());

        float kmhF = SpeedVolume.speedKmh(l, prevFix);
        prevFix = l;
        int v = Math.round(kmhF);
        setSpeed(v < 3 ? 0 : v);
        if (goodFix && v >= 3 && v <= 145) {
            boolean plausible = prevValidSpeed < 0 || Math.abs(v - prevValidSpeed) <= 25;
            if (plausible) {
                spdSum += v;
                spdN++;
                // Exige 2 muestras consecutivas para registrar un nuevo pico maximo en el reporte
                if (pendingHighSpeed >= 0 && v >= pendingHighSpeed) {
                    spdMax = Math.max(spdMax, pendingHighSpeed);
                }
                pendingHighSpeed = v;
                prevValidSpeed = v;
            }
        } else if (v < 3) {
            prevValidSpeed = 0;
            pendingHighSpeed = -1;
        }
        SpeedVolume.get(this).onSpeed(v < 3 ? 0f : kmhF);
        TripHistoryStore.onLocation(this, l, v < 3 ? 0f : kmhF);
        miniMap.onLocation(l);
        if (overlay != null) overlay.onLocation(l);
    }

    /** Vuelca las muestras de velocidad acumuladas a las estadisticas del mes. */
    private void flushSpeedStats() {
        if (spdN == 0) return;
        prefs.addSpeedStats(spdSum, spdN, spdMax);
        spdSum = 0f;
        spdN = 0;
        spdMax = 0f;
    }

    // ---------- SCV: volumen automatico por velocidad ----------

    /** Lo llama Ajustes al desactivar el SCV: devuelve el volumen si estaba subido. */
    void onScvChanged() {
        SpeedVolume.get(this).onSettingChanged();
    }

    // ---------- Voltaje de bateria ----------

    /** Muestra el voltaje junto al velocimetro solo si ISystem dio un valor valido (10.0-16.0 V). */
    private void updateVoltage() {
        if (lights == null) return;
        lights.refreshVoltage();
        Float v = lights.voltage();
        if (v == null) {
            volt.setVisibility(View.GONE);
        } else {
            volt.setText(String.format(Locale.US, "%.1f V", v));
            volt.setVisibility(View.VISIBLE);
        }
    }

    public void onStatusChanged(String p, int s, Bundle b) { }
    public void onProviderEnabled(String p) { }
    public void onProviderDisabled(String p) { }

    // ---------- Ciclo de vida ----------

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            tickCount++;
            updateProgress();
            if (tickCount % 2 == 0) updateClock();
            feedDistance(); // odometro y trip al ritmo del tick (500 ms), sin retraso visible
            if (tickCount % 4 == 0) {
                if (SystemClock.elapsedRealtime() - lastFixAt > FIX_STALE_MS) { // sin senal: 0
                    setSpeed(0);
                    SpeedVolume.get(WebHomeActivity.this).onSpeed(0f);
                }
                fetchWeather(false);
            }
            if (tickCount % 20 == 0) {
                flushSpeedStats();
                updateVoltage();
            }
            if (tickCount % 240 == 0) {
                applyTheme(); // cada ~2 min: cambia la variante del auto al cambiar la fecha
                MonthlyReportExporter.autoExportPreviousMonth(WebHomeActivity.this, prefs);
            }
            handler.postDelayed(this, TICK_MS);
        }
    };

    private void requestMissingPermissions() {
        // Ubicacion (minimapa/velocidad) y almacenamiento (ecuador.map offline)
        List<String> missing = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
        if (themeCfg.isRetro() && needsAudioPermission()) {
            audioAsked = true;
            missing.add(Manifest.permission.RECORD_AUDIO);
        }
        if (!missing.isEmpty()) requestPermissions(missing.toArray(new String[0]), REQ_LOCATION);
    }

    @Override
    protected void onResume() {
        super.onResume();
        FullscreenHelper.apply(this);
        nowPlaying.addListener(this);
        resumed = true;
        if (pendingPromptAt != 0 && SystemClock.elapsedRealtime() - pendingPromptAt < 120_000) {
            showDriverPrompt();
        }
        pendingPromptAt = 0;
        updateMusic();
        showWeather(Weather.cached(this));
        miniMap.onResume();
        updateNavBadge();
        applyTheme();
        if (banner == null) banner = new Banner(this);
        banner.refresh();
        updateOdo();
        VoiceAutoDownloader.ensureIfNeeded(this, false);
        MaintenanceReminder.checkAndNotify(this, false);
        if (prefs.tutorialDone()) requestMissingPermissions(); // en la primera apertura, al cerrar el tutorial
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            startLocation();
        }
        handler.post(tick);
        TopStatusBar.attachHost(this);
        MediaListener.rebindIfNeeded(this);
        if (overlay != null) overlay.setActive(true);
        syncThemeWindow();
        syncAlarmWidget();
        if (alarmWidget != null) alarmWidget.attach();
        if (root instanceof ViewGroup) {
            ViewGroup rg = (ViewGroup) root;
            if (notifBanner == null) notifBanner = new NotificationBanner(this);
            if (notifBanner.getParent() != rg) {
                detachFromParent(notifBanner);
                rg.addView(notifBanner);
            }
            notifBanner.attach();
            if (callBanner == null) callBanner = new IncomingCallBanner(this);
            if (callBanner.getParent() != rg) {
                detachFromParent(callBanner);
                rg.addView(callBanner);
            }
            SppRemoteService.setCallStateListener((st, num, nm) -> {
                if (callBanner != null) callBanner.onCallState(st, num, nm);
            });
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        nowPlaying.removeListener(this);
        resumed = false;
        TopStatusBar.detachHost(this);
        SppRemoteService.setCallStateListener(null);
        hideAllEmbeddedWindows();
        if (overlay != null) overlay.setActive(false);
        if (alarmWidget != null) alarmWidget.detach();
        if (notifBanner != null) notifBanner.detach();
        flushSpeedStats();
        miniMap.onPause();
        handler.removeCallbacks(tick);
        lm.removeUpdates(this);
    }

    @Override
    protected void onActivityResult(int reqCode, int resCode, Intent data) {
        super.onActivityResult(reqCode, resCode, data);
        if (reqCode == REQ_PICK_CAR_PHOTO && resCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            final Runnable cb = pendingCarPhotoCallback;
            pendingCarPhotoCallback = null;
            new Thread(() -> {
                boolean ok = saveCustomCarImage(uri);
                runOnUiThread(() -> {
                    if (ok) {
                        prefs.setUseCustomCarPhoto(true);
                        refreshCar();
                        toast("Imagen personalizada aplicada");
                        if (cb != null) cb.run();
                    } else {
                        toast("No se pudo cargar esa imagen");
                    }
                });
            }, "CarPhotoImport").start();
        } else if (reqCode == REQ_PICK_CAR_PHOTO) {
            pendingCarPhotoCallback = null;
        }
    }

    private boolean saveCustomCarImage(Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) return false;
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false;
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= 1280) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) return false;
                bmp = BitmapFactory.decodeStream(in, null, opts);
            }
            if (bmp == null) return false;
            File out = LauncherPrefs.customCarPhotoFile(this);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 95, fos);
            }
            bmp.recycle();
            return out.isFile() && out.length() > 0;
        } catch (Throwable t) {
            Log.w(TAG, "Error guardando foto personalizada del auto", t);
            return false;
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        for (int i = 0; i < perms.length && i < results.length; i++) {
            if (results[i] != PackageManager.PERMISSION_GRANTED) continue;
            if (Manifest.permission.RECORD_AUDIO.equals(perms[i])) {
                if (overlay != null) overlay.setActive(resumed); // reintenta arrancar el Visualizer
            } else if (Manifest.permission.ACCESS_FINE_LOCATION.equals(perms[i])) {
                startLocation();
                fetchWeather(true);
                startService(new Intent(this, Odometer.class)); // el servicio registra el GPS (odometro y SCV)
            } else if (Manifest.permission.READ_EXTERNAL_STORAGE.equals(perms[i])
                    || Manifest.permission.WRITE_EXTERNAL_STORAGE.equals(perms[i])) {
                miniMap.reloadSource(); // ya se puede leer /sdcard/osmdroid/ecuador.map
                MonthlyReportExporter.autoExportPreviousMonth(this, prefs);
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        try {
            unregisterReceiver(screenOnReceiver);
        } catch (RuntimeException ignored) {
            // ya estaba desregistrado
        }
        if (announcer != null) {
            announcer.stop();
            announcer = null;
        }
        if (lights != null) lights.stop();
        if (themeWindow != null) {
            themeWindow.destroy();
            themeWindow = null;
        }
        if (miniMap != null) miniMap.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) FullscreenHelper.apply(this);
    }

    @Override
    public void onBackPressed() {
        // Pantalla de inicio: no hay a donde volver.
    }
}
