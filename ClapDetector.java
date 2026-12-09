package com.voicecontrol;

/**
 * Détecte des séries d'applaudissements dans un flux audio PCM 16 bits mono.
 * Aucune dépendance Android : le temps est fourni par l'appelant (millisecondes).
 *
 * Principe : un applaudissement est un pic bref et fort, bien au-dessus du bruit
 * ambiant, qui retombe aussitôt (≠ voix ou musique, qui restent fortes).
 * Quand plus aucun applaudissement n'arrive pendant GROUP_GAP_MS, la série est
 * terminée et on annonce le nombre total.
 */
public class ClapDetector {

    public interface Listener {
        void onClaps(int count);
    }

    static final long GROUP_GAP_MS = 750;   // silence qui termine une série
    static final long REFRACTORY_MS = 130;  // temps mort après un clap (écho)
    static final int CONFIRM_FRAMES = 2;    // on vérifie que le son est retombé 2 trames plus tard

    private final Listener listener;
    private volatile int sensitivity = 6;    // 1 (peu sensible) .. 10 (très sensible)

    private double background = 300;         // niveau de bruit ambiant (RMS lissé)
    private int pendingFrames = -1;          // >=0 : un pic attend sa confirmation
    private double pendingRms;
    private long pendingTime;
    private long refractoryUntil;
    private int count;
    private long lastClapTime;

    public ClapDetector(Listener l) {
        this.listener = l;
    }

    public void setSensitivity(int s) {
        sensitivity = Math.max(1, Math.min(10, s));
    }

    public void reset() {
        pendingFrames = -1;
        count = 0;
        background = 300;
    }

    /** À appeler pour chaque bloc audio (idéalement ~20 ms). */
    public void feed(short[] buf, int len, long nowMs) {
        if (len <= 0) return;
        double sum = 0;
        int peak = 0;
        for (int i = 0; i < len; i++) {
            int v = Math.abs(buf[i]);
            if (v > peak) peak = v;
            sum += (double) buf[i] * buf[i];
        }
        double rms = Math.sqrt(sum / len);

        // 1) confirmation d'un pic précédent
        if (pendingFrames >= 0) {
            pendingFrames++;
            if (pendingFrames >= CONFIRM_FRAMES) {
                if (rms < pendingRms * 0.5) {
                    count++;
                    lastClapTime = pendingTime;
                    refractoryUntil = nowMs + REFRACTORY_MS;
                }
                pendingFrames = -1;           // sinon : son prolongé, pas un clap
            }
        } else if (nowMs >= refractoryUntil) {
            // 2) détection d'un nouveau pic
            double absThreshold = 20000 - sensitivity * 1700;   // 18300 .. 3000
            if (peak > absThreshold && rms > background * 4) {
                pendingFrames = 0;
                pendingRms = rms;
                pendingTime = nowMs;
            }
        }

        // 3) le bruit ambiant ne se met à jour que hors pic
        if (pendingFrames < 0) background = 0.97 * background + 0.03 * Math.max(rms, 50);

        // 4) fin de série
        tick(nowMs);
    }

    /** Peut aussi être appelé seul (ex. toutes les 100 ms) pour clore une série. */
    public void tick(long nowMs) {
        if (count > 0 && pendingFrames < 0 && nowMs - lastClapTime > GROUP_GAP_MS) {
            int c = count;
            count = 0;
            listener.onClaps(c);
        }
    }
}
