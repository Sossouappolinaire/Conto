package com.voicecontrol;

import android.content.Context;
import android.media.AudioAttributes;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Synthèse vocale douce (voix, vitesse et hauteur réglées dans les paramètres). */
public class Speaker {

    private final Context ctx;
    private final Prefs prefs;
    private TextToSpeech tts;
    private boolean ready = false;
    private final List<Runnable> waiting = new ArrayList<>();
    private volatile Runnable onDone;
    private String lastId = "";
    private int counter = 0;

    public Speaker(Context c) {
        ctx = c.getApplicationContext();
        prefs = new Prefs(ctx);
        tts = new TextToSpeech(ctx, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { }
                    @Override public void onDone(String id) { finished(id); }
                    @Override public void onError(String id) { finished(id); }
                });
                ready = true;
                synchronized (waiting) {
                    for (Runnable r : waiting) r.run();
                    waiting.clear();
                }
            } else {
                Runnable d = onDone;
                onDone = null;
                if (d != null) d.run();
            }
        });
    }

    private void finished(String id) {
        if (id.equals(lastId)) {
            Runnable d = onDone;
            onDone = null;
            if (d != null) d.run();
        }
    }

    /** Liste des voix françaises disponibles sur le téléphone (pour l'écran Réglages). */
    public List<Voice> frenchVoices() {
        List<Voice> out = new ArrayList<>();
        if (!ready) return out;
        try {
            if (tts.getVoices() == null) return out;
            for (Voice v : tts.getVoices()) {
                boolean missing = v.getFeatures() != null && v.getFeatures().contains("notInstalled");
                if ("fra".equals(v.getLocale().getISO3Language()) && !missing) out.add(v);
            }
        } catch (Exception ignored) { }
        return out;
    }

    public boolean isReady() { return ready; }

    private void applySettings() {
        tts.setLanguage(Locale.FRANCE);
        Voice chosen = null;
        List<Voice> fr = frenchVoices();
        String wanted = prefs.voiceName();
        if (!wanted.isEmpty()) {
            for (Voice v : fr) if (v.getName().equals(wanted)) chosen = v;
        }
        if (chosen == null) chosen = guessByGender(fr, prefs.gender());
        if (chosen != null) tts.setVoice(chosen);
        tts.setSpeechRate(prefs.rate());
        tts.setPitch(prefs.pitch());
    }

    /**
     * Android n'indique pas le genre d'une voix. Pour les voix Google françaises, les codes
     * "fra" et "frc" sont des voix féminines, "frb" et "frd" masculines (à vérifier avec
     * le bouton « Tester » : on peut toujours choisir la voix à la main).
     */
    private static Voice guessByGender(List<Voice> voices, String gender) {
        String[] codes = "m".equals(gender) ? new String[]{"frb", "frd"} : new String[]{"fra", "frc"};
        Voice best = null;
        for (Voice v : voices) {
            String n = v.getName().toLowerCase(Locale.ROOT);
            for (String c : codes) {
                if (n.contains("-x-" + c)) {
                    // on préfère une voix hors-ligne (pas besoin d'internet)
                    if (best == null || (!v.isNetworkConnectionRequired() && best.isNetworkConnectionRequired()))
                        best = v;
                }
            }
        }
        return best;
    }

    /**
     * Lit le texte phrase par phrase avec de petites pauses (ton calme).
     * @param done appelé (thread quelconque) quand tout est lu, ou si la synthèse a échoué.
     */
    public void speak(final String text, final Runnable done) {
        Runnable job = () -> {
            applySettings();
            List<String> parts = new ArrayList<>();
            for (String p : text.split("(?<=[.!?…])\\s+")) if (!p.trim().isEmpty()) parts.add(p.trim());
            onDone = done;
            counter++;
            if (parts.isEmpty()) {
                Runnable d = onDone;
                onDone = null;
                if (d != null) d.run();
                return;
            }
            for (int i = 0; i < parts.size(); i++) {
                String id = "u" + counter + "_" + i;
                if (i == parts.size() - 1) lastId = id;   // la fin de ce segment = fin de la lecture
                tts.speak(parts.get(i), TextToSpeech.QUEUE_ADD, new Bundle(), id);
                if (i < parts.size() - 1)
                    tts.playSilentUtterance(350, TextToSpeech.QUEUE_ADD, "s" + counter + "_" + i);
            }
        };
        if (ready) job.run();
        else synchronized (waiting) { waiting.add(job); }
    }

    public void stop() {
        if (tts != null) tts.stop();
        onDone = null;
    }

    public void shutdown() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
    }
}
