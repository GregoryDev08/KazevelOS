package com.kazevel.os;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Pantalla "Mi Celular" (Kazevel Air) — Centro de control ampliado y personalizable.
 * Fiel a la estructura visual de mi_celular.jpeg con Modo Oscuro y Modo Claro reales,
 * chasis de smartphone realista (hw_phone_frame_*.webp), cuadricula paginada 2x3 o 2x4,
 * editor "Personalizar controles", Favoritos y Viajes/Valet siempre visibles juntos.
 */
final class PhoneHubDialog {

    private static final int GREEN = 0xFF10B981;
    private static final int AMBER = 0xFFF59E0B;
    private static final int CYAN = 0xFF0EA5E9;
    private static final int DANGER = 0xFFEF4444;

    private PhoneHubDialog() { }

    static void show(final Activity a, int initialTab) {
        if (a == null || a.isFinishing()) return;
        if (a instanceof WebHomeActivity) ((WebHomeActivity) a).hideAllEmbeddedWindows();

        final LauncherPrefs prefs = new LauncherPrefs(a);
        final boolean night = ThemeTokens.resolveNight(prefs, null);
        final boolean light = !night;
        UiPalette.apply(prefs.themeStyle(), light);

        final int bgShell = light ? 0xF7F1F5F9 : 0xF60C121D;
        final int cardBg = light ? 0xFFFFFFFF : 0xFF151E2E;
        final int cardBorder = light ? 0xFFCBD5E1 : 0xFF263449;
        final int txtMain = light ? 0xFF0F172A : 0xFFF8FAFC;
        final int txtMuted = light ? 0xFF64748B : 0xFF94A3B8;

        final Dialog dlg = new Dialog(a);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final ScreenProfile sp = ScreenProfile.of(a);

        final LinearLayout shell = new LinearLayout(a);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(px(a, 18), px(a, 14), px(a, 18), px(a, 14));
        shell.setBackground(pill(bgShell, cardBorder, px(a, 24), px(a, 1.5f)));

        final int[] pageIndex = {0};

        // 1) Encabezado
        final LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        final View dot = new View(a);
        final LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(px(a, 12), px(a, 12));
        dotLp.setMarginEnd(px(a, 10));
        header.addView(dot, dotLp);

        final LinearLayout titleWrap = new LinearLayout(a);
        titleWrap.setOrientation(LinearLayout.VERTICAL);
        final TextView titleTv = mkTxt(a, "Mi Celular", 18.5f, true, txtMain);
        final TextView subTv = mkTxt(a, "Sin enlace Bluetooth", 12f, false, txtMuted);
        titleWrap.addView(titleTv);
        titleWrap.addView(subTv);
        header.addView(titleWrap, new LinearLayout.LayoutParams(0, -2, 1f));

        final Runnable[] renderRef = new Runnable[1];

        TextView editBtn = mkChip(a, "Personalizar controles", light ? 0xFFE2E8F0 : 0xFF1F2B3E,
                cardBorder, txtMain, v -> showControlsEditor(a, prefs, () -> {
                    pageIndex[0] = 0;
                    if (renderRef[0] != null) renderRef[0].run();
                }));
        LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(-2, -2);
        editLp.setMarginEnd(px(a, 10));
        header.addView(editBtn, editLp);

        TextView closeTv = SakuraDialog.closeButton(a, dlg);
        header.addView(closeTv, new LinearLayout.LayoutParams(px(a, 38), px(a, 38)));
        shell.addView(header);

        View div = new View(a);
        div.setBackgroundColor(light ? 0x1A0F172A : 0x1FFFFFFF);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(-1, px(a, 1));
        divLp.topMargin = px(a, 10);
        divLp.bottomMargin = px(a, 12);
        shell.addView(div, divLp);

        // 2) Cuerpo: Chasis Smartphone izquierda + Notificaciones derecha
        final LinearLayout leftHost = new LinearLayout(a);
        leftHost.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout rightHost = new LinearLayout(a);
        rightHost.setOrientation(LinearLayout.VERTICAL);

        if (sp.mode == ScreenProfile.Mode.PORTRAIT) {
            ScrollView sv = new ScrollView(a);
            LinearLayout stack = new LinearLayout(a);
            stack.setOrientation(LinearLayout.VERTICAL);
            stack.addView(leftHost, new LinearLayout.LayoutParams(-1, -2));
            stack.addView(rightHost, new LinearLayout.LayoutParams(-1, -2));
            sv.addView(stack);
            shell.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            LinearLayout body = new LinearLayout(a);
            body.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, -1, 0.40f);
            lLp.setMarginEnd(px(a, 14));
            body.addView(leftHost, lLp);
            body.addView(rightHost, new LinearLayout.LayoutParams(0, -1, 0.60f));
            shell.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        }

        renderRef[0] = () -> {
            String dev = SppRemoteService.connectedDeviceName();
            boolean sppOn = !dev.isEmpty();
            PhoneBridgeStore.PhoneState ps = PhoneBridgeStore.state();
            String devKey = sppOn ? dev : "default";
            PhoneControlsCatalog.Config cfg = prefs.phoneControlsConfig(devKey);

            // Actualizar encabezado dinamico (sin datos de maqueta)
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            dg.setColor(sppOn ? GREEN : AMBER);
            dot.setBackground(dg);
            titleTv.setText(sppOn ? "Mi Celular · Conectado por Kazevel Air" : "Mi Celular · Desconectado");
            if (sppOn && ps != null) {
                StringBuilder sb = new StringBuilder();
                sb.append(ps.name);
                if (!ps.operator.isEmpty() || !ps.net.isEmpty()) {
                    sb.append(" · ").append(ps.operator);
                    if (!ps.operator.isEmpty() && !ps.net.isEmpty()) sb.append(' ');
                    sb.append(ps.net);
                }
                if (ps.battery >= 0) {
                    sb.append(" · ").append(ps.battery).append(ps.charging ? "% (cargando)" : "%");
                }
                subTv.setText(sb.toString());
            } else if (sppOn) {
                subTv.setText(dev + " · Sincronizando estado…");
            } else {
                subTv.setText("Enlaza Kazevel Air por Bluetooth para ver controles y notificaciones");
            }

            leftHost.removeAllViews();
            leftHost.addView(buildPhonePanel(a, prefs, ps, sppOn, devKey, cfg, pageIndex, light,
                    cardBg, cardBorder, txtMain, txtMuted, dlg, renderRef[0]));

            rightHost.removeAllViews();
            rightHost.addView(buildNotificationsPanel(a, prefs, sppOn, light, cardBg, cardBorder, txtMain, txtMuted, renderRef[0]));
        };

        final PhoneBridgeStore.Listener listener = new PhoneBridgeStore.Listener() {
            @Override public void onBridgeStateChanged() { renderRef[0].run(); }
            @Override public void onNewNotification(PhoneBridgeStore.PhoneNotif notif) { renderRef[0].run(); }
        };
        PhoneBridgeStore.addListener(listener);
        PhoneBridgeStore.markAllRead();
        dlg.setOnDismissListener(d -> PhoneBridgeStore.removeListener(listener));

        renderRef[0].run();

        dlg.setContentView(shell);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (sp.widthPx * 0.94f), (int) (sp.heightPx * 0.90f));
            w.setDimAmount(light ? 0.38f : 0.65f);
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        dlg.show();
        if (w != null) {
            FullscreenHelper.apply(w);
            w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
    }

    private static View buildPhonePanel(final Activity a, final LauncherPrefs prefs,
                                        final PhoneBridgeStore.PhoneState ps, final boolean sppOn,
                                        final String devKey, final PhoneControlsCatalog.Config cfg,
                                        final int[] pageIndex, final boolean light,
                                        int cardBg, int cardBorder, int txtMain, int txtMuted,
                                        final Dialog dlg, final Runnable rerender) {
        FrameLayout frameHost = new FrameLayout(a);
        frameHost.setLayoutParams(new LinearLayout.LayoutParams(-1, -1));

        // Fondo de pantalla del telefono dentro del marco realista
        LinearLayout screen = new LinearLayout(a);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setPadding(px(a, 14), px(a, 24), px(a, 14), px(a, 14));
        screen.setBackground(pill(light ? 0xFFF8FAFC : 0xFF0A101B, cardBorder, px(a, 28), px(a, 1.5f)));

        // Status bar real del celular dentro del chasis
        LinearLayout phoneBar = new LinearLayout(a);
        phoneBar.setOrientation(LinearLayout.HORIZONTAL);
        phoneBar.setGravity(Gravity.CENTER_VERTICAL);
        String timeStr = (ps != null && ps.phoneTimeMs > 0)
                ? new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(ps.phoneTimeMs))
                : new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        String netStr = ps != null && !ps.net.isEmpty() ? ps.net : (sppOn ? "BT" : "Sin enlace");
        String batStr = ps != null && ps.battery >= 0 ? (ps.battery + "%" + (ps.charging ? " +" : "")) : "--";
        phoneBar.addView(mkTxt(a, timeStr + " · " + netStr, 10.5f, true, txtMain),
                new LinearLayout.LayoutParams(0, -2, 1f));
        phoneBar.addView(mkTxt(a, batStr, 10.5f, true,
                ps != null && ps.charging ? GREEN : txtMuted));
        screen.addView(phoneBar);

        // Cuadricula paginada 2x3 (6) o 2x4 (8)
        int pages = cfg.pageCount();
        if (pageIndex[0] >= pages) pageIndex[0] = pages - 1;
        if (pageIndex[0] < 0) pageIndex[0] = 0;
        List<PhoneControlsCatalog.ControlDef> items = cfg.itemsForPage(pageIndex[0]);
        int rows = (cfg.pageSize == PhoneControlsCatalog.GRID_2X4) ? 4 : 3;

        LinearLayout grid = new LinearLayout(a);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, 0, 1f);
        glp.topMargin = px(a, 10);

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, 0, 1f);
            rlp.bottomMargin = px(a, 7);
            for (int c = 0; c < 2; c++) {
                int idx = r * 2 + c;
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -1, 1f);
                if (c == 0) tlp.setMarginEnd(px(a, 7));
                if (idx < items.size()) {
                    row.addView(buildControlTile(a, prefs, ps, sppOn, items.get(idx), light, txtMain, txtMuted, rerender), tlp);
                } else {
                    row.addView(new View(a), tlp);
                }
            }
            grid.addView(row, rlp);
        }
        screen.addView(grid, glp);

        // Controles de paginacion cuando hay mas de 1 pagina
        if (pages > 1) {
            LinearLayout pager = new LinearLayout(a);
            pager.setOrientation(LinearLayout.HORIZONTAL);
            pager.setGravity(Gravity.CENTER);
            pager.setPadding(0, px(a, 2), 0, px(a, 6));
            TextView prev = mkChip(a, "‹", light ? 0xFFE2E8F0 : 0xFF1F2A3A, cardBorder, txtMain, v -> {
                pageIndex[0] = (pageIndex[0] - 1 + pages) % pages;
                rerender.run();
            });
            pager.addView(prev);
            for (int i = 0; i < pages; i++) {
                View d = new View(a);
                GradientDrawable gd = new GradientDrawable();
                gd.setShape(GradientDrawable.OVAL);
                gd.setColor(i == pageIndex[0] ? CYAN : (light ? 0xFFCBD5E1 : 0xFF334155));
                d.setBackground(gd);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(px(a, 7), px(a, 7));
                dlp.leftMargin = px(a, 5);
                dlp.rightMargin = px(a, 5);
                pager.addView(d, dlp);
            }
            TextView next = mkChip(a, "›", light ? 0xFFE2E8F0 : 0xFF1F2A3A, cardBorder, txtMain, v -> {
                pageIndex[0] = (pageIndex[0] + 1) % pages;
                rerender.run();
            });
            pager.addView(next);
            screen.addView(pager);
        }

        // Favoritos (siempre visible cuando existan contactos reales)
        String favJson = prefs.favoriteContactsJson();
        LinearLayout favWrap = new LinearLayout(a);
        favWrap.setOrientation(LinearLayout.VERTICAL);
        try {
            JSONArray arr = new JSONArray(favJson);
            if (arr.length() > 0) {
                favWrap.addView(mkTxt(a, "Favoritos", 10.5f, true, txtMuted));
                LinearLayout fRow = new LinearLayout(a);
                fRow.setOrientation(LinearLayout.HORIZONTAL);
                fRow.setGravity(Gravity.CENTER_VERTICAL);
                fRow.setPadding(0, px(a, 4), 0, px(a, 6));
                int max = Math.min(4, arr.length());
                for (int i = 0; i < max; i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String nm = o.optString("name", "").trim();
                    final String num = o.optString("number", "").trim();
                    if (nm.isEmpty() || num.isEmpty()) continue;
                    fRow.addView(makeFavChip(a, nm, num, light, txtMain, sppOn));
                }
                favWrap.addView(fRow);
            }
        } catch (Exception ignored) { }
        screen.addView(favWrap);

        // Barra inferior del chasis: Viajes / Valet + Alarma (SIEMPRE visibles, sin excluirse con Favoritos)
        LinearLayout bottomRow = new LinearLayout(a);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView tripsBtn = mkChip(a, "Viajes / Valet", light ? 0xFFE2E8F0 : 0xFF1C2738,
                cardBorder, txtMain, v -> TripValetDialog.show(a));
        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(0, -2, 1f);
        if (prefs.btAlarmEnabled()) tblp.setMarginEnd(px(a, 6));
        bottomRow.addView(tripsBtn, tblp);
        if (prefs.btAlarmEnabled() && a instanceof WebHomeActivity) {
            TextView alarmBtn = mkChip(a, "Alarma", light ? 0xFFE2E8F0 : 0xFF1C2738,
                    cardBorder, txtMain, v -> AlarmMenuDialog.show((WebHomeActivity) a));
            bottomRow.addView(alarmBtn, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        screen.addView(bottomRow);

        frameHost.addView(screen, new FrameLayout.LayoutParams(-1, -1));

        // Superponer marco realista de smartphone generado con Dynamic Island transparente
        Bitmap bezel = ThemeAssets.load(a, light ? "hw_phone_frame_light.webp" : "hw_phone_frame_dark.webp");
        if (bezel != null) {
            ImageView iv = new ImageView(a);
            iv.setImageBitmap(bezel);
            iv.setScaleType(ImageView.ScaleType.FIT_XY);
            iv.setClickable(false);
            iv.setFocusable(false);
            frameHost.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        }
        return frameHost;
    }

    private static View buildControlTile(final Activity a, final LauncherPrefs prefs,
                                         final PhoneBridgeStore.PhoneState ps, final boolean sppOn,
                                         final PhoneControlsCatalog.ControlDef def, final boolean light,
                                         int txtMain, int txtMuted, final Runnable rerender) {
        boolean active = isControlActive(def.id, prefs, ps);
        String stateText = resolveStateLabel(def, prefs, ps, sppOn);
        int accent = def.accentColor;

        LinearLayout tile = new LinearLayout(a);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(px(a, 10), px(a, 8), px(a, 10), px(a, 8));

        int fill;
        int stroke;
        if (!sppOn && !PhoneControlsCatalog.MODE_LOCAL_RADIO.equals(def.actionMode)) {
            fill = light ? 0xFFE8EDF3 : 0xFF131B29;
            stroke = light ? 0xFFD0D9E4 : 0xFF233044;
        } else if (active) {
            fill = (accent & 0x00FFFFFF) | (light ? 0x26000000 : 0x36000000);
            stroke = accent;
        } else {
            fill = light ? 0xFFFFFFFF : 0xFF182233;
            stroke = light ? 0xFFCBD5E1 : 0xFF28364D;
        }
        tile.setBackground(pill(fill, stroke, px(a, 14), px(a, active ? 1.5f : 1.0f)));

        View indicator = new View(a);
        GradientDrawable ig = new GradientDrawable();
        ig.setShape(GradientDrawable.OVAL);
        ig.setColor(active ? accent : (light ? 0xFF94A3B8 : 0xFF475569));
        indicator.setBackground(ig);
        tile.addView(indicator, new LinearLayout.LayoutParams(px(a, 8), px(a, 8)));

        TextView nameTv = mkTxt(a, def.title, 12f, true,
                (!sppOn && !PhoneControlsCatalog.MODE_LOCAL_RADIO.equals(def.actionMode)) ? txtMuted : txtMain);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        nameTv.setPadding(0, px(a, 5), 0, px(a, 1));
        tile.addView(nameTv);

        TextView stTv = mkTxt(a, stateText, 9.8f, false, active ? accent : txtMuted);
        stTv.setSingleLine(true);
        stTv.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(stTv);

        tile.setClickable(true);
        tile.setOnClickListener(v -> handleControlTap(a, prefs, def, sppOn, rerender));
        return tile;
    }

    private static boolean isControlActive(String id, LauncherPrefs prefs, PhoneBridgeStore.PhoneState ps) {
        if ("voice_read".equals(id)) return prefs.bridgeAutoReadVoice();
        if ("privacy".equals(id)) return prefs.bridgeRadioPrivacy();
        if ("find_phone".equals(id)) return PhoneBridgeStore.isFindingPhone();
        if (ps == null) return false;
        switch (id) {
            case "torch": return ps.torchOn;
            case "dnd": return ps.dndOn;
            case "ringer": return "NORMAL".equalsIgnoreCase(ps.ringerMode);
            case "wifi": return ps.wifiOn;
            case "mobile_data": return ps.mobileDataOn;
            case "hotspot": return ps.hotspotOn;
            case "airplane": return ps.airplaneOn;
            case "bluetooth": return ps.btOn;
            case "nfc": return ps.nfcOn;
            case "location": return ps.locationOn;
            case "auto_sync": return ps.autoSyncOn;
            case "battery_saver": return ps.batterySaverOn;
            case "auto_rotate": return ps.autoRotateOn;
            case "dark_mode": return ps.darkModeOn;
            case "live_battery": return ps.battery > 20;
            case "live_signal": return !ps.net.isEmpty() && !"Sin red".equalsIgnoreCase(ps.net);
            case "live_hotspot": return ps.hotspotOn;
            default: return false;
        }
    }

    private static String resolveStateLabel(PhoneControlsCatalog.ControlDef def, LauncherPrefs prefs,
                                            PhoneBridgeStore.PhoneState ps, boolean sppOn) {
        if ("voice_read".equals(def.id)) return prefs.bridgeAutoReadVoice() ? "Auto · Activo" : "Manual";
        if ("privacy".equals(def.id)) return prefs.bridgeRadioPrivacy() ? "Contenido oculto" : "Visible";
        if (!sppOn) return "Sin enlace";
        if ("find_phone".equals(def.id)) return PhoneBridgeStore.isFindingPhone() ? "Sonando…" : "Hacer sonar";
        if (ps == null) return "Sincronizando…";
        switch (def.id) {
            case "torch": return ps.torchOn ? "Activo" : "Apagado";
            case "dnd": return ps.dndOn ? "Activo" : "Apagado";
            case "ringer":
                if ("VIBRATE".equalsIgnoreCase(ps.ringerMode)) return "Vibrar";
                if ("SILENT".equalsIgnoreCase(ps.ringerMode)) return "Silencio";
                return "Normal";
            case "media_vol": return ps.mediaVolPct >= 0 ? ps.mediaVolPct + "% · +10%" : "Ajustar volumen";
            case "brightness": return ps.brightnessPct >= 0 ? ps.brightnessPct + "% · Ajustar" : "Ajustar brillo";
            case "live_battery": return ps.battery >= 0 ? ps.battery + (ps.charging ? "% cargando" : "%") : "--";
            case "live_signal": return ps.net.isEmpty() ? "Sin red" : ps.net;
            case "live_hotspot": return ps.hotspotOn ? (ps.hotspotClients + " conectados") : "Apagado";
            default:
                boolean on = isControlActive(def.id, prefs, ps);
                if (def.isRestrictedSetting()) return (on ? "Activo · " : "Apagado · ") + "Abrir panel";
                return on ? "Activo" : "Apagado";
        }
    }

    private static void handleControlTap(Activity a, LauncherPrefs prefs, PhoneControlsCatalog.ControlDef def,
                                         boolean sppOn, Runnable rerender) {
        if ("voice_read".equals(def.id)) {
            prefs.setBridgeAutoReadVoice(!prefs.bridgeAutoReadVoice());
            rerender.run();
            return;
        }
        if ("privacy".equals(def.id)) {
            prefs.setBridgeRadioPrivacy(!prefs.bridgeRadioPrivacy());
            rerender.run();
            return;
        }
        if (!sppOn) {
            Toast.makeText(a, "Enlaza Kazevel Air por Bluetooth para usar este control", Toast.LENGTH_SHORT).show();
            return;
        }
        if (PhoneControlsCatalog.MODE_INFO_TILE.equals(def.actionMode)) {
            return;
        }
        if ("find_phone".equals(def.id)) {
            boolean next = !PhoneBridgeStore.isFindingPhone();
            PhoneBridgeStore.setFindingPhone(next);
            SppRemoteService.sendFindPhone(next);
            rerender.run();
            return;
        }
        if (!def.sppCmd.isEmpty()) {
            SppRemoteService.sendPhoneUtility(def.sppCmd);
            if (def.isRestrictedSetting()) {
                Toast.makeText(a, "Abriendo panel en el celular (" + def.title + ")", Toast.LENGTH_SHORT).show();
            }
        }
    }

    /** Editor visual para activar/desactivar, reordenar y elegir 2x3 o 2x4 en "Mi Celular". */
    static void showControlsEditor(final Activity a, final LauncherPrefs prefs, final Runnable onSaved) {
        String dev = SppRemoteService.connectedDeviceName();
        final String devKey = dev.isEmpty() ? "default" : dev;
        final PhoneControlsCatalog.Config[] working = {prefs.phoneControlsConfig(devKey)};

        final SakuraDialog sd = new SakuraDialog(a, "Personalizar controles",
                "MI CELULAR · KAZEVEL AIR", "Elige qué funciones mostrar y su orden", 0.72f);

        final LinearLayout densityRow = sd.row();
        final Button b6 = sd.button("6 por página (2×3)", CYAN, null);
        final Button b8 = sd.button("8 por página (2×4)", CYAN, null);
        sd.add(densityRow, b6);
        sd.add(densityRow, b8);

        final LinearLayout listWrap = new LinearLayout(a);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        sd.content.addView(listWrap, new LinearLayout.LayoutParams(-1, -2));

        final Runnable[] rebuild = new Runnable[1];
        b6.setOnClickListener(v -> { working[0] = working[0].withPageSize(PhoneControlsCatalog.GRID_2X3); rebuild[0].run(); });
        b8.setOnClickListener(v -> { working[0] = working[0].withPageSize(PhoneControlsCatalog.GRID_2X4); rebuild[0].run(); });

        rebuild[0] = () -> {
            sd.select(b6, working[0].pageSize == PhoneControlsCatalog.GRID_2X3, CYAN);
            sd.select(b8, working[0].pageSize == PhoneControlsCatalog.GRID_2X4, CYAN);
            listWrap.removeAllViews();

            // Primero los activos en orden actual con flechas subir/bajar
            TextView h1 = sd.text("Activos (" + working[0].enabledIds.size() + ")", 14, true);
            h1.setPadding(0, px(a, 6), 0, px(a, 4));
            listWrap.addView(h1);
            for (final String id : working[0].enabledIds) {
                PhoneControlsCatalog.ControlDef def = PhoneControlsCatalog.findById(id);
                if (def == null) continue;
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(px(a, 10), px(a, 5), px(a, 6), px(a, 5));
                row.setBackground(pill(UiPalette.surfaceMuted, UiPalette.border, px(a, 10), px(a, 1)));
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                rlp.bottomMargin = px(a, 4);

                TextView nm = sd.text(def.title + " · " + def.category, 14, true);
                row.addView(nm, new LinearLayout.LayoutParams(0, -2, 1f));
                row.addView(miniAct(a, "↑", v -> { working[0] = working[0].moveUp(id); rebuild[0].run(); }));
                row.addView(miniAct(a, "↓", v -> { working[0] = working[0].moveDown(id); rebuild[0].run(); }));
                row.addView(miniAct(a, "Quitar", v -> { working[0] = working[0].toggleEnabled(id); rebuild[0].run(); }));
                listWrap.addView(row, rlp);
            }

            // Catalogo disponible para activar
            TextView h2 = sd.text("Disponibles para agregar", 14, true);
            h2.setPadding(0, px(a, 10), 0, px(a, 4));
            listWrap.addView(h2);
            for (final PhoneControlsCatalog.ControlDef def : PhoneControlsCatalog.ALL_CONTROLS) {
                if (working[0].enabledIds.contains(def.id)) continue;
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(px(a, 10), px(a, 5), px(a, 6), px(a, 5));
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                rlp.bottomMargin = px(a, 3);
                String note = def.isRestrictedSetting() ? " (Abre panel)" : "";
                TextView nm = sd.text(def.title + " · " + def.category + note, 13.5f, false);
                nm.setTextColor(UiPalette.textSecondary);
                row.addView(nm, new LinearLayout.LayoutParams(0, -2, 1f));
                row.addView(miniAct(a, "+ Agregar", v -> { working[0] = working[0].toggleEnabled(def.id); rebuild[0].run(); }));
                listWrap.addView(row, rlp);
            }
        };

        LinearLayout foot = sd.row();
        sd.add(foot, sd.button("Restaurar por defecto", AMBER, v -> {
            working[0] = PhoneControlsCatalog.Config.defaults();
            rebuild[0].run();
        }));
        sd.add(foot, sd.solidButton("Guardar cambios", 0xFF0891B2, v -> {
            prefs.setPhoneControlsConfig(devKey, working[0]);
            if (onSaved != null) onSaved.run();
            sd.dismiss();
        }));
        rebuild[0].run();
        sd.show();
    }

    private static View buildNotificationsPanel(final Activity a, final LauncherPrefs prefs,
                                                final boolean sppOn, final boolean light,
                                                int cardBg, int cardBorder, int txtMain, int txtMuted,
                                                final Runnable rerender) {
        LinearLayout pane = new LinearLayout(a);
        pane.setOrientation(LinearLayout.VERTICAL);
        pane.setPadding(px(a, 14), px(a, 12), px(a, 14), px(a, 12));
        pane.setBackground(pill(cardBg, cardBorder, px(a, 20), px(a, 1)));

        List<PhoneBridgeStore.PhoneNotif> notifs = PhoneBridgeStore.snapshotNotifs();
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(mkTxt(a, "Notificaciones en vivo (" + notifs.size() + ")", 15f, true, txtMain),
                new LinearLayout.LayoutParams(0, -2, 1f));
        if (!notifs.isEmpty()) {
            top.addView(mkChip(a, "Limpiar todo", light ? 0xFFE2E8F0 : 0xFF1F2B3E, cardBorder, txtMain, v -> {
                PhoneBridgeStore.clearAll();
                rerender.run();
            }));
        }
        pane.addView(top);

        // Llamada activa
        PhoneBridgeStore.CallInfo call = PhoneBridgeStore.activeCall();
        if (call != null) {
            LinearLayout callCard = new LinearLayout(a);
            callCard.setOrientation(LinearLayout.HORIZONTAL);
            callCard.setGravity(Gravity.CENTER_VERTICAL);
            callCard.setPadding(px(a, 12), px(a, 10), px(a, 12), px(a, 10));
            callCard.setBackground(pill(0x2810B981, GREEN, px(a, 14), px(a, 1.5f)));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.topMargin = px(a, 8);
            callCard.addView(mkTxt(a, "Llamada: " + (call.name.isEmpty() ? call.number : call.name),
                    13.5f, true, txtMain), new LinearLayout.LayoutParams(0, -2, 1f));
            if ("RINGING".equalsIgnoreCase(call.state)) {
                callCard.addView(mkChip(a, "Contestar", GREEN, GREEN, Color.WHITE,
                        v -> SppRemoteService.sendPhoneUtility("call_answer")));
            }
            TextView hang = mkChip(a, "Colgar", DANGER, DANGER, Color.WHITE,
                    v -> SppRemoteService.sendPhoneUtility("call_end"));
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-2, -2);
            hlp.setMarginStart(px(a, 6));
            callCard.addView(hang, hlp);
            pane.addView(callCard, clp);
        }

        ScrollView sv = new ScrollView(a);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, px(a, 10), 0, 0);

        if (!sppOn) {
            LinearLayout empty = new LinearLayout(a);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(px(a, 18), px(a, 24), px(a, 18), px(a, 24));
            empty.setBackground(pill(light ? 0xFFF1F5F9 : 0xFF101827, cardBorder, px(a, 16), px(a, 1)));
            empty.addView(mkTxt(a, "Kazevel Air no está conectado", 14.5f, true, txtMain));
            TextView desc = mkTxt(a, "Abre Kazevel Air en tu teléfono y conéctalo por Bluetooth para recibir notificaciones y usar los controles.",
                    12f, false, txtMuted);
            desc.setGravity(Gravity.CENTER);
            desc.setPadding(0, px(a, 6), 0, px(a, 12));
            empty.addView(desc);
            empty.addView(mkChip(a, "Abrir ajustes Bluetooth", 0xFF0891B2, 0xFF0891B2, Color.WHITE, v -> {
                try {
                    a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
                } catch (Exception ignored) { }
            }));
            list.addView(empty);
        } else if (notifs.isEmpty()) {
            TextView emp = mkTxt(a, "No hay notificaciones pendientes.", 13f, false, txtMuted);
            emp.setPadding(px(a, 6), px(a, 18), px(a, 6), px(a, 18));
            list.addView(emp);
        } else {
            int max = Math.min(15, notifs.size());
            for (int i = 0; i < max; i++) {
                final PhoneBridgeStore.PhoneNotif n = notifs.get(i);
                LinearLayout card = new LinearLayout(a);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(px(a, 12), px(a, 10), px(a, 12), px(a, 10));
                card.setBackground(pill(light ? 0xFFF8FAFC : 0xFF1A2538, cardBorder, px(a, 14), px(a, 1)));
                LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2);
                nlp.bottomMargin = px(a, 8);

                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                TextView badge = mkTxt(a, n.app.substring(0, 1).toUpperCase(Locale.ROOT), 12f, true, Color.WHITE);
                badge.setGravity(Gravity.CENTER);
                badge.setBackground(pill(appBadgeColor(n.pkg), 0, px(a, 14), 0));
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(px(a, 28), px(a, 28));
                blp.setMarginEnd(px(a, 8));
                row.addView(badge, blp);

                LinearLayout meta = new LinearLayout(a);
                meta.setOrientation(LinearLayout.VERTICAL);
                meta.addView(mkTxt(a, n.title.isEmpty() ? n.app : n.title, 13f, true, txtMain));
                meta.addView(mkTxt(a, n.app + " · " + relativeTime(n.timeMs), 10f, false, txtMuted));
                row.addView(meta, new LinearLayout.LayoutParams(0, -2, 1f));

                row.addView(mkChip(a, "Leer", 0xFF0891B2, 0xFF0891B2, Color.WHITE,
                        v -> PhoneBridgeStore.speakNotification(a, n)));
                TextView dismiss = mkChip(a, "×", light ? 0xFFE2E8F0 : 0xFF263449, cardBorder, txtMain, v -> {
                    SppRemoteService.sendDismissNotif(n.id);
                    PhoneBridgeStore.removeById(n.id);
                    rerender.run();
                });
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, -2);
                dlp.setMarginStart(px(a, 6));
                row.addView(dismiss, dlp);
                card.addView(row);

                String bodyText = (n.privateMode || prefs.bridgeRadioPrivacy())
                        ? "Contenido oculto (modo Privacidad activo)"
                        : n.text;
                if (!bodyText.isEmpty()) {
                    TextView body = mkTxt(a, bodyText, 12f, false, txtMuted);
                    body.setMaxLines(2);
                    body.setEllipsize(TextUtils.TruncateAt.END);
                    body.setPadding(0, px(a, 6), 0, 0);
                    card.addView(body);
                }

                if (n.canReply && sppOn) {
                    LinearLayout qrRow = new LinearLayout(a);
                    qrRow.setOrientation(LinearLayout.HORIZONTAL);
                    qrRow.setPadding(0, px(a, 7), 0, 0);
                    for (final String reply : PhoneBridgeStore.QUICK_REPLIES) {
                        TextView chip = mkChip(a, reply, light ? 0xFFE2E8F0 : 0xFF243347, cardBorder, txtMain, v -> {
                            SppRemoteService.sendQuickReply(n.id, reply);
                            Toast.makeText(a, "Enviado: " + reply, Toast.LENGTH_SHORT).show();
                        });
                        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(-2, -2);
                        qlp.setMarginEnd(px(a, 6));
                        qrRow.addView(chip, qlp);
                    }
                    card.addView(qrRow);
                }
                list.addView(card, nlp);
            }
        }
        sv.addView(list);
        pane.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        return pane;
    }

    static void showQuickReplyPicker(final Activity a, final PhoneBridgeStore.PhoneNotif n) {
        if (a == null || n == null) return;
        SakuraDialog sd = new SakuraDialog(a, "Responder a " + (n.title.isEmpty() ? n.app : n.title),
                n.app, "Respuesta rápida por Kazevel Air", 0.56f);
        for (final String reply : PhoneBridgeStore.QUICK_REPLIES) {
            sd.fullButton(reply, 0xFF0891B2, v -> {
                SppRemoteService.sendQuickReply(n.id, reply);
                Toast.makeText(a, "Enviado: " + reply, Toast.LENGTH_SHORT).show();
                sd.dismiss();
            });
        }
        sd.show();
    }

    private static View makeFavChip(final Activity a, String name, final String num,
                                    boolean light, int txtMain, final boolean sppOn) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.CENTER);
        wrap.setPadding(px(a, 4), 0, px(a, 6), 0);
        TextView av = mkTxt(a, name.substring(0, 1).toUpperCase(Locale.ROOT), 12f, true, Color.WHITE);
        av.setGravity(Gravity.CENTER);
        av.setBackground(pill(CYAN, 0, px(a, 16), 0));
        wrap.addView(av, new LinearLayout.LayoutParams(px(a, 32), px(a, 32)));
        TextView nm = mkTxt(a, name, 9f, false, txtMain);
        nm.setMaxLines(1);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        wrap.addView(nm);
        wrap.setOnClickListener(v -> {
            if (!sppOn) {
                Toast.makeText(a, "Conecta Kazevel Air para marcar", Toast.LENGTH_SHORT).show();
                return;
            }
            SppRemoteService.sendPhoneUtility("call_dial", num);
        });
        return wrap;
    }

    private static int appBadgeColor(String pkg) {
        if (pkg == null) return 0xFF334155;
        if (pkg.contains("whatsapp")) return 0xFF10B981;
        if (pkg.contains("telegram")) return 0xFF0EA5E9;
        if (pkg.contains("instagram")) return 0xFFD97706;
        if (pkg.contains("orca") || pkg.contains("facebook")) return 0xFF2563EB;
        if (pkg.contains("dialer") || pkg.contains("phone")) return 0xFFEF4444;
        return 0xFF475569;
    }

    private static String relativeTime(long tsMs) {
        long diffS = Math.max(0L, (System.currentTimeMillis() - tsMs) / 1000L);
        if (diffS < 60) return "Hace un momento";
        if (diffS < 3600) return "Hace " + (diffS / 60) + " min";
        return "Hace " + (diffS / 3600) + " h";
    }

    private static TextView miniAct(Activity a, String text, View.OnClickListener l) {
        TextView tv = mkChip(a, text, UiPalette.panel, UiPalette.border, UiPalette.textPrimary, l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(px(a, 4));
        tv.setLayoutParams(lp);
        return tv;
    }

    private static TextView mkChip(Activity a, String text, int fill, int stroke, int fg, View.OnClickListener l) {
        TextView tv = mkTxt(a, text, 11f, true, fg);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(px(a, 10), px(a, 5), px(a, 10), px(a, 5));
        tv.setBackground(pill(fill, stroke, px(a, 10), px(a, 1)));
        tv.setClickable(true);
        tv.setOnClickListener(l);
        return tv;
    }

    private static TextView mkTxt(Activity a, String s, float sp, boolean bold, int col) {
        TextView tv = new TextView(a);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(col);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private static GradientDrawable pill(int fill, int stroke, int rad, int strokePx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(rad);
        if (stroke != 0 && strokePx > 0) g.setStroke(strokePx, stroke);
        return g;
    }

    private static int px(Activity a, float dp) {
        return Math.round(dp * a.getResources().getDisplayMetrics().density);
    }
}
