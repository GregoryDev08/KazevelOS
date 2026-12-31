package com.kazevel.os;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Reproductor de video local embebido para el visor principal de Modular Grid 2.0.
 * Permite alternar entre Waze/Mapa en vivo y videos MP4/MKV/WEBM de memoria interna o USB.
 */
final class InlineVideoView extends FrameLayout {

    private final Context ctx;
    private final VideoView videoView;
    private final LinearLayout controlsBar;
    private final TextView titleTv;
    private final TextView timeTv;
    private final TextView playBtn;
    private final SeekBar seekBar;
    private final TextView emptyTv;

    private final List<File> videos = new ArrayList<>();
    private int currentIdx = 0;
    private int pendingSeekMs = 0;
    private int tickCount = 0;
    private boolean userSeeking = false;
    private boolean controlsVisible = true;
    private final android.content.SharedPreferences videoPrefs;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            if (!isAttachedToWindow() || getVisibility() != VISIBLE) return;
            try {
                if (videoView.isPlaying()) {
                    int dur = Math.max(1, videoView.getDuration());
                    int pos = Math.max(0, videoView.getCurrentPosition());
                    if (!userSeeking) {
                        seekBar.setMax(dur);
                        seekBar.setProgress(pos);
                    }
                    timeTv.setText(fmtMs(pos) + " / " + fmtMs(dur));
                    playBtn.setText("⏸");
                    tickCount++;
                    if (tickCount % 8 == 0) saveProgress(pos);
                } else {
                    playBtn.setText("▶");
                }
            } catch (Exception ignored) { }
            handler.postDelayed(this, 600L);
        }
    };

    InlineVideoView(Context context) {
        super(context);
        this.ctx = context;
        this.videoPrefs = context.getSharedPreferences("inline_video", Context.MODE_PRIVATE);
        setBackgroundColor(0xFF04070E);

        videoView = new VideoView(context);
        LayoutParams vvLp = new LayoutParams(-1, -1, Gravity.CENTER);
        addView(videoView, vvLp);

        emptyTv = mkTxt(context, "Sin videos locales (.mp4/.mkv/.webm)\nCopia videos en /Movies, /Download o USB.", 12f, false, 0xFF94A3B8);
        emptyTv.setGravity(Gravity.CENTER);
        emptyTv.setPadding(px(16), px(16), px(16), px(16));
        addView(emptyTv, new LayoutParams(-2, -2, Gravity.CENTER));

        // Barra inferior translúcida de controles táctiles
        controlsBar = new LinearLayout(context);
        controlsBar.setOrientation(LinearLayout.VERTICAL);
        controlsBar.setPadding(px(10), px(8), px(10), px(8));
        controlsBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00050912, 0xD8050912}));

        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        titleTv = mkTxt(context, "Video", 11.5f, true, Color.WHITE);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        topRow.addView(titleTv, new LinearLayout.LayoutParams(0, -2, 1f));
        timeTv = mkTxt(context, "00:00 / 00:00", 10f, false, 0xFFCBD5E1);
        topRow.addView(timeTv);
        controlsBar.addView(topRow);

        seekBar = new SeekBar(context);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) { }
            @Override public void onStartTrackingTouch(SeekBar sb) { userSeeking = true; }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                userSeeking = false;
                try { videoView.seekTo(sb.getProgress()); } catch (Exception ignored) { }
            }
        });
        controlsBar.addView(seekBar, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout btnRow = new LinearLayout(context);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER);
        TextView prevBtn = pillBtn(context, "⏮", v -> playIndex(currentIdx - 1));
        playBtn = pillBtn(context, "▶", v -> togglePlay());
        TextView nextBtn = pillBtn(context, "⏭", v -> playIndex(currentIdx + 1));
        TextView listBtn = pillBtn(context, "Lista", v -> showPicker());
        btnRow.addView(prevBtn, lpBtn());
        btnRow.addView(playBtn, lpBtn());
        btnRow.addView(nextBtn, lpBtn());
        btnRow.addView(listBtn, lpBtn());
        controlsBar.addView(btnRow);

        addView(controlsBar, new LayoutParams(-1, -2, Gravity.BOTTOM));

        setOnClickListener(v -> {
            controlsVisible = !controlsVisible;
            controlsBar.setVisibility(controlsVisible ? VISIBLE : GONE);
        });

        videoView.setOnCompletionListener(mp -> playIndex(currentIdx + 1));
        videoView.setOnPreparedListener(mp -> {
            try {
                mp.setLooping(false);
                int dur = Math.max(1, mp.getDuration());
                seekBar.setMax(dur);
                if (pendingSeekMs > 2000 && pendingSeekMs < dur - 2000) {
                    videoView.seekTo(pendingSeekMs);
                    seekBar.setProgress(pendingSeekMs);
                }
                pendingSeekMs = 0;
                videoView.start();
                playBtn.setText("⏸");
                emptyTv.setVisibility(GONE);
                handler.removeCallbacks(progressTick);
                handler.post(progressTick);
            } catch (Exception ignored) { }
        });
        videoView.setOnErrorListener((mp, what, extra) -> {
            emptyTv.setText("Formato no soportado en este video.");
            emptyTv.setVisibility(VISIBLE);
            return true;
        });
    }

    void activate() {
        setVisibility(VISIBLE);
        if (videos.isEmpty()) scanVideos();
        if (videos.isEmpty()) {
            emptyTv.setVisibility(VISIBLE);
            controlsBar.setVisibility(GONE);
        } else {
            emptyTv.setVisibility(GONE);
            controlsBar.setVisibility(VISIBLE);
            if (!videoView.isPlaying()) {
                String lastPath = videoPrefs.getString("last_path", "");
                int lastPos = videoPrefs.getInt("last_pos_ms", 0);
                if (!lastPath.isEmpty()) {
                    for (int i = 0; i < videos.size(); i++) {
                        if (lastPath.equals(videos.get(i).getAbsolutePath())) {
                            currentIdx = i;
                            pendingSeekMs = lastPos;
                            break;
                        }
                    }
                }
                playIndex(currentIdx);
            }
            handler.removeCallbacks(progressTick);
            handler.post(progressTick);
        }
    }

    void pauseAndHide() {
        handler.removeCallbacks(progressTick);
        try {
            saveProgress(videoView.getCurrentPosition());
            if (videoView.isPlaying()) videoView.pause();
        } catch (Exception ignored) { }
        setVisibility(GONE);
    }

    private void saveProgress(int posMs) {
        if (videos.isEmpty() || currentIdx < 0 || currentIdx >= videos.size()) return;
        File f = videos.get(currentIdx);
        videoPrefs.edit()
                .putString("last_path", f.getAbsolutePath())
                .putInt("last_pos_ms", Math.max(0, posMs))
                .apply();
    }

    private void togglePlay() {
        try {
            if (videoView.isPlaying()) {
                videoView.pause();
                playBtn.setText("▶");
            } else {
                videoView.start();
                playBtn.setText("⏸");
                handler.removeCallbacks(progressTick);
                handler.post(progressTick);
            }
        } catch (Exception ignored) { }
    }

    private void playIndex(int idx) {
        if (videos.isEmpty()) return;
        currentIdx = (idx + videos.size()) % videos.size();
        File f = videos.get(currentIdx);
        titleTv.setText(f.getName());
        emptyTv.setVisibility(GONE);
        try {
            videoView.setVideoURI(Uri.fromFile(f));
        } catch (Exception e) {
            emptyTv.setText("No se pudo abrir: " + f.getName());
            emptyTv.setVisibility(VISIBLE);
        }
    }

    private void scanVideos() {
        videos.clear();
        List<File> roots = new ArrayList<>();
        File ext = Environment.getExternalStorageDirectory();
        roots.add(new File(ext, "Movies"));
        roots.add(new File(ext, "Download"));
        roots.add(new File(ext, "DCIM"));
        roots.add(new File(ext, "KazevelOS"));
        File storage = new File("/storage");
        File[] mounts = storage.listFiles();
        if (mounts != null) {
            for (File m : mounts) {
                String n = m.getName();
                if ("emulated".equals(n) || "self".equals(n)) continue;
                roots.add(m);
                roots.add(new File(m, "Movies"));
                roots.add(new File(m, "Videos"));
            }
        }
        for (File dir : roots) scanDir(dir, 0);
        Collections.sort(videos, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
    }

    private void scanDir(File dir, int depth) {
        if (dir == null || !dir.isDirectory() || depth > 2 || videos.size() >= 60) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (videos.size() >= 60) return;
            if (f.isDirectory() && !f.getName().startsWith(".")) {
                scanDir(f, depth + 1);
            } else if (f.isFile()) {
                String nm = f.getName().toLowerCase(Locale.ROOT);
                if (nm.endsWith(".mp4") || nm.endsWith(".mkv") || nm.endsWith(".webm") || nm.endsWith(".3gp")) {
                    videos.add(f);
                }
            }
        }
    }

    private void showPicker() {
        scanVideos();
        if (!(ctx instanceof android.app.Activity)) return;
        final SakuraDialog sd = new SakuraDialog((android.app.Activity) ctx, "Videos locales (" + videos.size() + ")", 0.62f);
        if (videos.isEmpty()) {
            sd.label("No se encontraron videos (.mp4, .mkv, .webm) en memoria interna ni USB.");
        } else {
            for (int i = 0; i < videos.size(); i++) {
                final int idx = i;
                File f = videos.get(i);
                long mb = Math.max(1L, f.length() / (1024L * 1024L));
                sd.fullButton(f.getName() + " (" + mb + " MB)", idx == currentIdx ? 0xFF00E5FF : 0xFF334155, v -> {
                    playIndex(idx);
                    sd.dismiss();
                });
            }
        }
        sd.fullButton("Cerrar", 0xFFFF2A54, v -> sd.dismiss());
        sd.show();
    }

    private int px(float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    private TextView mkTxt(Context c, String s, float sp, boolean bold, int col) {
        TextView tv = new TextView(c);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(col);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private TextView pillBtn(Context c, String s, OnClickListener l) {
        TextView tv = mkTxt(c, s, 11.5f, true, Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(px(12), px(5), px(12), px(5));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x551E293B);
        g.setCornerRadius(px(10));
        g.setStroke(px(1), 0x44FFFFFF);
        tv.setBackground(g);
        tv.setOnClickListener(l);
        return tv;
    }

    private LinearLayout.LayoutParams lpBtn() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(px(6));
        return lp;
    }

    private static String fmtMs(int ms) {
        int sec = Math.max(0, ms / 1000);
        int m = sec / 60;
        int s = sec % 60;
        return String.format(Locale.US, "%02d:%02d", m, s);
    }
}
