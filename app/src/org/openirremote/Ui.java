package org.openirremote;

import android.app.Activity;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Small helpers for building the plain screens in code. */
final class Ui {
    private Ui() {}

    static int dp(Activity a, int v) {
        return (int) (v * a.getResources().getDisplayMetrics().density);
    }

    /** A padded vertical column inside a scroll view, set as the activity's content. */
    static LinearLayout page(Activity a) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(a, 16);
        l.setPadding(pad, pad, pad, pad * 2);
        ScrollView sv = new ScrollView(a);
        sv.addView(l);
        a.setContentView(sv);
        return l;
    }

    static TextView heading(Activity a, LinearLayout l, String text) {
        TextView t = text(a, l, text);
        t.setTextSize(20);
        t.setPadding(0, dp(a, 16), 0, dp(a, 4));
        return t;
    }

    static TextView text(Activity a, LinearLayout l, String text) {
        TextView t = new TextView(a);
        t.setText(text);
        t.setTextSize(15);
        t.setPadding(0, dp(a, 4), 0, dp(a, 4));
        l.addView(t);
        return t;
    }

    static EditText field(Activity a, LinearLayout l, String label, String value, boolean secret) {
        text(a, l, label);
        EditText e = new EditText(a);
        e.setSingleLine(true);
        e.setText(value);
        if (secret) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        l.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }

    static EditText numberField(Activity a, LinearLayout l, String label, int value) {
        EditText e = field(a, l, label, String.valueOf(value), false);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        return e;
    }

    static int number(EditText e, int min, int max, int fallback) {
        try { return Math.max(min, Math.min(max, Integer.parseInt(e.getText().toString().trim()))); }
        catch (Exception ex) { return fallback; }
    }

    static Button button(Activity a, LinearLayout l, String text, View.OnClickListener click) {
        Button b = new Button(a);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(click);
        l.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }

    /** A horizontal row whose children share the width equally. */
    static LinearLayout row(Activity a, LinearLayout l) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        l.addView(r);
        return r;
    }

    static Button rowButton(Activity a, LinearLayout row, String text, View.OnClickListener click) {
        Button b = new Button(a);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(click);
        row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return b;
    }
}
