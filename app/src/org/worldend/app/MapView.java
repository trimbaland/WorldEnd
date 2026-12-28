package org.worldend.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Draws the map once into a picture, and draws again only when it is moved. Standing still costs nothing. */
final class MapView extends View {
    static final double MIN = 8, MAX = 17.5;
    private final Ui u;
    private final MapData data;
    private final List<MapData.Place> places;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    double x, y, zoom;
    /** The person, or NaN. */
    double meX = Double.NaN, meY;
    float meMetres;
    /** Saved places and the one being looked for. */
    final List<MapData.Place> marks = new ArrayList<MapData.Place>();
    char only;
    Runnable moved;

    private Bitmap pic;
    private double picX, picY, picZoom;
    private final Paint still = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final List<RectF> taken = new ArrayList<RectF>();
    private final Map<Long, MapData.Tile> cache = new LinkedHashMap<Long, MapData.Tile>(48, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, MapData.Tile> e) { return size() > 48; }
    };
    private final GestureDetector drag;
    private final ScaleGestureDetector pinch;
    private boolean pinching;

    MapView(Ui ui, MapData d, List<MapData.Place> all) {
        super(ui.c);
        u = ui; data = d; places = all;
        t.setTextAlign(Paint.Align.CENTER);
        Context c = ui.c;
        drag = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) { if (!pinching) shift(dx, dy); return true; }
            @Override public boolean onDoubleTap(MotionEvent e) { zoomBy(1, e.getX(), e.getY()); return true; }
        });
        drag.setIsLongpressEnabled(false);
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            float fx, fy;
            @Override public boolean onScaleBegin(ScaleGestureDetector g) { pinching = true; fx = g.getFocusX(); fy = g.getFocusY(); return true; }
            @Override public boolean onScale(ScaleGestureDetector g) {
                shift(fx - g.getFocusX(), fy - g.getFocusY());
                fx = g.getFocusX(); fy = g.getFocusY();
                zoomBy(Math.log(g.getScaleFactor()) / Math.log(2), fx, fy);
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
    }

    /** Pixels across the whole world. */
    private double world() { return 256 * u.dp * Math.pow(2, zoom); }

    void look(double lat, double lon, double z) { x = MapData.worldX(lon); y = MapData.worldY(lat); zoom = z; pic = null; changed(); }
    double lat() { return MapData.lat(y); }
    double lon() { return MapData.lon(x); }

    private void shift(float dx, float dy) { x = Math.max(0, Math.min(1, x + dx / world())); y = Math.max(0, Math.min(1, y + dy / world())); changed(); }

    void zoomBy(double by, float fx, float fy) {
        double to = Math.max(MIN, Math.min(MAX, zoom + by)), ox = fx - getWidth() / 2f, oy = fy - getHeight() / 2f, before = world();
        zoom = to;
        x += ox / before - ox / world();
        y += oy / before - oy / world();
        changed();
    }

    /** Draws everything again, after marks or the person's position change. */
    void redraw() { pic = null; invalidate(); }
    private void changed() {
        invalidate();
        if (moved == null || telling) return;
        // While a finger is down, five times a second is plenty for the figures below the map
        if (fingers) { telling = true; postDelayed(tell, 200); } else moved.run();
    }
    private boolean telling;
    private final Runnable tell = new Runnable() { @Override public void run() { telling = false; if (moved != null) moved.run(); } };
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(tell); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        getParent().requestDisallowInterceptTouchEvent(true);
        pinch.onTouchEvent(e);
        drag.onTouchEvent(e);
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) pinching = false;
        fingers = a != MotionEvent.ACTION_UP && a != MotionEvent.ACTION_CANCEL;
        if (!fingers) invalidate();
        return true;
    }
    private boolean fingers;

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { pic = null; }

    @Override protected void onDraw(Canvas g) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        double s = world();
        boolean same = pic != null && picZoom == zoom && picX == x && picY == y;
// Still covered by the picture, and at the same scale? Then sliding it is enough. While pinching, or being dragged fast, a rougher fit will do.
        boolean near = pic != null && (picZoom == zoom || fingers && Math.abs(picZoom - zoom) < 0.7)
                && Math.abs(picX - x) * s <= edge(w) * (fingers ? 1.4 : 1) && Math.abs(picY - y) * s <= edge(h) * (fingers ? 1.4 : 1);
        if (!(same || near)) {
            // Mid-drag, draw further ahead the way the finger is going, so one drawing lasts a whole swipe
            double hereX = x, hereY = y;
            if (fingers && pic != null && picZoom == zoom) {
                double aheadX = edge(w) * 0.95 / s, aheadY = edge(h) * 0.95 / s;
                x += Math.max(-aheadX, Math.min(aheadX, x - picX));
                y += Math.max(-aheadY, Math.min(aheadY, y - picY));
            }
            paint(w, h);
            x = hereX; y = hereY;
        }
        g.drawColor(u.bg);
        float f = (float) Math.pow(2, zoom - picZoom);
        g.save();
        g.translate((float) ((picX - x) * s) + w / 2f, (float) ((picY - y) * s) + h / 2f);
        g.scale(f, f);
        g.drawBitmap(pic, -pic.getWidth() / 2f, -pic.getHeight() / 2f, still);
        g.restore();
        // The middle, which "Save this spot" uses
        p.setStyle(Paint.Style.STROKE);
        p.setColor(u.strong);
        p.setStrokeWidth(u.px(1.5f));
        float r = u.px(5), l = u.px(14);
        g.drawLine(w / 2f - l, h / 2f, w / 2f - r, h / 2f, p); g.drawLine(w / 2f + r, h / 2f, w / 2f + l, h / 2f, p);
        g.drawLine(w / 2f, h / 2f - l, w / 2f, h / 2f - r, p); g.drawLine(w / 2f, h / 2f + r, w / 2f, h / 2f + l, p);
    }

    private static int edge(int size) { return size / 5; }

    private int water, waterEdge, wood, open, built;
    private void colours() {
        if (u.mode == Ui.DAY) { water = 0xFFBFDDF2; waterEdge = 0xFF1F6FA8; wood = 0xFFD3E8C8; open = 0xFFEAF4E2; built = 0xFFECECEC; }
        else if (u.mode == Ui.NIGHT) { water = 0xFF3A0000; waterEdge = 0xFF8A0000; wood = 0xFF140300; open = 0xFF0C0200; built = 0xFF1E0800; }
        // Greens and yellows only: no blue light
        else { water = 0xFF004A00; waterEdge = 0xFF00A000; wood = 0xFF0C1E00; open = 0xFF081200; built = 0xFF1C1700; }
    }

    private void paint(int w, int h) {
        // A little more than the screen holds, so small moves need no drawing at all
        w += 2 * edge(w); h += 2 * edge(h);
        if (pic == null || pic.getWidth() != w || pic.getHeight() != h) pic = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        picX = x; picY = y; picZoom = zoom;
        colours();
        Canvas g = new Canvas(pic);
        g.drawColor(u.bg);
        int level = zoom >= 13.4 ? 14 : zoom >= 11 ? 12 : 9;
        List<MapData.Tile> base = new ArrayList<MapData.Tile>(), fine = new ArrayList<MapData.Tile>();
        boolean gap = level > 9 && collect(level, w, h, fine);
        if (level == 9 || gap) collect(9, w, h, base);
        if (!base.isEmpty()) layers(g, base, w, h);
        // Detail replaces the wide view where it exists
        p.setStyle(Paint.Style.FILL);
        p.setColor(u.bg);
        if (gap) for (MapData.Tile q : fine) { RectF r = rect(q, w, h); g.drawRect(r, p); }
        if (!fine.isEmpty()) layers(g, fine, w, h);
        labels(g, fine.isEmpty() ? base : fine, w, h);
    }

    /** Loads the tiles in view. True if any are missing. */
    private boolean collect(int z, int w, int h, List<MapData.Tile> out) {
        double n = 1 << z, s = world(), hw = w / 2.0 / s, hh = h / 2.0 / s;
        boolean gap = false;
        for (int ty = (int) ((y - hh) * n); ty <= (int) ((y + hh) * n); ty++) for (int tx = (int) ((x - hw) * n); tx <= (int) ((x + hw) * n); tx++) {
            if (!data.has(z, tx, ty)) { gap = true; continue; }
            long k = MapData.key(z, tx, ty);
            MapData.Tile q = cache.get(k);
            if (q == null) {
                try { q = data.tile(z, tx, ty); } catch (IOException e) { gap = true; continue; }
                cache.put(k, q);
            }
            out.add(q);
        }
        return gap;
    }

    private RectF rect(MapData.Tile q, int w, int h) {
        double n = 1 << q.zoom, s = world();
        float l = (float) ((q.x / n - x) * s + w / 2.0), top = (float) ((q.y / n - y) * s + h / 2.0), size = (float) (s / n);
        return new RectF(l, top, l + size, top + size);
    }

    private static final int[] AREAS = {MapData.BUILT, MapData.OPEN, MapData.WOOD, MapData.WATER};
    private static final int[] LINES = {MapData.STREAM, MapData.RIVER, MapData.COAST, MapData.PATH, MapData.TRACK, MapData.RAIL, MapData.MINOR, MapData.SECOND, MapData.MAIN, MapData.MOTORWAY};

    private void layers(Canvas g, List<MapData.Tile> tiles, int w, int h) {
        p.setStyle(Paint.Style.FILL);
        for (int kind : AREAS) {
            p.setColor(kind == MapData.WATER ? water : kind == MapData.WOOD ? wood : kind == MapData.OPEN ? open : built);
            for (MapData.Tile q : tiles) {
                if (q.rings[kind] == null) continue;
                if (q.drawn[kind] == null) {
                    Path path = new Path();
                    path.setFillType(Path.FillType.EVEN_ODD);
                    for (float[] r : q.rings[kind]) {
                        path.moveTo(r[0], r[1]);
                        for (int i = 2; i < r.length; i += 2) path.lineTo(r[i], r[i + 1]);
                        path.close();
                    }
                    q.drawn[kind] = path;
                }
                enter(g, q, w, h);
                g.drawPath((Path) q.drawn[kind], p);
                g.restore();
            }
        }
        p.setStyle(Paint.Style.STROKE);
        for (int kind : LINES) {
            if (kind == MapData.SECOND && zoom < 10 || kind == MapData.RIVER && zoom < 9) continue;
            float width;
            int c;
            double z = zoom;
            switch (kind) {
                case MapData.MOTORWAY: width = z < 11 ? 3 : 5; c = u.danger; break;
                case MapData.MAIN: width = z < 11 ? 2 : z < 14 ? 3.5f : 5; c = u.strong; break;
                case MapData.SECOND: width = z < 11 ? 1 : z < 14 ? 2.2f : 4; c = u.text; break;
                case MapData.MINOR: width = z < 13 ? 0.8f : z < 15 ? 1.8f : 3; c = u.mode == Ui.DAY ? 0xFF6A6A6A : u.dim; break;
                case MapData.TRACK: width = 1; c = u.mode == Ui.DAY ? u.line : u.dim; break;
                case MapData.PATH: width = 1.2f; c = u.mode == Ui.DAY ? 0xFF8A4B00 : u.mode == Ui.NIGHT ? 0xFF8A2A00 : 0xFF9A5000; break;
                case MapData.RAIL: width = 1.6f; c = u.mode == Ui.DAY ? 0xFF303030 : u.line; break;
                case MapData.RIVER: width = z < 11 ? 1.2f : 2.5f; c = waterEdge; break;
                case MapData.COAST: width = 2; c = waterEdge; break;
                default: width = z < 14 ? 0.8f : 1.2f; c = waterEdge; break;
            }
            p.setColor(c);
            p.setStrokeCap(width >= 3 ? Paint.Cap.ROUND : Paint.Cap.BUTT);
            for (MapData.Tile q : tiles) {
                if (q.lines[kind] == null) continue;
                float f = enter(g, q, w, h);
                p.setStrokeWidth(width * u.dp / f);
                g.drawLines(q.lines[kind], p);
                g.restore();
            }
        }
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    private float enter(Canvas g, MapData.Tile q, int w, int h) {
        RectF r = rect(q, w, h);
        float f = r.width() / MapData.EXTENT;
        g.save();
        g.translate(r.left, r.top);
        g.scale(f, f);
        return f;
    }

    private float sx(double lon, int w) { return (float) ((MapData.worldX(lon) - x) * world() + w / 2.0); }
    private float sy(double lat, int h) { return (float) ((MapData.worldY(lat) - y) * world() + h / 2.0); }

    private void labels(Canvas g, List<MapData.Tile> tiles, int w, int h) {
        taken.clear();
        // The person and saved places first, so nothing covers them
        for (MapData.Place m : marks) {
            float a = sx(m.lon, w), b = sy(m.lat, h);
            if (a < 0 || b < 0 || a > w || b > h) continue;
            p.setStyle(Paint.Style.FILL);
            p.setColor(u.danger);
            Path d = new Path();
            float r = u.px(9);
            d.moveTo(a, b); d.lineTo(a - r, b - r * 1.6f); d.lineTo(a + r, b - r * 1.6f); d.close();
            g.drawPath(d, p);
            taken.add(new RectF(a - r, b - r * 2, a + r, b));
            text(g, m.title(), a, b + u.px(17), 15, u.danger, true, 0, true);
        }
        if (!Double.isNaN(meX)) {
            float a = (float) ((meX - x) * world() + w / 2.0), b = (float) ((meY - y) * world() + h / 2.0);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(u.danger);
            p.setStrokeWidth(u.px(1.5f));
            float r = (float) (meMetres * world() / (40075017 * Math.cos(Math.toRadians(MapData.lat(meY)))));
            if (r > u.px(12) && r < w * 2) g.drawCircle(a, b, r, p);
            p.setStrokeWidth(u.px(3));
            g.drawCircle(a, b, u.px(9), p);
            p.setStyle(Paint.Style.FILL);
            g.drawCircle(a, b, u.px(4), p);
            taken.add(new RectF(a - u.px(11), b - u.px(11), a + u.px(11), b + u.px(11)));
        }
        double s = world(), hw = w / 2.0 / s, hh = h / 2.0 / s;
        double west = MapData.lon(x - hw), east = MapData.lon(x + hw), north = MapData.lat(y - hh), south = MapData.lat(y + hh);
        List<MapData.Place> in = new ArrayList<MapData.Place>();
        for (MapData.Place q : places) if (q.lon > west && q.lon < east && q.lat > south && q.lat < north) in.add(q);
        // What was asked for goes on before any town name
        if (only != 0) for (MapData.Place q : in) if (q.is(only)) mark(g, q, w, h);
        String order = "CTV";
        for (int i = 0; i < 3; i++) for (MapData.Place q : in) if (q.kind == order.charAt(i) && (i == 0 || i == 1 && zoom >= 8.7 || zoom >= 11.2))
            text(g, q.name, sx(q.lon, w), sy(q.lat, h), i == 0 ? 20 : i == 1 ? 17 : 15, u.strong, true, 0, false);
        for (MapData.Place q : in) if (Character.isLowerCase(q.kind) && only == 0 && zoom >= (q.kind == 'h' ? 10.5 : 13.6)) mark(g, q, w, h);
        if (zoom >= 13) for (MapData.Place q : in) if (q.kind == 'H') text(g, q.name, sx(q.lon, w), sy(q.lat, h), 13, u.text, false, 0, false);
        for (int pass = MapData.MOTORWAY; pass <= MapData.RIVER; pass++) {
            for (MapData.Tile q : tiles) {
                RectF r = rect(q, w, h);
                float f = r.width() / MapData.EXTENT;
                for (MapData.Label l : q.labels) {
                    if (l.kind != pass && !(pass == MapData.RIVER && (l.kind == MapData.STREAM || l.kind == MapData.WATER))) continue;
                    float a = r.left + l.x * f, b = r.top + l.y * f;
                    if (a < 0 || b < 0 || a > w || b > h) continue;
                    boolean big = pass <= MapData.SECOND && l.kind >= 32;
                    if (big ? zoom < (pass == MapData.SECOND ? 12.5 : 9) : zoom < 14.6 && !(l.kind == MapData.RIVER && zoom >= 12)) continue;
                    String name = l.name;
                    // Far out, only the road number
                    if (big && zoom < 14.5) { int gap = name.indexOf(' '); String ref = gap < 0 ? name : name.substring(0, gap); if (ref.length() < 2 || "AMB".indexOf(ref.charAt(0)) < 0 || !Character.isDigit(ref.charAt(1))) continue; name = ref; }
                    if (near(name, a, b)) continue;
                    t.setTextSize(u.px(13));
                    t.setTypeface(u.regular);
                    if (!(big && zoom < 14.5) && l.kind >= 32 && t.measureText(name) > l.length * f * 1.1f) continue;
                    if (text(g, name, a, b, 13, l.kind >= MapData.RIVER || l.kind < 32 ? waterEdge : u.text, false, l.kind < 32 ? 0 : l.angle, false)) { said.add(name); saidAt.add(new float[]{a, b}); }
                }
            }
        }
        said.clear();
        saidAt.clear();
    }

    private final List<String> said = new ArrayList<String>();
    private final List<float[]> saidAt = new ArrayList<float[]>();
    private boolean near(String n, float a, float b) {
        for (int i = 0; i < said.size(); i++) if (said.get(i).equals(n) && Math.hypot(saidAt.get(i)[0] - a, saidAt.get(i)[1] - b) < u.px(190)) return true;
        return false;
    }

    /** What a mark looks like: a letter in a ring. The key on the Find page spells them out. */
    static String letter(char kind) {
        switch (kind) {
            case 'e': return "A&E"; case 'w': return "W"; case 'g': return "w"; case 'h': return "H"; case 'd': return "Dr"; case 'p': return "Ph"; case 'a': return "AED";
            case 's': return "Sh"; case 'u': return "Fu"; case 'o': return "Po"; case 'f': return "Fi"; case 'm': return "Ha"; case 'l': return "Sr"; case 't': return "WC"; case 'r': return "Tr"; default: return "▲";
        }
    }

    private void mark(Canvas g, MapData.Place q, int w, int h) {
        float a = sx(q.lon, w), b = sy(q.lat, h);
        String s = letter(q.is('e') ? 'e' : q.kind);
        t.setTypeface(u.bold);
        t.setTextSize(u.px(12));
        float half = t.measureText(s) / 2 + u.px(4), up = u.px(9);
        RectF r = new RectF(a - half, b - up, a + half, b + up);
        for (RectF o : taken) if (RectF.intersects(o, r)) return;
        taken.add(r);
        boolean care = "whdpag".indexOf(q.kind) >= 0;
        p.setStyle(Paint.Style.FILL);
        p.setColor(care ? u.strong : u.bg);
        g.drawRoundRect(r, u.px(3), u.px(3), p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(u.px(1.2f));
        p.setColor(u.strong);
        g.drawRoundRect(r, u.px(3), u.px(3), p);
        t.setStyle(Paint.Style.FILL);
        t.setColor(care ? u.bg : u.strong);
        g.drawText(s, a, b + u.px(4.3f), t);
        if (zoom >= 15.4 || q.is(only) && zoom >= 10) text(g, q.name, a, b + u.px(20), 13, u.strong, false, 0, false);
    }

    /** Writes a name with a dark edge, unless something is already there. */
    private boolean text(Canvas g, String s, float a, float b, float size, int colour, boolean bold, float angle, boolean force) {
        if (s.length() == 0) return false;
        t.setTypeface(bold ? u.bold : u.regular);
        t.setTextSize(u.px(size));
        float hw = t.measureText(s) / 2 + u.px(3), hh = u.px(size) * 0.62f;
        double r = Math.toRadians(angle);
        float bw = (float) (Math.abs(Math.cos(r)) * hw + Math.abs(Math.sin(r)) * hh), bh = (float) (Math.abs(Math.sin(r)) * hw + Math.abs(Math.cos(r)) * hh);
        RectF box = new RectF(a - bw, b - bh, a + bw, b + bh);
        if (!force) for (RectF o : taken) if (RectF.intersects(o, box)) return false;
        taken.add(box);
        g.save();
        g.rotate(angle, a, b);
        t.setStyle(Paint.Style.STROKE);
        t.setStrokeJoin(Paint.Join.ROUND);
        t.setStrokeWidth(u.px(3));
        t.setColor(u.bg);
        g.drawText(s, a, b + u.px(size) * 0.35f, t);
        t.setStyle(Paint.Style.FILL);
        t.setColor(colour);
        g.drawText(s, a, b + u.px(size) * 0.35f, t);
        g.restore();
        return true;
    }
}
