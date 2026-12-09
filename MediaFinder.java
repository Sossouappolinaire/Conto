package com.voicecontrol;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Cherche une musique ou une vidéo dans le téléphone (fonctionne sans internet). */
public final class MediaFinder {

    public static final int ANY = 0, AUDIO = 1, VIDEO = 2;

    public static class Hit {
        public Uri uri;
        public String title;
        public boolean video;
    }

    private MediaFinder() { }

    public static boolean allowed(Context c, int mode) {
        if (Build.VERSION.SDK_INT >= 33) {
            boolean a = c.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED;
            boolean v = c.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED;
            return mode == AUDIO ? a : mode == VIDEO ? v : (a || v);
        }
        return c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    /** Meilleur résultat pour la recherche q (déjà normalisée : minuscules, sans accents). */
    public static Hit find(Context c, String q, int mode) {
        List<Hit> l = scan(c, mode, q);          // correspondances seulement, meilleur d'abord
        return l.isEmpty() ? null : l.get(0);
    }

    public static Hit random(Context c, int mode) {
        List<Hit> all = scan(c, mode, null);
        return all.isEmpty() ? null : all.get(new Random().nextInt(all.size()));
    }

    /** Si q == null : tous les médias ; sinon seulement ceux qui contiennent tous les mots de q, meilleur d'abord. */
    private static List<Hit> scan(Context c, int mode, String q) {
        final List<Hit> hits = new ArrayList<>();
        final List<Integer> scores = new ArrayList<>();
        String[] words = q == null ? new String[0] : q.split(" ");

        if (mode == ANY || mode == AUDIO) {
            query(c, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
                            MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DISPLAY_NAME},
                    q == null ? MediaStore.Audio.Media.IS_MUSIC + " != 0" : null,
                    false, words, hits, scores);
        }
        if (mode == ANY || mode == VIDEO) {
            query(c, MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE,
                            MediaStore.Video.Media.DISPLAY_NAME},
                    null, true, words, hits, scores);
        }
        // tri par score décroissant (tri simple, listes courtes)
        List<Hit> sorted = new ArrayList<>();
        while (!hits.isEmpty()) {
            int bi = 0;
            for (int i = 1; i < hits.size(); i++) if (scores.get(i) > scores.get(bi)) bi = i;
            sorted.add(hits.remove(bi));
            scores.remove(bi);
        }
        return sorted;
    }

    private static void query(Context c, Uri base, String[] proj, String sel, boolean video,
                              String[] words, List<Hit> hits, List<Integer> scores) {
        try (Cursor cur = c.getContentResolver().query(base, proj, sel, null, null)) {
            if (cur == null) return;
            while (cur.moveToNext()) {
                long id = cur.getLong(0);
                String title = cur.getString(1);
                StringBuilder all = new StringBuilder();
                for (int i = 1; i < proj.length; i++) {
                    String s = cur.getString(i);
                    if (s != null) all.append(' ').append(s);
                }
                int score = 1;
                if (words.length > 0) {
                    String hay = CommandExecutor.norm(all.toString());
                    boolean ok = true;
                    for (String w : words) if (!w.isEmpty() && !hay.contains(w)) { ok = false; break; }
                    if (!ok) continue;
                    String nt = CommandExecutor.norm(title == null ? "" : title);
                    String joined = String.join(" ", words);
                    score = 50;
                    if (nt.equals(joined)) score += 40;
                    else if (nt.contains(joined)) score += 20;
                    score -= Math.min(nt.length(), 40) / 4;      // à score égal, le titre le plus court
                }
                Hit h = new Hit();
                h.uri = ContentUris.withAppendedId(base, id);
                h.title = title == null ? "(sans titre)" : title;
                h.video = video;
                hits.add(h);
                scores.add(score);
            }
        } catch (Exception ignored) { }
    }
}
