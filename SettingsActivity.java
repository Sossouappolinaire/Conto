package com.voicecontrol;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.Voice;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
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
    private CheckBox clapsOn;
    private final List<String> voiceIds = new ArrayList<>();
    private int voicePolls = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        speaker = new Speaker(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(20));

        root.addView(title("Réglages"));
        TextView where = new TextView(this);
        where.setText("Tout est enregistré dans le dossier :\n" + prefs.dirPath()
                + (prefs.sharedFolderAllowed() ? ""
                : "\n⚠ Dossier de secours : autorise « l'accès à tous les fichiers » depuis l'écran d'accueil "
                + "pour que les réglages survivent à une réinstallation."));
        where.setPadding(0, dp(8), 0, 0);
        root.addView(where);

        // --- Nom ---
        root.addView(label("Ton prénom (dit dans les salutations)"));
        name = new EditText(this);
        name.setText(prefs.name());
        name.setSingleLine(true);
        root.addView(name);

        // --- Voix ---
        root.addView(label("Voix"));
        RadioGroup g = new RadioGroup(this);
        g.setOrientation(RadioGroup.HORIZONTAL);
        female = new RadioButton(this);
        female.setText("Féminine douce");
        male = new RadioButton(this);
        male.setText("Masculine");
        g.addView(female);
        g.addView(male);
        (("m".equals(prefs.gender())) ? male : female).setChecked(true);
        root.addView(g);

        root.addView(label("Voix précise (si « Automatique » ne convient pas)"));
        voiceSpinner = new Spinner(this);
        setVoices(new ArrayList<>());
        root.addView(voiceSpinner);

        root.addView(label("Vitesse de parole (gauche = lent et doux)"));
        rate = new SeekBar(this);
        rate.setMax(6);                                           // 0.6 .. 1.2
        rate.setProgress(Math.round((prefs.rate() - 0.6f) * 10f));
        root.addView(rate);

        Button test = new Button(this);
        test.setText("▶ Tester la voix");
        test.setAllCaps(false);
        test.setOnClickListener(v -> {
            save();
            speaker.speak("Bonjour " + prefs.name() + ". Voici ma voix. Que Dieu te bénisse.", null);
        });
        root.addView(test);

        // --- Applaudissements ---
        root.addView(title2("Applaudissements pendant un appel"));
        clapsOn = new CheckBox(this);
        clapsOn.setText("Activer");
        clapsOn.setChecked(prefs.clapsEnabled());
        root.addView(clapsOn);

        Integer[] nums = {1, 2, 3, 4, 5};
        root.addView(label("Nombre d'applaudissements pour DÉCROCHER"));
        answerSpinner = new Spinner(this);
        answerSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, nums));
        answerSpinner.setSelection(prefs.clapAnswer() - 1);
        root.addView(answerSpinner);

        root.addView(label("Nombre d'applaudissements pour RACCROCHER"));
        hangupSpinner = new Spinner(this);
        hangupSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, nums));
        hangupSpinner.setSelection(prefs.clapHangup() - 1);
        root.addView(hangupSpinner);

        root.addView(label("Sensibilité (à droite = détecte les claps plus faibles)"));
        sens = new SeekBar(this);
        sens.setMax(9);                                           // 1 .. 10
        sens.setProgress(prefs.clapSensitivity() - 1);
        root.addView(sens);

        // --- Prière ---
        root.addView(title2("Prières du soir (23h à 2h)"));
        root.addView(label("Colle une ou plusieurs prières. Sépare-les par une ligne contenant seulement ---. "
                + "Une prière est tirée au hasard à chaque fois. {nom} est remplacé par ton prénom."));
        prayer = new EditText(this);
        prayer.setText(prefs.prayersText());
        prayer.setMinLines(8);
        prayer.setGravity(android.view.Gravity.TOP);
        root.addView(prayer);

        Button reset = new Button(this);
        reset.setText("Rétablir les prières d'exemple");
        reset.setAllCaps(false);
        reset.setOnClickListener(v -> prayer.setText(TimeGreeter.DEFAULT_PRAYERS));
        root.addView(reset);

        Button saveBtn = new Button(this);
        saveBtn.setText("Enregistrer");
        saveBtn.setAllCaps(false);
        saveBtn.setOnClickListener(v -> {
            if (save()) {
                Toast.makeText(this, "Enregistré", Toast.LENGTH_SHORT).show();
                finish();
            }
        });
        root.addView(saveBtn);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);

        pollVoices();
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

    private TextView title(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(24);
        return t;
    }

    private TextView title2(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(18);
        t.setPadding(0, dp(24), 0, 0);
        return t;
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setPadding(0, dp(12), 0, 0);
        return t;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
