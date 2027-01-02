package com.kazevel.os;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;

/**
 * Widget flotante compacto con EXACTAMENTE 2 botones vectoriales (Abrir y Cerrar)
 * integrado en los 8 temas de la pantalla de inicio de Kazevel OS.
 *
 * - Toque corto en Abrir  -> envía cmd "unlock" al celular por SPP.
 * - Toque corto en Cerrar -> envía cmd "lock" al celular por SPP.
 * - Mantener pulsado (450 ms sin arrastrar) -> abre {@link AlarmMenuDialog} con todas las funciones.
 * - Arrastrar -> reposiciona libremente y guarda x%, y% por cada tema.
 */
final class AlarmHomeWidget extends LinearLayout implements SppRemoteService.AlarmStateListener {

    private static final float WIDTH_PCT = 14.8f;
    private static final float HEIGHT_PCT = 10.6f;

    private final WebHomeActivity activity;
    private final ImageView btnUnlock;
    private final ImageView btnLock;
    private final View divider;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final int touchSlop;

    private String styleKey = ThemeConfig.STYLE_CLASSIC;
    private int unlockColor = 0xFF10B981;
    private int lockColor = 0xFF38BDF8;
    private int bgFill = 0xCC0B1220;
    private int borderColor = 0x6638BDF8;
    private int dividerColor = 0x33FFFFFF;
    private boolean lightTheme;

    private float posX = 38.0f;
    private float posY = 12.2f;

    AlarmHomeWidget(WebHomeActivity a) {
        super(a);
        this.activity = a;
        this.touchSlop = ViewConfiguration.get(a).getScaledTouchSlop();

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER);
        setPadding(px(6), px(4), px(6), px(4));
        setElevation(px(8));

        btnUnlock = makeIconButton(R.drawable.tb_unlock, "Abrir puertas");
        btnLock = makeIconButton(R.drawable.tb_lock, "Cerrar puertas");

        divider = new View(a);
        LayoutParams divLp = new LayoutParams(px(1), LayoutParams.MATCH_PARENT);
        divLp.setMargins(px(2), px(8), px(2), px(8));

        addView(btnUnlock, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        addView(divider, divLp);
        addView(btnLock, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));

        attachGesture(btnUnlock, "unlock");
        attachGesture(btnLock, "lock");

        applyTheme(a.prefs.themeStyle());
        updateAvailability(SppRemoteService.alarmReady());
    }

    private int px(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private ImageView makeIconButton(int resId, String description) {
        ImageView iv = new ImageView(activity);
        iv.setImageResource(resId);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(px(10), px(9), px(10), px(9));
        iv.setContentDescription(description);
        iv.setClickable(true);
        return iv;
    }

    void attach() {
        SppRemoteService.addAlarmStateListener(this);
        applyTheme(activity.prefs.themeStyle());
        updateAvailability(SppRemoteService.alarmReady());
        syncVisibility();
    }

    void detach() {
        SppRemoteService.removeAlarmStateListener(this);
        handler.removeCallbacksAndMessages(null);
    }

    void syncVisibility() {
        boolean suppressed = ThemeConfig.STYLE_MODULAR.equals(styleKey)
                || ThemeConfig.STYLE_SOUND_STAGE.equals(styleKey)
                || ThemeConfig.STYLE_HIGHWAY.equals(styleKey);
        boolean show = !suppressed && activity.prefs.btAlarmEnabled() && activity.prefs.showAlarmButtons();
        setVisibility(show ? VISIBLE : GONE);
        if (show) bringToFront();
    }

    void applyTheme(String style) {
        styleKey = (style == null || style.isEmpty()) ? ThemeConfig.STYLE_CLASSIC : style;
        lightTheme = ThemeConfig.STYLE_LUXURY.equals(styleKey);

        float defX;
        float defY;
        float radiusDp = 22f;

        if (ThemeConfig.STYLE_LUXURY.equals(styleKey)) {
            bgFill = 0xE6FFFFFF;
            borderColor = 0x990284C7;
            dividerColor = 0x260F172A;
            unlockColor = 0xFF059669;
            lockColor = 0xFFE11D48;
            defX = 27.6f;
            defY = 81.5f;
        } else if (ThemeConfig.STYLE_SPLIT.equals(styleKey)) {
            bgFill = 0xDD0B1320;
            borderColor = 0x9938BDF8;
            dividerColor = 0x3338BDF8;
            unlockColor = 0xFF10B981;
            lockColor = 0xFFF43F5E;
            defX = 3.0f;
            defY = 83.5f;
        } else if (ThemeConfig.STYLE_RETRO.equals(styleKey)) {
            bgFill = 0xDC120726;
            borderColor = 0xBB00F0FF;
            dividerColor = 0x55FF2A85;
            unlockColor = 0xFF00F0FF;
            lockColor = 0xFF06B6D4;
            defX = 42.6f;
            defY = 85.0f;
            radiusDp = 16f;
        } else if (ThemeConfig.STYLE_CYBER.equals(styleKey)) {
            bgFill = 0xE0080D16;
            borderColor = 0xAA00E5FF;
            dividerColor = 0x44FF3355;
            unlockColor = 0xFF00E5FF;
            lockColor = 0xFFFF3355;
            defX = 39.6f;
            defY = 34.2f;
            radiusDp = 14f;
        } else if (ThemeConfig.STYLE_BENTO.equals(styleKey)) {
            bgFill = 0xEE0B0E14;
            borderColor = 0x8838BDF8;
            dividerColor = 0x33FFFFFF;
            unlockColor = 0xFF10B981;
            lockColor = 0xFF38BDF8;
            defX = 77.4f;
            defY = 76.2f;
            radiusDp = 20f;
        } else if (ThemeConfig.STYLE_OVERLAND.equals(styleKey)) {
            bgFill = 0xE4121614;
            borderColor = 0xBBF97316;
            dividerColor = 0x44F97316;
            unlockColor = 0xFF22C55E;
            lockColor = 0xFFF97316;
            defX = 18.0f;
            defY = 82.0f;
            radiusDp = 14f;
        } else if (ThemeConfig.STYLE_JDM.equals(styleKey)) {
            bgFill = 0xE2080B12;
            borderColor = 0xAAEF4444;
            dividerColor = 0x44FFFFFF;
            unlockColor = 0xFF38BDF8;
            lockColor = 0xFFEF4444;
            defX = 48.0f;
            defY = 2.6f;
            radiusDp = 16f;
        } else {
            // Clasico (WebHomeActivity)
            bgFill = 0xCC0A1220;
            borderColor = 0x99EC4899;
            dividerColor = 0x33FFFFFF;
            unlockColor = 0xFF10B981;
            lockColor = 0xFF38BDF8;
            defX = 37.6f;
            defY = 12.2f;
        }

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgFill);
        bg.setCornerRadius(px(radiusDp));
        bg.setStroke(px(1.4f), borderColor);
        setBackground(bg);
        divider.setBackgroundColor(dividerColor);

        posX = activity.prefs.alarmPosX(styleKey, defX);
        posY = activity.prefs.alarmPosY(styleKey, defY);
        applyTag();
        updateAvailability(SppRemoteService.alarmReady());
    }

    private void applyTag() {
        posX = Math.max(0.5f, Math.min(100f - WIDTH_PCT - 0.5f, posX));
        posY = Math.max(0.5f, Math.min(100f - HEIGHT_PCT - 0.5f, posY));
        setTag(String.format(java.util.Locale.US, "%.2f,%.2f,%.2f,%.2f", posX, posY, WIDTH_PCT, HEIGHT_PCT));
        if (getParent() != null) getParent().requestLayout();
    }

    @Override
    public void onAlarmStateChanged(boolean ready, String reason) {
        updateAvailability(ready);
    }

    private void updateAvailability(boolean ready) {
        // Incluso sin conexión SPP mostramos un tinte suave para distinguir Abrir (verde) de Cerrar (rosa).
        int unlockTint = ready ? unlockColor : (lightTheme ? 0x99059669 : 0xAA34D399);
        int lockTint = ready ? lockColor : (lightTheme ? 0x99E11D48 : 0xAA38BDF8);
        btnUnlock.setColorFilter(unlockTint);
        btnLock.setColorFilter(lockTint);
        setAlpha(ready ? 1.0f : 0.85f);
    }

    private void attachGesture(final ImageView target, final String action) {
        target.setOnTouchListener(new OnTouchListener() {
            private float downRawX, downRawY;
            private float startPosX, startPosY;
            private boolean dragging;
            private boolean longFired;

            private final Runnable longPressTask = () -> {
                if (!dragging) {
                    longFired = true;
                    target.setScaleX(1f);
                    target.setScaleY(1f);
                    target.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    AlarmMenuDialog.show(activity);
                }
            };

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                View parent = (View) getParent();
                if (parent == null) return false;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        startPosX = posX;
                        startPosY = posY;
                        dragging = false;
                        longFired = false;
                        target.setScaleX(0.92f);
                        target.setScaleY(0.92f);
                        handler.removeCallbacks(longPressTask);
                        handler.postDelayed(longPressTask, 450L);
                        return true;

                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downRawX;
                        float dy = e.getRawY() - downRawY;
                        if (!dragging && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                            dragging = true;
                            handler.removeCallbacks(longPressTask);
                            target.setScaleX(1f);
                            target.setScaleY(1f);
                        }
                        if (dragging && parent.getWidth() > 0 && parent.getHeight() > 0) {
                            int inset = (parent instanceof PctLayout) ? ((PctLayout) parent).getContentTopInset() : 0;
                            int availH = Math.max(1, parent.getHeight() - inset);
                            posX = startPosX + (dx * 100f / parent.getWidth());
                            posY = startPosY + (dy * 100f / availH);
                            applyTag();
                        }
                        return true;
                    }

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(longPressTask);
                        target.setScaleX(1f);
                        target.setScaleY(1f);
                        if (dragging) {
                            activity.prefs.setAlarmPos(styleKey, posX, posY);
                        } else if (!longFired && e.getActionMasked() == MotionEvent.ACTION_UP) {
                            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                            if (!SppRemoteService.sendAlarmCommand(action)) {
                                Toast.makeText(activity, SppRemoteService.alarmStatusReason(), Toast.LENGTH_SHORT).show();
                            }
                        }
                        return true;
                }
                return false;
            }
        });
    }
}
