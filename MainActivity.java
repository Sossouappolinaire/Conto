package com.voicecontrol;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.PowerManager;
import android.widget.Toast;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity implements VoiceService.Listener {

    private TextView status;
    private TextView log;
    private Button toggle;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(20));

        TextView title = new TextView(this);
        title.setText("Contrôle Vocal");
        title.setTextSize(24);
        root.addView(title);

        TextView help = new TextView(this);
        help.setText("Exemples : « ouvre YouTube », « retour », « accueil », « notifications », "
                + "« clique sur Rechercher », « défile vers le bas », « écris bonjour », "
                + "« monte le volume », « verrouille l'écran ».\n\n"
                + "Heure : « quelle heure est-il ? » (salutation selon l'heure du Bénin).\n"
                + "Programme : « quel est mon programme ? », « ajoute au programme à 14 heures 30 réunion ».\n"
                + "Appels : « décroche », « raccroche », ou applaudis (2 fois = décrocher, 3 fois = raccrocher, réglable).\n"
                + "Musique / vidéos du téléphone : « joue Salif Keita », « mets la vidéo du mariage », « joue de la musique », "
                + "puis « pause », « reprends », « suivant », « stop ».\n"
                + "Alimentation : « éteins le téléphone », « redémarre le téléphone » (il demande de dire « oui » pour confirmer).");
        help.setPadding(0, dp(10), 0, dp(10));
        root.addView(help);

        root.addView(btn("1. Autoriser le micro", v -> askPermissions()));
        root.addView(btn("2. Activer l'accessibilité", v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        root.addView(btn("3. Autoriser l'affichage par-dessus", v ->
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())))));

        root.addView(btn("4. Autoriser le téléphone (décrocher / raccrocher)", v -> askPhonePermissions()));
        root.addView(btn("⚙ Réglages (nom, voix, applaudissements, prière)", v ->
                startActivity(new Intent(this, SettingsActivity.class))));
        root.addView(btn("📅 Programme du jour", v ->
                startActivity(new Intent(this, ProgrammeActivity.class))));

        root.addView(btn("5. Autoriser musiques/vidéos + dossier controlconstant", v -> askStorage()));
        root.addView(btn("6. Ne pas endormir l'appli (batterie)", v -> askBattery()));

        toggle = btn("", v -> toggleListening());
        root.addView(toggle);

        status = new TextView(this);
        status.setPadding(0, dp(16), 0, dp(8));
        root.addView(status);

        log = new TextView(this);
        log.setTextSize(16);
        root.addView(log);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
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

    @Override
    public void onText(final String text) {
        runOnUiThread(() -> {
            log.setText(text);
            refresh();
        });
    }

    private void toggleListening() {
        Prefs prefs = new Prefs(this);
        if (VoiceService.running) {
            prefs.setAutoStart(false);            // arrêt voulu : on ne relance pas tout seul
            stopService(new Intent(this, VoiceService.class));
        } else if (!micOk()) {
            askPermissions();
        } else {
            prefs.setAutoStart(true);             // l'écoute redémarrera avec le téléphone
            startForegroundService(new Intent(this, VoiceService.class));
        }
        toggle.postDelayed(this::refresh, 400);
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

    private void refresh() {
        status.setText((micOk() ? "✔" : "✘") + " Micro\n"
                + (accessibilityOn() ? "✔" : "✘") + " Accessibilité\n"
                + (Settings.canDrawOverlays(this) ? "✔" : "✘") + " Affichage par-dessus\n"
                + (phoneOk() ? "✔" : "✘") + " Téléphone (appels)\n"
                + (new Prefs(this).sharedFolderAllowed() ? "✔" : "✘") + " Dossier controlconstant\n"
                + (MediaFinder.allowed(this, MediaFinder.ANY) ? "✔" : "✘") + " Musiques / vidéos\n"
                + (((PowerManager) getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName())
                        ? "✔" : "✘") + " Batterie (ne pas endormir)");
        toggle.setText(VoiceService.running ? "■ Arrêter l'écoute" : "▶ Démarrer l'écoute");
    }

    private Button btn(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
