package com.kazevel.os;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Collections;
import java.util.List;

/**
 * Controlador compartido de ventana sobrepuesta (Waze / Maps / Spotify / cualquier app)
 * para los 8 temas distintos de ModularHome.
 *
 * Monta un chip compacto y discreto sobre el marco del mapa/app de cada tema:
 *   - Toque corto: abre o reposiciona la app en ventana libre sobre ese exacto marco
 *     (o Split-Screen / pantalla completa si el dispositivo no admite ventanas libres).
 *   - Toque largo: permite elegir la app (Waze, Google Maps u otra instalada).
 */
final class ThemeWindowController implements FreeformHost.HostCallbacks {

    private final WebHomeActivity a;
    private final FreeformHost freeform;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LinearLayout chip;
    private final TextView chipLabel;
    private View anchorView;
    private boolean enabled;
    private boolean active;

    private final View.OnLayoutChangeListener anchorLayoutListener =
            (v, l, t, r, b, ol, ot, or, ob) -> {
                if (l != ol || t != ot || r != or || b != ob) {
                    scheduleReposition();
                }
            };

    private final Runnable repositionTask = new Runnable() {
        @Override
        public void run() {
            positionChip();
            if (active && enabled) freeform.syncBounds();
        }
    };

    ThemeWindowController(WebHomeActivity activity) {
        this.a = activity;
        this.freeform = new FreeformHost(activity, this);

        chip = new LinearLayout(activity);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(px(9), px(4), px(9), px(4));
        chip.setElevation(px(10));
        chip.setVisibility(View.GONE);

        chipLabel = new TextView(activity);
        chipLabel.setTextColor(Color.WHITE);
        chipLabel.setTextSize(10.5f);
        chipLabel.setTypeface(Typeface.DEFAULT_BOLD);
        chip.addView(chipLabel);

        chip.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            openOrToggle();
        });
        chip.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            hide();
            showAppPicker();
            return true;
        });
    }

    private int px(float dp) {
        return Math.round(dp * a.getResources().getDisplayMetrics().density);
    }

    void attach(ViewGroup root, View anchor, boolean shouldEnable, String styleId) {
        if (this.anchorView != null && this.anchorView != anchor) {
            this.anchorView.removeOnLayoutChangeListener(anchorLayoutListener);
        }
        this.anchorView = anchor;
        if (this.anchorView != null) {
            this.anchorView.removeOnLayoutChangeListener(anchorLayoutListener);
            this.anchorView.addOnLayoutChangeListener(anchorLayoutListener);
        }
        this.enabled = shouldEnable && anchor != null
                && a.prefs.freeformMode() != FreeformHost.MODE_OFF;

        if (chip.getParent() != root) {
            if (chip.getParent() instanceof ViewGroup) {
                ((ViewGroup) chip.getParent()).removeView(chip);
            }
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.START);
            root.addView(chip, lp);
        }

        boolean light = ThemeConfig.STYLE_LUXURY.equals(styleId);
        int bgCol = light ? 0xE6FFFFFF : 0xCC0A1222;
        int strokeCol = light ? 0x880284C7 : 0x9938BDF8;
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(px(12));
        gd.setColor(bgCol);
        gd.setStroke(px(1), strokeCol);
        chip.setBackground(gd);
        chipLabel.setTextColor(light ? 0xFF0F172A : Color.WHITE);

        refreshLabel();
        if (!enabled) {
            freeform.hideAll();
            chip.setVisibility(View.GONE);
            return;
        }
        chip.setVisibility(View.VISIBLE);
        chip.bringToFront();
        scheduleReposition();
    }

    void refreshLabel() {
        String pkg = a.prefs.freeformSlotPkg(0);
        String name = shortLabel(pkg, "Waze");
        boolean canFree = freeform.isFreeformEnabledForSession();
        chipLabel.setText((canFree ? "▣ " : "↗ ") + name);
    }

    void scheduleReposition() {
        handler.removeCallbacks(repositionTask);
        handler.postDelayed(repositionTask, 120L);
    }

    private void positionChip() {
        if (!enabled || anchorView == null || anchorView.getWidth() < 80 || anchorView.getHeight() < 50
                || chip.getParent() == null) {
            return;
        }
        View parent = (View) chip.getParent();
        int[] aLoc = new int[2];
        int[] pLoc = new int[2];
        anchorView.getLocationOnScreen(aLoc);
        parent.getLocationOnScreen(pLoc);

        int relX = aLoc[0] - pLoc[0];
        int relY = aLoc[1] - pLoc[1];
        int estW = chip.getWidth() > 0 ? chip.getWidth() : px(72);
        // Usa setX/setY porque PctLayout coloca los hijos sin tag en (0,0) e ignora margins.
        float targetX = Math.max(relX + px(6), relX + anchorView.getWidth() - estW - px(8));
        float targetY = Math.max(px(4), relY + px(8));
        chip.setX(targetX);
        chip.setY(targetY);
        chip.bringToFront();
    }

    void openOrToggle() {
        if (!enabled || anchorView == null) return;
        String pkg = a.prefs.freeformSlotPkg(0);
        if (pkg == null || pkg.isEmpty()) {
            showAppPicker();
            return;
        }
        if (freeform.isFreeformEnabledForSession()) {
            if (freeform.isSlotShown(0)) {
                freeform.hideAll();
            } else {
                freeform.showSlot(0);
            }
        } else if (FreeformHost.isSplitCapable(a)) {
            if (!FreeformHost.openInSplitScreen(a, pkg)) {
                FreeformHost.openFullscreen(a, pkg);
            }
        } else {
            if (!FreeformHost.openFullscreen(a, pkg)) {
                Toast.makeText(a, shortLabel(pkg, pkg) + " no está instalada", Toast.LENGTH_SHORT).show();
            }
        }
    }

    void hide() {
        freeform.hideAll();
    }

    void onHostStart() {
        active = true;
        freeform.onHostStart();
        scheduleReposition();
    }

    void onHostStop() {
        active = false;
        freeform.onHostStop();
    }

    void onHostTopChanged(boolean isTop) {
        freeform.onHostTopChanged(isTop);
    }

    void onHomePressed() {
        freeform.onHomePressed();
    }

    void onOrientationChanged() {
        scheduleReposition();
    }

    void destroy() {
        if (anchorView != null) {
            anchorView.removeOnLayoutChangeListener(anchorLayoutListener);
            anchorView = null;
        }
        handler.removeCallbacksAndMessages(null);
        freeform.destroy();
    }

    private void showAppPicker() {
        final SakuraDialog sd = new SakuraDialog(a, "App para Ventana", 0.62f);
        PackageManager pm = a.getPackageManager();
        String cur = a.prefs.freeformSlotPkg(0);
        String[] top = {LauncherPrefs.PKG_WAZE, LauncherPrefs.PKG_MAPS};
        for (String p : top) {
            android.widget.Button b = sd.fullButton((p.equals(cur) ? "✓ " : "") + shortLabel(p, p),
                    0xFF10B981, v -> {
                        a.prefs.setFreeformSlotPkg(0, p);
                        FreeformHost.clearFailureFor(a, p);
                        refreshLabel();
                        scheduleReposition();
                        sd.dismiss();
                    });
            b.setTextSize(15.5f);
        }
        List<ResolveInfo> apps = pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        Collections.sort(apps, (x, y) ->
                String.valueOf(x.loadLabel(pm)).compareToIgnoreCase(String.valueOf(y.loadLabel(pm))));
        int shown = 0;
        for (ResolveInfo ri : apps) {
            final String pkg = ri.activityInfo.packageName;
            if (pkg.equals(a.getPackageName())) continue;
            if (LauncherPrefs.PKG_WAZE.equals(pkg) || LauncherPrefs.PKG_MAPS.equals(pkg)) continue;
            if (shown++ > 30) break;
            String lbl = String.valueOf(ri.loadLabel(pm));
            android.widget.Button b = sd.fullButton((pkg.equals(cur) ? "✓ " : "") + lbl,
                    0xFF334155, v -> {
                        a.prefs.setFreeformSlotPkg(0, pkg);
                        FreeformHost.clearFailureFor(a, pkg);
                        refreshLabel();
                        scheduleReposition();
                        sd.dismiss();
                    });
            b.setTextSize(15f);
        }
        sd.fullButton("Cerrar", 0xFF475569, v -> sd.dismiss());
        sd.show();
    }

    private String shortLabel(String pkg, String fallback) {
        if (pkg == null || pkg.isEmpty()) return fallback;
        if (LauncherPrefs.PKG_WAZE.equals(pkg)) return "Waze";
        if (LauncherPrefs.PKG_MAPS.equals(pkg)) return "Maps";
        try {
            PackageManager pm = a.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            return fallback;
        }
    }

    @Override
    public Rect getSlotBoundsOnScreen(int slot) {
        if (slot != 0 || anchorView == null || anchorView.getWidth() <= 0 || anchorView.getHeight() <= 0) {
            return null;
        }
        int[] loc = new int[2];
        anchorView.getLocationOnScreen(loc);
        int topPad = chip.getHeight() > 0 ? chip.getHeight() + px(12) : px(34);
        int sidePad = px(4);
        Rect r = new Rect(
                loc[0] + sidePad,
                loc[1] + Math.min(topPad, Math.max(px(6), anchorView.getHeight() / 4)),
                loc[0] + anchorView.getWidth() - sidePad,
                loc[1] + anchorView.getHeight() - sidePad
        );
        Rect screen = FreeformHost.screenBounds(a);
        if (!r.intersect(screen)) return null;
        return (r.width() >= 120 && r.height() >= 120) ? r : null;
    }

    @Override
    public String getSlotPackage(int slot) {
        return a.prefs.freeformSlotPkg(slot);
    }

    @Override
    public boolean canShowWindows() {
        return active && enabled;
    }

    @Override
    public void onSlotFallbackFullscreen(int slot, String pkg) {
        Toast.makeText(a, "Este sistema abrió " + shortLabel(pkg, pkg) + " a pantalla completa",
                Toast.LENGTH_SHORT).show();
    }
}
