package com.gresoft.carlauncher;

import android.content.Context;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * FrameLayout que coloca a cada hijo directo con porcentajes de la pantalla, para que el diseño
 * calce sobre las imagenes de fondo (que se estiran a toda la pantalla, igual que el layout).
 *
 * Tag de un hijo directo: "x,y,w,h[,texto[,relleno]]"
 *   x, y, w, h : posicion y tamano en % del ancho/alto de la pantalla
 *   texto      : (solo TextView) tamano de letra en % del alto disponible; 0 = no tocar
 *   relleno    : fraccion (0..1) del lado menor usada como padding (iconos dentro de botones)
 * Tag especial:
 *   "t:texto"       : vista anidada dentro de otro grupo (TextView).
 *   "top_bar_host"  : barra Liquid Glass fija arriba al centro (ocupa ancho completo arriba).
 *
 * Si contentTopInset > 0, los hijos de fondo completos ("0,0,100,100") siguen llenando toda la
 * pantalla edge-to-edge mientras el resto del contenido se escala en [contentTopInset, h],
 * evitando cualquier sobreposicion con la barra de estado en los 8 temas.
 */
public class PctLayout extends FrameLayout {

    static final String TAG_TOP_BAR = "top_bar_host";

    private int lastAvailH = -1;
    private int contentTopInset = 0;

    public PctLayout(Context c) {
        super(c);
    }

    public PctLayout(Context c, AttributeSet a) {
        super(c, a);
    }

    public PctLayout(Context c, AttributeSet a, int style) {
        super(c, a, style);
    }

    public void setContentTopInset(int px) {
        int safe = Math.max(0, px);
        if (this.contentTopInset == safe) return;
        this.contentTopInset = safe;
        lastAvailH = -1;
        requestLayout();
    }

    public int getContentTopInset() {
        return contentTopInset;
    }

    /** Devuelve {x, y, w, h, texto, relleno} o null si el hijo no tiene tag de posicion. */
    private static float[] parse(View v) {
        Object t = v.getTag();
        if (!(t instanceof String)) return null;
        String s = (String) t;
        if (s.startsWith("t:") || TAG_TOP_BAR.equals(s)) return null;
        String[] p = s.split(",");
        if (p.length < 4) return null;
        float[] r = new float[6];
        for (int i = 0; i < p.length && i < 6; i++) {
            try {
                r[i] = Float.parseFloat(p[i].trim());
            } catch (NumberFormatException e) {
                r[i] = 0;
            }
        }
        return r;
    }

    private static boolean isFullBleed(float[] r) {
        return Math.abs(r[0]) < 0.01f
                && Math.abs(r[1]) < 0.01f
                && Math.abs(r[2] - 100f) < 0.01f
                && Math.abs(r[3] - 100f) < 0.01f;
    }

    private static void scaleText(View v, int h) {
        Object t = v.getTag();
        if (TAG_TOP_BAR.equals(t)) return;
        if (v instanceof TextView && t instanceof String) {
            String s = (String) t;
            float ts = 0;
            try {
                if (s.startsWith("t:")) {
                    ts = Float.parseFloat(s.substring(2));
                } else {
                    String[] p = s.split(",");
                    if (p.length > 4) ts = Float.parseFloat(p[4].trim());
                }
            } catch (NumberFormatException ignored) {
                ts = 0;
            }
            if (ts > 0) ((TextView) v).setTextSize(TypedValue.COMPLEX_UNIT_PX, h * ts / 100f);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) scaleText(g.getChildAt(i), h);
        }
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = MeasureSpec.getSize(hSpec);
        setMeasuredDimension(w, h);

        int inset = Math.max(0, Math.min(contentTopInset, h / 3));
        int availH = Math.max(1, h - inset);

        if (availH != lastAvailH) {
            lastAvailH = availH;
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                float[] r = parse(c);
                if (r != null && isFullBleed(r)) continue;
                scaleText(c, availH);
            }
        }

        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            Object tag = c.getTag();
            if (TAG_TOP_BAR.equals(tag)) {
                measureChild(c, wSpec, hSpec);
                continue;
            }
            float[] r = parse(c);
            if (r == null) {
                measureChild(c, wSpec, hSpec);
                continue;
            }
            boolean full = isFullBleed(r);
            int baseH = full ? h : availH;
            int cw = Math.round(w * r[2] / 100f);
            int ch = Math.round(baseH * r[3] / 100f);
            if (r[5] > 0) {
                int p = Math.round(Math.min(cw, ch) * r[5]);
                c.setPadding(p, p, p, p);
            }
            c.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int h = b - t;
        int inset = Math.max(0, Math.min(contentTopInset, h / 3));
        int availH = Math.max(1, h - inset);

        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            Object tag = c.getTag();
            if (TAG_TOP_BAR.equals(tag)) {
                int cw = c.getMeasuredWidth();
                int ch = c.getMeasuredHeight();
                int x = (w - cw) / 2;
                c.layout(x, 0, x + cw, ch);
                continue;
            }
            float[] p = parse(c);
            if (p == null) {
                c.layout(0, 0, c.getMeasuredWidth(), c.getMeasuredHeight());
                continue;
            }
            boolean full = isFullBleed(p);
            int x = Math.round(w * p[0] / 100f);
            int y = full ? Math.round(h * p[1] / 100f) : inset + Math.round(availH * p[1] / 100f);
            c.layout(x, y, x + c.getMeasuredWidth(), y + c.getMeasuredHeight());
        }
    }
}
