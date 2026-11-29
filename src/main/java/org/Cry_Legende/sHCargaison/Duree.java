package org.Cry_Legende.sHCargaison;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Les durées de la config, écrites avec leur unité : 500ms, 3s, 2.5s, 5m, 1h, 1m30s. Un nombre seul compte en secondes. */
final class Duree {

    private static final Pattern MORCEAU = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(ms|s|m|h|j)");

    private Duree() {
    }

    /** En millisecondes ; lève une erreur qui cite la clé si le texte ne se lit pas. */
    static long millis(Object brut, String cle) {
        if (brut instanceof Number n) {
            return Math.round(n.doubleValue() * 1000);
        }
        String s = brut == null ? "" : String.valueOf(brut).trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) {
            throw new IllegalArgumentException("« " + cle + " » : une durée (3s, 5m, 1m30s)");
        }
        try {
            return Math.round(Double.parseDouble(s.replace(',', '.')) * 1000);
        } catch (NumberFormatException ignored) {
            // avec une unité
        }
        Matcher m = MORCEAU.matcher(s);
        long total = 0;
        int fin = 0;
        while (m.find()) {
            if (!s.substring(fin, m.start()).isBlank()) {
                throw new IllegalArgumentException("« " + cle + " » : « " + brut + " » n'est pas une durée (3s, 5m, 1m30s)");
            }
            double v = Double.parseDouble(m.group(1).replace(',', '.'));
            total += Math.round(switch (m.group(2)) {
                case "ms" -> v;
                case "s" -> v * 1000;
                case "m" -> v * 60_000;
                case "h" -> v * 3_600_000;
                default -> v * 86_400_000;
            });
            fin = m.end();
        }
        if (fin == 0 || !s.substring(fin).isBlank()) {
            throw new IllegalArgumentException("« " + cle + " » : « " + brut + " » n'est pas une durée (3s, 5m, 1m30s)");
        }
        return total;
    }

    /** En ticks (20 par seconde), arrondi. */
    static int ticks(Object brut, String cle) {
        return (int) Math.min(Integer.MAX_VALUE, Math.round(millis(brut, cle) / 50.0));
    }

    /** « 2:14 » pour un compte à rebours, « 1:02:05 » au-delà d'une heure. */
    static String chrono(long millis) {
        long s = Math.max(0, (millis + 999) / 1000);
        long h = s / 3600, m = (s % 3600) / 60, r = s % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, r) : String.format(Locale.ROOT, "%d:%02d", m, r);
    }

    /** « 2,4 s » sous dix secondes, sinon comme {@link #phrase} : un compte à rebours court, lu d'un coup d'œil. */
    static String dixiemes(long millis) {
        if (millis >= 10_000) {
            return phrase(millis);
        }
        long d = Math.max(0, (millis + 99) / 100);
        return d / 10 + "," + d % 10 + " s";
    }

    /** « 3 s », « 2 min 10 s », « 1 h 5 min » : un délai qu'on lit dans une phrase. */
    static String phrase(long millis) {
        long s = Math.max(1, (millis + 999) / 1000);
        if (s < 60) {
            return s + " s";
        }
        long m = s / 60, r = s % 60;
        if (m < 60) {
            return r == 0 ? m + " min" : m + " min " + r + " s";
        }
        long h = m / 60, rm = m % 60;
        return rm == 0 ? h + " h" : h + " h " + rm + " min";
    }
}
