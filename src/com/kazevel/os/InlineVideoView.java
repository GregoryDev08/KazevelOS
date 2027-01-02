package com.kazevel.os;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.MediaStore;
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
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Reproductor de video local universal para todos los temas con "Modo video".
 * Escanea TODOS los videos disponibles en memoria interna y en TODAS las memorias USB externas
 * (MediaStore + recorrido profundo en todas las rutas + hot-plug USB), separando claramente
 * Memoria Interna y Memoria USB Externa sin pedir rutas especificas al usuario.
 */
final class InlineVideoView extends FrameLayout {

    private static final ExecutorService SCAN_EXEC = Executors.newSingleThreadExecutor();

    private final Context ctx;
    private final VideoView videoView;
    private final LinearLayout controlsBar;
    private final TextView titleTv;
    private final TextView storageBadgeTv;
    private final TextView timeTv;
    private final TextView playBtn;
    private final SeekBar seekBar;
    private final TextView emptyTv;

    private volatile VideoScanner.ScanResult lastScan =
            new VideoScanner.ScanResult(new ArrayList<VideoScanner.VideoItem>(), new ArrayList<VideoScanner.VideoItem>());
    private final List<VideoScanner.VideoItem> playlist = new ArrayList<>();
    private int currentIdx = 0;
    private int pendingSeekMs = 0;
    private int tickCount = 0;
    private boolean userSeeking = false;
    private boolean controlsVisible = true;
    private boolean scanning = false;
    private boolean receiverRegistered = false;
    private final SharedPreferences videoPrefs;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final BroadcastReceiver mediaReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (getVisibility() == VISIBLE) {
                scanAsync(false);
            }
        }
    };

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
        setBackgroundColor(0xFF060911);

        videoView = new VideoView(context);
        addView(videoView, new LayoutParams(-1, -1, Gravity.CENTER));

        emptyTv = mkTxt(context, "Buscando videos en memoria interna y USB…", 12.5f, false, 0xFF94A3B8);
        emptyTv.setGravity(Gravity.CENTER);
        emptyTv.setPadding(px(16), px(16), px(16), px(16));
        addView(emptyTv, new LayoutParams(-2, -2, Gravity.CENTER));

        controlsBar = new LinearLayout(context);
        controlsBar.setOrientation(LinearLayout.VERTICAL);
        controlsBar.setPadding(px(10), px(8), px(10), px(8));
        controlsBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00060911, 0xE2060911}));

        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        storageBadgeTv = mkTxt(context, "INTERNA", 9.5f, true, 0xFF38BDF8);
        storageBadgeTv.setPadding(px(6), px(2), px(6), px(2));
        GradientDrawable sb = new GradientDrawable();
        sb.setColor(0x330EA5E9);
        sb.setCornerRadius(px(6));
        storageBadgeTv.setBackground(sb);
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(-2, -2);
        sblp.setMarginEnd(px(6));
        topRow.addView(storageBadgeTv, sblp);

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
        TextView listBtn = pillBtn(context, "Biblioteca", v -> showPicker());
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
            emptyTv.setText("No se pudo reproducir este formato de video.");
            emptyTv.setVisibility(VISIBLE);
            return true;
        });
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!receiverRegistered) {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_MEDIA_MOUNTED);
            f.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
            f.addAction(Intent.ACTION_MEDIA_REMOVED);
            f.addDataScheme("file");
            try {
                ctx.registerReceiver(mediaReceiver, f);
                receiverRegistered = true;
            } catch (Throwable ignored) { }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (receiverRegistered) {
            try { ctx.unregisterReceiver(mediaReceiver); } catch (Throwable ignored) { }
            receiverRegistered = false;
        }
        handler.removeCallbacks(progressTick);
        super.onDetachedFromWindow();
    }

    void activate() {
        setVisibility(VISIBLE);
        scanAsync(true);
    }

    void pauseAndHide() {
        handler.removeCallbacks(progressTick);
        try {
            saveProgress(videoView.getCurrentPosition());
            if (videoView.isPlaying()) videoView.pause();
        } catch (Exception ignored) { }
        setVisibility(GONE);
    }

    private void scanAsync(final boolean autoStartIfIdle) {
        if (scanning) return;
        scanning = true;
        if (playlist.isEmpty()) {
            emptyTv.setText("Buscando videos en memoria interna y USB…");
            emptyTv.setVisibility(VISIBLE);
            controlsBar.setVisibility(GONE);
        }
        final Context appCtx = ctx.getApplicationContext();
        SCAN_EXEC.execute(() -> {
            final VideoScanner.ScanResult res = scanAllDevices(appCtx);
            handler.post(() -> {
                scanning = false;
                lastScan = res;
                playlist.clear();
                playlist.addAll(res.all);
                if (playlist.isEmpty()) {
                    emptyTv.setText("No se encontraron videos en memoria interna ni USB.");
                    emptyTv.setVisibility(VISIBLE);
                    controlsBar.setVisibility(GONE);
                } else {
                    emptyTv.setVisibility(GONE);
                    controlsBar.setVisibility(VISIBLE);
                    if (autoStartIfIdle && !videoView.isPlaying()) {
                        String lastPath = videoPrefs.getString("last_path", "");
                        int lastPos = videoPrefs.getInt("last_pos_ms", 0);
                        if (!lastPath.isEmpty()) {
                            for (int i = 0; i < playlist.size(); i++) {
                                if (lastPath.equals(playlist.get(i).path)) {
                                    currentIdx = i;
                                    pendingSeekMs = lastPos;
                                    break;
                                }
                            }
                        }
                        playIndex(currentIdx);
                    }
                }
            });
        });
    }

    private static VideoScanner.ScanResult scanAllDevices(Context appCtx) {
        List<VideoScanner.StorageRoot> roots = new ArrayList<>();
        Set<String> seenRootPaths = new HashSet<>();

        File intRoot = Environment.getExternalStorageDirectory();
        String intPath = intRoot != null ? intRoot.getAbsolutePath() : "/storage/emulated/0";
        if (intRoot != null && intRoot.exists()) {
            seenRootPaths.add(intPath);
            roots.add(new VideoScanner.StorageRoot(intRoot, false, "Memoria Interna"));
        }

        // Descubrir volumenes USB / SD via StorageManager
        try {
            StorageManager sm = (StorageManager) appCtx.getSystemService(Context.STORAGE_SERVICE);
            if (sm != null && Build.VERSION.SDK_INT >= 24) {
                for (StorageVolume vol : sm.getStorageVolumes()) {
                    if (vol.isPrimary()) continue;
                    String label = vol.getDescription(appCtx);
                    if (label == null || label.trim().isEmpty()) label = "Memoria USB";
                    File dir = null;
                    if (Build.VERSION.SDK_INT >= 30) {
                        dir = vol.getDirectory();
                    } else {
                        try {
                            Method getPath = vol.getClass().getMethod("getPath");
                            Object pObj = getPath.invoke(vol);
                            if (pObj instanceof String) dir = new File((String) pObj);
                        } catch (Throwable ignored) { }
                    }
                    if (dir != null && dir.exists() && seenRootPaths.add(dir.getAbsolutePath())) {
                        roots.add(new VideoScanner.StorageRoot(dir, true, label));
                    }
                }
            }
        } catch (Throwable ignored) { }

        // Descubrir montajes USB adicionales usados por radios Android (Jancar/AC8227L/MTK/Allwinner)
        String[] mountBases = {"/storage", "/mnt/usb_storage", "/mnt/media_rw", "/mnt/ext_sd", "/mnt"};
        for (String base : mountBases) {
            File baseDir = new File(base);
            File[] children = baseDir.listFiles();
            if (children == null) continue;
            for (File c : children) {
                if (c == null || !c.isDirectory()) continue;
                String nm = c.getName().toLowerCase(Locale.ROOT);
                if ("emulated".equals(nm) || "self".equals(nm) || "obb".equals(nm) || "asec".equals(nm) || "sdcard".equals(nm)) {
                    continue;
                }
                if (base.equals("/mnt") && !(nm.contains("usb") || nm.contains("ext") || nm.contains("udisk") || nm.contains("media"))) {
                    continue;
                }
                if (c.canRead() && seenRootPaths.add(c.getAbsolutePath())) {
                    roots.add(new VideoScanner.StorageRoot(c, true, "USB · " + c.getName()));
                }
            }
        }

        // MediaStore complementario (clave en Android 10-15 con Scoped Storage)
        List<VideoScanner.VideoItem> mediaItems = new ArrayList<>();
        try {
            String[] proj = {
                    MediaStore.Video.Media.DATA,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DATE_MODIFIED
            };
            Cursor cur = appCtx.getContentResolver().query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, null, null, null);
            if (cur != null) {
                try {
                    while (cur.moveToNext()) {
                        String path = cur.getString(0);
                        String disp = cur.getString(1);
                        long sz = cur.getLong(2);
                        long mod = cur.getLong(3) * 1000L;
                        if (path == null || path.isEmpty()) continue;
                        boolean ext = VideoScanner.isExternalPath(path, intPath);
                        File f = new File(path);
                        File par = f.getParentFile();
                        String folder = par != null ? par.getName() : (ext ? "USB" : "Interna");
                        String title = (disp != null && !disp.isEmpty()) ? VideoScanner.cleanTitle(disp) : VideoScanner.cleanTitle(f.getName());
                        mediaItems.add(new VideoScanner.VideoItem(path, title, folder, ext,
                                ext ? "Memoria USB" : "Memoria Interna", sz, mod));
                    }
                } finally {
                    cur.close();
                }
            }
        } catch (Throwable ignored) { }

        return VideoScanner.scanRoots(roots, mediaItems);
    }

    private void saveProgress(int posMs) {
        if (playlist.isEmpty() || currentIdx < 0 || currentIdx >= playlist.size()) return;
        VideoScanner.VideoItem v = playlist.get(currentIdx);
        videoPrefs.edit()
                .putString("last_path", v.path)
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
        if (playlist.isEmpty()) return;
        currentIdx = (idx + playlist.size()) % playlist.size();
        VideoScanner.VideoItem item = playlist.get(currentIdx);
        titleTv.setText(item.title);
        storageBadgeTv.setText(item.isExternalUsb ? "USB" : "INTERNA");
        GradientDrawable sb = new GradientDrawable();
        sb.setColor(item.isExternalUsb ? 0x3310B981 : 0x330EA5E9);
        sb.setCornerRadius(px(6));
        storageBadgeTv.setBackground(sb);
        storageBadgeTv.setTextColor(item.isExternalUsb ? 0xFF10B981 : 0xFF38BDF8);
        emptyTv.setVisibility(GONE);
        try {
            videoView.setVideoURI(Uri.fromFile(new File(item.path)));
        } catch (Exception e) {
            emptyTv.setText("No se pudo abrir: " + item.title);
            emptyTv.setVisibility(VISIBLE);
        }
    }

    private void showPicker() {
        if (!(ctx instanceof Activity)) return;
        final Activity act = (Activity) ctx;
        final int[] tab = {0}; // 0=Todos, 1=Interna, 2=USB
        final SakuraDialog sd = new SakuraDialog(act, "Biblioteca de videos",
                "EXPLORADOR AUTOMÁTICO", "Memoria interna y USB separadas automáticamente", 0.72f);

        final LinearLayout tabRow = sd.row();
        final LinearLayout listWrap = new LinearLayout(act);
        listWrap.setOrientation(LinearLayout.VERTICAL);

        final Runnable[] rebuild = new Runnable[1];
        final android.widget.Button bAll = sd.button("Todos (" + lastScan.all.size() + ")", 0xFF0EA5E9, v -> { tab[0] = 0; rebuild[0].run(); });
        final android.widget.Button bInt = sd.button("Interna (" + lastScan.internal.size() + ")", 0xFF38BDF8, v -> { tab[0] = 1; rebuild[0].run(); });
        final android.widget.Button bUsb = sd.button("USB (" + lastScan.externalUsb.size() + ")", 0xFF10B981, v -> { tab[0] = 2; rebuild[0].run(); });
        sd.add(tabRow, bAll);
        sd.add(tabRow, bInt);
        sd.add(tabRow, bUsb);

        sd.content.addView(listWrap, new LinearLayout.LayoutParams(-1, -2));

        rebuild[0] = () -> {
            sd.select(bAll, tab[0] == 0, 0xFF0EA5E9);
            sd.select(bInt, tab[0] == 1, 0xFF38BDF8);
            sd.select(bUsb, tab[0] == 2, 0xFF10B981);
            listWrap.removeAllViews();

            List<VideoScanner.VideoItem> shown = tab[0] == 1 ? lastScan.internal
                    : (tab[0] == 2 ? lastScan.externalUsb : lastScan.all);
            if (shown.isEmpty()) {
                TextView emp = sd.text(tab[0] == 2
                        ? "No se detectaron videos en memorias USB externas."
                        : "No se encontraron videos en esta categoría.", 15, false);
                emp.setTextColor(UiPalette.textSecondary);
                emp.setPadding(0, px(14), 0, px(14));
                listWrap.addView(emp);
                return;
            }
            for (final VideoScanner.VideoItem item : shown) {
                long mb = Math.max(1L, item.sizeBytes / (1024L * 1024L));
                String tag = item.isExternalUsb ? "USB · " : "Interna · ";
                String label = tag + item.title + " (" + item.folder + " · " + mb + " MB)";
                boolean isPlayingThis = !playlist.isEmpty() && currentIdx < playlist.size()
                        && playlist.get(currentIdx).path.equals(item.path);
                android.widget.Button rowBtn = sd.button(label,
                        item.isExternalUsb ? 0xFF10B981 : 0xFF0EA5E9, v -> {
                            playlist.clear();
                            playlist.addAll(shown);
                            int idx = shown.indexOf(item);
                            playIndex(Math.max(0, idx));
                            sd.dismiss();
                        });
                sd.select(rowBtn, isPlayingThis, item.isExternalUsb ? 0xFF10B981 : 0xFF0EA5E9);
                rowBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                rowBtn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                rlp.setMargins(0, px(3), 0, px(3));
                listWrap.addView(rowBtn, rlp);
            }
        };

        sd.fullButton("Reescanear memoria interna y USB", 0xFF0891B2, v -> {
            scanAsync(false);
            sd.dismiss();
        });
        rebuild[0].run();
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
        g.setColor(0x661E293B);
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
        return String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60);
    }
}
