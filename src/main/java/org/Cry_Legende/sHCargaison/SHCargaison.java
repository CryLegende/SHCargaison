package org.Cry_Legende.sHCargaison;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/** La Cargaison : des caisses tombent du ciel dans l'arène, affichées par paquets, lancées par le serveur ou par un joueur. */
public final class SHCargaison extends JavaPlugin {

    private volatile Reglages reglages;
    private volatile Textes textes;
    private Emplacements emplacements;
    private Joueurs joueurs = new Joueurs();
    private Moteur moteur;
    private Fusees fusees;
    private Ecriture ecritureEmplacements, ecritureJoueurs;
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
            textes = new Textes(lireTextes(), papi);
            emplacements = chargerEmplacements();
            File j = new File(getDataFolder(), "joueurs.yml");
            if (j.exists()) {
                joueurs = Joueurs.lire(lire("joueurs.yml"));
            }
        } catch (RuntimeException | IOException e) {
            getLogger().severe("Configuration invalide, SHCargaison s'arrête : " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        ecritureEmplacements = new Ecriture(new File(getDataFolder(), "emplacements.yml").toPath());
        ecritureJoueurs = new Ecriture(new File(getDataFolder(), "joueurs.yml").toPath());
        boolean premier = !new File(getDataFolder(), "joueurs.yml").exists();
        if (premier) {
            joueurs.historique = false;
        }
        if (!joueurs.historique) {
            reprendreHistorique();
        }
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
                + ", " + joueurs.nombre() + " joueur(s) dans les statistiques" + (moteur.pont.gestes() ? "" : ", statue sans gestes (serveur)") + ".");
    }

    /**
     * emplacements.yml, et au premier démarrage les emplacements de CrazyEnvoys (plugins/CrazyEnvoys/users.yml) qui sont dans
     * le monde de l'arène. Sans l'un ni l'autre, il naît vide.
     */
    private Emplacements chargerEmplacements() throws IOException {
        File f = new File(getDataFolder(), "emplacements.yml");
        if (!f.exists()) {
            Emplacements e = new Emplacements(List.of(), null);
            Path crazy = getDataFolder().toPath().resolveSibling("CrazyEnvoys").resolve("users.yml");
            if (Files.exists(crazy)) {
                List<Emplacements.Place> places = Emplacements.depuisCrazyEnvoys(Files.readString(crazy, StandardCharsets.UTF_8), reglages.monde());
                e = new Emplacements(places, null);
                getLogger().info(places.size() + " emplacement(s) repris de CrazyEnvoys (users.yml).");
            }
            Ecriture.ecrire(f.toPath(), e.ecrire());
        }
        return Emplacements.lire(lire("emplacements.yml"));
    }

    /**
     * Au premier démarrage : le total de caisses de chaque joueur d'après le compteur « cargaison » de SHDataPlaceholders
     * (CrazyEnvoys y ajoutait 1 par lot, 4 lots par caisse). Les fichiers sont lus hors du fil principal.
     */
    private void reprendreHistorique() {
        Path dossier = getDataFolder().toPath().resolveSibling("SHDataPlaceholders").resolve("userdata");
        if (!Files.isDirectory(dossier)) {
            joueurs.historique = true;
            sauverJoueurs();
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            Map<UUID, Integer> totaux = new HashMap<>();
            try (Stream<Path> fichiers = Files.list(dossier)) {
                for (Path p : (Iterable<Path>) fichiers::iterator) {
                    String nom = p.getFileName().toString();
                    if (!nom.endsWith(".json")) {
                        continue;
                    }
                    try {
                        UUID id = UUID.fromString(nom.substring(0, nom.length() - 5));
                        int caisses = Joueurs.caissesDepuisCompteur(Files.readString(p, StandardCharsets.UTF_8));
                        if (caisses > 0) {
                            totaux.put(id, caisses);
                        }
                    } catch (IllegalArgumentException | IOException ignored) {
                        // fichier d'un autre format : ignoré
                    }
                }
            } catch (IOException e) {
                getLogger().warning("Historique de SHDataPlaceholders illisible : " + e.getMessage());
            }
            // sur le fil principal, sans lire le moindre fichier de joueur : le pseudo vient à sa prochaine caisse
            Bukkit.getScheduler().runTask(this, () -> {
                long caisses = 0;
                for (Map.Entry<UUID, Integer> e : totaux.entrySet()) {
                    joueurs.ajouterHistorique(e.getKey(), e.getValue());
                    caisses += e.getValue();
                }
                joueurs.historique = true;
                sauverJoueurs();
                getLogger().info("Historique repris de SHDataPlaceholders : " + totaux.size() + " joueur(s), " + caisses + " caisse(s).");
            });
        });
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
            t = new Textes(lireTextes(), papi);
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

    private Reglages lireReglages() {
        Reglages r = Reglages.lire(lire("config.yml"), defauts("config.yml"));
        Reglages.verifierBlocs(r);
        return r;
    }

    private YamlConfiguration lireTextes() {
        YamlConfiguration fichier = lire("messages.yml");
        fichier.setDefaults(defauts("messages.yml"));
        return fichier;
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
