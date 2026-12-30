package com.kazevel.os;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Control compacto inline "−  15  +" de volumen real del MCU para el dock inferior (Foto 1).
 * Opcional segun {@link LauncherPrefs#dockVolumeEnabled()}.
 */
final class DockVolumePill extends LinearLayout implements McuAudio.VolumeListener {

    private final McuAudio mcu;
    private final TextView btnMinus, txtVol, btnPlus;
    private boolean lightMode;
    private int accent = 0xFF38BDF8;
    private boolean attached;

    DockVolumePill(Context ctx) {
        super(ctx);
        mcu = McuAudio.get(ctx);
        float d = ctx.getResources().getDisplayMetrics().density;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(Math.round(6 * d), Math.round(2 * d), Math.round(6 * d), Math.round(2 * d));

        btnMinus = makeStepButton(ctx, "−", d);
        txtVol = new TextView(ctx);
        txtVol.setGravity(Gravity.CENTER);
        txtVol.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        txtVol.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        txtVol.setMinimumWidth(Math.round(32 * d));
        btnPlus = makeStepButton(ctx, "+", d);

        btnMinus.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            int cur = mcu.stepVolume(-1);
            updateLabel(cur, mcu.isMuted());
        });
        btnPlus.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            int cur = mcu.stepVolume(1);
            updateLabel(cur, mcu.isMuted());
        });
        txtVol.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            int cur = mcu.toggleMute();
            updateLabel(cur, mcu.isMuted());
        });

        addView(btnMinus, new LayoutParams(Math.round(34 * d), Math.round(34 * d)));
        addView(txtVol, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        addView(btnPlus, new LayoutParams(Math.round(34 * d), Math.round(34 * d)));

        applyStyle(accent, false);
        updateLabel(mcu.getVolume(), mcu.isMuted());
    }

    private TextView makeStepButton(Context ctx, String label, float d) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    void applyStyle(int accentColor, boolean light) {
        this.accent = accentColor;
        this.lightMode = light;
        float d = getResources().getDisplayMetrics().density;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(light ? 0xDDF1F5F9 : 0xCC0F172A);
        bg.setCornerRadius(24 * d);
        bg.setStroke(Math.max(1, Math.round(1 * d)), light ? 0xFFCBD5E1 : 0x5538BDF8);
        setBackground(bg);

        int fg = light ? 0xFF0F172A : Color.WHITE;
        btnMinus.setTextColor(fg);
        btnPlus.setTextColor(fg);
        updateLabel(mcu.getVolume(), mcu.isMuted());
    }

    void syncVisibility(LauncherPrefs prefs) {
        setVisibility(prefs != null && prefs.dockVolumeEnabled() ? VISIBLE : GONE);
        if (getVisibility() == VISIBLE) {
            updateLabel(mcu.getVolume(), mcu.isMuted());
        }
    }

    private void updateLabel(int vol, boolean muted) {
        txtVol.setText(muted ? "MUTE" : String.valueOf(Math.max(0, vol)));
        txtVol.setTextColor(muted ? 0xFFEF4444 : (lightMode ? 0xFF0F172A : accent));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!attached) {
            attached = true;
            mcu.addVolumeListener(this);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (attached) {
            attached = false;
            mcu.removeVolumeListener(this);
        }
        super.onDetachedFromWindow();
    }

    @Override
    public void onVolumeEvent(int vol, int max, boolean muted, boolean fromExternal) {
        updateLabel(vol, muted);
    }
}
