package org.Cry_Legende.sHCargaison;

import org.Cry_Legende.socle.FichierConfig;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** La Cargaison : des caisses tombent du ciel dans l'arène, affichées par paquets, lancées par le serveur ou par un joueur. */
public final class SHCargaison extends JavaPlugin {

    private volatile Reglages reglages;
    private volatile Textes textes;
    private Emplacements emplacements;
    private Joueurs joueurs = new Joueurs();
    private Moteur moteur;
    private Fusees fusees;
    private Ecriture ecritureEmplacements, ecritureJoueurs, ecritureEtat;
    /** Le nom du thème en cours (etat.yml), vide sans thème. Changé sur le fil principal. */
    private volatile String theme = "";
    /** Pourquoi rien n'est affiché, quand le serveur n'expose pas ce qu'il faut ; null si tout va bien. */
    private String panne;
    private boolean papi;
    private Object expansion;

    @Override
    public void onEnable() {
        declarerPermissions();
        papi = getServer().getPluginManager().isPluginEnabled("PlaceholderAPI");
        try {
            for (String fichier : List.of("config.yml", "messages.yml")) {
                if (!new File(getDataFolder(), fichier).exists()) {
                    saveResource(fichier, false);
                }
            }
            reglages = lireReglages();
            textes = new Textes(lireTextes(), papi, reglages.titres());
            emplacements = chargerEmplacements();
            File j = new File(getDataFolder(), "joueurs.yml");
            if (j.exists()) {
                joueurs = Joueurs.lire(lire("joueurs.yml"));
            }
            theme = lireTheme();
            verifierTheme();
        } catch (RuntimeException | IOException e) {
            getLogger().severe("Configuration invalide, SHCargaison s'arrête : " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        ecritureEmplacements = new Ecriture(new File(getDataFolder(), "emplacements.yml").toPath());
        ecritureJoueurs = new Ecriture(new File(getDataFolder(), "joueurs.yml").toPath());
        ecritureEtat = new Ecriture(new File(getDataFolder(), "etat.yml").toPath());
        boolean premier = !new File(getDataFolder(), "joueurs.yml").exists();
        if (premier) {
            // les commandes du premier démarrage, une fois les placeholders du plugin enregistrés
            List<String> premieres = reglages.premierDemarrage();
            if (!premieres.isEmpty()) {
                Bukkit.getScheduler().runTaskLater(this, () -> {
                    for (String c : premieres) {
                        getLogger().info("Premier démarrage : " + c);
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c);
                    }
                }, 200L);
            }
        }
        fusees = new Fusees(this);
        Commandes commandes = new Commandes(this);
        for (String nom : List.of("cargaison", "shcargaison")) {
            PluginCommand c = getCommand(nom);
            c.setExecutor(commandes);
            c.setTabCompleter(commandes);
        }
        getServer().getPluginManager().registerEvents(fusees, this);
        try {
            Pont pont = Pont.creer();
            moteur = new Moteur(this, pont);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            panne = "cette version du serveur ne se laisse pas lire (" + e + ")";
            getLogger().severe("Aucun affichage : " + panne + ". Le reste du serveur n'est pas touché.");
            return;
        }
        getServer().getPluginManager().registerEvents(moteur, this);
        moteur.demarrer();
        Bukkit.getScheduler().runTaskTimer(this, moteur::avancer, 1L, 1L);
        if (papi) {
            expansion = new Expansion(this);
            ((Expansion) expansion).register();
        }
        getLogger().info(emplacements.nombre() + " emplacement(s) de caisse, statue " + (emplacements.statue() == null ? "non placée" : "placée")
                + ", " + joueurs.nombre() + " joueur(s) dans les statistiques, " + (theme() == null ? "aucun thème" : "thème " + theme().id())
                + (moteur.pont.gestes() ? "" : ", statue sans gestes (serveur)") + ".");
    }

    /** Le nom gardé dans etat.yml ; absent ou illisible, aucun thème. */
    private String lireTheme() {
        if (!new File(getDataFolder(), "etat.yml").exists()) {
            return "";
        }
        try {
            return lire("etat.yml").getString("theme", "").trim();
        } catch (IllegalArgumentException e) {
            getLogger().warning(e.getMessage() + " : aucun thème en cours.");
            return "";
        }
    }

    /** Dit dans la console que le thème en cours a été retiré de config.yml. */
    private void verifierTheme() {
        if (!theme.isEmpty() && theme() == null) {
            getLogger().warning("Le thème en cours « " + theme + " » n'est plus dans config.yml (themes) : caisses normales.");
        }
    }

    /** Le thème en cours, null sans thème ou quand il n'est plus dans config.yml. */
    Reglages.Theme theme() {
        return theme.isEmpty() ? null : reglages.theme(theme);
    }

    /** Le nom du thème en cours, vide sans thème. */
    String nomTheme() {
        return theme;
    }

    /** Habille les prochaines caisses de ce thème, ou leur rend leur allure (vide) ; gardé après un redémarrage. Fil principal. */
    void habiller(String id) {
        theme = id;
        ecritureEtat.demander("# Écrit par SHCargaison. Le thème se change avec /shcargaison theme.\ntheme: '" + id.replace("'", "''") + "'\n",
                e -> getLogger().warning("etat.yml n'a pas pu être écrit : " + e.getMessage()));
        moteur.habiller();
    }

    /** emplacements.yml ; sans lui, il naît vide. */
    private Emplacements chargerEmplacements() throws IOException {
        File f = new File(getDataFolder(), "emplacements.yml");
        if (!f.exists()) {
            Ecriture.ecrire(f.toPath(), new Emplacements(List.of(), null).ecrire());
        }
        return Emplacements.lire(lire("emplacements.yml"));
    }

    /** À l'arrêt, PlugMan compris : tout est retiré chez chaque joueur, les statistiques sont écrites. */
    @Override
    public void onDisable() {
        if (expansion != null) {
            ((Expansion) expansion).unregister();
        }
        if (moteur != null) {
            moteur.fermer();
        }
        if (ecritureJoueurs != null) {
            ecritureJoueurs.demander(joueurs.ecrire(), e -> getLogger().warning("joueurs.yml n'a pas pu être écrit : " + e.getMessage()));
            ecritureJoueurs.fermer();
        }
        if (ecritureEmplacements != null) {
            ecritureEmplacements.fermer();
        }
        if (ecritureEtat != null) {
            ecritureEtat.fermer();
        }
    }

    /** Relit config.yml, messages.yml et emplacements.yml ; un fichier illisible ne change rien et le message le nomme. */
    void recharger(CommandSender sender) {
        if (ecritureEmplacements != null) {
            ecritureEmplacements.attendre();
        }
        Reglages r;
        Textes t;
        Emplacements e;
        String fichier = "config.yml";
        try {
            r = lireReglages();
            fichier = "messages.yml";
            t = new Textes(lireTextes(), papi, r.titres());
            fichier = "emplacements.yml";
            e = Emplacements.lire(lire("emplacements.yml"));
        } catch (RuntimeException ex) {
            String message = String.valueOf(ex.getMessage());
            int ligne = message.indexOf('\n');
            textes.envoyer(sender, "admin.reload-erreur", "fichier", fichier, "erreur", ligne < 0 ? message : message.substring(0, ligne));
            return;
        }
        moteurOuServeur(() -> {
            reglages = r;
            textes = t;
            emplacements = e;
            verifierTheme();
            if (moteur != null) {
                moteur.appliquer();
            }
            t.envoyer(sender, "admin.reload-ok");
            ActionLog.write(this, "admin", sender.getName() + " -> reload");
        });
    }

    void info(CommandSender sender) {
        if (moteur == null) {
            textes.envoyer(sender, "admin.arrete-raison", "raison", String.valueOf(panne));
            return;
        }
        moteur.surFilPrincipal(() -> {
            Textes t = textes;
            String etat = moteur.etat();
            t.envoyer(sender, "admin.info", "etat", etat.isEmpty() ? t.texte("admin.info-calme") : etat,
                    "emplacements", Integer.toString(emplacements.nombre()),
                    "statue", emplacements.statue() == null ? t.texte("admin.info-sans-statue") : emplacements.statue().texte(),
                    "joueurs", Integer.toString(joueurs.nombre()), "editeurs", Integer.toString(moteur.editeur().nombre()));
            double[] c = moteur.cout();
            int connectes = moteur.connectes();
            t.envoyer(sender, "admin.info-cout", "moyenne", String.format(Locale.FRENCH, "%.1f", c[0]), "pire", String.format(Locale.FRENCH, "%.0f", c[1]),
                    "par-joueur", connectes == 0 ? "0" : String.format(Locale.FRENCH, "%.2f", c[0] / connectes),
                    "paquets", String.format(Locale.FRENCH, "%.0f", c[2]));
            if (theme() != null) {
                t.envoyer(sender, "admin.info-theme", "theme", theme().id());
            }
            if (moteur.erreurs() > 0) {
                t.envoyer(sender, "admin.info-erreurs", "erreurs", Integer.toString(moteur.erreurs()));
            }
        });
    }

    /** Sur le fil principal : par la file du moteur s'il tourne, par le planificateur sinon. */
    void moteurOuServeur(Runnable r) {
        if (moteur != null) {
            moteur.surFilPrincipal(r);
        } else {
            Bukkit.getScheduler().runTask(this, r);
        }
    }

    /** Écrit emplacements.yml hors du fil principal ; « qui » apprend un échec. */
    void sauverEmplacements(CommandSender qui) {
        ecritureEmplacements.demander(emplacements.ecrire(), e -> {
            getLogger().warning("emplacements.yml n'a pas pu être écrit : " + e.getMessage());
            moteurOuServeur(() -> textes.envoyer(qui, "admin.ecriture", "fichier", "emplacements.yml", "erreur", String.valueOf(e.getMessage())));
        });
    }

    void sauverJoueurs() {
        if (ecritureJoueurs != null) {
            ecritureJoueurs.demander(joueurs::ecrire, e -> getLogger().warning("joueurs.yml n'a pas pu être écrit : " + e.getMessage()));
        }
    }

    /**
     * Les permissions de plugin.yml que le serveur ne connaît pas encore. Un chargement à chaud (PlugMan) ne les
     * déclare pas, et une permission inconnue est refusée à tout joueur qui n'est pas op : sans elles, personne
     * n'ouvre de caisse (Cargaison du 28 novembre 2026).
     */
    private void declarerPermissions() {
        var pm = getServer().getPluginManager();
        int n = 0;
        for (org.bukkit.permissions.Permission p : getPluginMeta().getPermissions()) {
            if (pm.getPermission(p.getName()) == null) {
                pm.addPermission(p);
                n++;
            }
        }
        if (n > 0) {
            getLogger().info(n + " permission(s) déclarée(s) au serveur, absentes après un chargement à chaud.");
        }
    }

    /**
     * config.yml : les options nouvelles du jar y sont ajoutées (jamais les types, caisses, thèmes et fusées d'exemple), puis
     * le fichier est relu tel quel ; une option qui manque encore prend la valeur du jar.
     */
    private Reglages lireReglages() {
        charger("config.yml", "types", "caisses", "themes", "fusees");
        Reglages r = Reglages.lire(lire("config.yml"), defauts("config.yml"),
                avertissement -> getLogger().warning("config.yml, " + avertissement + "."));
        Reglages.verifierBlocs(r);
        List<String> horsSomme = new ArrayList<>();
        for (Reglages.Sorte s : r.sortes()) {
            for (Lot l : s.lots()) {
                if (l.somme() == null) {
                    horsSomme.add(s.id() + "." + l.id());
                }
            }
        }
        if (!horsSomme.isEmpty()) {
            getLogger().warning("config.yml, lots sans « ligne » ni « total », absents de la somme des gains à la fin : " + String.join(", ", horsSomme) + ".");
        }
        return r;
    }

    /** messages.yml, complété des textes nouveaux du jar (jamais ses survols d'exemple), le jar en valeurs par défaut. */
    private YamlConfiguration lireTextes() {
        return charger("messages.yml", "survols");
    }

    private YamlConfiguration charger(String nom, String... contenus) {
        try {
            return FichierConfig.charger(this, nom, contenus);
        } catch (InvalidConfigurationException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new IllegalArgumentException(nom + " illisible, " + cause.getMessage());
        } catch (Exception e) {
            throw new IllegalArgumentException(nom + " illisible, " + e.getMessage());
        }
    }

    private YamlConfiguration lire(String nom) {
        YamlConfiguration fichier = new YamlConfiguration();
        try {
            fichier.load(new File(getDataFolder(), nom));
        } catch (Exception e) {
            throw new IllegalArgumentException(nom + " illisible, " + e.getMessage());
        }
        return fichier;
    }

    private YamlConfiguration defauts(String nom) {
        InputStream flux = getResource(nom);
        return flux == null ? new YamlConfiguration() : YamlConfiguration.loadConfiguration(new InputStreamReader(flux, StandardCharsets.UTF_8));
    }

    /** Ce que vaut en ce moment un placeholder qui rend un nombre, pour ce joueur ; 0 sans PlaceholderAPI, ou s'il rend autre chose. */
    long nombre(Player joueur, String placeholder) {
        return papi ? Papi.nombre(joueur, placeholder) : 0;
    }

    Reglages reglages() {
        return reglages;
    }

    Textes textes() {
        return textes;
    }

    Emplacements emplacements() {
        return emplacements;
    }

    Joueurs joueurs() {
        return joueurs;
    }

    Moteur moteur() {
        return moteur;
    }

    Fusees fusees() {
        return fusees;
    }
}
