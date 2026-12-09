package com.voicecontrol;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.telecom.TelecomManager;

/** Décrocher / raccrocher un appel (nécessite la permission « Téléphone »). */
public final class CallActions {

    private CallActions() { }

    private static boolean allowed(Context c) {
        return c.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** @return message pour l'utilisateur */
    public static String answer(Context c) {
        if (!allowed(c)) return "⚠ Autorise d'abord « Téléphone » dans l'appli";
        try {
            ((TelecomManager) c.getSystemService(Context.TELECOM_SERVICE)).acceptRingingCall();
            return "Appel décroché";
        } catch (Exception e) {
            return "Impossible de décrocher (" + e.getClass().getSimpleName() + ")";
        }
    }

    public static String hangup(Context c) {
        if (!allowed(c)) return "⚠ Autorise d'abord « Téléphone » dans l'appli";
        if (Build.VERSION.SDK_INT < 28) return "Raccrocher demande Android 9 ou plus";
        try {
            boolean ok = ((TelecomManager) c.getSystemService(Context.TELECOM_SERVICE)).endCall();
            return ok ? "Appel terminé" : "Aucun appel à raccrocher";
        } catch (Exception e) {
            return "Impossible de raccrocher (" + e.getClass().getSimpleName() + ")";
        }
    }
}
