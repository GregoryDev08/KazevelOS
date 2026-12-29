package com.gresoft.carlauncher;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Banner flotante estilo Liquid Glass que aparece brevemente debajo de la barra superior
 * dentro de WebHomeActivity cuando llega una notificación del celular por SPP.
 * Permite: Leer en voz alta (Sherpa-ONNX), Responder rápido (si canReply) o cerrar.
 */
final class NotificationBanner extends LinearLayout implements PhoneBridgeStore.Listener {

    private static final long AUTO_HIDE_MS = 7500L;

    private final WebHomeActivity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TextView tvTitle;
    private final TextView tvBody;
    private final TextView btnRead;
    private final TextView btnReply;
    private PhoneBridgeStore.PhoneNotif current;

    private final Runnable hideTask = this::hide;

    NotificationBanner(WebHomeActivity a) {
        super(a);
        this.activity = a;

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(px(12), px(8), px(10), px(8));
        setElevation(px(12));
        setVisibility(GONE);

        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xEE182235, 0xF00E1524});
        bg.setCornerRadius(px(18));
        bg.setStroke(px(1.3f), 0xAA38BDF8);
        setBackground(bg);

        ImageView icon = new ImageView(a);
        icon.setImageResource(R.drawable.tb_bell);
        icon.setColorFilter(0xFFEC4899);
        LayoutParams icLp = new LayoutParams(px(24), px(24));
        icLp.rightMargin = px(10);
        addView(icon, icLp);

        LinearLayout textCol = new LinearLayout(a);
        textCol.setOrientation(VERTICAL);
        tvTitle = new TextView(a);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(13.5f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(tvTitle);

        tvBody = new TextView(a);
        tvBody.setTextColor(0xDDFFFFFF);
        tvBody.setTextSize(12f);
        tvBody.setSingleLine(true);
        tvBody.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(tvBody);

        textCol.setOnClickListener(v -> {
            hide();
            PhoneHubDialog.show(activity, 0);
        });
        addView(textCol, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        btnRead = makeActionChip("Leer", 0xFF06B6D4);
        btnRead.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (current != null) PhoneBridgeStore.speakNotification(activity, current);
            hide();
        });
        addView(btnRead);

        btnReply = makeActionChip("Responder", 0xFF10B981);
        btnReply.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            PhoneBridgeStore.PhoneNotif n = current;
            hide();
            if (n != null) PhoneHubDialog.showQuickReplyPicker(activity, n);
        });
        addView(btnReply);

        TextView btnClose = new TextView(a);
        btnClose.setText("×");
        btnClose.setTextColor(0xCCFFFFFF);
        btnClose.setTextSize(20f);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setPadding(px(10), px(2), px(6), px(2));
        btnClose.setOnClickListener(v -> hide());
        addView(btnClose);

        setTag("20,9.5,60,9.5");
    }

    private TextView makeActionChip(String label, int color) {
        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(11.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(px(10), px(5), px(10), px(5));
        tv.setBackground(SakuraDialog.pill((color & 0x00FFFFFF) | 0x44000000, color, px(12), px(1)));
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.leftMargin = px(6);
        tv.setLayoutParams(lp);
        return tv;
    }

    private int px(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    void attach() {
        PhoneBridgeStore.addListener(this);
    }

    void detach() {
        PhoneBridgeStore.removeListener(this);
        handler.removeCallbacks(hideTask);
        setVisibility(GONE);
    }

    @Override
    public void onBridgeStateChanged() { }

    @Override
    public void onNewNotification(PhoneBridgeStore.PhoneNotif notif) {
        current = notif;
        LauncherPrefs prefs = new LauncherPrefs(activity);
        boolean hidden = notif.privateMode || prefs.bridgeRadioPrivacy();
        tvTitle.setText(notif.app + (notif.title.isEmpty() ? "" : " · " + notif.title));
        tvBody.setText(hidden ? "Contenido oculto (privacidad)" : notif.text);
        btnReply.setVisibility(notif.canReply ? VISIBLE : GONE);

        setVisibility(VISIBLE);
        bringToFront();
        setAlpha(0f);
        animate().alpha(1f).setDuration(180L).start();

        handler.removeCallbacks(hideTask);
        handler.postDelayed(hideTask, AUTO_HIDE_MS);
    }

    private void hide() {
        handler.removeCallbacks(hideTask);
        if (getVisibility() == VISIBLE) {
            animate().alpha(0f).setDuration(150L).withEndAction(() -> setVisibility(GONE)).start();
        }
    }
}
