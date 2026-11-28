package org.Cry_Legende.sHCargaison;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;

/**
 * Le tirage des lots d'une caisse : pondéré, sans remise. Un lot de poids 20 sort deux fois plus qu'un lot de poids 10,
 * quel que soit son rang dans le fichier, et une caisse ne contient jamais deux fois le même lot.
 */
final class Tirage {

    private Tirage() {
    }

    /**
     * Les lots d'une caisse, dans l'ordre de la config. « aLaPermission » dit si le joueur a une permission (sauf-permission) ;
     * le lot « sinon » prend alors la place du lot tiré, ou rien sans « sinon ».
     */
    static List<Lot> tirer(List<Lot> lots, Map<String, Lot> parId, int nombre, LocalDate jour, Predicate<String> aLaPermission,
                           RandomGenerator hasard) {
        List<Lot> candidats = new ArrayList<>(lots.size());
        double total = 0;
        for (Lot l : lots) {
            if (l.poids() > 0 && l.disponible(jour)) {
                candidats.add(l);
                total += l.poids();
            }
        }
        List<Lot> tires = new ArrayList<>(nombre);
        while (tires.size() < nombre && !candidats.isEmpty() && total > 0) {
            double r = hasard.nextDouble() * total;
            int choisi = candidats.size() - 1;
            for (int i = 0; i < candidats.size(); i++) {
                r -= candidats.get(i).poids();
                if (r < 0) {
                    choisi = i;
                    break;
                }
            }
            Lot l = candidats.remove(choisi);
            total -= l.poids();
            if (total < 1e-9) {
                total = 0;
                for (Lot c : candidats) {
                    total += c.poids();
                }
            }
            tires.add(l);
        }
        List<Lot> donnes = new ArrayList<>(tires.size());
        for (Lot l : tires) {
            if (!l.saufPermission().isEmpty() && aLaPermission.test(l.saufPermission())) {
                Lot remplacant = l.sinon().isEmpty() ? null : parId.get(l.sinon());
                // jamais deux fois le même lot : un remplaçant déjà tiré, ou déjà mis à la place d'un autre, n'est pas redonné
                if (remplacant != null && !tires.contains(remplacant) && !donnes.contains(remplacant)) {
                    donnes.add(remplacant);
                }
            } else if (!donnes.contains(l)) {
                donnes.add(l);
            }
        }
        donnes.sort(Comparator.comparingInt(Lot::rang));
        return donnes;
    }

    /**
     * La chance de chaque lot d'être dans une caisse de « nombre » lots, sans les conditions de permission. Exacte quand le
     * calcul reste court (moins de deux millions de suites de tirages), estimée sur 400 000 caisses sinon.
     */
    static double[] chances(List<Lot> lots, int nombre, LocalDate jour) {
        int n = lots.size();
        double[] poids = new double[n];
        int actifs = 0;
        for (int i = 0; i < n; i++) {
            Lot l = lots.get(i);
            poids[i] = l.poids() > 0 && l.disponible(jour) ? l.poids() : 0;
            if (poids[i] > 0) {
                actifs++;
            }
        }
        double[] chances = new double[n];
        int k = Math.min(nombre, actifs);
        if (k == 0) {
            return chances;
        }
        if (Math.pow(actifs, k) <= 2_000_000) {
            exactes(poids, k, new boolean[n], 1.0, chances);
            return chances;
        }
        RandomGenerator hasard = RandomGenerator.of("L64X128MixRandom");
        int essais = 400_000;
        boolean[] pris = new boolean[n];
        for (int e = 0; e < essais; e++) {
            java.util.Arrays.fill(pris, false);
            double total = 0;
            for (double p : poids) {
                total += p;
            }
            for (int t = 0; t < k; t++) {
                double r = hasard.nextDouble() * total;
                int choisi = -1;
                for (int i = 0; i < n; i++) {
                    if (pris[i] || poids[i] <= 0) {
                        continue;
                    }
                    choisi = i;
                    r -= poids[i];
                    if (r < 0) {
                        break;
                    }
                }
                pris[choisi] = true;
                total -= poids[choisi];
                chances[choisi] += 1.0 / essais;
            }
        }
        return chances;
    }

    private static void exactes(double[] poids, int reste, boolean[] pris, double proba, double[] chances) {
        double total = 0;
        for (int i = 0; i < poids.length; i++) {
            if (!pris[i]) {
                total += poids[i];
            }
        }
        if (total <= 0) {
            return;
        }
        for (int i = 0; i < poids.length; i++) {
            if (pris[i] || poids[i] <= 0) {
                continue;
            }
            double p = proba * poids[i] / total;
            chances[i] += p;
            if (reste > 1) {
                pris[i] = true;
                exactes(poids, reste - 1, pris, p, chances);
                pris[i] = false;
            }
        }
    }
}
