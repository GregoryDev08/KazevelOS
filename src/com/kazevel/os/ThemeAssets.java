package com.kazevel.os;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import java.io.InputStream;
import java.util.Map;

/**
 * Cargador ligero de assets visuales en {@code assets/themes/} con liberacion explicita
 * al cambiar de tema para evitar OOM en radios Android con 2-4 GB de RAM.
 */
final class ThemeAssets {

    private static final String DIR = "themes/";
    // Cache acotada (~10 MB) para equilibrar nitidez y baja huella de memoria
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(10 * 1024) {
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
        if (ctx == null || fileName == null || fileName.isEmpty() || reqW <= 0 || reqH <= 0) return null;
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
            opts.inPreferredConfig = Bitmap.Config.RGB_565; // 2x menos RAM para fondos opacos
            if (fileName.startsWith("hw_") || fileName.startsWith("prop_")) {
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            }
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

    /** Libera fondos pesados de temas anteriores cuando el usuario cambia de tema. */
    static void clearBackgroundCache() {
        synchronized (CACHE) {
            Map<String, Bitmap> snap = CACHE.snapshot();
            for (String k : snap.keySet()) {
                if (k.startsWith("bg_") || k.startsWith("tex_")) {
                    CACHE.remove(k);
                }
            }
        }
    }

    static void trimAll() {
        synchronized (CACHE) {
            CACHE.evictAll();
        }
    }

    static String thumbFileForTheme(String themeId, String ignoredLegacyMood) {
        String id = ThemeConfig.normalizeStyleId(themeId, "", ignoredLegacyMood, "");
        return "thumb_" + id + ".webp";
    }

    static Bitmap thumbForTheme(Context ctx, String themeId, String ignoredLegacyMood) {
        return load(ctx, thumbFileForTheme(themeId, ignoredLegacyMood));
    }
}
