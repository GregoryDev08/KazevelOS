package com.kazevel.os;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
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
 * Cabina Móvil "Mi Celular" rediseñada (2 columnas estilo prototipo aprobado):
 *   - Izquierda (~38%): Marco realista de smartphone interactivo con barra de estado real,
 *     grilla 2×3 de controles rápidos ON/OFF (Linterna, No Molestar, Buscar, Timbre, Voz, Privacidad)
 *     y dock inferior de contactos favoritos + Valet/Alarma.
 *   - Derecha (~62%): Notificaciones en vivo con badge por app, "Leer" (TTS), "✕" descartar,
 *     respuestas rápidas inline en 1 toque y banner de llamada entrante/activa.
 */
final class PhoneHubDialog {

    private static final int BG_SHELL = 0xF5070C18;
    private static final int CARD_BG = 0xCC11192A;
    private static final int CYAN = 0xFF00E5FF;
    private static final int GREEN = 0xFF10B981;
    private static final int AMBER = 0xFFF59E0B;
    private static final int CRIMSON = 0xFFFF2A54;
    private static final int VIOLET = 0xFF8B5CF6;
    private static final int SLATE = 0xFF334155;
    private static final int MUTED = 0xFF94A3B8;

    private PhoneHubDialog() { }

    static void show(final Activity a, int initialTab) {
        if (a == null || a.isFinishing()) return;
        if (a instanceof WebHomeActivity) ((WebHomeActivity) a).hideAllEmbeddedWindows();

        final ScreenProfile sp = ScreenProfile.of(a);
        final LauncherPrefs prefs = new LauncherPrefs(a);
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout shell = new LinearLayout(a);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(sp.px(16), sp.px(12), sp.px(16), sp.px(12));
        shell.setBackground(roundRect(BG_SHELL, 0x5500E5FF, sp.px(22), Math.max(2, sp.px(1.5f))));

        // ---- Cabecera ----
        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(sp.px(2), 0, sp.px(2), sp.px(10));

        final View statusDot = new View(a);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(sp.px(10), sp.px(10));
        dotLp.setMarginEnd(sp.px(8));
        header.addView(statusDot, dotLp);

        final TextView titleTv = txt(a, "Mi Celular", 15.5f, true, Color.WHITE);
        header.addView(titleTv, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView btnClose = txt(a, "✕", 16f, true, 0xFFCBD5E1);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setBackground(roundRect(0x33FFFFFF, 0x22FFFFFF, sp.px(16), sp.px(1)));
        btnClose.setOnClickListener(v -> d.dismiss());
        header.addView(btnClose, new LinearLayout.LayoutParams(sp.px(34), sp.px(34)));
        shell.addView(header, new LinearLayout.LayoutParams(-1, -2));

        // Divisor sutil
        View div = new View(a);
        div.setBackgroundColor(0x22FFFFFF);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(-1, sp.px(1));
        divLp.bottomMargin = sp.px(10);
        shell.addView(div, divLp);

        // ---- Cuerpo 2 columnas (o apilado en vertical) ----
        boolean portrait = sp.mode == ScreenProfile.Mode.PORTRAIT;
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(portrait ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);

        final FrameLayout leftHost = new FrameLayout(a);
        final LinearLayout rightHost = new LinearLayout(a);
        rightHost.setOrientation(LinearLayout.VERTICAL);

        if (portrait) {
            ScrollView sv = new ScrollView(a);
            sv.setVerticalScrollBarEnabled(false);
            body.addView(leftHost, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
            rLp.topMargin = sp.px(12);
            body.addView(rightHost, rLp);
            sv.addView(body, new ScrollView.LayoutParams(-1, -2));
            shell.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, -1, 0.39f);
            lLp.setMarginEnd(sp.px(14));
            body.addView(leftHost, lLp);
            body.addView(rightHost, new LinearLayout.LayoutParams(0, -1, 0.61f));
            shell.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        }

        final Runnable[] renderRef = new Runnable[1];
        renderRef[0] = () -> {
            if (a.isFinishing() || !d.isShowing()) return;
            String devName = SppRemoteService.connectedDeviceName();
            boolean sppOn = !devName.isEmpty();
            statusDot.setBackground(oval(sppOn ? GREEN : AMBER));
            titleTv.setText(sppOn
                    ? ("Mi Celular · Conectado por Kazevel Air (" + devName + ")")
                    : "Mi Celular · Desconectado de Kazevel Air");

            leftHost.removeAllViews();
            leftHost.addView(buildPhoneMirror(a, d, sp, prefs, sppOn, renderRef[0]));

            rightHost.removeAllViews();
            buildNotificationsPane(a, sp, prefs, rightHost, sppOn, renderRef[0]);
        };

        final PhoneBridgeStore.Listener bridgeListener = new PhoneBridgeStore.Listener() {
            @Override public void onBridgeStateChanged() { renderRef[0].run(); }
            @Override public void onNewNotification(PhoneBridgeStore.PhoneNotif notif) { renderRef[0].run(); }
        };

        d.setOnDismissListener(dialog -> PhoneBridgeStore.removeListener(bridgeListener));
        d.setContentView(shell);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(Math.round(sp.widthPx * 0.94f), Math.round(sp.heightPx * 0.90f));
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        d.show();
        if (w != null) {
            FullscreenHelper.apply(w);
            w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        PhoneBridgeStore.markAllRead();
        PhoneBridgeStore.addListener(bridgeListener);
        renderRef[0].run();
    }

    /** Marco realista de smartphone con barra de estado real, grilla 2×3 ON/OFF y dock de favoritos. */
    private static View buildPhoneMirror(
            final Activity a,
            final Dialog d,
            final ScreenProfile sp,
            final LauncherPrefs prefs,
            final boolean sppOn,
            final Runnable refresh
    ) {
        final PhoneBridgeStore.PhoneState st = PhoneBridgeStore.state();
        final boolean ringing = PhoneBridgeStore.isFindingPhone();
        final boolean torchOn = st != null && st.torchOn;
        final boolean dndOn = st != null && st.dndOn;
        final String ringer = st != null ? st.ringerMode : "NORMAL";
        final boolean autoRead = prefs.bridgeAutoReadVoice();
        final boolean privacy = prefs.bridgeRadioPrivacy();

        LinearLayout bezel = new LinearLayout(a);
        bezel.setOrientation(LinearLayout.VERTICAL);
        bezel.setPadding(sp.px(10), sp.px(8), sp.px(10), sp.px(10));
        bezel.setBackground(roundRect(0xFF0A0F1C, 0x6694A3B8, sp.px(26), Math.max(2, sp.px(1.8f))));

        // Cámara punch-hole discreta
        View notch = new View(a);
        notch.setBackground(oval(0xFF020408));
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(sp.px(10), sp.px(10));
        nLp.gravity = Gravity.CENTER_HORIZONTAL;
        nLp.bottomMargin = sp.px(4);
        bezel.addView(notch, nLp);

        // Barra de estado del celular real
        LinearLayout pStatus = new LinearLayout(a);
        pStatus.setOrientation(LinearLayout.HORIZONTAL);
        pStatus.setGravity(Gravity.CENTER_VERTICAL);
        pStatus.setPadding(sp.px(6), 0, sp.px(6), sp.px(8));

        long timeMs = (st != null && st.phoneTimeMs > 0L) ? st.phoneTimeMs : System.currentTimeMillis();
        String hourStr = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(timeMs));
        String netStr = (st != null && !st.net.isEmpty()) ? st.net : (sppOn ? "BT" : "Offline");
        pStatus.addView(txt(a, hourStr + " · " + netStr, 10.5f, true, Color.WHITE),
                new LinearLayout.LayoutParams(0, -2, 1f));

        String opBat;
        int batCol = 0xFFE2E8F0;
        if (st != null && st.battery >= 0) {
            opBat = (st.operator.isEmpty() ? "" : (st.operator + " · "))
                    + st.battery + "%" + (st.charging ? " ⚡" : "");
            batCol = st.charging ? GREEN : (st.battery <= 15 ? CRIMSON : 0xFFE2E8F0);
        } else {
            opBat = sppOn ? "En línea" : "Sin enlace";
            batCol = sppOn ? GREEN : AMBER;
        }
        pStatus.addView(txt(a, opBat, 10f, true, batCol));
        bezel.addView(pStatus, new LinearLayout.LayoutParams(-1, -2));

        // Grilla 2×3 de tiles interactivos con estado real
        LinearLayout grid = new LinearLayout(a);
        grid.setOrientation(LinearLayout.VERTICAL);

        LinearLayout r1 = new LinearLayout(a);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.addView(phoneTile(a, sp, "🔦", "Linterna", torchOn ? "Encendida" : "Apagada",
                torchOn, AMBER, () -> {
                    if (!SppRemoteService.sendPhoneUtility("torch_toggle", "")) {
                        Toast.makeText(a, "Conecta Kazevel Air primero", Toast.LENGTH_SHORT).show();
                    }
                }), lpTile(sp.px(7)));
        r1.addView(phoneTile(a, sp, "🌙", "No Molestar", dndOn ? "Activo" : "Off",
                dndOn, VIOLET, () -> {
                    if (!SppRemoteService.sendPhoneUtility("dnd_toggle", "")) {
                        Toast.makeText(a, "Conecta Kazevel Air primero", Toast.LENGTH_SHORT).show();
                    }
                }), lpTile(0));
        grid.addView(r1, lpRow(sp.px(7)));

        LinearLayout r2 = new LinearLayout(a);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        r2.addView(phoneTile(a, sp, "📡", "Buscar Celular", ringing ? "Sonando…" : "Hacer sonar",
                ringing, CRIMSON, () -> {
                    boolean next = !PhoneBridgeStore.isFindingPhone();
                    if (!SppRemoteService.sendFindPhone(next)) {
                        Toast.makeText(a, "Conecta Kazevel Air primero", Toast.LENGTH_SHORT).show();
                    } else {
                        PhoneBridgeStore.setFindingPhone(next);
                        refresh.run();
                    }
                }), lpTile(sp.px(7)));
        String ringerLbl = "VIBRATE".equalsIgnoreCase(ringer) ? "Vibrar"
                : "SILENT".equalsIgnoreCase(ringer) ? "Silencio" : "Normal";
        boolean ringerHi = !"NORMAL".equalsIgnoreCase(ringer);
        r2.addView(phoneTile(a, sp, "🔔", "Timbre", ringerLbl,
                true, ringerHi ? AMBER : CYAN, () -> {
                    if (!SppRemoteService.sendPhoneUtility("ringer_cycle", "")) {
                        Toast.makeText(a, "Conecta Kazevel Air primero", Toast.LENGTH_SHORT).show();
                    }
                }), lpTile(0));
        grid.addView(r2, lpRow(sp.px(7)));

        LinearLayout r3 = new LinearLayout(a);
        r3.setOrientation(LinearLayout.HORIZONTAL);
        r3.addView(phoneTile(a, sp, "🔊", "Lectura Voz", autoRead ? "Auto ON" : "Manual",
                autoRead, GREEN, () -> {
                    prefs.setBridgeAutoReadVoice(!prefs.bridgeAutoReadVoice());
                    refresh.run();
                }), lpTile(sp.px(7)));
        r3.addView(phoneTile(a, sp, "🙈", "Privacidad", privacy ? "Oculto" : "Visible",
                privacy, 0xFF64748B, () -> {
                    prefs.setBridgeRadioPrivacy(!prefs.bridgeRadioPrivacy());
                    refresh.run();
                }), lpTile(0));
        grid.addView(r3, lpRow(sp.px(8)));

        bezel.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Dock inferior del smartphone: Contactos favoritos + Valet/Alarma
        LinearLayout favRow = new LinearLayout(a);
        favRow.setOrientation(LinearLayout.HORIZONTAL);
        favRow.setGravity(Gravity.CENTER);
        favRow.setPadding(sp.px(4), sp.px(6), sp.px(4), sp.px(2));
        favRow.setBackground(roundRect(0x9911192A, 0x22FFFFFF, sp.px(16), sp.px(1)));

        int addedFavs = 0;
        try {
            JSONArray favs = new JSONArray(prefs.favoriteContactsJson());
            int[] avatarCols = {GREEN, CYAN, AMBER, CRIMSON};
            for (int i = 0; i < favs.length() && addedFavs < 4; i++) {
                JSONObject c = favs.optJSONObject(i);
                if (c == null) continue;
                final String cname = c.optString("name", "").trim();
                final String cnum = c.optString("number", "").trim();
                if (cnum.isEmpty()) continue;
                favRow.addView(favAvatar(a, sp, cname.isEmpty() ? "C" : cname, avatarCols[addedFavs % avatarCols.length], () -> {
                    if (!SppRemoteService.sendPhoneUtility("call_dial", cnum)) {
                        Toast.makeText(a, "Sin conexión con celular", Toast.LENGTH_SHORT).show();
                    }
                }), new LinearLayout.LayoutParams(0, -2, 1f));
                addedFavs++;
            }
        } catch (Exception ignored) { }

        if (addedFavs == 0) {
            favRow.addView(miniPill(a, sp, "Viajes / Valet", GREEN, () -> {
                d.dismiss();
                TripValetDialog.show(a);
            }), lpTile(prefs.btAlarmEnabled() ? sp.px(6) : 0));
            if (prefs.btAlarmEnabled()) {
                favRow.addView(miniPill(a, sp, "Alarma", CRIMSON, () -> {
                    d.dismiss();
                    if (a instanceof WebHomeActivity) AlarmMenuDialog.show((WebHomeActivity) a);
                }), lpTile(0));
            }
        }
        bezel.addView(favRow, new LinearLayout.LayoutParams(-1, -2));

        // Aviso de desfase horario si difiere >= 2 min
        if (st != null && st.phoneTimeMs > 0L) {
            long diffMin = Math.abs(System.currentTimeMillis() - st.phoneTimeMs) / 60_000L;
            if (diffMin >= 2) {
                TextView warn = txt(a, "Reloj radio desfasado " + diffMin + " min vs celular", 9.5f, true, AMBER);
                warn.setGravity(Gravity.CENTER);
                warn.setPadding(0, sp.px(4), 0, 0);
                bezel.addView(warn);
            }
        }

        return bezel;
    }

    private static View phoneTile(
            Context c,
            ScreenProfile sp,
            String emoji,
            String title,
            String sub,
            boolean active,
            int accent,
            final Runnable onTap
    ) {
        LinearLayout tile = new LinearLayout(c);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(sp.px(6), sp.px(8), sp.px(6), sp.px(8));
        int fill = active ? withAlpha(accent, 0x38) : 0xCC121A2C;
        int stroke = active ? accent : 0x26FFFFFF;
        tile.setBackground(roundRect(fill, stroke, sp.px(14), Math.max(1, sp.px(active ? 1.5f : 1f))));
        tile.setClickable(true);
        tile.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            onTap.run();
        });

        TextView icon = txt(c, emoji, 18f, false, Color.WHITE);
        tile.addView(icon);
        TextView t = txt(c, title, 10.5f, true, Color.WHITE);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(t);
        TextView s = txt(c, sub, 9.5f, active, active ? accent : MUTED);
        s.setSingleLine(true);
        tile.addView(s);
        return tile;
    }

    private static View favAvatar(Context c, ScreenProfile sp, String name, int accent, Runnable onTap) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setClickable(true);
        col.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            onTap.run();
        });

        TextView circle = txt(c, name.substring(0, 1).toUpperCase(Locale.ROOT), 13f, true, Color.WHITE);
        circle.setGravity(Gravity.CENTER);
        circle.setBackground(oval(withAlpha(accent, 0xCC)));
        col.addView(circle, new LinearLayout.LayoutParams(sp.px(32), sp.px(32)));

        String shortName = name.contains(" ") ? name.substring(0, name.indexOf(' ')) : name;
        TextView lbl = txt(c, shortName, 9.5f, false, 0xFFE2E8F0);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setPadding(0, sp.px(2), 0, 0);
        col.addView(lbl);
        return col;
    }

    private static View miniPill(Context c, ScreenProfile sp, String label, int accent, Runnable onTap) {
        TextView tv = txt(c, label, 10.5f, true, Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(sp.px(8), sp.px(7), sp.px(8), sp.px(7));
        tv.setBackground(roundRect(withAlpha(accent, 0x33), accent, sp.px(11), sp.px(1)));
        tv.setOnClickListener(v -> onTap.run());
        return tv;
    }

    /** Columna derecha: llamada activa + tarjetas de notificaciones con respuestas rápidas inline. */
    private static void buildNotificationsPane(
            final Activity a,
            final ScreenProfile sp,
            final LauncherPrefs prefs,
            LinearLayout host,
            final boolean sppOn,
            final Runnable refresh
    ) {
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, 0, 0, sp.px(8));
        top.addView(txt(a, "Notificaciones en vivo", 14.5f, true, Color.WHITE),
                new LinearLayout.LayoutParams(0, -2, 1f));

        final List<PhoneBridgeStore.PhoneNotif> list = PhoneBridgeStore.snapshotNotifs();
        if (!list.isEmpty()) {
            TextView clear = txt(a, "Limpiar todo", 10.5f, true, 0xFFCBD5E1);
            clear.setPadding(sp.px(10), sp.px(5), sp.px(10), sp.px(5));
            clear.setBackground(roundRect(0x28FFFFFF, 0x33FFFFFF, sp.px(12), sp.px(1)));
            clear.setOnClickListener(v -> {
                PhoneBridgeStore.clearAll();
                refresh.run();
            });
            top.addView(clear);
        }
        host.addView(top);

        // Banner destacado de llamada activa/entrante
        PhoneBridgeStore.CallInfo call = PhoneBridgeStore.activeCall();
        if (call != null && sppOn) {
            LinearLayout callCard = new LinearLayout(a);
            callCard.setOrientation(LinearLayout.HORIZONTAL);
            callCard.setGravity(Gravity.CENTER_VERTICAL);
            callCard.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));
            callCard.setBackground(roundRect(0x4410B981, GREEN, sp.px(14), sp.px(1.5f)));
            LinearLayout cInfo = new LinearLayout(a);
            cInfo.setOrientation(LinearLayout.VERTICAL);
            cInfo.addView(txt(a, "RINGING".equalsIgnoreCase(call.state) ? "📞 Llamada entrante" : "📞 Llamada en curso",
                    11f, true, 0xFF6EE7B7));
            String caller = !call.name.isEmpty() ? call.name : (!call.number.isEmpty() ? call.number : "Número desconocido");
            cInfo.addView(txt(a, caller, 14f, true, Color.WHITE));
            callCard.addView(cInfo, new LinearLayout.LayoutParams(0, -2, 1f));
            if ("RINGING".equalsIgnoreCase(call.state)) {
                TextView ans = txt(a, "Contestar", 11f, true, 0xFF042F1E);
                ans.setPadding(sp.px(10), sp.px(7), sp.px(10), sp.px(7));
                ans.setBackground(roundRect(GREEN, GREEN, sp.px(10), 0));
                ans.setOnClickListener(v -> SppRemoteService.sendPhoneUtility("call_answer", ""));
                LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-2, -2);
                aLp.setMarginEnd(sp.px(6));
                callCard.addView(ans, aLp);
            }
            TextView end = txt(a, "Colgar", 11f, true, Color.WHITE);
            end.setPadding(sp.px(10), sp.px(7), sp.px(10), sp.px(7));
            end.setBackground(roundRect(CRIMSON, CRIMSON, sp.px(10), 0));
            end.setOnClickListener(v -> SppRemoteService.sendPhoneUtility("call_end", ""));
            callCard.addView(end);
            LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(-1, -2);
            ccLp.bottomMargin = sp.px(8);
            host.addView(callCard, ccLp);
        }

        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout items = new LinearLayout(a);
        items.setOrientation(LinearLayout.VERTICAL);

        if (list.isEmpty()) {
            LinearLayout empty = new LinearLayout(a);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(sp.px(16), sp.px(30), sp.px(16), sp.px(30));
            empty.setBackground(roundRect(CARD_BG, 0x22FFFFFF, sp.px(16), sp.px(1)));
            empty.addView(txt(a, sppOn ? "✨ Sin notificaciones pendientes" : "📡 Conecta Kazevel Air por Bluetooth",
                    13.5f, true, Color.WHITE));
            TextView es = txt(a, sppOn
                    ? "Cuando lleguen mensajes de WhatsApp, Telegram o llamadas, aparecerán aquí."
                    : "Abre Kazevel Air en tu celular y conéctalo a este radio para activar la Cabina Móvil.",
                    11f, false, MUTED);
            es.setGravity(Gravity.CENTER);
            es.setPadding(0, sp.px(6), 0, 0);
            empty.addView(es);
            items.addView(empty);
        } else {
            SimpleDateFormat fmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
            int limit = Math.min(list.size(), 15);
            for (int i = 0; i < limit; i++) {
                final PhoneBridgeStore.PhoneNotif n = list.get(i);
                int appCol = appAccentColor(n.app, n.pkg);

                LinearLayout card = new LinearLayout(a);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(sp.px(12), sp.px(10), sp.px(12), sp.px(10));
                card.setBackground(roundRect(CARD_BG, withAlpha(appCol, 0x55), sp.px(15), sp.px(1.2f)));

                LinearLayout rowTop = new LinearLayout(a);
                rowTop.setOrientation(LinearLayout.HORIZONTAL);
                rowTop.setGravity(Gravity.CENTER_VERTICAL);

                TextView appBadge = txt(a, n.app.substring(0, 1).toUpperCase(Locale.ROOT), 12f, true, Color.WHITE);
                appBadge.setGravity(Gravity.CENTER);
                appBadge.setBackground(roundRect(appCol, Color.TRANSPARENT, sp.px(9), 0));
                LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(sp.px(28), sp.px(28));
                abLp.setMarginEnd(sp.px(10));
                rowTop.addView(appBadge, abLp);

                LinearLayout meta = new LinearLayout(a);
                meta.setOrientation(LinearLayout.VERTICAL);
                String headline = n.title.isEmpty() ? n.app : n.title;
                TextView tvH = txt(a, headline, 13f, true, Color.WHITE);
                tvH.setSingleLine(true);
                tvH.setEllipsize(TextUtils.TruncateAt.END);
                meta.addView(tvH);
                meta.addView(txt(a, n.app + " · " + fmt.format(new Date(n.timeMs)), 9.5f, false, MUTED));
                rowTop.addView(meta, new LinearLayout.LayoutParams(0, -2, 1f));

                TextView btnRead = txt(a, "🔊 Leer", 10f, true, CYAN);
                btnRead.setPadding(sp.px(9), sp.px(5), sp.px(9), sp.px(5));
                btnRead.setBackground(roundRect(0x2200E5FF, 0x6600E5FF, sp.px(10), sp.px(1)));
                btnRead.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    PhoneBridgeStore.speakNotification(a, n);
                });
                LinearLayout.LayoutParams lrLp = new LinearLayout.LayoutParams(-2, -2);
                lrLp.setMarginEnd(sp.px(6));
                rowTop.addView(btnRead, lrLp);

                TextView btnX = txt(a, "✕", 12f, true, MUTED);
                btnX.setGravity(Gravity.CENTER);
                btnX.setOnClickListener(v -> {
                    SppRemoteService.sendDismissNotif(n.id);
                    PhoneBridgeStore.removeById(n.id);
                    refresh.run();
                });
                rowTop.addView(btnX, new LinearLayout.LayoutParams(sp.px(26), sp.px(26)));
                card.addView(rowTop);

                boolean hidden = n.privateMode || prefs.bridgeRadioPrivacy();
                TextView tvMsg = txt(a,
                        hidden ? "Contenido oculto (modo privacidad)" : (n.text.isEmpty() ? "(Sin texto)" : n.text),
                        11.5f, false, hidden ? 0x88FFFFFF : 0xFFE2E8F0);
                tvMsg.setMaxLines(2);
                tvMsg.setEllipsize(TextUtils.TruncateAt.END);
                tvMsg.setPadding(sp.px(38), sp.px(4), 0, 0);
                card.addView(tvMsg);

                // Respuestas rápidas inline en 1 toque
                if (n.canReply && sppOn) {
                    LinearLayout replies = new LinearLayout(a);
                    replies.setOrientation(LinearLayout.HORIZONTAL);
                    replies.setPadding(sp.px(38), sp.px(7), 0, 0);
                    String[] chips = {"Voy manejando", "Llego en 10 min", "Te llamo luego"};
                    for (int k = 0; k < chips.length; k++) {
                        final String reply = chips[k];
                        TextView chip = txt(a, reply, 9.5f, true, 0xFFE2E8F0);
                        chip.setSingleLine(true);
                        chip.setPadding(sp.px(9), sp.px(5), sp.px(9), sp.px(5));
                        chip.setBackground(roundRect(0x28FFFFFF, 0x44FFFFFF, sp.px(12), sp.px(1)));
                        chip.setOnClickListener(v -> {
                            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                            if (SppRemoteService.sendQuickReply(n.id, reply)) {
                                Toast.makeText(a, "Enviado: " + reply, Toast.LENGTH_SHORT).show();
                            }
                        });
                        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(-2, -2);
                        if (k < chips.length - 1) cpLp.setMarginEnd(sp.px(6));
                        replies.addView(chip, cpLp);
                    }
                    card.addView(replies);
                }

                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, -2);
                cLp.bottomMargin = sp.px(8);
                items.addView(card, cLp);
            }
        }

        scroll.addView(items, new ScrollView.LayoutParams(-1, -2));
        host.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    static void showQuickReplyPicker(final Activity a, final PhoneBridgeStore.PhoneNotif notif) {
        final SakuraDialog sd = new SakuraDialog(a, "Responder a " + (notif.title.isEmpty() ? notif.app : notif.title), 0.62f);
        for (final String reply : PhoneBridgeStore.QUICK_REPLIES) {
            sd.fullButton(reply, GREEN, v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (SppRemoteService.sendQuickReply(notif.id, reply)) {
                    Toast.makeText(a, "Enviando: " + reply, Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(a, "Sin conexión SPP con celular", Toast.LENGTH_SHORT).show();
                }
                sd.dismiss();
            });
        }
        sd.fullButton("Cancelar", SLATE, v -> sd.dismiss());
        sd.show();
    }

    private static int appAccentColor(String app, String pkg) {
        String s = (app + " " + pkg).toLowerCase(Locale.ROOT);
        if (s.contains("whatsapp")) return 0xFF22C55E;
        if (s.contains("telegram")) return 0xFF38BDF8;
        if (s.contains("instagram")) return 0xFFEC4899;
        if (s.contains("messenger") || s.contains("facebook")) return 0xFF3B82F6;
        if (s.contains("llamada") || s.contains("phone") || s.contains("dialer") || s.contains("telecom")) return CRIMSON;
        return 0xFF6366F1;
    }

    private static TextView txt(Context c, String s, float spSz, boolean bold, int color) {
        TextView tv = new TextView(c);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSz);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private static GradientDrawable roundRect(int fill, int stroke, int r, int sw) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(r);
        if (sw > 0) g.setStroke(sw, stroke);
        return g;
    }

    private static GradientDrawable oval(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    private static int withAlpha(int c, int alpha) {
        return Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c));
    }

    private static LinearLayout.LayoutParams lpTile(int endPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMarginEnd(endPx);
        return lp;
    }

    private static LinearLayout.LayoutParams lpRow(int botPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = botPx;
        return lp;
    }
}
