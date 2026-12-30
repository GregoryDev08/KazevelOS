package com.kazevel.os;

import android.app.Activity;
import android.graphics.Insets;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;

/**
 * Perfil universal de pantalla para adaptar Kazevel OS a radios 1024x600, 1280x720,
 * pantallas ultra-anchas tipo Tesla, tablets verticales y celulares con notch/cutout.
 */
final class ScreenProfile {

    enum Mode {
        COMPACT_LAND,
        STANDARD_LAND,
        ULTRAWIDE,
        PORTRAIT
    }

    final Mode mode;
    final int widthPx;
    final int heightPx;
    final float widthDp;
    final float heightDp;
    final float density;
    final float aspect;

    final int safeLeftPx;
    final int safeTopPx;
    final int safeRightPx;
    final int safeBottomPx;

    final int gridCols;
    final int gridRows;
    final int padPx;
    final int gapPx;
    final int cardRadiusPx;
    final int dockHeightPx;
    final boolean dockSideRail;

    final float titleSp;
    final float bodySp;
    final float heroSp;
    final float iconDp;

    private ScreenProfile(Mode mode, int widthPx, int heightPx, float density,
                          int safeLeftPx, int safeTopPx, int safeRightPx, int safeBottomPx) {
        this.mode = mode;
        this.widthPx = Math.max(1, widthPx);
        this.heightPx = Math.max(1, heightPx);
        this.density = density > 0f ? density : 1f;
        this.widthDp = this.widthPx / this.density;
        this.heightDp = this.heightPx / this.density;
        this.aspect = this.widthPx / (float) this.heightPx;
        this.safeLeftPx = safeLeftPx;
        this.safeTopPx = safeTopPx;
        this.safeRightPx = safeRightPx;
        this.safeBottomPx = safeBottomPx;

        switch (mode) {
            case ULTRAWIDE:
                this.gridCols = 16;
                this.gridRows = 6;
                this.padPx = px(14);
                this.gapPx = px(10);
                this.cardRadiusPx = px(20);
                this.dockHeightPx = px(62);
                this.dockSideRail = true;
                this.titleSp = clampSp(18f * scaleFactor(), 14f, 22f);
                this.bodySp = clampSp(13f * scaleFactor(), 11f, 16f);
                this.heroSp = clampSp(46f * scaleFactor(), 34f, 62f);
                this.iconDp = 24f;
                break;
            case PORTRAIT:
                this.gridCols = 6;
                this.gridRows = 10;
                this.padPx = px(12);
                this.gapPx = px(8);
                this.cardRadiusPx = px(18);
                this.dockHeightPx = px(58);
                this.dockSideRail = false;
                this.titleSp = clampSp(17f * scaleFactor(), 13f, 21f);
                this.bodySp = clampSp(13f * scaleFactor(), 11f, 15f);
                this.heroSp = clampSp(42f * scaleFactor(), 30f, 56f);
                this.iconDp = 22f;
                break;
            case COMPACT_LAND:
                this.gridCols = 12;
                this.gridRows = 6;
                this.padPx = px(10);
                this.gapPx = px(8);
                this.cardRadiusPx = px(16);
                this.dockHeightPx = px(52);
                this.dockSideRail = false;
                this.titleSp = clampSp(16f * scaleFactor(), 13f, 19f);
                this.bodySp = clampSp(12f * scaleFactor(), 10f, 14f);
                this.heroSp = clampSp(38f * scaleFactor(), 28f, 48f);
                this.iconDp = 20f;
                break;
            case STANDARD_LAND:
            default:
                this.gridCols = 12;
                this.gridRows = 6;
                this.padPx = px(14);
                this.gapPx = px(10);
                this.cardRadiusPx = px(20);
                this.dockHeightPx = px(58);
                this.dockSideRail = false;
                this.titleSp = clampSp(18f * scaleFactor(), 14f, 22f);
                this.bodySp = clampSp(13f * scaleFactor(), 11f, 16f);
                this.heroSp = clampSp(48f * scaleFactor(), 36f, 64f);
                this.iconDp = 22f;
                break;
        }
    }

    static ScreenProfile of(Activity activity) {
        if (activity == null) {
            return new ScreenProfile(Mode.COMPACT_LAND, 1024, 600, 1f, 0, 0, 0, 0);
        }
        DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        int w = dm.widthPixels;
        int h = dm.heightPixels;
        float d = dm.density;
        int sl = 0, st = 0, sr = 0, sb = 0;
        View decor = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
        if (decor != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            WindowInsets wi = decor.getRootWindowInsets();
            if (wi != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Insets cut = wi.getInsets(WindowInsets.Type.displayCutout());
                    sl = cut.left;
                    st = cut.top;
                    sr = cut.right;
                    sb = cut.bottom;
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    DisplayCutout dc = wi.getDisplayCutout();
                    if (dc != null) {
                        sl = dc.getSafeInsetLeft();
                        st = dc.getSafeInsetTop();
                        sr = dc.getSafeInsetRight();
                        sb = dc.getSafeInsetBottom();
                    }
                }
            }
        }
        return fromSize(w, h, d, sl, st, sr, sb);
    }

    static ScreenProfile fromSize(int widthPx, int heightPx, float density,
                                  int safeLeftPx, int safeTopPx, int safeRightPx, int safeBottomPx) {
        float w = Math.max(1, widthPx);
        float h = Math.max(1, heightPx);
        float aspect = w / h;
        float widthDp = w / (density > 0f ? density : 1f);
        Mode mode;
        if (heightPx > widthPx) {
            mode = Mode.PORTRAIT;
        } else if (aspect >= 2.15f) {
            mode = Mode.ULTRAWIDE;
        } else if (widthDp < 960f) {
            mode = Mode.COMPACT_LAND;
        } else {
            mode = Mode.STANDARD_LAND;
        }
        return new ScreenProfile(mode, widthPx, heightPx, density,
                safeLeftPx, safeTopPx, safeRightPx, safeBottomPx);
    }

    int usableWidthPx() {
        return Math.max(1, widthPx - safeLeftPx - safeRightPx);
    }

    int usableHeightPx() {
        return Math.max(1, heightPx - safeTopPx - safeBottomPx);
    }

    int cellWidthPx(int totalW) {
        int inner = Math.max(1, totalW - padPx * 2 - gapPx * (gridCols - 1));
        return inner / gridCols;
    }

    int cellHeightPx(int totalH) {
        int inner = Math.max(1, totalH - padPx * 2 - gapPx * (gridRows - 1));
        return inner / gridRows;
    }

    int px(float dp) {
        return Math.round(dp * density);
    }

    private float scaleFactor() {
        float ref = mode == Mode.PORTRAIT ? 412f : 1024f;
        float base = mode == Mode.PORTRAIT ? widthDp : widthDp;
        return Math.max(0.84f, Math.min(1.28f, base / ref));
    }

    static float clampSp(float sp, float minSp, float maxSp) {
        return Math.max(minSp, Math.min(maxSp, sp));
    }
}
