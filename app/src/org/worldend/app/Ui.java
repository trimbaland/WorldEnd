package org.worldend.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Colours, type and the few building blocks every screen uses. */
final class Ui {
    static final int SAVER = 0, NIGHT = 1, DAY = 2;
    static final String[] MODES = {"Saver", "Night", "Daylight"};

    final Context c;
    final Typeface regular, bold;
    final float dp;
    int mode, bg, text, strong, dim, line, danger, press;

    Ui(Context c) {
        this.c = c;
        dp = c.getResources().getDisplayMetrics().density;
        regular = Typeface.createFromAsset(c.getAssets(), "regular.ttf");
        bold = Typeface.createFromAsset(c.getAssets(), "bold.ttf");
    }

    /** Saver and Night have a blue channel of zero, so an OLED screen never lights a blue pixel. */
    void setMode(int m) {
        mode = m;
        if (m == DAY) {
            bg = 0xFFFFFFFF; text = 0xFF000000; strong = 0xFF000000; dim = 0xFF4A4A4A; line = 0xFF8A8A8A; danger = 0xFFB00000; press = 0xFFDDDDDD;
        } else if (m == NIGHT) {
            bg = 0xFF000000; text = 0xFFE02000; strong = 0xFFFF3800; dim = 0xFFB01800; line = 0xFF5A0C00; danger = 0xFFFF6A00; press = 0xFF300600;
        } else {
            bg = 0xFF000000; text = 0xFFD2B400; strong = 0xFFFFD800; dim = 0xFF9A8400; line = 0xFF4A4000; danger = 0xFFFF6000; press = 0xFF2C2600;
        }
    }

    int px(float d) { return Math.round(d * dp); }

    TextView label(CharSequence s, float sp, int color, boolean b) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(b ? bold : regular);
        t.setLineSpacing(0, sp > 24 ? 1.02f : 1.18f);
        t.setIncludeFontPadding(sp <= 24);
        return t;
    }

    TextView para(CharSequence s) { return pad(label(s, 17, text, false), 0, 6, 0, 6); }
    TextView note(CharSequence s) { return pad(label(s, 15, dim, false), 0, 4, 0, 6); }
    TextView title(CharSequence s) { TextView t = pad(label(s, 30, strong, true), 0, 4, 0, 8); heading(t); return t; }
    TextView head(CharSequence s) { TextView t = pad(label(s, 20, strong, true), 0, 24, 0, 4); heading(t); return t; }
    TextView big(CharSequence s) { return pad(label(s, 40, strong, true), 0, 8, 0, 2); }

    /** Lets a screen reader jump between headings. Newer than the platform this compiles against, so called by name. */
    private static void heading(TextView t) {
        if (android.os.Build.VERSION.SDK_INT < 28) return;
        try { View.class.getMethod("setAccessibilityHeading", boolean.class).invoke(t, true); } catch (Exception ignored) { }
    }

    <T extends View> T pad(T v, float l, float t, float r, float b) { v.setPadding(px(l), px(t), px(r), px(b)); return v; }

    /** Outlines, not filled blocks: fewer lit pixels. */
    TextView button(CharSequence s, View.OnClickListener on) {
        TextView t = label(s, 18, strong, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(px(56));
        pad(t, 14, 10, 14, 10);
        t.setBackground(box(strong, 1.5f));
        tap(t, on);
        return t;
    }

    /** Shows a button as switched on. */
    void lit(TextView t, boolean on) {
        t.setTextColor(on ? bg : strong);
        if (on) { GradientDrawable g = new GradientDrawable(); g.setColor(strong); g.setCornerRadius(px(4)); t.setBackground(g); }
        else t.setBackground(box(strong, 1.5f));
    }

    StateListDrawable box(int stroke, float width) {
        StateListDrawable s = new StateListDrawable();
        int[][] st = {{android.R.attr.state_pressed}, {android.R.attr.state_focused}, {}};
        for (int i = 0; i < 3; i++) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(i == 2 ? bg : press);
            g.setCornerRadius(px(4));
            g.setStroke(Math.max(1, px(width)), stroke);
            s.addState(st[i], g);
        }
        s.setEnterFadeDuration(0);
        s.setExitFadeDuration(0);
        return s;
    }

    private StateListDrawable flat() {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, new ColorDrawable(press));
        s.addState(new int[]{android.R.attr.state_focused}, new ColorDrawable(press));
        s.addState(new int[]{}, new ColorDrawable(0));
        return s;
    }

    void tap(View v, View.OnClickListener on) {
        v.setClickable(true);
        v.setFocusable(true);
        v.setSoundEffectsEnabled(false);
        v.setOnClickListener(on);
    }

    /** A full-width row: a name, and under it what it is for. */
    LinearLayout row(CharSequence name, CharSequence sub, View.OnClickListener on) {
        LinearLayout r = column();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(px(56));
        pad(r, 0, 10, 0, 10);
        r.setBackground(flat());
        r.addView(label(name, 19, strong, true));
        if (sub != null && sub.length() > 0) r.addView(pad(label(sub, 15, dim, false), 0, 2, 0, 0));
        if (on != null) tap(r, on);
        return r;
    }

    View rule() {
        View v = new View(c);
        v.setBackgroundColor(line);
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, Math.max(1, px(1))));
        return v;
    }

    View gap(float d) { View v = new View(c); v.setLayoutParams(new LinearLayout.LayoutParams(-1, px(d))); return v; }

    LinearLayout column() { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }

    /** Views side by side, equal widths, equal heights. */
    LinearLayout across(View... vs) {
        LinearLayout l = new LinearLayout(c);
        l.setBaselineAligned(false);
        for (int i = 0; i < vs.length; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            if (i > 0) p.leftMargin = px(10);
            l.addView(vs[i], p);
        }
        pad(l, 0, 5, 0, 5);
        return l;
    }

    EditText field(String hint, String value, boolean multi, boolean number) {
        EditText e = new EditText(c);
        e.setTypeface(regular);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        e.setTextColor(strong);
        e.setHint(hint);
        e.setHintTextColor(dim);
        e.setHighlightColor(line);
        e.setBackground(box(line, 1));
        pad(e, 12, 12, 12, 12);
        e.setInputType(number ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | (multi ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        if (multi) { e.setMinLines(2); e.setGravity(Gravity.TOP); }
        e.setText(value);
        e.setSelection(e.getText().length());
        return e;
    }

    /** What is left of something: a solid length on a thin track. */
    static final class Left extends View {
        private final Paint p = new Paint();
        private final int off;
        private int on;
        private float share;
        private final int h;
        Left(Ui u) {
            super(u.c);
            off = u.line; h = u.px(10);
            setLayoutParams(new LinearLayout.LayoutParams(-1, h));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        Left(Ui u, float share, int on) { this(u); set(share, on); }
        void set(float s, int color) {
            s = Math.max(0, Math.min(1, s));
            // Less than half a pixel of change is not worth a frame
            if (color == on && Math.abs(s - share) * Math.max(1, getWidth()) < 0.5f && getWidth() > 0) return;
            share = s; on = color;
            invalidate();
        }
        @Override protected void onDraw(Canvas g) {
            float w = getWidth(), x = w * share;
            p.setColor(off); g.drawRect(x, h * 0.4f, w, h * 0.6f, p);
            p.setColor(on); g.drawRect(0, 0, x, h, p);
        }
    }

    static final class Dial extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Ui u;
        private float heading;
        private float target = Float.NaN;
        Dial(Ui u, float target) { super(u.c); this.u = u; this.target = target; }
        void turn(float deg) { heading = deg; invalidate(); }
        @Override protected void onMeasure(int w, int h) {
            int s = Math.min(MeasureSpec.getSize(w), u.px(320));
            setMeasuredDimension(MeasureSpec.getSize(w), s);
        }
        @Override protected void onDraw(Canvas g) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = cy - u.px(6);
            p.setTypeface(u.bold);
            p.setTextAlign(Paint.Align.CENTER);
            // Fixed mark at the top: the way the phone points
            p.setColor(u.strong);
            p.setStrokeWidth(u.px(4));
            g.drawLine(cx, cy - r, cx, cy - r + u.px(26), p);
            g.save();
            g.rotate(-heading, cx, cy);
            for (int d = 0; d < 360; d += 15) {
                boolean main = d % 90 == 0;
                p.setColor(main ? u.strong : u.dim);
                p.setStrokeWidth(u.px(main ? 3 : 1.5f));
                if (!main) g.drawLine(cx, cy - r + u.px(34), cx, cy - r + u.px(d % 45 == 0 ? 50 : 44), p);
                else {
                    p.setTextSize(u.px(d == 0 ? 40 : 26));
                    if (d == 0) p.setColor(u.danger);
                    g.drawText(d == 0 ? "N" : d == 90 ? "E" : d == 180 ? "S" : "W", cx, cy - r + u.px(d == 0 ? 66 : 58), p);
                }
                g.rotate(15, cx, cy);
            }
            if (!Float.isNaN(target)) {
                g.rotate(target, cx, cy);
                p.setColor(u.strong);
                p.setStrokeWidth(u.px(5));
                g.drawLine(cx, cy + u.px(20), cx, cy - r + u.px(84), p);
                g.drawLine(cx, cy - r + u.px(82), cx - u.px(14), cy - r + u.px(102), p);
                g.drawLine(cx, cy - r + u.px(82), cx + u.px(14), cy - r + u.px(102), p);
            }
            g.restore();
        }
    }
}
