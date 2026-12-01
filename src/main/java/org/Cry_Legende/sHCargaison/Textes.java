package org.Cry_Legende.sHCargaison;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Textes de messages.yml. Le fichier du jar sert de valeurs par défaut : une clé absente du fichier du serveur garde le
 * texte du jar, une valeur vide posée exprès reste muette. Codes &amp; et &amp;#rrggbb, \n pour un retour à la ligne,
 * [/commande] cliquable (avec le texte de survol de « survols »), placeholders de PlaceholderAPI pour le joueur qui lit.
 */
final class Textes {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .character('&').hexCharacter('#').hexColors().build();
    private static final Pattern COMMANDE = Pattern.compile("\\[(/[^\\[\\]]+)]");

    private final YamlConfiguration fichier;
    private final Map<String, String> survols = new HashMap<>();
    private final String survolDefaut;
    private final boolean papi;
    /** Durées des titres (titrePourTous, titre). */
    private final Title.Times temps;
    /** Envoie un même message à tous les joueurs d'un coup (le moteur), ou null : un par un. */
    private java.util.function.Consumer<Component> diffuseur;

    Textes(YamlConfiguration fichier, boolean papi) {
        this(fichier, papi, new Reglages.Titres(250, 2500, 600));
    }

    /** « titres » : les durées des titres (config.yml, affichage.titres). */
    Textes(YamlConfiguration fichier, boolean papi, Reglages.Titres titres) {
        this.fichier = fichier;
        this.papi = papi;
        this.temps = Title.Times.times(Duration.ofMillis(titres.apparition()), Duration.ofMillis(titres.maintien()),
                Duration.ofMillis(titres.disparition()));
        ConfigurationSection s = fichier.getConfigurationSection("survols");
        if (s != null) {
            for (String commande : s.getKeys(false)) {
                survols.put(commande.toLowerCase(Locale.ROOT).trim(), s.getString(commande, ""));
            }
        }
        // les clés d'une section du jar ne sont pas reprises par getConfigurationSection quand le serveur a la sienne
        String d = fichier.getString("survol-commande");
        this.survolDefaut = d == null ? "" : d;
    }

    void diffuseur(java.util.function.Consumer<Component> d) {
        this.diffuseur = d;
    }

    /** Le texte de « cle » avec ses remplacements {nom}, sans couleur appliquée ; vide si absent. */
    String texte(String cle, String... remplacements) {
        String texte = fichier.getString(cle);
        if (texte == null) {
            return "";
        }
        return remplacer(texte, remplacements);
    }

    /** Les lignes d'une liste (une étiquette de caisse), chacune avec ses remplacements. */
    List<String> lignes(String cle, String... remplacements) {
        List<String> out = new ArrayList<>();
        if (fichier.isList(cle)) {
            for (String l : fichier.getStringList(cle)) {
                out.add(remplacer(l, remplacements));
            }
        } else {
            String t = fichier.getString(cle);
            if (t != null && !t.isEmpty()) {
                for (String l : t.replace("\\n", "\n").split("\n")) {
                    out.add(remplacer(l, remplacements));
                }
            }
        }
        return out;
    }

    /** « 1 caisse », « 14 caisses » : le nombre et son mot (mots.caisse / mots.caisses de messages.yml). */
    String caisses(int n) {
        return n + " " + texte(n > 1 ? "mots.caisses" : "mots.caisse");
    }

    String joueurs(int n) {
        return n + " " + texte(n > 1 ? "mots.joueurs" : "mots.joueur");
    }

    boolean existe(String cle) {
        String t = fichier.getString(cle);
        return t != null && !t.isEmpty() || fichier.isList(cle) && !fichier.getStringList(cle).isEmpty();
    }

    static String remplacer(String texte, String... remplacements) {
        for (int i = 0; i + 1 < remplacements.length; i += 2) {
            texte = texte.replace("{" + remplacements[i] + "}", remplacements[i + 1]);
        }
        return texte;
    }

    /** Envoie « cle » dans le chat ; un message vide n'est pas envoyé. */
    void envoyer(CommandSender a, String cle, String... remplacements) {
        String texte = texte(cle, remplacements);
        if (!texte.isEmpty()) {
            a.sendMessage(composant(texte, a instanceof Player p ? p : null));
        }
    }

    /** Envoie un texte déjà fait (une ligne de lot) ; vide = rien. */
    void envoyerTexte(CommandSender a, String texte) {
        if (!texte.isEmpty()) {
            a.sendMessage(composant(texte, a instanceof Player p ? p : null));
        }
    }

    /** « cle » à tous les joueurs connectés, chacun avec ses placeholders, et une copie dans la console. */
    void diffuser(String cle, String... remplacements) {
        String texte = texte(cle, remplacements);
        if (texte.isEmpty()) {
            return;
        }
        // sans placeholder, le même message pour tous : fait une fois
        Component commun = papi && texte.indexOf('%') >= 0 ? null : composant(texte, null);
        if (commun != null && diffuseur != null) {
            diffuseur.accept(commun);
        } else {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.sendMessage(commun != null ? commun : composant(texte, p));
            }
        }
        Bukkit.getConsoleSender().sendMessage(commun != null ? commun : composant(texte, null));
    }

    /** Titre et sous-titre (« cle.titre », « cle.sous-titre ») à tous les joueurs connectés. */
    void titrePourTous(String cle, String... remplacements) {
        String haut = texte(cle + ".titre", remplacements), bas = texte(cle + ".sous-titre", remplacements);
        if (haut.isEmpty() && bas.isEmpty()) {
            return;
        }
        boolean parJoueur = papi && (haut.indexOf('%') >= 0 || bas.indexOf('%') >= 0);
        Title commun = parJoueur ? null : Title.title(composant(haut, null), composant(bas, null), temps);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (commun != null) {
                p.showTitle(commun);
            } else {
                titre(p, cle, remplacements);
            }
        }
    }

    /**
     * Au milieu de l'écran, en sous-titre sans titre, pendant « ticks » : là où le joueur regarde quand il vise une caisse.
     * Rien si le texte est vide.
     */
    void sousTitre(Player joueur, String cle, int ticks, String... remplacements) {
        String texte = texte(cle, remplacements);
        if (texte.isEmpty()) {
            return;
        }
        joueur.showTitle(Title.title(Component.empty(), composant(texte, joueur),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(ticks * 50L), Duration.ofMillis(250))));
    }

    void barreAction(Player joueur, String cle, String... remplacements) {
        String texte = texte(cle, remplacements);
        if (!texte.isEmpty()) {
            joueur.sendActionBar(composant(texte, joueur));
        }
    }

    /** Titre et sous-titre (« cle.titre », « cle.sous-titre ») ; rien si les deux sont vides. */
    void titre(Player joueur, String cle, String... remplacements) {
        String haut = texte(cle + ".titre", remplacements), bas = texte(cle + ".sous-titre", remplacements);
        if (haut.isEmpty() && bas.isEmpty()) {
            return;
        }
        joueur.showTitle(Title.title(composant(haut, joueur), composant(bas, joueur), temps));
    }

    /** Le composant d'un texte : placeholders du joueur (s'il y en a un), couleurs, retours à la ligne, commandes cliquables. */
    Component composant(String texte, Player pour) {
        String source = texte;
        if (papi && pour != null && source.indexOf('%') >= 0) {
            try {
                source = Papi.remplir(pour, source);
            } catch (RuntimeException | LinkageError e) {
                // le texte part tel quel
            }
        }
        source = source.replace("\\n", "\n").replace('§', '&');
        Component c = LEGACY.deserialize(source);
        if (source.indexOf('[') < 0) {
            return c;
        }
        return c.replaceText(TextReplacementConfig.builder().match(COMMANDE).replacement((m, b) -> {
            String commande = m.group(1).trim();
            b.clickEvent(ClickEvent.runCommand(commande));
            String survol = survols.getOrDefault(commande.toLowerCase(Locale.ROOT), survolDefaut);
            if (!survol.isEmpty()) {
                b.hoverEvent(HoverEvent.showText(LEGACY.deserialize(survol.replace("\\n", "\n").replace("{commande}", commande))));
            }
            return b;
        }).build());
    }

    /** Un texte sans placeholders ni clic (étiquettes, noms d'objets). */
    static Component simple(String texte) {
        return LEGACY.deserialize(texte.replace("\\n", "\n"));
    }

    /** Le nom ou une ligne d'un objet : le jeu les écrit en italique si on ne dit rien. */
    static Component objet(String texte) {
        return LEGACY.deserialize(texte).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /** Le texte sans ses codes de couleur, pour les journaux. */
    static String brut(String texte) {
        return texte.replaceAll("(?i)&#[0-9a-f]{6}", "").replaceAll("(?i)[&§][0-9a-fk-or]", "");
    }
}
