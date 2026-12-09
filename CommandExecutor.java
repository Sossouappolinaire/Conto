package com.voicecontrol;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.text.Normalizer;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CommandExecutor {

    /** Permet à une commande de parler à voix haute. */
    public interface Talker {
        void speakText(String text);
    }

    private final Context ctx;
    private final Talker talker;
    private final Prefs prefs;

    public CommandExecutor(Context ctx, Talker talker) {
        this.ctx = ctx;
        this.talker = talker;
        this.prefs = new Prefs(ctx);
    }

    static String norm(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.FRENCH), Normalizer.Form.NFD);
        n = n.replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        return n.replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Retourne un message de retour, ou null si ce n'est pas une commande. */
    public String execute(String heard) {
        if (heard == null) return null;
        String t = norm(heard).replaceFirst(
                "^((ok|hey|bon|alors|peux tu|tu peux|pourrais tu|s il te plait|stp) )+", "");
        if (t.isEmpty()) return null;

        // ----- confirmation en attente (éteindre / redémarrer) -----
        if (pending != null) {
            String p = pending;
            boolean valid = System.currentTimeMillis() < pendingUntil;
            pending = null;
            if (valid) {
                if (t.matches("^(oui|oui je confirme|je confirme|confirme|vas y|d accord|ok)$"))
                    return runPower(p.equals("restart"));
                if (t.matches("^(non|annule|annuler|laisse tomber|stop)$")) return "Annulé";
            }
        }
        // ----- éteindre / redémarrer : toujours demander confirmation -----
        if (t.matches("^(eteins|eteindre|arrete|arreter|coupe|couper)( le| mon)? (telephone|portable|mobile|appareil)$"))
            return askPower("off", "éteindre");
        if (t.matches("^(redemarre|redemarrer|reboote|rebooter|relance|relancer)( le| mon)? (telephone|portable|mobile|appareil)$"))
            return askPower("restart", "redémarrer");

        Matcher m = Pattern.compile("^\\s*(écris|ecris|écrire|tape|dicte)\\s+(.+)$",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(heard);
        if (m.find()) return write(m.group(2).trim());

        // ----- programme : « ajoute au programme à 14 heures 30 réunion » -----
        String added = addToProgramme(heard);
        if (added != null) return added;

        // ----- appels (à la voix) -----
        if (t.equals("decroche") || t.equals("decrocher") || t.equals("decroche l appel")
                || t.equals("reponds a l appel") || t.equals("reponds"))
            return CallActions.answer(ctx);
        if (t.equals("raccroche") || t.equals("raccrocher") || t.equals("raccroche l appel")
                || t.equals("termine l appel"))
            return CallActions.hangup(ctx);

        // ----- programme du jour -----
        if (t.contains("mon programme") || t.contains("programme du jour")
                || t.contains("programme d aujourd") || t.equals("programme")
                || t.contains("agenda du jour"))
            return readProgramme();

        // ----- heure + salutation selon l'heure du Bénin -----
        if (!t.startsWith("ouvre") && t.matches("^(.* )?(quelle heure|l heure)( .*)?$"))
            return tellTime();

        if (t.contains("parametres rapides"))
            return global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, "Paramètres rapides");
        if (t.contains("notification"))
            return global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Notifications");
        if (t.equals("accueil") || t.contains("ecran d accueil") || t.contains("a l accueil"))
            return global(AccessibilityService.GLOBAL_ACTION_HOME, "Écran d'accueil");
        if (t.equals("recents") || t.contains("applications recentes") || t.contains("multitache"))
            return global(AccessibilityService.GLOBAL_ACTION_RECENTS, "Applications récentes");
        if (t.equals("retour") || t.startsWith("reviens") || t.contains("en arriere"))
            return global(AccessibilityService.GLOBAL_ACTION_BACK, "Retour");
        if (t.contains("verrouille")) {
            if (Build.VERSION.SDK_INT >= 28)
                return global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, "Écran verrouillé");
            return "Verrouillage non supporté sur cette version d'Android";
        }
        if (t.contains("volume") || t.contains("coupe le son") || t.equals("muet")) {
            String r = volume(t);
            if (r != null) return r;
        }
        if (t.contains("defile") || t.startsWith("scroll"))
            return scroll(t.contains("haut"));

        // ----- contrôle de la lecture en cours -----
        if (t.matches("^(pause|mets en pause|mets pause|met pause)$")) return mediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE, "Pause");
        if (t.matches("^(reprends|reprendre|continue|lecture|play|reprends la lecture|reprends la musique)$"))
            return mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY, "Lecture");
        if (t.matches("^(suivant|suivante|chanson suivante|morceau suivant|passe au suivant|video suivante)$"))
            return mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Suivant");
        if (t.matches("^(precedent|precedente|chanson precedente|morceau precedent|video precedente)$"))
            return mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Précédent");
        if (t.matches("^(stop|arrete la musique|arrete la video|arrete la lecture|coupe la musique|stop la musique)$"))
            return mediaKey(KeyEvent.KEYCODE_MEDIA_STOP, "Lecture arrêtée");

        // ----- jouer une musique / une vidéo du téléphone -----
        Matcher pm = PLAY.matcher(t);
        if (pm.matches()) {
            String verb = pm.group(1), kind = pm.group(2), q = pm.group(3).trim();
            boolean needsKind = !(verb.startsWith("joue") || verb.startsWith("ecoute"));
            if (!needsKind || kind != null) return play(kind, q);
        }

        String arg;
        if ((arg = after(t, "ouvre", "ouvrir", "lance", "lancer", "demarre", "demarrer")) != null)
            return openApp(arg);
        if ((arg = after(t, "clique sur", "cliquer sur", "appuie sur", "appuyer sur",
                "touche", "selectionne")) != null)
            return click(arg);

        return null;
    }

    // ---------- Éteindre / redémarrer ----------

    private String pending;          // "off" ou "restart"
    private long pendingUntil;

    private String askPower(String what, String verb) {
        if (ControlAccessibilityService.instance == null)
            return "⚠ Active d'abord le service d'accessibilité";
        pending = what;
        pendingUntil = System.currentTimeMillis() + 40000;
        talker.speakText("Veux-tu vraiment " + verb + " le téléphone ? Dis oui pour confirmer, ou non pour annuler.");
        return "Confirmation demandée : " + verb + " le téléphone ? (dis « oui »)";
    }

    private String runPower(boolean restart) {
        ControlAccessibilityService s = ControlAccessibilityService.instance;
        if (s == null) return "⚠ Active d'abord le service d'accessibilité";
        return s.powerMenu(restart);
    }

    // ---------- Musique et vidéos du téléphone ----------

    private static final Pattern PLAY = Pattern.compile(
            "^(joue|jouer|ecoute|ecouter|lis|lire|mets|mettre|lance|lancer|passe|passer)(?= |$)"
          + "(?: moi)?(?: (?:la |le |l |une |un |du |de la |des |les ))*"
          + "(?:(musique|chanson|morceau|titre|video|film|clip)(?= |$))?"
          + "(?: (?:de |du |d |des |la |le |l ))*"
          + " ?(.*)$");

    private static final java.util.Set<String> GENERIC = new java.util.HashSet<>(java.util.Arrays.asList(
            "", "musique", "une musique", "chanson", "une chanson", "morceau", "un morceau", "au hasard",
            "n importe quoi", "quelque chose", "video", "une video", "film", "un film"));

    private String play(String kind, String q) {
        int mode = MediaFinder.ANY;
        if (kind != null) {
            if (kind.equals("video") || kind.equals("film") || kind.equals("clip")) mode = MediaFinder.VIDEO;
            else mode = MediaFinder.AUDIO;
        }
        if (!MediaFinder.allowed(ctx, mode))
            return "⚠ Autorise d'abord l'accès aux musiques et vidéos dans l'appli";

        MediaFinder.Hit hit = GENERIC.contains(q) ? MediaFinder.random(ctx, mode) : MediaFinder.find(ctx, q, mode);
        if (hit == null && mode == MediaFinder.AUDIO && !GENERIC.contains(q))
            hit = MediaFinder.find(ctx, q, MediaFinder.VIDEO);          // peut-être une vidéo
        if (hit == null) return "Rien trouvé pour : " + q;

        Intent i = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(hit.uri, hit.video ? "video/*" : "audio/*")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            Context c = ControlAccessibilityService.instance != null
                    ? ControlAccessibilityService.instance : ctx;
            c.startActivity(i);
            return (hit.video ? "Lecture de la vidéo : " : "Lecture de : ") + hit.title;
        } catch (Exception e) {
            return "Aucun lecteur pour ouvrir : " + hit.title;
        }
    }

    private String mediaKey(int code, String label) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        return label;
    }

    // ---------- Heure, salutations, programme ----------

    private String tellTime() {
        Calendar now = TimeGreeter.nowInBenin();
        int h = now.get(Calendar.HOUR_OF_DAY), mi = now.get(Calendar.MINUTE);
        String text = TimeGreeter.build(h, mi, prefs.name(), prefs.randomPrayer(), prefs.todayLines(false));
        talker.speakText(text);
        return String.format(java.util.Locale.FRANCE, "Il est %02d:%02d (heure du Bénin)", h, mi);
    }

    private String readProgramme() {
        List<String> lines = prefs.todayLines(true);
        if (lines.isEmpty()) {
            talker.speakText("Il ne te reste rien de prévu aujourd'hui.");
            return "Rien de prévu";
        }
        StringBuilder sb = new StringBuilder("Voici ce qu'il te reste aujourd'hui. ");
        for (String l : lines) sb.append(l).append(". ");
        talker.speakText(sb.toString());
        return "Programme : " + lines.size() + " élément(s)";
    }

    private static final Pattern ADD_PROG = Pattern.compile(
            "^\\s*(?:ok\\s+|hey\\s+)*(?:ajoute|ajouter|mets|mettre|note|noter)\\s+(?:au|à|a)\\s+"
          + "(?:mon\\s+|le\\s+)?programme\\s*:?\\s*(demain|tous les jours|chaque jour)?\\s*"
          + "(?:à|a)?\\s*(\\d{1,2})\\s*(?:heures?|h|:)\\s*(\\d{1,2})?\\s*[,:]?\\s*(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Retourne un message si la phrase était un ajout au programme, sinon null. */
    private String addToProgramme(String heard) {
        Matcher m = ADD_PROG.matcher(heard);
        if (!m.find()) return null;
        int h = Integer.parseInt(m.group(2));
        int mi = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
        if (h > 23 || mi > 59) return "Heure invalide";
        String w = m.group(1) == null ? Prefs.dateString(0)
                : m.group(1).equalsIgnoreCase("demain") ? Prefs.dateString(1) : "daily";
        String text = m.group(4).trim();
        prefs.addItem(h, mi, text, w);
        Reminders.scheduleAll(ctx);
        talker.speakText("C'est noté. " + TimeGreeter.programmeLine(h, mi, text) + ".");
        return String.format(java.util.Locale.FRANCE, "Ajouté au programme : %02d:%02d %s", h, mi, text);
    }

    private static String after(String t, String... prefixes) {
        for (String p : prefixes) {
            if (t.equals(p)) return "";
            if (t.startsWith(p + " ")) return t.substring(p.length() + 1).trim();
        }
        return null;
    }

    // ---------- Ouvrir une application ----------

    private String openApp(String arg) {
        String q = arg.replaceFirst(
                "^((l application|l app|application|app|le|la|les|l|mon|ma|mes|du|de|d) )+", "").trim();
        if (q.isEmpty()) return "Quelle application ?";

        PackageManager pm = ctx.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);

        ResolveInfo best = null;
        String bestName = "";
        int bestScore = 0;
        for (ResolveInfo ri : apps) {
            String name = ri.loadLabel(pm).toString();
            String label = norm(name);
            int score = 0;
            if (label.equals(q)) score = 100;
            else if (label.startsWith(q)) score = 80;
            else if (label.contains(q)) score = 60;
            else if (label.length() >= 3 && q.contains(label)) score = 50;
            if (score > bestScore
                    || (score == bestScore && score > 0 && label.length() < norm(bestName).length())) {
                best = ri;
                bestName = name;
                bestScore = score;
            }
        }
        if (best == null) return "Application introuvable : " + q;

        Intent launch = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(new ComponentName(best.activityInfo.packageName, best.activityInfo.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            Context c = ControlAccessibilityService.instance != null
                    ? ControlAccessibilityService.instance : ctx;
            c.startActivity(launch);
            return "Ouverture de " + bestName;
        } catch (Exception e) {
            return "Impossible d'ouvrir " + bestName + " (" + e.getClass().getSimpleName() + ")";
        }
    }

    // ---------- Actions globales ----------

    private String global(int action, String label) {
        ControlAccessibilityService s = ControlAccessibilityService.instance;
        if (s == null) return "⚠ Active d'abord le service d'accessibilité";
        return s.performGlobalAction(action) ? label : "Action impossible";
    }

    private String volume(String t) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        int dir;
        String label;
        if (t.contains("monte") || t.contains("augmente") || t.contains("plus fort")) {
            dir = AudioManager.ADJUST_RAISE;
            label = "Volume +";
        } else if (t.contains("baisse") || t.contains("diminue") || t.contains("descends")
                || t.contains("moins fort")) {
            dir = AudioManager.ADJUST_LOWER;
            label = "Volume -";
        } else if (t.contains("coupe") || t.contains("muet")) {
            dir = AudioManager.ADJUST_MUTE;
            label = "Son coupé";
        } else {
            return null;
        }
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
        return label;
    }

    // ---------- Actions sur l'écran (accessibilité) ----------

    private AccessibilityNodeInfo root() {
        ControlAccessibilityService s = ControlAccessibilityService.instance;
        return s == null ? null : s.getRootInActiveWindow();
    }

    private String click(String q) {
        if (ControlAccessibilityService.instance == null)
            return "⚠ Active d'abord le service d'accessibilité";
        AccessibilityNodeInfo root = root();
        if (root == null) return "Écran illisible";
        AccessibilityNodeInfo n = findByText(root, q);
        if (n == null) return "Élément introuvable : " + q;
        while (n != null && !n.isClickable()) n = n.getParent();
        if (n == null) return "Élément non cliquable : " + q;
        return n.performAction(AccessibilityNodeInfo.ACTION_CLICK) ? "Clic sur " + q : "Clic impossible";
    }

    private AccessibilityNodeInfo findByText(AccessibilityNodeInfo n, String q) {
        if (n == null) return null;
        CharSequence tx = n.getText();
        CharSequence cd = n.getContentDescription();
        if ((tx != null && norm(tx.toString()).contains(q))
                || (cd != null && norm(cd.toString()).contains(q))) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findByText(n.getChild(i), q);
            if (r != null) return r;
        }
        return null;
    }

    private String scroll(boolean up) {
        if (ControlAccessibilityService.instance == null)
            return "⚠ Active d'abord le service d'accessibilité";
        AccessibilityNodeInfo root = root();
        if (root == null) return "Écran illisible";
        AccessibilityNodeInfo n = findScrollable(root);
        if (n == null) return "Rien à faire défiler";
        boolean ok = n.performAction(up
                ? AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                : AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        return ok ? (up ? "Défilement vers le haut" : "Défilement vers le bas") : "Défilement impossible";
    }

    private AccessibilityNodeInfo findScrollable(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isScrollable()) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findScrollable(n.getChild(i));
            if (r != null) return r;
        }
        return null;
    }

    private String write(String text) {
        if (ControlAccessibilityService.instance == null)
            return "⚠ Active d'abord le service d'accessibilité";
        AccessibilityNodeInfo root = root();
        if (root == null) return "Écran illisible";
        AccessibilityNodeInfo f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (f == null) return "Aucun champ de texte sélectionné";
        CharSequence cur = f.isShowingHintText() ? null : f.getText();
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                (cur == null ? "" : cur.toString()) + text);
        return f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
                ? "Texte écrit : " + text : "Écriture impossible";
    }
}
