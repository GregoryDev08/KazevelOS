package com.kazevel.os;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Kazevel Navegador Pro — Interfaz estilo Waze + Google Maps:
 * - Búsqueda y categorías POI en 1 toque (Casa, Trabajo, Gasolina, Parqueo, Comida, Taller).
 * - Estilos nativos: Auto / Noche (Carto Dark) / Día (Voyager) / Satélite / Vector Offline.
 * - HUD Turn-by-Turn superior con flecha grande, distancia, calle y maniobra siguiente.
 * - Comparador de rutas alternativas (hasta 3), velocímetro circular, ETA real y guía por voz.
 * - Reportes viales estilo Waze (Policía, Tráfico, Accidente, Peligro, Bache).
 * - Modo selector interactivo de radio offline para descargar exactamente la zona elegida.
 */
public class MapActivity extends Activity implements NavState.Listener, LocationListener {

    static final String EXTRA_DEST_LAT = "dest_lat";
    static final String EXTRA_DEST_LON = "dest_lon";
    static final String EXTRA_DEST_NAME = "dest_name";
    static final String EXTRA_SEARCH_QUERY = "search_query";
    static final String EXTRA_AUTO_START = "auto_start";
    static final String EXTRA_PICK_OFFLINE_RADIUS = "pick_offline_radius";

    private static final int RESULTS = 0, SAVED = 1, RECENT = 2;

    private NavState nav;
    private LauncherPrefs prefs;
    private MiniMap map;
    private RouteOverlay overlay;
    private Location last;

    private LinearLayout searchPanel, list, hudCard, altBar, navBottomCard, radiusPanel;
    private HorizontalScrollView altScroll;
    private EditText search, zoneNameEd;
    private TextView hudIcon, hudDist, hudStreet, hudNext;
    private TextView etaTv, remTv, speedTv, radiusInfoTv;
    private ProgressBar radiusPb;
    private Button followBtn, styleBtn, voiceBtn, searchToggleBtn, radiusDlBtn;
    private final Button[] tabs = new Button[3];
    private int tab = SAVED;
    private int panelWidth;
    private boolean forceShowSearch = false;

    private boolean radiusMode = false;
    private GeoPoint radiusCenter;
    private float radiusKm = 15f;

    private final List<NavState.Place> results = new ArrayList<>();
    private String resultsNote = "Escribe un lugar o toca una categoría.";
    private String lastFramedKey = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        FullscreenHelper.apply(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = new LauncherPrefs(this);
        UiPalette.apply(prefs.themeStyle());
        nav = NavState.get(this);
        setContentView(build());
        seedInitialLocation();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
        }
        handleIncomingIntent(getIntent());
    }

    private void seedInitialLocation() {
        Location cached = nav.lastLocation();
        if (cached != null && last == null) last = cached;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            if (lm != null) {
                for (String prov : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
                    try {
                        Location l = lm.getLastKnownLocation(prov);
                        if (l != null) {
                            last = l;
                            nav.onLocation(l);
                            break;
                        }
                    } catch (SecurityException ignored) { }
                }
            }
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    private void handleIncomingIntent(Intent i) {
        if (i == null) return;
        if (Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null) {
            WazeNavParser.ParsedNav parsed = WazeNavParser.parseSharedUrl(i.getDataString());
            if (parsed != null && parsed.hasCoordinates()) {
                go(new NavState.Place(parsed.destination.isEmpty() ? "Destino compartido" : parsed.destination,
                        parsed.lat, parsed.lon));
                return;
            } else if (parsed != null && !parsed.destination.isEmpty()) {
                search.setText(parsed.destination);
                nav.search(parsed.destination, last, (places, err) -> {
                    if (!isDestroyed() && !places.isEmpty()) go(places.get(0));
                });
                return;
            }
        }
        if (Intent.ACTION_SEND.equals(i.getAction())) {
            String shared = i.getStringExtra(Intent.EXTRA_TEXT);
            if (shared != null && !shared.trim().isEmpty()) {
                ExternalNavSyncService.onSharedPlace(this, shared, null, null, "");
                return;
            }
        }
        if (i.getBooleanExtra(EXTRA_PICK_OFFLINE_RADIUS, false)) {
            i.removeExtra(EXTRA_PICK_OFFLINE_RADIUS);
            enterRadiusMode(null);
            return;
        }
        if (i.hasExtra(EXTRA_DEST_LAT) && i.hasExtra(EXTRA_DEST_LON)) {
            double lat = i.getDoubleExtra(EXTRA_DEST_LAT, Double.NaN);
            double lon = i.getDoubleExtra(EXTRA_DEST_LON, Double.NaN);
            String label = i.getStringExtra(EXTRA_DEST_NAME);
            i.removeExtra(EXTRA_DEST_LAT);
            i.removeExtra(EXTRA_DEST_LON);
            if (!Double.isNaN(lat) && !Double.isNaN(lon)) {
                go(new NavState.Place(label == null || label.isEmpty() ? "Destino" : label, lat, lon));
            }
            return;
        }
        String q = i.getStringExtra(EXTRA_SEARCH_QUERY);
        if (q != null && !q.trim().isEmpty()) {
            final boolean auto = i.getBooleanExtra(EXTRA_AUTO_START, false);
            i.removeExtra(EXTRA_SEARCH_QUERY);
            search.setText(q);
            forceShowSearch = true;
            updateLayoutVisibility();
            nav.search(q, last, (places, error) -> {
                if (isDestroyed()) return;
                results.clear();
                results.addAll(places);
                resultsNote = error != null ? error : places.isEmpty() ? "No se encontró \"" + q + "\"." : "";
                if (auto && !places.isEmpty()) {
                    go(places.get(0));
                } else {
                    showTab(RESULTS);
                }
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        FullscreenHelper.apply(this);
        nav.addListener(this);
        map.onResume();
        startGps();
        showTab(tab);
        onNavChanged();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) FullscreenHelper.apply(this);
    }

    @Override
    protected void onPause() {
        nav.removeListener(this);
        map.onPause();
        ((LocationManager) getSystemService(LOCATION_SERVICE)).removeUpdates(this);
        AreaTileDownloader.get(this).setListener(null);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        map.onDestroy();
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        startGps();
    }

    private void startGps() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (lm == null) return;
        for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            try {
                Location l = lm.getLastKnownLocation(provider);
                if (l != null && last == null) onLocationChanged(l);
                lm.requestLocationUpdates(provider, 1000, 3, this);
            } catch (IllegalArgumentException | SecurityException ignored) { }
        }
    }

    @Override
    public void onLocationChanged(Location l) {
        if (last == null && nav.destination() != null) setFollow(true);
        last = l;
        overlay.setMyLocation(l);
        map.onLocation(l);
        nav.onLocation(l);
        int kmh = l.hasSpeed() ? Math.round(l.getSpeed() * 3.6f) : Odometer.lastSpeedKmh();
        if (speedTv != null) speedTv.setText(Math.max(0, kmh) + "\nkm/h");
        if (map.view() != null) map.view().invalidate();
    }

    @Override public void onStatusChanged(String p, int s, Bundle e) { }
    @Override public void onProviderEnabled(String p) { }
    @Override public void onProviderDisabled(String p) { }

    // ---------- Construccion UI ----------

    private int px(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable round(int fill, int stroke, float rDp, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(px(rDp));
        g.setStroke(Math.max(1, px(strokeDp)), stroke);
        return g;
    }

    private TextView text(float sp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button chip(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(px(11), 0, px(11), 0);
        light(b, false);
        b.setOnClickListener(l);
        return b;
    }

    private void light(Button b, boolean on) {
        b.setBackground(round(on ? 0xEE0284C7 : 0xE60B1220, on ? 0xFF38BDF8 : 0x44FFFFFF, 14, 1.2f));
    }

    private LinearLayout.LayoutParams spaced(int w, int h) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMargins(px(3), px(3), px(3), px(3));
        return lp;
    }

    private View build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF060B16);

        FrameLayout mapHost = new FrameLayout(this);
        root.addView(mapHost, new FrameLayout.LayoutParams(-1, -1));
        map = new MiniMap(this, mapHost, false);
        map.setNight(true);
        overlay = new RouteOverlay(nav, getResources().getDisplayMetrics().density, true);
        overlay.setLongPress(this::showPointMenu);
        overlay.setSingleTap(pt -> {
            if (radiusMode) {
                radiusCenter = pt;
                refreshRadiusPreview();
            }
        });
        if (map.view() != null) {
            map.view().getOverlays().add(overlay);
            map.view().setOnTouchListener((v, e) -> {
                if (e.getActionMasked() == MotionEvent.ACTION_MOVE && map.following()) setFollow(false);
                return false;
            });
        }

        // ----- Panel de búsqueda y categorías POI -----
        searchPanel = new LinearLayout(this);
        searchPanel.setOrientation(LinearLayout.VERTICAL);
        searchPanel.setPadding(px(10), px(10), px(10), px(10));
        searchPanel.setBackground(round(0xF008101E, 0x5538BDF8, 20, 1.2f));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(chip("‹", v -> {
            if (nav.destination() != null) { forceShowSearch = false; updateLayoutVisibility(); }
            else finish();
        }), spaced(px(42), px(44)));
        search = new EditText(this);
        search.setHint("¿A dónde vamos?");
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(0x88CBD5E1);
        search.setPadding(px(12), 0, px(12), 0);
        search.setBackground(round(0xFF0F172A, 0x44FFFFFF, 14, 1));
        search.setOnEditorActionListener((v, id, e) -> { doSearch(); return true; });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, px(44), 1f);
        sl.setMargins(px(4), px(2), px(4), px(2));
        top.addView(search, sl);
        top.addView(chip("Ir", v -> doSearch()), spaced(px(50), px(44)));
        searchPanel.addView(top);

        // Categorías rápidas POI
        HorizontalScrollView catScroll = new HorizontalScrollView(this);
        catScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout catRow = new LinearLayout(this);
        catRow.setPadding(0, px(6), 0, px(4));
        catRow.addView(chip("🏠 Casa", v -> quickSaved("Casa")), spaced(-2, px(34)));
        catRow.addView(chip("💼 Trabajo", v -> quickSaved("Trabajo")), spaced(-2, px(34)));
        catRow.addView(chip("⛽ Gasolina", v -> quickCategory("gasolinera")), spaced(-2, px(34)));
        catRow.addView(chip("🅿 Parqueo", v -> quickCategory("parqueadero")), spaced(-2, px(34)));
        catRow.addView(chip("🍽 Comida", v -> quickCategory("restaurante")), spaced(-2, px(34)));
        catRow.addView(chip("🔧 Taller", v -> quickCategory("taller mecánico")), spaced(-2, px(34)));
        catScroll.addView(catRow);
        searchPanel.addView(catScroll);

        LinearLayout bar = new LinearLayout(this);
        String[] names = {"Resultados", "Guardados", "Recientes"};
        for (int i = 0; i < 3; i++) {
            final int t = i;
            tabs[i] = chip(names[i], v -> showTab(t));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(36), 1f);
            lp.setMargins(px(2), px(2), px(2), px(2));
            bar.addView(tabs[i], lp);
        }
        searchPanel.addView(bar);

        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        searchPanel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        panelWidth = Math.min(px(390), Math.round(getResources().getDisplayMetrics().widthPixels * 0.42f));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(panelWidth, -1, Gravity.START);
        pl.setMargins(px(10), px(10), 0, px(10));
        root.addView(searchPanel, pl);

        // ----- HUD Turn-by-Turn superior (visible en ruta activa) -----
        hudCard = new LinearLayout(this);
        hudCard.setOrientation(LinearLayout.VERTICAL);
        hudCard.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xF2065F46, 0xF20B172A}));
        hudCard.setPadding(px(14), px(10), px(16), px(10));
        hudCard.setElevation(px(8));

        LinearLayout hudTop = new LinearLayout(this);
        hudTop.setOrientation(LinearLayout.HORIZONTAL);
        hudTop.setGravity(Gravity.CENTER_VERTICAL);
        hudIcon = text(34, true, Color.WHITE);
        hudIcon.setGravity(Gravity.CENTER);
        hudTop.addView(hudIcon, new LinearLayout.LayoutParams(px(52), -2));

        LinearLayout hudTextCol = new LinearLayout(this);
        hudTextCol.setOrientation(LinearLayout.VERTICAL);
        hudDist = text(24, true, 0xFF6EE7B7);
        hudStreet = text(16, true, Color.WHITE);
        hudStreet.setMaxLines(2);
        hudStreet.setEllipsize(TextUtils.TruncateAt.END);
        hudTextCol.addView(hudDist);
        hudTextCol.addView(hudStreet);
        hudTop.addView(hudTextCol, new LinearLayout.LayoutParams(0, -2, 1f));
        hudCard.addView(hudTop);

        hudNext = text(12, false, 0xFFCBD5E1);
        hudNext.setPadding(px(52), px(3), 0, 0);
        hudCard.addView(hudNext);

        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(Math.min(px(430), Math.round(getResources().getDisplayMetrics().widthPixels * 0.56f)), -2, Gravity.TOP | Gravity.START);
        hl.setMargins(px(12), px(12), 0, 0);
        root.addView(hudCard, hl);

        // ----- Velocímetro circular estilo Waze (esquina inferior izquierda) -----
        speedTv = text(15, true, Color.WHITE);
        speedTv.setGravity(Gravity.CENTER);
        speedTv.setText("0\nkm/h");
        speedTv.setBackground(round(0xE60B1220, 0xFF38BDF8, 40, 2.5f));
        FrameLayout.LayoutParams spl = new FrameLayout.LayoutParams(px(68), px(68), Gravity.BOTTOM | Gravity.START);
        spl.setMargins(px(12), 0, 0, px(14));
        root.addView(speedTv, spl);

        // ----- Barra de rutas alternativas -----
        altScroll = new HorizontalScrollView(this);
        altScroll.setHorizontalScrollBarEnabled(false);
        altBar = new LinearLayout(this);
        altBar.setOrientation(LinearLayout.HORIZONTAL);
        altScroll.addView(altBar);
        FrameLayout.LayoutParams al = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        al.setMargins(px(86), 0, px(86), px(108));
        root.addView(altScroll, al);

        // ----- Tarjeta inferior de navegación (ETA, tiempo, distancia y acciones) -----
        navBottomCard = new LinearLayout(this);
        navBottomCard.setOrientation(LinearLayout.VERTICAL);
        navBottomCard.setPadding(px(14), px(8), px(14), px(8));
        navBottomCard.setBackground(round(0xF208101E, 0x7738BDF8, 20, 1.5f));

        LinearLayout etaRow = new LinearLayout(this);
        etaRow.setGravity(Gravity.CENTER_VERTICAL);
        etaTv = text(24, true, 0xFF34D399);
        etaRow.addView(etaTv, new LinearLayout.LayoutParams(-2, -2));
        remTv = text(15, true, Color.WHITE);
        remTv.setPadding(px(12), 0, px(12), 0);
        remTv.setSingleLine(true);
        remTv.setEllipsize(TextUtils.TruncateAt.END);
        etaRow.addView(remTv, new LinearLayout.LayoutParams(0, -2, 1f));
        navBottomCard.addView(etaRow);

        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(0, px(4), 0, 0);
        voiceBtn = chip(prefs.navVoiceEnabled() ? "🔊 Voz" : "🔇 Voz", v -> {
            boolean next = !prefs.navVoiceEnabled();
            prefs.setNavVoiceEnabled(next);
            voiceBtn.setText(next ? "🔊 Voz" : "🔇 Voz");
            light(voiceBtn, next);
        });
        light(voiceBtn, prefs.navVoiceEnabled());
        actions.addView(voiceBtn, spaced(-2, px(38)));
        actions.addView(chip("Guardar", v -> {
            NavState.Place d = nav.destination();
            if (d != null) askName(d.point(), shortName(d.name));
        }), spaced(-2, px(38)));
        actions.addView(chip("Waze", v -> external(true)), spaced(-2, px(38)));
        actions.addView(chip("Terminar", v -> {
            nav.stop();
            forceShowSearch = false;
            updateLayoutVisibility();
        }), spaced(-2, px(38)));
        navBottomCard.addView(actions);

        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        cl.setMargins(px(86), 0, px(86), px(12));
        root.addView(navBottomCard, cl);

        // ----- Panel inferior selector de radio offline -----
        radiusPanel = buildRadiusPanel();
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        rlp.setMargins(px(14), 0, px(88), px(12));
        root.addView(radiusPanel, rlp);
        radiusPanel.setVisibility(View.GONE);

        // ----- Riel derecho de botones rápidos -----
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.VERTICAL);
        tools.setGravity(Gravity.END);
        tools.addView(chip("Inicio", v -> finish()), spaced(px(74), px(40)));
        searchToggleBtn = chip("🔍", v -> {
            forceShowSearch = !forceShowSearch;
            updateLayoutVisibility();
        });
        tools.addView(searchToggleBtn, spaced(px(58), px(40)));
        tools.addView(chip("+", v -> map.zoomStep(2)), spaced(px(58), px(40)));
        tools.addView(chip("−", v -> map.zoomStep(-2)), spaced(px(58), px(40)));
        followBtn = chip("Centrar", v -> setFollow(!map.following()));
        tools.addView(followBtn, spaced(px(74), px(40)));
        styleBtn = chip(MapStyles.shortIcon(prefs.mapStyle()), v -> {
            String next = MapStyles.nextStyle(prefs.mapStyle());
            map.applyMapStyle(next);
            styleBtn.setText(MapStyles.shortIcon(next));
            Toast.makeText(this, "Mapa: " + MapStyles.label(next), Toast.LENGTH_SHORT).show();
        });
        tools.addView(styleBtn, spaced(px(58), px(40)));
        tools.addView(chip("⚠", v -> showReportIncidentDialog()), spaced(px(58), px(40)));
        tools.addView(chip("Offline", v -> OfflineMapsDialog.show(this, () -> enterRadiusMode(null), () -> map.reloadSource())),
                spaced(px(74), px(40)));

        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.TOP);
        tl.setMargins(0, px(8), px(8), 0);
        root.addView(tools, tl);

        setFollow(true);
        return root;
    }

    private LinearLayout buildRadiusPanel() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(px(14), px(10), px(14), px(10));
        p.setBackground(round(0xF508101E, 0xFF00E5FF, 18, 1.5f));

        radiusInfoTv = text(12.5f, true, Color.WHITE);
        p.addView(radiusInfoTv);

        LinearLayout radRow = new LinearLayout(this);
        radRow.setPadding(0, px(6), 0, px(6));
        for (final float km : new float[]{5f, 10f, 20f, 35f, 50f}) {
            Button b = chip(Math.round(km) + " km", v -> {
                radiusKm = km;
                refreshRadiusPreview();
            });
            radRow.addView(b, spaced(-2, px(34)));
        }
        p.addView(radRow);

        radiusPb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        radiusPb.setMax(100);
        radiusPb.setVisibility(View.GONE);
        p.addView(radiusPb, new LinearLayout.LayoutParams(-1, px(6)));

        LinearLayout bot = new LinearLayout(this);
        bot.setGravity(Gravity.CENTER_VERTICAL);
        zoneNameEd = new EditText(this);
        zoneNameEd.setHint("Nombre de zona (ej. Mi ciudad)");
        zoneNameEd.setSingleLine(true);
        zoneNameEd.setTextColor(Color.WHITE);
        zoneNameEd.setHintTextColor(0x88CBD5E1);
        zoneNameEd.setPadding(px(10), 0, px(10), 0);
        zoneNameEd.setBackground(round(0xFF0F172A, 0x44FFFFFF, 10, 1));
        bot.addView(zoneNameEd, new LinearLayout.LayoutParams(0, px(40), 1f));

        radiusDlBtn = chip("Descargar", v -> {
            AreaTileDownloader ad = AreaTileDownloader.get(this);
            if (ad.isRunning()) {
                ad.cancel();
                return;
            }
            if (radiusCenter == null) return;
            String nm = zoneNameEd.getText().toString().trim();
            if (nm.isEmpty()) nm = String.format(Locale.US, "Zona %.0f km", radiusKm);
            ad.setListener((zName, done, total, msg, finished) -> {
                if (isDestroyed()) return;
                if (ad.isRunning() && total > 0) {
                    radiusPb.setVisibility(View.VISIBLE);
                    radiusPb.setProgress(Math.min(100, done * 100 / total));
                    radiusInfoTv.setText(zName + ": " + msg);
                    radiusDlBtn.setText("Cancelar");
                } else {
                    radiusPb.setVisibility(View.GONE);
                    radiusDlBtn.setText("Descargar");
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                    if (finished) exitRadiusMode();
                }
            });
            ad.startZone(nm, radiusCenter.getLatitude(), radiusCenter.getLongitude(), radiusKm, prefs.mapStyle());
        });
        light(radiusDlBtn, true);
        bot.addView(radiusDlBtn, spaced(-2, px(40)));
        bot.addView(chip("Cancelar", v -> exitRadiusMode()), spaced(-2, px(40)));
        p.addView(bot);
        return p;
    }

    private void enterRadiusMode(GeoPoint initialCenter) {
        radiusMode = true;
        forceShowSearch = false;
        if (initialCenter != null) {
            radiusCenter = initialCenter;
        } else if (map.view() != null) {
            radiusCenter = new GeoPoint(map.view().getMapCenter().getLatitude(), map.view().getMapCenter().getLongitude());
        } else if (last != null) {
            radiusCenter = new GeoPoint(last.getLatitude(), last.getLongitude());
        } else {
            radiusCenter = new GeoPoint(-0.1807, -78.4678);
        }
        setFollow(false);
        map.animateTo(radiusCenter, 11.5);
        refreshRadiusPreview();
        updateLayoutVisibility();
    }

    private void exitRadiusMode() {
        radiusMode = false;
        overlay.setRadiusPreview(null, 0f);
        if (map.view() != null) map.view().invalidate();
        updateLayoutVisibility();
    }

    private void refreshRadiusPreview() {
        if (!radiusMode || radiusCenter == null) return;
        overlay.setRadiusPreview(radiusCenter, radiusKm);
        int tiles = AreaTileDownloader.estimateTileCount(radiusCenter.getLatitude(), radiusCenter.getLongitude(), radiusKm);
        int mb = AreaTileDownloader.estimateSizeMb(tiles);
        radiusInfoTv.setText(String.format(Locale.US,
                "Toca el mapa para mover el círculo · Radio %.0f km · ~%d teselas (~%d MB)",
                radiusKm, tiles, mb));
        if (map.view() != null) map.view().invalidate();
    }

    private void updateLayoutVisibility() {
        boolean hasDest = nav.destination() != null;
        searchPanel.setVisibility(!radiusMode && (!hasDest || forceShowSearch) ? View.VISIBLE : View.GONE);
        hudCard.setVisibility(!radiusMode && hasDest && !forceShowSearch ? View.VISIBLE : View.GONE);
        navBottomCard.setVisibility(!radiusMode && hasDest ? View.VISIBLE : View.GONE);
        altScroll.setVisibility(!radiusMode && hasDest && nav.alternatives().size() > 1 ? View.VISIBLE : View.GONE);
        radiusPanel.setVisibility(radiusMode ? View.VISIBLE : View.GONE);
        speedTv.setVisibility(!radiusMode && hasDest ? View.VISIBLE : View.GONE);
        searchToggleBtn.setVisibility(hasDest && !radiusMode ? View.VISIBLE : View.GONE);
    }

    private void setFollow(boolean on) {
        map.setFollow(on);
        light(followBtn, on);
        if (on && last != null) map.onLocation(last);
    }

    // ---------- Búsqueda y categorías ----------

    private void quickSaved(String label) {
        NavState.Place p = nav.findSavedByName(label);
        if (p != null) {
            go(p);
        } else {
            Toast.makeText(this, "Mantén pulsado un punto en el mapa y guárdalo como \"" + label + "\"", Toast.LENGTH_LONG).show();
        }
    }

    private void quickCategory(String query) {
        search.setText(query);
        doSearch();
    }

    private void doSearch() {
        String q = search.getText().toString().trim();
        if (q.isEmpty()) return;
        hideKeyboard(search);
        results.clear();
        resultsNote = "Buscando…";
        showTab(RESULTS);
        nav.search(q, last, (places, error) -> {
            if (isDestroyed()) return;
            results.clear();
            results.addAll(places);
            resultsNote = error != null ? error : places.isEmpty() ? "No se encontró \"" + q + "\"." : "";
            showTab(RESULTS);
        });
    }

    private void hideKeyboard(View v) {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    private void showTab(int t) {
        tab = t;
        for (int i = 0; i < 3; i++) light(tabs[i], i == t);
        list.removeAllViews();
        List<NavState.Place> places = t == RESULTS ? results : t == SAVED ? nav.saved() : nav.recent();
        String note = t == RESULTS ? resultsNote
                : !places.isEmpty() ? ""
                : t == SAVED ? "Mantén pulsado un punto del mapa para guardar Casa, Trabajo o favoritos."
                : "Aquí aparecerán tus últimos destinos.";
        if (!note.isEmpty()) {
            TextView n = text(13.5f, false, 0xCCFFFFFF);
            n.setText(note);
            n.setPadding(px(10), px(12), px(10), px(12));
            list.addView(n);
        }
        for (final NavState.Place place : places) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(px(10), px(8), px(6), px(8));
            row.setBackground(round(0x1EFFFFFF, 0x22FFFFFF, 12, 1));
            TextView name = text(13.5f, true, Color.WHITE);
            name.setText(place.name);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            if (t == SAVED) row.addView(chip("✕", v -> {
                nav.removeSaved(place.name);
                showTab(SAVED);
            }), spaced(px(36), px(34)));
            row.setOnClickListener(v -> go(place));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, px(3), 0, px(3));
            list.addView(row, lp);
        }
    }

    private static String shortName(String name) {
        int comma = name.indexOf(',');
        return comma > 0 ? name.substring(0, comma) : name;
    }

    private void go(NavState.Place place) {
        forceShowSearch = false;
        nav.navigateTo(place);
        if (last != null) nav.onLocation(last);
        if (map.view() != null) {
            if (last == null) {
                setFollow(false);
                map.view().getController().animateTo(place.point());
            } else {
                setFollow(true);
            }
            map.view().invalidate();
        }
        updateLayoutVisibility();
    }

    // ---------- Menús contextuales ----------

    private void showReportIncidentDialog() {
        double lat = last != null ? last.getLatitude() : (map.view() != null ? map.view().getMapCenter().getLatitude() : -0.1807);
        double lon = last != null ? last.getLongitude() : (map.view() != null ? map.view().getMapCenter().getLongitude() : -78.4678);
        final SakuraDialog sd = new SakuraDialog(this, "Reportar en la vía", 0.52f);
        String[][] items = {
                {"policia", "Policía / Control", "0xFF2563EB"},
                {"trafico", "Tráfico pesado", "0xFFDC2626"},
                {"accidente", "Accidente", "0xFFE11D48"},
                {"peligro", "Peligro en vía", "0xFFF59E0B"},
                {"bache", "Bache / Obra", "0xFF7C3AED"}
        };
        for (String[] it : items) {
            int col = Integer.parseUnsignedInt(it[2].substring(2), 16);
            sd.fullButton(it[1], col, v -> {
                nav.addIncident(it[0], lat, lon);
                Toast.makeText(this, "Reporte guardado: " + it[1], Toast.LENGTH_SHORT).show();
                sd.dismiss();
            });
        }
        sd.show();
    }

    private void showPointMenu(final GeoPoint point) {
        final String coordText = String.format(Locale.US, "%.5f, %.5f", point.getLatitude(), point.getLongitude());
        final SakuraDialog sd = new SakuraDialog(this, "Este punto", "MARCADOR EN MAPA", coordText + " · Ubicación seleccionada", 0.52f);
        // Geocodificacion inversa real en segundo plano para mostrar direccion exacta
        final TextView subtitleView = (sd.content.getChildCount() >= 3 && sd.content.getChildAt(2) instanceof TextView)
                ? (TextView) sd.content.getChildAt(2) : null;
        new Thread(() -> {
            final String addr = NavApiClient.reverseGeocode(point.getLatitude(), point.getLongitude());
            if (subtitleView != null && addr != null && !addr.isEmpty()) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && sd.dialog.isShowing()) {
                        subtitleView.setText(addr);
                    }
                });
            }
        }, "rev-geo").start();

        LinearLayout mainRow = sd.row();
        sd.add(mainRow, sd.solidButton("Ir aquí", 0xFF0E7490, v -> {
            sd.dismiss();
            String label = subtitleView != null ? subtitleView.getText().toString() : "Punto en el mapa";
            go(new NavState.Place(shortName(label), point.getLatitude(), point.getLongitude()));
        }));
        sd.add(mainRow, sd.solidButton("Guardar lugar…", 0xFFB45309, v -> {
            sd.dismiss();
            askName(point, "");
        }));
        LinearLayout quick = sd.row();
        sd.add(quick, sd.button("Es mi Casa", 0xFF475569, v -> {
            nav.addSaved(new NavState.Place("Casa", point.getLatitude(), point.getLongitude()));
            sd.dismiss();
            Toast.makeText(this, "Casa guardada", Toast.LENGTH_SHORT).show();
        }));
        sd.add(quick, sd.button("Es mi Trabajo", 0xFF475569, v -> {
            nav.addSaved(new NavState.Place("Trabajo", point.getLatitude(), point.getLongitude()));
            sd.dismiss();
            Toast.makeText(this, "Trabajo guardado", Toast.LENGTH_SHORT).show();
        }));
        sd.fullButton("Descargar zona offline aquí", 0xFF334155, v -> {
            sd.dismiss();
            enterRadiusMode(point);
        });
        sd.show();
    }

    private void askName(final GeoPoint point, String suggestion) {
        final SakuraDialog sd = new SakuraDialog(this, "Guardar lugar", 0.50f);
        final EditText name = sd.input("Casa, trabajo, taller…", suggestion,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        sd.fullButton("Guardar", 0xFF22C55E, v -> {
            String n = name.getText().toString().trim();
            if (n.isEmpty()) {
                name.setError("Ponle un nombre");
                return;
            }
            nav.addSaved(new NavState.Place(n, point.getLatitude(), point.getLongitude()));
            hideKeyboard(name);
            sd.dismiss();
            showTab(SAVED);
            if (map.view() != null) map.view().invalidate();
        });
        sd.show();
    }

    private void external(boolean waze) {
        NavState.Place d = nav.destination();
        if (d == null) return;
        String ll = d.lat + "," + d.lon;
        Intent i = new Intent(Intent.ACTION_VIEW,
                Uri.parse(waze ? "waze://?ll=" + ll + "&navigate=yes" : "google.navigation:q=" + ll));
        i.setPackage(waze ? LauncherPrefs.PKG_WAZE : LauncherPrefs.PKG_MAPS);
        try {
            startActivity(i);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, (waze ? "Waze" : "Google Maps") + " no está instalado", Toast.LENGTH_LONG).show();
        }
    }

    // ---------- Estado de la ruta ----------

    @Override
    public void onNavChanged() {
        NavState.Place d = nav.destination();
        if (d != null) {
            hudIcon.setText(nav.nextManeuverIcon());
            hudDist.setText(nav.nextManeuverDistance().isEmpty() ? "En ruta" : nav.nextManeuverDistance());
            String lanes = nav.nextManeuverLanes();
            hudStreet.setText((lanes == null || lanes.isEmpty() ? "" : "[" + lanes + "]  ")
                    + (nav.nextManeuverStreet().isEmpty() ? shortName(d.name) : nav.nextManeuverStreet()));
            hudNext.setText(nav.followingInstruction());
            hudNext.setVisibility(nav.followingInstruction().isEmpty() ? View.GONE : View.VISIBLE);

            // Auto-encuadrar la ruta completa al calcularse por primera vez
            List<GeoPoint> rPts = nav.route();
            if (map.view() != null && rPts.size() >= 2) {
                try {
                    org.osmdroid.util.BoundingBox bb = org.osmdroid.util.BoundingBox.fromGeoPointsSafe(rPts);
                    String destKey = d.name + "@" + rPts.size();
                    if (!destKey.equals(lastFramedKey)) {
                        lastFramedKey = destKey;
                        setFollow(false);
                        map.view().post(() -> {
                            try {
                                map.view().zoomToBoundingBox(bb, true, px(90));
                            } catch (Throwable ignored) { }
                        });
                    }
                } catch (Throwable ignored) { }
            }

            etaTv.setText(nav.etaClock());
            remTv.setText(nav.summary() + " · " + shortName(d.name));

            // Chips de rutas alternativas
            altBar.removeAllViews();
            List<NavState.RouteOption> alts = nav.alternatives();
            if (alts.size() > 1) {
                for (int i = 0; i < alts.size(); i++) {
                    final int idx = i;
                    NavState.RouteOption opt = alts.get(i);
                    long min = Math.max(1, Math.round(opt.seconds / 60));
                    Button b = chip(String.format(Locale.US, "R%d · %d min (%s)", i + 1, min, NavState.distance(opt.meters)),
                            v -> nav.selectAlternative(idx));
                    light(b, i == nav.selectedRouteIndex());
                    altBar.addView(b, spaced(-2, px(34)));
                }
            }
        }
        updateLayoutVisibility();
        if (map.view() != null) map.view().invalidate();
    }
}
