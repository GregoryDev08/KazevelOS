package com.gresoft.carlauncher;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 9.º tema de pruebas: "Modular Adaptive Glass".
 * - Grilla responsive real que se adapta a 1024x600, 1280x720, ultrawide y tablet vertical.
 * - Módulos manipulables (mover orden, cambiar tamaño 1x1 / 2x1 / 2x2, mostrar/ocultar).
 * - Slot 0 (Mapa) apunta a Waze por defecto:
 *     * Android 9+ con freeform: abre la app en ventana libre sobre el hueco del módulo.
 *     * Android 7/8 (p. ej. MT8227L API 27): muestra el MiniMap offline y ofrece Split-Screen
 *       o apertura directa en Waze sin ocultar el launcher por accidente.
 */
final class ModularHome extends FrameLayout implements ThemeOverlay,
        PhoneBridgeStore.Listener, SppRemoteService.AlarmStateListener, FreeformHost.HostCallbacks {

    static final String MOD_MAP = "map_win";
    static final String MOD_APP2 = "app_win";
    static final String MOD_CLOCK = "clock_wx";
    static final String MOD_SPEED = "speed_fuel";
    static final String MOD_MEDIA = "media";
    static final String MOD_ALARM = "alarm";
    static final String MOD_PHONE = "phone";
    static final String MOD_SHORTCUTS = "shortcuts";

    private static final int BG_DARK = 0xFF070B14;
    private static final int CARD_TOP = 0xCC131C2E;
    private static final int CARD_BOT = 0xD80B101C;
    private static final int BORDER = 0x4438BDF8;
    private static final int ACCENT = 0xFF38BDF8;
    private static final int GREEN = 0xFF10B981;
    private static final int PINK = 0xFFEC4899;
    private static final int AMBER = 0xFFF59E0B;

    static final class ModuleSpec {
        final String id;
        final String title;
        boolean enabled;
        int colSpan; // 1 o 2
        int rowSpan; // 1 o 2

        ModuleSpec(String id, String title, boolean enabled, int colSpan, int rowSpan) {
            this.id = id;
            this.title = title;
            this.enabled = enabled;
            this.colSpan = Math.max(1, Math.min(2, colSpan));
            this.rowSpan = Math.max(1, Math.min(2, rowSpan));
        }
    }

    private final WebHomeActivity a;
    private final MiniMap miniMap;
    private final FrameLayout mapContainer;
    private final ImageView mapArrow;
    private final FreeformHost freeform;

    private final FrameLayout gridHost;
    private final LinearLayout editBar;
    private final TextView btnEditToggle;

    private final List<ModuleSpec> modules = new ArrayList<>();
    private final List<View> moduleCards = new ArrayList<>();

    private int accentColor = ACCENT;
    private boolean lightMode;

    private int topInsetPx;
    private boolean editMode;
    private boolean active;

    // Referencias vivas para actualizar sin reconstruir todo el árbol
    private TextView tvClock, tvDay, tvWx, tvSpeed, tvFuelOdo, tvSong, tvArtist, tvPhone, tvMapBadge;
    private TextView tvApp2Title, tvApp2Sub;
    private ImageView ivCover, ivPlay, ivAlarmLock, ivAlarmUnlock;
    private View mapSlotView;
    private View mediaSwipeRef;

    private String lastTime = "--:--";
    private String lastDay = "";
    private int lastSpeed;
    private CharSequence lastSong = "Nada sonando";
    private CharSequence lastArtist = "";
    private Bitmap lastArt;
    private boolean lastPlaying;
    private Weather lastWx;

    ModularHome(WebHomeActivity activity, MiniMap map, FrameLayout mapFrame, ImageView arrow) {
        super(activity);
        this.a = activity;
        this.miniMap = map;
        this.mapContainer = mapFrame;
        this.mapArrow = arrow;
        this.freeform = new FreeformHost(activity, this);

        setTag("0,0,100,100");
        setClickable(true);
        setBackgroundColor(BG_DARK);

        // Fondo degradado sutil y moderno
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0A1428, 0xFF070B14, 0xFF120C24});
        setBackground(bg);

        gridHost = new FrameLayout(a);
        addView(gridHost, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Barra flotante discreta de edición (solo visible en modo Editar)
        editBar = new LinearLayout(a);
        editBar.setOrientation(LinearLayout.HORIZONTAL);
        editBar.setGravity(Gravity.CENTER_VERTICAL);
        editBar.setPadding(px(12), px(6), px(12), px(6));
        editBar.setBackground(SakuraDialog.pill(0xF0111827, ACCENT, px(18), px(1.5f)));
        editBar.setVisibility(GONE);

        TextView editLabel = makeTxt("MODO EDICIÓN", 12f, true, ACCENT);
        editLabel.setPadding(0, 0, px(10), 0);
        editBar.addView(editLabel);
        editBar.addView(makeChip("Módulos", 0xFF06B6D4, v -> showModulesPicker()));
        editBar.addView(makeChip("Color", PINK, v -> showAccentPicker()));
        editBar.addView(makeChip("Restaurar", AMBER, v -> {
            resetDefaults();
            rebuildGrid();
        }));
        editBar.addView(makeChip("Listo", GREEN, v -> setEditMode(false)));

        LayoutParams editLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        editLp.bottomMargin = px(10);
        addView(editBar, editLp);

        // Botón discreto de lápiz en la esquina inferior derecha para entrar a editar
        btnEditToggle = new TextView(a);
        btnEditToggle.setText("✎ Editar");
        btnEditToggle.setTextColor(0xDDFFFFFF);
        btnEditToggle.setTextSize(11.5f);
        btnEditToggle.setTypeface(Typeface.DEFAULT_BOLD);
        btnEditToggle.setPadding(px(10), px(5), px(10), px(5));
        btnEditToggle.setBackground(SakuraDialog.pill(0xAA0F172A, 0x55FFFFFF, px(14), px(1f)));
        btnEditToggle.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            setEditMode(!editMode);
        });
        LayoutParams toggleLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        toggleLp.rightMargin = px(10);
        toggleLp.bottomMargin = px(10);
        addView(btnEditToggle, toggleLp);

        loadModules();
        rebuildGrid();
    }

    private int px(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    void setContentTopInset(int inset) {
        int safe = Math.max(0, inset);
        if (this.topInsetPx == safe) return;
        this.topInsetPx = safe;
        layoutModules();
    }

    private void setEditMode(boolean on) {
        this.editMode = on;
        if (on) freeform.hideAll();
        editBar.setVisibility(on ? VISIBLE : GONE);
        btnEditToggle.setVisibility(on ? GONE : VISIBLE);
        rebuildGrid();
    }

    // ---------- Persistencia del diseño ----------

    private void resetDefaults() {
        modules.clear();
        modules.add(new ModuleSpec(MOD_MAP, "Mapa / Waze", true, 2, 2));
        modules.add(new ModuleSpec(MOD_CLOCK, "Reloj y Clima", true, 1, 1));
        modules.add(new ModuleSpec(MOD_SPEED, "Velocidad y Fuel", true, 1, 1));
        modules.add(new ModuleSpec(MOD_MEDIA, "Multimedia", true, 1, 1));
        modules.add(new ModuleSpec(MOD_ALARM, "Alarma", true, 1, 1));
        modules.add(new ModuleSpec(MOD_PHONE, "Mi Celular", false, 1, 1));
        modules.add(new ModuleSpec(MOD_APP2, "Ventana App 2", false, 1, 1));
        modules.add(new ModuleSpec(MOD_SHORTCUTS, "Accesos", false, 1, 1));
        saveModules();
    }

    private void loadModules() {
        modules.clear();
        String raw = a.prefs.modularLayoutJson();
        if (raw == null || raw.trim().isEmpty()) {
            resetDefaults();
            return;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                modules.add(new ModuleSpec(
                        o.getString("id"),
                        o.optString("title", o.getString("id")),
                        o.optBoolean("en", true),
                        o.optInt("cs", 1),
                        o.optInt("rs", 1)
                ));
            }
            if (modules.isEmpty()) resetDefaults();
        } catch (Exception e) {
            resetDefaults();
        }
    }

    private void saveModules() {
        try {
            JSONArray arr = new JSONArray();
            for (ModuleSpec m : modules) {
                arr.put(new JSONObject()
                        .put("id", m.id)
                        .put("title", m.title)
                        .put("en", m.enabled)
                        .put("cs", m.colSpan)
                        .put("rs", m.rowSpan));
            }
            a.prefs.setModularLayoutJson(arr.toString());
        } catch (Exception ignored) { }
    }

    // ---------- Construcción de tarjetas ----------

    private void rebuildGrid() {
        refreshPalette();
        detachMapSafe();
        gridHost.removeAllViews();
        moduleCards.clear();
        mapSlotView = null;
        mediaSwipeRef = null;

        boolean alarmAllowed = a.prefs.btAlarmEnabled();
        for (int i = 0; i < modules.size(); i++) {
            final ModuleSpec m = modules.get(i);
            if (!m.enabled) continue;
            if (MOD_ALARM.equals(m.id) && !alarmAllowed) continue;
            View card = buildCard(m, i);
            card.setTag(m);
            gridHost.addView(card);
            moduleCards.add(card);
        }
        layoutModules();
        pushCachedData();
    }

    private void refreshPalette() {
        accentColor = a.prefs.modularAccentColor();
        int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        String tm = a.prefs.themeMode();
        if (LauncherPrefs.THEME_DAY.equals(tm)) lightMode = true;
        else if (LauncherPrefs.THEME_NIGHT.equals(tm)) lightMode = false;
        else lightMode = (hour >= 6 && hour < 18);

        GradientDrawable bg = lightMode
                ? new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFFF4F7FB, 0xFFE8EEF5, 0xFFDDE7F2})
                : new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF05080F, 0xFF000000, 0xFF090D16});
        setBackground(bg);
    }

    private void detachMapSafe() {
        if (mapContainer.getParent() instanceof ViewGroup) {
            ((ViewGroup) mapContainer.getParent()).removeView(mapContainer);
        }
        if (mapArrow.getParent() instanceof ViewGroup) {
            ((ViewGroup) mapArrow.getParent()).removeView(mapArrow);
        }
    }

    private View buildCard(final ModuleSpec m, final int idx) {
        FrameLayout card = new FrameLayout(a);
        GradientDrawable bg = lightMode
                ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xF2FFFFFF, 0xE6EEF2F6})
                : new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xDD101624, 0xE6070B12});
        bg.setCornerRadius(px(18));
        bg.setStroke(px(editMode ? 1.8f : 1.1f), editMode ? AMBER : ((accentColor & 0x00FFFFFF) | 0x66000000));
        card.setBackground(bg);
        card.setClipToOutline(true);

        View inner;
        switch (m.id) {
            case MOD_MAP: inner = buildMapModule(); break;
            case MOD_APP2: inner = buildApp2Module(); break;
            case MOD_CLOCK: inner = buildClockModule(); break;
            case MOD_SPEED: inner = buildSpeedModule(); break;
            case MOD_MEDIA: inner = buildMediaModule(); break;
            case MOD_ALARM: inner = buildAlarmModule(); break;
            case MOD_PHONE: inner = buildPhoneModule(); break;
            default: inner = buildShortcutsModule(); break;
        }
        card.addView(inner, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Controles superpuestos cuando está en modo Edición (con drag & drop real)
        if (editMode) {
            LinearLayout overlay = new LinearLayout(a);
            overlay.setOrientation(VERTICAL_OR_HORIZ);
            overlay.setGravity(Gravity.CENTER);
            overlay.setBackgroundColor(0xBB090E1A);
            overlay.setPadding(px(8), px(8), px(8), px(8));

            TextView t = makeTxt("✥ " + m.title + " (" + m.colSpan + "×" + m.rowSpan + ")", 13f, true, Color.WHITE);
            t.setGravity(Gravity.CENTER);
            overlay.addView(t);

            LinearLayout ctrl = new LinearLayout(a);
            ctrl.setOrientation(LinearLayout.HORIZONTAL);
            ctrl.setGravity(Gravity.CENTER);
            ctrl.setPadding(0, px(6), 0, 0);
            ctrl.addView(makeMiniBtn("Tamaño", accentColor, v -> cycleSize(m)));
            ctrl.addView(makeMiniBtn("Ocultar", PINK, v -> {
                m.enabled = false;
                saveModules();
                rebuildGrid();
            }));
            overlay.addView(ctrl);

            attachDragReorder(overlay, card, idx);
            card.addView(overlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }
        return card;
    }

    private void attachDragReorder(View handle, final View card, final int fromIdx) {
        handle.setOnTouchListener(new OnTouchListener() {
            private float downX, downY;
            private boolean dragged;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        dragged = false;
                        card.bringToFront();
                        card.setAlpha(0.85f);
                        card.setScaleX(0.97f);
                        card.setScaleY(0.97f);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downX;
                        float dy = e.getRawY() - downY;
                        if (Math.hypot(dx, dy) > px(12)) dragged = true;
                        card.setTranslationX(dx);
                        card.setTranslationY(dy);
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        card.setAlpha(1f);
                        card.setScaleX(1f);
                        card.setScaleY(1f);
                        if (dragged) {
                            int targetIdx = findDropTargetIndex(card, e.getRawX(), e.getRawY());
                            card.setTranslationX(0f);
                            card.setTranslationY(0f);
                            if (targetIdx >= 0 && targetIdx != fromIdx) {
                                Collections.swap(modules, fromIdx, targetIdx);
                                saveModules();
                                rebuildGrid();
                            }
                        } else {
                            card.setTranslationX(0f);
                            card.setTranslationY(0f);
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private int findDropTargetIndex(View draggedCard, float rawX, float rawY) {
        int[] loc = new int[2];
        for (View other : moduleCards) {
            if (other == draggedCard || other.getVisibility() != VISIBLE) continue;
            other.getLocationOnScreen(loc);
            if (rawX >= loc[0] && rawX <= loc[0] + other.getWidth()
                    && rawY >= loc[1] && rawY <= loc[1] + other.getHeight()) {
                ModuleSpec spec = (ModuleSpec) other.getTag();
                return modules.indexOf(spec);
            }
        }
        return -1;
    }

    private void showAccentPicker() {
        final SakuraDialog sd = new SakuraDialog(a, "Color de acento (Modular)", 0.56f);
        int[] colors = {0xFF38BDF8, 0xFF10B981, 0xFFEC4899, 0xFFF59E0B, 0xFF8B5CF6, 0xFFEF4444};
        String[] names = {"Cian", "Esmeralda", "Rosa", "Ámbar", "Violeta", "Rojo"};
        for (int i = 0; i < colors.length; i++) {
            final int c = colors[i];
            sd.fullButton(names[i], c, v -> {
                a.prefs.setModularAccentColor(c);
                sd.dismiss();
                rebuildGrid();
            });
        }
        sd.fullButton("Cerrar", 0xFF334155, v -> sd.dismiss());
        sd.show();
    }

    private static final int VERTICAL_OR_HORIZ = LinearLayout.VERTICAL;

    private View buildMapModule() {
        FrameLayout box = new FrameLayout(a);
        mapSlotView = box;

        // Mapa offline embebido siempre listo (especialmente útil en radios API 27)
        detachMapSafe();
        box.addView(mapContainer, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        LayoutParams arrowLp = new LayoutParams(px(28), px(28), Gravity.CENTER);
        mapArrow.setColorFilter(ACCENT);
        box.addView(mapArrow, arrowLp);

        // Barra superior compacta dentro del módulo mapa
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(px(8), px(6), px(8), px(6));
        bar.setBackground(SakuraDialog.pill(0xCC0A1120, 0x55FFFFFF, px(14), px(1)));

        String pkg = a.prefs.freeformSlotPkg(0);
        String label = shortAppLabel(pkg, "Waze");
        tvMapBadge = makeTxt(label, 12.5f, true, Color.WHITE);
        tvMapBadge.setPadding(px(4), 0, px(6), 0);
        bar.addView(tvMapBadge);

        boolean canFree = freeform.isFreeformEnabledForSession();
        bar.addView(makeChip(canFree ? "Embeber" : "Abrir", GREEN, v -> {
            String target = a.prefs.freeformSlotPkg(0);
            if (canFree) freeform.showSlot(0);
            else if (!FreeformHost.openFullscreen(a, target)) {
                Toast.makeText(a, label + " no está instalada", Toast.LENGTH_SHORT).show();
            }
        }));
        bar.addView(makeChip("Dividir", ACCENT, v -> {
            String target = a.prefs.freeformSlotPkg(0);
            if (!FreeformHost.openInSplitScreen(a, target)) {
                Toast.makeText(a, "Activa Accesibilidad de GreSoft para Pantalla Dividida", Toast.LENGTH_SHORT).show();
            }
        }));
        bar.addView(makeChip("App", 0xFF475569, v -> {
            freeform.hideAll();
            showSlotAppPicker(0);
        }));

        LayoutParams barLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        barLp.leftMargin = px(8);
        barLp.topMargin = px(8);
        box.addView(bar, barLp);

        return box;
    }

    private View buildApp2Module() {
        LinearLayout ll = new LinearLayout(a);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER);
        ll.setPadding(px(12), px(10), px(12), px(10));

        String pkg = a.prefs.freeformSlotPkg(1);
        tvApp2Title = makeTxt(pkg.isEmpty() ? "Ventana App 2" : shortAppLabel(pkg, pkg), 16f, true, Color.WHITE);
        tvApp2Title.setGravity(Gravity.CENTER);
        ll.addView(tvApp2Title);

        boolean canFree = freeform.isFreeformEnabledForSession();
        tvApp2Sub = makeTxt(canFree ? "Toca para abrir en ventana libre" : "Toca para abrir app / dividir pantalla",
                11.5f, false, 0xB8FFFFFF);
        tvApp2Sub.setGravity(Gravity.CENTER);
        tvApp2Sub.setPadding(0, px(4), 0, px(8));
        ll.addView(tvApp2Sub);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(makeChip("Abrir", GREEN, v -> {
            String target = a.prefs.freeformSlotPkg(1);
            if (target.isEmpty()) showSlotAppPicker(1);
            else if (canFree) freeform.showSlot(1);
            else FreeformHost.openFullscreen(a, target);
        }));
        row.addView(makeChip("Elegir", ACCENT, v -> {
            freeform.hideAll();
            showSlotAppPicker(1);
        }));
        ll.addView(row);
        return ll;
    }

    private View buildClockModule() {
        LinearLayout ll = new LinearLayout(a);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER);
        ll.setPadding(px(10), px(8), px(10), px(8));

        tvClock = makeTxt(lastTime, 34f, true, lightMode ? 0xFF0F172A : Color.WHITE);
        tvClock.setFontFeatureSettings("tnum");
        tvClock.setIncludeFontPadding(false);
        ll.addView(tvClock);

        tvDay = makeTxt(lastDay, 11.5f, false, lightMode ? 0xFF475569 : 0xCCFFFFFF);
        tvDay.setGravity(Gravity.CENTER);
        tvDay.setPadding(0, px(2), 0, px(4));
        ll.addView(tvDay);

        tvWx = makeTxt("", 13f, true, accentColor);
        tvWx.setGravity(Gravity.CENTER);
        ll.addView(tvWx);

        ll.setOnClickListener(v -> {
            freeform.hideAll();
            ClockToolsDialog.show(a);
        });
        return ll;
    }

    private View buildSpeedModule() {
        LinearLayout ll = new LinearLayout(a);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER);
        ll.setPadding(px(10), px(8), px(10), px(8));

        tvSpeed = makeTxt("0", 40f, true, lightMode ? 0xFF0F172A : Color.WHITE);
        tvSpeed.setFontFeatureSettings("tnum");
        tvSpeed.setIncludeFontPadding(false);
        ll.addView(tvSpeed);

        ll.addView(makeTxt("km/h", 11.5f, true, accentColor));

        tvFuelOdo = makeTxt("", 11.5f, false, lightMode ? 0xFF475569 : 0xCCFFFFFF);
        tvFuelOdo.setGravity(Gravity.CENTER);
        tvFuelOdo.setPadding(0, px(6), 0, 0);
        ll.addView(tvFuelOdo);

        ll.setOnClickListener(v -> {
            freeform.hideAll();
            HomeDialogs.showFuel(a);
        });
        return ll;
    }

    private View buildMediaModule() {
        LinearLayout ll = new LinearLayout(a);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER);
        ll.setPadding(px(12), px(10), px(12), px(10));
        mediaSwipeRef = ll;

        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ivCover = new ImageView(a);
        ivCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivCover.setBackground(SakuraDialog.pill(0x33FFFFFF, 0x44FFFFFF, px(10), px(1)));
        LayoutParams covLp = new LayoutParams(px(44), px(44));
        top.addView(ivCover, covLp);

        LinearLayout info = new LinearLayout(a);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(px(8), 0, 0, 0);
        tvSong = makeTxt("Nada sonando", 13.5f, true, Color.WHITE);
        tvSong.setSingleLine(true);
        tvSong.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvSong);
        tvArtist = makeTxt("", 11.5f, false, 0xB8FFFFFF);
        tvArtist.setSingleLine(true);
        tvArtist.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvArtist);
        top.addView(info, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        ll.addView(top, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout ctrls = new LinearLayout(a);
        ctrls.setOrientation(LinearLayout.HORIZONTAL);
        ctrls.setGravity(Gravity.CENTER);
        ctrls.setPadding(0, px(8), 0, 0);
        ImageView prev = makeIcon(R.drawable.ic_prev, 34, Color.WHITE, v -> a.nowPlayingControl(0));
        ivPlay = makeIcon(R.drawable.ic_play, 40, ACCENT, v -> a.nowPlayingControl(1));
        ImageView next = makeIcon(R.drawable.ic_next, 34, Color.WHITE, v -> a.nowPlayingControl(2));
        ctrls.addView(prev);
        ctrls.addView(ivPlay);
        ctrls.addView(next);
        ll.addView(ctrls);

        top.setOnClickListener(v -> a.openPlayerSourceFromTheme());
        return ll;
    }

    private View buildAlarmModule() {
        LinearLayout ll = new LinearLayout(a);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER);
        ll.setPadding(px(8), px(8), px(8), px(8));

        TextView lbl = makeTxt("ALARMA", 10.5f, true, 0xAAFFFFFF);
        lbl.setPadding(0, 0, 0, px(6));
        ll.addView(lbl);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);

        ivAlarmUnlock = makeAlarmBtn(R.drawable.tb_unlock, GREEN, "unlock");
        ivAlarmLock = makeAlarmBtn(R.drawable.tb_lock, PINK, "lock");

        row.addView(ivAlarmUnlock, new LinearLayout.LayoutParams(px(54), px(54)));
        View sp = new View(a);
        row.addView(sp, new LinearLayout.LayoutParams(px(12), 1));
        row.addView(ivAlarmLock, new LinearLayout.LayoutParams(px(54), px(54)));
        ll.addView(row);

        updateAlarmTint(SppRemoteService.alarmReady());
        return ll;
    }

    private ImageView makeAlarmBtn(int res, int accent, final String action) {
        ImageView iv = new ImageView(a);
        iv.setImageResource(res);
        iv.setColorFilter(accent);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(px(12), px(12), px(12), px(12));
        iv.setBackground(SakuraDialog.pill((accent & 0x00FFFFFF) | 0x2A000000, accent, px(16), px(1.3f)));
        iv.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (!SppRemoteService.sendAlarmCommand(action)) {
                Toast.makeText(a, SppRemoteService.alarmStatusReason(), Toast.LENGTH_SHORT).show();
            }
        });
        iv.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            freeform.hideAll();
            AlarmMenuDialog.show(a);
            return true;
        });
        return iv;
    }

    private View buildPhoneModule() {
        LinearLayout ll = new LinearLayout(a);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER);
        ll.setPadding(px(10), px(8), px(10), px(8));

        ll.addView(makeTxt("MI CELULAR", 10.5f, true, ACCENT));
        tvPhone = makeTxt("Sin conexión SPP", 13.5f, true, Color.WHITE);
        tvPhone.setGravity(Gravity.CENTER);
        tvPhone.setPadding(0, px(6), 0, 0);
        ll.addView(tvPhone);

        ll.setOnClickListener(v -> {
            freeform.hideAll();
            PhoneHubDialog.show(a, 0);
        });
        updatePhoneText();
        return ll;
    }

    private View buildShortcutsModule() {
        LinearLayout ll = new LinearLayout(a);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER);
        ll.setPadding(px(8), px(8), px(8), px(8));

        LinearLayout r1 = new LinearLayout(a);
        r1.addView(makeChip("Apps", ACCENT, v -> { freeform.hideAll(); HomeDialogs.showAppDrawer(a); }));
        r1.addView(makeChip("Ajustes", 0xFF64748B, v -> { freeform.hideAll(); HomeDialogs.showSettings(a); }));
        ll.addView(r1);

        LinearLayout r2 = new LinearLayout(a);
        r2.setPadding(0, px(6), 0, 0);
        r2.addView(makeChip("Radio", AMBER, v -> a.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio")));
        r2.addView(makeChip("BT", GREEN, v -> a.openSlot(LauncherPrefs.SHORTCUT_BT, "Bluetooth")));
        ll.addView(r2);
        return ll;
    }

    // ---------- Grilla responsive real ----------

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutModules();
    }

    private void layoutModules() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        int pad = px(10);
        int gap = px(10);
        int top = topInsetPx + pad;
        int bottomReserve = editMode ? px(56) : px(36);
        int availW = Math.max(1, w - pad * 2);
        int availH = Math.max(1, h - top - bottomReserve);

        float ratio = w / (float) h;
        int cols = (h > w) ? 2 : (ratio >= 2.2f ? 6 : 4);
        int rows = (h > w) ? 4 : 2;

        float cellW = (availW - gap * (cols - 1)) / (float) cols;
        float cellH = (availH - gap * (rows - 1)) / (float) rows;

        boolean[][] occ = new boolean[rows][cols];

        for (View card : moduleCards) {
            ModuleSpec m = (ModuleSpec) card.getTag();
            int cs = Math.min(m.colSpan, cols);
            int rs = Math.min(m.rowSpan, rows);

            int placedR = -1, placedC = -1;
            outer:
            for (int r = 0; r <= rows - rs; r++) {
                for (int c = 0; c <= cols - cs; c++) {
                    boolean free = true;
                    for (int dr = 0; dr < rs && free; dr++) {
                        for (int dc = 0; dc < cs; dc++) {
                            if (occ[r + dr][c + dc]) { free = false; break; }
                        }
                    }
                    if (free) { placedR = r; placedC = c; break outer; }
                }
            }
            if (placedR < 0) {
                card.setVisibility(GONE);
                continue;
            }
            card.setVisibility(VISIBLE);
            for (int dr = 0; dr < rs; dr++) {
                for (int dc = 0; dc < cs; dc++) occ[placedR + dr][placedC + dc] = true;
            }

            int x = pad + Math.round(placedC * (cellW + gap));
            int y = top + Math.round(placedR * (cellH + gap));
            int cw = Math.round(cs * cellW + (cs - 1) * gap);
            int ch = Math.round(rs * cellH + (rs - 1) * gap);

            LayoutParams lp = new LayoutParams(cw, ch);
            lp.leftMargin = x;
            lp.topMargin = y;
            card.setLayoutParams(lp);
        }
    }

    // ---------- Edición de módulos ----------

    private void moveModule(int idx, int delta) {
        int next = idx + delta;
        if (next < 0 || next >= modules.size()) return;
        Collections.swap(modules, idx, next);
        saveModules();
        rebuildGrid();
    }

    private void cycleSize(ModuleSpec m) {
        if (m.colSpan == 1 && m.rowSpan == 1) { m.colSpan = 2; m.rowSpan = 1; }
        else if (m.colSpan == 2 && m.rowSpan == 1) { m.colSpan = 2; m.rowSpan = 2; }
        else { m.colSpan = 1; m.rowSpan = 1; }
        saveModules();
        rebuildGrid();
    }

    private void showModulesPicker() {
        final SakuraDialog sd = new SakuraDialog(a, "Módulos visibles", 0.62f);
        for (final ModuleSpec m : modules) {
            android.widget.Button b = sd.fullButton((m.enabled ? "✓ " : "○ ") + m.title,
                    m.enabled ? GREEN : 0xFF334155, v -> {
                        m.enabled = !m.enabled;
                        saveModules();
                        sd.dismiss();
                        rebuildGrid();
                        showModulesPicker();
                    });
            b.setTextSize(16f);
        }
        sd.fullButton("Cerrar", ACCENT, v -> sd.dismiss());
        sd.show();
    }

    private void showSlotAppPicker(final int slot) {
        final SakuraDialog sd = new SakuraDialog(a,
                slot == 0 ? "App para Mapa (Slot 1)" : "App para Ventana 2", 0.66f);
        PackageManager pm = a.getPackageManager();
        List<ResolveInfo> apps = pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        Collections.sort(apps, (x, y) ->
                String.valueOf(x.loadLabel(pm)).compareToIgnoreCase(String.valueOf(y.loadLabel(pm))));

        String cur = a.prefs.freeformSlotPkg(slot);
        // Poner Waze y Google Maps primero si es el slot 0
        if (slot == 0) {
            String[] top = {LauncherPrefs.PKG_WAZE, LauncherPrefs.PKG_MAPS};
            for (String p : top) {
                android.widget.Button b = sd.fullButton((p.equals(cur) ? "✓ " : "") + shortAppLabel(p, p),
                        GREEN, v -> {
                            a.prefs.setFreeformSlotPkg(slot, p);
                            if (tvMapBadge != null) tvMapBadge.setText(shortAppLabel(p, p));
                            sd.dismiss();
                            rebuildGrid();
                        });
                b.setTextSize(15.5f);
            }
        }
        int shownCount = 0;
        for (ResolveInfo ri : apps) {
            final String pkg = ri.activityInfo.packageName;
            if (pkg.equals(a.getPackageName())) continue;
            if (shownCount++ > 35) break;
            String label = String.valueOf(ri.loadLabel(pm));
            android.widget.Button b = sd.fullButton((pkg.equals(cur) ? "✓ " : "") + label,
                    0xFF334155, v -> {
                        a.prefs.setFreeformSlotPkg(slot, pkg);
                        sd.dismiss();
                        rebuildGrid();
                    });
            b.setTextSize(15f);
        }
        sd.fullButton("Cancelar", 0xFF475569, v -> sd.dismiss());
        sd.show();
    }

    private String shortAppLabel(String pkg, String fallback) {
        if (pkg == null || pkg.isEmpty()) return fallback;
        if (LauncherPrefs.PKG_WAZE.equals(pkg)) return "Waze";
        if (LauncherPrefs.PKG_MAPS.equals(pkg)) return "Google Maps";
        try {
            PackageManager pm = a.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            return fallback;
        }
    }

    // ---------- Helpers UI ----------

    private TextView makeTxt(String s, float sp, boolean bold, int color) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView makeChip(String label, int color, OnClickListener l) {
        TextView tv = new TextView(a);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(11.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(px(9), px(4), px(9), px(4));
        tv.setBackground(SakuraDialog.pill((color & 0x00FFFFFF) | 0x44000000, color, px(12), px(1)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = px(5);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(l);
        return tv;
    }

    private TextView makeMiniBtn(String label, int color, OnClickListener l) {
        return makeChip(label, color, l);
    }

    private ImageView makeIcon(int res, int sizeDp, int tint, OnClickListener l) {
        ImageView iv = new ImageView(a);
        iv.setImageResource(res);
        iv.setColorFilter(tint);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(px(6), px(6), px(6), px(6));
        iv.setLayoutParams(new LinearLayout.LayoutParams(px(sizeDp), px(sizeDp)));
        iv.setOnClickListener(l);
        return iv;
    }

    // ---------- FreeformHost.HostCallbacks ----------

    @Override
    public Rect getSlotBoundsOnScreen(int slot) {
        View target = (slot == 0) ? mapSlotView : null;
        if (target == null || target.getWidth() <= 0) return null;
        int[] loc = new int[2];
        target.getLocationOnScreen(loc);
        int air = px(FreeformHost.AIR_DP);
        return new Rect(
                loc[0] + Math.min(air / 4, 8),
                loc[1] + px(44),
                loc[0] + target.getWidth() - Math.min(air / 4, 8),
                loc[1] + target.getHeight() - Math.min(air / 4, 8)
        );
    }

    @Override
    public String getSlotPackage(int slot) {
        return a.prefs.freeformSlotPkg(slot);
    }

    @Override
    public boolean canShowWindows() {
        return active && !editMode;
    }

    @Override
    public void onSlotFallbackFullscreen(int slot, String pkg) {
        Toast.makeText(a, "Este sistema abrió " + shortAppLabel(pkg, pkg) + " a pantalla completa", Toast.LENGTH_SHORT).show();
    }

    // ---------- Bridge / Alarm listeners ----------

    @Override
    public void onBridgeStateChanged() {
        updatePhoneText();
    }

    @Override
    public void onNewNotification(PhoneBridgeStore.PhoneNotif notif) {
        updatePhoneText();
    }

    @Override
    public void onAlarmStateChanged(boolean ready, String reason) {
        updateAlarmTint(ready);
    }

    private void updatePhoneText() {
        if (tvPhone == null) return;
        PhoneBridgeStore.PhoneState st = PhoneBridgeStore.state();
        int unread = PhoneBridgeStore.unreadCount();
        if (SppRemoteService.connectedDeviceName().isEmpty()) {
            tvPhone.setText("Sin conexión SPP");
            tvPhone.setTextColor(0x99FFFFFF);
        } else {
            String bat = (st != null && st.battery >= 0) ? (st.battery + "%" + (st.charging ? " ⚡" : "")) : "--";
            String msg = unread > 0 ? (unread + " notif.") : "Al día";
            tvPhone.setText("Batería " + bat + "\n" + msg);
            tvPhone.setTextColor(Color.WHITE);
        }
    }

    private void updateAlarmTint(boolean ready) {
        if (ivAlarmUnlock != null) ivAlarmUnlock.setAlpha(ready ? 1f : 0.7f);
        if (ivAlarmLock != null) ivAlarmLock.setAlpha(ready ? 1f : 0.7f);
    }

    // ---------- ThemeOverlay ----------

    private void pushCachedData() {
        setClock(lastTime, lastDay);
        setSpeed(lastSpeed);
        setWeather(lastWx);
        setMusic(lastSong, lastArtist, lastArt, lastPlaying);
        updatePhoneText();
    }

    @Override public View asView() { return this; }

    @Override public void refresh() {
        updatePhoneText();
        updateAlarmTint(SppRemoteService.alarmReady());
        setSpeed(lastSpeed);
    }

    @Override public void invalidateCar() { }

    @Override public void setSpeed(int kmh) {
        lastSpeed = kmh;
        if (tvSpeed != null) tvSpeed.setText(String.valueOf(Math.max(0, kmh)));
        if (tvFuelOdo != null) {
            float l = a.prefs.liters();
            long odo = Odometer.currentKm(a);
            tvFuelOdo.setText(String.format(Locale.US, "%.1f L  ·  %d km", l, odo));
        }
    }

    @Override public void setClock(CharSequence time, CharSequence day) {
        lastTime = time == null ? "--:--" : time.toString();
        lastDay = day == null ? "" : day.toString();
        if (tvClock != null) tvClock.setText(lastTime);
        if (tvDay != null) tvDay.setText(lastDay);
    }

    @Override public void setNav(Drawable icon, CharSequence name) { }

    @Override public void setWeather(Weather w) {
        lastWx = w;
        if (tvWx == null) return;
        if (w == null) tvWx.setText("");
        else tvWx.setText(w.temp + "°C  ·  " + w.description());
    }

    @Override public void setMusic(CharSequence title, CharSequence subtitle, Bitmap art, boolean playing) {
        lastSong = title;
        lastArtist = subtitle;
        lastArt = art;
        lastPlaying = playing;
        if (tvSong != null) tvSong.setText(title == null || title.length() == 0 ? "Nada sonando" : title);
        if (tvArtist != null) tvArtist.setText(subtitle == null ? "" : subtitle);
        if (ivCover != null) {
            if (art != null) ivCover.setImageBitmap(art);
            else ivCover.setImageResource(R.drawable.ic_music);
        }
        if (ivPlay != null) ivPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    @Override public void setProgress(float fraction, CharSequence elapsed, CharSequence remaining) { }

    @Override public void onLocation(Location l) {
        if (miniMap != null && l != null) miniMap.onLocation(l);
    }

    @Override public View mediaSwipeView() { return mediaSwipeRef; }

    @Override public void setActive(boolean on) {
        this.active = on;
        if (on) {
            PhoneBridgeStore.addListener(this);
            SppRemoteService.setAlarmStateListener(this);
            updatePhoneText();
        } else {
            PhoneBridgeStore.removeListener(this);
            freeform.hideAll();
        }
    }

    @Override public void release() {
        PhoneBridgeStore.removeListener(this);
        freeform.destroy();
        detachMapSafe();
    }
}
