package org.Cry_Legende.sHCargaison;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

import java.util.Locale;

/**
 * Les placeholders de SHCargaison (liste en tête de config.yml). Lus depuis n'importe quel fil : ils ne lisent que
 * l'instantané du moteur, refait à chaque changement, et les fiches des joueurs.
 */
final class Expansion extends PlaceholderExpansion {

    private final SHCargaison plugin;

    Expansion(SHCargaison plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "shcargaison";
    }

    @Override
    public String getAuthor() {
        return "Cry_Legende";
    }

    @Override
    public String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer joueur, String params) {
        Moteur moteur = plugin.moteur();
        Moteur.Instantane e = moteur == null ? Moteur.Instantane.VIDE : moteur.instantane();
        String p = params.toLowerCase(Locale.ROOT);
        long maintenant = System.currentTimeMillis();
        switch (p) {
            case "actif":
                return e.actif() ? "oui" : "non";
            case "nom":
                return e.nom();
            case "vague":
                return Integer.toString(e.vague());
            case "vagues":
                return Integer.toString(e.vagues());
            case "restantes":
                return Integer.toString(e.restantes());
            case "au_sol":
                return Integer.toString(e.auSol());
            case "temps":
                return e.actif() ? Duree.chrono(e.finMs() - maintenant) : "";
            case "progression":
                return !e.actif() || e.total() == 0 ? "0" : Integer.toString(Math.round(100f * e.restantes() / e.total()));
            case "lanceur":
                return e.lanceur();
            case "barre":
                return barre(e, joueur, maintenant);
            case "joueur_caisses":
                return joueur == null || moteur == null ? "0" : Integer.toString(moteur.caissesDe(joueur.getUniqueId()));
            default:
                break;
        }
        if (p.startsWith("top_")) {
            try {
                int rang = Integer.parseInt(p.substring(4));
                if (rang < 1 || rang > e.podium().size()) {
                    return "";
                }
                Evenement.Compte c = e.podium().get(rang - 1);
                return plugin.textes().texte("placeholders.top", "joueur", c.nom, "caisses", Integer.toString(c.caisses));
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        if (joueur == null) {
            return null;
        }
        Joueurs.Fiche f = plugin.joueurs().fiche(joueur.getUniqueId());
        return switch (p) {
            case "total" -> Integer.toString(f.total());
            case "rares" -> Integer.toString(f.rares());
            case "meilleure" -> Integer.toString(f.meilleure());
            case "victoires" -> Integer.toString(f.victoires());
            case "participations" -> Integer.toString(f.participations());
            default -> null;
        };
    }

    private String barre(Moteur.Instantane e, OfflinePlayer joueur, long maintenant) {
        if (!e.actif()) {
            return "";
        }
        Textes t = plugin.textes();
        Moteur moteur = plugin.moteur();
        String mes = joueur == null || moteur == null ? "0" : Integer.toString(moteur.caissesDe(joueur.getUniqueId()));
        if (e.pause()) {
            return t.texte("barre.pause", "nom", e.nom(), "suivante", Integer.toString(e.vague() + 1), "vagues", Integer.toString(e.vagues()),
                    "temps", Duree.chrono(e.finMs() - maintenant), "mes", mes, "lanceur", e.lanceur());
        }
        // dans l'arène : ce qu'il y a à prendre ; ailleurs : l'invitation à venir
        boolean ici = joueur != null && moteur != null && moteur.estDansArene(joueur.getUniqueId());
        String cle = !ici ? "barre.dehors" : e.largageMs() > 0 ? "barre.arene-largage" : "barre.arene";
        return t.texte(cle, "nom", e.nom(), "restantes", Integer.toString(e.restantes()), "au-sol", Integer.toString(e.auSol()),
                "temps", Duree.chrono(e.finMs() - maintenant), "largage", Duree.chrono(e.largageMs() - maintenant), "vague",
                Integer.toString(e.vague()), "vagues", Integer.toString(e.vagues()), "mes", mes, "lanceur", e.lanceur());
    }
}
