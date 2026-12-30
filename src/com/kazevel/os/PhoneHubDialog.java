package com.kazevel.os;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Panel unificado "Mi Celular" accesible desde la barra Liquid Glass (campana o batería)
 * y desde Ajustes. Incluye:
 *   1. Notificaciones entrantes del celular (leer en voz alta, respuestas rápidas, descartar).
 *   2. Estado del celular (batería, red, comparación de reloj, "Buscar mi celular", ajustes de voz/privacidad).
 */
final class PhoneHubDialog {

    private static final int TAB_NOTIFS = 0;
    private static final int TAB_PHONE = 1;

    private static final int CYAN = 0xFF06B6D4;
    private static final int GREEN = 0xFF10B981;
    private static final int AMBER = 0xFFF59E0B;
    private static final int PINK = 0xFFEC4899;
    private static final int SLATE = 0xFF334155;

    private PhoneHubDialog() { }

    static void show(final Activity a, int initialTab) {
        if (a == null || a.isFinishing()) return;
        if (a instanceof WebHomeActivity) ((WebHomeActivity) a).hideAllEmbeddedWindows();
        final SakuraDialog sd = new SakuraDialog(a, "Mi Celular", 0.76f);
        final LauncherPrefs prefs = new LauncherPrefs(a);

        // Pestañas
        LinearLayout tabsRow = sd.row();
        final Button tabNotifs = sd.button("Notificaciones", PINK, null);
        final Button tabPhone = sd.button("Estado y Control", CYAN, null);
        sd.add(tabsRow, tabNotifs);
        sd.add(tabsRow, tabPhone);

        final LinearLayout panelNotifs = makePanel(a);
        final LinearLayout panelPhone = makePanel(a);
        sd.content.addView(panelNotifs);
        sd.content.addView(panelPhone);

        final int[] curTab = {initialTab};
        final Runnable[] rebuild = new Runnable[1];

        rebuild[0] = () -> {
            styleTab(tabNotifs, curTab[0] == TAB_NOTIFS, PINK, sd);
            styleTab(tabPhone, curTab[0] == TAB_PHONE, CYAN, sd);
            panelNotifs.setVisibility(curTab[0] == TAB_NOTIFS ? View.VISIBLE : View.GONE);
            panelPhone.setVisibility(curTab[0] == TAB_PHONE ? View.VISIBLE : View.GONE);

            panelNotifs.removeAllViews();
            panelPhone.removeAllViews();

            buildNotifsPanel(a, sd, prefs, panelNotifs, rebuild[0]);
            buildPhonePanel(a, sd, prefs, panelPhone, rebuild[0]);
        };

        tabNotifs.setOnClickListener(v -> {
            curTab[0] = TAB_NOTIFS;
            PhoneBridgeStore.markAllRead();
            rebuild[0].run();
        });
        tabPhone.setOnClickListener(v -> {
            curTab[0] = TAB_PHONE;
            rebuild[0].run();
        });

        if (initialTab == TAB_NOTIFS) PhoneBridgeStore.markAllRead();
        rebuild[0].run();

        LinearLayout foot = sd.row();
        sd.add(foot, sd.button("Cerrar", SLATE, v -> sd.dismiss()));
        sd.show();
    }

    private static void buildNotifsPanel(
            final Activity a,
            final SakuraDialog sd,
            final LauncherPrefs prefs,
            LinearLayout host,
            final Runnable refresh
    ) {
        List<PhoneBridgeStore.PhoneNotif> list = PhoneBridgeStore.snapshotNotifs();
        boolean sppOn = !SppRemoteService.connectedDeviceName().isEmpty();

        if (!sppOn && list.isEmpty()) {
            host.addView(infoBox(a, sd, "Conecta Kazevel Air por Bluetooth en tu celular para recibir notificaciones aquí.", AMBER));
            return;
        }

        if (!list.isEmpty()) {
            LinearLayout topActions = makeRow(a, sd);
            Button clearBtn = sd.button("Limpiar todo", SLATE, v -> {
                PhoneBridgeStore.clearAll();
                refresh.run();
            });
            clearBtn.setTextSize(15f);
            sd.add(topActions, clearBtn);
            host.addView(topActions);
        }

        if (list.isEmpty()) {
            host.addView(infoBox(a, sd, "No hay notificaciones recientes.", CYAN));
            return;
        }

        SimpleDateFormat fmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
        int limit = Math.min(list.size(), 15);
        for (int i = 0; i < limit; i++) {
            final PhoneBridgeStore.PhoneNotif n = list.get(i);
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(sd.px(12), sd.px(10), sd.px(12), sd.px(10));
            card.setBackground(SakuraDialog.pill(0x28000000, 0x44FFFFFF, sd.px(14), sd.px(1)));
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cardLp.topMargin = sd.px(8);

            // Header: app + hora
            TextView hdr = new TextView(a);
            hdr.setText(n.app + "  ·  " + fmt.format(new Date(n.timeMs)));
            hdr.setTextColor(0xFF9FE8FF);
            hdr.setTextSize(12.5f);
            hdr.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(hdr);

            if (!n.title.isEmpty()) {
                TextView tvT = new TextView(a);
                tvT.setText(n.title);
                tvT.setTextColor(Color.WHITE);
                tvT.setTextSize(16f);
                tvT.setTypeface(Typeface.DEFAULT_BOLD);
                card.addView(tvT);
            }

            TextView tvBody = new TextView(a);
            boolean hidden = n.privateMode || prefs.bridgeRadioPrivacy();
            tvBody.setText(hidden ? "Contenido oculto (modo privacidad)" : (n.text.isEmpty() ? "(Sin texto)" : n.text));
            tvBody.setTextColor(hidden ? 0x99FFFFFF : 0xE6FFFFFF);
            tvBody.setTextSize(14f);
            tvBody.setPadding(0, sd.px(2), 0, sd.px(6));
            card.addView(tvBody);

            // Botones de acción
            LinearLayout actRow = makeRow(a, sd);
            Button btnRead = sd.button("Leer", CYAN, v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                PhoneBridgeStore.speakNotification(a, n);
            });
            btnRead.setTextSize(14f);
            btnRead.setPadding(sd.px(6), sd.px(6), sd.px(6), sd.px(6));
            sd.add(actRow, btnRead);

            if (n.canReply && sppOn) {
                Button btnReply = sd.button("Responder", GREEN, v -> showQuickReplyPicker(a, n));
                btnReply.setTextSize(14f);
                btnReply.setPadding(sd.px(6), sd.px(6), sd.px(6), sd.px(6));
                sd.add(actRow, btnReply);
            }

            Button btnDismiss = sd.button("Descartar", SLATE, v -> {
                SppRemoteService.sendDismissNotif(n.id);
                PhoneBridgeStore.removeById(n.id);
                refresh.run();
            });
            btnDismiss.setTextSize(14f);
            btnDismiss.setPadding(sd.px(6), sd.px(6), sd.px(6), sd.px(6));
            sd.add(actRow, btnDismiss);

            card.addView(actRow);
            host.addView(card, cardLp);
        }
    }

    private static void buildPhonePanel(
            final Activity a,
            final SakuraDialog sd,
            final LauncherPrefs prefs,
            LinearLayout host,
            final Runnable refresh
    ) {
        String devName = SppRemoteService.connectedDeviceName();
        PhoneBridgeStore.PhoneState st = PhoneBridgeStore.state();

        if (devName.isEmpty()) {
            host.addView(infoBox(a, sd, "Celular desconectado. Abre Kazevel Air y conéctate por Bluetooth SPP.", AMBER));
        } else {
            String batStr = (st != null && st.battery >= 0)
                    ? (st.battery + "%" + (st.charging ? " ⚡ Cargando" : ""))
                    : "--";
            String netStr = (st != null && !st.net.isEmpty())
                    ? (st.net + (st.operator.isEmpty() ? "" : " · " + st.operator))
                    : "Sin datos";
            host.addView(infoBox(a, sd,
                    "Conectado: " + devName + "\nBatería: " + batStr + "   |   Red: " + netStr,
                    GREEN));

            // Aviso si el reloj del radio está desfasado > 2 min respecto al celular
            if (st != null && st.phoneTimeMs > 0L) {
                long diffMin = Math.abs(System.currentTimeMillis() - st.phoneTimeMs) / 60_000L;
                if (diffMin >= 2) {
                    SimpleDateFormat tf = new SimpleDateFormat("HH:mm", Locale.getDefault());
                    host.addView(infoBox(a, sd,
                            "Aviso: el reloj del celular marca " + tf.format(new Date(st.phoneTimeMs))
                                    + " (diferencia de " + diffMin + " min con este radio).",
                            AMBER));
                }
            }

            // Botón Buscar mi celular
            boolean ringing = PhoneBridgeStore.isFindingPhone();
            LinearLayout findRow = makeRow(a, sd);
            Button btnFind = sd.button(ringing ? "Detener timbre" : "Buscar mi celular",
                    ringing ? PINK : AMBER, v -> {
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        boolean next = !PhoneBridgeStore.isFindingPhone();
                        if (!SppRemoteService.sendFindPhone(next)) {
                            Toast.makeText(a, "Sin conexión SPP con celular", Toast.LENGTH_SHORT).show();
                        } else {
                            PhoneBridgeStore.setFindingPhone(next);
                            refresh.run();
                        }
                    });
            sd.add(findRow, btnFind);
            host.addView(findRow);
        }

        // Opciones locales del radio
        LinearLayout opt1 = makeRow(a, sd);
        boolean autoRead = prefs.bridgeAutoReadVoice();
        Button btnAutoRead = sd.button("Auto-lectura voz: " + (autoRead ? "ON" : "OFF"),
                autoRead ? GREEN : SLATE, v -> {
                    prefs.setBridgeAutoReadVoice(!prefs.bridgeAutoReadVoice());
                    refresh.run();
                });
        sd.add(opt1, btnAutoRead);
        host.addView(opt1);

        LinearLayout opt2 = makeRow(a, sd);
        boolean priv = prefs.bridgeRadioPrivacy();
        Button btnPriv = sd.button("Modo privacidad en radio: " + (priv ? "ON" : "OFF"),
                priv ? CYAN : SLATE, v -> {
                    prefs.setBridgeRadioPrivacy(!prefs.bridgeRadioPrivacy());
                    refresh.run();
                });
        sd.add(opt2, btnPriv);
        host.addView(opt2);

        // Acceso rápido a utilidades del celular y viajes/valet
        LinearLayout utilRow = makeRow(a, sd);
        sd.add(utilRow, sd.button("Linterna ON/OFF", AMBER, v -> {
            if (!SppRemoteService.sendPhoneUtility("torch_toggle", "")) {
                Toast.makeText(a, "Sin conexión SPP con celular", Toast.LENGTH_SHORT).show();
            }
        }));
        sd.add(utilRow, sd.button("No Molestar", CYAN, v -> {
            if (!SppRemoteService.sendPhoneUtility("dnd_toggle", "")) {
                Toast.makeText(a, "Sin conexión SPP con celular", Toast.LENGTH_SHORT).show();
            }
        }));
        host.addView(utilRow);

        // Viajes y Modo Valet + Respaldo
        LinearLayout opt3 = makeRow(a, sd);
        sd.add(opt3, sd.button("Viajes / Valet", GREEN, v -> {
            sd.dismiss();
            TripValetDialog.show(a);
        }));
        if (prefs.btAlarmEnabled()) {
            sd.add(opt3, sd.button("Control de Alarma", PINK, v -> {
                sd.dismiss();
                if (a instanceof WebHomeActivity) AlarmMenuDialog.show((WebHomeActivity) a);
            }));
        }
        host.addView(opt3);

        // Favoritos rápidos (sincronizados desde el celular)
        try {
            org.json.JSONArray favs = new org.json.JSONArray(prefs.favoriteContactsJson());
            if (favs.length() > 0) {
                TextView ft = new TextView(a);
                ft.setText("Contactos favoritos");
                ft.setTextColor(0xFF9FE8FF);
                ft.setTextSize(13.5f);
                ft.setTypeface(Typeface.DEFAULT_BOLD);
                ft.setPadding(0, sd.px(10), 0, sd.px(4));
                host.addView(ft);

                for (int i = 0; i < Math.min(favs.length(), 4); i++) {
                    org.json.JSONObject c = favs.getJSONObject(i);
                    final String cname = c.optString("name", "Contacto");
                    final String cnum = c.optString("number", "");
                    if (cnum.isEmpty()) continue;
                    LinearLayout fr = makeRow(a, sd);
                    Button fb = sd.button("Llamar: " + cname, GREEN, v -> {
                        if (!SppRemoteService.sendPhoneUtility("call_dial", cnum)) {
                            Toast.makeText(a, "Sin conexión SPP con celular", Toast.LENGTH_SHORT).show();
                        }
                    });
                    fb.setTextSize(14f);
                    sd.add(fr, fb);
                    host.addView(fr);
                }
            }
        } catch (Exception ignored) { }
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

    private static View infoBox(Context c, SakuraDialog sd, String text, int color) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(14.5f);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(sd.px(12), sd.px(10), sd.px(12), sd.px(10));
        tv.setBackground(SakuraDialog.pill((color & 0x00FFFFFF) | 0x26000000, color, sd.px(14), sd.px(1)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = sd.px(8);
        tv.setLayoutParams(lp);
        return tv;
    }

    private static LinearLayout makePanel(Context c) {
        LinearLayout ll = new LinearLayout(c);
        ll.setOrientation(LinearLayout.VERTICAL);
        return ll;
    }

    private static LinearLayout makeRow(Context c, SakuraDialog sd) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = sd.px(8);
        row.setLayoutParams(lp);
        return row;
    }

    private static void styleTab(Button b, boolean selected, int color, SakuraDialog sd) {
        int fill = selected ? ((color & 0x00FFFFFF) | 0x55000000) : 0x1AFFFFFF;
        b.setBackground(SakuraDialog.pill(fill, selected ? color : 0x33FFFFFF, sd.px(14), sd.px(selected ? 2f : 1f)));
        b.setTextColor(selected ? Color.WHITE : 0xBBFFFFFF);
    }
}
