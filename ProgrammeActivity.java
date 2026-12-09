package com.voicecontrol;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Programme de la journée : chaque élément est lu le matin et rappelé à son heure. */
public class ProgrammeActivity extends Activity {

    private Prefs prefs;
    private LinearLayout list;
    private Button timeBtn;
    private EditText text;
    private Button dateBtn;
    private Switch daily;
    private int hour = 8, minute = 0;
    private int year, month, day;          // date choisie (mois 0..11)

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.window(this);
        prefs = new Prefs(this);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Ui.BG);
        page.addView(Ui.header(this, "Programme", "Rappels à voix haute (heure du Bénin)"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), 0, dp(16), dp(24));

        if (Build.VERSION.SDK_INT >= 31
                && !((AlarmManager) getSystemService(ALARM_SERVICE)).canScheduleExactAlarms()) {
            LinearLayout warn = Ui.card(this);
            warn.addView(Ui.text(this, "⚠  Les rappels ne sonneront pas à l'heure exacte tant que tu n'as pas "
                    + "autorisé cette option.", 14, Ui.ORANGE, true));
            Button alarm = Ui.button(this, "Autoriser les rappels exacts", Ui.ORANGE, v -> startActivity(
                    new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:" + getPackageName()))));
            warn.addView(alarm, Ui.match(this, 10));
            root.addView(warn);
        }

        // --- ajout ---
        LinearLayout add = Ui.card(this);
        add.addView(Ui.cardTitle(this, "＋  Nouvel élément"));
        TextView info = Ui.text(this, "Il est rappelé à voix haute à son heure, et lu le matin entre 6h et 10h "
                + "quand tu demandes l'heure.", 13, Ui.MUTED, false);
        info.setPadding(0, dp(6), 0, dp(10));
        add.addView(info);

        text = Ui.field(this, "Ex. : Réunion avec Paul", "");
        text.setSingleLine(true);
        add.addView(text);

        LinearLayout when = new LinearLayout(this);
        when.setOrientation(LinearLayout.HORIZONTAL);
        timeBtn = Ui.button(this, "", Ui.CARD2, v -> new TimePickerDialog(this, (view, h, m) -> {
            hour = h;
            minute = m;
            showTime();
        }, hour, minute, true).show());
        java.util.Calendar now = TimeGreeter.nowInBenin();
        year = now.get(java.util.Calendar.YEAR);
        month = now.get(java.util.Calendar.MONTH);
        day = now.get(java.util.Calendar.DAY_OF_MONTH);
        dateBtn = Ui.button(this, "", Ui.CARD2, v -> new DatePickerDialog(this, (view, y, mo, d) -> {
            year = y;
            month = mo;
            day = d;
            showDate();
        }, year, month, day).show());
        LinearLayout.LayoutParams lpL = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lpL.rightMargin = dp(6);
        LinearLayout.LayoutParams lpR = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lpR.leftMargin = dp(6);
        when.addView(timeBtn, lpL);
        when.addView(dateBtn, lpR);
        add.addView(when, Ui.match(this, 10));
        showTime();
        showDate();

        daily = new Switch(this);
        daily.setText("Tous les jours (ignore la date)");
        daily.setTextColor(Ui.TEXT);
        daily.setTextSize(15);
        Ui.tintSwitch(daily);
        daily.setOnCheckedChangeListener((cb, on) -> {
            dateBtn.setEnabled(!on);
            dateBtn.setAlpha(on ? 0.4f : 1f);
        });
        add.addView(daily, Ui.match(this, 12));

        Button addBtn = Ui.button(this, "Ajouter au programme", Ui.BLUE, v -> addItem());
        add.addView(addBtn, Ui.match(this, 14));
        root.addView(add);

        // --- liste ---
        root.addView(Ui.label(this, "À VENIR"));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        page.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(page);
        refresh();
    }

    private void showDate() {
        dateBtn.setText(String.format(Locale.FRANCE, "📅  %02d/%02d/%04d", day, month + 1, year));
    }

    private void showTime() {
        timeBtn.setText(String.format(Locale.FRANCE, "🕐  %02d:%02d", hour, minute));
    }

    private void addItem() {
        String t = text.getText().toString().trim();
        if (t.isEmpty()) {
            Toast.makeText(this, "Écris d'abord ce qu'il y a au programme", Toast.LENGTH_SHORT).show();
            return;
        }
        String w = daily.isChecked() ? "daily"
                : String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day);
        prefs.addItem(hour, minute, t, w);
        Reminders.scheduleAll(this);
        text.setText("");
        refresh();
    }

    private void refresh() {
        list.removeAllViews();
        String today = Prefs.dateString(0);
        String tomorrow = Prefs.dateString(1);

        List<Prefs.Item> items = new ArrayList<>();
        for (Prefs.Item it : prefs.items()) {
            if (!"daily".equals(it.when) && it.when.compareTo(today) < 0) continue;   // jours passés
            items.add(it);
        }
        Collections.sort(items, (x, y) -> {
            String kx = "daily".equals(x.when) ? "9999" : x.when;
            String ky = "daily".equals(y.when) ? "9999" : y.when;
            int c = kx.compareTo(ky);
            if (c != 0) return c;
            return (x.hour * 60 + x.minute) - (y.hour * 60 + y.minute);
        });

        if (items.isEmpty()) {
            LinearLayout empty = Ui.card(this);
            TextView t = Ui.text(this, "Rien de prévu pour l'instant.\nTu peux aussi dire : « ajoute au programme à "
                    + "14 heures 30 réunion ».", 14, Ui.MUTED, false);
            empty.addView(t);
            list.addView(empty);
            return;
        }
        for (Prefs.Item it : items) {
            LinearLayout row = Ui.card(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            left.addView(Ui.text(this, String.format(Locale.FRANCE, "%02d:%02d", it.hour, it.minute),
                    22, Ui.BLUE, true));
            String d;
            if ("daily".equals(it.when)) d = "Tous les jours";
            else if (it.when.equals(today)) d = "Aujourd'hui";
            else if (it.when.equals(tomorrow)) d = "Demain";
            else d = it.when.substring(8, 10) + "/" + it.when.substring(5, 7) + "/" + it.when.substring(0, 4);
            left.addView(Ui.text(this, d, 12, Ui.MUTED, false));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(16);
            row.addView(left, lp);

            TextView tv = Ui.text(this, it.text, 17, Ui.TEXT, false);
            row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            Button del = Ui.smallButton(this, "✕", Ui.RED_BTN, v -> {
                Reminders.cancel(this, it);
                prefs.removeItem(it.id);
                refresh();
            });
            row.addView(del);
            list.addView(row);
        }
    }

    private int dp(int v) {
        return Ui.dp(this, v);
    }
}
