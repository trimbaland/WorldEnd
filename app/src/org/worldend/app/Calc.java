package org.worldend.app;

import java.util.Locale;

/** Pure arithmetic. No Android classes, so it can be tested on any computer. */
final class Calc {
    private Calc() {}

    static final long DAY = 86400000L;

    // ---- Sun (NOAA method, good to about a minute) ----

    /** {declination in degrees, equation of time in minutes} */
    private static double[] solar(long t) {
        double jc = (t / 86400000.0 + 2440587.5 - 2451545.0) / 36525.0;
        double l0 = mod(280.46646 + jc * (36000.76983 + jc * 0.0003032), 360);
        double m = 357.52911 + jc * (35999.05029 - 0.0001537 * jc);
        double e = 0.016708634 - jc * (0.000042037 + 0.0000001267 * jc);
        double c = sin(m) * (1.914602 - jc * (0.004817 + 0.000014 * jc))
                + sin(2 * m) * (0.019993 - 0.000101 * jc) + sin(3 * m) * 0.000289;
        double omega = 125.04 - 1934.136 * jc;
        double lambda = l0 + c - 0.00569 - 0.00478 * sin(omega);
        double eps0 = 23 + (26 + (21.448 - jc * (46.815 + jc * (0.00059 - jc * 0.001813))) / 60) / 60;
        double eps = eps0 + 0.00256 * cos(omega);
        double decl = Math.toDegrees(Math.asin(sin(eps) * sin(lambda)));
        double y = Math.pow(Math.tan(Math.toRadians(eps / 2)), 2);
        double eot = 4 * Math.toDegrees(y * sin(2 * l0) - 2 * e * sin(m) + 4 * e * y * sin(m) * cos(2 * l0)
                - 0.5 * y * y * sin(4 * l0) - 1.25 * e * e * sin(2 * m));
        return new double[]{decl, eot};
    }

    /**
     * Sunrise, solar noon and sunset for the solar day whose noon is nearest to t.
     * Rise and set are 0 when the sun does not cross the horizon that day; state then says why.
     */
    static final class SunDay { long rise, noon, set; int state; /* 0 normal, 1 always up, -1 always down */ }

    static SunDay sunDay(long t, double lat, double lon) {
        // UTC midnight of the day whose solar noon is closest to t
        long base = Math.round((t - DAY / 2 + lon * 240000.0) / DAY) * DAY;
        SunDay d = new SunDay();
        long guess = base + DAY / 2 - (long) (lon * 240000.0);
        d.noon = base + (long) ((720 - 4 * lon - solar(guess)[1]) * 60000);
        for (int s = -1; s <= 1; s += 2) {
            long when = d.noon;
            for (int i = 0; i < 3; i++) {
                double[] q = solar(when);
                double cosH = cos(90.833) / (cos(lat) * cos(q[0])) - Math.tan(Math.toRadians(lat)) * Math.tan(Math.toRadians(q[0]));
                if (cosH > 1) { d.state = -1; return d; }
                if (cosH < -1) { d.state = 1; return d; }
                double h = Math.toDegrees(Math.acos(cosH));
                when = base + (long) ((720 - 4 * lon - q[1] + s * 4 * h) * 60000);
            }
            if (s < 0) d.rise = when; else d.set = when;
        }
        return d;
    }

    /** {azimuth from true north, altitude}, both in degrees */
    static double[] sunPos(long t, double lat, double lon) {
        double[] q = solar(t);
        double min = mod(t / 60000.0, 1440);
        double ha = mod(min + q[1] + 4 * lon, 1440) / 4 - 180;
        double alt = Math.toDegrees(Math.asin(sin(lat) * sin(q[0]) + cos(lat) * cos(q[0]) * cos(ha)));
        double az = Math.toDegrees(Math.atan2(sin(ha), cos(ha) * sin(lat) - Math.tan(Math.toRadians(q[0])) * cos(lat))) + 180;
        return new double[]{mod(az, 360), alt};
    }

    // ---- Moon ----

    /** Days since new moon, 0 to 29.53. Good to about half a day. */
    static double moonAge(long t) {
        return mod((t - 947182440000L) / (double) DAY, 29.530588);
    }

    static String moonName(double age) {
        String[] n = {"New moon", "Waxing crescent", "First quarter", "Waxing gibbous",
                "Full moon", "Waning gibbous", "Last quarter", "Waning crescent"};
        return n[(int) Math.floor(age / 29.530588 * 8 + 0.5) % 8];
    }

    static int moonLit(double age) {
        return (int) Math.round((1 - Math.cos(2 * Math.PI * age / 29.530588)) * 50);
    }

    // ---- Places ----

    static double metres(double la1, double lo1, double la2, double lo2) {
        double a = Math.pow(sin((la2 - la1) / 2), 2) + cos(la1) * cos(la2) * Math.pow(sin((lo2 - lo1) / 2), 2);
        return 2 * 6371008.8 * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    static double bearing(double la1, double lo1, double la2, double lo2) {
        return mod(Math.toDegrees(Math.atan2(sin(lo2 - lo1) * cos(la2),
                cos(la1) * sin(la2) - sin(la1) * cos(la2) * cos(lo2 - lo1))), 360);
    }

    static String compassPoint(double deg) {
        String[] n = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
        return n[(int) Math.floor(mod(deg, 360) / 45 + 0.5) % 8];
    }

    static String distance(double m) {
        if (m < 1000) return Math.round(m / 10) * 10 + " m";
        return String.format(Locale.US, m < 20000 ? "%.1f km" : "%.0f km", m / 1000);
    }

    static String dms(double v, char pos, char neg) {
        long s = Math.round(Math.abs(v) * 36000);
        return String.format(Locale.US, "%d° %02d' %04.1f\" %c", s / 36000, s / 600 % 60, s % 600 / 10.0, v < 0 ? neg : pos);
    }

    /** Reads "40.4168, -3.7038". Returns null if it is not a valid position. */
    static double[] parsePosition(String s) {
        String[] p = s.trim().split("[,;\\s]+");
        if (p.length != 2) return null;
        try {
            double a = Double.parseDouble(p[0]), b = Double.parseDouble(p[1]);
            if (!(Math.abs(a) <= 90) || !(Math.abs(b) <= 180)) return null;
            return new double[]{a, b};
        } catch (NumberFormatException e) { return null; }
    }

    // ---- Water ----

    /**
     * Drops of plain bleach for some litres. strength: 0 = 1%, 1 = 3 to 4%, 2 = 5 to 9%.
     * CDC gives 10 per litre at 1% and 2 per litre at 5 to 9%. 3 per litre at 3 to 4% is the same dose by weight.
     */
    static int bleachDrops(double litres, int strength, boolean cloudy) {
        int per = strength == 0 ? 10 : strength == 1 ? 3 : 2;
        return (int) Math.round(litres * per * (cloudy ? 2 : 1));
    }

    // ---- Text ----

    static String span(long ms) {
        long min = Math.max(0, ms / 60000);
        if (min < 60) return min + " min";
        if (min < 48 * 60) return min / 60 + " h" + (min % 60 == 0 ? "" : " " + min % 60 + " min");
        return min / 1440 + " days" + (min / 60 % 24 == 0 ? "" : " " + min / 60 % 24 + " h");
    }

    static String number(double v) {
        if (v >= 100 || v == Math.rint(v)) return String.valueOf(Math.round(v));
        return String.format(Locale.US, "%.1f", v);
    }

    static double parse(String s) {
        try { double d = Double.parseDouble(s.trim().replace(',', '.')); return d >= 0 && d < 1e15 ? d : 0; }
        catch (NumberFormatException e) { return 0; }
    }

    /** Reads a stored number that may be below zero. */
    static double signed(String s) { try { return Double.parseDouble(s.trim()); } catch (NumberFormatException e) { return 0; } }

    // ---- Morse ----

    private static final String[] MORSE = {
        "A.-", "B-...", "C-.-.", "D-..", "E.", "F..-.", "G--.", "H....", "I..", "J.---", "K-.-", "L.-..", "M--",
        "N-.", "O---", "P.--.", "Q--.-", "R.-.", "S...", "T-", "U..-", "V...-", "W.--", "X-..-", "Y-.--", "Z--..",
        "0-----", "1.----", "2..---", "3...--", "4....-", "5.....", "6-....", "7--...", "8---..", "9----.",
        "?..--..", ",--..--", "/-..-."};

    static String morse(String text) {
        String s = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).toUpperCase(Locale.ROOT);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) {
                if (b.length() > 0 && b.charAt(b.length() - 1) != '/') b.append(" /");
                continue;
            }
            if (c == '.') { if (b.length() > 0) b.append(' '); b.append(".-.-.-"); continue; }
            for (String m : MORSE) if (m.charAt(0) == c) {
                if (b.length() > 0) b.append(' ');
                b.append(m, 1, m.length());
                break;
            }
        }
        String r = b.toString();
        return r.endsWith(" /") ? r.substring(0, r.length() - 2) : r;
    }

    /** On and off times in units. Positive is on, negative is off. "SOS" itself is sent as one unbroken sign. */
    static int[] morseUnits(String text) {
        boolean sos = text.trim().equalsIgnoreCase("SOS");
        String code = sos ? "...---..." : morse(text);
        java.util.ArrayList<Integer> out = new java.util.ArrayList<Integer>();
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            if (c == '.' || c == '-') {
                out.add(c == '.' ? 1 : 3);
                boolean more = i + 1 < code.length() && code.charAt(i + 1) != ' ';
                if (more) out.add(-1);
            } else if (c == ' ') {
                boolean word = i + 1 < code.length() && code.charAt(i + 1) == '/';
                out.add(word ? -7 : -3);
                if (word) i += 2;
            }
        }
        int[] r = new int[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }

    private static double sin(double d) { return Math.sin(Math.toRadians(d)); }
    private static double cos(double d) { return Math.cos(Math.toRadians(d)); }
    static double mod(double a, double b) { double r = a % b; return r < 0 ? r + b : r; }
}
