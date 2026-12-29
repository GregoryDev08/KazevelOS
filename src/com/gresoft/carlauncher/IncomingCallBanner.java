package com.gresoft.carlauncher;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Banner grande de llamada entrante enviado desde GreSoft Remote por Bluetooth SPP.
 * Permite Contestar / Colgar directamente desde la pantalla del radio.
 */
final class IncomingCallBanner extends LinearLayout {

    private final WebHomeActivity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TextView tvTitle;
    private final TextView tvNumber;
    private final Runnable autoHide = () -> setVisibility(GONE);

    IncomingCallBanner(WebHomeActivity a) {
        super(a);
        this.activity = a;

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(px(14), px(10), px(12), px(10));
        setElevation(px(14));
        setVisibility(GONE);

        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xF20D1B2A, 0xF2152E2B});
        bg.setCornerRadius(px(20));
        bg.setStroke(px(1.8f), 0xFF10B981);
        setBackground(bg);

        ImageView ic = new ImageView(a);
        ic.setImageResource(R.drawable.tb_phone);
        ic.setColorFilter(0xFF10B981);
        LayoutParams icLp = new LayoutParams(px(26), px(26));
        icLp.rightMargin = px(10);
        addView(ic, icLp);

        LinearLayout info = new LinearLayout(a);
        info.setOrientation(VERTICAL);
        tvTitle = new TextView(a);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(15f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvTitle);

        tvNumber = new TextView(a);
        tvNumber.setTextColor(0xCCFFFFFF);
        tvNumber.setTextSize(12.5f);
        tvNumber.setSingleLine(true);
        info.addView(tvNumber);
        addView(info, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        addView(makeBtn("Contestar", 0xFF10B981, () -> {
            if (!SppRemoteService.sendPhoneUtility("call_answer", "")) {
                Toast.makeText(activity, "Sin conexión SPP", Toast.LENGTH_SHORT).show();
            }
            setVisibility(GONE);
        }));
        addView(makeBtn("Colgar", 0xFFEF4444, () -> {
            if (!SppRemoteService.sendPhoneUtility("call_end", "")) {
                Toast.makeText(activity, "Sin conexión SPP", Toast.LENGTH_SHORT).show();
            }
            setVisibility(GONE);
        }));

        setTag("18,10,64,11");
    }

    private TextView makeBtn(String label, int color, final Runnable act) {
        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(12.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(px(12), px(7), px(12), px(7));
        tv.setBackground(SakuraDialog.pill((color & 0x00FFFFFF) | 0x55000000, color, px(14), px(1.3f)));
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.leftMargin = px(8);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            act.run();
        });
        return tv;
    }

    private int px(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    void onCallState(String state, String number, String name) {
        handler.removeCallbacks(autoHide);
        if ("ringing".equals(state)) {
            tvTitle.setText("Llamada entrante" + (name == null || name.isEmpty() ? "" : " · " + name));
            tvNumber.setText(number == null || number.isEmpty() ? "Número oculto" : number);
            setVisibility(VISIBLE);
            bringToFront();
            handler.postDelayed(autoHide, 45_000L);
        } else {
            setVisibility(GONE);
        }
    }
}
