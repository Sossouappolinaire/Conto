package com.voicecontrol;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

/** Couleurs et petits éléments d'interface communs à tous les écrans (thème sombre). */
final class Ui {

    private Ui() { }

    static final int BG = 0xFF0E1320;
    static final int CARD = 0xFF182034;
    static final int CARD2 = 0xFF232D45;
    static final int TEXT = 0xFFF2F5FA;
    static final int MUTED = 0xFF9AA6BF;
    static final int BLUE = 0xFF4F8CFF;
    static final int GREEN = 0xFF2ECC8F;
    static final int ORANGE = 0xFFFFA63D;
    static final int RED = 0xFFFF5C6C;
    static final int RED_BTN = 0xFFD64557;
    static final int PURPLE = 0xFF9B7BFF;

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable shape(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static Drawable ripple(Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, null);
    }

    static void window(Activity a) {
        a.getWindow().setStatusBarColor(BG);
        a.getWindow().setNavigationBarColor(BG);
        a.getWindow().getDecorView().setBackgroundColor(BG);
    }

    static LinearLayout.LayoutParams match(Context c, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(c, topDp);
        return p;
    }

    static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** Petit titre de rubrique, en gris, au-dessus d'un champ. */
    static TextView label(Context c, String s) {
        TextView t = text(c, s, 13, MUTED, true);
        t.setPadding(0, dp(c, 14), 0, dp(c, 6));
        return t;
    }

    static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(shape(c, CARD, 20));
        int p = dp(c, 16);
        l.setPadding(p, p, p, p);
        l.setLayoutParams(match(c, 12));
        return l;
    }

    static TextView cardTitle(Context c, String s) {
        return text(c, s, 18, TEXT, true);
    }

    static Button button(Context c, String label, int color, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setStateListAnimator(null);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        int ph = dp(c, 18);
        int pv = dp(c, 14);
        b.setPadding(ph, pv, ph, pv);
        b.setBackground(ripple(shape(c, color, 14)));
        b.setOnClickListener(l);
        return b;
    }

    static Button smallButton(Context c, String label, int color, View.OnClickListener l) {
        Button b = button(c, label, color, l);
        b.setTextSize(14);
        int ph = dp(c, 14);
        int pv = dp(c, 8);
        b.setPadding(ph, pv, ph, pv);
        return b;
    }

    static TextView iconButton(Context c, String symbol, View.OnClickListener l) {
        TextView t = text(c, symbol, 22, TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setBackground(ripple(shape(c, CARD, 23)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(c, 46), dp(c, 46));
        p.leftMargin = dp(c, 8);
        t.setLayoutParams(p);
        t.setOnClickListener(l);
        return t;
    }

    static EditText field(Context c, String hint, String value) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setText(value);
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setTextSize(16);
        e.setBackground(shape(c, CARD2, 12));
        int p = dp(c, 14);
        e.setPadding(p, p, p, p);
        return e;
    }

    /** Boîte arrondie autour d'une liste déroulante. */
    static LinearLayout spinnerBox(Context c, Spinner s) {
        LinearLayout box = new LinearLayout(c);
        box.setBackground(shape(c, CARD2, 12));
        box.setPadding(dp(c, 6), dp(c, 2), dp(c, 6), dp(c, 2));
        box.addView(s, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return box;
    }

    static void tintSeek(SeekBar s) {
        s.setProgressTintList(ColorStateList.valueOf(BLUE));
        s.setThumbTintList(ColorStateList.valueOf(BLUE));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF3A4560));
    }

    static void tintSwitch(Switch s) {
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[]{BLUE, 0xFFB0B8CC}));
        s.setTrackTintList(new ColorStateList(states, new int[]{0x884F8CFF, 0x55FFFFFF}));
    }

    /** En-tête d'un écran secondaire : flèche de retour + titre + sous-titre. */
    static View header(final Activity a, String title, String subtitle) {
        LinearLayout h = new LinearLayout(a);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        int p = dp(a, 12);
        h.setPadding(p, p, dp(a, 16), p);

        TextView back = text(a, "←", 26, TEXT, true);
        back.setGravity(Gravity.CENTER);
        back.setBackground(ripple(shape(a, CARD, 23)));
        back.setOnClickListener(v -> a.finish());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(a, 46), dp(a, 46));
        h.addView(back, bp);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(a, 14), 0, 0, 0);
        col.addView(text(a, title, 24, TEXT, true));
        if (subtitle != null) col.addView(text(a, subtitle, 13, MUTED, false));
        h.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return h;
    }
}
