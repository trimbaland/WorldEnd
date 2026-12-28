package org.worldend.app;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ActivityInfo;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioTrack;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** One method per tool. Each draws its page and, if it uses a sensor, light, sound or timer, sets a.onLeave to stop it. */
final class ToolScreens {
    private final MainActivity a;
    private final Ui ui;

    ToolScreens(MainActivity a) { this.a = a; ui = a.ui; }

    private abstract class Go extends MainActivity.Go { }

    void show(String id) {
        a.backLink(null);
        int colon = id.indexOf(':');
        String arg = colon < 0 ? "" : id.substring(colon + 1);
        if (colon >= 0) id = id.substring(0, colon);
        if (!id.equals("supply") && !id.equals("place") && !id.equals("sign")) a.add(ui.title(Tools.name(id)));
        if (id.equals("torch")) torch();
        else if (id.equals("sos")) sos();
        else if (id.equals("morse")) morse();
        else if (id.equals("sign")) sign();
        else if (id.equals("compass")) compass(arg);
        else if (id.equals("position")) position();
        else if (id.equals("find")) find(arg);
        else if (id.equals("place")) place((int) Calc.parse(arg));
        else if (id.equals("sun")) sun();
        else if (id.equals("cpr")) cpr();
        else if (id.equals("timelog")) timelog();
        else if (id.equals("bleach")) bleach();
        else if (id.equals("rations")) rations();
        else if (id.equals("supplies")) supplies();
        else if (id.equals("supply")) supply(Integer.parseInt(arg));
        else if (id.equals("battery")) battery();
        else if (id.equals("storm")) storm();
        else if (id.equals("share")) share();
        else if (id.equals("people")) people();
        else if (id.equals("medical")) medical();
        else if (id.equals("notes")) notes();
        else if (id.equals("check-kit")) kit();
        else if (id.equals("backup")) backup();
    }

    // ---- Light and signals ----

    private void torch() {
        if (!a.signal.hasLight()) { a.add(ui.para("This phone has no flash that apps can use.")); return; }
        final TextView b = ui.button("", new Go() { void go() { a.torch(!a.torchOn); } });
        b.setMinHeight(ui.px(160));
        b.setTextSize(28);
        a.paintTorch(b);
        a.add(b);
        a.add(ui.gap(12));
        if (a.signal.canDim()) {
            a.add(ui.head("Brightness"));
            choose(new String[]{"Low", "Full"}, a.torchLow ? 0 : 1, new Pick() { void pick(int i) { a.torchLow = i == 0; if (a.torchOn) a.torch(true); } });
            a.add(ui.note("Low uses far less battery and is enough for a room."));
        }
        a.add(ui.para("Turn it on, then press the power button. The light stays on while the screen is off, which saves the most battery."));
    }

    private boolean withLight = true, withSound = true;
    private int sosKind, sosRest = 1;

    private void sos() {
        final boolean light = a.signal.hasLight();
        a.add(ui.para("Turn the volume up. Point the flash where people may look: along a road, a valley, or up at an aircraft."));
        a.add(ui.head("Signal"));
        choose(new String[]{"SOS", "Mountain"}, sosKind, new Pick() { void pick(int i) { sosKind = i; } });
        a.add(ui.note("Mountain: six signals in a minute, one minute's pause, repeat."));
        a.add(ui.head("Send with"));
        if (light) a.add(tick("Light", withLight, new Tick() { void set(boolean on) { withLight = on; } }));
        a.add(tick("Whistle sound", withSound, new Tick() { void set(boolean on) { withSound = on; } }));
        a.add(ui.head("Pause between SOS signals"));
        choose(new String[]{"3 s", "15 s", "60 s"}, sosRest, new Pick() { void pick(int i) { sosRest = i; } });
        a.add(ui.note("A longer pause makes the battery last longer."));
        a.add(ui.gap(12));
        TextView go = ui.button("Start signal", new Go() { void go() {
            if (!(withLight && light) && !withSound) { a.say("Choose light, sound or both."); return; }
            if (sosKind == 0) send(Calc.morseUnits("SOS"), 200, new int[]{3000, 15000, 60000}[sosRest], withLight && light, withSound, "Sending SOS");
            // six signals of 1 s, each 10 s apart, then a minute of silence
            else send(new int[]{1, -9, 1, -9, 1, -9, 1, -9, 1, -9, 1, -9}, 1000, 60000, withLight && light, withSound, "Sending mountain signal");
        } });
        go.setTextColor(ui.danger);
        go.setBackground(ui.box(ui.danger, 1.5f));
        a.add(go);
        a.add(ui.gap(12));
        a.rows(new String[][]{{"More ways to be seen", "Mirror, ground signs, helicopter", "g:signal"}, {"Position and places", "To tell rescuers where you are", "t:position"}});
    }

    /** Runs a signal on an almost black, fully dimmed screen. */
    private void send(int[] units, int ms, long rest, boolean light, boolean sound, String what) {
        a.cover(false);
        TextView stop = ui.button("Stop", new Go() { void go() { a.refresh(); } });
        stop.setMinHeight(ui.px(180));
        a.add(ui.title(what));
        a.add(ui.para("The screen is dimmed to save battery. Keep this page open: leaving it or locking the phone stops the signal."));
        a.add(ui.gap(16));
        a.add(stop);
        a.brightness(0.01f);
        a.onLeave = new Runnable() { public void run() { a.signal.stop(); } };
        a.signal.play(units, ms, rest, light, sound);
    }

    private String morseText = "";

    private void morse() {
        final TextView out = ui.label("", 24, ui.strong, true);
        final EditText e = ui.field("Your message", morseText, false, false);
        a.add((View) e);
        ui.pad(out, 0, 14, 0, 14);
        a.add(out);
        MainActivity.Watch w = new MainActivity.Watch() { void changed(String s) { morseText = s; out.setText(Calc.morse(s).replace('.', '•').replace('-', '–')); } };
        w.changed(morseText);
        e.addTextChangedListener(w);
        TextView l = ui.button("Send by light", sendMorse(true)), s = ui.button("Send by sound", sendMorse(false));
        a.add(a.signal.hasLight() ? ui.across(l, s) : ui.across(s));
        a.add(ui.note("It repeats every 5 seconds until you stop it."));
        a.add(ui.head("The code"));
        String all = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        LinearLayout r = null;
        for (int i = 0; i < all.length(); i++) {
            if (i % 3 == 0) { r = new LinearLayout(a); a.add(r); }
            String c = all.substring(i, i + 1);
            r.addView(ui.pad(ui.label(c + "   " + Calc.morse(c).replace('.', '•').replace('-', '–'), 18, ui.text, true), 0, 5, 0, 5), new LinearLayout.LayoutParams(0, -2, 1));
        }
    }

    private Go sendMorse(final boolean light) {
        return new Go() { void go() {
            int[] u = Calc.morseUnits(morseText);
            if (u.length == 0) { a.say("Type a message first."); return; }
            send(u, 200, 5000, light, !light, "Sending your message");
        } };
    }

    private String signText = "NEED HELP";

    private void sign() {
        a.add(ui.title("Big sign"));
        final EditText e = ui.field("Words to show", signText, true, false);
        a.add((View) e);
        final Go show = new Go() { void go() {
            signText = e.getText().toString().trim();
            if (signText.length() == 0) return;
            a.cover(true);
            a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            a.onLeave = new Runnable() { public void run() { a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED); } };
            final TextView t = new TextView(a) {
                @Override protected void onMeasure(int w, int h) {
                    int width = View.MeasureSpec.getSize(w), height = getResources().getDisplayMetrics().heightPixels - ui.px(110);
                    float hi = height, lo = ui.px(24);
                    int free = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
                    String[] words = getText().toString().split("\\s+");
                    while (hi - lo > 2) {
                        float mid = (hi + lo) / 2;
                        setTextSize(TypedValue.COMPLEX_UNIT_PX, mid);
                        float widest = 0;
                        for (String s : words) widest = Math.max(widest, getPaint().measureText(s));
                        super.onMeasure(w, free);
                        if (widest < width - 4 && getMeasuredHeight() <= height) lo = mid; else hi = mid;
                    }
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, lo);
                    super.onMeasure(w, h);
                }
            };
            t.setText(signText);
            t.setTypeface(ui.bold);
            t.setTextColor(ui.strong);
            t.setGravity(Gravity.CENTER);
            t.setIncludeFontPadding(false);
            t.setContentDescription(signText + ". Tap to close.");
            ui.tap(t, new Go() { void go() { a.refresh(); } });
            a.add((View) t);
        } };
        a.add(ui.gap(10));
        a.add(ui.button("Show it", show));
        a.add(ui.note("Tap the sign to close it. In bright sun, switch to Daylight colours on the Now page first."));
        a.add(ui.head("Ready-made"));
        for (final String s : new String[]{"NEED HELP", "NEED WATER", "NEED A DOCTOR", "WE ARE OK", "NECESITO AYUDA", "NECESITO UN MÉDICO"}) {
            a.add(ui.rule());
            a.add(ui.row(s, null, new Go() { void go() { e.setText(s); show.go(); } }));
        }
    }

    // ---- Finding the way ----

    private void compass(final String arg) {
        final SensorManager sm = (SensorManager) a.getSystemService(Context.SENSOR_SERVICE);
        final Sensor rot = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR), acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), mag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        if (mag == null) {
            a.add(ui.para("This phone has no compass sensor. You can still find north with the sun, a stick or the stars."));
            a.rows(new String[][]{{"Find north without a phone", "", "g:direction"}});
            return;
        }
        final double[] here = a.here();
        final JSONObject to = arg.length() == 0 ? null : a.list("places").optJSONObject((int) Calc.parse(arg));
        final double want = to == null || here == null ? Double.NaN : Calc.bearing(here[0], here[1], to.optDouble("lat"), to.optDouble("lon"));
        final TextView read = ui.big("");
        read.setGravity(Gravity.CENTER);
        final Ui.Dial dial = new Ui.Dial(ui, (float) want);
        a.add((View) dial);
        a.add(read);
        final TextView hint = ui.para("");
        hint.setGravity(Gravity.CENTER);
        a.add(hint);
        if (to != null && here != null) a.add(ui.para(Calc.metres(here[0], here[1], to.optDouble("lat"), to.optDouble("lon")) < 20 ? "You are already at " + to.optString("n") + ". " + fixAge()
                : to.optString("n") + " is " + Calc.distance(Calc.metres(here[0], here[1], to.optDouble("lat"), to.optDouble("lon")))
                + " away, to the " + Calc.compassPoint(want) + " (" + Math.round(want) + "°). " + fixAge()));
        if (here != null) {
            double[] s = Calc.sunPos(System.currentTimeMillis(), here[0], here[1]);
            a.add(ui.note(s[1] > 0 ? "Check it: the sun is now at " + Math.round(s[0]) + "°, " + Calc.compassPoint(s[0]) + "." : "Hold it flat, away from metal, magnets and cars."));
        }
        final float declination = here == null ? 0 : new GeomagneticField((float) here[0], (float) here[1], 0, System.currentTimeMillis()).getDeclination();
        final SensorEventListener l = new SensorEventListener() {
            final float[] g = new float[3], m = new float[3], r = new float[9], q = new float[9], o = new float[3];
            boolean gotG, gotM;
            float shown = 999, x, y;
            int trust = SensorManager.SENSOR_STATUS_ACCURACY_HIGH;
            @Override public void onSensorChanged(SensorEvent e) {
                if (e.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) {
                    float[] v = e.values.length > 4 ? java.util.Arrays.copyOf(e.values, 4) : e.values;
                    SensorManager.getRotationMatrixFromVector(r, v);
                } else {
                    boolean isG = e.sensor.getType() == Sensor.TYPE_ACCELEROMETER;
                    float[] d = isG ? g : m;
                    for (int i = 0; i < 3; i++) d[i] += (e.values[i] - d[i]) * ((isG ? gotG : gotM) ? 0.2f : 1);
                    if (isG) gotG = true; else gotM = true;
                    if (rot != null || !gotG || !gotM || !SensorManager.getRotationMatrix(r, null, g, m)) return;
                }
                int turn = a.getWindowManager().getDefaultDisplay().getRotation();
                int ax = turn == Surface.ROTATION_90 ? SensorManager.AXIS_Y : turn == Surface.ROTATION_180 ? SensorManager.AXIS_MINUS_X : turn == Surface.ROTATION_270 ? SensorManager.AXIS_MINUS_Y : SensorManager.AXIS_X;
                int ay = turn == Surface.ROTATION_90 ? SensorManager.AXIS_MINUS_X : turn == Surface.ROTATION_180 ? SensorManager.AXIS_MINUS_Y : turn == Surface.ROTATION_270 ? SensorManager.AXIS_X : SensorManager.AXIS_Y;
                SensorManager.remapCoordinateSystem(r, ax, ay, q);
                SensorManager.getOrientation(q, o);
                // Smooth as a direction, so 359 and 1 average to 0
                x += (Math.cos(o[0]) - x) * 0.3f;
                y += (Math.sin(o[0]) - y) * 0.3f;
                float deg = (float) Calc.mod(Math.toDegrees(Math.atan2(y, x)) + declination, 360);
                if (Math.abs(Calc.mod(deg - shown + 180, 360) - 180) < 1 && shown < 360) return;
                shown = deg;
                dial.turn(deg);
                read.setText(Math.round(deg) % 360 + "° " + Calc.compassPoint(deg));
                dial.setContentDescription("Facing " + Calc.compassPoint(deg));
                String h = "";
                if (trust <= SensorManager.SENSOR_STATUS_ACCURACY_LOW) h = "Not accurate yet. Move the phone in a figure of eight, away from metal.";
                else if (!Double.isNaN(want)) {
                    double off = Calc.mod(want - deg + 180, 360) - 180;
                    h = Math.abs(off) < 8 ? "Straight ahead" : "Turn " + (off > 0 ? "right " : "left ") + Math.round(Math.abs(off)) + "°";
                }
                if (!h.contentEquals(hint.getText())) hint.setText(h);
            }
            @Override public void onAccuracyChanged(Sensor s, int v) { if (s.getType() == Sensor.TYPE_MAGNETIC_FIELD) trust = v; }
        };
        // Ten readings a second look smooth enough. The usual rate for screens is seventeen.
        if (rot != null) sm.registerListener(l, rot, 100000);
        else sm.registerListener(l, acc, 100000);
        sm.registerListener(l, mag, rot != null ? 1000000 : 100000); // with rot, only for its accuracy
        a.onLeave = new Runnable() { public void run() { sm.unregisterListener(l); } };
    }

    private String fixAge() {
        String[] p = a.get("here").split(",");
        return p.length < 3 ? "Using " + a.guess() + " as your position. Get a fix first." : "From your position " + ago(Long.parseLong(p[2])) + ".";
    }

    private void position() {
        final String[] p = a.get("here").split(",");
        if (p.length >= 5) {
            final double la = Double.parseDouble(p[0]), lo = Double.parseDouble(p[1]);
            final String plain = String.format(Locale.US, "%.5f, %.5f", la, lo);
            TextView c = ui.label(plain, 28, ui.strong, true);
            c.setTextIsSelectable(true);
            a.add(c);
            a.add(ui.para(Calc.dms(la, 'N', 'S') + "\n" + Calc.dms(lo, 'E', 'W')));
            a.add(ui.note("Good to " + p[3] + " m" + (p[4].equals("x") ? "" : ". Height about " + p[4] + " m") + ", " + ago(Long.parseLong(p[2])) + "."));
            a.add(ui.note("Read the top line to rescuers, digit by digit."));
        } else a.add(ui.para("Go outside or to a window with a clear view of the sky. The first fix with no internet can take several minutes."));
        final TextView status = ui.para("");
        final TextView get = ui.button(p.length >= 5 ? "Update my position" : "Get my position", null);
        final Gps gps = new Gps() {
            void say(String t) { status.setText(t); }
            void begin() { get.setText("Looking for satellites"); }
            void end() { a.refresh(); }
        };
        ui.tap(get, new Go() { void go() { locate(gps); } });
        a.add(get);
        a.add(status);
        if (locateNow) { locateNow = false; locate(gps); }

        a.add(ui.head("Saved places"));
        JSONArray l = a.list("places");
        double[] here = a.here();
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            final int n = i;
            double la = o.optDouble("lat"), lo = o.optDouble("lon");
            a.add(ui.rule());
            a.add(ui.row(o.optString("n"), here == null ? "" : Calc.distance(Calc.metres(here[0], here[1], la, lo)) + ", " + Calc.compassPoint(Calc.bearing(here[0], here[1], la, lo)),
                    new Go() { void go() { a.open("t:place:" + n); } }));
        }
        if (l.length() > 0) a.add(ui.rule());
        else a.add(ui.para("Save home, your meeting point, and water. Then the compass can point you to them."));
        a.add(ui.gap(10));
        final EditText name = ui.field("Name, such as Home", "", false, false);
        final EditText at = ui.field("Latitude, longitude", spot != null ? spot : p.length >= 2 ? p[0] + ", " + p[1] : "", false, false);
        spot = null;
        at.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        a.add((View) name);
        a.add(ui.gap(8));
        a.add((View) at);
        a.add(ui.gap(8));
        a.add(ui.button("Save place", new Go() { void go() {
            double[] q = Calc.parsePosition(at.getText().toString());
            String s = name.getText().toString().trim();
            if (s.length() == 0) { a.say("Give the place a name."); return; }
            if (q == null) { a.say("Write the position like 40.41680, -3.70380"); return; }
            JSONArray all = a.list("places");
            all.put(object("n", s, "lat", q[0], "lon", q[1]));
            a.put("places", all.toString());
            a.refresh();
        } }));
    }

    private static String ago(long t) { long d = System.currentTimeMillis() - t; return d < 60000 ? "just now" : Calc.span(d) + " ago"; }

    private boolean locateNow;

    void permission(boolean granted) {
        if (granted) { locateNow = true; a.refresh(); }
        else a.say("Without permission the app cannot use GPS. You can still type a position.");
    }

    private static abstract class Gps {
        abstract void say(String t);
        void begin() { }
        void fix() { }
        abstract void end();
    }

    private boolean locating;

    /** Runs GPS until the fix is good, then stops it. */
    private void locate(final Gps gps) {
        if (a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
            return;
        }
        final LocationManager lm = (LocationManager) a.getSystemService(Context.LOCATION_SERVICE);
        if (lm.getProvider(LocationManager.GPS_PROVIDER) == null) { gps.say("This phone has no GPS."); return; }
        if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            gps.say("Location is off. Turn it on, come back, and try again.");
            open(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
            return;
        }
        if (locating) return;
        // Another app may have found the position a moment ago. That costs nothing.
        try {
            Location had = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (had != null && had.getAccuracy() <= 20 && SystemClock.elapsedRealtimeNanos() - had.getElapsedRealtimeNanos() < 20000000000L) { save(had); gps.fix(); gps.end(); return; }
        } catch (SecurityException e) { return; }
        locating = true;
        gps.begin();
        final Runnable before = a.onLeave;
        final long began = SystemClock.elapsedRealtime();
        a.stayAwake();
        a.busy = true;
        final Location[] best = new Location[1];
        final Runnable[] tick = new Runnable[1];
        final LocationListener l = new LocationListener() {
            long found;
            void finish() { stopGps(lm, this, tick[0], before); gps.end(); }
            @Override public void onLocationChanged(Location x) {
                if (best[0] == null || x.getAccuracy() <= best[0].getAccuracy()) best[0] = x;
                gps.say("Good to " + Math.round(best[0].getAccuracy()) + " m, still improving");
                save(best[0]);
                gps.fix();
                if (found == 0) found = SystemClock.elapsedRealtime();
                long since = SystemClock.elapsedRealtime() - found;
                // Good enough to walk by. Waiting longer costs more than the last few metres are worth.
                if (best[0].getAccuracy() <= 12 || best[0].getAccuracy() <= 25 && since > 8000 || since > 30000) finish();
            }
            @Override public void onStatusChanged(String s, int i, Bundle b) { }
            @Override public void onProviderEnabled(String s) { }
            @Override public void onProviderDisabled(String s) { }
        };
        tick[0] = new Runnable() { public void run() {
            long t = SystemClock.elapsedRealtime() - began;
            if (t > 480000 || (best[0] != null && t > 90000)) {
                stopGps(lm, l, this, before);
                gps.end();
                if (best[0] == null) a.say("No fix after 8 minutes. Try again in the open, away from tall buildings.");
                return;
            }
            if (best[0] == null) gps.say("Searching for " + Calc.span(t) + ". Keep this page open. GPS stops by itself.");
            a.dimIfIdle(15000);
            a.main.postDelayed(this, 10000);
        } };
        a.onLeave = new Runnable() { public void run() { stopGps(lm, l, tick[0], null); if (before != null) before.run(); } };
        try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, l); }
        catch (SecurityException e) { stopGps(lm, l, tick[0], before); gps.end(); return; }
        tick[0].run();
    }

    private void stopGps(LocationManager lm, LocationListener l, Runnable tick, Runnable before) {
        lm.removeUpdates(l);
        a.main.removeCallbacks(tick);
        locating = false;
        a.onLeave = before;
        a.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        a.undim();
    }

    /** Dated by the phone's clock, not the satellite's, because every age shown is worked out from the phone's clock. */
    private void save(Location x) {
        a.put("here", String.format(Locale.US, "%.5f,%.5f,%d,%d,%s", x.getLatitude(), x.getLongitude(), System.currentTimeMillis(), Math.round(x.getAccuracy()),
                x.hasAltitude() ? String.valueOf(Math.round(x.getAltitude())) : "x"));
    }

    private void place(final int i) {
        final JSONArray l = a.list("places");
        JSONObject o = l.optJSONObject(i);
        if (o == null) { a.add(ui.para("This place was deleted.")); return; }
        double la = o.optDouble("lat"), lo = o.optDouble("lon");
        a.add(ui.title(o.optString("n")));
        TextView c = ui.label(String.format(Locale.US, "%.5f, %.5f", la, lo), 24, ui.strong, true);
        c.setTextIsSelectable(true);
        a.add(c);
        double[] here = a.here();
        if (here != null) {
            double m = Calc.metres(here[0], here[1], la, lo), b = Calc.bearing(here[0], here[1], la, lo);
            a.add(ui.para(m < 20 ? "You are here." : Calc.distance(m) + " away in a straight line, to the " + Calc.compassPoint(b) + " (" + Math.round(b) + "°). About " + Calc.span((long) (m * 1.3 / 4000 * 3600000)) + " on foot by road."));
            a.add(ui.note(fixAge()));
        }
        a.add(ui.gap(8));
        a.add(ui.across(
            ui.button("Point me there", new Go() { void go() { a.open("t:compass:" + i); } }),
            ui.button("Show on map", onMap(la, lo, o.optString("n")))));
        a.add(ui.gap(12));
        a.add(a.confirm("Delete this place", new Go() { void go() { l.remove(i); a.put("places", l.toString()); a.back(); } }));
    }

    // ---- Map ----

    private MapData map;
    private List<MapData.Place> known, streets;

    /** Frees about 5 MB when the phone is short of memory. */
    void forgetMap() { map = null; known = streets = null; }

    private List<MapData.Place> places(String file) {
        try { return MapData.places(new java.io.InputStreamReader(a.getAssets().open(file), "UTF-8")); }
        catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }
    /** A spot picked on the map, on its way to the Save place form. */
    private String spot;

    private MapData map() {
        if (map != null) return map;
        try {
            final android.content.res.AssetFileDescriptor f = a.getAssets().openFd("map.bin");
            final java.nio.channels.FileChannel c = new java.io.FileInputStream(f.getFileDescriptor()).getChannel();
            map = new MapData(new MapData.Source() {
                final android.content.res.AssetFileDescriptor keep = f; // closing it would close the channel
                @Override public byte[] read(int at, int n) throws java.io.IOException {
                    java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(n);
                    while (b.hasRemaining()) if (c.read(b, keep.getStartOffset() + at + b.position()) < 0) throw new java.io.EOFException();
                    return b.array();
                }
            });
            known = places("places.txt");
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        return map;
    }

    private Go onMap(final double la, final double lo, final String name) {
        return new Go() { void go() { a.open(String.format(Locale.US, "t:map:%.5f,%.5f,%s", la, lo, name)); } };
    }

    /** arg is empty, one kind of place such as "w", or "lat,lon,name". */
    View mapPage(String arg) {
        final MapData d = map();
        final MapView v = new MapView(ui, d, known);
        String[] spotted = arg.length() > 1 ? arg.split(",", 3) : null;
        if (arg.length() == 1) v.only = arg.charAt(0);
        JSONArray saved = a.list("places");
        for (int i = 0; i < saved.length(); i++) { JSONObject o = saved.optJSONObject(i); v.marks.add(mark(o.optString("n"), o.optDouble("lat"), o.optDouble("lon"))); }
        final String[] me = a.get("here").split(",");
        String[] last = a.get("map").split(",");
        if (spotted != null && spotted.length == 3) {
            double la = Calc.signed(spotted[0]), lo = Calc.signed(spotted[1]);
            boolean had = false;
            for (MapData.Place m : v.marks) had |= Calc.metres(la, lo, m.lat, m.lon) < 5;
            if (!had) v.marks.add(0, mark(spotted[2], la, lo));
            v.look(la, lo, 15);
        } else if (last.length == 3) v.look(Calc.signed(last[0]), Calc.signed(last[1]), Math.max(MapView.MIN, Math.min(MapView.MAX, Calc.signed(last[2]))));
        else if (me.length >= 5 && d.detailed(Calc.signed(me[0]), Calc.signed(me[1]))) v.look(Calc.signed(me[0]), Calc.signed(me[1]), 14);
        else v.look(d.lat, d.lon, 13.5);
        if (v.only != 0) {
            // Wide enough to show the nearest one
            boolean real = me.length >= 5 && d.detailed(Calc.signed(me[0]), Calc.signed(me[1]));
            double la = real ? Calc.signed(me[0]) : v.lat(), lo = real ? Calc.signed(me[1]) : v.lon();
            List<MapData.Place> n = MapData.nearest(known, v.only, la, lo, 1);
            if (!n.isEmpty()) {
                double around = 40075017 * Math.cos(Math.toRadians(la)), dips = a.getResources().getDisplayMetrics().widthPixels / ui.dp;
                double z = Math.log(0.38 * dips * around / (256 * Math.max(200, n.get(0).metres))) / Math.log(2);
                v.look(la, lo, Math.max(MapView.MIN, Math.min(15, z)));
            }
        }
        showMe(v);

        LinearLayout all = ui.column();
        android.widget.FrameLayout box = new android.widget.FrameLayout(a);
        box.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -1));
        v.setContentDescription("Map. Use Find a place for a list you can read aloud.");
        TextView back = square("Back", new Go() { void go() { a.back(); } });
        box.addView(back, at(Gravity.TOP | Gravity.START, 84, 10));
        TextView in = square("+", new Go() { void go() { v.zoomBy(1, v.getWidth() / 2f, v.getHeight() / 2f); } });
        TextView out = square("\u2212", new Go() { void go() { v.zoomBy(-1, v.getWidth() / 2f, v.getHeight() / 2f); } });
        in.setContentDescription("Zoom in");
        out.setContentDescription("Zoom out");
        in.setTextSize(26);
        out.setTextSize(26);
        android.widget.FrameLayout.LayoutParams up = at(Gravity.BOTTOM | Gravity.END, 52, 10);
        up.bottomMargin = ui.px(72);
        box.addView(in, up);
        box.addView(out, at(Gravity.BOTTOM | Gravity.END, 52, 10));
        TextView credit = ui.label("© OpenStreetMap contributors", 11, ui.dim, false);
        credit.setBackgroundColor(ui.bg);
        ui.pad(credit, 4, 1, 4, 1);
        box.addView(credit, new android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START));
        all.addView(box, new LinearLayout.LayoutParams(-1, 0, 1));

        final TextView info = ui.label("", 15, ui.text, false);
        info.setMinLines(2);
        ui.pad(info, 14, 6, 14, 2);
        all.addView(info);
        final String gpsText[] = {""};
        v.moved = new Runnable() { public void run() {
            double la = v.lat(), lo = v.lon();
            String[] h = a.get("here").split(",");
            String s = String.format(Locale.US, "Middle: %.5f, %.5f", la, lo);
            if (h.length >= 5) {
                double hla = Calc.signed(h[0]), hlo = Calc.signed(h[1]), m = Calc.metres(hla, hlo, la, lo);
                s += m < 20 ? ", where you are" : ", " + Calc.distance(m) + " " + Calc.compassPoint(Calc.bearing(hla, hlo, la, lo)) + " of you";
            }
            info.setText(s + "\n" + (gpsText[0].length() > 0 ? gpsText[0] : !d.detailed(la, lo) ? "Main roads only out here" : h.length >= 5 ? "Your position: " + ago(Long.parseLong(h[2])) : "Tap Me to find where you are"));
        } };
        final Gps gps = new Gps() {
            boolean first = true;
            void say(String t) { gpsText[0] = t; v.moved.run(); }
            void begin() { first = true; }
            void fix() { showMe(v); if (first) { first = false; centreOnMe(v); } }
            void end() { gpsText[0] = ""; showMe(v); v.moved.run(); }
        };
        TextView mine = ui.button("Me", new Go() { void go() { centreOnMe(v); locate(gps); } });
        TextView find = ui.button("Find", new Go() { void go() { a.open("t:find"); } });
        TextView keep = ui.button("Save spot", new Go() { void go() { spot = String.format(Locale.US, "%.5f, %.5f", v.lat(), v.lon()); a.open("t:position"); } });
        for (TextView b : new TextView[]{mine, find, keep}) { b.setTextSize(16); ui.pad(b, 4, 6, 4, 6); b.setMinHeight(ui.px(48)); b.setSingleLine(); }
        LinearLayout r = ui.across(mine, find, keep);
        ui.pad(r, 10, 4, 10, 8);
        all.addView(r);
        v.moved.run();
        a.busy = true; // turning the phone only resizes the map
        a.onLeave = new Runnable() { public void run() { a.put("map", String.format(Locale.US, "%.5f,%.5f,%.2f", v.lat(), v.lon(), v.zoom)); } };
        if (locateNow) { locateNow = false; locate(gps); }
        return all;
    }

    private TextView square(String s, Go go) { TextView t = ui.button(s, go); t.setTextSize(16); ui.pad(t, 2, 2, 2, 2); t.setMinHeight(ui.px(52)); return t; }

    private android.widget.FrameLayout.LayoutParams at(int gravity, float width, float margin) {
        android.widget.FrameLayout.LayoutParams p = new android.widget.FrameLayout.LayoutParams(ui.px(width), ui.px(52), gravity);
        p.setMargins(ui.px(margin), ui.px(margin), ui.px(margin), ui.px(margin));
        return p;
    }

    private static MapData.Place mark(String name, double la, double lo) { MapData.Place p = new MapData.Place(); p.kind = '*'; p.name = name; p.near = ""; p.lat = la; p.lon = lo; return p; }

    private void showMe(MapView v) {
        String[] h = a.get("here").split(",");
        if (h.length < 5) return;
        double x = MapData.worldX(Calc.signed(h[1])), y = MapData.worldY(Calc.signed(h[0]));
        float good = (float) Calc.parse(h[3]);
        // About 2 metres on the ground
        if (Math.abs(x - v.meX) < 8e-8 && Math.abs(y - v.meY) < 8e-8 && Math.abs(good - v.meMetres) < 5) return;
        v.meX = x; v.meY = y; v.meMetres = good;
        v.redraw();
    }

    private void centreOnMe(MapView v) {
        String[] h = a.get("here").split(",");
        if (h.length >= 5) v.look(Calc.signed(h[0]), Calc.signed(h[1]), Math.max(v.zoom, 14));
    }

    private String finding = "";

    private void find(String kind) {
        final MapData d = map();
        double[] h = a.here();
        String[] last = a.get("map").split(",");
        boolean real = a.get("here").length() > 0 && h != null && d.detailed(h[0], h[1]);
        final double la = real ? h[0] : last.length == 3 ? Calc.signed(last[0]) : d.lat, lo = real ? h[1] : last.length == 3 ? Calc.signed(last[1]) : d.lon;
        String from = real ? "Distances are from your position. " + fixAge().replace("From your position ", "It was taken ") : "Distances are from the middle of the map. Get your position for your own.";
        if (kind.length() == 1) {
            a.add(ui.head(MapData.kindName(kind.charAt(0))));
            a.add(ui.note(from));
            if (kind.equals("e")) a.add(ui.note("From map volunteers' notes. Phone 999, 112 or 111 first if you can."));
            if (kind.equals("h")) a.warning("Many of these do not take emergencies. For those, go back and choose Emergency hospital.");
            a.add(ui.button("Show them on the map", new Kind(kind)));
            a.add(ui.gap(10));
            for (MapData.Place p : MapData.nearest(known, kind.charAt(0), la, lo, 20)) placeRow(a.page, p, la, lo);
            return;
        }
        final LinearLayout list = ui.column();
        final EditText q = ui.field("Street, village or place", finding, false, false);
        q.setSingleLine();
        a.add((View) q);
        a.add(list);
        final LinearLayout kinds = ui.column();
        a.add(kinds);
        final Runnable work = new Runnable() { public void run() {
            list.removeAllViews();
            boolean asked = finding.trim().length() > 1;
            kinds.setVisibility(asked ? View.GONE : View.VISIBLE);
            if (!asked) return;
            list.addView(ui.gap(10));
            if (streets == null) { streets = places("streets.txt"); streets.addAll(known); } // only a search needs them
            List<MapData.Place> hits = MapData.find(streets, finding, la, lo, 25);
            if (hits.isEmpty()) list.addView(ui.para("Nothing on the map has that name. Try only the first word."));
            for (MapData.Place p : hits) placeRow(list, p, la, lo);
        } };
        q.addTextChangedListener(new MainActivity.Watch() { void changed(String s) { finding = s; work.run(); } });
        kinds.addView(ui.head("Nearest"));
        kinds.addView(ui.note(from));
        for (final String[] u : MapData.USEFUL) {
            List<MapData.Place> n = MapData.nearest(known, u[0].charAt(0), la, lo, 1);
            if (n.isEmpty()) continue;
            MapData.Place p = n.get(0);
            kinds.addView(ui.rule());
            kinds.addView(ui.row(u[1] + "  [" + MapView.letter(u[0].charAt(0)) + "]", (p.name.length() > 0 ? p.name + ", " : "") + Calc.distance(p.metres) + " " + Calc.compassPoint(Calc.bearing(la, lo, p.lat, p.lon)),
                    new Go() { void go() { a.open("t:find:" + u[0]); } }));
        }
        kinds.addView(ui.rule());
        kinds.addView(ui.note("The letters in brackets are the marks on the map. Shops, taps and opening hours may have changed since the map was made."));
        work.run();
    }

    private final class Kind extends MainActivity.Go { final String k; Kind(String k) { this.k = k; } void go() { a.open("t:map:" + k); } }

    private void placeRow(LinearLayout to, MapData.Place p, double la, double lo) {
        String where = Calc.distance(p.metres) + " " + Calc.compassPoint(Calc.bearing(la, lo, p.lat, p.lon));
        String what = p.name.length() > 0 ? MapData.kindName(p.kind) + (p.near.length() > 0 && !p.near.equals(p.name) ? " near " + p.near : "") + ", " : p.near.length() > 0 ? "near " + p.near + ", " : "";
        to.addView(ui.rule());
        to.addView(ui.row(p.title(), what + where, onMap(p.lat, p.lon, p.title())));
    }

    private void sun() {
        double[] h = a.here();
        if (h == null) { a.add(ui.para("Get your position first.")); a.rows(new String[][]{{"Position and places", "", "t:position"}}); return; }
        long now = System.currentTimeMillis();
        Calc.SunDay s = Calc.sunDay(now, h[0], h[1]);
        if (s.state != 0) a.add(ui.para(s.state > 0 ? "The sun does not set today." : "The sun does not rise today."));
        else {
            pair("Sunrise", a.time(s.rise), "at " + Math.round(Calc.sunPos(s.rise, h[0], h[1])[0]) + "°");
            pair("Highest", a.time(s.noon), "due " + (Calc.sunPos(s.noon, h[0], h[1])[0] > 90 && Calc.sunPos(s.noon, h[0], h[1])[0] < 270 ? "south" : "north"));
            pair("Sunset", a.time(s.set), "at " + Math.round(Calc.sunPos(s.set, h[0], h[1])[0]) + "°");
            pair("Daylight", Calc.span(s.set - s.rise), "");
        }
        double[] p = Calc.sunPos(now, h[0], h[1]);
        pair("Sun now", p[1] > 0 ? Math.round(p[0]) + "° " + Calc.compassPoint(p[0]) : "Below the horizon", p[1] > 0 ? Math.round(p[1]) + "° high" : "");
        double age = Calc.moonAge(now);
        pair("Moon", Calc.moonName(age), Calc.moonLit(age) + "% lit");
        a.add(ui.note(a.get("here").length() == 0 ? "Worked out for " + a.guess() + ". Get your position for exact times." : "Worked out on the phone for your last position. Hills change what you see."));
        a.add(ui.head("Next days"));
        for (int i = 1; i <= 7; i++) {
            Calc.SunDay d = Calc.sunDay(s.noon + i * Calc.DAY, h[0], h[1]);
            if (d.state == 0) pair(android.text.format.DateFormat.format("EEE d MMM", d.noon).toString(), a.time(d.rise) + " to " + a.time(d.set), "");
        }
        a.rows(new String[][]{{"Find north without a phone", "", "g:direction"}});
    }

    private void pair(String k, String v, String extra) {
        LinearLayout r = new LinearLayout(a);
        r.addView(ui.label(k, 17, ui.dim, false), new LinearLayout.LayoutParams(0, -2, 2));
        r.addView(ui.label(extra.length() == 0 ? v : v + ", " + extra, 17, ui.strong, true), new LinearLayout.LayoutParams(0, -2, 3));
        a.add(ui.pad(r, 0, 7, 0, 7));
    }

    // ---- First aid ----

    private boolean cprBreaths = true;

    private void cpr() {
        a.add(ui.para("Push hard in the centre of the chest on every beep: 5 to 6 cm for an adult, a third of the chest for a child or baby. For a child, or after drowning, give 5 breaths first."));
        choose(new String[]{"30 and 2 breaths", "No breaths"}, cprBreaths ? 0 : 1, new Pick() { void pick(int i) { cprBreaths = i == 0; } });
        a.add(ui.gap(10));
        TextView go = ui.button("Start the beat", new Go() { void go() { beat(); } });
        go.setMinHeight(ui.px(120));
        go.setTextSize(24);
        a.add(go);
        a.add(ui.gap(10));
        a.rows(new String[][]{{"CPR, step by step", "", "g:cpr"}, {"Choking", "", "g:choking"}, {"Heavy bleeding", "", "g:bleeding"}});
    }

    private void beat() {
        a.cover(false);
        final TextView n = ui.label("1", 160, ui.strong, true);
        n.setGravity(Gravity.CENTER);
        final TextView say = ui.label("Push", 26, ui.text, true);
        say.setGravity(Gravity.CENTER);
        final TextView clock = ui.para("");
        clock.setGravity(Gravity.CENTER);
        a.add(n);
        a.add(say);
        a.add(clock);
        a.add(ui.gap(16));
        TextView stop = ui.button("Stop", new Go() { void go() { a.refresh(); } });
        stop.setMinHeight(ui.px(90));
        a.add(stop);
        final AudioTrack push = Signal.tone(1000, 60), breathe = Signal.tone(500, 500);
        final long began = SystemClock.uptimeMillis();
        final Runnable tick = new Runnable() {
            int count;
            long next = began, swap = 120000;
            public void run() {
                long t = SystemClock.uptimeMillis() - began;
                if (cprBreaths && count == 30) {
                    count = 0;
                    n.setText("2");
                    say.setText(t >= swap ? "breaths, then swap over" : "breaths");
                    if (t >= swap) swap += 120000;
                    Signal.beep(breathe);
                    next += 5000;
                } else {
                    count++;
                    n.setText(String.valueOf(count));
                    say.setText(!cprBreaths && t >= swap && t < swap + 5000 ? "Swap over now" : "Push");
                    if (!cprBreaths && t >= swap + 5000) swap += 120000;
                    if (!cprBreaths && count == 100) count = 0;
                    Signal.beep(push);
                    next += 545; // 110 a minute
                }
                String c = "Going for " + t / 60000 + ":" + String.format(Locale.US, "%02d", t / 1000 % 60);
                if (!c.contentEquals(clock.getText())) clock.setText(c);
                a.main.postAtTime(this, Math.max(next, SystemClock.uptimeMillis()));
            }
        };
        a.onLeave = new Runnable() { public void run() { a.main.removeCallbacks(tick); push.release(); breathe.release(); } };
        tick.run();
    }

    private void timelog() {
        a.add(ui.para("Tap to record the time now. Write it on the person too."));
        String[] kinds = {"Tourniquet on", "Medicine given", "Injury happened", "Symptoms began", "Vomited", "Passed urine"};
        for (int i = 0; i < kinds.length; i += 2) a.add(ui.across(logButton(kinds[i]), logButton(kinds[i + 1])));
        final EditText e = ui.field("Something else, such as paracetamol 1 g, Ana", "", false, false);
        a.add(ui.gap(5));
        a.add((View) e);
        a.add(ui.gap(8));
        a.add(ui.button("Record it now", new Go() { void go() { String s = e.getText().toString().trim(); if (s.length() > 0) log(s); } }));
        final JSONArray l = a.list("log");
        if (l.length() == 0) return;
        a.add(ui.head("Recorded"));
        for (int i = l.length() - 1; i >= 0; i--) {
            JSONObject o = l.optJSONObject(i);
            a.add(ui.rule());
            a.add(ui.row(o.optString("n"), MainActivity.dateTime(o.optLong("t")) + ", " + ago(o.optLong("t")), null));
        }
        a.add(ui.gap(12));
        a.add(a.confirm("Clear the log", new Go() { void go() { a.put("log", null); a.refresh(); } }));
    }

    private TextView logButton(final String s) { return ui.button(s, new Go() { void go() { log(s); } }); }

    private void log(String s) {
        JSONArray l = a.list("log");
        l.put(object("n", s, "t", System.currentTimeMillis()));
        a.put("log", l.toString());
        a.refresh();
    }

    // ---- Water and food ----

    private int strength = 2;
    private boolean cloudy;

    private void bleach() {
        final TextView out = ui.big(""), more = ui.para("");
        final EditText litres = ui.field("Litres", "1", false, true);
        final Runnable work = new Runnable() { public void run() {
            double v = Calc.parse(litres.getText().toString());
            int d = Calc.bleachDrops(v, strength, cloudy);
            out.setText(d + (d == 1 ? " drop" : " drops"));
            more.setText(v <= 0 ? "Enter how many litres you have." : (d >= 20 ? "That is about " + Calc.number(d * 0.05) + " ml. " : "") + "Stir and wait 30 minutes. It should smell faintly of chlorine. If not, repeat once and wait 15 minutes more.");
        } };
        a.add(ui.head("Litres of water"));
        a.add((View) litres);
        a.add(ui.head("Strength on the bottle"));
        choose(new String[]{"About 1%", "3 to 4%", "5 to 9%"}, strength, new Pick() { void pick(int i) { strength = i; work.run(); } });
        a.add(ui.note("35 to 45 g of chlorine per litre means 3 to 4%. Do not use bleach stronger than 9%."));
        a.add(tick("The water is cloudy, coloured or very cold", cloudy, new Tick() { void set(boolean on) { cloudy = on; work.run(); } }));
        a.add(out);
        a.add(more);
        a.warning("Plain bleach only: no scent, no colour, no added cleaner. It does not remove fuel, chemicals or salt.");
        litres.addTextChangedListener(new MainActivity.Watch() { void changed(String s) { work.run(); } });
        work.run();
        a.rows(new String[][]{{"Make water safe to drink", "Boiling is better if you can", "g:water-safe"}});
        a.add(ui.note("Doses from US CDC and EPA. The 3 to 4% dose is worked out to give the same chlorine. A drop is taken as 0.05 ml."));
    }

    private void rations() {
        final TextView out = ui.para("");
        final Runnable work = new Runnable() { public void run() { out.setText(rationText()); } };
        saved("People", "r.people", work);
        saved("Safe water in litres", "r.water", work);
        saved("Food in kcal", "r.food", work);
        a.add(ui.gap(14));
        out.setTextSize(20);
        out.setTextColor(ui.strong);
        a.add(out);
        work.run();
        a.add(ui.note("Uses 4 litres of water and 2,000 kcal per person per day. Drinking alone is about 2 litres, more in heat."));
        a.add(ui.head("Rough kcal in food"));
        for (String[] f : new String[][]{{"1 kg rice, pasta or flour", "3,500"}, {"1 kg dry beans or lentils", "3,400"}, {"1 litre of oil", "8,200"}, {"1 kg sugar", "4,000"}, {"1 kg nuts", "6,000"}, {"Tin of beans, 400 g", "350"}, {"Tin of tuna in oil", "200"}, {"Loaf of bread", "1,200"}}) pair(f[0], f[1], "");
        a.rows(new String[][]{{"Make food last", "", "g:ration"}, {"How much water, and how to store it", "", "g:water-store"}});
    }

    private String rationText() {
        double p = Math.max(1, Calc.parse(a.get("r.people"))), w = Calc.parse(a.get("r.water")), f = Calc.parse(a.get("r.food"));
        if (w == 0 && f == 0) return "Enter what you have to see how long it lasts.";
        String s = "";
        if (w > 0) s += "Water: " + days(w / (4 * p)) + ". For drinking only, " + days(w / (2 * p)) + ".";
        if (f > 0) s += (w > 0 ? "\n" : "") + "Food: " + days(f / (2000 * p)) + ".";
        return s;
    }

    private static String days(double d) { return d < 1 ? "less than a day" : d < 1.05 ? "1 day" : Calc.number(Math.floor(d * 10) / 10) + " days"; }

    String rationLine() {
        double p = Math.max(1, Calc.parse(a.get("r.people"))), w = Calc.parse(a.get("r.water"));
        return w > 0 ? "Water for " + days(w / (4 * p)) : "Work out your water and food";
    }

    private void supplies() {
        final JSONArray l = a.list("supplies");
        List<Integer> order = new ArrayList<Integer>();
        for (int i = 0; i < l.length(); i++) order.add(i);
        Collections.sort(order, new Comparator<Integer>() { public int compare(Integer x, Integer y) { return key(x).compareTo(key(y)); }
            String key(int i) { String d = l.optJSONObject(i).optString("d"); return d.length() == 0 ? "~" : d; } });
        String today = android.text.format.DateFormat.format("yyyy-MM", System.currentTimeMillis()).toString();
        for (final int i : order) {
            JSONObject o = l.optJSONObject(i);
            String d = o.optString("d"), q = o.optString("q");
            String past = d.length() > 0 && d.compareTo(today) < 0 ? "Past its date, " + d : d.length() > 0 ? "Use by " + d : "";
            a.add(ui.rule());
            a.add(ui.row(o.optString("n"), q + (q.length() > 0 && past.length() > 0 ? ". " : "") + past, new Go() { void go() { a.open("t:supply:" + i); } }));
        }
        if (l.length() == 0) a.add(ui.para("List water, food, medicines, batteries and fuel. The soonest use-by date comes first."));
        else a.add(ui.rule());
        a.add(ui.gap(12));
        a.add(ui.button("Add an item", new Go() { void go() { a.open("t:supply:-1"); } }));
    }

    private void supply(final int i) {
        final JSONArray l = a.list("supplies");
        final JSONObject o = i < 0 ? new JSONObject() : l.optJSONObject(i);
        if (o == null) { a.add(ui.para("This item was deleted.")); return; }
        a.add(ui.title(i < 0 ? "Add an item" : "Change item"));
        final EditText n = labelled("Item", "Rice", o.optString("n")), q = labelled("How much", "2 kg", o.optString("q")), d = labelled("Use by (year-month)", "2027-06", o.optString("d"));
        a.add(ui.gap(12));
        a.add(ui.button("Save item", new Go() { void go() {
            String name = n.getText().toString().trim(), by = d.getText().toString().trim();
            if (name.length() == 0) { a.say("Give the item a name."); return; }
            if (by.length() > 0 && !by.matches("20\\d\\d-(0[1-9]|1[0-2])")) { a.say("Write the date like 2027-06, or leave it empty."); return; }
            try {
                o.put("n", name).put("q", q.getText().toString().trim()).put("d", by);
                if (i < 0) l.put(o);
            } catch (JSONException e) { throw new IllegalStateException(e); }
            a.put("supplies", l.toString());
            a.back();
        } }));
        if (i >= 0) { a.add(ui.gap(12)); a.add(a.confirm("Delete this item", new Go() { void go() { l.remove(i); a.put("supplies", l.toString()); a.back(); } })); }
    }

    // ---- Phone and weather ----

    /** Notes the level each time the app is opened. Nothing runs in between. */
    void batterySample() {
        int level = a.battery(BatteryManager.EXTRA_LEVEL);
        String[] p = a.get("bat").split(",");
        long now = System.currentTimeMillis();
        boolean fresh = p.length < 3 || a.battery(BatteryManager.EXTRA_PLUGGED) > 0 || level > Calc.parse(p[2]) || now < Calc.parse(p[0]) || now - Calc.parse(p[0]) > 3 * Calc.DAY;
        a.put("bat", fresh ? now + "," + level + "," + level : p[0] + "," + p[1] + "," + level);
    }

    long batterySince() { return (long) Calc.parse(a.get("bat").split(",")[0]); }

    /** Milliseconds until empty at the average rate since the last charge, or 0 if it is too soon to say. */
    long batteryLeft() {
        String[] p = a.get("bat").split(",");
        if (p.length < 3) return 0;
        long t = System.currentTimeMillis() - batterySince();
        double used = Calc.parse(p[1]) - Calc.parse(p[2]);
        return t < 1800000 || used < 2 ? 0 : (long) (t / used * Calc.parse(p[2]));
    }

    private int planDays = 1;

    private void battery() {
        final int level = a.battery(BatteryManager.EXTRA_LEVEL);
        long left = batteryLeft();
        a.add(ui.big(level + "%"));
        a.add(new Ui.Left(ui, level / 100f, level <= 15 ? ui.danger : ui.strong));
        a.add(ui.para(left > 0 ? "About " + Calc.span(left) + " left at the rate since " + MainActivity.dateTime(batterySince()) + "." : "Unplug, use the phone as normal, and open this again in an hour to see how long it will last."));
        int temp = a.battery(BatteryManager.EXTRA_TEMPERATURE) / 10;
        if (temp > 0 && temp < 100) a.add(ui.note("Battery temperature " + temp + " °C." + (temp < 10 ? " Warm it inside your clothes." : temp > 42 ? " Too hot. Move it to the shade and stop charging." : "")));
        a.add(ui.head("Make it last"));
        final int[] opts = {1, 2, 3, 5, 7};
        final TextView out = ui.para("");
        Pick pick = new Pick() { void pick(int i) {
            planDays = i;
            // Assumes about 10% a day idle in airplane mode with the screen off, and 12% an hour with a dim screen
            double day = level / (double) opts[i], min = (day - 10) / 12 * 60;
            out.setText("You can use " + Calc.number(Math.floor(day)) + "% a day. " + (min < 10
                    ? "Leave it switched off. Turn it on 2 or 3 times a day for a few minutes, in airplane mode."
                    : "That is roughly " + Calc.span((long) (Math.min(min, 720) / 10) * 600000) + " of dim screen a day, in airplane mode the rest of the time."));
        } };
        choose(new String[]{"1 day", "2", "3", "5", "7 days"}, planDays, pick);
        pick.pick(planDays);
        a.add(out);
        a.add(ui.note("A rough guide for a typical phone. Old batteries do worse."));
        a.add(ui.head("Switches that matter most"));
        setting("Airplane mode", "Stops the phone hunting for signal", Settings.ACTION_AIRPLANE_MODE_SETTINGS);
        setting("Battery saver", "Holds back other apps", "android.settings.BATTERY_SAVER_SETTINGS");
        setting("Screen", "Lowest brightness, short timeout", Settings.ACTION_DISPLAY_SETTINGS);
        a.add(ui.rule());
        a.rows(new String[][]{{"Keep the phone alive", "Charging from a car, laptop or panel", "g:power"}});
    }

    private void setting(String n, String s, final String action) { a.add(ui.rule()); a.add(ui.row(n, s, new Go() { void go() { ToolScreens.this.open(action); } })); }

    private void open(String action) {
        try { a.startActivity(new Intent(action)); }
        catch (RuntimeException e) { try { a.startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (RuntimeException e2) { a.say("Open it from the phone's settings."); } }
    }

    private long flash;

    private void storm() {
        final TextView out = ui.para("Tap when you see the flash.");
        final TextView b = ui.button("I saw lightning", null);
        b.setMinHeight(ui.px(140));
        b.setTextSize(24);
        flash = 0;
        ui.tap(b, new Go() { void go() {
            long now = SystemClock.elapsedRealtime();
            if (flash == 0) { flash = now; b.setText("I hear thunder"); out.setText("Now tap when you hear the thunder."); return; }
            double s = (now - flash) / 1000.0;
            flash = 0;
            b.setText("I saw lightning");
            out.setText("About " + Calc.distance(s * 343) + " away. " + (s < 30 ? "Close enough to strike you. Get into a building or car now, and stay 30 minutes after the last thunder." : "Not yet close, but storms move fast. Know where you will shelter."));
        } });
        a.add(b);
        out.setTextSize(20);
        a.add(out);
        final SensorManager sm = (SensorManager) a.getSystemService(Context.SENSOR_SERVICE);
        Sensor p = sm.getDefaultSensor(Sensor.TYPE_PRESSURE);
        a.add(ui.head("Air pressure"));
        if (p == null) a.add(ui.para("This phone has no pressure sensor. Signs of bad weather: rising wind, tall dark clouds, a halo round the moon, swallows flying low."));
        else {
            final TextView t = ui.para("Reading");
            a.add(t);
            final SensorEventListener l = new SensorEventListener() {
                @Override public void onSensorChanged(SensorEvent e) { sm.unregisterListener(this); t.setText(pressure(e.values[0])); }
                @Override public void onAccuracyChanged(Sensor s, int i) { }
            };
            sm.registerListener(l, p, SensorManager.SENSOR_DELAY_NORMAL);
            a.onLeave = new Runnable() { public void run() { sm.unregisterListener(l); } };
        }
        a.rows(new String[][]{{"Flood and storm", "", "g:flood"}});
    }

    private String pressure(float hpa) {
        JSONArray l = a.list("air"), keep = new JSONArray();
        long now = System.currentTimeMillis();
        double then = 0;
        long when = 0;
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            long t = o.optLong("t");
            if (now - t > Calc.DAY || t > now) continue;
            if (now - t >= 2 * 3600000L) { then = o.optDouble("p"); when = t; } // ends as the newest reading at least 2 hours old
            keep.put(o);
        }
        if (keep.length() == 0 || now - keep.optJSONObject(keep.length() - 1).optLong("t") > 600000) keep.put(object("t", now, "p", Math.round(hpa * 10) / 10.0));
        a.put("air", keep.toString());
        String s = String.format(Locale.US, "%.1f hPa. ", hpa);
        if (when == 0) return s + "Open this again in 3 hours, at the same height, to see if it is falling.";
        double per3 = (hpa - then) / ((now - when) / 10800000.0);
        return s + String.format(Locale.US, "%+.1f in %s. ", hpa - then, Calc.span(now - when))
                + (per3 <= -3 ? "Falling fast: expect wind and rain." : per3 <= -1 ? "Falling: weather may get worse." : per3 >= 1 ? "Rising: weather should improve." : "Steady.") + " Only true if you have not gone up or down.";
    }

    private void share() {
        a.add(ui.para("Send the app itself to a phone nearby by Quick Share, Bluetooth or a cable. It needs no internet and no app store."));
        a.add(ui.gap(8));
        a.add(ui.button("Send the app", new Go() { void go() {
            Intent i = new Intent(Intent.ACTION_SEND).setType("application/vnd.android.package-archive");
            i.putExtra(Intent.EXTRA_STREAM, ApkProvider.FILE);
            i.setClipData(ClipData.newRawUri("World End", ApkProvider.FILE));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            launch(i);
        } }));
        a.add(ui.head("On the other phone"));
        a.add(ui.para("1. Turn on Bluetooth or Quick Share and accept the file.\n2. Open the file and allow installing from this source.\n3. It works on Android 6 and newer."));
        a.add(ui.note("Your plan, notes and places are not included."));
    }

    private void launch(Intent i) { try { a.startActivity(Intent.createChooser(i, null)); } catch (RuntimeException e) { a.say("This phone has no app that can send it."); } }

    // ---- My plan ----

    boolean filled(String prefix) { for (Map.Entry<String, ?> e : a.store.getAll().entrySet()) if (e.getKey().startsWith(prefix)) return true; return false; }

    private void medical() {
        a.add(ui.para("Show this to anyone who treats you. It saves as you type."));
        String[][] f = {{"Name", "name"}, {"Date of birth", "born"}, {"Blood group", "blood"}, {"Allergies", "allergy"}, {"Conditions", "cond"}, {"Medicines and doses", "meds"}, {"Emergency contact", "contact"}, {"Languages", "lang"}};
        for (String[] x : f) text(x[0], "m." + x[1], x[1].equals("meds") || x[1].equals("cond") || x[1].equals("allergy"));
    }

    private void people() {
        a.add(ui.para("Agree these with your household now, face to face. It saves as you type."));
        text("Code word, to prove a call or message is real", "p.code", false);
        text("Meeting place near home", "p.meet1", false);
        text("Meeting place if home is unsafe", "p.meet2", false);
        text("Contact far away, who everyone reports to", "p.far", false);
        text("Phone numbers", "p.numbers", true);
        text("Neighbours: who has skills, who needs help", "p.neigh", true);
        text("Radio channel and listening times", "p.radio", false);
        a.rows(new String[][]{{"Is this message real?", "", "g:verify"}, {"Radio: where to listen and call", "", "g:radio"}});
    }

    private void notes() {
        final EditText e = ui.field("Diary, plans, anything", a.get("n.all"), true, false);
        e.setMinLines(14);
        e.addTextChangedListener(new MainActivity.Watch() { void changed(String s) { a.putSoon("n.all", s); } });
        a.add(ui.button("Add today's date", new Go() { void go() {
            String s = e.getText().toString();
            e.setText(s + (s.length() == 0 || s.endsWith("\n") ? "" : "\n") + MainActivity.dateTime(System.currentTimeMillis()) + "\n");
            e.setSelection(e.getText().length());
            e.requestFocus();
        } }));
        a.add(ui.gap(10));
        a.add((View) e);
    }

    private static final String[][] KIT = {
        // key, what to do. Keys are saved, so never reuse one.
        {"map", "Going beyond the built-in map? Download that region in an offline map app, such as Organic Maps"},
        {"pos", "Save home and your meeting place in Position and places"},
        {"code", "Agree a family code word, face to face"},
        {"meet", "Agree two meeting places"},
        {"paper", "Write key phone numbers and doses on paper"},
        {"card", "Fill in the medical card"},
        {"water", "Store 12 litres of water per person (3 days)"},
        {"food", "Store 3 days of food that needs no cooking, then build up to 2 weeks"},
        {"opener", "Pack a tin opener that works by hand"},
        {"bleach", "Keep plain bleach and a dropper"},
        {"radio", "Get a battery or wind-up FM radio"},
        {"light", "Get a head torch and spare batteries"},
        {"bank", "Charge a power bank, and get a car charger"},
        {"cash", "Keep cash in small notes"},
        {"meds", "Keep 2 weeks of any medicine you rely on"},
        {"aid", "Get a first aid kit with a tourniquet and practise with it"},
        {"cpr", "Do a first aid course"},
        {"co", "Fit a battery carbon monoxide alarm"},
        {"mains", "Find the gas, water and power shut-offs"},
        {"warm", "Set aside blankets and a foil blanket each"},
        {"toilet", "Keep strong bags, a bucket, soap and toilet paper"},
        {"docs", "Copy ID and insurance onto paper"},
        {"walkie", "Get two PMR446 walkie-talkies"},
        {"share", "Put this app on your family's phones"},
    };

    int[] kitCount() { int n = 0; for (String[] k : KIT) if (a.get("k." + k[0]).length() > 0) n++; return new int[]{n, KIT.length}; }

    private void kit() {
        final TextView count = ui.para("");
        final Runnable work = new Runnable() { public void run() { int[] k = kitCount(); count.setText(k[0] + " of " + k[1] + " done"); } };
        work.run();
        a.add(count);
        for (final String[] k : KIT) {
            a.add(ui.rule());
            a.add(tick(k[1], a.get("k." + k[0]).length() > 0, new Tick() { void set(boolean on) { a.put("k." + k[0], on ? "1" : null); work.run(); } }));
        }
        a.rows(new String[][]{{"The bag to have ready", "", "g:gobag"}, {"Turn off gas, water and power", "", "g:homemains"}});
    }

    private void backup() {
        a.add(ui.para("The backup is plain text and holds everything you typed, including your medical card, places and code word. Send it only to someone you trust."));
        a.add(ui.gap(8));
        a.add(ui.across(
            ui.button("Send backup", new Go() { void go() { launch(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, dump())); } }),
            ui.button("Copy backup", new Go() { void go() { ((ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("World End", dump())); a.say("Copied."); } })));
        a.add(ui.head("Restore"));
        final EditText e = ui.field("Paste a backup here", "", true, false);
        a.add((View) e);
        a.add(ui.gap(8));
        a.add(a.confirm("Replace everything with this backup", new Go() { void go() { a.say(restore(e.getText().toString()) ? "Restored." : "That is not a complete World End backup. Nothing was changed."); a.refresh(); } }));
    }

    private String dump() {
        JSONObject o = new JSONObject();
        try {
            o.put("app", "worldend");
            for (Map.Entry<String, ?> e : a.store.getAll().entrySet()) if (!e.getKey().equals("bat") && !e.getKey().equals("map")) o.put(e.getKey(), String.valueOf(e.getValue()));
        } catch (JSONException e) { throw new IllegalStateException(e); }
        return o.toString();
    }

    private boolean restore(String s) {
        try {
            JSONObject o = new JSONObject(s.trim());
            if (!o.optString("app").equals("worldend")) return false;
            // Check the parts that are read as numbers or lists before anything is replaced
            for (String k : new String[]{"places", "supplies", "log", "air"}) {
                if (!o.has(k)) continue;
                JSONArray l = new JSONArray(o.getString(k));
                for (int i = 0; i < l.length(); i++) l.getJSONObject(i);
            }
            if (o.has("here") && !o.getString("here").matches("-?[\\d.]+,-?[\\d.]+,\\d+,\\d+,(x|-?\\d+)")) return false;
            android.content.SharedPreferences.Editor e = a.store.edit().clear();
            for (Iterator<String> i = o.keys(); i.hasNext(); ) { String k = i.next(); if (!k.equals("app")) e.putString(k, o.getString(k)); }
            e.apply();
            return true;
        } catch (JSONException e) { return false; }
    }

    // ---- Small shared controls ----

    static abstract class Pick { abstract void pick(int i); }
    static abstract class Tick { abstract void set(boolean on); }

    /** One of a few. */
    private void choose(final String[] names, int now, final Pick p) {
        final TextView[] v = new TextView[names.length];
        for (int i = 0; i < names.length; i++) {
            final int n = i;
            v[i] = ui.button(names[i], new Go() { void go() { for (int j = 0; j < v.length; j++) { ui.lit(v[j], j == n); v[j].setSelected(j == n); } p.pick(n); } });
            v[i].setTextSize(16);
            ui.pad(v[i], 4, 8, 4, 8);
            ui.lit(v[i], i == now);
            v[i].setSelected(i == now);
        }
        a.add(ui.across(v));
    }

    private View tick(String name, boolean on, final Tick t) {
        final android.widget.CheckBox c = new android.widget.CheckBox(a);
        c.setText(name);
        c.setTypeface(ui.regular);
        c.setTextSize(18);
        c.setTextColor(ui.text);
        c.setButtonTintList(android.content.res.ColorStateList.valueOf(ui.strong));
        c.setMinHeight(ui.px(56));
        ui.pad(c, 10, 8, 0, 8);
        c.setBackground(null);
        c.setSoundEffectsEnabled(false);
        c.setChecked(on);
        c.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean v) { t.set(v); }
        });
        c.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return c;
    }

    private EditText labelled(String label, String hint, String value) {
        a.add(ui.pad(ui.label(label, 16, ui.text, true), 0, 12, 0, 4));
        EditText e = ui.field(hint, value, false, false);
        a.add((View) e);
        return e;
    }

    private void saved(String label, final String key, final Runnable then) {
        a.add(ui.pad(ui.label(label, 16, ui.text, true), 0, 12, 0, 4));
        EditText e = ui.field("0", a.get(key), false, true);
        e.addTextChangedListener(new MainActivity.Watch() { void changed(String s) { a.put(key, s.trim()); then.run(); } });
        a.add((View) e);
    }

    private void text(String label, final String key, boolean multi) {
        a.add(ui.pad(ui.label(label, 16, ui.text, true), 0, 14, 0, 4));
        EditText e = ui.field("", a.get(key), multi, false);
        e.setContentDescription(label);
        e.addTextChangedListener(new MainActivity.Watch() { void changed(String s) { a.putSoon(key, s); } });
        a.add((View) e);
    }

    private static JSONObject object(Object... kv) {
        JSONObject o = new JSONObject();
        try { for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]); }
        catch (JSONException e) { throw new IllegalStateException(e); }
        return o;
    }
}
