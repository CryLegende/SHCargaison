package org.Cry_Legende.sHCargaison;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * joueurs.yml : les statistiques de chaque joueur. Lisible depuis n'importe quel fil (PlaceholderAPI) : chaque joueur a une
 * fiche immuable, remplacée d'un coup.
 */
final class Joueurs {

    /**
     * @param total          caisses ouvertes depuis le début
     * @param rares          caisses rares ouvertes
     * @param meilleure      record de caisses en une Cargaison
     * @param victoires      Cargaisons finies premier
     * @param participations Cargaisons où il a ouvert au moins une caisse
     */
    record Fiche(String nom, int total, int rares, int meilleure, int victoires, int participations) {
        static final Fiche VIDE = new Fiche("", 0, 0, 0, 0, 0);
    }

    /**
     * Une récompense de meilleur collecteur gagnée par un joueur parti avant la fin : elle part à sa prochaine connexion.
     *
     * @param evenement le nom de la Cargaison (fin.meilleur)
     * @param caisses   ses caisses, déjà écrites (« 37 caisses »)
     * @param commandes les commandes, pseudo déjà mis
     */
    record Attente(String evenement, String caisses, List<String> commandes) {
    }

    private final Map<UUID, Fiche> fiches = new ConcurrentHashMap<>();
    private final Map<UUID, List<Attente>> attentes = new ConcurrentHashMap<>();

    Fiche fiche(UUID id) {
        Fiche f = fiches.get(id);
        return f == null ? Fiche.VIDE : f;
    }

    void ajouterAttente(UUID id, Attente a) {
        attentes.compute(id, (k, l) -> {
            List<Attente> n = l == null ? new ArrayList<>() : new ArrayList<>(l);
            n.add(a);
            return List.copyOf(n);
        });
    }

    boolean aEnAttente(UUID id) {
        return attentes.containsKey(id);
    }

    /** Ses récompenses en attente, retirées de la liste ; vide s'il n'en a pas. */
    List<Attente> prendreAttente(UUID id) {
        List<Attente> l = attentes.remove(id);
        return l == null ? List.of() : l;
    }

    int nombre() {
        return fiches.size();
    }

    /** Une caisse ouverte. */
    void caisse(UUID id, String nom, boolean rare) {
        fiches.compute(id, (k, f) -> {
            Fiche a = f == null ? Fiche.VIDE : f;
            return new Fiche(nom, a.total() + 1, a.rares() + (rare ? 1 : 0), a.meilleure(), a.victoires(), a.participations());
        });
    }

    /** La fin d'une Cargaison pour un joueur qui y a ouvert « caisses » caisses. */
    void fin(UUID id, String nom, int caisses, boolean premier) {
        fiches.compute(id, (k, f) -> {
            Fiche a = f == null ? Fiche.VIDE : f;
            return new Fiche(nom, a.total(), a.rares(), Math.max(a.meilleure(), caisses), a.victoires() + (premier ? 1 : 0),
                    a.participations() + 1);
        });
    }

    void poser(UUID id, Fiche f) {
        fiches.put(id, f);
    }

    static Joueurs lire(YamlConfiguration f) {
        Joueurs j = new Joueurs();
        ConfigurationSection a = f.getConfigurationSection("en-attente");
        if (a != null) {
            for (String cle : a.getKeys(false)) {
                try {
                    UUID id = UUID.fromString(cle);
                    for (Map<?, ?> m : a.getMapList(cle)) {
                        List<String> cmds = new ArrayList<>();
                        if (m.get("commandes") instanceof List<?> l) {
                            for (Object o : l) {
                                cmds.add(String.valueOf(o));
                            }
                        }
                        j.ajouterAttente(id, new Attente(String.valueOf(m.get("evenement")), String.valueOf(m.get("caisses")), List.copyOf(cmds)));
                    }
                } catch (IllegalArgumentException e) {
                    // clé qui n'est pas un UUID : ignorée
                }
            }
        }
        ConfigurationSection s = f.getConfigurationSection("joueurs");
        if (s == null) {
            return j;
        }
        for (String cle : s.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(cle);
            } catch (IllegalArgumentException e) {
                continue;
            }
            ConfigurationSection c = s.getConfigurationSection(cle);
            if (c == null) {
                continue;
            }
            j.fiches.put(id, new Fiche(c.getString("nom", ""), c.getInt("total"), c.getInt("rares"), c.getInt("meilleure"),
                    c.getInt("victoires"), c.getInt("participations")));
        }
        return j;
    }

    /** Le contenu de joueurs.yml, les plus gros collecteurs d'abord. */
    String ecrire() {
        List<Map.Entry<UUID, Fiche>> liste = new ArrayList<>(fiches.entrySet());
        liste.sort(Comparator.comparingInt((Map.Entry<UUID, Fiche> e) -> e.getValue().total()).reversed());
        StringBuilder sb = new StringBuilder(64 + liste.size() * 120);
        sb.append("# Statistiques de la Cargaison par joueur, écrites par le plugin.\n");
        if (!attentes.isEmpty()) {
            // les récompenses de meilleur collecteur de joueurs partis avant la fin, données à leur prochaine connexion
            sb.append("en-attente:\n");
            for (Map.Entry<UUID, List<Attente>> e : attentes.entrySet()) {
                sb.append("  ").append(e.getKey()).append(":\n");
                for (Attente a : e.getValue()) {
                    sb.append("    - evenement: ").append(guillemets(a.evenement())).append('\n');
                    sb.append("      caisses: ").append(guillemets(a.caisses())).append('\n');
                    sb.append("      commandes:\n");
                    for (String c : a.commandes()) {
                        sb.append("        - ").append(guillemets(c)).append('\n');
                    }
                }
            }
        }
        if (liste.isEmpty()) {
            sb.append("joueurs: {}\n");
            return sb.toString();
        }
        sb.append("joueurs:\n");
        for (Map.Entry<UUID, Fiche> e : liste) {
            Fiche f = e.getValue();
            sb.append("  ").append(e.getKey()).append(":\n");
            sb.append("    nom: \"").append(f.nom().replace("\"", "")).append("\"\n");
            sb.append("    total: ").append(f.total()).append('\n');
            sb.append("    rares: ").append(f.rares()).append('\n');
            sb.append("    meilleure: ").append(f.meilleure()).append('\n');
            sb.append("    victoires: ").append(f.victoires()).append('\n');
            sb.append("    participations: ").append(f.participations()).append('\n');
        }
        return sb.toString();
    }

    /** Une chaîne YAML entre guillemets doubles, avec ses « \ » et « " » échappés. */
    private static String guillemets(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
