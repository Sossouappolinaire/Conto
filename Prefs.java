package com.voicecontrol;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Tous les réglages vivent dans le dossier « controlconstant » (stockage du téléphone) :
 *   config.json     : nom, voix, applaudissements, démarrage automatique
 *   programme.json  : les éléments du programme
 *   prieres.txt     : les prières (séparées par une ligne « --- »)
 * Les fichiers sont relus à chaque accès : ils survivent aux mises à jour et à la réinstallation
 * de l'appli, et on peut aussi les modifier à la main avec un gestionnaire de fichiers.
 * Sans l'autorisation « Accès à tous les fichiers », un dossier de secours propre à l'appli est utilisé
 * (supprimé si on désinstalle l'appli) et tout est copié dans controlconstant dès que l'autorisation est donnée.
 */
public class Prefs {

    public static final String FOLDER = "controlconstant";
    private static final Object LOCK = new Object();
    private static final Random RND = new Random();
    private static int lastPrayer = -1;

    /** Un élément du programme. when = "daily" (tous les jours) ou "yyyy-MM-dd". */
    public static class Item {
        public long id;
        public int hour;
        public int minute;
        public String text;
        public String when;

        public boolean appliesOn(String dateBenin) {
            return "daily".equals(when) || dateBenin.equals(when);
        }

        public String label() {
            String d;
            if ("daily".equals(when)) d = "tous les jours";
            else if (when != null && when.length() == 10)
                d = when.substring(8, 10) + "/" + when.substring(5, 7) + "/" + when.substring(0, 4);
            else d = "";
            return String.format(Locale.FRANCE, "%s  %02d:%02d  %s", d, hour, minute, text);
        }
    }

    private final Context c;

    public Prefs(Context ctx) {
        c = ctx.getApplicationContext();
    }

    // =====================================================================
    //  Dossier et fichiers
    // =====================================================================

    private File fallbackDir() {
        File base = c.getExternalFilesDir(null);
        if (base == null) base = c.getFilesDir();
        File d = new File(base, FOLDER);
        d.mkdirs();
        return d;
    }

    /** true si on peut écrire dans le vrai dossier du téléphone (stockage partagé). */
    public boolean sharedFolderAllowed() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Dossier utilisé en ce moment. */
    public File dir() {
        File fb = fallbackDir();
        if (!sharedFolderAllowed()) return fb;
        File d = new File(Environment.getExternalStorageDirectory(), FOLDER);
        d.mkdirs();
        if (!d.isDirectory() || !d.canWrite()) return fb;
        // premier passage avec l'autorisation : on rapatrie ce qui était dans le dossier de secours
        File[] old = fb.listFiles();
        if (old != null) {
            for (File f : old) {
                File target = new File(d, f.getName());
                if (f.isFile() && !f.getName().endsWith(".tmp") && !target.exists()) {
                    String t = readText(f);
                    if (t != null) writeText(target, t);
                }
            }
        }
        return d;
    }

    public String dirPath() {
        return dir().getAbsolutePath();
    }

    private static String readText(File f) {
        if (f == null || !f.isFile()) return null;
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int n = 0;
            while (n < b.length) {
                int r = in.read(b, n, b.length - n);
                if (r < 0) break;
                n += r;
            }
            return new String(b, 0, n, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean writeText(File f, String text) {
        File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (Exception e) {
            return false;
        }
        if (tmp.renameTo(f)) return true;
        try (FileOutputStream out = new FileOutputStream(f)) {     // repli si renameTo échoue
            out.write(text.getBytes(StandardCharsets.UTF_8));
            tmp.delete();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private JSONObject cfg() {
        synchronized (LOCK) {
            String t = readText(new File(dir(), "config.json"));
            try {
                return t == null ? new JSONObject() : new JSONObject(t);
            } catch (Exception e) {
                return new JSONObject();
            }
        }
    }

    private void put(String key, Object value) {
        synchronized (LOCK) {
            JSONObject o = cfg();
            try {
                o.put(key, value);
            } catch (Exception ignored) { }
            writeText(new File(dir(), "config.json"), o.toString());
        }
    }

    // =====================================================================
    //  Réglages
    // =====================================================================

    public String name() { return cfg().optString("name", ""); }
    public void setName(String v) { put("name", v.trim()); }

    /** "f" (féminine) ou "m" (masculine) */
    public String gender() { return cfg().optString("gender", "f"); }
    public void setGender(String g) { put("gender", g); }

    /** Nom technique d'une voix précise ("" = automatique). */
    public String voiceName() { return cfg().optString("voiceName", ""); }
    public void setVoiceName(String v) { put("voiceName", v); }

    /** Vitesse 0.6 .. 1.2 (0.85 = posée et douce). */
    public float rate() { return (float) cfg().optDouble("rate", 0.85); }
    public void setRate(float r) { put("rate", (double) r); }

    public float pitch() { return "m".equals(gender()) ? 0.85f : 1.08f; }

    public boolean clapsEnabled() { return cfg().optBoolean("clapsOn", true); }
    public void setClapsEnabled(boolean b) { put("clapsOn", b); }

    public int clapAnswer() { return cfg().optInt("clapAnswer", 2); }
    public int clapHangup() { return cfg().optInt("clapHangup", 3); }
    public void setClaps(int answer, int hangup) {
        synchronized (LOCK) {
            put("clapAnswer", answer);
            put("clapHangup", hangup);
        }
    }

    public int clapSensitivity() { return cfg().optInt("clapSens", 6); }
    public void setClapSensitivity(int s) { put("clapSens", s); }

    /** L'écoute doit-elle redémarrer toute seule (au démarrage du téléphone, après un arrêt du système) ? */
    public boolean autoStart() { return cfg().optBoolean("autoStart", true); }
    public void setAutoStart(boolean b) { put("autoStart", b); }

    // =====================================================================
    //  Prières
    // =====================================================================

    /** Tout le texte du fichier prieres.txt (créé avec des exemples s'il n'existe pas). */
    public String prayersText() {
        synchronized (LOCK) {
            File f = new File(dir(), "prieres.txt");
            String t = readText(f);
            if (t == null || t.trim().isEmpty()) {
                t = TimeGreeter.DEFAULT_PRAYERS;
                writeText(f, t);
            }
            return t;
        }
    }

    public void setPrayersText(String s) {
        synchronized (LOCK) {
            writeText(new File(dir(), "prieres.txt"), s);
        }
    }

    public static List<String> splitPrayers(String text) {
        List<String> out = new ArrayList<>();
        for (String p : text.split("(?m)^\\s*-{3,}\\s*$")) {
            if (!p.trim().isEmpty()) out.add(p.trim());
        }
        return out;
    }

    /** Une prière tirée au hasard (jamais deux fois la même d'affilée s'il y en a plusieurs). */
    public String randomPrayer() {
        List<String> l = splitPrayers(prayersText());
        if (l.isEmpty()) return TimeGreeter.DEFAULT_NIGHT_PRAYER;
        int i = RND.nextInt(l.size());
        if (l.size() > 1 && i == lastPrayer) i = (i + 1 + RND.nextInt(l.size() - 1)) % l.size();
        lastPrayer = i;
        return l.get(i);
    }

    // =====================================================================
    //  Programme
    // =====================================================================

    public List<Item> items() {
        List<Item> out = new ArrayList<>();
        synchronized (LOCK) {
            try {
                String t = readText(new File(dir(), "programme.json"));
                JSONArray a = new JSONArray(t == null ? "[]" : t);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    Item it = new Item();
                    it.id = o.getLong("id");
                    it.hour = o.getInt("h");
                    it.minute = o.getInt("m");
                    it.text = o.getString("t");
                    it.when = o.getString("w");
                    out.add(it);
                }
            } catch (Exception ignored) { }
        }
        Collections.sort(out, (a, b) -> {
            int d = (a.when.equals("daily") ? "" : a.when).compareTo(b.when.equals("daily") ? "" : b.when);
            return d != 0 ? d : (a.hour * 60 + a.minute) - (b.hour * 60 + b.minute);
        });
        return out;
    }

    private void save(List<Item> l) {
        try {
            JSONArray a = new JSONArray();
            for (Item it : l) {
                a.put(new JSONObject().put("id", it.id).put("h", it.hour).put("m", it.minute)
                        .put("t", it.text).put("w", it.when));
            }
            writeText(new File(dir(), "programme.json"), a.toString(1));
        } catch (Exception ignored) { }
    }

    public Item addItem(int h, int m, String text, String when) {
        synchronized (LOCK) {
            List<Item> l = items();
            Item it = new Item();
            it.id = (System.currentTimeMillis() & 0x3fffffffL);   // tient dans un int pour l'alarme
            it.hour = h;
            it.minute = m;
            it.text = text.trim();
            it.when = when;
            l.add(it);
            save(l);
            return it;
        }
    }

    public void removeItem(long id) {
        synchronized (LOCK) {
            List<Item> l = items();
            for (int i = 0; i < l.size(); i++) if (l.get(i).id == id) { l.remove(i); break; }
            save(l);
        }
    }

    /** Éléments valables aujourd'hui (heure du Bénin), triés par heure. */
    public List<Item> itemsForToday() {
        String today = dateString(0);
        List<Item> out = new ArrayList<>();
        for (Item it : items()) if (it.appliesOn(today)) out.add(it);
        Collections.sort(out, (a, b) -> (a.hour * 60 + a.minute) - (b.hour * 60 + b.minute));
        return out;
    }

    /** Date du Bénin à J+offset, au format yyyy-MM-dd. */
    public static String dateString(int offsetDays) {
        Calendar c = TimeGreeter.nowInBenin();
        c.add(Calendar.DAY_OF_YEAR, offsetDays);
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        f.setTimeZone(TimeGreeter.BENIN);
        return f.format(c.getTime());
    }

    /** Phrases prêtes à lire pour le programme d'aujourd'hui. */
    public List<String> todayLines(boolean onlyUpcoming) {
        Calendar now = TimeGreeter.nowInBenin();
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        List<String> out = new ArrayList<>();
        for (Item it : itemsForToday()) {
            if (onlyUpcoming && it.hour * 60 + it.minute < nowMin) continue;
            out.add(TimeGreeter.programmeLine(it.hour, it.minute, it.text));
        }
        return out;
    }
}
