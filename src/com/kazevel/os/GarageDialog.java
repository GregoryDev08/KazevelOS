package com.kazevel.os;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Dialogo visual "Garaje Ecuador":
 *  - TODOS los modelos del catalogo y los 8 colores de pintura automotriz HSV son GRATIS.
 *  - Panel superior con vista previa en vivo (auto activo, pintura y boton 💡 Luces ON/OFF).
 *  - SOLO las variantes automaticas por fecha (Temporadas ★) requieren Kazevel Pro.
 */
final class GarageDialog {

    private static final String[] CATS = {"Todos", "Sedán", "Hatch", "SUV", "4×4", "Tuning"};

    private final WebHomeActivity a;
    private final LauncherPrefs prefs;
    private final ScreenProfile sp;
    private final Dialog dialog;
    private final LinearLayout previewStrip;
    private final ImageView previewImg;
    private final TextView previewName;
    private final TextView previewMeta;
    private final TextView lightsBtn;
    private final LinearLayout swatchRow;
    private final LinearLayout catRow;
    private final LinearLayout gridHost;

    private String selectedCat = "Todos";
    private boolean previewLights;

    static void show(WebHomeActivity a) {
        new GarageDialog(a).open();
    }

    static void showVehicleProfileEditor(final WebHomeActivity a, final LauncherPrefs prefs) {
        final VehicleProfile[] cur = {prefs.activeVehicleProfile()};
        final SakuraDialog sd = new SakuraDialog(a, "Perfil del velocímetro",
                "CALIBRACIÓN POR VEHÍCULO", "Aplica a todos los velocímetros de todos los temas", 0.62f);

        final TextView summary = sd.label("");
        final Runnable[] sync = new Runnable[1];

        LinearLayout scaleRow = sd.row();
        final android.widget.Button scaleBtn = sd.button("Máx: " + cur[0].maxSpeed, 0xFF0EA5E9, v -> {
            int[] sc = VehicleProfile.SPEED_SCALES;
            int idx = 0;
            for (int i = 0; i < sc.length; i++) if (sc[i] == cur[0].maxSpeed) idx = i;
            int next = sc[(idx + 1) % sc.length];
            cur[0] = new VehicleProfile(cur[0].vehicleId, next, cur[0].useMph,
                    cur[0].maxRpm, cur[0].redlineRpm, cur[0].speedSource, cur[0].calibPct, cur[0].calibOffset);
            sync[0].run();
        });
        final android.widget.Button unitBtn = sd.button("Unidad: " + cur[0].unitLabel(), 0xFF10B981, v -> {
            cur[0] = new VehicleProfile(cur[0].vehicleId, cur[0].maxSpeed, !cur[0].useMph,
                    cur[0].maxRpm, cur[0].redlineRpm, cur[0].speedSource, cur[0].calibPct, cur[0].calibOffset);
            sync[0].run();
        });
        sd.add(scaleRow, scaleBtn);
        sd.add(scaleRow, unitBtn);

        LinearLayout srcRow = sd.row();
        final android.widget.Button srcBtn = sd.button("Fuente: " + cur[0].speedSource, 0xFF0891B2, v -> {
            String next = VehicleProfile.SOURCE_AUTO.equals(cur[0].speedSource) ? VehicleProfile.SOURCE_GPS
                    : (VehicleProfile.SOURCE_GPS.equals(cur[0].speedSource) ? VehicleProfile.SOURCE_OBD : VehicleProfile.SOURCE_AUTO);
            cur[0] = new VehicleProfile(cur[0].vehicleId, cur[0].maxSpeed, cur[0].useMph,
                    cur[0].maxRpm, cur[0].redlineRpm, next, cur[0].calibPct, cur[0].calibOffset);
            sync[0].run();
        });
        final android.widget.Button redBtn = sd.button("Redline: " + cur[0].redlineRpm, 0xFFEF4444, v -> {
            int next = cur[0].redlineRpm >= 8000 ? 5500 : cur[0].redlineRpm + 500;
            cur[0] = new VehicleProfile(cur[0].vehicleId, cur[0].maxSpeed, cur[0].useMph,
                    Math.max(cur[0].maxRpm, next + 500), next, cur[0].speedSource, cur[0].calibPct, cur[0].calibOffset);
            sync[0].run();
        });
        sd.add(srcRow, srcBtn);
        sd.add(srcRow, redBtn);

        LinearLayout calRow = sd.row();
        sd.add(calRow, sd.button("Calib -1%", 0xFF475569, v -> {
            cur[0] = new VehicleProfile(cur[0].vehicleId, cur[0].maxSpeed, cur[0].useMph,
                    cur[0].maxRpm, cur[0].redlineRpm, cur[0].speedSource, cur[0].calibPct - 1f, cur[0].calibOffset);
            sync[0].run();
        }));
        sd.add(calRow, sd.button("Calib +1%", 0xFF475569, v -> {
            cur[0] = new VehicleProfile(cur[0].vehicleId, cur[0].maxSpeed, cur[0].useMph,
                    cur[0].maxRpm, cur[0].redlineRpm, cur[0].speedSource, cur[0].calibPct + 1f, cur[0].calibOffset);
            sync[0].run();
        }));
        sd.add(calRow, sd.button("Offset 0", 0xFF475569, v -> {
            cur[0] = new VehicleProfile(cur[0].vehicleId, cur[0].maxSpeed, cur[0].useMph,
                    cur[0].maxRpm, cur[0].redlineRpm, cur[0].speedSource, 0f, 0f);
            sync[0].run();
        }));

        sync[0] = () -> {
            scaleBtn.setText("Máx: " + cur[0].maxSpeed + " " + cur[0].unitLabel());
            unitBtn.setText("Unidad: " + cur[0].unitLabel());
            srcBtn.setText("Fuente: " + cur[0].speedSource);
            redBtn.setText("Redline: " + cur[0].redlineRpm + " RPM");
            summary.setText(String.format(java.util.Locale.US,
                    "Vehículo: %s · Escala 0–%d %s · Ajuste: %+.0f%%",
                    prefs.vehicleName(), cur[0].maxSpeed, cur[0].unitLabel(), cur[0].calibPct));
        };
        sync[0].run();

        sd.fullButton("Guardar perfil", 0xFF0E7490, v -> {
            prefs.saveVehicleProfile(cur[0]);
            a.refreshHome();
            Toast.makeText(a, "Perfil de velocímetro guardado", Toast.LENGTH_SHORT).show();
            sd.dismiss();
        });
        sd.show();
    }

    private GarageDialog(WebHomeActivity activity) {
        this.a = activity;
        this.prefs = activity.prefs;
        this.sp = ScreenProfile.of(activity);
        this.previewLights = activity.isCarLightsOn();

        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(sp.px(16), sp.px(10), sp.px(16), sp.px(10));
        root.setBackground(roundRect(0xF5060B16, 0x5500F0FF, sp.px(20)));

        // Cabecera
        LinearLayout hdr = new LinearLayout(a);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tc = new LinearLayout(a);
        tc.setOrientation(LinearLayout.VERTICAL);
        tc.addView(txt("Garaje Ecuador", 17f, true, Color.WHITE));
        tc.addView(txt("Todos los modelos y colores GRATIS · " + TierManager.tierLabel(a), 10f, false, 0xFF94A3B8));
        hdr.addView(tc, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView racingBtn = pillBtn("Racing", 0xFF10B981, Color.WHITE, () -> {
            dialog.dismiss();
            DragTimerDialog.show(a);
        });
        hdr.addView(racingBtn, lpEnd(sp.px(6)));

        TextView profileBtn = pillBtn("Escala", 0xFF334155, Color.WHITE, () -> showVehicleProfileEditor(a, prefs));
        hdr.addView(profileBtn, lpEnd(sp.px(6)));

        TextView photoBtn = pillBtn("Foto propia", 0xFF0EA5E9, Color.WHITE, () -> {
            dialog.dismiss();
            a.pickCustomCarPhoto(null);
        });
        hdr.addView(photoBtn, lpEnd(sp.px(8)));

        ImageButton close = new ImageButton(a);
        close.setImageResource(android.R.drawable.ic_menu_close_clear_cancel);
        close.setColorFilter(Color.WHITE);
        close.setBackground(roundRect(0x28FFFFFF, 0x44FFFFFF, sp.px(18)));
        close.setOnClickListener(v -> dialog.dismiss());
        hdr.addView(close, new LinearLayout.LayoutParams(sp.px(36), sp.px(36)));
        root.addView(hdr, new LinearLayout.LayoutParams(-1, -2));

        // Panel superior: Vista previa en vivo con color HSV y luces volumetricas
        previewStrip = new LinearLayout(a);
        previewStrip.setOrientation(LinearLayout.HORIZONTAL);
        previewStrip.setGravity(Gravity.CENTER_VERTICAL);
        previewStrip.setPadding(sp.px(10), sp.px(6), sp.px(10), sp.px(6));

        previewImg = new ImageView(a);
        previewImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        previewStrip.addView(previewImg, new LinearLayout.LayoutParams(sp.px(210), sp.px(86)));

        LinearLayout infoCol = new LinearLayout(a);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setPadding(sp.px(12), 0, sp.px(6), 0);

        LinearLayout topInfo = new LinearLayout(a);
        topInfo.setOrientation(LinearLayout.HORIZONTAL);
        topInfo.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout nameCol = new LinearLayout(a);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        previewName = txt("Kazevel Concept", 14f, true, Color.WHITE);
        previewMeta = txt("Pintura Original · Gratis", 10f, false, 0xFF94A3B8);
        nameCol.addView(previewName);
        nameCol.addView(previewMeta);
        topInfo.addView(nameCol, new LinearLayout.LayoutParams(0, -2, 1f));

        lightsBtn = txt("", 11f, true, Color.WHITE);
        lightsBtn.setPadding(sp.px(12), sp.px(6), sp.px(12), sp.px(6));
        lightsBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            previewLights = !previewLights;
            updatePreview();
        });
        topInfo.addView(lightsBtn);
        infoCol.addView(topInfo, new LinearLayout.LayoutParams(-1, -2));

        swatchRow = new LinearLayout(a);
        swatchRow.setOrientation(LinearLayout.HORIZONTAL);
        swatchRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lpSw = new LinearLayout.LayoutParams(-1, -2);
        lpSw.topMargin = sp.px(8);
        infoCol.addView(swatchRow, lpSw);

        previewStrip.addView(infoCol, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout.LayoutParams lpPrev = new LinearLayout.LayoutParams(-1, sp.px(98));
        lpPrev.topMargin = sp.px(8);
        root.addView(previewStrip, lpPrev);

        // Filtros por categoria
        catRow = new LinearLayout(a);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpCat = new LinearLayout.LayoutParams(-1, -2);
        lpCat.topMargin = sp.px(8);
        lpCat.bottomMargin = sp.px(6);
        root.addView(catRow, lpCat);

        // Rejilla scrollable
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        gridHost = new LinearLayout(a);
        gridHost.setOrientation(LinearLayout.VERTICAL);
        sv.addView(gridHost);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Franja inferior: SOLO variantes automaticas por fecha (PRO)
        LinearLayout footer = new LinearLayout(a);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(sp.px(12), sp.px(7), sp.px(12), sp.px(7));
        footer.setBackground(roundRect(0xCC0E182C, 0x33F59E0B, sp.px(14)));

        LinearLayout fInfo = new LinearLayout(a);
        fInfo.setOrientation(LinearLayout.VERTICAL);
        fInfo.addView(txt("Variantes automáticas por fecha (Navidad, Año Viejo, Carnaval, Halloween)", 10.5f, true, 0xFFFDE68A));
        fInfo.addView(txt("Único extra Pro del garaje · Todos los autos y colores son libres", 9.5f, false, 0xFF94A3B8));
        footer.addView(fInfo, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView sLbl = txt("Temporadas ★", 11f, true, 0xFFFBBF24);
        footer.addView(sLbl, lpEnd(sp.px(6)));
        Switch seasSw = new Switch(a);
        seasSw.setChecked(TierManager.isPro(a) && prefs.seasonalVariantsEnabled());
        seasSw.setOnCheckedChangeListener((b, on) -> {
            if (on && !TierManager.isPro(a)) {
                b.setChecked(false);
                TierManager.showProDialog(a, "Variantes por Fecha", null);
                return;
            }
            prefs.setSeasonalVariantsEnabled(on);
            a.refreshCar();
            updatePreview();
        });
        footer.addView(seasSw);

        LinearLayout.LayoutParams lpF = new LinearLayout.LayoutParams(-1, -2);
        lpF.topMargin = sp.px(6);
        root.addView(footer, lpF);

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(Math.round(sp.widthPx * 0.94f), Math.round(sp.heightPx * 0.92f));
        }

        rebuild();
        GarageManager.refreshCatalogAsync(a, (ok, msg) -> {
            if (ok && dialog.isShowing()) rebuild();
        });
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

    private void updatePreview() {
        String carId = prefs.garageCarId();
        GarageManager.CarModel active = GarageManager.findModel(a, carId);
        int curTint = prefs.carTintColor();
        String colorName = "Original";
        for (int i = 0; i < GarageManager.PAINT_COLORS.length; i++) {
            if (GarageManager.PAINT_COLORS[i] == curTint) {
                colorName = GarageManager.PAINT_LABELS[i];
                break;
            }
        }

        previewStrip.setBackground(roundRect(
                previewLights ? 0xE6050914 : 0xCC16243D,
                previewLights ? 0x77FEF08A : 0x4438BDF8,
                sp.px(16)));

        Bitmap bmp = prefs.useCustomCarPhoto()
                ? GarageManager.loadActiveCarBitmap(a, previewLights)
                : GarageManager.loadPreviewStyled(a, active, curTint, previewLights);
        if (bmp != null) {
            previewImg.setImageBitmap(bmp);
            previewImg.setAlpha(1f);
        } else {
            previewImg.setImageResource(R.drawable.ic_car_placeholder);
            previewImg.setAlpha(0.75f);
        }

        previewName.setText(prefs.useCustomCarPhoto() ? "Foto propia" : active.name);
        previewMeta.setText("Pintura: " + colorName + " · " + (previewLights ? "Luces ON (noche)" : "Luces OFF (día)"));

        lightsBtn.setText(previewLights ? "💡 Luces ON" : "💡 Luces OFF");
        lightsBtn.setTextColor(previewLights ? 0xFF1A1200 : 0xFFE2E8F0);
        lightsBtn.setBackground(roundRect(
                previewLights ? 0xFFFDE047 : 0xFF1E293B,
                previewLights ? 0xFFFFFFFF : 0x55FFFFFF,
                sp.px(14)));

        // Swatches de pintura (TODOS GRATIS)
        swatchRow.removeAllViews();
        swatchRow.addView(txt("COLOR:", 9.5f, true, 0xFF94A3B8), lpEnd(sp.px(8)));
        for (int i = 0; i < GarageManager.PAINT_COLORS.length; i++) {
            final int col = GarageManager.PAINT_COLORS[i];
            final String label = GarageManager.PAINT_LABELS[i];
            boolean sel = (col == curTint);
            View sw = new View(a);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            if (col == 0) {
                g.setColor(0xFF94A3B8);
            } else {
                g.setColor(col);
            }
            g.setStroke(sp.px(sel ? 2.5f : 1.2f), sel ? 0xFF00F0FF : 0x77FFFFFF);
            sw.setBackground(g);
            sw.setContentDescription(label);
            sw.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                prefs.setCarTintColor(col);
                a.refreshCar();
                updatePreview();
                Toast.makeText(a, "Color: " + label, Toast.LENGTH_SHORT).show();
            });
            int sz = sp.px(sel ? 28 : 25);
            LinearLayout.LayoutParams lps = new LinearLayout.LayoutParams(sz, sz);
            lps.setMarginEnd(sp.px(7));
            swatchRow.addView(sw, lps);
        }
        swatchRow.addView(txt("GRATIS", 8.5f, true, 0xFF34D399));
    }

    private void rebuild() {
        updatePreview();

        catRow.removeAllViews();
        for (int i = 0; i < CATS.length; i++) {
            final String cat = CATS[i];
            boolean sel = cat.equals(selectedCat);
            TextView tv = txt(cat, 11f, true, sel ? 0xFF04101A : 0xFFE2E8F0);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(sp.px(10), sp.px(5), sp.px(10), sp.px(5));
            tv.setBackground(roundRect(sel ? 0xFF00F0FF : 0xFF141E30, sel ? 0xFF00F0FF : 0x33FFFFFF, sp.px(14)));
            tv.setOnClickListener(v -> {
                selectedCat = cat;
                rebuild();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, sp.px(32), 1f);
            if (i < CATS.length - 1) lp.setMarginEnd(sp.px(6));
            catRow.addView(tv, lp);
        }

        gridHost.removeAllViews();
        List<GarageManager.CarModel> all = GarageManager.catalog(a);
        List<View> cards = new ArrayList<>();
        if ("Todos".equals(selectedCat)) {
            cards.add(myOwnCarCard());
        }
        for (GarageManager.CarModel m : all) {
            if ("Todos".equals(selectedCat) || m.category.equalsIgnoreCase(selectedCat)) {
                cards.add(carCard(m));
            }
        }

        int cols = 3;
        for (int i = 0; i < cards.size(); i += cols) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < cols; c++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, sp.px(124), 1f);
                if (c < cols - 1) lp.setMarginEnd(sp.px(8));
                if (i + c < cards.size()) {
                    row.addView(cards.get(i + c), lp);
                } else {
                    row.addView(new View(a), lp);
                }
            }
            LinearLayout.LayoutParams lpR = new LinearLayout.LayoutParams(-1, -2);
            lpR.bottomMargin = sp.px(7);
            gridHost.addView(row, lpR);
        }
    }

    private View myOwnCarCard() {
        final java.io.File ownFile = LauncherPrefs.customCarPhotoFile(a);
        final boolean hasPhoto = ownFile.exists();
        final boolean active = hasPhoto && prefs.useCustomCarPhoto();

        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(sp.px(10), sp.px(7), sp.px(10), sp.px(7));
        c.setBackground(roundRect(active ? 0x2A38BDF8 : 0xCC111C33,
                active ? 0xFF38BDF8 : (hasPhoto ? 0x6638BDF8 : 0x5594A3B8), sp.px(14)));
        c.setClickable(true);

        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.addView(txt("Mi Garaje", 9.5f, true, 0xFF93C5FD), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView badge = txt("MI AUTO", 8.5f, true, 0xFF04101A);
        badge.setPadding(sp.px(6), sp.px(1.5f), sp.px(6), sp.px(1.5f));
        badge.setBackground(roundRect(0xFF38BDF8, Color.TRANSPARENT, sp.px(8)));
        top.addView(badge);
        c.addView(top);

        ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (hasPhoto) {
            Bitmap ownBmp = BitmapFactory.decodeFile(ownFile.getAbsolutePath());
            if (ownBmp != null) {
                iv.setImageBitmap(ownBmp);
            } else {
                iv.setImageResource(R.drawable.ic_car_placeholder);
                iv.setAlpha(0.75f);
            }
        } else {
            iv.setImageResource(R.drawable.ic_car_placeholder);
            iv.setAlpha(0.55f);
        }
        c.addView(iv, new LinearLayout.LayoutParams(-1, 0, 1f));

        TextView nm = txt(hasPhoto ? prefs.vehicleName() : "+ Agregar mi auto", 11.5f, true, Color.WHITE);
        nm.setSingleLine(true);
        c.addView(nm);

        TextView st = txt(active ? "● ACTIVO (mantén: cambiar)"
                : (hasPhoto ? "Usar mi auto" : "Toca para subir foto"),
                9f, true, active ? 0xFF38BDF8 : 0xFF94A3B8);
        c.addView(st);

        c.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (hasPhoto) {
                prefs.setUseCustomCarPhoto(true);
                a.refreshCar();
                rebuild();
            } else {
                dialog.dismiss();
                a.pickCustomCarPhoto(() -> {
                    a.refreshCar();
                    GarageDialog.show(a);
                });
            }
        });
        c.setOnLongClickListener(v -> {
            dialog.dismiss();
            a.pickCustomCarPhoto(() -> {
                a.refreshCar();
                GarageDialog.show(a);
            });
            return true;
        });
        return c;
    }

    private View carCard(final GarageManager.CarModel m) {
        final boolean active = !prefs.useCustomCarPhoto() && m.id.equals(prefs.garageCarId());
        final boolean downloaded = GarageManager.isDownloaded(a, m);

        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(sp.px(10), sp.px(7), sp.px(10), sp.px(7));
        c.setBackground(roundRect(active ? 0x2A00F0FF : 0xCC0D1628,
                active ? 0xFF00F0FF : 0x33FFFFFF, sp.px(14)));
        c.setClickable(true);

        // Top badges: TODOS los modelos son GRATIS
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.addView(txt(m.category, 9.5f, true, 0xFF94A3B8), new LinearLayout.LayoutParams(0, -2, 1f));
        if (m.hasSeasonalPack) {
            TextView seas = txt("★ Temp.", 8f, true, 0xFFFDE68A);
            seas.setPadding(sp.px(5), sp.px(1.5f), sp.px(5), sp.px(1.5f));
            seas.setBackground(roundRect(0x44F59E0B, 0x88F59E0B, sp.px(8)));
            top.addView(seas, lpEnd(sp.px(4)));
        }
        TextView tier = txt("GRATIS", 8.5f, true, 0xFF04101A);
        tier.setPadding(sp.px(6), sp.px(1.5f), sp.px(6), sp.px(1.5f));
        tier.setBackground(roundRect(0xFF10B981, Color.TRANSPARENT, sp.px(8)));
        top.addView(tier);
        c.addView(top);

        // Preview image (carga perezosa desde la nube si aun no esta en disco, 0 KB en el APK)
        ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        final TextView stateTv = txt(active ? "● ACTIVO"
                : (!m.ready ? "Próximamente"
                : (downloaded ? "Usar modelo" : "Cargando vista...")),
                9.5f, true, active ? 0xFF00F0FF : (!m.ready ? 0xFF64748B : 0xFF34D399));
        Bitmap preview = GarageManager.loadCarPreview(a, m);
        if (preview != null) {
            iv.setImageBitmap(preview);
        } else {
            iv.setImageResource(R.drawable.ic_car_placeholder);
            iv.setAlpha(m.ready ? 0.65f : 0.35f);
            if (m.ready) {
                GarageManager.ensurePreviewAsync(a, m, (ok, id) -> {
                    if (!ok || !dialog.isShowing()) return;
                    Bitmap loaded = GarageManager.loadCarPreview(a, m);
                    if (loaded != null) {
                        iv.setImageBitmap(loaded);
                        iv.setAlpha(1f);
                        if (!active) stateTv.setText("Usar modelo");
                    }
                });
            }
        }
        c.addView(iv, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Name + Action state
        TextView nm = txt(m.name, 11.5f, true, Color.WHITE);
        nm.setSingleLine(true);
        c.addView(nm);
        c.addView(stateTv);

        c.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (!m.ready) {
                Toast.makeText(a, m.name + " estará disponible pronto en la nube", Toast.LENGTH_SHORT).show();
                return;
            }
            if (GarageManager.isDownloaded(a, m)) {
                applyCar(m);
            } else {
                Toast.makeText(a, "Descargando " + m.name + "...", Toast.LENGTH_SHORT).show();
                GarageManager.downloadCarAsync(a, m, (ok, msg) -> {
                    Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                    if (ok) applyCar(m);
                });
            }
        });
        return c;
    }

    private void applyCar(GarageManager.CarModel m) {
        prefs.setUseCustomCarPhoto(false);
        prefs.setGarageCarId(m.id);
        if (m.hasSeasonalPack && TierManager.isPro(a) && !GarageManager.hasSeasonalPack(a, m.id)) {
            Toast.makeText(a, "Descargando pack de temporadas...", Toast.LENGTH_SHORT).show();
            GarageManager.downloadSeasonalPackAsync(a, m.id, (ok, msg) -> {
                Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                a.refreshCar();
                if (dialog.isShowing()) updatePreview();
            });
        }
        a.refreshCar();
        rebuild();
    }

    private TextView pillBtn(String s, int bg, int fg, Runnable r) {
        TextView tv = txt(s, 11f, true, fg);
        tv.setPadding(sp.px(12), sp.px(6), sp.px(12), sp.px(6));
        tv.setBackground(roundRect(bg, 0x44FFFFFF, sp.px(14)));
        tv.setOnClickListener(v -> r.run());
        return tv;
    }

    private GradientDrawable roundRect(int fill, int stroke, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(r);
        g.setStroke(Math.max(1, sp.px(1)), stroke);
        return g;
    }

    private TextView txt(String s, float spSz, boolean bold, int color) {
        TextView tv = new TextView(a);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSz);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private LinearLayout.LayoutParams lpEnd(int px) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(px);
        return lp;
    }
}
