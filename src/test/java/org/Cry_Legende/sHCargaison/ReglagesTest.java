package org.Cry_Legende.sHCargaison;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReglagesTest {

    private static YamlConfiguration jar(String nom) {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                Objects.requireNonNull(ReglagesTest.class.getClassLoader().getResourceAsStream(nom)), StandardCharsets.UTF_8));
    }

    private static Reglages lire(String yaml) throws Exception {
        YamlConfiguration f = new YamlConfiguration();
        f.loadFromString(yaml);
        return Reglages.lire(f, jar("config.yml"));
    }

    @Test
    void laConfigDuJarSeLit() {
        Reglages r = Reglages.lire(new YamlConfiguration(), jar("config.yml"));
        assertEquals("arene", r.monde());
        assertEquals(3, r.types().size());
        Reglages.Type double_ = r.type("double");
        assertEquals(2, double_.vagues());
        assertEquals(1200, double_.pause());
        assertEquals(6000, double_.duree());
        assertEquals(240, double_.entreLargages());
        assertEquals(60, double_.relance());
        assertEquals(600, double_.margeFin());
        assertEquals(10, double_.parJoueurMin(), 1e-9);
        assertEquals(12, double_.parJoueurMax(), 1e-9);
        assertEquals(40, double_.caissesMin());
        assertEquals(600, double_.caissesMax());
        assertEquals(2, double_.premierLargage(), 1e-9);
        assertEquals(2, r.sortes().size());
        assertEquals("ordinaire", r.sortes().get(0).id());
        assertEquals(1.25f, r.sortes().get(0).taille(), 1e-6);
        assertEquals(null, r.sortes().get(0).lueur());
        assertEquals(60, r.sortes().get(1).ouverture());
        assertTrue(r.sortes().get(1).faisceau());
        assertEquals(1.5f, r.sortes().get(1).taille(), 1e-6);
        assertEquals(0xC77DFF, r.sortes().get(1).lueur().asRGB());
        assertEquals(0xFFD84A, r.lueurRevelation().asRGB());
        assertEquals(12, r.ouverture().toleranceMaintien());
        assertEquals(".", r.ouverture().prefixeBedrock());
        assertEquals(96, r.ecran().distance(), 1e-9);
        assertEquals(160, r.ecran().distanceRevelation(), 1e-9);
        assertEquals(2, r.chute().presDesJoueurs(), 1e-9);
        assertEquals(50, r.chute().duree());
        assertEquals(5, r.statue().tempo());
        assertEquals("minecraft:purple_stained_glass", r.faisceauRare().bloc());
        assertEquals("mini", r.fusees().get("mini").type());
        assertTrue(r.chute().parachute().stream().anyMatch(Reglages.Partie::lanceur));
    }

    @Test
    void lesMessagesDuJarOntToutesLesCles() {
        YamlConfiguration m = jar("messages.yml");
        for (String cle : new String[] {"debut.serveur", "debut.joueur", "titre.debut.titre", "titre.vague.sous-titre", "vague-finie",
                "revelation", "arret", "fin.tous", "fin.podium-1", "fin.podium-2", "fin.podium-3", "fin.aucun", "fin.perso", "fin.meilleur",
                "fin.premier", "fin.suffixe", "fin.gains", "fin.gains-entre", "caisse.titre", "caisse.puce", "caisse.delai", "caisse.prise", "caisse.une-seule",
                "caisse.attente", "caisse.prete", "caisse.barre-pleine", "caisse.barre-vide", "rare.ouverture", "rare.ouverture-bedrock",
                "rare.barre-pleine", "rare.barre-vide", "rare.maintenir", "rare.reussie", "rare.lachee", "rare.loin", "rare.coup",
                "statue.titre", "barre.dehors", "barre.arene", "barre.arene-largage", "barre.pause",
                "placeholders.top", "commande.en-cours", "commande.pause", "commande.prochaine", "commande.stats", "commande.stats-aucune",
                "fusee.objet.nom", "fusee.lancee", "fusee.en-cours", "fusee.joueurs", "fusee.delai", "fusee.refus", "fusee.permission",
                "fusee.recue", "fusee.recues", "editeur.entree", "editeur.sortie", "editeur.ajoute", "editeur.retire", "editeur.deja",
                "editeur.aide", "editeur.mauvais-monde", "editeur.numero", "editeur.outil.nom", "admin.usage", "admin.inconnue",
                "admin.start", "admin.attente", "admin.deja-attente", "admin.monde-absent", "admin.sans-emplacement", "admin.pas-assez",
                "admin.stop", "admin.rien", "admin.type-inconnu", "admin.caisse-inconnue", "admin.fusee-inconnue", "admin.sans-fusee",
                "admin.hors-ligne", "admin.fusee-donnee", "admin.statue", "admin.joueur-seulement", "admin.arrete", "admin.arrete-raison",
                "admin.theme-actif", "admin.theme-aucun", "admin.theme-autre", "admin.theme-etat", "admin.theme-liste", "admin.theme-vide",
                "admin.theme-inconnu", "admin.info-theme", "admin.reload-ok", "admin.reload-erreur", "admin.ecriture", "admin.info", "admin.info-calme", "admin.info-sans-statue",
                "admin.info-cout", "admin.info-erreurs", "admin.lots-titre", "admin.lots-ligne", "admin.lots-ligne-hors", "mots.caisse",
                "mots.caisses", "mots.joueur", "mots.joueurs", "caisse.source-lanceur"}) {
            assertTrue(m.contains(cle), "messages.yml : « " + cle + " » manque");
        }
        for (String liste : new String[] {"etiquette.ordinaire", "etiquette.rare", "etiquette.ouverture", "etiquette.ordinaire-lanceur",
                "etiquette.rare-lanceur", "fusee.objet.lore", "editeur.outil.lore"}) {
            assertTrue(m.isList(liste), "messages.yml : « " + liste + " » doit être une liste");
        }
    }

    @Test
    void lesErreursCitentLaCle() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> lire("""
                types:
                  cargaison:
                    nom: "Cargaison"
                    vagues: 1
                    pause: 60s
                    duree: 1m
                    marge-fin: 2m
                    joueurs-minimum: 1
                    titre: true
                """));
        assertTrue(e.getMessage().contains("types.cargaison.marge-fin"), e.getMessage());
        e = assertThrows(IllegalArgumentException.class, () -> lire("""
                types:
                  cargaison:
                    nom: "Cargaison"
                    caisses-par-joueur-min: 12
                    caisses-par-joueur-max: 10
                """));
        assertTrue(e.getMessage().contains("caisses-par-joueur-max"), e.getMessage());
        e = assertThrows(IllegalArgumentException.class, () -> lire("""
                revelation:
                  lueur: "jaune"
                """));
        assertTrue(e.getMessage().contains("revelation.lueur"), e.getMessage());
        e = assertThrows(IllegalArgumentException.class, () -> lire("""
                chute:
                  duree: 4s
                """));
        assertTrue(e.getMessage().contains("chute.duree"), e.getMessage());
        e = assertThrows(IllegalArgumentException.class, () -> lire("""
                caisses:
                  ordinaire:
                    part: 100
                    nom: "Cargaison"
                    lots-par-caisse: 4
                    ouverture: 0s
                    faisceau: false
                    modele:
                      - objet: CHEST
                    lots:
                      titre:
                        poids: 1
                        sinon: absent
                """));
        assertTrue(e.getMessage().contains("sinon"), e.getMessage());
        e = assertThrows(IllegalArgumentException.class, () -> lire("""
                fusees:
                  grosse:
                    type: geante
                    objet: FIREWORK_ROCKET
                    brille: true
                    joueurs-minimum: 1
                    delai: 1m
                """));
        assertTrue(e.getMessage().contains("fusees.grosse.type"), e.getMessage());
    }

    @Test
    void unLotSeLitEnEntier() throws Exception {
        Reglages r = lire("""
                caisses:
                  ordinaire:
                    part: 100
                    nom: "Cargaison"
                    lots-par-caisse: 2
                    ouverture: 0s
                    faisceau: false
                    modele:
                      - objet: CHEST
                    lots:
                      noel:
                        poids: 12.5
                        ligne: "&b+5 Flocons"
                        commandes:
                          - "/shchristmaspresents flocons {joueur} 5 cargaison"
                        objets:
                          - "SNOWBALL 16"
                        du: "2026-12-01"
                        au: "2027-01-04"
                """);
        Lot l = r.sorte("ordinaire").lots().get(0);
        assertEquals(12.5, l.poids(), 1e-9);
        assertEquals("shchristmaspresents flocons {joueur} 5 cargaison", l.commandes().get(0));
        assertEquals(16, l.objets().get(0).nombre());
        assertEquals(java.time.LocalDate.of(2027, 1, 4), l.au());
    }

    /** « Vide : rien », même pour un type ou un lot qui porte le nom d'un exemple du jar. */
    @Test
    void uneOptionLaisseeVideNeReprendPasLExempleDuJar() throws Exception {
        Reglages r = lire("""
                types:
                  cargaison:
                    nom: "Cargaison"
                    meilleur-collecteur:
                  mini:
                    nom: "Mini Cargaison"
                caisses:
                  ordinaire:
                    part: 100
                    nom: "Cargaison"
                    lots-par-caisse: 1
                    ouverture: 0s
                    faisceau: false
                    modele:
                      - objet: CHEST
                    lots:
                      niveaux:
                        poids: 1
                        objets:
                          - "DIRT 1"
                """);
        assertTrue(r.type("cargaison").meilleurCollecteur().isEmpty());
        // ce que le type ne dit pas du tout reste celui du jar
        assertEquals(6000, r.type("cargaison").duree());
        Lot l = r.sorte("ordinaire").lots().get(0);
        assertTrue(l.commandes().isEmpty(), "pas les niveaux d'expérience du jar en plus");
        assertEquals("", l.ligne());
        assertEquals(null, l.somme());
    }

    @Test
    void lesThemesNeViennentQueDuFichierDuServeur() throws Exception {
        assertTrue(Reglages.lire(new YamlConfiguration(), jar("config.yml")).themes().isEmpty(), "celui du jar n'est qu'un exemple");
        assertEquals(60, Reglages.lire(new YamlConfiguration(), jar("config.yml")).delaiSomme());
        Reglages r = lire("""
                themes:
                  Noel:
                    ordinaire:
                      - tete: http://textures.minecraft.net/texture/aa
                        transformation: NONE
                        taille: 1.5
                      - bloc: red_wool
                  vide:
                    rare: []
                """);
        assertEquals(java.util.List.of("Noel", "vide"), java.util.List.copyOf(r.themes().keySet()));
        Reglages.Theme noel = r.theme("noel");
        assertEquals("Noel", noel.id());
        assertEquals(2, noel.modeles().get("ordinaire").size());
        assertEquals(1.5f, noel.modeles().get("ordinaire").get(0).tx(), 1e-6);
        assertEquals(null, noel.modeles().get("rare"), "une sorte sans modèle garde son allure");
        assertTrue(r.theme("vide").modeles().isEmpty());
        assertEquals(null, r.theme("paques"));
        // rien d'autre n'a changé : la caisse normale garde son modèle
        assertEquals(2, r.sortes().get(0).modele().size());
    }

    @Test
    void unThemeFauxEstNomme() throws Exception {
        assertTrue(assertThrows(IllegalArgumentException.class, () -> lire("themes:\n  aucun:\n    rare: []\n")).getMessage().contains("themes.aucun"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> lire("themes:\n  noel:\n    rare:\n      - taille: 2\n")).getMessage()
                .contains("themes.noel.rare[1]"));
        java.util.List<String> dits = new java.util.ArrayList<>();
        YamlConfiguration f = new YamlConfiguration();
        f.loadFromString("themes:\n  noel:\n    geante:\n      - bloc: red_wool\n");
        Reglages r = Reglages.lire(f, jar("config.yml"), dits::add);
        assertTrue(r.theme("noel").modeles().isEmpty());
        assertEquals(1, dits.size());
        assertTrue(dits.get(0).contains("themes.noel.geante"));
    }

    @Test
    void unLotDitCeQuIlAjoute() throws Exception {
        String lot = "caisses:\n  c:\n    part: 100\n    nom: C\n    lots-par-caisse: 1\n    ouverture: 0s\n    faisceau: false\n    modele:\n      - bloc: stone\n    lots:\n      a:\n        poids: 1\n";
        Lot a = lire(lot + "        ligne: \"&b+1 Chèque de &f2 500 SHCoins\"\n        total: \"&a+{2500} SHCoins\"\n        monnaie: true\n").sortes().get(0).lots().get(0);
        assertEquals(2500, a.somme().nombre());
        assertTrue(a.somme().monnaie());
        assertEquals("&b+1 Chèque de &f2 500 SHCoins", a.ligne());
        assertEquals("&f+1 Seau de lave", lire(lot + "        ligne: \"&f+1 Seau{x} de lave\"\n").sortes().get(0).lots().get(0).ligne());
        assertEquals(null, lire(lot).sortes().get(0).lots().get(0).somme());
        assertTrue(assertThrows(IllegalArgumentException.class, () -> lire(lot + "        total: \"&a+2500 SHCoins\"\n")).getMessage()
                .contains("caisses.c.lots.a.total"));
    }
}
