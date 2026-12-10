package com.voicecontrol;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.telephony.PhoneStateListener;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.widget.Toast;

import java.util.ArrayList;

public class VoiceService extends Service implements RecognitionListener, CommandExecutor.Talker {

    public interface Listener {
        /** Message système (applaudissements, erreurs, arrêt…). */
        void onText(String text);

        /** Changement d'état de l'écoute (voir STATE_*). */
        default void onState(int state) { }

        /** Volume de la voix, entre 0 et 1. */
        default void onLevel(float level) { }

        /** Texte entendu en cours de phrase. */
        default void onPartial(String text) { }

        /** Phrase terminée : result vaut null si ce n'était pas une commande. */
        default void onHeard(String heard, String result) { }

        /** Problème du moteur vocal, expliqué en français. */
        default void onError(String message) { }
    }

    public static final int STATE_OFF = 0;
    public static final int STATE_STARTING = 1;
    public static final int STATE_LISTENING = 2;     // micro ouvert, j'attends que tu parles
    public static final int STATE_HEARING = 3;       // je reçois ta voix
    public static final int STATE_THINKING = 4;      // phrase finie, je cherche la commande
    public static final int STATE_SPEAKING = 5;      // l'appli parle
    public static final int STATE_CLAPS = 6;         // appel en cours : écoute des applaudissements
    public static final int STATE_ERROR = 7;         // le moteur vocal ne fonctionne pas (voir lastError)

    public static volatile Listener listener;
    public static volatile boolean running = false;
    public static volatile VoiceService instance;
    public static volatile int state = STATE_OFF;
    public static volatile String lastError = "";

    /** Dernières phrases entendues, la plus récente en premier : {texte, résultat ou null}. */
    public static final ArrayList<String[]> history = new ArrayList<>();

    private static final String CHANNEL = "voice_control";
    private static final int SAMPLE_RATE = 16000;

    private SpeechRecognizer recognizer;
    private Intent recoIntent;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable listenR = this::listen;
    private final Runnable restartR = this::restart;
    private final Runnable watchdogR = this::engineSilent;
    private int failStreak = 0;
    private CommandExecutor executor;
    private Prefs prefs;
    private Speaker speaker;
    private boolean active = false;

    // lecture à voix haute en cours (on n'écoute pas pendant ce temps, sinon l'appli s'entend elle-même)
    private boolean speaking = false;

    // appels + applaudissements
    private int callState = TelephonyManager.CALL_STATE_IDLE;
    private Object phoneCb;
    private Thread clapThread;
    private volatile boolean clapRunning = false;

    /** Démarre l'écoute depuis l'arrière-plan si Android l'autorise (sinon : ne fait rien). */
    public static void tryStart(Context c) {
        if (running) return;
        if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        try {
            c.startForegroundService(new Intent(c, VoiceService.class));
        } catch (Exception ignored) { }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        speaker = new Speaker(this);
        executor = new CommandExecutor(this, this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Contrôle vocal",
                NotificationManager.IMPORTANCE_LOW);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);

        Notification n = new Notification.Builder(this, CHANNEL)
                .setContentTitle("Contrôle vocal actif")
                .setContentText("Je t'écoute…")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentIntent(PendingIntent.getActivity(this, 0,
                        new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(1, n);
            }
        } catch (Exception e) {
            // Android refuse le micro en arrière-plan : on s'arrête proprement (ouvre l'appli pour relancer)
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!active) {
            active = true;
            running = true;
            instance = this;
            setState(STATE_STARTING);
            startRecognizer();
        }
        if (phoneCb == null) registerPhone();
        return prefs.autoStart() ? START_STICKY : START_NOT_STICKY;
    }

    // ---------- Reconnaissance vocale ----------

    private boolean paused() {
        return speaking || clapMode();
    }

    /** Pendant un appel, si les applaudissements sont activés, le micro leur est réservé. */
    private boolean clapMode() {
        return callState != TelephonyManager.CALL_STATE_IDLE && prefs.clapsEnabled();
    }

    private void startRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            reportError("Aucun moteur de reconnaissance vocale sur ce téléphone. "
                    + "Installe ou active l'appli « Google » (reconnaissance vocale).");
            setState(STATE_ERROR);
            stopSelf();
            return;
        }
        recoIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        recoIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        recoIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR");
        recoIntent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        recoIntent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        recoIntent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        restart();
    }

    private void recreateRecognizer() {
        if (recognizer != null) recognizer.destroy();
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(this);
    }

    private void listen() {
        if (!active || paused() || recognizer == null) return;
        try {
            recognizer.startListening(recoIntent);
            handler.removeCallbacks(watchdogR);
            handler.postDelayed(watchdogR, 6000);   // si le moteur ne dit jamais « prêt », on le relance
        } catch (Exception e) {
            handler.postDelayed(restartR, 1500);
        }
    }

    private void restart() {
        if (!active || paused() || recoIntent == null) return;
        recreateRecognizer();
        listen();
    }

    private void pauseRecognizer() {
        handler.removeCallbacks(listenR);
        handler.removeCallbacks(restartR);
        handler.removeCallbacks(watchdogR);
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
    }

    private void resumeRecognizer() {
        handler.postDelayed(restartR, 400);
    }

    private void say(String msg) {
        Listener l = listener;
        if (l != null) l.onText(msg);
        else Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private void reportError(String msg) {
        lastError = msg;
        Listener l = listener;
        if (l != null) l.onError(msg);
    }

    /** Le moteur n'a jamais répondu « prêt » : on le relance et on le dit. */
    private void engineSilent() {
        failStreak++;
        reportError("Le moteur vocal ne répond pas. Je le relance… (vérifie internet et l'appli Google)");
        setState(failStreak >= 2 ? STATE_ERROR : STATE_STARTING);
        restart();
    }

    private static String describe(int e) {
        switch (e) {
            case 1:
            case 2:
                return "Pas d'internet : la reconnaissance vocale en ligne ne répond pas (erreur " + e + ")";
            case 3:
                return "Problème de micro : une autre appli l'utilise peut-être (erreur 3)";
            case 4:
                return "Le serveur de reconnaissance ne répond pas (erreur 4)";
            case 5:
                return "Erreur du moteur vocal (erreur 5)";
            case 8:
                return "Le moteur vocal est occupé (erreur 8)";
            case 10:
                return "Trop de demandes au moteur vocal (erreur 10)";
            case 11:
                return "Le moteur vocal s'est déconnecté (erreur 11)";
            case 12:
            case 13:
                return "Le français n'est pas disponible : active internet ou installe la voix française "
                        + "hors-ligne dans les réglages Google (erreur " + e + ")";
            default:
                return "Erreur de reconnaissance vocale (code " + e + ")";
        }
    }

    private void setState(int s) {
        state = s;
        Listener l = listener;
        if (l != null) l.onState(s);
    }

    /** Mémorise une phrase entendue et prévient l'écran (ou affiche un message si l'écran est fermé). */
    private void heard(String text, String result) {
        history.add(0, new String[]{text, result});
        while (history.size() > 20) history.remove(history.size() - 1);
        Listener l = listener;
        if (l != null) l.onHeard(text, result);
        else if (result != null) {
            Toast.makeText(this, "Entendu : " + text + "\n→ " + result, Toast.LENGTH_SHORT).show();
        }
    }

    // ---------- Lecture à voix haute ----------

    /** Lit un texte à voix haute (utilisable depuis n'importe quel thread). */
    @Override
    public void speakText(final String text) {
        handler.post(() -> {
            if (!active) return;
            speaking = true;
            setState(STATE_SPEAKING);
            pauseRecognizer();
            speaker.speak(text, () -> handler.post(() -> {
                speaking = false;
                if (clapMode()) setState(STATE_CLAPS);
                else resumeRecognizer();
            }));
        });
    }

    // ---------- Appels ----------

    private void registerPhone() {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED)
            return;
        TelephonyManager tm = (TelephonyManager) getSystemService(TELEPHONY_SERVICE);
        if (tm == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                CallCb cb = new CallCb();
                phoneCb = cb;
                tm.registerTelephonyCallback(getMainExecutor(), cb);
            } else {
                PhoneStateListener l = new PhoneStateListener() {
                    @Override
                    public void onCallStateChanged(int state, String number) {
                        onCallState(state);
                    }
                };
                phoneCb = l;
                tm.listen(l, PhoneStateListener.LISTEN_CALL_STATE);
            }
        } catch (Exception e) {
            phoneCb = null;
        }
    }

    private void unregisterPhone() {
        if (phoneCb == null) return;
        try {
            TelephonyManager tm = (TelephonyManager) getSystemService(TELEPHONY_SERVICE);
            if (Build.VERSION.SDK_INT >= 31) {
                tm.unregisterTelephonyCallback((TelephonyCallback) phoneCb);
            } else {
                tm.listen((PhoneStateListener) phoneCb, PhoneStateListener.LISTEN_NONE);
            }
        } catch (Exception ignored) { }
        phoneCb = null;
    }

    private class CallCb extends TelephonyCallback implements TelephonyCallback.CallStateListener {
        @Override
        public void onCallStateChanged(int state) {
            handler.post(() -> onCallState(state));
        }
    }

    private void onCallState(int state) {
        int previous = callState;
        callState = state;
        if (state == TelephonyManager.CALL_STATE_IDLE) {
            if (previous == TelephonyManager.CALL_STATE_IDLE) return;   // état initial, rien à faire
            stopClaps();
            if (!speaking) resumeRecognizer();
        } else if (prefs.clapsEnabled()) {
            setState(STATE_CLAPS);
            pauseRecognizer();
            startClaps();
        }
    }

    // ---------- Applaudissements ----------

    private void startClaps() {
        if (clapThread != null) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;

        final ClapDetector detector = new ClapDetector(c -> handler.post(() -> onClaps(c)));
        detector.setSensitivity(prefs.clapSensitivity());
        clapRunning = true;
        clapThread = new Thread(() -> {
            AudioRecord rec = null;
            try {
                int min = AudioRecord.getMinBufferSize(SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                int size = Math.max(min, SAMPLE_RATE / 2);
                rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size);
                if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                    rec.release();
                    rec = new AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size);
                }
                if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                    handler.post(() -> say("Micro indisponible pour les applaudissements"));
                    return;
                }
                rec.startRecording();
                short[] buf = new short[SAMPLE_RATE / 50];      // blocs de 20 ms
                while (clapRunning) {
                    int n = rec.read(buf, 0, buf.length);
                    if (n < 0) break;
                    detector.feed(buf, n, SystemClock.elapsedRealtime());
                }
            } catch (Exception e) {
                handler.post(() -> say("Applaudissements : erreur micro"));
            } finally {
                if (rec != null) {
                    try { rec.stop(); } catch (Exception ignored) { }
                    rec.release();
                }
            }
        }, "clap-detector");
        clapThread.start();
    }

    private void stopClaps() {
        clapRunning = false;
        Thread t = clapThread;
        clapThread = null;
        if (t != null) {
            try { t.join(300); } catch (InterruptedException ignored) { }
        }
    }

    private void onClaps(int count) {
        if (callState == TelephonyManager.CALL_STATE_IDLE) return;
        String r = null;
        if (count == prefs.clapHangup()) {
            r = CallActions.hangup(this);
        } else if (count == prefs.clapAnswer() && callState == TelephonyManager.CALL_STATE_RINGING) {
            r = CallActions.answer(this);
        }
        if (r != null) say("👏 ×" + count + " → " + r);
    }

    // ---------- RecognitionListener ----------

    @Override
    public void onResults(Bundle results) {
        ArrayList<String> list = results == null ? null
                : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (list != null && !list.isEmpty()) {
            boolean handled = false;
            for (String s : list) {
                String r = executor.execute(s);
                if (r != null) {
                    heard(s, r);
                    handled = true;
                    break;
                }
            }
            if (!handled) heard(list.get(0), null);
        }
        handler.postDelayed(listenR, 300);
    }

    @Override
    public void onError(int error) {
        handler.removeCallbacks(watchdogR);
        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            reportError("Permission micro refusée : autorise le micro dans l'appli");
            setState(STATE_ERROR);
            say("Permission micro refusée");
            stopSelf();
            return;
        }
        if (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH) {
            // silence ou phrase non comprise : normal, on réécoute tout de suite
            setState(STATE_LISTENING);
            handler.postDelayed(listenR, 300);
            return;
        }
        failStreak++;
        reportError(describe(error));
        setState(failStreak >= 2 ? STATE_ERROR : STATE_STARTING);
        long delay = Math.min(8000L, 800L * failStreak);
        handler.postDelayed(restartR, delay);
    }

    @Override
    public void onReadyForSpeech(Bundle params) {
        handler.removeCallbacks(watchdogR);
        if (!speaking && !clapMode()) setState(STATE_LISTENING);
    }

    @Override
    public void onBeginningOfSpeech() {
        failStreak = 0;
        lastError = "";
        setState(STATE_HEARING);
    }

    @Override
    public void onRmsChanged(float rmsdB) {
        Listener l = listener;
        if (l != null) l.onLevel(Math.max(0f, Math.min(1f, (rmsdB + 2f) / 12f)));
    }

    @Override
    public void onEndOfSpeech() {
        setState(STATE_THINKING);
    }

    @Override
    public void onPartialResults(Bundle partialResults) {
        ArrayList<String> p = partialResults == null ? null
                : partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        Listener l = listener;
        if (l != null && p != null && !p.isEmpty()) l.onPartial(p.get(0));
    }

    @Override public void onBufferReceived(byte[] buffer) { }
    @Override public void onEvent(int eventType, Bundle params) { }

    @Override
    public void onDestroy() {
        active = false;
        running = false;
        instance = null;
        handler.removeCallbacksAndMessages(null);
        stopClaps();
        unregisterPhone();
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
        if (speaker != null) {
            speaker.shutdown();
            speaker = null;
        }
        stopForeground(true);
        setState(STATE_OFF);
        Listener l = listener;
        if (l != null) l.onText("Écoute arrêtée");
        super.onDestroy();
    }
}
