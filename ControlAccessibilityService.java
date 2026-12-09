package com.voicecontrol;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;

public class ControlAccessibilityService extends AccessibilityService {

    public static volatile ControlAccessibilityService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        // Ce service est relancé par Android au démarrage du téléphone : on en profite
        // pour relancer l'écoute (Android 14+ peut refuser, dans ce cas ouvre l'appli une fois).
        if (new Prefs(this).autoStart()) VoiceService.tryStart(this);
        Reminders.scheduleAll(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override
    public void onInterrupt() { }

    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    // ---------- Éteindre / redémarrer via le menu d'alimentation ----------

    private static final String[] OFF = {"eteindre", "extinction", "power off", "shut down"};
    private static final String[] RESTART = {"redemarrer", "redemarrage", "restart", "reboot"};
    private static final String[] CONFIRM = {"ok", "oui", "confirmer", "yes"};

    /**
     * Ouvre le menu d'alimentation puis appuie sur « Éteindre » ou « Redémarrer ».
     * Android n'offre aucune autre voie sans droits root : c'est donc du « meilleur effort »
     * qui dépend de la présentation du menu sur chaque marque de téléphone.
     */
    public String powerMenu(final boolean restart) {
        if (Build.VERSION.SDK_INT < 31) return "Extinction/redémarrage demandent Android 12 ou plus";
        if (!performGlobalAction(GLOBAL_ACTION_POWER_DIALOG))
            return "Impossible d'ouvrir le menu d'alimentation";
        final String[] labels = restart ? RESTART : OFF;
        poll(labels, 0, 10, 600, () -> {
            // 2e étape : certains téléphones demandent une confirmation
            poll(concat(labels, CONFIRM), 0, 6, 700, null);
        });
        return restart ? "Redémarrage en cours…" : "Extinction en cours…";
    }

    private static String[] concat(String[] a, String[] b) {
        String[] r = new String[a.length + b.length];
        System.arraycopy(a, 0, r, 0, a.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    private void poll(final String[] labels, final int attempt, final int max, final long delay,
                      final Runnable afterClick) {
        handler.postDelayed(() -> {
            if (clickLabel(labels)) {
                if (afterClick != null) afterClick.run();
            } else if (attempt + 1 < max) {
                poll(labels, attempt + 1, max, delay, afterClick);
            }
        }, delay);
    }

    private boolean clickLabel(String[] labels) {
        List<AccessibilityWindowInfo> wins = getWindows();
        if (wins != null) {
            for (AccessibilityWindowInfo w : wins) {
                AccessibilityNodeInfo root = w.getRoot();
                if (root != null && clickIn(root, labels)) return true;
            }
        }
        AccessibilityNodeInfo r = getRootInActiveWindow();
        return r != null && clickIn(r, labels);
    }

    private boolean clickIn(AccessibilityNodeInfo n, String[] labels) {
        if (n == null) return false;
        CharSequence tx = n.getText();
        CharSequence cd = n.getContentDescription();
        String s = CommandExecutor.norm((tx == null ? "" : tx) + " " + (cd == null ? "" : cd));
        for (String l : labels) {
            if (s.equals(l) || s.startsWith(l + " ") || s.endsWith(" " + l)) {
                AccessibilityNodeInfo c = n;
                while (c != null && !c.isClickable()) c = c.getParent();
                if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            if (clickIn(n.getChild(i), labels)) return true;
        }
        return false;
    }
}
