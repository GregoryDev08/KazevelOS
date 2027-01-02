package com.kazevel.os;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Sistema universal de ventanas flotantes y modales satinados de Kazevel OS
 * (referencia entana_flotante.jpeg). Soporta Modo Oscuro y Modo Claro reales.
 * Sin flores de cerezo ni acentos rosados.
 */
final class SakuraDialog {

    // Conservados por compatibilidad de referencias; mapeados a cian y slate satinado automotriz
    static final int PINK = 0xFF0EA5E9;
    static final int TEAL = 0xFF0891B2;
    static final int AMBER = 0xFFD97706;
    static final int PANEL = 0xF5141B26;

    final Activity act;
    final Dialog dialog;
    final LinearLayout content;
    private final float density;
    private final boolean light;

    private View closeView;

    /** Para cuadros obligatorios: sin boton (X) ni cierre con Atras. */
    void mandatory() {
        closeView.setVisibility(View.GONE);
        dialog.setCancelable(false);
    }

    SakuraDialog(Activity a, String title, float widthFraction) {
        this(a, title, "", "", widthFraction);
    }

    SakuraDialog(Activity a, String title, String badgeText, String subtitleText, float widthFraction) {
        act = a;
        LauncherPrefs lpPrefs = new LauncherPrefs(a);
        boolean night = ThemeTokens.resolveNight(lpPrefs, null);
        UiPalette.apply(lpPrefs.themeStyle(), !night);
        light = UiPalette.lightMode;

        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        density = dm.density;

        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout root = new FrameLayout(a);
        root.setBackground(UiPalette.dialogBackground(px(24), density));

        content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(px(24), px(22), px(24), px(22));
        ScrollView scroll = new MaxHeightScrollView(a, (int) (dm.heightPixels * 0.90f));
        scroll.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        // Boton (X) circular limpio en la esquina superior derecha
        FrameLayout.LayoutParams lpClose = new FrameLayout.LayoutParams(px(42), px(42),
                Gravity.TOP | Gravity.END);
        lpClose.setMargins(0, px(14), px(16), 0);
        closeView = closeButton(a, dialog);
        root.addView(closeView, lpClose);

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.setLayout((int) (dm.widthPixels * widthFraction), WindowManager.LayoutParams.WRAP_CONTENT);
            w.setDimAmount(light ? 0.42f : 0.62f);
        }

        if (badgeText != null && !badgeText.trim().isEmpty()) {
            TextView badge = new TextView(a);
            badge.setText(badgeText.trim().toUpperCase());
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setLetterSpacing(0.06f);
            badge.setTextColor(UiPalette.accent);
            badge.setPadding(px(10), px(4), px(10), px(4));
            badge.setBackground(pill(UiPalette.accentWithAlpha(light ? 0x1A : 0x26),
                    UiPalette.accentWithAlpha(0x66), px(10), px(1)));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            bLp.setMargins(0, 0, px(54), px(8));
            content.addView(badge, bLp);
        }

        TextView t = text(title, 24, true);
        t.setPadding(0, 0, px(56), subtitleText != null && !subtitleText.isEmpty() ? px(2) : px(10));
        content.addView(t);

        if (subtitleText != null && !subtitleText.trim().isEmpty()) {
            TextView sub = text(subtitleText.trim(), 14, false);
            sub.setTextColor(UiPalette.textSecondary);
            sub.setPadding(0, 0, px(56), px(12));
            content.addView(sub);
        }

        View divider = new View(a);
        divider.setBackgroundColor(light ? 0x180F172A : 0x22FFFFFF);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, px(1)));
        dlp.setMargins(0, 0, 0, px(10));
        content.addView(divider, dlp);
    }

    /** Boton circular (X) limpio y satinado que cierra el dialogo. */
    static TextView closeButton(Activity a, final Dialog d) {
        float density = a.getResources().getDisplayMetrics().density;
        boolean light = UiPalette.lightMode;
        TextView x = new TextView(a);
        x.setText("×");
        x.setGravity(Gravity.CENTER);
        x.setTextColor(light ? 0xFF0F172A : 0xFFE2E8F0);
        x.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        x.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(light ? 0xFFE2E8F0 : 0xFF1F2A3A);
        g.setStroke(Math.max(1, Math.round(1.2f * density)), light ? 0xFFCBD5E1 : 0xFF334155);
        x.setBackground(g);
        x.setClickable(true);
        x.setOnClickListener(v -> d.dismiss());
        return x;
    }

    int px(float dp) {
        return Math.round(dp * density);
    }

    TextView text(String s, float sp, boolean bold) {
        TextView t = new TextView(act);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(UiPalette.textPrimary);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** Texto legible ya agregado al cuadro. */
    TextView label(String s) {
        TextView t = text(s, 16, false);
        t.setTextColor(UiPalette.textSecondary);
        t.setPadding(0, px(6), 0, px(4));
        content.addView(t);
        return t;
    }

    EditText input(String hint, String value, int inputType) {
        EditText e = new EditText(act);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        e.setTextColor(UiPalette.textPrimary);
        e.setHintTextColor(UiPalette.textSecondary);
        e.setHint(hint);
        e.setText(value);
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setPadding(px(14), px(10), px(14), px(10));
        e.setBackground(pill(light ? 0xFFFFFFFF : 0xFF0F172A, UiPalette.border, px(12), Math.max(1, px(1.2f))));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, px(4), 0, px(8));
        content.addView(e, lp);
        return e;
    }

    /** Boton tactil limpio (no se agrega solo: ponlo en una fila con {@link #add(LinearLayout, View)}). */
    Button button(String text, int color, View.OnClickListener l) {
        Button b = new Button(act);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        b.setTextColor(light ? 0xFF0F172A : Color.WHITE);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setPadding(px(12), px(10), px(12), px(10));
        b.setMinHeight(px(48));
        b.setMinimumHeight(px(48));
        select(b, false, color);
        b.setOnClickListener(l);
        return b;
    }

    /** Boton primario solido estilo entana_flotante.jpeg (teal/cian o ambar). */
    Button solidButton(String text, int fillColor, View.OnClickListener l) {
        Button b = button(text, fillColor, l);
        b.setTextColor(Color.WHITE);
        b.setBackground(pill(fillColor, ((fillColor & 0x00FFFFFF) | 0xCC000000), px(14), px(1)));
        return b;
    }

    /** Resalta (o no) un boton de opcion con su color. */
    void select(Button b, boolean selected, int color) {
        int fill;
        int stroke;
        if (selected) {
            fill = (color & 0x00FFFFFF) | (light ? 0xDD000000 : 0xCC000000);
            stroke = color;
            b.setTextColor(Color.WHITE);
        } else {
            fill = light ? 0xFFE8EEF5 : 0xFF1E293B;
            stroke = (color & 0x00FFFFFF) | (light ? 0x66000000 : 0x88000000);
            b.setTextColor(light ? 0xFF0F172A : 0xFFF1F5F9);
        }
        b.setBackground(pill(fill, stroke, px(13), Math.max(1, px(1.5f))));
    }

    /** Fila horizontal agregada al cuadro; sus botones se reparten el ancho por igual. */
    LinearLayout row() {
        LinearLayout r = new LinearLayout(act);
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, px(5), 0, px(5));
        content.addView(r, lp);
        return r;
    }

    void add(LinearLayout row, View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(px(4), 0, px(4), 0);
        row.addView(v, lp);
    }

    /** Boton de ancho completo agregado directamente al cuadro. */
    Button fullButton(String text, int color, View.OnClickListener l) {
        Button b = button(text, color, l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, px(5), 0, px(5));
        content.addView(b, lp);
        return b;
    }

    void show() {
        if (act.isFinishing()) return;
        Window w = dialog.getWindow();
        if (w != null) w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        dialog.show();
        if (w != null) {
            FullscreenHelper.apply(w);
            w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
    }

    void dismiss() {
        if (dialog.isShowing()) dialog.dismiss();
    }

    static GradientDrawable pill(int fill, int stroke, int radiusPx, int strokePx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        g.setStroke(strokePx, stroke);
        return g;
    }

    private static final class MaxHeightScrollView extends ScrollView {
        private final int maxH;

        MaxHeightScrollView(Context c, int maxH) {
            super(c);
            this.maxH = maxH;
        }

        @Override
        protected void onMeasure(int w, int h) {
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST));
        }
    }
}
