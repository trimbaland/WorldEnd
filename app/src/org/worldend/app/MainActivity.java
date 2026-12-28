package org.worldend.app;

import android.app.Activity;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.IOException;
import java.io.InputStreamReader;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * The whole app is one screen that is rebuilt when you move. There are no services, no timers in the
 * background and no network permission. When the app is not in front, it does nothing.
 */
public final class MainActivity extends Activity {
    static abstract class Go implements View.OnClickListener {
        abstract void go();
        @Override public void onClick(View v) { go(); }
    }

    Ui ui;
    private Guides guides;
    Signal signal;
    SharedPreferences store;
    final Handler main = new Handler(Looper.getMainLooper());

    private LinearLayout root, bar;
    private ScrollView scroll;
    LinearLayout page;
    private final ArrayList<String> trail = new ArrayList<String>();
    private final Map<String, Integer> scrolls = new HashMap<String, Integer>();
    private ToolScreens tools;
    /** Set by a screen that uses a sensor, light, sound or timer. Always run when leaving it. */
    Runnable onLeave;
    boolean torchOn, torchLow = true;
    /** True while something is running that turning the phone sideways must not stop. */
    boolean busy;
    /** True while a tool has covered its own page, such as a running signal. Back returns to the page first. */
    boolean covered;
    private TextView torchButton;
    private String query = "";
    private boolean visible;

    private final CameraManager.TorchCallback torchWatch = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean on) {
            if (!id.equals(signal.camera())) return;
            torchOn = on;
            if (torchButton != null) paintTorch(torchButton);
        }
    };

    private final Runnable minute = new Runnable() {
        @Override public void run() {
            if (!visible || !"home".equals(at())) return;
            // Redrawing under a finger, or just after it, would lose the tap
            if (touching || android.os.SystemClock.uptimeMillis() - touched < 700) main.postDelayed(this, 800);
            else if (!fillMeters()) show(true);
            else nextMinute();
        }
    };
    private void nextMinute() { main.postDelayed(minute, 60000 - System.currentTimeMillis() % 60000 + 50); }
    private boolean touching;
    private long touched;

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        int a = e.getActionMasked();
        touching = a != android.view.MotionEvent.ACTION_UP && a != android.view.MotionEvent.ACTION_CANCEL;
        touched = android.os.SystemClock.uptimeMillis();
        if (dimmed) { dimmed = false; brightness(-1); }
        return super.dispatchTouchEvent(e);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = getSharedPreferences("worldend", MODE_PRIVATE);
        ui = new Ui(this);
        signal = new Signal(this);
        tools = new ToolScreens(this);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        ui.setMode((int) Calc.parse(get("mode")));
        if (b != null && b.getStringArrayList("trail") != null) trail.addAll(b.getStringArrayList("trail"));
        String open = getIntent().getStringExtra("open");
        if (trail.isEmpty()) { trail.add("home"); if (open != null && known(open) && !open.equals("home")) trail.add(open); }
        slowScreen();
        build();
    }

    /** Read when first needed, which is often never. */
    Guides guides() {
        if (guides == null) try { guides = Guides.read(new InputStreamReader(getAssets().open("guides.txt"), "UTF-8")); }
        catch (IOException e) { throw new IllegalStateException(e); }
        return guides;
    }

    /** Asks for the lowest refresh rate the screen offers. Nothing here moves fast enough to need more. */
    private void slowScreen() {
        Display d = getWindowManager().getDefaultDisplay();
        Display.Mode now = d.getMode(), best = now;
        for (Display.Mode m : d.getSupportedModes())
            if (m.getPhysicalWidth() == now.getPhysicalWidth() && m.getPhysicalHeight() == now.getPhysicalHeight()
                    && m.getRefreshRate() >= 47 && m.getRefreshRate() < best.getRefreshRate()) best = m;
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.preferredDisplayModeId = best.getModeId();
        getWindow().setAttributes(p);
    }

    @SuppressWarnings("deprecation")
    private void build() {
        Window w = getWindow();
        w.getDecorView().setBackgroundColor(ui.bg);
        w.setStatusBarColor(ui.bg);
        w.setNavigationBarColor(Build.VERSION.SDK_INT < 26 ? Color.BLACK : ui.bg); // older phones cannot draw dark buttons
        w.getDecorView().setSystemUiVisibility(ui.mode == Ui.DAY ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | 0x10 : 0);
        root = ui.column();
        root.setBackgroundColor(ui.bg);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets i) {
                v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
                return i.consumeSystemWindowInsets();
            }
        });
        scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setFillViewport(true);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(ui.rule());
        bar = new LinearLayout(this);
        root.addView(bar);
        setContentView(root);
        show(false);
    }

    String at() { return trail.get(trail.size() - 1); }

    private boolean known(String r) {
        if (r.startsWith("g:")) return guides().get(r.substring(2)) != null;
        if (r.startsWith("t:")) for (String id : Tools.IDS) if (id.equals(r.substring(2))) return true;
        return r.equals("home") || r.equals("guides") || r.equals("tools") || r.equals("plan");
    }

    void open(String route) {
        remember();
        trail.add(route);
        scrolls.remove(route);
        show(false);
    }

    private void tab(String route) {
        remember();
        trail.clear();
        trail.add("home");
        if (!route.equals("home")) trail.add(route);
        show(false);
    }

    void back() {
        if (covered) { refresh(); return; }
        if (trail.size() <= 1) { finish(); return; }
        scrolls.remove(at());
        trail.remove(trail.size() - 1);
        show(false);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { back(); }

    private void remember() { scrolls.put(at(), scroll.getScrollY()); }
    /** Clears the page for something large and running. */
    void cover(boolean whole) {
        leave();
        page.removeAllViews();
        scroll.scrollTo(0, 0);
        busy = covered = true;
        stayAwake();
        if (whole) { brightness(-2); bar.setVisibility(View.GONE); page.getLayoutParams().width = -1; }
    }

    void refresh() { remember(); show(true); }

    void leave() {
        main.removeCallbacks(minute);
        Runnable r = onLeave;
        onLeave = null;
        busy = covered = dimmed = false;
        flush();
        if (r != null) r.run();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        brightness(-1);
    }

    void stayAwake() { getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }

    /** Brightness for Saver colours, or -1 to leave it to the phone. */
    private float saver = -1;
    private boolean dimmed;

    /**
     * The screen uses more than everything else put together. Indoors or at night, Saver runs it at 60% of the phone's own setting.
     * Out of doors it leaves it alone, so it can always be read. It takes one reading of the light sensor to tell.
     */
    private void readLight() {
        final SensorManager sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        Sensor s = sm.getDefaultSensor(Sensor.TYPE_LIGHT);
        if (s == null || ui.mode != Ui.SAVER) return;
        SensorEventListener once = new SensorEventListener() {
            @Override public void onSensorChanged(SensorEvent e) {
                sm.unregisterListener(this);
                float set = android.provider.Settings.System.getInt(getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS, 255) / 255f;
                float v = e.values[0] < 300 && set < 0.7f ? Math.max(0.05f, set * 0.6f) : -1;
                if (v == saver) return;
                saver = v;
                if (visible && !covered && !dimmed) brightness(-1);
            }
            @Override public void onAccuracyChanged(Sensor x, int i) { }
        };
        if (light != null) sm.unregisterListener(light);
        light = once;
        sm.registerListener(once, s, SensorManager.SENSOR_DELAY_NORMAL);
    }
    private SensorEventListener light;

    /** For long waits that must keep the screen on. A touch brings it back. */
    void undim() { if (dimmed) { dimmed = false; brightness(-1); } }
    void dimIfIdle(long ms) { if (!dimmed && android.os.SystemClock.uptimeMillis() - touched > ms) { brightness(0.03f); dimmed = true; } }

    /** 0 to 1, or -1 for what the colours call for, or -2 for the phone's own setting. */
    void brightness(float v) {
        WindowManager.LayoutParams p = getWindow().getAttributes();
        if (v == -1 && ui.mode == Ui.NIGHT) v = 0.02f;
        if (v == -1 && ui.mode == Ui.SAVER) v = saver;
        if (v < 0) v = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        if (p.screenBrightness == v) return; // setting it again would lay the window out again
        p.screenBrightness = v;
        getWindow().setAttributes(p);
    }

    private void show(boolean keepScroll) {
        final int y = keepScroll ? scroll.getScrollY() : scrolls.containsKey(at()) ? scrolls.get(at()) : 0;
        leave();
        torchButton = null;
        View f = getCurrentFocus();
        if (f != null) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(f.getWindowToken(), 0);
        String r = at();
        if (r.equals("t:map") || r.startsWith("t:map:")) {
            scroll.removeAllViews();
            page = ui.column();
            scroll.addView(tools.mapPage(r.length() > 6 ? r.substring(6) : ""), new ViewGroup.LayoutParams(-1, -1));
            nav();
            scroll.scrollTo(0, 0);
            return;
        }
        page = ui.column();
        ui.pad(page, 20, 12, 20, 32);
        // Sideways or on a tablet, keep lines a readable length
        LinearLayout holder = new LinearLayout(this);
        holder.setGravity(Gravity.CENTER_HORIZONTAL);
        int wide = getResources().getDisplayMetrics().widthPixels;
        holder.addView(page, new LinearLayout.LayoutParams(Math.min(wide, ui.px(640)), -2));
        scroll.removeAllViews();
        scroll.addView(holder);
        if (r.equals("home")) home();
        else if (r.equals("guides")) guideList();
        else if (r.equals("tools")) toolList();
        else if (r.equals("plan")) plan();
        else if (r.startsWith("g:")) guide(guides().get(r.substring(2)));
        else tools.show(r.substring(r.indexOf(':') + 1));
        nav();
        scroll.post(new Runnable() { @Override public void run() { scroll.scrollTo(0, y); } });
    }

    private void nav() {
        bar.removeAllViews();
        bar.setVisibility(View.VISIBLE);
        String here = trail.size() > 1 ? trail.get(1) : "home";
        if (here.startsWith("g:")) here = "guides"; else if (here.contains(":")) here = "tools";
        String[][] tabs = {{"home", "Now"}, {"guides", "Guides"}, {"tools", "Tools"}, {"plan", "My plan"}};
        for (final String[] t : tabs) {
            boolean on = t[0].equals(here);
            LinearLayout cell = ui.column();
            View mark = new View(this);
            mark.setBackgroundColor(on ? ui.strong : ui.bg);
            cell.addView(mark, new LinearLayout.LayoutParams(-1, ui.px(3)));
            TextView v = ui.label(t[1], 16, on ? ui.strong : ui.dim, true);
            v.setGravity(Gravity.CENTER);
            v.setSingleLine();
            v.setMinHeight(ui.px(52));
            cell.addView(v, new LinearLayout.LayoutParams(-1, -2));
            cell.setSelected(on);
            ui.tap(cell, new Go() { void go() { tab(t[0]); } });
            bar.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
        }
    }

    TextView add(TextView v) { page.addView(v); return v; }
    void add(View v) { page.addView(v); }

    void rows(String[][] items) {
        for (final String[] i : items) {
            page.addView(ui.rule());
            page.addView(ui.row(i[0], i[1], new Go() { void go() { open(i[2]); } }));
        }
        page.addView(ui.rule());
    }

    // ---- Now ----

    private void home() {
        long now = System.currentTimeMillis();
        long began = (long) Calc.parse(get("start"));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = ui.title(began > 0 ? "Day " + dayNumber(began, now) : "World End");
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        TextView mode = ui.label(Ui.MODES[ui.mode], 16, ui.strong, true);
        mode.setContentDescription("Screen colours: " + Ui.MODES[ui.mode] + ". Tap to change.");
        mode.setGravity(Gravity.CENTER);
        mode.setMinHeight(ui.px(48));
        ui.pad(mode, 14, 0, 14, 0);
        mode.setBackground(ui.box(ui.line, 1));
        ui.tap(mode, new Go() { void go() {
            remember();
            ui.setMode((ui.mode + 1) % 3);
            put("mode", String.valueOf(ui.mode));
            build();
            readLight();
        } });
        top.addView(mode);
        add(top);

        // The two things that run out: light and charge
        daylight = new Meter();
        charge = new Meter();
        shape = shape(now);
        if (here() == null) page.addView(ui.row("Set your position", "Then this shows how much daylight is left", new Go() { void go() { open("t:position"); } }));
        else add(daylight.box);
        add(charge.box);
        fillMeters();
        add(ui.gap(14));

        torchButton = ui.button("", new Go() { void go() { torch(!torchOn); } });
        paintTorch(torchButton);
        TextView sos = ui.button("SOS", new Go() { void go() { open("t:sos"); } });
        sos.setTextColor(ui.danger);
        sos.setBackground(ui.box(ui.danger, 1.5f));
        page.addView(signal.hasLight() ? ui.across(torchButton, sos) : ui.across(sos));
        page.addView(ui.across(
            ui.button("Map", new Go() { void go() { open("t:map"); } }),
            ui.button("Nearest help", new Go() { void go() { open("t:find"); } })));

        add(ui.head("What is wrong?"));
        rows(new String[][]{
            {"Someone is hurt", "Check in this order", "g:hurt"},
            {"I don't know what is happening", "The first ten minutes", "g:start"},
            {"Internet, phones or AI are down", "Money, messages, cars and doors", "g:outage"},
            {"The power is out", "Food, water, light and fumes", "g:outagepower"},
            {"No safe water", "Find it, then treat it", "g:water-find"},
            {"Too cold", "", "g:warm"},
            {"Too hot", "", "g:heat"},
            {"I'm lost", "", "g:lost"},
            {"Is this message real?", "Faked voices, videos and news", "g:verify"},
        });

        if (began > 0) {
            int d = dayNumber(began, now);
            String id = d <= 1 ? "firstday" : d <= 3 ? "threedays" : d <= 14 ? "twoweeks" : "longterm";
            add(ui.head("For day " + d));
            rows(new String[][]{{guides().get(id).title, guides().get(id).summary, "g:" + id}, {"Days left", tools.rationLine(), "t:rations"}, {"Battery plan", "", "t:battery"}});
            add(ui.gap(12));
            add(confirm("Stop counting days", new Go() { void go() { put("start", null); refresh(); } }));
        } else {
            int[] k = tools.kitCount();
            add(ui.head("Before anything happens"));
            rows(new String[][]{{"Get ready", k[0] + " of " + k[1] + " done", "t:check-kit"}, {"Fill in my plan", "People, places, medicines", "plan"}});
            add(ui.head("If it has started"));
            add(ui.para("Count the days, and see the right advice for each stage."));
            add(ui.button("Start counting from today", new Go() { void go() { put("start", String.valueOf(System.currentTimeMillis())); scrolls.remove("home"); scroll.scrollTo(0, 0); show(true); } }));
        }
        if (visible) nextMinute();
    }

    private String guessNote() { return get("here").length() == 0 ? " (" + guess() + ")" : ""; }

    /** A big figure, a bar, and what it means. */
    private final class Meter {
        final LinearLayout box = ui.column();
        final TextView big = ui.big(""), small = ui.pad(ui.label("", 16, ui.text, false), 0, 6, 0, 8);
        final Ui.Left bar = new Ui.Left(ui);
        Meter() { box.addView(big); box.addView(bar); box.addView(small); }
        /** Touches only what has changed, so most minutes redraw one line. */
        void set(String b, String s, float share, int color) {
            if (!b.contentEquals(big.getText())) big.setText(b);
            if (big.getCurrentTextColor() != color) big.setTextColor(color);
            if (!s.contentEquals(small.getText())) small.setText(s);
            bar.set(share, color);
        }
    }
    private Meter daylight, charge;
    private String shape;
    /** Changes when the page needs more than new figures. */
    private String shape(long now) { long b = (long) Calc.parse(get("start")); return (here() == null) + "," + (b > 0 ? dayNumber(b, now) : 0); }

    /** Brings the figures up to date. False if the whole page has to be drawn again. */
    private boolean fillMeters() {
        long now = System.currentTimeMillis();
        if (!shape(now).equals(shape)) return false;
        double[] here = here();
        if (here != null) {
            Calc.SunDay s = Calc.sunDay(now, here[0], here[1]);
            if (s.state != 0) daylight.set(s.state > 0 ? "24 h" : "0 h", s.state > 0 ? "of daylight. The sun does not set today." : "of daylight. The sun does not rise today.", s.state > 0 ? 1 : 0, ui.strong);
            else if (now >= s.rise && now < s.set)
                daylight.set(Calc.span(s.set - now), "of daylight left. Sunset " + time(s.set) + guessNote(), (s.set - now) / (float) (s.set - s.rise), ui.strong);
            else {
                long rise = now < s.rise ? s.rise : Calc.sunDay(now + Calc.DAY, here[0], here[1]).rise;
                long set = now < s.rise ? Calc.sunDay(now - Calc.DAY, here[0], here[1]).set : s.set;
                daylight.set(Calc.span(rise - now), "until sunrise at " + time(rise) + guessNote(), (rise - now) / (float) Math.max(1, rise - set), ui.dim);
            }
        }
        int level = battery(BatteryManager.EXTRA_LEVEL);
        long lasts = tools.batteryLeft();
        boolean charging = battery(BatteryManager.EXTRA_PLUGGED) > 0;
        charge.set(level + "%", charging ? "battery, charging" : lasts > 0 ? "battery. About " + Calc.span(lasts) + " at the rate since " + time(tools.batterySince()) : "battery",
                level / 100f, level <= 15 && !charging ? ui.danger : ui.strong);
        return true;
    }

    static int dayNumber(long from, long now) {
        TimeZone z = TimeZone.getDefault();
        long a = (from + z.getOffset(from)) / Calc.DAY, b = (now + z.getOffset(now)) / Calc.DAY;
        return (int) Math.max(1, b - a + 1);
    }

    void torch(boolean on) {
        if (!signal.light(on, torchLow)) { say("Another app is using the camera. Close it and try again."); return; }
        torchOn = on;
        watchTorch();
        if (torchButton != null) paintTorch(torchButton);
    }

    void paintTorch(TextView t) { torchButton = t; ui.lit(t, torchOn); t.setText(torchOn ? "Torch off" : "Torch"); }

    // ---- Guides ----

    private void guideList() {
        add(ui.title("Guides"));
        final EditText q = ui.field("Search, such as burn or bleach", query, false, false);
        q.setInputType(q.getInputType() & ~android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        q.setSingleLine();
        add((View) q);
        final LinearLayout list = ui.column();
        add(list);
        fillGuides(list);
        q.addTextChangedListener(new Watch() { void changed(String s) { query = s; fillGuides(list); } });
    }

    private void fillGuides(LinearLayout list) {
        list.removeAllViews();
        if (query.trim().length() > 1) {
            List<Guides.Guide> hits = guides().search(query);
            if (hits.isEmpty()) list.addView(ui.para("Nothing matches. Try one short word, or clear the box to see every guide."));
            list.addView(ui.gap(12));
            for (Guides.Guide g : hits.subList(0, Math.min(12, hits.size()))) guideRow(list, g);
            return;
        }
        for (String c : guides().categories()) {
            list.addView(ui.head(c));
            for (Guides.Guide g : guides().all) if (g.category.equals(c)) guideRow(list, g);
        }
    }

    private void guideRow(LinearLayout list, final Guides.Guide g) {
        list.addView(ui.rule());
        list.addView(ui.row(g.title, null, new Go() { void go() { open("g:" + g.id); } }));
    }

    private void guide(Guides.Guide g) {
        backLink(g.category);
        add(ui.title(g.title));
        TextView s = ui.para(g.summary);
        s.setTextSize(20);
        s.setTextColor(ui.strong);
        add(s);
        int n = 0;
        char before = 0;
        for (String l : g.lines) {
            char k = l.charAt(0);
            final String t = l.substring(2);
            if (k == '#') { add(ui.head(t)); n = 0; }
            else if (k == '+') point(++n + ".", t, ui.strong);
            else if (k == '-') point("•", t, ui.dim);
            else if (k == '!') warning(t);
            else if (k == '?') add(ui.note("Checked against: " + t));
            else {
                if (before != '>' && before != '$') add(ui.gap(12));
                final boolean tool = k == '$';
                add(ui.rule());
                add(ui.row(tool ? Tools.name(t) : guides().get(t).title, tool ? "Tool" : null, new Go() { void go() { open((tool ? "t:" : "g:") + t); } }));
            }
            before = k;
        }
    }

    private void point(String mark, String t, int color) {
        LinearLayout r = new LinearLayout(this);
        r.addView(ui.label(mark, 17, color, true), new LinearLayout.LayoutParams(ui.px(mark.length() > 2 ? 34 : 26), -2));
        r.addView(ui.label(t, 17, ui.text, false), new LinearLayout.LayoutParams(0, -2, 1));
        add(ui.pad(r, 0, 6, 0, 6));
    }

    void warning(String t) {
        LinearLayout r = new LinearLayout(this);
        View v = new View(this);
        v.setBackgroundColor(ui.danger);
        r.addView(v, new LinearLayout.LayoutParams(ui.px(4), -1));
        TextView w = ui.label(t, 17, ui.danger, true);
        ui.pad(w, 12, 2, 0, 4);
        r.addView(w, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = p.bottomMargin = ui.px(10);
        page.addView(r, p);
    }

    void backLink(String where) {
        TextView b = ui.label("Back", 16, ui.strong, true);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setMinHeight(ui.px(44));
        b.setMinWidth(ui.px(64));
        ui.tap(b, new Go() { void go() { back(); } });
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(b);
        if (where != null) { TextView w = ui.label(where, 15, ui.dim, false); w.setGravity(Gravity.END); r.addView(w, new LinearLayout.LayoutParams(0, -2, 1)); }
        add(r);
    }

    // ---- Tools and plan ----

    private void toolList() {
        add(ui.title("Tools"));
        String group = "";
        for (final String[] t : Tools.ALL) {
            if (t[2].length() == 0) continue;
            if (!t[2].equals(group)) { group = t[2]; add(ui.head(group)); }
            add(ui.rule());
            add(ui.row(t[1], t[3], new Go() { void go() { open("t:" + t[0]); } }));
        }
    }

    private void plan() {
        int[] k = tools.kitCount();
        add(ui.title("My plan"));
        add(ui.para("Everything here stays on this phone. Copy the important parts onto paper too."));
        add(ui.gap(8));
        rows(new String[][]{
            {"Medical card", tools.filled("m.") ? "Filled in" : "Allergies, medicines, blood group", "t:medical"},
            {"People and code word", tools.filled("p.") ? "Filled in" : "Numbers, meeting places, how to check a caller", "t:people"},
            {"Position and places", "Home, water, meeting point", "t:position"},
            {"Get ready", k[0] + " of " + k[1] + " done", "t:check-kit"},
            {"Supplies", "What you have and use-by dates", "t:supplies"},
            {"Notes", "", "t:notes"},
            {"Back up and restore", "", "t:backup"},
        });
    }

    // ---- Shared bits ----

    static abstract class Watch implements TextWatcher {
        abstract void changed(String s);
        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void afterTextChanged(Editable e) { changed(e.toString()); }
    }

    /** Needs a second tap, so nothing is lost by accident. */
    TextView confirm(final String label, final Go then) {
        final TextView t = ui.button(label, null);
        ui.tap(t, new Go() {
            boolean armed;
            void go() {
                if (armed) { then.go(); return; }
                armed = true;
                t.setText("Tap again: " + label.substring(0, 1).toLowerCase(Locale.ROOT) + label.substring(1));
                t.setTextColor(ui.danger);
            }
        });
        return t;
    }

    void say(String s) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show(); }

    private final Map<String, String> unsaved = new HashMap<String, String>();
    private final Runnable flush = new Runnable() { @Override public void run() { flush(); } };

    /** For typing: saves once the typing pauses, or the moment the page or app is left. */
    void putSoon(String k, String v) { unsaved.put(k, v); main.removeCallbacks(flush); main.postDelayed(flush, 1500); }
    void flush() {
        if (unsaved.isEmpty()) return;
        main.removeCallbacks(flush);
        for (Map.Entry<String, String> e : unsaved.entrySet()) put(e.getKey(), e.getValue());
        unsaved.clear();
    }

    String get(String k) { return store.getString(k, ""); }
    void put(String k, String v) { if (get(k).equals(v == null ? "" : v)) return; if (v == null || v.length() == 0) store.edit().remove(k).apply(); else store.edit().putString(k, v).apply(); }
    JSONArray list(String k) { try { return new JSONArray(get(k)); } catch (JSONException e) { return new JSONArray(); } }

    String time(long t) { return android.text.format.DateFormat.getTimeFormat(this).format(new Date(t)); }
    static String dateTime(long t) { return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(t)); }

    /** Stands in for a position until there is one, going by the phone's time zone. */
    private static final Object[][] GUESS = {{"Europe/London", "Cranleigh", 51.1411, -0.4836}, {"Europe/Madrid", "Madrid", 40.4168, -3.7038}};
    private static Object[] guessed() { for (Object[] g : GUESS) if (g[0].equals(TimeZone.getDefault().getID())) return g; return null; }
    String guess() { Object[] g = guessed(); return g == null ? "nowhere" : (String) g[1]; }

    /** Last known position, or a guess from the time zone, or null. */
    double[] here() {
        String[] p = get("here").split(",");
        if (p.length >= 2) return new double[]{Double.parseDouble(p[0]), Double.parseDouble(p[1])};
        Object[] g = guessed();
        return g == null ? null : new double[]{(Double) g[2], (Double) g[3]};
    }

    int battery(String what) {
        Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i == null) return 0;
        int v = i.getIntExtra(what, 0);
        return BatteryManager.EXTRA_LEVEL.equals(what) ? v * 100 / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)) : v;
    }

    /** True between onCreate and onStart: the page has just been drawn. */
    private boolean fresh = true;
    private boolean watching;

    /** Follows the torch only once this app has used it. Asking the camera service at every start costs time. */
    private void watchTorch() {
        if (watching || !visible || !signal.used()) return;
        watching = true;
        signal.manager().registerTorchCallback(torchWatch, main);
    }

    @Override public void onTrimMemory(int level) { super.onTrimMemory(level); if (level >= TRIM_MEMORY_BACKGROUND && !visible) tools.forgetMap(); }

    @Override protected void onPause() { flush(); super.onPause(); }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
        tools.batterySample();
        watchTorch();
        if ("home".equals(at())) { if (fresh || fillMeters()) nextMinute(); else show(true); }
        fresh = false;
    }

    @Override protected void onStop() {
        visible = false;
        if (watching) { watching = false; signal.manager().unregisterTorchCallback(torchWatch); }
        if (light != null) ((SensorManager) getSystemService(SENSOR_SERVICE)).unregisterListener(light);
        // The torch may stay on with the screen off. Everything else stops.
        remember();
        idle = onLeave != null; // a form must keep what was typed, so only live screens are rebuilt
        leave();
        super.onStop();
    }

    private boolean idle;

    @Override protected void onResume() {
        super.onResume();
        readLight();
        if (idle && at().startsWith("t:")) show(true); else if (onLeave == null) brightness(-1);
        idle = false;
    }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putStringArrayList("trail", trail); }

    @Override public void onConfigurationChanged(android.content.res.Configuration c) { super.onConfigurationChanged(c); if (!busy) refresh(); }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) { tools.permission(r.length > 0 && r[0] == 0); }
}
