package org.Cry_Legende.sHCargaison;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TirageTest {

    private static final LocalDate JOUR = LocalDate.of(2026, 11, 28);

    private static Lot lot(String id, double poids, int rang) {
        return new Lot(id, poids, "", List.of(), List.of(), "", "", null, null, rang, null);
    }

    private static Map<String, Lot> parId(List<Lot> lots) {
        Map<String, Lot> m = new LinkedHashMap<>();
        lots.forEach(l -> m.put(l.id(), l));
        return m;
    }

    @Test
    void unePlaceParLot_sansDoublon_etDansLOrdreDeLaConfig() {
        List<Lot> lots = List.of(lot("a", 5, 0), lot("b", 5, 1), lot("c", 5, 2), lot("d", 5, 3), lot("e", 5, 4));
        SplittableRandom r = new SplittableRandom(1);
        for (int i = 0; i < 2000; i++) {
            List<Lot> t = Tirage.tirer(lots, parId(lots), 4, JOUR, p -> false, r);
            assertEquals(4, t.size());
            Set<String> vus = new HashSet<>();
            int rang = -1;
            for (Lot l : t) {
                assertTrue(vus.add(l.id()), "un lot deux fois");
                assertTrue(l.rang() > rang, "pas dans l'ordre de la config");
                rang = l.rang();
            }
        }
    }

    @Test
    void lePoidsDecide_pasLeRangDansLeFichier() {
        // le lot rare est le dernier de la liste : sa chance ne dépend pas de sa place
        List<Lot> lots = List.of(lot("commun", 80, 0), lot("moyen", 15, 1), lot("rare", 5, 2));
        SplittableRandom r = new SplittableRandom(7);
        Map<String, Integer> n = new HashMap<>();
        int essais = 300_000;
        for (int i = 0; i < essais; i++) {
            for (Lot l : Tirage.tirer(lots, parId(lots), 1, JOUR, p -> false, r)) {
                n.merge(l.id(), 1, Integer::sum);
            }
        }
        assertEquals(0.80, n.get("commun") / (double) essais, 0.005);
        assertEquals(0.15, n.get("moyen") / (double) essais, 0.005);
        assertEquals(0.05, n.get("rare") / (double) essais, 0.003);
    }

    @Test
    void lesChancesCalculeesCorrespondentAuTirage() {
        List<Lot> lots = List.of(lot("a", 40, 0), lot("b", 20, 1), lot("c", 20, 2), lot("d", 10, 3), lot("e", 5, 4), lot("f", 5, 5));
        double[] chances = Tirage.chances(lots, 3, JOUR);
        double somme = 0;
        for (double c : chances) {
            somme += c;
        }
        assertEquals(3.0, somme, 1e-9, "trois lots par caisse en tout");
        SplittableRandom r = new SplittableRandom(3);
        int[] n = new int[lots.size()];
        int essais = 200_000;
        for (int i = 0; i < essais; i++) {
            for (Lot l : Tirage.tirer(lots, parId(lots), 3, JOUR, p -> false, r)) {
                n[l.rang()]++;
            }
        }
        for (int i = 0; i < lots.size(); i++) {
            assertEquals(chances[i], n[i] / (double) essais, 0.006, "lot " + lots.get(i).id());
        }
    }

    @Test
    void sinonRemplaceLeLotDejaObtenu() {
        Lot titre = new Lot("titre", 100, "Titre", List.of(), List.of(), "tag.envoy", "cle", null, null, 0, null);
        Lot cle = new Lot("cle", 0, "Clé", List.of(), List.of(), "", "", null, null, 1, null);
        List<Lot> lots = List.of(titre, cle);
        List<Lot> sans = Tirage.tirer(lots, parId(lots), 1, JOUR, p -> false, new SplittableRandom(1));
        assertEquals("titre", sans.get(0).id());
        List<Lot> avec = Tirage.tirer(lots, parId(lots), 1, JOUR, "tag.envoy"::equals, new SplittableRandom(1));
        assertEquals("cle", avec.get(0).id());
    }

    @Test
    void unLotDateNeSortQueDansSesDates() {
        Lot noel = new Lot("noel", 100, "", List.of(), List.of(), "", "", LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 4), 0, null);
        Lot autre = lot("autre", 1, 1);
        List<Lot> lots = List.of(noel, autre);
        for (int i = 0; i < 200; i++) {
            List<Lot> t = Tirage.tirer(lots, parId(lots), 1, JOUR, p -> false, new SplittableRandom(i));
            assertEquals("autre", t.get(0).id());
        }
        assertTrue(noel.disponible(LocalDate.of(2026, 12, 1)));
        assertTrue(noel.disponible(LocalDate.of(2027, 1, 4)));
        assertFalse(noel.disponible(LocalDate.of(2027, 1, 5)));
        double[] c = Tirage.chances(lots, 1, JOUR);
        assertEquals(0, c[0], 1e-12);
        assertEquals(1, c[1], 1e-12);
    }

    @Test
    void unRemplacantNeDonneJamaisDeuxFoisLeMemeLot() {
        // « titre » et « titre2 » se remplacent par « cle » pour qui a déjà le titre : une seule clé, même si « cle » sort aussi
        Lot titre = new Lot("titre", 10, "", List.of(), List.of(), "tag.envoy", "cle", null, null, 0, null);
        Lot titre2 = new Lot("titre2", 10, "", List.of(), List.of(), "tag.envoy", "cle", null, null, 1, null);
        Lot cle = lot("cle", 10, 2);
        List<Lot> lots = List.of(titre, titre2, cle);
        for (int i = 0; i < 300; i++) {
            List<Lot> t = Tirage.tirer(lots, parId(lots), 3, JOUR, "tag.envoy"::equals, new SplittableRandom(i));
            assertEquals(1, t.size(), "la clé une seule fois");
            assertEquals("cle", t.get(0).id());
        }
    }

    @Test
    void plusDeLotsDemandesQueDisponibles() {
        List<Lot> lots = List.of(lot("a", 1, 0), lot("b", 0, 1));
        List<Lot> t = Tirage.tirer(lots, parId(lots), 4, JOUR, p -> false, new SplittableRandom(1));
        assertEquals(1, t.size(), "un lot de poids 0 ne sort jamais");
    }
}
