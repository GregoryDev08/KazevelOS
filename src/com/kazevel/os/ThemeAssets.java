package com.kazevel.os;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import java.io.InputStream;

/**
 * Cargador ligero de assets visuales en {@code assets/themes/} (fondos 3D, sprites metalicos
 * y miniaturas de temas para el carrusel del Centro de Control).
 */
final class ThemeAssets {

    private static final String DIR = "themes/";
    // Cache en memoria acotada (~6 MB) para hardware automotriz AC8227L (1-2 GB RAM)
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(6 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };

    private ThemeAssets() { }

    static Bitmap load(Context ctx, String fileName) {
        if (ctx == null || fileName == null || fileName.isEmpty()) return null;
        synchronized (CACHE) {
            Bitmap cached = CACHE.get(fileName);
            if (cached != null && !cached.isRecycled()) return cached;
        }
        try (InputStream is = ctx.getAssets().open(DIR + fileName)) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp = BitmapFactory.decodeStream(is, null, opts);
            if (bmp != null) {
                synchronized (CACHE) {
                    CACHE.put(fileName, bmp);
                }
            }
            return bmp;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Bitmap loadScaled(Context ctx, String fileName, int reqW, int reqH) {
        if (ctx == null || fileName == null || reqW <= 0 || reqH <= 0) return null;
        String key = fileName + "@" + reqW + "x" + reqH;
        synchronized (CACHE) {
            Bitmap cached = CACHE.get(key);
            if (cached != null && !cached.isRecycled()) return cached;
        }
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = ctx.getAssets().open(DIR + fileName)) {
                BitmapFactory.decodeStream(is, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while ((bounds.outWidth / (sample * 2)) >= reqW && (bounds.outHeight / (sample * 2)) >= reqH) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp;
            try (InputStream is2 = ctx.getAssets().open(DIR + fileName)) {
                bmp = BitmapFactory.decodeStream(is2, null, opts);
            }
            if (bmp != null) {
                synchronized (CACHE) {
                    CACHE.put(key, bmp);
                }
            }
            return bmp;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static String thumbFileForTheme(String themeId, String soundStageMood) {
        if (ThemeConfig.STYLE_SOUND_STAGE.equals(themeId)) {
            return "spl_carbon".equals(soundStageMood)
                    ? "thumb_sound_stage_carbon.webp"
                    : "thumb_sound_stage_pro.webp";
        }
        if (ThemeConfig.STYLE_RETRO.equals(themeId)) {
            themeId = ThemeConfig.STYLE_HIGHWAY;
        }
        return "thumb_" + themeId + ".webp";
    }

    static Bitmap thumbForTheme(Context ctx, String themeId, String soundStageMood) {
        return load(ctx, thumbFileForTheme(themeId, soundStageMood));
    }
}
