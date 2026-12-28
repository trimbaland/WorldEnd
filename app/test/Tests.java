package org.worldend.app;

import java.io.*;
import java.util.*;

/** Plain Java tests: run by build.sh before every build. */
public class Tests {
    static int n;
    static void ok(boolean c, String what) { n++; if (!c) throw new AssertionError(what); }
    static void near(double a, double b, double tol, String what) { ok(Math.abs(a - b) <= tol, what + ": got " + a + ", wanted " + b); }
    static long utc(int y, int mo, int d, int h, int mi) {
        GregorianCalendar c = new GregorianCalendar(TimeZone.getTimeZone("UTC")); c.clear(); c.set(y, mo - 1, d, h, mi); return c.getTimeInMillis();
    }

    public static void main(String[] a) throws Exception {
        // Astronomical anchors: at an equinox the day is about 12 h 7 min at the equator, and solstice declination is 23.44.
        Calc.SunDay eq = Calc.sunDay(utc(2026, 3, 20, 12, 0), 0, 0);
        near((eq.set - eq.rise) / 60000.0, 727, 2, "equinox day length");
        near(Calc.sunPos(Calc.sunDay(utc(2026, 6, 21, 12, 0), 40, 0).noon, 40, 0)[1], 90 - 40 + 23.44, 0.05, "midsummer noon height");
        near(Calc.sunPos(Calc.sunDay(utc(2026, 12, 21, 12, 0), 40, 0).noon, 40, 0)[1], 90 - 40 - 23.44, 0.05, "midwinter noon height");
        // Madrid, 27 December: published times are about 08:37 and 17:55 local (UTC+1)
        Calc.SunDay m = Calc.sunDay(utc(2026, 12, 27, 12, 0), 40.4168, -3.7038);
        near((m.rise - utc(2026, 12, 27, 7, 37)) / 60000.0, 0, 3, "Madrid sunrise");
        near((m.set - utc(2026, 12, 27, 16, 55)) / 60000.0, 0, 3, "Madrid sunset");
        double[] p = Calc.sunPos(m.rise, 40.4168, -3.7038);
        near(p[1], -0.833, 0.05, "sun is on the horizon at sunrise"); near(p[0], 120, 3, "winter sunrise bearing");
        near(Calc.sunPos(m.noon, 40.4168, -3.7038)[0], 180, 0.2, "sun is due south at solar noon");
        // Same local day from just after midnight to just before the next, at far-apart longitudes
        for (double lon : new double[]{-170, -75, 0, 77, 175}) for (int h = 0; h < 48; h++) {
            long t = utc(2026, 5, 5, 0, 0) + h * 3600000L;
            Calc.SunDay s = Calc.sunDay(t, 35, lon);
            ok(Math.abs(t - s.noon) <= Calc.DAY / 2 + 600000, "nearest noon at " + lon + " hour " + h);
            ok(s.rise < s.noon && s.noon < s.set, "order");
        }
        ok(Calc.sunDay(utc(2026, 12, 21, 12, 0), 75, 20).state == -1, "polar night");
        ok(Calc.sunDay(utc(2026, 6, 21, 12, 0), 75, 20).state == 1, "midnight sun");
        // Known full moon 3 Jan 2026 10:03 UTC, new moon 17 Feb 2026 12:01 UTC
        near(Calc.moonAge(utc(2026, 1, 3, 10, 3)), 14.77, 0.8, "full moon");
        ok(Calc.moonLit(Calc.moonAge(utc(2026, 2, 17, 12, 1))) <= 1, "new moon is dark");
        ok(Calc.moonName(29.3).equals("New moon"), "wraps to new");

        near(Calc.metres(40.4168, -3.7038, 41.3874, 2.1686), 505000, 3000, "Madrid to Barcelona");
        near(Calc.bearing(0, 0, 0, 10), 90, 0.01, "due east"); near(Calc.bearing(10, 0, 0, 0), 180, 0.01, "due south");
        ok(Calc.compassPoint(350).equals("north") && Calc.compassPoint(225).equals("south-west"), "points");
        ok(Calc.dms(-3.7038, 'E', 'W').equals("3° 42' 13.7\" W"), "dms " + Calc.dms(-3.7038, 'E', 'W'));
        ok(Calc.dms(39.99999999, 'N', 'S').equals("40° 00' 00.0\" N"), "dms carries over");
        ok(Calc.parsePosition("40.4, -3.7")[1] == -3.7 && Calc.parsePosition("95, 1") == null && Calc.parsePosition("hi") == null && Calc.parsePosition("NaN 1") == null, "parse");

        ok(Calc.bleachDrops(1, 2, false) == 2 && Calc.bleachDrops(1, 0, false) == 10 && Calc.bleachDrops(5, 2, true) == 20 && Calc.bleachDrops(4, 1, false) == 12, "bleach");
        ok(Calc.span(59 * 60000).equals("59 min") && Calc.span(252 * 60000).equals("4 h 12 min") && Calc.span(3 * Calc.DAY).equals("3 days"), "spans");
        ok(Calc.parse("1,5") == 1.5 && Calc.parse("1798410000000") == 1798410000000.0 && Calc.parse("x") == 0 && Calc.parse("-2") == 0, "numbers");

        ok(Calc.morse("Sos").equals("... --- ..."), "morse"); ok(Calc.morse("a b").equals(".- / -..."), "morse words");
        ok(Calc.morse("ñ").equals("-."), "accents fold"); ok(Calc.morse(" hi ").equals(".... .."), "trim " + Calc.morse(" hi "));
        ok(Arrays.equals(Calc.morseUnits("SOS"), new int[]{1,-1,1,-1,1,-1,3,-1,3,-1,3,-1,1,-1,1,-1,1}), "sos timing");
        ok(Arrays.equals(Calc.morseUnits("E T"), new int[]{1,-7,3}), "word gap " + Arrays.toString(Calc.morseUnits("E T")));
        ok(Arrays.equals(Calc.morseUnits("EE"), new int[]{1,-3,1}), "letter gap");

        Guides g = Guides.read(new InputStreamReader(new FileInputStream(a[0] + "/guides.txt"), "UTF-8"));
        Set<String> tools = new HashSet<String>(Arrays.asList(Tools.IDS)), ids = new HashSet<String>();
        for (Guides.Guide x : g.all) {
            ok(ids.add(x.id), "duplicate id " + x.id); ok(x.summary.length() > 0, "no summary " + x.id); ok(x.lines.size() > 3, "thin " + x.id);
            for (String l : x.lines) {
                if (l.charAt(0) == '>') ok(g.get(l.substring(2)) != null, x.id + " links to missing guide " + l);
                if (l.charAt(0) == '$') ok(tools.contains(l.substring(2)), x.id + " links to missing tool " + l);
            }
        }
        String[][] find = {{"bleeding","bleeding"},{"nosebleed","teeth-eyes"},{"snake","poison"},{"cpr","cpr"},{"tourniquet","bleeding"},{"insulin","medicines"},
            {"boil water","water-safe"},{"deepfake","verify"},{"north","direction"},{"bleach","water-safe"},{"generator","co"},{"heart attack","shock"},{"CO","co"},{"walkie","radio"}};
        for (String[] f : find) {
            boolean in = false; List<Guides.Guide> r = g.search(f[0]);
            for (int i = 0; i < Math.min(3, r.size()); i++) in |= r.get(i).id.equals(f[1]);
            ok(in, "search '" + f[0] + "' should show " + f[1]);
        }
        ok(g.search("zzzqqq").isEmpty(), "no false hits");

        // Map: open every tile, and check the data makes sense
        final RandomAccessFile f = new RandomAccessFile(a[0] + "/map.bin", "r");
        MapData d = new MapData(new MapData.Source() { public byte[] read(int at, int l) throws IOException { byte[] b = new byte[l]; f.seek(at); f.readFully(b); return b; } });
        near(MapData.lat(MapData.worldY(51.14)), 51.14, 1e-9, "latitude there and back"); near(MapData.lon(MapData.worldX(-0.48)), -0.48, 1e-9, "longitude there and back");
        ok(d.detailed(d.lat, d.lon), "centre is inside the detail");
        long pieces = 0;
        for (long k : d.keys()) {
            int z = (int) (k >> 48), x = (int) (k >> 24 & 0xffffff), y = (int) (k & 0xffffff);
            MapData.Tile t = d.tile(z, x, y);
            for (float[] l : t.lines) if (l != null) { pieces += l.length / 4; for (float v : l) ok(v >= -20 && v <= 4116, "line outside its tile"); }
            for (List<float[]> rs : t.rings) if (rs != null) for (float[] r : rs) { ok(r.length >= 6, "ring too short"); for (float v : r) ok(v >= -20 && v <= 4116, "area outside its tile"); }
        }
        // No holes in the detail
        for (int z = 12; z <= 14; z += 2) { double w = 1 << z;
            for (int x = (int) (MapData.worldX(d.west) * w); x <= (int) (MapData.worldX(d.east) * w); x++) for (int y = (int) (MapData.worldY(d.north) * w); y <= (int) (MapData.worldY(d.south) * w); y++)
                ok(d.has(z, x, y), "missing tile " + z + "/" + x + "/" + y); }
        List<MapData.Place> ps = MapData.places(new InputStreamReader(new FileInputStream(a[0] + "/places.txt"), "UTF-8"));
        ps.addAll(MapData.places(new InputStreamReader(new FileInputStream(a[0] + "/streets.txt"), "UTF-8")));
        for (char k : "ehpswS".toCharArray()) ok(MapData.nearest(ps, k, d.lat, d.lon, 1).size() == 1, "has a place of kind " + k);
        List<MapData.Place> hit = MapData.find(ps, "cranleigh", 51.0, -0.4, 5);
        ok(hit.size() > 0 && Calc.metres(hit.get(0).lat, hit.get(0).lon, 51.1411, -0.4836) < 2500, "finds Cranleigh");
        String[][] look = {{"high street cranleigh", "High Street"}, {"knowle lane", "Knowle Lane"}, {"royal surrey", "Royal Surrey County Hospital (emergency)"}, {"st peters hospital", "St Peter's Hospital"}, {"guildford", "Guildford"}, {"horsham", "Horsham"}};
        for (String[] w : look) { List<MapData.Place> g2 = MapData.find(ps, w[0], 51.1408, -0.4866, 5); ok(g2.size() > 0 && g2.get(0).name.startsWith(w[1]), "find " + w[0] + " gave " + (g2.isEmpty() ? "nothing" : g2.get(0).name)); }
        List<MapData.Place> hs = MapData.nearest(ps, 'h', d.lat, d.lon, 99);
        ok(MapData.nearest(ps, 'e', d.lat, d.lon, 1).get(0).name.startsWith("Royal Surrey County Hospital"), "nearest A&E to Cranleigh");
        for (int i = 1; i < hs.size(); i++) ok(hs.get(i - 1).metres <= hs.get(i).metres, "nearest first");
        System.out.println(d.size() + " map tiles, " + pieces + " line pieces, " + ps.size() + " places, " + new File(a[0] + "/map.bin").length() / 1024 + " KB");
        System.out.println(n + " checks passed, " + g.all.size() + " guides");
    }
}
