package com.voicecontrol;

import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/**
 * Construit les phrases dites à voix haute selon l'heure du Bénin.
 * Classe sans dépendance Android (testable seule).
 */
public final class TimeGreeter {

    private TimeGreeter() { }

    /** Fuseau horaire du Bénin (UTC+1, pas d'heure d'été). */
    public static final TimeZone BENIN = TimeZone.getTimeZone("Africa/Porto-Novo");

    public static Calendar nowInBenin() {
        return Calendar.getInstance(BENIN);
    }

    public static final String DEFAULT_NIGHT_PRAYER =
            "Que Dieu te bénisse et te garde cette nuit. "
          + "Que ses anges veillent sur ton sommeil. "
          + "Que rien de mauvais ne s'approche de toi, ni de ta famille, ni de ta maison. "
          + "Que ta nuit soit paisible, et que ton réveil soit plein de force et de joie. "
          + "Amen.";

    /** Prières d'exemple, séparées par une ligne « --- » (modifiables dans l'appli ou dans prieres.txt). */
    public static final String DEFAULT_PRAYERS =
            DEFAULT_NIGHT_PRAYER + "\n---\n"
          + "Seigneur, merci pour cette journée. "
          + "Je te confie cette nuit toute ta famille et tous ceux qui te sont chers. "
          + "Couvre cette maison de ta protection. "
          + "Éloigne toute peur, tout danger et tout mal, visible ou invisible. "
          + "Donne-nous un sommeil profond et paisible. Amen.\n---\n"
          + "Que la paix de Dieu garde ton cœur et tes pensées. "
          + "Que sa lumière t'entoure ce soir, et que sa protection repose sur ta maison. "
          + "Dors en paix, car tu es sous sa garde. Amen.";

    /** "6 heures 10", "midi", "minuit 15", "1 heure". */
    public static String spokenTime(int h, int m) {
        String base;
        if (h == 0) base = "minuit";
        else if (h == 12) base = "midi";
        else base = h + (h == 1 ? " heure" : " heures");
        return m == 0 ? base : base + " " + m;
    }

    private static String comma(String name) {
        return (name == null || name.trim().isEmpty()) ? "" : ", " + name.trim();
    }

    /**
     * @param programme lignes déjà prêtes à être lues (ex. "à 8 heures 30 : réunion")
     */
    public static String build(int h, int m, String name, String nightPrayer, List<String> programme) {
        String time = "Il est " + spokenTime(h, m) + ".";
        String who = comma(name);

        if (h >= 23 || h < 2) {                       // 23h00 -> 01h59 : nuit + prière
            String prayer = (nightPrayer == null || nightPrayer.trim().isEmpty())
                    ? DEFAULT_NIGHT_PRAYER : nightPrayer.trim();
            prayer = prayer.replace("{nom}", name == null ? "" : name.trim());
            return time + " Bonne nuit" + who + ". " + prayer;
        }
        if (h < 6) {                                   // 02h00 -> 05h59
            return time + " Il est encore très tôt" + who + ". Repose-toi bien.";
        }
        if (h < 10) {                                  // 06h00 -> 09h59 : matin + programme
            StringBuilder sb = new StringBuilder("Bonjour" + who + ". " + time + " Bien réveillé !");
            if (programme == null || programme.isEmpty()) {
                sb.append(" Tu n'as rien de prévu aujourd'hui.");
            } else {
                sb.append(" Voici ton programme du jour. ");
                for (String p : programme) sb.append(p).append(". ");
            }
            return sb.toString().trim();
        }
        if (h < 12) return time + " Bonne matinée" + who + ".";
        if (h < 18) return time + " Bon après-midi" + who + ".";
        return time + " Bonsoir" + who + ".";         // 18h00 -> 22h59
    }

    /** "à 8 heures 30 : réunion" */
    public static String programmeLine(int h, int m, String text) {
        return "à " + spokenTime(h, m) + " : " + text;
    }
}
