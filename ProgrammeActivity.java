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
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/** Programme de la journée : chaque élément est lu le matin et rappelé à son heure. */
public class ProgrammeActivity extends Activity {

    private Prefs prefs;
    private LinearLayout list;
    private Button timeBtn;
    private EditText text;
    private Button dateBtn;
    private CheckBox daily;
    private int hour = 8, minute = 0;
    private int year, month, day;          // date choisie (mois 0..11)

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(20));

        TextView title = new TextView(this);
        title.setText("Programme");
        title.setTextSize(24);
        root.addView(title);

        TextView info = new TextView(this);
        info.setText("Chaque élément (date + heure, heure du Bénin) est rappelé à voix haute à son heure "
                + "et lu le matin entre 6h et 10h quand tu demandes l'heure. Il est aussi enregistré dans le dossier controlconstant.");
        info.setPadding(0, dp(8), 0, dp(8));
        root.addView(info);

        if (Build.VERSION.SDK_INT >= 31
                && !((AlarmManager) getSystemService(ALARM_SERVICE)).canScheduleExactAlarms()) {
            Button alarm = new Button(this);
            alarm.setText("⚠ Autoriser les rappels à l'heure exacte");
            alarm.setAllCaps(false);
            alarm.setOnClickListener(v -> startActivity(
                    new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:" + getPackageName()))));
            root.addView(alarm);
        }

        // --- ajout ---
        text = new EditText(this);
        text.setHint("Ex. : Réunion avec Paul");
        text.setSingleLine(true);
        root.addView(text);

        timeBtn = new Button(this);
        timeBtn.setAllCaps(false);
        timeBtn.setOnClickListener(v -> new TimePickerDialog(this, (view, h, m) -> {
            hour = h;
            minute = m;
            showTime();
        }, hour, minute, true).show());
        showTime();
        root.addView(timeBtn);

        java.util.Calendar now = TimeGreeter.nowInBenin();
        year = now.get(java.util.Calendar.YEAR);
        month = now.get(java.util.Calendar.MONTH);
        day = now.get(java.util.Calendar.DAY_OF_MONTH);
        dateBtn = new Button(this);
        dateBtn.setAllCaps(false);
        dateBtn.setOnClickListener(v -> new DatePickerDialog(this, (view, y, mo, d) -> {
            year = y;
            month = mo;
            day = d;
            showDate();
        }, year, month, day).show());
        showDate();
        root.addView(dateBtn);

        daily = new CheckBox(this);
        daily.setText("Tous les jours (ignore la date)");
        daily.setOnCheckedChangeListener((cb, on) -> dateBtn.setEnabled(!on));
        root.addView(daily);

        Button add = new Button(this);
        add.setText("＋ Ajouter au programme");
        add.setAllCaps(false);
        add.setOnClickListener(v -> addItem());
        root.addView(add);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(16), 0, 0);
        root.addView(list);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
        refresh();
    }

    private void showDate() {
        dateBtn.setText(String.format(Locale.FRANCE, "Date : %02d/%02d/%04d", day, month + 1, year));
    }

    private void showTime() {
        timeBtn.setText(String.format(Locale.FRANCE, "Heure : %02d:%02d", hour, minute));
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
        List<Prefs.Item> items = prefs.items();
        String today = Prefs.dateString(0);
        String tomorrow = Prefs.dateString(1);
        if (items.isEmpty()) {
            TextView t = new TextView(this);
            t.setText("Rien de prévu pour l'instant.");
            list.addView(t);
        }
        for (Prefs.Item it : items) {
            if (!"daily".equals(it.when) && it.when.compareTo(today) < 0) continue;   // jours passés
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            TextView tv = new TextView(this);
            String suffix = it.when.equals(today) ? "  (aujourd'hui)"
                    : it.when.equals(tomorrow) ? "  (demain)" : "";
            tv.setText(it.label() + suffix);
            tv.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            Button del = new Button(this);
            del.setText("✕");
            del.setOnClickListener(v -> {
                Reminders.cancel(this, it);
                prefs.removeItem(it.id);
                refresh();
            });
            row.addView(tv);
            row.addView(del);
            list.addView(row);
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
