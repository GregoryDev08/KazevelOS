package com.kazevel.os;

import android.app.Dialog;
import android.graphics.Bitmap;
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
 * Dialogo visual "Garaje Ecuador": catalogo cloud por categorias (Sedan, Hatch, SUV, 4x4, Tuning)
 * con badges GRATIS / PRO, foto propia, tinte de color en tiempo real y packs de temporada (Pro).
 */
final class GarageDialog {

    private static final String[] CATS = {"Todos", "Sedán", "Hatch", "SUV", "4×4", "Tuning"};
    private static final int[] TINTS = {0, 0xFFEF4444, 0xFF3B82F6, 0xFFF59E0B, 0xFF10B981, 0xFFA855F7};
    private static final String[] TINT_LABELS = {"Original", "Rojo", "Azul", "Ámbar", "Verde", "Morado"};

    private final WebHomeActivity a;
    private final LauncherPrefs prefs;
    private final ScreenProfile sp;
    private final Dialog dialog;
    private final LinearLayout gridHost;
    private final LinearLayout catRow;
    private String selectedCat = "Todos";

    static void show(WebHomeActivity a) {
        new GarageDialog(a).open();
    }

    private GarageDialog(WebHomeActivity activity) {
        this.a = activity;
        this.prefs = activity.prefs;
        this.sp = ScreenProfile.of(activity);

        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(sp.px(16), sp.px(12), sp.px(16), sp.px(12));
        root.setBackground(roundRect(0xF5060B16, 0x5500F0FF, sp.px(20)));

        // Cabecera
        LinearLayout hdr = new LinearLayout(a);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tc = new LinearLayout(a);
        tc.setOrientation(LinearLayout.VERTICAL);
        tc.addView(txt("Garaje Ecuador", 18f, true, Color.WHITE));
        tc.addView(txt("Modelos ligeros bajo demanda · " + TierManager.tierLabel(a), 10.5f, false, 0xFF94A3B8));
        hdr.addView(tc, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView photoBtn = pillBtn("Foto propia", 0xFF0EA5E9, Color.WHITE, () -> {
            dialog.dismiss();
            a.pickCustomCarPhoto(null);
        });
        hdr.addView(photoBtn, lpEnd(sp.px(8)));

        ImageButton close = new ImageButton(a);
        close.setImageResource(android.R.drawable.ic_menu_close_clear_cancel);
        close.setColorFilter(Color.WHITE);
        close.setBackground(roundRect(0x28FFFFFF, 0x44FFFFFF, sp.px(19)));
        close.setOnClickListener(v -> dialog.dismiss());
        hdr.addView(close, new LinearLayout.LayoutParams(sp.px(38), sp.px(38)));
        root.addView(hdr, new LinearLayout.LayoutParams(-1, -2));

        // Filtros por categoria
        catRow = new LinearLayout(a);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpCat = new LinearLayout.LayoutParams(-1, -2);
        lpCat.topMargin = sp.px(10);
        lpCat.bottomMargin = sp.px(8);
        root.addView(catRow, lpCat);

        // Rejilla scrollable
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        gridHost = new LinearLayout(a);
        gridHost.setOrientation(LinearLayout.VERTICAL);
        sv.addView(gridHost);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Franja inferior PRO: Tinte de color + Variantes automaticas por fecha
        LinearLayout footer = new LinearLayout(a);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(sp.px(10), sp.px(8), sp.px(10), sp.px(8));
        footer.setBackground(roundRect(0xCC0E182C, 0x33FFFFFF, sp.px(14)));

        LinearLayout tintRow = new LinearLayout(a);
        tintRow.setOrientation(LinearLayout.HORIZONTAL);
        tintRow.setGravity(Gravity.CENTER_VERTICAL);
        tintRow.addView(txt("COLOR:", 9.5f, true, 0xFF94A3B8), lpEnd(sp.px(6)));
        int curTint = prefs.carTintColor();
        for (int i = 0; i < TINTS.length; i++) {
            final int col = TINTS[i];
            final String tLabel = TINT_LABELS[i];
            View sw = new View(a);
            boolean sel = (col == curTint);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(col == 0 ? 0xFFCBD5E1 : col);
            g.setStroke(sp.px(sel ? 2.5f : 1f), sel ? 0xFF00F0FF : 0x66FFFFFF);
            sw.setBackground(g);
            sw.setContentDescription(tLabel);
            sw.setOnClickListener(v -> {
                if (col != 0 && !TierManager.isPro(a)) {
                    TierManager.showProDialog(a, "Tinte de Color", this::rebuild);
                    return;
                }
                prefs.setCarTintColor(col);
                a.refreshCar();
                rebuild();
                Toast.makeText(a, "Color: " + tLabel, Toast.LENGTH_SHORT).show();
            });
            LinearLayout.LayoutParams lps = new LinearLayout.LayoutParams(sp.px(24), sp.px(24));
            lps.setMarginEnd(sp.px(6));
            tintRow.addView(sw, lps);
        }
        footer.addView(tintRow, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView sLbl = txt("Temporadas ★", 11f, true, 0xFFFDE68A);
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
        });
        footer.addView(seasSw);

        LinearLayout.LayoutParams lpF = new LinearLayout.LayoutParams(-1, -2);
        lpF.topMargin = sp.px(8);
        root.addView(footer, lpF);

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(Math.round(sp.widthPx * 0.94f), Math.round(sp.heightPx * 0.90f));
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

    private void rebuild() {
        catRow.removeAllViews();
        for (int i = 0; i < CATS.length; i++) {
            final String cat = CATS[i];
            boolean sel = cat.equals(selectedCat);
            TextView tv = txt(cat, 11.5f, true, sel ? 0xFF04101A : 0xFFE2E8F0);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(sp.px(12), sp.px(6), sp.px(12), sp.px(6));
            tv.setBackground(roundRect(sel ? 0xFF00F0FF : 0xFF141E30, sel ? 0xFF00F0FF : 0x33FFFFFF, sp.px(14)));
            tv.setOnClickListener(v -> {
                selectedCat = cat;
                rebuild();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, sp.px(34), 1f);
            if (i < CATS.length - 1) lp.setMarginEnd(sp.px(6));
            catRow.addView(tv, lp);
        }

        gridHost.removeAllViews();
        List<GarageManager.CarModel> all = GarageManager.catalog(a);
        List<GarageManager.CarModel> filtered = new ArrayList<>();
        for (GarageManager.CarModel m : all) {
            if ("Todos".equals(selectedCat) || m.category.equalsIgnoreCase(selectedCat)) {
                filtered.add(m);
            }
        }

        int cols = 3;
        for (int i = 0; i < filtered.size(); i += cols) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < cols; c++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, sp.px(138), 1f);
                if (c < cols - 1) lp.setMarginEnd(sp.px(8));
                if (i + c < filtered.size()) {
                    row.addView(carCard(filtered.get(i + c)), lp);
                } else {
                    row.addView(new View(a), lp);
                }
            }
            LinearLayout.LayoutParams lpR = new LinearLayout.LayoutParams(-1, -2);
            lpR.bottomMargin = sp.px(8);
            gridHost.addView(row, lpR);
        }
    }

    private View carCard(final GarageManager.CarModel m) {
        final boolean isPro = TierManager.isPro(a);
        final boolean locked = m.pro && !isPro;
        final boolean active = !prefs.useCustomCarPhoto() && m.id.equals(prefs.garageCarId());
        final boolean downloaded = GarageManager.isDownloaded(a, m);

        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(sp.px(10), sp.px(8), sp.px(10), sp.px(8));
        c.setBackground(roundRect(active ? 0x2A00F0FF : 0xCC0D1628,
                active ? 0xFF00F0FF : (m.pro ? 0x55F59E0B : 0x33FFFFFF), sp.px(14)));
        c.setClickable(true);

        // Top badges
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.addView(txt(m.category, 9.5f, true, 0xFF94A3B8), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView tier = txt(m.pro ? "PRO" : "GRATIS", 8.5f, true, m.pro ? 0xFF1A1200 : 0xFF04101A);
        tier.setPadding(sp.px(6), sp.px(2), sp.px(6), sp.px(2));
        tier.setBackground(roundRect(m.pro ? 0xFFF59E0B : 0xFF10B981, Color.TRANSPARENT, sp.px(8)));
        top.addView(tier);
        c.addView(top);

        // Preview image
        ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Bitmap preview = GarageManager.loadCarPreview(a, m);
        if (preview != null) {
            iv.setImageBitmap(preview);
        } else {
            iv.setImageResource(R.drawable.ic_car_placeholder);
            iv.setAlpha(m.ready ? 0.85f : 0.4f);
        }
        c.addView(iv, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Name + Action state
        TextView nm = txt(m.name, 12f, true, Color.WHITE);
        nm.setSingleLine(true);
        c.addView(nm);

        String st = active ? "● ACTIVO"
                : (!m.ready ? "Próximamente"
                : (locked ? "🔒 Desbloquear Pro"
                : (downloaded ? "Usar modelo" : "⬇ Descargar (~35 KB)")));
        int stCol = active ? 0xFF00F0FF : (!m.ready ? 0xFF64748B : (locked ? 0xFFFBBF24 : 0xFF34D399));
        c.addView(txt(st, 9.5f, true, stCol));

        c.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (!m.ready) {
                Toast.makeText(a, m.name + " estará disponible pronto en la nube", Toast.LENGTH_SHORT).show();
                return;
            }
            if (locked) {
                TierManager.showProDialog(a, m.name, this::rebuild);
                return;
            }
            if (downloaded) {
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
            });
        }
        a.refreshCar();
        rebuild();
    }

    private TextView pillBtn(String s, int bg, int fg, Runnable r) {
        TextView tv = txt(s, 11f, true, fg);
        tv.setPadding(sp.px(12), sp.px(7), sp.px(12), sp.px(7));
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
