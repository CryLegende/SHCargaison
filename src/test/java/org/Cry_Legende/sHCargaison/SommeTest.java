package org.Cry_Legende.sHCargaison;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** La somme des gains d'un joueur à la fin d'une Cargaison. */
class SommeTest {

    /** La place de chaque texte, comme les lots de l'essai se suivent dans la config. */
    private static final java.util.Map<String, Integer> ORDRE = new java.util.HashMap<>();

    private static Lot lot(int rang, String ligne, String total, boolean monnaie) {
        Somme.Part part = Somme.part(ligne, total, monnaie);
        if (part != null) {
            ORDRE.merge(part.texte(), rang, Math::min);
        }
        return new Lot("l" + rang, 1, Somme.ligne(ligne), List.of(), List.of(), "", "", null, null, rang, part);
    }

    private static void ajouter(Somme s, Lot l, int fois) {
        for (int i = 0; i < fois; i++) {
            s.ajouter(l, 0);
        }
    }

    @Test
    void lesChequesDeToutesTaillesFontUneMonnaie() {
        Somme s = new Somme();
        assertTrue(s.vide());
        ajouter(s, lot(4, "&f+32 Blocs d'herbe", "", false), 3);
        ajouter(s, lot(2, "&b+1 Chèque de &f2 500 SHCoins", "&a+{2500} SHCoins &7en chèques", true), 3);
        ajouter(s, lot(3, "&b+1 Chèque de &f1 000 SHCoins", "&a+{1000} SHCoins &7en chèques", true), 34);
        ajouter(s, lot(8, "&f+1 Spawner{s} à Zombie", "&f+{1} Spawner{s}", false), 1);
        assertEquals(List.of("- &a+41 500 SHCoins &7en chèques", "- &f+1 Spawner&8, &f+96 Blocs d'herbe"), s.lignes("- ", "&8, ", 320, ORDRE));
        ajouter(s, lot(9, "&f+1 Spawner{s} à Vache", "&f+{1} Spawner{s}", false), 1);
        assertEquals("- &f+2 Spawners&8, &f+96 Blocs d'herbe", s.lignes("- ", "&8, ", 320, ORDRE).get(1));
    }

    @Test
    void lePlurielNeVientQuALaDeuxieme() {
        Lot seau = lot(1, "&f+1 Seau{x} de lave", "", false);
        assertEquals("&f+1 Seau de lave", seau.ligne());
        Somme s = new Somme();
        ajouter(s, seau, 1);
        assertEquals(List.of("&f+1 Seau de lave"), s.lignes("", ", ", 320, ORDRE));
        ajouter(s, seau, 1);
        assertEquals(List.of("&f+2 Seaux de lave"), s.lignes("", ", ", 320, ORDRE));
        Lot cheval = lot(2, "", "&f+{1} Chev{al|aux}", false);
        s = new Somme();
        ajouter(s, cheval, 1);
        assertEquals("&f+1 Cheval", s.lignes("", ", ", 320, ORDRE).get(0));
        ajouter(s, cheval, 1);
        assertEquals("&f+2 Chevaux", s.lignes("", ", ", 320, ORDRE).get(0));
        assertEquals("&b+5 Clés", Somme.ligne("&b+5 Clé{s}"));
    }

    @Test
    void unTitreSeMontreUneFoisTelQuel() {
        Somme s = new Somme();
        ajouter(s, lot(1, "&eTitre &f[&9En&7voy&f] &7(/titre)", "", false), 2);
        assertEquals(List.of("&eTitre &f[&9En&7voy&f] &7(/titre)"), s.lignes("", ", ", 320, ORDRE));
    }

    @Test
    void unGainMesureNeCompteQueCeQuiAMonte() {
        Lot flocons = lot(1, "", "&b+{%points%} Flocons ❄", true);
        assertEquals("%points%", flocons.somme().mesure());
        Somme s = new Somme();
        s.ajouter(flocons, 0);
        s.ajouter(flocons, -3);
        assertTrue(s.vide(), "un plafond atteint n'ajoute rien");
        s.ajouter(flocons, 5);
        s.ajouter(flocons, 10);
        assertEquals(List.of("&b+15 Flocons ❄"), s.lignes("", ", ", 320, ORDRE));
    }

    @Test
    void unLotSansTexteNEstPasDansLaSomme() {
        assertNull(Somme.part("", "", false));
        Somme s = new Somme();
        s.ajouter(lot(1, "", "", false), 0);
        assertTrue(s.vide());
    }

    @Test
    void unTotalSansNombreEstRefuse() {
        assertThrows(IllegalArgumentException.class, () -> Somme.part("", "&a+2500 SHCoins", true));
        assertThrows(IllegalArgumentException.class, () -> Somme.part("", "&a+{1} ou {2}", true));
        assertThrows(IllegalArgumentException.class, () -> Somme.part("", "&a+{1} {%x%}", true));
    }

    @Test
    void lesObjetsSeSuiventSansDepasserLaLargeur() {
        Somme s = new Somme();
        String[] noms = {"Blocs d'herbe", "Pierre", "Bûches de chêne", "Steaks", "Charbon", "Blocs de diamant", "Obsidiennes"};
        for (int i = 0; i < noms.length; i++) {
            ajouter(s, lot(i, "&f+32 " + noms[i], "", false), i + 1);
        }
        List<String> lignes = s.lignes("&8 • ", "&8, ", 320, ORDRE);
        assertTrue(lignes.size() > 1 && lignes.size() < noms.length, lignes.toString());
        for (String l : lignes) {
            assertTrue(Largeur.de(l) <= 320, l + " : " + Largeur.de(l));
        }
        assertEquals(String.join("", noms), String.join("", lignes).replaceAll("&8 • ", "").replaceAll("(&8, )?&f\\+[\\d ]+ ", ""));
    }

    @Test
    void lesNombresSeLisent() {
        assertEquals("41 500", Somme.nombre(41_500));
        assertEquals("999", Somme.nombre(999));
        assertEquals("123 456 789", Somme.nombre(123_456_789));
        assertEquals(30_000, Somme.part("&f+10 000 Trucs", "", false).nombre() * 3);
    }

    @Test
    void laLargeurSuitLaPoliceDuJeu() {
        assertEquals(6 * 3, Largeur.de("&aabc"));
        assertEquals((6 + 1) * 3, Largeur.de("&labc"));
        assertEquals((6 + 1) + 6, Largeur.de("&la&rb"));
        assertEquals(2 + 3 + 4, Largeur.de("&#FF00AAil "));
    }

    @Test
    void lOrdreVientDeLaConfigPasDesTirages() {
        Lot petit = lot(1, "", "&a+{100} SHCoins", true), xp = lot(2, "", "&a+{5} XP", true), gros = lot(9, "", "&a+{900} SHCoins", true);
        Reglages.Sorte sorte = new Reglages.Sorte("c", 100, "C", 1, 0, false, 1, null, List.of(), List.of(petit, xp, gros), java.util.Map.of());
        Somme s = new Somme();
        // seul le gros chèque est sorti, après l'XP : les SHCoins restent devant
        s.ajouter(xp, 0);
        s.ajouter(gros, 0);
        assertEquals(List.of("&a+900 SHCoins", "&a+5 XP"), s.lignes("", ", ", 320, Somme.ordre(List.of(sorte))));
    }
}
