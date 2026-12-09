package com.voicecontrol;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

/** Programme les rappels vocaux du programme (heure du Bénin). */
public final class Reminders {

    public static final String ACTION = "com.voicecontrol.REMINDER";

    private Reminders() { }

    private static PendingIntent pi(Context c, Prefs.Item it, int flags) {
        Intent i = new Intent(c, ReminderReceiver.class).setAction(ACTION);
        i.putExtra("id", it.id);
        i.putExtra("h", it.hour);
        i.putExtra("m", it.minute);
        i.putExtra("text", it.text);
        return PendingIntent.getBroadcast(c, (int) it.id, i, flags | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Prochaine échéance (ms epoch) de l'élément, ou -1 s'il est passé. */
    static long nextTrigger(Prefs.Item it) {
        Calendar now = TimeGreeter.nowInBenin();
        Calendar t = TimeGreeter.nowInBenin();
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        t.set(Calendar.HOUR_OF_DAY, it.hour);
        t.set(Calendar.MINUTE, it.minute);
        if ("daily".equals(it.when)) {
            if (!t.after(now)) t.add(Calendar.DAY_OF_YEAR, 1);
        } else {
            try {
                String[] d = it.when.split("-");
                t.set(Integer.parseInt(d[0]), Integer.parseInt(d[1]) - 1, Integer.parseInt(d[2]));
            } catch (Exception e) {
                return -1;
            }
            if (!t.after(now)) return -1;
        }
        return t.getTimeInMillis();
    }

    /** (Re)programme toutes les alarmes. Peut être appelé autant de fois qu'on veut. */
    public static void scheduleAll(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        for (Prefs.Item it : new Prefs(c).items()) {
            long at = nextTrigger(it);
            PendingIntent p = pi(c, it, PendingIntent.FLAG_UPDATE_CURRENT);
            if (at < 0) {
                am.cancel(p);
                continue;
            }
            boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);   // approximatif
        }
    }

    public static void cancel(Context c, Prefs.Item it) {
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE))
                .cancel(pi(c, it, PendingIntent.FLAG_UPDATE_CURRENT));
    }
}
