package com.voicecontrol;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.PowerManager;
import android.provider.Settings;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity implements VoiceService.Listener {

    private MicView mic;
    private TextView stateTitle, stateHint, liveText, liveResult, notice;
    private Button toggle;
    private LinearLayout setupBody, historyBody;
    private TextView setupSummary, setupArrow;
    private LinearLayout diagBody;
    private TextView testResult;
    private boolean setupOpen = false;
    private int lastState = -1;
    private Runnable hideNotice;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.window(this);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(28));
        sv.addView(root);
        setContentView(sv);

        hideNotice = () -> notice.setVisibility(View.GONE);

        // ---------- en-tête ----------
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.text(this, "Contrôle Vocal", 26, Ui.TEXT, true));
        titles.addView(Ui.text(this, "Pilote ton téléphone avec la voix", 14, Ui.MUTED, false));
        head.addView(titles, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Ui.iconButton(this, "📅", v -> startActivity(new Intent(this, ProgrammeActivity.class))));
        head.addView(Ui.iconButton(this, "⚙", v -> startActivity(new Intent(this, SettingsActivity.class))));
        root.addView(head);

        // ---------- micro + état ----------
        LinearLayout hero = Ui.card(this);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        mic = new MicView(this);
        mic.setOnClickListener(v -> toggleListening());
        hero.addView(mic, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        stateTitle = Ui.text(this, "", 24, Ui.TEXT, true);
        stateTitle.setGravity(Gravity.CENTER);
        hero.addView(stateTitle);
        stateHint = Ui.text(this, "", 15, Ui.MUTED, false);
        stateHint.setGravity(Gravity.CENTER);
        stateHint.setPadding(0, dp(4), 0, 0);
        hero.addView(stateHint);

        LinearLayout liveBox = new LinearLayout(this);
        liveBox.setOrientation(LinearLayout.VERTICAL);
        liveBox.setBackground(Ui.shape(this, Ui.CARD2, 14));
        liveBox.setPadding(dp(14), dp(12), dp(14), dp(12));
        liveBox.addView(Ui.text(this, "CE QUE J'ENTENDS", 12, Ui.MUTED, true));
        liveText = Ui.text(this, "", 19, Ui.TEXT, false);
        liveText.setPadding(0, dp(4), 0, 0);
        liveText.setMinLines(2);
        liveBox.addView(liveText);
        liveResult = Ui.text(this, "", 15, Ui.GREEN, true);
        liveResult.setPadding(0, dp(4), 0, 0);
        liveBox.addView(liveResult);
        hero.addView(liveBox, Ui.match(this, 16));
        setLive("Ce que tu dis s'affichera ici", true);

        notice = Ui.text(this, "", 14, Ui.ORANGE, true);
        notice.setGravity(Gravity.CENTER);
        notice.setVisibility(View.GONE);
        hero.addView(notice, Ui.match(this, 10));

        toggle = Ui.button(this, "", Ui.BLUE, v -> toggleListening());
        hero.addView(toggle, Ui.match(this, 14));
        root.addView(hero);

        // ---------- autorisations ----------
        LinearLayout setup = Ui.card(this);
        LinearLayout setupHead = new LinearLayout(this);
        setupHead.setOrientation(LinearLayout.HORIZONTAL);
        setupHead.setGravity(Gravity.CENTER_VERTICAL);
        setupSummary = Ui.text(this, "", 17, Ui.TEXT, true);
        setupHead.addView(setupSummary, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        setupArrow = Ui.text(this, "▾", 20, Ui.MUTED, true);
        setupHead.addView(setupArrow);
        setupHead.setOnClickListener(v -> {
            setupOpen = !setupOpen;
            refresh();
        });
        setup.addView(setupHead);
        setupBody = new LinearLayout(this);
        setupBody.setOrientation(LinearLayout.VERTICAL);
        setup.addView(setupBody);
        root.addView(setup);

        // ---------- dernières commandes ----------
        LinearLayout hist = Ui.card(this);
        hist.addView(Ui.cardTitle(this, "Dernières commandes"));
        historyBody = new LinearLayout(this);
        historyBody.setOrientation(LinearLayout.VERTICAL);
        hist.addView(historyBody);
        root.addView(hist);

        // ---------- dépannage ----------
        LinearLayout diag = Ui.card(this);
        diag.addView(Ui.cardTitle(this, "🔧  Dépannage"));
        diagBody = new LinearLayout(this);
        diagBody.setOrientation(LinearLayout.VERTICAL);
        diag.addView(diagBody);
        diag.addView(Ui.label(this, "Tester une commande sans la voix"));
        final EditText testField = Ui.field(this, "Ex. : ouvre YouTube", "");
        testField.setSingleLine(true);
        diag.addView(testField);
        testResult = Ui.text(this, "", 14, Ui.GREEN, true);
        testResult.setPadding(0, dp(8), 0, 0);
        Button testBtn = Ui.button(this, "Exécuter la commande", Ui.CARD2, v -> {
            String cmd = testField.getText().toString().trim();
            if (cmd.isEmpty()) return;
            String r = new CommandExecutor(this, t -> {
                VoiceService vs = VoiceService.instance;
                if (vs != null) vs.speakText(t);
            }).execute(cmd);
            if (r != null) {
                testResult.setTextColor(Ui.GREEN);
                testResult.setText("✔ " + r);
            } else {
                testResult.setTextColor(Ui.ORANGE);
                testResult.setText("Ce n'est pas une commande reconnue");
            }
        });
        diag.addView(testBtn, Ui.match(this, 10));
        diag.addView(testResult);
        root.addView(diag);

        // ---------- aide ----------
        LinearLayout help = Ui.card(this);
        help.addView(Ui.cardTitle(this, "Que puis-je dire ?"));
        addHelp(help, "📱  Téléphone et applications",
                "« ouvre YouTube »\n« retour », « accueil », « notifications »\n« clique sur Rechercher »\n"
                        + "« défile vers le bas »\n« écris bonjour »\n« monte le volume »\n« verrouille l'écran »", true);
        addHelp(help, "🕐  Heure et programme",
                "« quelle heure est-il ? » (salutation selon l'heure du Bénin)\n« quel est mon programme ? »\n"
                        + "« ajoute au programme à 14 heures 30 réunion »", false);
        addHelp(help, "📞  Appels",
                "« décroche », « raccroche »\nOu applaudis pendant l'appel : 2 fois pour décrocher, "
                        + "3 fois pour raccrocher (réglable dans ⚙).", false);
        addHelp(help, "🎵  Musique et vidéos",
                "« joue Salif Keita »\n« mets la vidéo du mariage »\n« joue de la musique »\n"
                        + "Puis : « pause », « reprends », « suivant », « stop ».", false);
        addHelp(help, "⏻  Éteindre le téléphone",
                "« éteins le téléphone », « redémarre le téléphone »\nJe te demande de dire « oui » pour confirmer.", false);
        root.addView(help);
    }

    @Override
    protected void onResume() {
        super.onResume();
        VoiceService.listener = this;
        refresh();
    }

    @Override
    protected void onPause() {
        if (VoiceService.listener == this) VoiceService.listener = null;
        super.onPause();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        // si l'écoute tourne déjà, on la relance pour qu'elle prenne en compte la permission « téléphone »
        if (VoiceService.running) startForegroundService(new Intent(this, VoiceService.class));
        refresh();
    }

    // ---------- événements du service vocal ----------

    @Override
    public void onText(final String text) {
        runOnUiThread(() -> {
            notice.setText(text);
            notice.setVisibility(View.VISIBLE);
            notice.removeCallbacks(hideNotice);
            notice.postDelayed(hideNotice, 7000);
        });
    }

    @Override
    public void onState(final int s) {
        runOnUiThread(() -> applyState(s));
    }

    @Override
    public void onError(final String message) {
        runOnUiThread(this::renderDiag);
    }

    @Override
    public void onLevel(float level) {
        mic.setLevel(level);
    }

    @Override
    public void onPartial(final String text) {
        runOnUiThread(() -> {
            setLive("« " + text + " »", false);
            liveResult.setText("");
        });
    }

    @Override
    public void onHeard(final String heard, final String result) {
        runOnUiThread(() -> {
            setLive("« " + heard + " »", false);
            if (result != null) {
                liveResult.setTextColor(Ui.GREEN);
                liveResult.setText("✔ " + result);
            } else {
                liveResult.setTextColor(Ui.ORANGE);
                liveResult.setText("Ce n'était pas une commande");
            }
            renderHistory();
        });
    }

    // ---------- affichage ----------

    private void setLive(String s, boolean placeholder) {
        liveText.setText(s);
        liveText.setTextColor(placeholder ? Ui.MUTED : Ui.TEXT);
    }

    private void applyState(int s) {
        int color;
        String title;
        String hint;
        switch (s) {
            case VoiceService.STATE_STARTING:
                color = Ui.BLUE;
                title = "Démarrage…";
                hint = "Je prépare le micro";
                break;
            case VoiceService.STATE_LISTENING:
                color = Ui.GREEN;
                title = "Je t'écoute";
                hint = "Dis une commande, par exemple « ouvre YouTube »";
                break;
            case VoiceService.STATE_HEARING:
                color = Ui.ORANGE;
                title = "Je t'entends…";
                hint = "Je reçois bien ta voix, continue";
                break;
            case VoiceService.STATE_THINKING:
                color = Ui.PURPLE;
                title = "Je comprends…";
                hint = "Je cherche la commande";
                break;
            case VoiceService.STATE_SPEAKING:
                color = Ui.BLUE;
                title = "Je parle";
                hint = "Je ne t'écoute pas pendant que je parle";
                break;
            case VoiceService.STATE_CLAPS:
                color = Ui.ORANGE;
                title = "Appel en cours";
                hint = "Applaudis pour décrocher ou raccrocher";
                break;
            case VoiceService.STATE_ERROR:
                color = Ui.RED;
                title = "Problème d'écoute";
                hint = VoiceService.lastError.isEmpty() ? "Le moteur vocal ne répond pas"
                        : VoiceService.lastError;
                break;
            default:
                color = Ui.MUTED;
                title = "Écoute arrêtée";
                if (!VoiceService.lastError.isEmpty()) hint = VoiceService.lastError;
                else hint = micOk() ? "Touche le micro pour démarrer"
                        : "Touche le micro pour autoriser le micro";
                break;
        }
        if (s == VoiceService.STATE_HEARING && lastState != s) {
            setLive("…", false);
            liveResult.setText("");
        }
        lastState = s;
        mic.setMode(s, color);
        stateTitle.setText(title);
        stateTitle.setTextColor(color);
        stateHint.setText(hint);

        boolean on = s != VoiceService.STATE_OFF;
        toggle.setText(on ? "■  Arrêter l'écoute" : (micOk() ? "▶  Démarrer l'écoute" : "Autoriser le micro"));
        toggle.setBackground(Ui.ripple(Ui.shape(this, on ? Ui.RED_BTN : Ui.BLUE, 14)));
    }

    private void refresh() {
        applyState(VoiceService.state);
        renderSetup();
        renderHistory();
        renderDiag();
    }

    private void renderDiag() {
        diagBody.removeAllViews();
        boolean avail = SpeechRecognizer.isRecognitionAvailable(this);
        String engine = Settings.Secure.getString(getContentResolver(), "voice_recognition_service");
        if (engine == null || engine.isEmpty()) engine = "par défaut";
        String err = VoiceService.lastError.isEmpty() ? "aucune" : VoiceService.lastError;
        diagLine("Reconnaissance vocale", avail ? "✔ disponible" : "✘ introuvable sur ce téléphone",
                avail ? Ui.GREEN : Ui.RED);
        diagLine("Moteur utilisé", engine, Ui.MUTED);
        diagLine("Dernière erreur", err, VoiceService.lastError.isEmpty() ? Ui.MUTED : Ui.RED);
    }

    private void diagLine(String label, String value, int color) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(0, dp(8), 0, 0);
        l.addView(Ui.text(this, label, 12, Ui.MUTED, true));
        l.addView(Ui.text(this, value, 14, color, false));
        diagBody.addView(l);
    }

    private void renderSetup() {
        setupBody.removeAllViews();
        int missing = 0;
        boolean[] ok = {
                micOk(), accessibilityOn(), Settings.canDrawOverlays(this), phoneOk(),
                MediaFinder.allowed(this, MediaFinder.ANY), new Prefs(this).sharedFolderAllowed(),
                ((PowerManager) getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName())
        };
        for (boolean b : ok) if (!b) missing++;

        if (missing == 0) {
            setupSummary.setText("✔  Tout est prêt");
            setupSummary.setTextColor(Ui.GREEN);
        } else {
            setupSummary.setText("⚠  " + missing + (missing > 1 ? " autorisations à donner" : " autorisation à donner"));
            setupSummary.setTextColor(Ui.ORANGE);
        }
        boolean show = missing > 0 || setupOpen;
        setupArrow.setText(show ? "▴" : "▾");
        setupBody.setVisibility(show ? View.VISIBLE : View.GONE);

        addSetupRow("Micro", "Obligatoire : pour t'entendre", ok[0], v -> askPermissions());
        addSetupRow("Accessibilité", "Pour cliquer, défiler et écrire à ta place. Cherche « Contrôle Vocal » et active-le",
                ok[1], v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        addSetupRow("Affichage par-dessus", "Pour afficher des aides par-dessus les autres applis", ok[2],
                v -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()))));
        addSetupRow("Téléphone", "Pour décrocher et raccrocher", ok[3], v -> askPhonePermissions());
        addSetupRow("Musiques et vidéos", "Pour jouer ta musique et tes vidéos", ok[4], v -> askStorage());
        addSetupRow("Accès aux fichiers", "Pour garder tes réglages (dossier controlconstant)", ok[5], v -> askStorage());
        addSetupRow("Batterie", "Pour que l'écoute ne s'endorme pas", ok[6], v -> askBattery());
    }

    private void addSetupRow(String label, String desc, boolean ok, View.OnClickListener action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(2));

        TextView dot = Ui.text(this, ok ? "✔" : "✘", 18, ok ? Ui.GREEN : Ui.RED, true);
        dot.setGravity(Gravity.CENTER);
        row.addView(dot, new LinearLayout.LayoutParams(dp(30), LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.text(this, label, 15, Ui.TEXT, true));
        col.addView(Ui.text(this, desc, 12, Ui.MUTED, false));
        row.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (!ok) {
            Button b = Ui.smallButton(this, "Activer", Ui.BLUE, action);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            bp.leftMargin = dp(8);
            row.addView(b, bp);
        }
        setupBody.addView(row);
    }

    private void renderHistory() {
        historyBody.removeAllViews();
        List<String[]> items = new ArrayList<>(VoiceService.history);
        if (items.isEmpty()) {
            TextView t = Ui.text(this, "Rien pour l'instant. Démarre l'écoute et dis par exemple « ouvre YouTube ».",
                    14, Ui.MUTED, false);
            t.setPadding(0, dp(8), 0, 0);
            historyBody.addView(t);
            return;
        }
        int n = Math.min(6, items.size());
        for (int i = 0; i < n; i++) {
            String[] it = items.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(10), 0, 0);
            row.addView(Ui.text(this, "« " + it[0] + " »", 15, Ui.TEXT, false));
            if (it[1] != null) row.addView(Ui.text(this, "✔ " + it[1], 13, Ui.GREEN, false));
            else row.addView(Ui.text(this, "Pas une commande", 13, Ui.MUTED, false));
            historyBody.addView(row);
        }
    }

    private void addHelp(LinearLayout parent, final String title, String body, boolean open) {
        final TextView head = Ui.text(this, (open ? "▾  " : "▸  ") + title, 16, Ui.TEXT, true);
        head.setPadding(0, dp(14), 0, dp(4));
        final TextView content = Ui.text(this, body, 14, Ui.MUTED, false);
        content.setLineSpacing(0, 1.25f);
        content.setPadding(dp(4), dp(2), 0, dp(4));
        content.setVisibility(open ? View.VISIBLE : View.GONE);
        head.setOnClickListener(v -> {
            boolean show = content.getVisibility() != View.VISIBLE;
            content.setVisibility(show ? View.VISIBLE : View.GONE);
            head.setText((show ? "▾  " : "▸  ") + title);
        });
        parent.addView(head);
        parent.addView(content);
    }

    // ---------- actions ----------

    private void toggleListening() {
        Prefs prefs = new Prefs(this);
        if (VoiceService.running) {
            prefs.setAutoStart(false);            // arrêt voulu : on ne relance pas tout seul
            stopService(new Intent(this, VoiceService.class));
        } else if (!micOk()) {
            askPermissions();
        } else {
            prefs.setAutoStart(true);             // l'écoute redémarrera avec le téléphone
            VoiceService.lastError = "";
            startForegroundService(new Intent(this, VoiceService.class));
        }
        mic.postDelayed(this::refresh, 400);
    }

    private void askPermissions() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.POST_NOTIFICATIONS}, 1);
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        }
    }

    private void askStorage() {
        List<String> p = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) {
            p.add(Manifest.permission.READ_MEDIA_AUDIO);
            p.add(Manifest.permission.READ_MEDIA_VIDEO);
        } else {
            p.add(Manifest.permission.READ_EXTERNAL_STORAGE);
            if (Build.VERSION.SDK_INT < 30) p.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
        requestPermissions(p.toArray(new String[0]), 3);
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            // écran « Accès à tous les fichiers » : nécessaire pour écrire dans le dossier controlconstant
            startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        }
    }

    private void askBattery() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (!pm.isIgnoringBatteryOptimizations(getPackageName())) {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } else {
            Toast.makeText(this, "Déjà autorisé", Toast.LENGTH_SHORT).show();
        }
    }

    private void askPhonePermissions() {
        List<String> p = new ArrayList<>();
        p.add(Manifest.permission.READ_PHONE_STATE);
        p.add(Manifest.permission.ANSWER_PHONE_CALLS);
        requestPermissions(p.toArray(new String[0]), 2);
    }

    private boolean phoneOk() {
        return checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean micOk() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean accessibilityOn() {
        String s = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.contains(getPackageName() + "/");
    }

    private int dp(int v) {
        return Ui.dp(this, v);
    }
}
