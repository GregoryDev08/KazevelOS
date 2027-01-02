package com.kazevel.os;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.Typeface;
import android.location.Location;
import android.view.MotionEvent;

import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.Projection;
import org.osmdroid.views.overlay.Overlay;

import java.util.List;

/**
 * Capa visual Pro del mapa:
 * - Rutas alternativas en gris y ruta activa con brillo neón cian/azul.
 * - Pines de incidentes viales estilo Waze (Policía, Tráfico, Accidente, Peligro, Bache).
 * - Círculo interactivo de radio offline para elegir exactamente qué zona descargar.
 * - Halo de precisión y flecha direccional del vehículo.
 */
final class RouteOverlay extends Overlay {

    interface LongPress {
        void onLongPress(GeoPoint point);
    }

    interface SingleTap {
        void onSingleTap(GeoPoint point);
    }

    private final NavState nav;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Point pt = new Point();
    private final Point edgePt = new Point();
    private final float density;
    private final boolean full;
    private Location me;
    private LongPress longPress;
    private SingleTap singleTap;

    private GeoPoint radiusCenter;
    private float radiusKm;

    RouteOverlay(NavState nav, float density, boolean full) {
        this.nav = nav;
        this.density = density;
        this.full = full;
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.DEFAULT_BOLD);
        textPaint.setTextSize(11f * density);
    }

    void setLongPress(LongPress l) { longPress = l; }
    void setSingleTap(SingleTap l) { singleTap = l; }
    void setMyLocation(Location l) { me = l; }

    void setRadiusPreview(GeoPoint center, float km) {
        this.radiusCenter = center;
        this.radiusKm = km;
    }

    @Override
    public boolean onSingleTapConfirmed(MotionEvent e, MapView map) {
        if (singleTap == null) return false;
        singleTap.onSingleTap((GeoPoint) map.getProjection().fromPixels((int) e.getX(), (int) e.getY()));
        return true;
    }

    @Override
    public boolean onLongPress(MotionEvent e, MapView map) {
        if (longPress == null) return false;
        longPress.onLongPress((GeoPoint) map.getProjection().fromPixels((int) e.getX(), (int) e.getY()));
        return true;
    }

    @Override
    public void draw(Canvas c, MapView map, boolean shadow) {
        if (shadow) return;
        Projection pr = map.getProjection();

        // 1) Rutas alternativas (no seleccionadas)
        List<NavState.RouteOption> alts = nav.alternatives();
        int selIdx = nav.selectedRouteIndex();
        if (alts.size() > 1) {
            for (int i = 0; i < alts.size(); i++) {
                if (i == selIdx) continue;
                drawPolyline(c, pr, alts.get(i).points, 0x9964748B, 6 * density);
            }
        }

        // 2) Ruta activa con efecto neón
        if (nav.route().size() > 1) {
            drawPolyline(c, pr, nav.route(), 0x4400E5FF, 14 * density);
            drawPolyline(c, pr, nav.route(), 0xFF0284C7, 9 * density);
            drawPolyline(c, pr, nav.route(), 0xFF38BDF8, 5 * density);
            drawDirectionChevrons(c, pr, nav.route());
        }

        // 3) Pines de incidentes viales estilo Waze
        if (full) {
            for (NavState.Incident inc : nav.activeIncidents()) {
                int col;
                String sym;
                switch (inc.type) {
                    case "policia": col = 0xFF2563EB; sym = "P"; break;
                    case "trafico": col = 0xFFDC2626; sym = "T"; break;
                    case "accidente": col = 0xFFE11D48; sym = "!"; break;
                    case "peligro": col = 0xFFF59E0B; sym = "▲"; break;
                    default: col = 0xFF7C3AED; sym = "●"; break;
                }
                pr.toPixels(inc.point(), pt);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFFFFFFF);
                c.drawCircle(pt.x, pt.y, 13 * density, paint);
                paint.setColor(col);
                c.drawCircle(pt.x, pt.y, 10.5f * density, paint);
                c.drawText(sym, pt.x, pt.y + 4 * density, textPaint);
            }
            for (NavState.Place place : nav.saved()) {
                dot(c, pr, place.point(), 0xFFF59E0B, 7);
            }
        }

        // 4) Destino
        if (nav.destination() != null) {
            dot(c, pr, nav.destination().point(), 0xFFFF2A54, 11);
        }

        // 5) Círculo de radio offline interactivo
        if (radiusCenter != null && radiusKm > 0f) {
            pr.toPixels(radiusCenter, pt);
            GeoPoint eastEdge = radiusCenter.destinationPoint(radiusKm * 1000.0, 90.0);
            pr.toPixels(eastEdge, edgePt);
            float radPx = Math.max(12f * density, (float) Math.hypot(edgePt.x - pt.x, edgePt.y - pt.y));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x2800E5FF);
            c.drawCircle(pt.x, pt.y, radPx, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f * density);
            paint.setColor(0xFF00E5FF);
            c.drawCircle(pt.x, pt.y, radPx, paint);
            // Cruz central
            float ch = 10f * density;
            c.drawLine(pt.x - ch, pt.y, pt.x + ch, pt.y, paint);
            c.drawLine(pt.x, pt.y - ch, pt.x, pt.y + ch, paint);
        }

        // 6) Vehículo actual (halo + flecha direccional neón)
        if (full && me != null) {
            pr.toPixels(new GeoPoint(me.getLatitude(), me.getLongitude()), pt);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x2A22D3EE);
            c.drawCircle(pt.x, pt.y, 24 * density, paint);
            c.save();
            c.rotate(me.hasBearing() ? me.getBearing() : 0, pt.x, pt.y);
            float s = 17 * density;
            path.reset();
            path.moveTo(pt.x, pt.y - s);
            path.lineTo(pt.x + s * 0.72f, pt.y + s * 0.8f);
            path.lineTo(pt.x, pt.y + s * 0.42f);
            path.lineTo(pt.x - s * 0.72f, pt.y + s * 0.8f);
            path.close();
            paint.setColor(0xFF00E5FF);
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.2f * density);
            paint.setColor(0xFFFFFFFF);
            c.drawPath(path, paint);
            c.restore();
        }
    }

    private void drawDirectionChevrons(Canvas c, Projection pr, List<GeoPoint> pts) {
        if (pts.size() < 4) return;
        float minSpacing = 62f * density;
        android.graphics.Point prev = new android.graphics.Point();
        android.graphics.Point cur = new android.graphics.Point();
        pr.toPixels(pts.get(0), prev);
        float acc = 0f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.0f * density);
        paint.setColor(0xE8FFFFFF);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        for (int i = 1; i < pts.size(); i++) {
            pr.toPixels(pts.get(i), cur);
            float dx = cur.x - prev.x;
            float dy = cur.y - prev.y;
            float seg = (float) Math.hypot(dx, dy);
            acc += seg;
            if (acc >= minSpacing && seg > 4f) {
                float angle = (float) Math.toDegrees(Math.atan2(dy, dx));
                float sz = 4.2f * density;
                c.save();
                c.translate(cur.x, cur.y);
                c.rotate(angle);
                path.reset();
                path.moveTo(-sz, -sz * 0.75f);
                path.lineTo(sz * 0.4f, 0f);
                path.lineTo(-sz, sz * 0.75f);
                c.drawPath(path, paint);
                c.restore();
                acc = 0f;
            }
            prev.set(cur.x, cur.y);
        }
    }

    private void drawPolyline(Canvas c, Projection pr, List<GeoPoint> pts, int color, float width) {
        if (pts == null || pts.size() < 2) return;
        path.reset();
        boolean first = true;
        for (GeoPoint g : pts) {
            pr.toPixels(g, pt);
            if (first) path.moveTo(pt.x, pt.y);
            else path.lineTo(pt.x, pt.y);
            first = false;
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(width);
        paint.setColor(color);
        c.drawPath(path, paint);
    }

    private void dot(Canvas c, Projection pr, GeoPoint g, int color, float radiusDp) {
        pr.toPixels(g, pt);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(pt.x, pt.y, (radiusDp + 3) * density, paint);
        paint.setColor(color);
        c.drawCircle(pt.x, pt.y, radiusDp * density, paint);
    }
}
