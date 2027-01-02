package com.kazevel.os;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Barra inferior unificada para todos los temas de Kazevel OS:
 * - Izquierda (ESTRICTAMENTE OPCIONAL): ABRIR / CERRAR solo si el usuario lo activa en Ajustes.
 *   Cuando esta desactivado se oculta completamente y el dock se centra sin espacios vacios.
 * - Centro: Telefono, EQ, Radio, Musica/BT Audio, Apps, Ajustes.
 * - Derecha: Mi Celular y Garaje (elimina duplicados sueltos en la esquina superior derecha).
 */
final class UnifiedDockBar extends LinearLayout {

    private final WebHomeActivity host;
    private final LinearLayout alarmWrap;
    private final LinearLayout centerDock;
    private final LinearLayout rightDock;
    private final TextView btnLock, btnUnlock, btnPhoneHub, btnGarage;
    private final ImageView[] centerIcons = new ImageView[6];
    private final TextView[] centerLabels = new TextView[6];

    UnifiedDockBar(final WebHomeActivity host) {
        super(host);
        this.host = host;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(px(12), px(4), px(12), px(6));

        // 1) Bloque izquierdo OPCIONAL: ABRIR / CERRAR
        alarmWrap = new LinearLayout(host);
        alarmWrap.setOrientation(HORIZONTAL);
        alarmWrap.setGravity(Gravity.CENTER_VERTICAL);
        alarmWrap.setPadding(px(6), px(4), px(6), px(4));

        btnUnlock = makeAlarmChip(host, "ABRIR", 0xFF10B981,
                v -> SppRemoteService.sendAlarmCommand("unlock"));
        btnLock = makeAlarmChip(host, "CERRAR", 0xFFEF4444,
                v -> SppRemoteService.sendAlarmCommand("lock"));
        alarmWrap.addView(btnUnlock, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        View divA = new View(host);
        LayoutParams divLp = new LayoutParams(px(1), px(22));
        divLp.leftMargin = px(4);
        divLp.rightMargin = px(4);
        alarmWrap.addView(divA, divLp);
        alarmWrap.addView(btnLock, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        addView(alarmWrap, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));

        // Separador izquierdo flexible para equilibrar/centrar cuando ABRIR/CERRAR esta oculto
        addView(new View(host), new LayoutParams(0, 1, 1f));

        // 2) Centro: 6 accesos unificados
        centerDock = new LinearLayout(host);
        centerDock.setOrientation(HORIZONTAL);
        centerDock.setGravity(Gravity.CENTER);
        centerDock.setPadding(px(10), px(4), px(10), px(4));

        int[] iconRes = {
                R.drawable.nv_phone,
                R.drawable.nv_equalizer,
                R.drawable.nv_radio,
                R.drawable.nv_music,
                R.drawable.nv_grid,
                R.drawable.nv_gear
        };
        String[] labels = {"TELÉFONO", "EQ", "RADIO", "MÚSICA", "APPS", "AJUSTES"};
        View.OnClickListener[] clicks = {
                v -> host.openSlot(LauncherPrefs.SHORTCUT_PHONE, "Teléfono"),
                v -> host.openSlot(LauncherPrefs.SHORTCUT_EQ, "Ecualizador"),
                v -> host.openSlot(LauncherPrefs.SHORTCUT_RADIO, "Radio"),
                v -> host.openSlot(LauncherPrefs.SHORTCUT_LOCAL, "Música"),
                v -> HomeDialogs.showAppDrawer(host),
                v -> HomeDialogs.showSettings(host)
        };
        for (int i = 0; i < 6; i++) {
            LinearLayout item = new LinearLayout(host);
            item.setOrientation(VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(px(12), px(2), px(12), px(2));
            item.setClickable(true);
            item.setOnClickListener(clicks[i]);
            ImageView iv = new ImageView(host);
            iv.setImageResource(iconRes[i]);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            centerIcons[i] = iv;
            item.addView(iv, new LayoutParams(px(20), px(20)));
            TextView tv = new TextView(host);
            tv.setText(labels[i]);
            tv.setTextSize(8.5f);
            tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            tv.setSingleLine(true);
            tv.setIncludeFontPadding(false);
            tv.setPadding(0, px(2), 0, 0);
            centerLabels[i] = tv;
            item.addView(tv);
            centerDock.addView(item, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        }
        addView(centerDock, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));

        // Separador derecho flexible
        addView(new View(host), new LayoutParams(0, 1, 1f));

        // 3) Derecha: Mi Celular y Garaje
        rightDock = new LinearLayout(host);
        rightDock.setOrientation(HORIZONTAL);
        rightDock.setGravity(Gravity.CENTER_VERTICAL);
        rightDock.setPadding(px(6), px(4), px(6), px(4));

        btnPhoneHub = makeRightChip(host, "Mi Celular", v -> PhoneHubDialog.show(host, 0));
        btnGarage = makeRightChip(host, "Garaje", v -> GarageDialog.show(host));
        LayoutParams rp1 = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT);
        rp1.rightMargin = px(6);
        rightDock.addView(btnPhoneHub, rp1);
        rightDock.addView(btnGarage, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        addView(rightDock, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
    }

    private TextView makeAlarmChip(Context c, String label, int color, OnClickListener click) {
        TextView tv = new TextView(c);
        tv.setText(label);
        tv.setTextColor(color);
        tv.setTextSize(10.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(px(12), 0, px(12), 0);
        tv.setClickable(true);
        tv.setOnClickListener(click);
        return tv;
    }

    private TextView makeRightChip(Context c, String label, OnClickListener click) {
        TextView tv = new TextView(c);
        tv.setText(label);
        tv.setTextSize(11f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(px(14), 0, px(14), 0);
        tv.setClickable(true);
        tv.setOnClickListener(click);
        return tv;
    }

    void applyTokens(ThemeTokens t, LauncherPrefs prefs) {
        float d = getResources().getDisplayMetrics().density;
        boolean showAlarm = prefs != null && prefs.btAlarmEnabled() && prefs.showAlarmButtons();
        alarmWrap.setVisibility(showAlarm ? View.VISIBLE : View.GONE);

        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setCornerRadius(px(16));
        pillBg.setColor(t.cardBg);
        pillBg.setStroke(Math.max(1, Math.round(d)), t.cardBorder);

        GradientDrawable alarmBg = new GradientDrawable();
        alarmBg.setCornerRadius(px(16));
        alarmBg.setColor(t.cardBg);
        alarmBg.setStroke(Math.max(1, Math.round(d)), t.cardBorder);

        alarmWrap.setBackground(alarmBg);
        centerDock.setBackground(pillBg);

        GradientDrawable rightChipBg = new GradientDrawable();
        rightChipBg.setCornerRadius(px(14));
        rightChipBg.setColor(t.cardBg);
        rightChipBg.setStroke(Math.max(1, Math.round(d)), t.cardBorder);

        GradientDrawable rightChipBg2 = new GradientDrawable();
        rightChipBg2.setCornerRadius(px(14));
        rightChipBg2.setColor(t.cardBg);
        rightChipBg2.setStroke(Math.max(1, Math.round(d)), t.cardBorder);

        btnPhoneHub.setBackground(rightChipBg);
        btnPhoneHub.setTextColor(t.textPrimary);
        btnGarage.setBackground(rightChipBg2);
        btnGarage.setTextColor(t.textPrimary);

        btnUnlock.setTextColor(t.ok);
        btnLock.setTextColor(t.danger);

        for (int i = 0; i < 6; i++) {
            centerIcons[i].setColorFilter(t.textPrimary);
            centerLabels[i].setTextColor(t.textSecondary);
        }
    }

    private int px(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
