package org.worldend.app;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.InflaterInputStream;

/** Reads map.bin and places.txt, which tools/make_map.py writes. No Android classes, so it can be tested on any computer. */
final class MapData {
    static final int EXTENT = 4096;
    static final int WOOD = 1, WATER = 2, BUILT = 3, OPEN = 4;
    static final int MOTORWAY = 32, MAIN = 33, SECOND = 34, MINOR = 35, TRACK = 36, PATH = 37, RAIL = 38, RIVER = 39, STREAM = 40, COAST = 41;
    static final int KINDS = 42;

    /** A file that can be read from any point. */
    interface Source { byte[] read(int at, int length) throws IOException; }

    static final class Label { int kind; String name; float x, y, angle, length; }

    static final class Tile {
        int zoom, x, y;
        /** By kind. Lines as x0 y0 x1 y1 for each piece, areas as rings. */
        final float[][] lines = new float[KINDS][];
        final List<float[]>[] rings = rings();
        final List<Label> labels = new ArrayList<Label>();
        Object[] drawn = new Object[8];
        @SuppressWarnings("unchecked") private static List<float[]>[] rings() { return (List<float[]>[]) new List<?>[8]; }
    }

    static final class Place {
        char kind;
        String name, near;
        double lat, lon;
        double metres; // set by nearest() and find()
        private String key, names; // made on the first search
        /** Kind e is the hospitals that take emergencies, which are also kind h. */
        boolean is(char k) { return k == 'e' ? kind == 'h' && (name.contains("(emergency)") || name.contains("A&E")) : kind == k; }
        String title() { return name.length() > 0 ? name : kindName(kind); }
    }

    private final Source source;
    private final Map<Long, int[]> index = new HashMap<Long, int[]>();
    double lat, lon, south, west, north, east;

    MapData(Source s) throws IOException {
        source = s;
        DataInputStream h = new DataInputStream(new ByteArrayInputStream(s.read(0, 56)));
        if (h.readInt() != 0x57454D31) throw new IOException("Not a map file");
        lat = h.readDouble(); lon = h.readDouble();
        south = h.readDouble(); west = h.readDouble(); north = h.readDouble(); east = h.readDouble();
        int n = h.readInt();
        DataInputStream d = new DataInputStream(new ByteArrayInputStream(s.read(56, n * 17)));
        for (int i = 0; i < n; i++) { int z = d.readByte(), x = d.readInt(), y = d.readInt(); index.put(key(z, x, y), new int[]{d.readInt(), d.readInt()}); }
    }

    int size() { return index.size(); }
    Iterable<Long> keys() { return index.keySet(); }
    static long key(int z, int x, int y) { return (long) z << 48 | (long) x << 24 | y; }
    boolean detailed(double la, double lo) { return la > south && la < north && lo > west && lo < east; }
    boolean has(int z, int x, int y) { return index.containsKey(key(z, x, y)); }

    Tile tile(int z, int x, int y) throws IOException {
        int[] at = index.get(key(z, x, y));
        if (at == null) return null;
        InputStream in = new InflaterInputStream(new ByteArrayInputStream(source.read(at[0], at[1])));
        byte[] b = new byte[at[1] * 4 + 1024];
        int n = 0;
        for (int r; (r = in.read(b, n, b.length - n)) >= 0; ) { n += r; if (n == b.length) b = Arrays.copyOf(b, n * 2); }
        Tile t = new Tile();
        t.zoom = z; t.x = x; t.y = y;
        Bytes q = new Bytes(b, n);
        String[] names = new String[q.number() + 1];
        for (int i = 1; i < names.length; i++) { int l = q.number(); names[i] = new String(b, q.at, l, "UTF-8"); q.at += l; }
        int cx = 0, cy = 0;
        float[][] buf = new float[KINDS][];
        int[] used = new int[KINDS];
        while (q.at < n) {
            int kind = b[q.at++];
            String name = names[q.number()];
            int parts = kind < 32 ? q.number() : 1;
            for (int p = 0; p < parts; p++) {
                float[] pts = new float[q.number() * 2];
                for (int i = 0; i < pts.length; i += 2) { pts[i] = cx += q.signed(); pts[i + 1] = cy += q.signed(); }
                if (kind < 32) {
                    if (t.rings[kind] == null) t.rings[kind] = new ArrayList<float[]>();
                    t.rings[kind].add(pts);
                    if (p == 0 && name != null) middle(t, kind, name, pts);
                } else {
                    int need = used[kind] + (pts.length / 2 - 1) * 4;
                    if (buf[kind] == null) buf[kind] = new float[Math.max(256, need)];
                    else if (buf[kind].length < need) buf[kind] = Arrays.copyOf(buf[kind], need * 2);
                    for (int i = 0; i + 3 < pts.length; i += 2) { System.arraycopy(pts, i, buf[kind], used[kind], 4); used[kind] += 4; }
                    if (name != null) along(t, kind, name, pts);
                }
            }
        }
        for (int k = 32; k < KINDS; k++) if (used[k] > 0) t.lines[k] = Arrays.copyOf(buf[k], used[k]);
        return t;
    }

    private static void middle(Tile t, int kind, String name, float[] p) {
        Label l = new Label();
        l.kind = kind; l.name = name;
        float x0 = p[0], x1 = x0, y0 = p[1], y1 = y0;
        for (int i = 0; i < p.length; i += 2) { x0 = Math.min(x0, p[i]); x1 = Math.max(x1, p[i]); y0 = Math.min(y0, p[i + 1]); y1 = Math.max(y1, p[i + 1]); }
        l.x = (x0 + x1) / 2; l.y = (y0 + y1) / 2; l.length = x1 - x0;
        t.labels.add(l);
    }

    /** Puts the name on the straightest long stretch: the chord of a window around the middle. */
    private static void along(Tile t, int kind, String name, float[] p) {
        float total = 0;
        for (int i = 2; i < p.length; i += 2) total += Math.hypot(p[i] - p[i - 2], p[i + 1] - p[i - 1]);
        float want = total / 2, run = 0;
        for (int i = 2; i < p.length; i += 2) {
            float d = (float) Math.hypot(p[i] - p[i - 2], p[i + 1] - p[i - 1]);
            if (run + d >= want && d > 0) {
                Label l = new Label();
                l.kind = kind; l.name = name; l.length = total;
                float f = (want - run) / d;
                l.x = p[i - 2] + (p[i] - p[i - 2]) * f; l.y = p[i - 1] + (p[i + 1] - p[i - 1]) * f;
                double a = Math.toDegrees(Math.atan2(p[i + 1] - p[i - 1], p[i] - p[i - 2]));
                l.angle = (float) (a > 90 ? a - 180 : a < -90 ? a + 180 : a);
                t.labels.add(l);
                return;
            }
            run += d;
        }
    }

    private static final class Bytes {
        final byte[] b; int at; final int end;
        Bytes(byte[] b, int end) { this.b = b; this.end = end; }
        int number() { int v = 0, s = 0; for (; ; ) { int c = b[at++]; v |= (c & 127) << s; if (c >= 0) return v; s += 7; } }
        int signed() { int v = number(); return (v & 1) == 0 ? v >>> 1 : -(v >>> 1) - 1; }
    }

    // ---- World coordinates, 0 to 1 from west to east and north to south ----

    static double worldX(double lon) { return (lon + 180) / 360; }
    static double worldY(double lat) { double s = Math.sin(Math.toRadians(lat)); return 0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI); }
    static double lon(double x) { return x * 360 - 180; }
    static double lat(double y) { return Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y)))); }

    // ---- Places ----

    static final String[][] USEFUL = {
        // mark on the map, name of the nearest one, kinds
        {"e", "Emergency hospital (A&E)"}, {"w", "Drinking water tap"}, {"g", "Spring"}, {"h", "Any hospital"}, {"d", "Doctor or clinic"}, {"p", "Pharmacy"}, {"a", "Defibrillator"},
        {"s", "Food shop"}, {"u", "Fuel"}, {"o", "Police"}, {"f", "Fire station"}, {"m", "Community hall"}, {"l", "Shelter"}, {"t", "Toilets"}, {"r", "Railway station"}, {"k", "Hilltop"}};

    static String kindName(char k) {
        if (k == 'h') return "Hospital";
        for (String[] u : USEFUL) if (u[0].charAt(0) == k) return u[1];
        return k == 'S' ? "Street" : k == 'C' ? "City" : k == 'T' ? "Town" : k == 'V' ? "Village" : "Hamlet or district";
    }

    static List<Place> places(Reader in) throws IOException {
        List<Place> all = new ArrayList<Place>();
        BufferedReader r = new BufferedReader(in, 16384);
        for (String l; (l = r.readLine()) != null; ) {
            String[] f = l.split("\t", -1);
            if (f.length != 5) throw new IOException("Bad place: " + l);
            Place p = new Place();
            p.kind = f[0].charAt(0); p.name = f[1]; p.near = f[4];
            p.lat = Integer.parseInt(f[2]) / 1e5; p.lon = Integer.parseInt(f[3]) / 1e5;
            all.add(p);
        }
        return all;
    }

    private static final Comparator<Place> CLOSER = new Comparator<Place>() { public int compare(Place a, Place b) { return Double.compare(a.metres, b.metres); } };

    /** The closest of one kind, closest first. */
    static List<Place> nearest(List<Place> all, char kind, double lat, double lon, int most) {
        List<Place> hits = new ArrayList<Place>();
        for (Place p : all) if (p.is(kind)) { p.metres = Calc.metres(lat, lon, p.lat, p.lon); hits.add(p); }
        Collections.sort(hits, CLOSER);
        return new ArrayList<Place>(hits.subList(0, Math.min(most, hits.size())));
    }

    /** Lower case with no accents or apostrophes, so "st marys" finds "St Mary's". */
    private static String plain(String s) {
        boolean ascii = true;
        for (int i = 0; i < s.length() && ascii; i++) ascii = s.charAt(i) < 128;
        return (ascii ? s.toLowerCase(java.util.Locale.ROOT) : Guides.fold(s)).replace('-', ' ').replace('(', ' ').replace("'", "").replace("\u2019", "");
    }

    /** Names with a word starting with each word typed: exact names first, then the closest. */
    static List<Place> find(List<Place> all, String query, double lat, double lon, int most) {
        final String q = plain(query).trim();
        List<Place> exact = new ArrayList<Place>(), rest = new ArrayList<Place>();
        if (q.length() == 0) return exact;
        String[] words = q.split("\\s+");
        for (Place p : all) {
            if (p.name.length() == 0) continue;
            if (p.key == null) { p.names = " " + plain(p.name); p.key = p.names + " " + plain(p.near); }
            String n = p.key;
            boolean ok = true;
            for (String w : words) if (!n.contains(" " + w)) { ok = false; break; }
            if (!ok || !p.names.contains(" " + words[0])) continue;
            p.metres = Calc.metres(lat, lon, p.lat, p.lon);
            (p.names.length() == q.length() + 1 && p.names.endsWith(q) ? exact : rest).add(p);
        }
        Collections.sort(exact, CLOSER);
        Collections.sort(rest, CLOSER);
        exact.addAll(rest);
        return new ArrayList<Place>(exact.subList(0, Math.min(most, exact.size())));
    }
}
