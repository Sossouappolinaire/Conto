package com.voicecontrol;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Reçoit les alarmes du programme, et reprogramme tout après un redémarrage du téléphone. */
public class ReminderReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (Reminders.ACTION.equals(a)) {
            String text = "Rappel" + nameSuffix(c) + ". À "
                    + TimeGreeter.spokenTime(i.getIntExtra("h", 0), i.getIntExtra("m", 0))
                    + " : " + i.getStringExtra("text") + ".";
            VoiceService vs = VoiceService.instance;
            if (vs != null) {
                vs.speakText(text);                       // l'écoute est suspendue pendant la lecture
            } else {
                try {
                    c.startForegroundService(new Intent(c, SpeakService.class).putExtra("text", text));
                } catch (Exception ignored) { }
            }
        }
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            if (new Prefs(c).autoStart()) VoiceService.tryStart(c);
        }
        // alarme reçue, redémarrage ou mise à jour de l'appli : on reprogramme les rappels suivants
        Reminders.scheduleAll(c);
    }

    private static String nameSuffix(Context c) {
        String n = new Prefs(c).name();
        return n.isEmpty() ? "" : " " + n;
    }
}
