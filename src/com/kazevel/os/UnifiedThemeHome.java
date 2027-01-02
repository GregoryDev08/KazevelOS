package com.kazevel.os;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Color;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Motor unificado de presentacion para los 17 temas independientes de primer nivel de Kazevel OS.
 * Garantiza en TODOS los temas:
 *  - Modo Oscuro y Modo Claro REALES (ThemeTokens + fondos WebP calibrados).
 *  - Barra superior Liquid Glass unica (sin relojes duplicados en tarjetas laterales).
 *  - Dock inferior unificado con ABRIR / CERRAR estrictamente opcional.
 *  - Mapa nativo Kazevel OS en vivo en cada tarjeta/minimapa.
 *  - Materialidad real por tema (carbono 3K, metal mecanizado, aluminio anodizado, perla mate, AMOLED).
 *  - Acceso visible al Modo Racing en todos los temas deportivos/audio/carretera/Tesla.
 *  - Cero flores de cerezo y cero acentos rosados.
 */
final class UnifiedThemeHome extends FrameLayout implements ThemeOverlay {

    private static final int VERTICAL = LinearLayout.VERTICAL;
    private static final int HORIZONTAL = LinearLayout.HORIZONTAL;

    private final WebHomeActivity host;
    private final String styleId;
    private final MiniMap miniMap;
    private final FrameLayout mapContainer;
    private final ImageView mapArrow;

    private ThemeTokens tokens;
    private boolean lastNight;
    private String lastCarKey = "";
    private int topInsetPx = 0;

    private final ImageView bgView;
    private final LinearLayout mainWrap;
    private final UnifiedDockBar dockBar;
    private LinearLayout contentArea;

    // Vistas dinamicas enlazadas por layout
    private SpeedometerView speedView;
    private HighwayRoadView roadView;
    private SpectrumView spectrumView;
    private WaveformProgressView waveView;
    private InlineVideoView inlineVideo;
    private FrameLayout mapSlotHost;
    private ImageView carView;
    private ImageView coverView;
    private TextView tvSong, tvArtist, tvElapsed, tvRemaining, tvPlay;
    private TextView tvStateDate, tvWeather, tvOdo, tvTrip, tvFuel, tvAmpStatus, tvVolVal;
    private TextView tvHeading, tvAlt, tvSpeedBig;
    private ImageView ivAmpDome;
    private View mediaSwipeBox;
    private boolean videoModeActive = false;
    private boolean active = true;
    private boolean ampOn = true;
    private int lastSpeedKmh = 0;

    UnifiedThemeHome(WebHomeActivity host, String styleId,
                     MiniMap miniMap, FrameLayout mapContainer, ImageView mapArrow) {
        super(host);
        this.host = host;
        this.styleId = ThemeConfig.normalizeStyleId(styleId, "", "", "");
        this.miniMap = miniMap;
        this.mapContainer = mapContainer;
        this.mapArrow = mapArrow;

        bgView = new ImageView(host);
        bgView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(bgView, new LayoutParams(-1, -1));

        mainWrap = new LinearLayout(host);
        mainWrap.setOrientation(LinearLayout.VERTICAL);
        addView(mainWrap, new LayoutParams(-1, -1));

        contentArea = new LinearLayout(host);
        contentArea.setOrientation(LinearLayout.HORIZONTAL);
        contentArea.setPadding(px(12), px(6), px(12), px(6));
        mainWrap.addView(contentArea, new LinearLayout.LayoutParams(-1, 0, 1f));

        dockBar = new UnifiedDockBar(host);
        mainWrap.addView(dockBar, new LinearLayout.LayoutParams(-1, px(58)));

        rebuildForCurrentMode();
    }

    void setContentTopInset(int px) {
        if (this.topInsetPx == px) return;
        this.topInsetPx = px;
        mainWrap.setPadding(0, px, 0, 0);
    }

    private void rebuildForCurrentMode() {
        LauncherPrefs prefs = host.prefs;
        boolean night = ThemeTokens.resolveNight(prefs, host.isCarLightsOn());
        lastNight = night;
        tokens = ThemeTokens.forStyle(styleId, night);
        setBackgroundColor(tokens.bgBase);

        // Limpiar referencias previas sin destruir el mapContainer prestado
        detachMapFromParent();
        if (inlineVideo != null) {
            inlineVideo.pauseAndHide();
            inlineVideo = null;
        }
        speedView = null;
        roadView = null;
        spectrumView = null;
        waveView = null;
        mapSlotHost = null;
        carView = null;
        coverView = null;
        tvSong = tvArtist = tvElapsed = tvRemaining = tvPlay = null;
        tvStateDate = tvWeather = tvOdo = tvTrip = tvFuel = tvAmpStatus = tvVolVal = null;
        tvHeading = tvAlt = tvSpeedBig = null;
        ivAmpDome = null;
        mediaSwipeBox = null;
        contentArea.removeAllViews();

        // Cargar fondo limpio WebP (Dark / Light) o textura real de fibra de carbono
        loadBackground();

        // Construir layout especifico para el tema independiente
        if (isHighwayTheme()) {
            buildHighwayLayout();
        } else if (ThemeConfig.STYLE_TESLA_ROAD.equals(styleId)) {
            buildTeslaRoadLayout();
        } else if (isAudioTheme()) {
            buildAudioConsoleLayout();
        } else if (ThemeConfig.STYLE_SPLIT.equals(styleId)) {
            buildSplitDriveLayout();
        } else if (ThemeConfig.STYLE_BENTO_MAP.equals(styleId) || ThemeConfig.STYLE_CLEAN_LIGHT.equals(styleId)) {
            buildThreeModuleLayout();
        } else if (ThemeConfig.STYLE_LUXURY.equals(styleId)) {
            buildLuxuryLayout();
        } else if (ThemeConfig.STYLE_CYBER.equals(styleId)) {
            buildCyberHudLayout();
        } else if (ThemeConfig.STYLE_OVERLAND.equals(styleId)) {
            buildOverlandLayout();
        } else if (ThemeConfig.STYLE_JDM.equals(styleId)) {
            buildJdmLayout();
        } else if (ThemeConfig.STYLE_BENTO.equals(styleId)) {
            buildBentoAmoledLayout();
        } else {
            buildKazevelOsClassicLayout();
        }

        dockBar.applyTokens(tokens, prefs);
        mainWrap.setPadding(0, topInsetPx, 0, 0);
        if (miniMap != null) miniMap.setNight(night || isForceDarkMap());
        lastCarKey = "";
        updateCarBitmap();
        updateDynamicReadouts();
        setSpeed(lastSpeedKmh);
    }

    private boolean isHighwayTheme() {
        return ThemeConfig.STYLE_HIGHWAY_EV_DARK.equals(styleId)
                || ThemeConfig.STYLE_HIGHWAY_SYNTHWAVE.equals(styleId)
                || ThemeConfig.STYLE_HIGHWAY_DAY_PEARL.equals(styleId);
    }

    private boolean isAudioTheme() {
        return ThemeConfig.STYLE_CAR_AUDIO.equals(styleId)
                || ThemeConfig.STYLE_SOUND_STAGE.equals(styleId)
                || ThemeConfig.STYLE_OPEN_SHOW.equals(styleId)
                || ThemeConfig.STYLE_SPL_CARBON.equals(styleId);
    }

    private boolean isForceDarkMap() {
        return ThemeConfig.STYLE_SPLIT.equals(styleId)
                || ThemeConfig.STYLE_CYBER.equals(styleId)
                || ThemeConfig.STYLE_BENTO.equals(styleId)
                || ThemeConfig.STYLE_OVERLAND.equals(styleId)
                || ThemeConfig.STYLE_JDM.equals(styleId);
    }

    private void loadBackground() {
        if (isHighwayTheme()) {
            bgView.setImageDrawable(null);
            bgView.setVisibility(GONE);
            return;
        }
        bgView.setVisibility(VISIBLE);
        if (ThemeConfig.STYLE_SPL_CARBON.equals(styleId) && tokens.night) {
            Bitmap cf = ThemeAssets.load(host, "tex_carbon_3k.webp");
            if (cf != null) {
                BitmapShader shader = new BitmapShader(cf, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
                android.graphics.drawable.ShapeDrawable sd = new android.graphics.drawable.ShapeDrawable();
                sd.getPaint().setShader(shader);
                bgView.setImageDrawable(sd);
                return;
            }
        }
        String asset = tokens.bgAsset();
        if (asset == null || asset.isEmpty()) {
            bgView.setImageDrawable(null);
            return;
        }
        int reqW = Math.max(640, getResources().getDisplayMetrics().widthPixels);
        int reqH = Math.max(360, getResources().getDisplayMetrics().heightPixels);
        Bitmap bmp = ThemeAssets.loadScaled(host, asset, reqW, reqH);
        if (bmp != null) bgView.setImageBitmap(bmp);
        else bgView.setImageDrawable(null);
    }

    // ---------- 1. Kazevel OS (Principal, rediseñado sin tarjetas horneadas) ----------
    private void buildKazevelOsClassicLayout() {
        LinearLayout leftCol = col(0.30f, 8);
        leftCol.addView(buildMapCard(0.62f, false));
        leftCol.addView(buildMediaCard(0.38f, false, false));

        LinearLayout centerCol = col(0.40f, 8);
        LinearLayout carCard = makeCard(VERTICAL, 12);
        LinearLayout topInfo = row();
        tvStateDate = mkTxt("", 11f, true, tokens.textSecondary);
        tvWeather = mkTxt("", 12f, true, tokens.textPrimary);
        topInfo.addView(tvStateDate, new LinearLayout.LayoutParams(0, -2, 1f));
        topInfo.addView(tvWeather);
        carCard.addView(topInfo);

        carView = new ImageView(host);
        carView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        carView.setOnClickListener(v -> GarageDialog.show(host));
        carCard.addView(carView, new LinearLayout.LayoutParams(-1, 0, 1f));

        if (host.prefs.racingButtonEnabled()) {
            carCard.addView(makeRacingButton(), centerBtnLp());
        }
        centerCol.addView(carCard, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout rightCol = col(0.30f, 0);
        rightCol.addView(buildSpeedCard(SpeedometerView.Style.DIAL, 0.62f, false));
        rightCol.addView(buildTelemetryCard(0.38f));

        contentArea.addView(leftCol);
        contentArea.addView(centerCol);
        contentArea.addView(rightCol);
    }

    // ---------- 2. Luxury OEM Minimalist ----------
    private void buildLuxuryLayout() {
        LinearLayout leftCol = col(0.54f, 10);
        LinearLayout hero = makeCard(VERTICAL, 12);
        LinearLayout top = row();
        top.addView(mkTxt("ESTADO · " + host.prefs.vehicleName(), 11.5f, true, tokens.textSecondary),
                new LinearLayout.LayoutParams(0, -2, 1f));
        tvWeather = mkTxt("", 12f, true, tokens.textPrimary);
        top.addView(tvWeather);
        hero.addView(top);

        LinearLayout mid = row();
        speedView = makeSpeedometer(SpeedometerView.Style.GRADIENT, false);
        mid.addView(speedView, new LinearLayout.LayoutParams(0, -1, 0.36f));
        carView = new ImageView(host);
        carView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        carView.setOnClickListener(v -> GarageDialog.show(host));
        mid.addView(carView, new LinearLayout.LayoutParams(0, -1, 0.64f));
        hero.addView(mid, new LinearLayout.LayoutParams(-1, 0, 1f));
        leftCol.addView(hero, new LinearLayout.LayoutParams(-1, 0, 0.62f));

        LinearLayout navStrip = buildMapCard(0.38f, false);
        leftCol.addView(navStrip);

        LinearLayout rightCol = col(0.46f, 0);
        rightCol.addView(buildTelemetryCard(0.40f));
        rightCol.addView(buildMediaCard(0.60f, true, false));

        contentArea.addView(leftCol);
        contentArea.addView(rightCol);
    }

    // ---------- 3. Split Drive 70/30 ----------
    private void buildSplitDriveLayout() {
        LinearLayout leftCol = col(0.66f, 10);
        leftCol.addView(buildMapCard(1.0f, true));
        LinearLayout rightCol = col(0.34f, 0);
        rightCol.addView(buildSpeedCard(SpeedometerView.Style.DIGITAL, 0.34f, false));
        rightCol.addView(buildMediaCard(0.66f, true, false));
        contentArea.addView(leftCol);
        contentArea.addView(rightCol);
    }

    // ---------- 4. Cyber Motorsport HUD ----------
    private void buildCyberHudLayout() {
        LinearLayout outer = new LinearLayout(host);
        outer.setOrientation(VERTICAL);
        outer.setLayoutParams(new LinearLayout.LayoutParams(-1, -1));

        // Barra LED superior de velocidad
        LinearLayout barCard = makeCard(HORIZONTAL, 6);
        barCard.setGravity(Gravity.CENTER_VERTICAL);
        speedView = makeSpeedometer(SpeedometerView.Style.BAR, true);
        barCard.addView(speedView, new LinearLayout.LayoutParams(0, px(54), 1f));
        barCard.addView(makeRacingButton(), wrapEnd(8));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, px(68));
        blp.bottomMargin = px(8);
        outer.addView(barCard, blp);

        LinearLayout mid = row();
        LinearLayout leftStats = col(0.24f, 8);
        leftStats.addView(buildTelemetryCard(1.0f));

        LinearLayout centerCar = col(0.44f, 8);
        LinearLayout cCard = makeCard(VERTICAL, 10);
        cCard.setGravity(Gravity.CENTER);
        tvSpeedBig = mkTxt("0", 42f, true, tokens.textPrimary);
        tvSpeedBig.setGravity(Gravity.CENTER);
        cCard.addView(tvSpeedBig);
        carView = new ImageView(host);
        carView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        carView.setOnClickListener(v -> GarageDialog.show(host));
        cCard.addView(carView, new LinearLayout.LayoutParams(-1, 0, 1f));
        centerCar.addView(cCard, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout rightCol = col(0.32f, 0);
        rightCol.addView(buildMapCard(0.55f, false));
        rightCol.addView(buildMediaCard(0.45f, false, false));

        mid.addView(leftStats);
        mid.addView(centerCar);
        mid.addView(rightCol);
        outer.addView(mid, new LinearLayout.LayoutParams(-1, 0, 1f));
        contentArea.addView(outer);
    }

    // ---------- 5. Bento AMOLED Pure Black ----------
    private void buildBentoAmoledLayout() {
        LinearLayout left = col(0.34f, 8);
        left.addView(buildMediaCard(1.0f, true, false));
        LinearLayout mid = col(0.32f, 8);
        mid.addView(buildSpeedCard(SpeedometerView.Style.GRADIENT, 0.56f, false));
        mid.addView(buildTelemetryCard(0.44f));
        LinearLayout right = col(0.34f, 0);
        right.addView(buildMapCard(0.62f, false));
        LinearLayout wxCard = makeCard(VERTICAL, 12);
        tvWeather = mkTxt("", 15f, true, tokens.textPrimary);
        tvStateDate = mkTxt("", 11.5f, false, tokens.textSecondary);
        wxCard.addView(tvWeather);
        wxCard.addView(tvStateDate);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, 0, 0.38f);
        wlp.topMargin = px(8);
        right.addView(wxCard, wlp);
        contentArea.addView(left);
        contentArea.addView(mid);
        contentArea.addView(right);
    }

    // ---------- 6. Overland Tactical 4x4 ----------
    private void buildOverlandLayout() {
        LinearLayout outer = new LinearLayout(host);
        outer.setOrientation(VERTICAL);
        outer.setLayoutParams(new LinearLayout.LayoutParams(-1, -1));

        LinearLayout topBar = makeCard(HORIZONTAL, 8);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        tvAlt = mkTxt("ALT: -- m", 12.5f, true, tokens.accent);
        tvHeading = mkTxt("RUMBO: --", 12.5f, true, tokens.textPrimary);
        tvStateDate = mkTxt("", 11.5f, false, tokens.textSecondary);
        topBar.addView(tvAlt, new LinearLayout.LayoutParams(0, -2, 1f));
        topBar.addView(tvHeading, new LinearLayout.LayoutParams(0, -2, 1f));
        topBar.addView(tvStateDate);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, px(44));
        tlp.bottomMargin = px(8);
        outer.addView(topBar, tlp);

        LinearLayout body = row();
        LinearLayout left = col(0.46f, 8);
        LinearLayout carBox = makeCard(VERTICAL, 10);
        carView = new ImageView(host);
        carView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        carView.setOnClickListener(v -> GarageDialog.show(host));
        carBox.addView(carView, new LinearLayout.LayoutParams(-1, 0, 1f));
        left.addView(carBox, new LinearLayout.LayoutParams(-1, 0, 0.60f));
        left.addView(buildTelemetryCard(0.40f));

        LinearLayout right = col(0.54f, 0);
        right.addView(buildMapCard(0.60f, false));
        right.addView(buildMediaCard(0.40f, false, false));

        body.addView(left);
        body.addView(right);
        outer.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        contentArea.addView(outer);
    }

    // ---------- 7. JDM Midnight Street (sin flores ni rosa) ----------
    private void buildJdmLayout() {
        LinearLayout left = col(0.27f, 8);
        LinearLayout carBox = makeCard(VERTICAL, 10);
        carBox.addView(mkTxt(host.prefs.vehicleName(), 12.5f, true, tokens.accent));
        carView = new ImageView(host);
        carView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        carView.setOnClickListener(v -> GarageDialog.show(host));
        carBox.addView(carView, new LinearLayout.LayoutParams(-1, 0, 1f));
        carBox.addView(makeRacingButton(), centerBtnLp());
        left.addView(carBox, new LinearLayout.LayoutParams(-1, 0, 0.64f));
        left.addView(buildTelemetryCard(0.36f));

        LinearLayout mid = col(0.41f, 8);
        LinearLayout gaugeCard = makeCard(VERTICAL, 10);
        gaugeCard.setGravity(Gravity.CENTER);
        speedView = makeSpeedometer(SpeedometerView.Style.NEEDLE, false);
        gaugeCard.addView(speedView, new LinearLayout.LayoutParams(-1, 0, 1f));
        mid.addView(gaugeCard, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout right = col(0.32f, 0);
        right.addView(buildMapCard(0.54f, false));
        right.addView(buildMediaCard(0.46f, false, false));

        contentArea.addView(left);
        contentArea.addView(mid);
        contentArea.addView(right);
    }

    // ---------- 8 & 10. Bento Map / Clean Light (3 modulos con Mapa/Video/OBD) ----------
    private void buildThreeModuleLayout() {
        boolean isClean = ThemeConfig.STYLE_CLEAN_LIGHT.equals(styleId);
        LinearLayout c1 = col(0.29f, 8);
        if (isClean) {
            LinearLayout autoCard = makeCard(VERTICAL, 10);
            autoCard.addView(mkTxt(host.prefs.vehicleName(), 13f, true, tokens.textPrimary));
            carView = new ImageView(host);
            carView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            carView.setOnClickListener(v -> GarageDialog.show(host));
            autoCard.addView(carView, new LinearLayout.LayoutParams(-1, 0, 0.45f));
            speedView = makeSpeedometer(SpeedometerView.Style.GRADIENT, true);
            autoCard.addView(speedView, new LinearLayout.LayoutParams(-1, 0, 0.55f));
            c1.addView(autoCard, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            c1.addView(buildMediaCard(1.0f, true, false));
        }

        LinearLayout c2 = col(0.42f, 8);
        c2.addView(buildMapCard(1.0f, true));

        LinearLayout c3 = col(0.29f, 0);
        if (isClean) {
            c3.addView(buildMediaCard(1.0f, true, false));
        } else {
            c3.addView(buildSpeedCard(SpeedometerView.Style.DIGITAL, 0.62f, false));
            c3.addView(buildTelemetryCard(0.38f));
        }

        contentArea.addView(c1);
        contentArea.addView(c2);
        contentArea.addView(c3);
    }

    // ---------- 9. Tesla Road ----------
    private void buildTeslaRoadLayout() {
        LinearLayout left = col(0.32f, 8);
        FrameLayout laneCard = new FrameLayout(host);
        laneCard.setBackground(tokens.cardDrawable(px(18), density()));
        clipRound(laneCard, px(18));
        roadView = new HighwayRoadView(host);
        roadView.setAtmosphere(HighwayRoadView.Atmosphere.TESLA_LANE);
        roadView.setLightMode(!tokens.night);
        roadView.setShowSpeedOverlay(true, host.prefs.activeVehicleProfile().useMph);
        laneCard.addView(roadView, new FrameLayout.LayoutParams(-1, -1));
        left.addView(laneCard, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout center = col(0.36f, 8);
        LinearLayout carBox = makeCard(VERTICAL, 12);
        tvWeather = mkTxt("", 12f, true, tokens.textSecondary);
        tvWeather.setGravity(Gravity.END);
        carBox.addView(tvWeather);
        carView = new ImageView(host);
        carView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        carView.setOnClickListener(v -> GarageDialog.show(host));
        carBox.addView(carView, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout quick = row();
        quick.addView(mkChip("Mapa / Waze", tokens.accent, Color.WHITE, v -> host.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación")),
                new LinearLayout.LayoutParams(0, px(38), 1f));
        View spc = new View(host);
        quick.addView(spc, new LinearLayout.LayoutParams(px(6), 1));
        quick.addView(makeRacingButton(), new LinearLayout.LayoutParams(0, px(38), 1f));
        carBox.addView(quick);
        center.addView(carBox, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout right = col(0.32f, 0);
        right.addView(buildMediaCard(1.0f, true, false));

        contentArea.addView(left);
        contentArea.addView(center);
        contentArea.addView(right);
    }

    // ---------- 11-14. Car Audio / Sound Stage Pro / Open Show / SPL Carbon ----------
    private void buildAudioConsoleLayout() {
        boolean isSpl = ThemeConfig.STYLE_SPL_CARBON.equals(styleId);
        boolean isOpen = ThemeConfig.STYLE_OPEN_SHOW.equals(styleId);

        // Columna izquierda: Velocimetro (dentro de cono subwoofer en SPL Carbon!) + Racing
        LinearLayout left = col(0.30f, 8);
        FrameLayout gaugeHost = new FrameLayout(host);
        gaugeHost.setBackground(tokens.cardDrawable(px(18), density()));
        if (isSpl) {
            Bitmap sub = ThemeAssets.load(host, "hw_subwoofer_cone.webp");
            if (sub != null) {
                ImageView siv = new ImageView(host);
                siv.setImageBitmap(sub);
                siv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                siv.setPadding(px(10), px(10), px(10), px(10));
                gaugeHost.addView(siv, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
            }
        }
        LinearLayout gOverlay = new LinearLayout(host);
        gOverlay.setOrientation(VERTICAL);
        gOverlay.setGravity(Gravity.CENTER);
        gOverlay.setPadding(px(10), px(10), px(10), px(10));
        speedView = makeSpeedometer(isSpl ? SpeedometerView.Style.DIGITAL : SpeedometerView.Style.SPL_RING, false);
        gOverlay.addView(speedView, new LinearLayout.LayoutParams(-1, 0, 1f));
        gOverlay.addView(makeRacingButton(), centerBtnLp());
        gaugeHost.addView(gOverlay, new FrameLayout.LayoutParams(-1, -1));
        left.addView(gaugeHost, new LinearLayout.LayoutParams(-1, 0, 0.72f));
        left.addView(buildTelemetryCard(0.28f));

        // Columna central: Hardware speaker mini + espectro en vivo + transporte + BT/USB/FM
        LinearLayout center = col(0.40f, 8);
        center.addView(buildMediaCard(1.0f, true, isSpl || isOpen));

        // Columna derecha: CONSOLA DE POTENCIA real (AMP, perilla mecanizada, MUTE, -/+, EQ, LOUD)
        LinearLayout right = col(0.30f, 0);
        LinearLayout ampCard = makeCard(VERTICAL, 12);
        ampCard.addView(mkTxt(isSpl ? "SPL CARBON · POTENCIA" : "CONSOLA DE POTENCIA",
                11f, true, tokens.accent));

        if (isOpen || isSpl) {
            ivAmpDome = new ImageView(host);
            Bitmap dome = ThemeAssets.load(host, ampOn ? "hw_amp_dome_on.webp" : "hw_amp_dome_off.webp");
            if (dome != null) ivAmpDome.setImageBitmap(dome);
            ivAmpDome.setScaleType(ImageView.ScaleType.FIT_CENTER);
            ivAmpDome.setOnClickListener(v -> toggleAmp());
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(px(62), px(62));
            dlp.gravity = Gravity.CENTER_HORIZONTAL;
            dlp.topMargin = px(4);
            ampCard.addView(ivAmpDome, dlp);
        }

        tvAmpStatus = mkTxt(ampOn ? "AMP ENCENDIDO · SALIDA REMOTA" : "AMP APAGADO",
                10.5f, true, ampOn ? tokens.ok : tokens.textMuted);
        tvAmpStatus.setGravity(Gravity.CENTER);
        tvAmpStatus.setPadding(0, px(4), 0, px(6));
        tvAmpStatus.setOnClickListener(v -> toggleAmp());
        ampCard.addView(tvAmpStatus);

        Bitmap knob = ThemeAssets.load(host, "hw_volume_knob.webp");
        if (knob != null) {
            ImageView kiv = new ImageView(host);
            kiv.setImageBitmap(knob);
            kiv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            kiv.setOnClickListener(v -> McuAudio.get(host).toggleMute());
            LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(px(86), px(86));
            klp.gravity = Gravity.CENTER_HORIZONTAL;
            ampCard.addView(kiv, klp);
        }

        tvVolVal = mkTxt("VOLUMEN MCU", 10.5f, true, tokens.textSecondary);
        tvVolVal.setGravity(Gravity.CENTER);
        tvVolVal.setPadding(0, px(4), 0, px(6));
        ampCard.addView(tvVolVal);

        LinearLayout volRow = row();
        volRow.addView(mkChip("−", tokens.cardBgElevated, tokens.textPrimary, v -> adjustVol(-1)),
                new LinearLayout.LayoutParams(0, px(38), 1f));
        volRow.addView(mkChip("MUTE", tokens.danger, Color.WHITE, v -> McuAudio.get(host).toggleMute()),
                new LinearLayout.LayoutParams(0, px(38), 1.3f));
        volRow.addView(mkChip("+", tokens.cardBgElevated, tokens.textPrimary, v -> adjustVol(1)),
                new LinearLayout.LayoutParams(0, px(38), 1f));
        ampCard.addView(volRow);

        LinearLayout dspRow = row();
        dspRow.setPadding(0, px(8), 0, 0);
        dspRow.addView(mkChip("EQ", tokens.accent, Color.WHITE, v -> host.openSlot(LauncherPrefs.SHORTCUT_EQ, "Ecualizador")),
                new LinearLayout.LayoutParams(0, px(38), 1f));
        dspRow.addView(mkChip("LOUD", tokens.accentSecondary, Color.WHITE, v -> {
            LoudnessInit.apply(host);
            Toast.makeText(host, "Loudness activado", Toast.LENGTH_SHORT).show();
        }), new LinearLayout.LayoutParams(0, px(38), 1f));
        if (isSpl) {
            dspRow.addView(mkChip("RADIO", tokens.cardBgElevated, tokens.textPrimary,
                    v -> host.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio")),
                    new LinearLayout.LayoutParams(0, px(38), 1f));
        }
        ampCard.addView(dspRow);

        right.addView(ampCard, new LinearLayout.LayoutParams(-1, 0, 1f));
        contentArea.addView(left);
        contentArea.addView(center);
        contentArea.addView(right);
    }

    // ---------- 15-17. Highway Motion (EV Dark / Synthwave 80s / Day Pearl) ----------
    private void buildHighwayLayout() {
        FrameLayout stage = new FrameLayout(host);
        stage.setLayoutParams(new LinearLayout.LayoutParams(-1, -1));

        roadView = new HighwayRoadView(host);
        HighwayRoadView.Atmosphere atm = ThemeConfig.STYLE_HIGHWAY_SYNTHWAVE.equals(styleId)
                ? HighwayRoadView.Atmosphere.SYNTHWAVE_80S
                : (ThemeConfig.STYLE_HIGHWAY_DAY_PEARL.equals(styleId)
                        ? HighwayRoadView.Atmosphere.DAY_PEARL : HighwayRoadView.Atmosphere.EV_DARK);
        roadView.setAtmosphere(atm);
        roadView.setLightMode(!tokens.night);
        stage.addView(roadView, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout overlayRow = new LinearLayout(host);
        overlayRow.setOrientation(HORIZONTAL);
        overlayRow.setPadding(px(12), px(10), px(12), px(10));

        LinearLayout left = col(0.28f, 0);
        left.addView(buildSpeedCard(
                atm == HighwayRoadView.Atmosphere.SYNTHWAVE_80S ? SpeedometerView.Style.BAR
                        : (atm == HighwayRoadView.Atmosphere.DAY_PEARL ? SpeedometerView.Style.GRADIENT : SpeedometerView.Style.DIGITAL),
                0.44f, ThemeConfig.hasRacingButton(styleId)));
        left.addView(buildMapCard(0.56f, false));

        View roadSpacer = new View(host);
        roadSpacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 0.44f));

        LinearLayout right = col(0.28f, 0);
        right.addView(buildMediaCard(1.0f, true, false));

        overlayRow.addView(left);
        overlayRow.addView(roadSpacer);
        overlayRow.addView(right);
        stage.addView(overlayRow, new FrameLayout.LayoutParams(-1, -1));
        contentArea.addView(stage);
    }

    // ---------- Componentes reutilizables ----------

    private LinearLayout buildMapCard(float weight, boolean allowVideoToggle) {
        LinearLayout card = makeCard(VERTICAL, 6);
        if (allowVideoToggle) {
            LinearLayout pills = row();
            pills.setPadding(px(4), px(2), px(4), px(6));
            final TextView bMap = mkChip("Mapa / Waze", tokens.accent, Color.WHITE, null);
            final TextView bVid = mkChip("Video", tokens.cardBgElevated, tokens.textPrimary, null);
            final TextView bObd = mkChip("OBD-II", tokens.cardBgElevated, tokens.textPrimary, v -> ObdDialog.show(host));
            bMap.setOnClickListener(v -> toggleVideoMode(false, bMap, bVid));
            bVid.setOnClickListener(v -> toggleVideoMode(true, bMap, bVid));
            pills.addView(bMap, new LinearLayout.LayoutParams(0, px(30), 1f));
            pills.addView(bVid, new LinearLayout.LayoutParams(0, px(30), 1f));
            pills.addView(bObd, new LinearLayout.LayoutParams(0, px(30), 1f));
            card.addView(pills);
        }

        mapSlotHost = new FrameLayout(host);
        clipRound(mapSlotHost, px(12));
        if (mapContainer != null) {
            detachMapFromParent();
            mapSlotHost.addView(mapContainer, new FrameLayout.LayoutParams(-1, -1));
            if (mapArrow != null) {
                mapSlotHost.addView(mapArrow, new FrameLayout.LayoutParams(px(26), px(26), Gravity.CENTER));
                mapArrow.setColorFilter(tokens.accent);
            }
        }
        // Capa invisible superior para abrir el navegador elegido al tocar el minimapa
        View tapLayer = new View(host);
        tapLayer.setOnClickListener(v -> host.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"));
        mapSlotHost.addView(tapLayer, new FrameLayout.LayoutParams(-1, -1));

        // Boton compacto directo al Mapa Nativo completo
        TextView nativeBtn = mkChip("Mapa", 0xCC0F172A, Color.WHITE, v -> host.openMap());
        FrameLayout.LayoutParams nblp = new FrameLayout.LayoutParams(-2, px(28), Gravity.BOTTOM | Gravity.START);
        nblp.setMargins(px(8), 0, 0, px(8));
        mapSlotHost.addView(nativeBtn, nblp);

        card.addView(mapSlotHost, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, 0, weight);
        clp.bottomMargin = px(8);
        card.setLayoutParams(clp);
        return card;
    }

    private void toggleVideoMode(boolean showVideo, TextView bMap, TextView bVid) {
        videoModeActive = showVideo;
        if (mapSlotHost == null) return;
        if (showVideo) {
            if (inlineVideo == null) {
                inlineVideo = new InlineVideoView(host);
                mapSlotHost.addView(inlineVideo, new FrameLayout.LayoutParams(-1, -1));
            }
            inlineVideo.activate();
            inlineVideo.bringToFront();
            bVid.setBackground(tokens.pillDrawable(tokens.accent, tokens.accent, px(10), density()));
            bVid.setTextColor(Color.WHITE);
            bMap.setBackground(tokens.pillDrawable(tokens.cardBgElevated, tokens.cardBorder, px(10), density()));
            bMap.setTextColor(tokens.textPrimary);
        } else {
            if (inlineVideo != null) inlineVideo.pauseAndHide();
            bMap.setBackground(tokens.pillDrawable(tokens.accent, tokens.accent, px(10), density()));
            bMap.setTextColor(Color.WHITE);
            bVid.setBackground(tokens.pillDrawable(tokens.cardBgElevated, tokens.cardBorder, px(10), density()));
            bVid.setTextColor(tokens.textPrimary);
        }
    }

    private LinearLayout buildMediaCard(float weight, boolean showSpectrum, boolean audioHardware) {
        LinearLayout card = makeCard(VERTICAL, 10);
        mediaSwipeBox = card;

        LinearLayout top = row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        coverView = new ImageView(host);
        coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        clipRound(coverView, px(12));
        if (audioHardware) {
            Bitmap spk = ThemeAssets.load(host, "hw_speaker_mini.webp");
            if (spk != null) coverView.setImageBitmap(spk);
        }
        LinearLayout.LayoutParams covLp = new LinearLayout.LayoutParams(px(54), px(54));
        covLp.setMarginEnd(px(10));
        top.addView(coverView, covLp);

        LinearLayout meta = new LinearLayout(host);
        meta.setOrientation(VERTICAL);
        tvSong = mkTxt("Nada sonando", 14f, true, tokens.textPrimary);
        tvSong.setSingleLine(true);
        tvSong.setEllipsize(TextUtils.TruncateAt.END);
        tvArtist = mkTxt("Toca para abrir la música", 11.5f, false, tokens.textSecondary);
        tvArtist.setSingleLine(true);
        tvArtist.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(tvSong);
        meta.addView(tvArtist);
        top.addView(meta, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(top);

        if (showSpectrum) {
            spectrumView = new SpectrumView(host);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, 0, 1f);
            slp.topMargin = px(8);
            slp.bottomMargin = px(6);
            card.addView(spectrumView, slp);
        } else {
            waveView = new WaveformProgressView(host);
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, px(28));
            wlp.topMargin = px(8);
            card.addView(waveView, wlp);
        }

        LinearLayout times = row();
        tvElapsed = mkTxt("00:00", 10f, false, tokens.textMuted);
        tvRemaining = mkTxt("00:00", 10f, false, tokens.textMuted);
        times.addView(tvElapsed, new LinearLayout.LayoutParams(0, -2, 1f));
        times.addView(tvRemaining);
        card.addView(times);

        LinearLayout controls = row();
        controls.setGravity(Gravity.CENTER);
        controls.setPadding(0, px(6), 0, 0);
        controls.addView(mkChip("⏮", tokens.cardBgElevated, tokens.textPrimary, v -> host.nowPlayingControl(0)),
                new LinearLayout.LayoutParams(px(46), px(38)));
        tvPlay = mkChip("▶", tokens.accent, Color.WHITE, v -> host.nowPlayingControl(1));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(px(58), px(42));
        plp.leftMargin = px(8);
        plp.rightMargin = px(8);
        controls.addView(tvPlay, plp);
        controls.addView(mkChip("⏭", tokens.cardBgElevated, tokens.textPrimary, v -> host.nowPlayingControl(2)),
                new LinearLayout.LayoutParams(px(46), px(38)));
        card.addView(controls);

        if (audioHardware) {
            LinearLayout srcRow = row();
            srcRow.setPadding(0, px(8), 0, 0);
            srcRow.addView(mkChip("BT", tokens.cardBgElevated, tokens.textPrimary,
                    v -> host.openSlot(LauncherPrefs.SHORTCUT_BT, "Bluetooth")),
                    new LinearLayout.LayoutParams(0, px(30), 1f));
            srcRow.addView(mkChip("USB", tokens.cardBgElevated, tokens.textPrimary,
                    v -> host.openSlot(LauncherPrefs.SHORTCUT_LOCAL, "Música local")),
                    new LinearLayout.LayoutParams(0, px(30), 1f));
            srcRow.addView(mkChip("FM", tokens.cardBgElevated, tokens.textPrimary,
                    v -> host.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio")),
                    new LinearLayout.LayoutParams(0, px(30), 1f));
            card.addView(srcRow);
        }

        card.setOnClickListener(v -> host.openPlayerSourceFromTheme());
        card.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, weight));
        return card;
    }

    private LinearLayout buildSpeedCard(SpeedometerView.Style defStyle, float weight, boolean withRacing) {
        LinearLayout card = makeCard(VERTICAL, 8);
        card.setGravity(Gravity.CENTER);
        speedView = makeSpeedometer(defStyle, false);
        card.addView(speedView, new LinearLayout.LayoutParams(-1, 0, 1f));
        if (withRacing) {
            card.addView(makeRacingButton(), centerBtnLp());
        }
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, 0, weight);
        clp.bottomMargin = px(8);
        card.setLayoutParams(clp);
        return card;
    }

    private LinearLayout buildTelemetryCard(float weight) {
        LinearLayout card = makeCard(VERTICAL, 10);
        card.addView(mkTxt("ESTADO", 10.5f, true, tokens.textSecondary));
        tvFuel = mkTxt("COMB: -- L", 14f, true, tokens.accent);
        tvOdo = mkTxt("ODO: -- km", 13f, true, tokens.textPrimary);
        tvTrip = mkTxt("TRIP: -- km", 12.5f, true, tokens.textSecondary);
        card.addView(tvFuel);
        card.addView(tvOdo);
        card.addView(tvTrip);
        card.setOnClickListener(v -> HomeDialogs.showFuel(host));
        card.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, weight));
        return card;
    }

    private SpeedometerView makeSpeedometer(SpeedometerView.Style def, boolean compact) {
        SpeedometerView sv = new SpeedometerView(host, styleId);
        sv.bindTheme(styleId, def, tokens.accent, tokens.accentSecondary, !tokens.night);
        sv.setCompact(compact);
        sv.applyVehicleProfile(host.prefs.activeVehicleProfile());
        return sv;
    }

    private TextView makeRacingButton() {
        return mkChip("Racing · Crono", tokens.accentSecondary, Color.WHITE, v -> DragTimerDialog.show(host));
    }

    private void toggleAmp() {
        ampOn = !ampOn;
        if (tvAmpStatus != null) {
            tvAmpStatus.setText(ampOn ? "AMP ENCENDIDO · SALIDA REMOTA" : "AMP APAGADO");
            tvAmpStatus.setTextColor(ampOn ? tokens.ok : tokens.textMuted);
        }
        if (ivAmpDome != null) {
            Bitmap dome = ThemeAssets.load(host, ampOn ? "hw_amp_dome_on.webp" : "hw_amp_dome_off.webp");
            if (dome != null) ivAmpDome.setImageBitmap(dome);
        }
        try {
            McuAudio.get(host).setExternalAmp(ampOn);
        } catch (Throwable ignored) {
            Toast.makeText(host, "Requiere MCU Jancar compatible", Toast.LENGTH_SHORT).show();
        }
    }

    private void adjustVol(int delta) {
        try {
            McuAudio.get(host).stepVolume(delta);
        } catch (Throwable ignored) { }
    }

    private void updateCarBitmap() {
        if (carView == null) return;
        String key = host.prefs.garageCarId() + "|" + host.prefs.carTintColor() + "|" + host.isCarLightsOn();
        if (key.equals(lastCarKey)) return;
        lastCarKey = key;
        Bitmap bmp = host.luxuryCarBitmap();
        if (bmp != null) carView.setImageBitmap(bmp);
    }

    private void updateDynamicReadouts() {
        if (tvStateDate != null) {
            String dt = new SimpleDateFormat("EEE, d MMM", new Locale("es", "EC")).format(new Date());
            tvStateDate.setText(dt.toUpperCase(Locale.ROOT));
        }
        if (tvFuel != null) {
            tvFuel.setText(String.format(Locale.US, "COMB: %.1f L", host.prefs.liters()));
        }
        if (tvOdo != null) {
            tvOdo.setText(String.format(Locale.US, "ODO: %d km", Odometer.currentKm(host)));
        }
        if (tvTrip != null) {
            tvTrip.setText(String.format(Locale.US, "TRIP: %.1f km", host.prefs.trip()));
        }
        if (roadView != null) {
            Bitmap rn = GarageManager.loadRearCarBitmap(host, false);
            Bitmap rb = GarageManager.loadRearCarBitmap(host, true);
            roadView.setCarRearSprites(rn, rb);
            roadView.setTripText(String.format(Locale.US, "TRIP %.1f km", host.prefs.trip()));
        }
    }

    private void detachMapFromParent() {
        if (mapContainer != null && mapContainer.getParent() instanceof ViewGroup) {
            ((ViewGroup) mapContainer.getParent()).removeView(mapContainer);
        }
        if (mapArrow != null && mapArrow.getParent() instanceof ViewGroup) {
            ((ViewGroup) mapArrow.getParent()).removeView(mapArrow);
        }
    }

    // ---------- ThemeOverlay API ----------

    @Override public View asView() { return this; }

    @Override public void refresh() {
        boolean night = ThemeTokens.resolveNight(host.prefs, host.isCarLightsOn());
        if (night != lastNight) {
            rebuildForCurrentMode();
            return;
        }
        dockBar.applyTokens(tokens, host.prefs);
        if (speedView != null) speedView.applyVehicleProfile(host.prefs.activeVehicleProfile());
        updateCarBitmap();
        updateDynamicReadouts();
    }

    @Override public void invalidateCar() {
        lastCarKey = "";
        updateCarBitmap();
        if (roadView != null) {
            roadView.setCarRearSprites(
                    GarageManager.loadRearCarBitmap(host, false),
                    GarageManager.loadRearCarBitmap(host, true));
        }
    }

    @Override public void setSpeed(int kmh) {
        lastSpeedKmh = kmh;
        VehicleProfile vp = host.prefs.activeVehicleProfile();
        float disp = vp.formatSpeedValue(kmh);
        if (speedView != null) speedView.setSpeed(kmh);
        if (tvSpeedBig != null) tvSpeedBig.setText(Math.round(disp) + " " + vp.unitLabel());
        if (roadView != null) roadView.setSpeed(kmh);
    }

    @Override public void setClock(CharSequence time, CharSequence day) {
        // Sin reloj duplicado en tarjetas laterales: solo se actualiza la fecha.
        if (tvStateDate != null && day != null) tvStateDate.setText(day);
    }

    @Override public void setNav(Drawable icon, CharSequence name) { }

    @Override public void setWeather(Weather w) {
        if (tvWeather == null || w == null) return;
        String city = w.city == null ? "" : w.city;
        tvWeather.setText(w.temp + "°C" + (city.isEmpty() ? "" : " · " + city));
    }

    @Override public void setMusic(CharSequence title, CharSequence subtitle, Bitmap art, boolean playing) {
        if (tvSong != null) tvSong.setText(title == null || title.length() == 0 ? "Nada sonando" : title);
        if (tvArtist != null) tvArtist.setText(subtitle == null ? "" : subtitle);
        if (tvPlay != null) tvPlay.setText(playing ? "⏸" : "▶");
        if (coverView != null && art != null) coverView.setImageBitmap(art);
        if (spectrumView != null) spectrumView.setPlaying(playing);
    }

    @Override public void setProgress(float fraction, CharSequence elapsed, CharSequence remaining) {
        if (tvElapsed != null) tvElapsed.setText(elapsed == null ? "00:00" : elapsed);
        if (tvRemaining != null) tvRemaining.setText(remaining == null ? "00:00" : remaining);
        if (waveView != null) waveView.setProgress(fraction);
    }

    @Override public void onLocation(Location l) {
        if (l == null) return;
        if (tvAlt != null && l.hasAltitude()) {
            tvAlt.setText(String.format(Locale.US, "ALT: %d m", Math.round(l.getAltitude())));
        }
        if (tvHeading != null && l.hasBearing()) {
            tvHeading.setText(String.format(Locale.US, "RUMBO: %d°", Math.round(l.getBearing())));
        }
    }

    @Override public View mediaSwipeView() { return mediaSwipeBox; }
    @Override public View mediaWaveView() { return waveView; }

    @Override public void setActive(boolean on) {
        this.active = on;
        if (roadView != null) roadView.setActive(on);
        if (spectrumView != null) spectrumView.setPlaying(on);
        if (!on && inlineVideo != null && videoModeActive) {
            inlineVideo.pauseAndHide();
            videoModeActive = false;
        }
    }

    @Override public void onOrientationChanged() {
        rebuildForCurrentMode();
    }

    @Override public void release() {
        setActive(false);
        detachMapFromParent();
        if (inlineVideo != null) {
            inlineVideo.pauseAndHide();
            inlineVideo = null;
        }
    }

    // ---------- Helpers UI ----------

    private LinearLayout makeCard(int orient, int padDp) {
        LinearLayout ll = new LinearLayout(host);
        ll.setOrientation(orient);
        ll.setPadding(px(padDp), px(padDp), px(padDp), px(padDp));
        ll.setBackground(tokens.cardDrawable(px(18), density()));
        return ll;
    }

    private LinearLayout col(float weight, int endMarginDp) {
        LinearLayout ll = new LinearLayout(host);
        ll.setOrientation(VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, weight);
        lp.setMarginEnd(px(endMarginDp));
        ll.setLayoutParams(lp);
        return ll;
    }

    private LinearLayout row() {
        LinearLayout ll = new LinearLayout(host);
        ll.setOrientation(HORIZONTAL);
        return ll;
    }

    private TextView mkTxt(String s, float sp, boolean bold, int col) {
        TextView tv = new TextView(host);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(col);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private TextView mkChip(String s, int fill, int fg, OnClickListener l) {
        TextView tv = mkTxt(s, 11f, true, fg);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(px(10), px(5), px(10), px(5));
        tv.setBackground(tokens.pillDrawable(fill, tokens.cardBorder, px(12), density()));
        tv.setClickable(true);
        if (l != null) tv.setOnClickListener(l);
        return tv;
    }

    private LinearLayout.LayoutParams centerBtnLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, px(34));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = px(4);
        return lp;
    }

    private LinearLayout.LayoutParams wrapEnd(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, px(36));
        lp.setMarginStart(px(dp));
        return lp;
    }

    private static void clipRound(View v, final int rad) {
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad);
            }
        });
        v.setClipToOutline(true);
    }

    private float density() { return getResources().getDisplayMetrics().density; }
    private int px(float dp) { return Math.round(dp * density()); }
}
