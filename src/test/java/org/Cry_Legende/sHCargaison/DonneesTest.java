package org.Cry_Legende.sHCargaison;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Durées, emplacements (dont la reprise de CrazyEnvoys) et statistiques (dont la reprise de SHDataPlaceholders). */
class DonneesTest {

    @Test
    void durees() {
        assertEquals(300_000, Duree.millis("5m", "k"));
        assertEquals(90_000, Duree.millis("1m30s", "k"));
        assertEquals(2_500, Duree.millis("2.5s", "k"));
        assertEquals(250, Duree.millis("250ms", "k"));
        assertEquals(3_000, Duree.millis(3, "k"));
        assertEquals(50, Duree.ticks("2.5s", "k"));
        assertEquals(5, Duree.ticks("250ms", "k"));
        assertThrows(IllegalArgumentException.class, () -> Duree.millis("cinq minutes", "k"));
        assertThrows(IllegalArgumentException.class, () -> Duree.millis("5x", "k"));
        assertEquals("2:14", Duree.chrono(134_000));
        assertEquals("0:00", Duree.chrono(-5));
        assertEquals("1 min 30 s", Duree.phrase(90_000));
        assertEquals("5 min", Duree.phrase(300_000));
        assertEquals("45 s", Duree.phrase(44_200));
    }

    @Test
    void repriseDesEmplacementsDeCrazyEnvoys() {
        String users = """
                Next-Envoy: 1795887000041
                Center: World:arene, X:-24, Y:76, Z:117
                Locations:
                  Spawns:
                  - World:arene, X:-41, Y:71, Z:113
                  - World:arene, X:-40, Y:71, Z:130
                  - World:spawn, X:1, Y:2, Z:3
                  - World:arene, X:-41, Y:71, Z:113
                Autre: rien
                """;
        List<Emplacements.Place> p = Emplacements.depuisCrazyEnvoys(users, "arene");
        assertEquals(List.of(new Emplacements.Place(-41, 71, 113), new Emplacements.Place(-40, 71, 130)), p);
    }

    @Test
    void emplacementsAllerRetour() throws Exception {
        Emplacements e = new Emplacements(List.of(new Emplacements.Place(1, 70, -3)), new Emplacements.Statue(-24.5, 76, 117.5, 90));
        e.ajouter(new Emplacements.Place(5, 71, 8));
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(e.ecrire());
        Emplacements relu = Emplacements.lire(y);
        assertEquals(e.places(), relu.places());
        assertEquals(e.statue(), relu.statue());
        Emplacements vide = new Emplacements(List.of(), null);
        y = new YamlConfiguration();
        y.loadFromString(vide.ecrire());
        assertEquals(0, Emplacements.lire(y).nombre());
        assertNull(Emplacements.lire(y).statue());
    }

    @Test
    void repriseDuCompteurDeSHDataPlaceholders() {
        assertEquals(7, Joueurs.caissesDepuisCompteur("{\n  \"cargaison\": 28\n}"));
        assertEquals(2184, Joueurs.caissesDepuisCompteur("{\"lb_vert\": 2, \"cargaison\": 8735}"));
        assertEquals(-1, Joueurs.caissesDepuisCompteur("{\"lb_vert\": 2}"));
        assertEquals(0, Joueurs.caissesDepuisCompteur("{\"cargaison\": 0}"));
    }

    @Test
    void statistiquesAllerRetour() throws Exception {
        Joueurs j = new Joueurs();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        j.caisse(a, "Nina", false);
        j.caisse(a, "Nina", true);
        j.fin(a, "Nina", 2, true);
        j.caisse(b, "Kurai4", false);
        j.fin(b, "Kurai4", 1, false);
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(j.ecrire());
        Joueurs relu = Joueurs.lire(y);
        assertEquals(new Joueurs.Fiche("Nina", 2, 1, 2, 1, 1), relu.fiche(a));
        assertEquals(new Joueurs.Fiche("Kurai4", 1, 0, 1, 0, 1), relu.fiche(b));
        assertEquals(Joueurs.Fiche.VIDE, relu.fiche(UUID.randomUUID()));
    }

    @Test
    void recompensesEnAttenteEtHistoriqueAllerRetour() throws Exception {
        Joueurs j = new Joueurs();
        UUID a = UUID.randomUUID();
        j.historique = false;
        j.caisse(a, "Nina", false);
        // l'historique s'ajoute à ce qu'il a déjà ouvert
        j.ajouterHistorique(a, 40);
        j.ajouterAttente(a, new Joueurs.Attente("Double Cargaison", "37 caisses", List.of("shcrates givekey Nina ordinaire 1 physical",
                "say \"quote\" et \\ barre")));
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(j.ecrire());
        Joueurs relu = Joueurs.lire(y);
        assertEquals(41, relu.fiche(a).total());
        assertEquals(false, relu.historique);
        assertEquals(true, relu.aEnAttente(a));
        List<Joueurs.Attente> l = relu.prendreAttente(a);
        assertEquals(1, l.size());
        assertEquals("Double Cargaison", l.get(0).evenement());
        assertEquals("37 caisses", l.get(0).caisses());
        assertEquals(List.of("shcrates givekey Nina ordinaire 1 physical", "say \"quote\" et \\ barre"), l.get(0).commandes());
        assertEquals(false, relu.aEnAttente(a));
        assertEquals(List.of(), relu.prendreAttente(a));
        // un fichier d'avant (sans la clé) : l'historique est déjà repris
        YamlConfiguration ancien = new YamlConfiguration();
        ancien.loadFromString("joueurs: {}\n");
        assertEquals(true, Joueurs.lire(ancien).historique);
    }
}
