package com.kazevel.os;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/**
 * Gestor unificado de Mapas Offline en 3 pestañas:
 *  - Países (.map vectoriales completos Mapsforge)
 *  - Ciudades y Zonas guardadas (teselas en caché persistente 400 MB)
 *  - Marcar radio en el mapa (selector interactivo circular)
 */
final class OfflineMapsDialog {

    interface OnPickRadius {
        void onStartPick();
    }

    interface OnZonesChanged {
        void onChanged();
    }

    private OfflineMapsDialog() { }

    static void show(final Activity a, final OnPickRadius onPick, final OnZonesChanged onChanged) {
        final float d = a.getResources().getDisplayMetrics().density;
        final SakuraDialog sd = new SakuraDialog(a, "Mapas Offline", 0.78f);
        final MapDownloader md = MapDownloader.get(a);
        final AreaTileDownloader ad = AreaTileDownloader.get(a);
        final LauncherPrefs prefs = new LauncherPrefs(a);

        final int[] tab = {0};
        final TextView[] tabBtns = new TextView[3];
        final String[] tabLabels = {"Países (.map)", "Ciudades / Zonas", "Marcar en Mapa"};
        final LinearLayout tabRow = sd.row();
        final TextView statusTv = makeTv(a, "", 11.5f, true, 0xFF38BDF8);
        final ProgressBar pb = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setVisibility(View.GONE);
        final LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);

        final Runnable[] renderRef = new Runnable[1];

        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView tb = makeBtn(a, tabLabels[i], 0xFF1E293B, Color.WHITE, d);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Math.round(38 * d), 1f);
            if (i < 2) lp.setMarginEnd(Math.round(6 * d));
            tb.setOnClickListener(v -> {
                if (idx == 2) {
                    sd.dismiss();
                    if (onPick != null) {
                        onPick.onStartPick();
                    } else {
                        Intent intent = new Intent(a, MapActivity.class);
                        intent.putExtra(MapActivity.EXTRA_PICK_OFFLINE_RADIUS, true);
                        a.startActivity(intent);
                    }
                    return;
                }
                tab[0] = idx;
                renderRef[0].run();
            });
            tabBtns[i] = tb;
            tabRow.addView(tb, lp);
        }

        sd.content.addView(statusTv);
        sd.content.addView(pb, new LinearLayout.LayoutParams(-1, Math.round(8 * d)));
        sd.content.addView(body, new LinearLayout.LayoutParams(-1, -2));

        renderRef[0] = () -> {
            for (int i = 0; i < 3; i++) {
                boolean active = (i == tab[0]);
                tabBtns[i].setBackground(round(active ? 0xFF0284C7 : 0xFF1E293B, active ? 0xFF38BDF8 : 0x33FFFFFF, 10 * d));
            }
            body.removeAllViews();

            if (tab[0] == 0) {
                body.addView(makeTv(a, "Descarga mapas vectoriales completos (nombres y calles sin internet). Puedes tener varios países instalados a la vez.", 10.5f, false, 0xFF94A3B8));
                for (final MapDownloader.Region r : MapDownloader.REGIONS) {
                    final boolean installed = md.isRegionInstalled(r.id);
                    final boolean downloading = md.running() && r.id.equals(md.activeRegionId());
                    LinearLayout row = cardRow(a, d);
                    LinearLayout info = new LinearLayout(a);
                    info.setOrientation(LinearLayout.VERTICAL);
                    info.addView(makeTv(a, r.name + "  ·  " + r.group, 13f, true, Color.WHITE));
                    String sub = installed
                            ? ("Instalado ✓  (" + Math.max(1L, md.regionSizeBytes(r.id) >> 20) + " MB)")
                            : (downloading ? "Descargando…" : ("Tamaño aprox. " + r.sizeLabel));
                    info.addView(makeTv(a, sub, 10.5f, false, installed ? 0xFF34D399 : 0xFF94A3B8));
                    row.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

                    if (downloading) {
                        TextView cancelBtn = makeBtn(a, "Cancelar", 0xFFDC2626, Color.WHITE, d);
                        cancelBtn.setOnClickListener(v -> md.cancel());
                        row.addView(cancelBtn);
                    } else if (installed) {
                        TextView delBtn = makeBtn(a, "Borrar", 0xFF334155, 0xFFFCA5A5, d);
                        delBtn.setOnClickListener(v -> {
                            md.deleteRegion(r.id);
                            Toast.makeText(a, r.name + " eliminado", Toast.LENGTH_SHORT).show();
                            if (onChanged != null) onChanged.onChanged();
                            renderRef[0].run();
                        });
                        row.addView(delBtn);
                    } else {
                        TextView dlBtn = makeBtn(a, "Descargar", 0xFF0284C7, Color.WHITE, d);
                        dlBtn.setOnClickListener(v -> {
                            if (md.running()) {
                                Toast.makeText(a, "Espera a que termine la descarga actual", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            md.startRegion(r);
                            renderRef[0].run();
                        });
                        row.addView(dlBtn);
                    }
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                    lp.topMargin = Math.round(6 * d);
                    body.addView(row, lp);
                }
            } else {
                List<AreaTileDownloader.SavedZone> saved = AreaTileDownloader.listZones(a);
                if (!saved.isEmpty()) {
                    body.addView(makeTv(a, "Zonas guardadas en caché (" + saved.size() + ")", 11.5f, true, 0xFF34D399));
                    for (final AreaTileDownloader.SavedZone z : saved) {
                        LinearLayout row = cardRow(a, d);
                        LinearLayout info = new LinearLayout(a);
                        info.setOrientation(LinearLayout.VERTICAL);
                        info.addView(makeTv(a, z.name, 12.5f, true, Color.WHITE));
                        info.addView(makeTv(a, String.format(Locale.US, "Radio %.0f km · %d teselas · %s",
                                z.radiusKm, z.tiles, MapStyles.label(z.styleId)), 10f, false, 0xFF94A3B8));
                        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));
                        TextView delBtn = makeBtn(a, "Quitar", 0xFF334155, 0xFFFCA5A5, d);
                        delBtn.setOnClickListener(v -> {
                            AreaTileDownloader.deleteZone(a, z.id);
                            renderRef[0].run();
                        });
                        row.addView(delBtn);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                        lp.topMargin = Math.round(5 * d);
                        body.addView(row, lp);
                    }
                }

                TextView hdr = makeTv(a, "Descargar ciudad en 1 toque", 11.5f, true, 0xFF38BDF8);
                hdr.setPadding(0, Math.round(10 * d), 0, Math.round(2 * d));
                body.addView(hdr);
                final String styleId = prefs.mapStyle();
                for (final AreaTileDownloader.CityPreset cp : AreaTileDownloader.CITY_PRESETS) {
                    int estTiles = AreaTileDownloader.estimateTileCount(cp.lat, cp.lon, cp.radiusKm);
                    int estMb = AreaTileDownloader.estimateSizeMb(estTiles);
                    LinearLayout row = cardRow(a, d);
                    LinearLayout info = new LinearLayout(a);
                    info.setOrientation(LinearLayout.VERTICAL);
                    info.addView(makeTv(a, cp.name, 12.5f, true, Color.WHITE));
                    info.addView(makeTv(a, String.format(Locale.US, "Radio %.0f km · ~%d MB (%d teselas)", cp.radiusKm, estMb, estTiles), 10f, false, 0xFF94A3B8));
                    row.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));
                    boolean thisBusy = ad.isRunning() && cp.name.equals(ad.activeZoneName());
                    TextView b = makeBtn(a, thisBusy ? "Cancelar" : "Bajar", thisBusy ? 0xFFDC2626 : 0xFF10B981, Color.WHITE, d);
                    b.setOnClickListener(v -> {
                        if (thisBusy) ad.cancel();
                        else if (ad.isRunning()) Toast.makeText(a, "Ya hay una zona descargándose", Toast.LENGTH_SHORT).show();
                        else ad.startZone(cp.name, cp.lat, cp.lon, cp.radiusKm, styleId);
                        renderRef[0].run();
                    });
                    row.addView(b);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                    lp.topMargin = Math.round(5 * d);
                    body.addView(row, lp);
                }
            }
        };

        md.setListener((done, total, msg, finished) -> {
            if (!sd.dialog.isShowing()) return;
            if (md.running() && total > 0) {
                int pct = (int) Math.min(100, done * 100 / total);
                pb.setVisibility(View.VISIBLE);
                pb.setProgress(pct);
                statusTv.setText(String.format(Locale.US, "País: %d%% (%d / %d MB)", pct, done >> 20, total >> 20));
            } else {
                pb.setVisibility(View.GONE);
                statusTv.setText(msg == null ? "" : msg);
                if (finished) {
                    if (onChanged != null) onChanged.onChanged();
                    renderRef[0].run();
                }
            }
        });

        ad.setListener((zoneName, done, total, msg, finished) -> {
            if (!sd.dialog.isShowing()) return;
            if (ad.isRunning() && total > 0) {
                int pct = Math.min(100, done * 100 / total);
                pb.setVisibility(View.VISIBLE);
                pb.setProgress(pct);
                statusTv.setText(zoneName + ": " + msg);
            } else {
                pb.setVisibility(View.GONE);
                statusTv.setText(msg == null ? "" : msg);
                if (finished) {
                    if (onChanged != null) onChanged.onChanged();
                    renderRef[0].run();
                }
            }
        });

        sd.dialog.setOnDismissListener(d2 -> {
            md.setListener(null);
            ad.setListener(null);
        });

        sd.fullButton("Cerrar", 0xFFFF2A54, v -> sd.dismiss());
        renderRef[0].run();
        sd.show();
    }

    private static LinearLayout cardRow(Activity a, float d) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Math.round(10 * d), Math.round(8 * d), Math.round(10 * d), Math.round(8 * d));
        row.setBackground(round(0xFF0F172A, 0x33FFFFFF, 12 * d));
        return row;
    }

    private static TextView makeTv(Activity a, String s, float sp, boolean bold, int color) {
        TextView tv = new TextView(a);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private static TextView makeBtn(Activity a, String s, int bg, int fg, float d) {
        TextView tv = makeTv(a, s, 11.5f, true, fg);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(Math.round(12 * d), Math.round(7 * d), Math.round(12 * d), Math.round(7 * d));
        tv.setBackground(round(bg, 0x44FFFFFF, 10 * d));
        return tv;
    }

    private static GradientDrawable round(int fill, int stroke, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(r);
        g.setStroke(1, stroke);
        return g;
    }
}
