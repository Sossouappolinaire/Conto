package com.voicecontrol;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.Voice;
import android.view.Gravity;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Nom, voix (féminine / masculine), applaudissements et prière du soir. */
public class SettingsActivity extends Activity {

    private Prefs prefs;
    private Speaker speaker;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private EditText name, prayer;
    private RadioButton female, male;
    private Spinner voiceSpinner, answerSpinner, hangupSpinner;
    private SeekBar rate, sens;
    private Switch clapsOn;
    private final List<String> voiceIds = new ArrayList<>();
    private int voicePolls = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.window(this);
        prefs = new Prefs(this);
        speaker = new Speaker(this);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Ui.BG);
        page.addView(Ui.header(this, "Réglages", "Enregistrés automatiquement"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), 0, dp(16), dp(16));

        // --- Prénom ---
        LinearLayout c1 = Ui.card(this);
        c1.addView(Ui.cardTitle(this, "👤  Toi"));
        c1.addView(Ui.label(this, "Ton prénom (dit dans les salutations)"));
        name = Ui.field(this, "Ex. : Kouamé", prefs.name());
        name.setSingleLine(true);
        c1.addView(name);
        root.addView(c1);

        // --- Voix ---
        LinearLayout c2 = Ui.card(this);
        c2.addView(Ui.cardTitle(this, "🔊  Voix de l'assistant"));
        c2.addView(Ui.label(this, "Type de voix"));
        RadioGroup g = new RadioGroup(this);
        g.setOrientation(RadioGroup.HORIZONTAL);
        female = radio("Féminine douce");
        male = radio("Masculine");
        g.addView(female);
        g.addView(male);
        ((("m".equals(prefs.gender())) ? male : female)).setChecked(true);
        c2.addView(g);

        c2.addView(Ui.label(this, "Voix précise (si « Automatique » ne convient pas)"));
        voiceSpinner = new Spinner(this);
        setVoices(new ArrayList<>());
        c2.addView(Ui.spinnerBox(this, voiceSpinner));

        c2.addView(Ui.label(this, "Vitesse de parole"));
        rate = new SeekBar(this);
        rate.setMax(6);                                           // 0.6 .. 1.2
        rate.setProgress(Math.round((prefs.rate() - 0.6f) * 10f));
        Ui.tintSeek(rate);
        c2.addView(rate);
        LinearLayout speeds = new LinearLayout(this);
        speeds.setOrientation(LinearLayout.HORIZONTAL);
        TextView slow = Ui.text(this, "Lent et doux", 12, Ui.MUTED, false);
        TextView fast = Ui.text(this, "Rapide", 12, Ui.MUTED, false);
        fast.setGravity(Gravity.END);
        speeds.addView(slow, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        speeds.addView(fast, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        c2.addView(speeds);

        Button test = Ui.button(this, "▶  Tester la voix", Ui.CARD2, v -> {
            save();
            speaker.speak("Bonjour " + prefs.name() + ". Voici ma voix. Que Dieu te bénisse.", null);
        });
        c2.addView(test, Ui.match(this, 16));
        root.addView(c2);

        // --- Applaudissements ---
        LinearLayout c3 = Ui.card(this);
        c3.addView(Ui.cardTitle(this, "👏  Applaudissements pendant un appel"));
        clapsOn = new Switch(this);
        clapsOn.setText("Activer");
        clapsOn.setTextColor(Ui.TEXT);
        clapsOn.setTextSize(16);
        clapsOn.setChecked(prefs.clapsEnabled());
        Ui.tintSwitch(clapsOn);
        c3.addView(clapsOn, Ui.match(this, 12));

        Integer[] nums = {1, 2, 3, 4, 5};
        c3.addView(Ui.label(this, "Nombre d'applaudissements pour DÉCROCHER"));
        answerSpinner = new Spinner(this);
        answerSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, nums));
        answerSpinner.setSelection(prefs.clapAnswer() - 1);
        c3.addView(Ui.spinnerBox(this, answerSpinner));

        c3.addView(Ui.label(this, "Nombre d'applaudissements pour RACCROCHER"));
        hangupSpinner = new Spinner(this);
        hangupSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, nums));
        hangupSpinner.setSelection(prefs.clapHangup() - 1);
        c3.addView(Ui.spinnerBox(this, hangupSpinner));

        c3.addView(Ui.label(this, "Sensibilité (à droite : détecte les claps plus faibles)"));
        sens = new SeekBar(this);
        sens.setMax(9);                                           // 1 .. 10
        sens.setProgress(prefs.clapSensitivity() - 1);
        Ui.tintSeek(sens);
        c3.addView(sens);
        root.addView(c3);

        // --- Prière ---
        LinearLayout c4 = Ui.card(this);
        c4.addView(Ui.cardTitle(this, "🙏  Prières du soir (23h à 2h)"));
        TextView explain = Ui.text(this, "Colle une ou plusieurs prières. Sépare-les par une ligne contenant "
                + "seulement ---. Une prière est tirée au hasard à chaque fois. {nom} est remplacé par ton prénom.",
                13, Ui.MUTED, false);
        explain.setPadding(0, dp(8), 0, dp(10));
        c4.addView(explain);
        prayer = Ui.field(this, "", prefs.prayersText());
        prayer.setSingleLine(false);
        prayer.setMinLines(8);
        prayer.setGravity(Gravity.TOP);
        c4.addView(prayer);
        Button reset = Ui.button(this, "Rétablir les prières d'exemple", Ui.CARD2,
                v -> prayer.setText(TimeGreeter.DEFAULT_PRAYERS));
        c4.addView(reset, Ui.match(this, 12));
        root.addView(c4);

        // --- Sauvegarde ---
        LinearLayout c5 = Ui.card(this);
        c5.addView(Ui.cardTitle(this, "💾  Sauvegarde"));
        TextView where = Ui.text(this, "Tout est enregistré dans le dossier :\n" + prefs.dirPath()
                + (prefs.sharedFolderAllowed() ? ""
                : "\n\n⚠ Dossier de secours : autorise « l'accès à tous les fichiers » depuis l'écran d'accueil "
                + "pour que les réglages survivent à une réinstallation."),
                13, Ui.MUTED, false);
        where.setPadding(0, dp(8), 0, 0);
        c5.addView(where);
        root.addView(c5);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        page.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // --- barre du bas ---
        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(Ui.BG);
        bar.setPadding(dp(16), dp(10), dp(16), dp(14));
        Button saveBtn = Ui.button(this, "Enregistrer", Ui.BLUE, v -> {
            if (save()) {
                Toast.makeText(this, "Enregistré", Toast.LENGTH_SHORT).show();
                finish();
            }
        });
        bar.addView(saveBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        page.addView(bar);

        setContentView(page);
        pollVoices();
    }

    private RadioButton radio(String label) {
        RadioButton r = new RadioButton(this);
        r.setText(label);
        r.setTextColor(Ui.TEXT);
        r.setTextSize(16);
        r.setButtonTintList(ColorStateList.valueOf(Ui.BLUE));
        r.setPadding(dp(4), dp(8), dp(18), dp(8));
        return r;
    }

    /** Les voix ne sont connues qu'une fois le moteur de synthèse démarré : on réessaie un peu. */
    private void pollVoices() {
        if (speaker == null) return;
        if (speaker.isReady()) {
            List<Voice> vs = speaker.frenchVoices();
            List<String> labels = new ArrayList<>();
            voiceIds.clear();
            labels.add("Automatique (selon féminine / masculine)");
            voiceIds.add("");
            int sel = 0;
            for (Voice v : vs) {
                labels.add(v.getName() + (v.isNetworkConnectionRequired() ? "  (internet)" : "  (hors-ligne)"));
                voiceIds.add(v.getName());
                if (v.getName().equals(prefs.voiceName())) sel = voiceIds.size() - 1;
            }
            setVoices(labels);
            voiceSpinner.setSelection(sel);
        } else if (voicePolls++ < 12) {
            handler.postDelayed(this::pollVoices, 500);
        }
    }

    private void setVoices(List<String> labels) {
        if (labels.isEmpty()) labels.add("Automatique");
        voiceSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));
    }

    private boolean save() {
        int a = answerSpinner.getSelectedItemPosition() + 1;
        int h = hangupSpinner.getSelectedItemPosition() + 1;
        if (a == h) {
            Toast.makeText(this, "Décrocher et raccrocher doivent avoir un nombre différent",
                    Toast.LENGTH_LONG).show();
            return false;
        }
        prefs.setName(name.getText().toString());
        prefs.setGender(male.isChecked() ? "m" : "f");
        int pos = voiceSpinner.getSelectedItemPosition();
        prefs.setVoiceName(pos >= 0 && pos < voiceIds.size() ? voiceIds.get(pos) : "");
        prefs.setRate(0.6f + rate.getProgress() / 10f);
        prefs.setClapsEnabled(clapsOn.isChecked());
        prefs.setClaps(a, h);
        prefs.setClapSensitivity(sens.getProgress() + 1);
        prefs.setPrayersText(prayer.getText().toString());
        return true;
    }

    @Override
    protected void onPause() {
        save();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (speaker != null) {
            speaker.shutdown();
            speaker = null;
        }
        super.onDestroy();
    }

    private int dp(int v) {
        return Ui.dp(this, v);
    }
}
