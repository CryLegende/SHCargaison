package org.Cry_Legende.sHCargaison;

import org.Cry_Legende.socle.Dons;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /cargaison pour les joueurs, /shcargaison pour les admins (sous-commandes en anglais, comme les autres plugins SH). */
final class Commandes implements TabExecutor {

    private static final List<String> SOUS = List.of("start", "stop", "edit", "lots", "flare", "statue", "theme", "info", "reload");

    private final SHCargaison plugin;

    Commandes(SHCargaison plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("cargaison")) {
            joueur(sender);
            return true;
        }
        Textes t = plugin.textes();
        if (args.length == 0 || !SOUS.contains(args[0].toLowerCase(Locale.ROOT))
                || !sender.hasPermission("shcargaison.admin." + args[0].toLowerCase(Locale.ROOT))) {
            usage(sender);
            return true;
        }
        Moteur m = plugin.moteur();
        String sous = args[0].toLowerCase(Locale.ROOT);
        if (m == null && !sous.equals("reload") && !sous.equals("info")) {
            t.envoyer(sender, "admin.arrete");
            return true;
        }
        switch (sous) {
            case "start" -> start(sender, args);
            case "stop" -> m.surFilPrincipal(() -> {
                String suite = m.nomAttente();
                switch (m.arreter(sender)) {
                    case ARRETEE -> t.envoyer(sender, "admin.stop");
                    case ARRETEE_SUITE -> t.envoyer(sender, "admin.stop-suite", "nom", suite);
                    case ATTENTE_ANNULEE -> t.envoyer(sender, "admin.attente-annulee", "nom", suite);
                    case RIEN -> t.envoyer(sender, "admin.rien");
                }
            });
            case "edit" -> {
                if (!(sender instanceof Player p)) {
                    t.envoyer(sender, "admin.joueur-seulement");
                    return true;
                }
                m.surFilPrincipal(() -> t.envoyer(p, m.editeur().basculer(p) ? "editeur.entree" : "editeur.sortie",
                        "nombre", Integer.toString(plugin.emplacements().nombre())));
            }
            case "lots" -> lots(sender, args);
            case "flare" -> fusee(sender, args);
            case "statue" -> statue(sender);
            case "theme" -> m.surFilPrincipal(() -> theme(sender, args));
            case "info" -> plugin.info(sender);
            case "reload" -> plugin.recharger(sender);
            default -> usage(sender);
        }
        return true;
    }

    private void usage(CommandSender sender) {
        List<String> permises = new ArrayList<>();
        for (String s : SOUS) {
            if (sender.hasPermission("shcargaison.admin." + s)) {
                permises.add(s);
            }
        }
        if (permises.isEmpty()) {
            plugin.textes().envoyer(sender, "admin.inconnue");
            return;
        }
        plugin.textes().envoyer(sender, "admin.usage", "commandes", String.join("|", permises));
    }

    /** /cargaison : la Cargaison en cours (ou la prochaine), puis les statistiques du joueur. */
    private void joueur(CommandSender sender) {
        Textes t = plugin.textes();
        if (!sender.hasPermission("shcargaison.use")) {
            t.envoyer(sender, "admin.inconnue");
            return;
        }
        Moteur m = plugin.moteur();
        Moteur.Instantane e = m == null ? Moteur.Instantane.VIDE : m.instantane();
        long maintenant = System.currentTimeMillis();
        if (e.actif() && e.pause()) {
            t.envoyer(sender, "commande.pause", "nom", e.nom(), "suivante", Integer.toString(e.vague() + 1), "temps",
                    Duree.phrase(e.finMs() - maintenant));
        } else if (e.actif()) {
            String mes = sender instanceof Player p && m != null ? Integer.toString(m.caissesDe(p.getUniqueId())) : "0";
            t.envoyer(sender, "commande.en-cours", "nom", e.nom(), "restantes", Integer.toString(e.restantes()), "au-sol",
                    Integer.toString(e.auSol()), "temps", Duree.chrono(e.finMs() - maintenant), "mes", mes, "lanceur", e.lanceur());
        } else {
            t.envoyer(sender, "commande.prochaine");
        }
        if (sender instanceof Player p) {
            Joueurs.Fiche f = plugin.joueurs().fiche(p.getUniqueId());
            t.envoyer(sender, f.total() == 0 ? "commande.stats-aucune" : "commande.stats", "total", Integer.toString(f.total()),
                    "rares", Integer.toString(f.rares()), "meilleure", Integer.toString(f.meilleure()), "victoires", Integer.toString(f.victoires()));
        }
    }

    private void start(CommandSender sender, String[] args) {
        Textes t = plugin.textes();
        Reglages reg = plugin.reglages();
        String id = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : reg.types().keySet().iterator().next();
        Reglages.Type type = reg.type(id);
        if (type == null) {
            t.envoyer(sender, "admin.type-inconnu", "type", id, "types", String.join(", ", reg.types().keySet()));
            return;
        }
        Moteur m = plugin.moteur();
        m.surFilPrincipal(() -> {
            Moteur.Depart d = m.lancer(type, null, sender, false);
            switch (d) {
                case LANCEE -> t.envoyer(sender, "admin.start", "nom", type.nom());
                case EN_ATTENTE -> t.envoyer(sender, "admin.attente", "nom", type.nom());
                case DEJA_EN_ATTENTE -> t.envoyer(sender, "admin.deja-attente");
                case MONDE_ABSENT -> t.envoyer(sender, "admin.monde-absent", "monde", reg.monde());
                case SANS_EMPLACEMENT -> t.envoyer(sender, "admin.sans-emplacement");
                case PAS_ASSEZ_DE_JOUEURS -> t.envoyer(sender, "admin.pas-assez", "minimum", Integer.toString(type.joueursMinimum()));
            }
        });
    }

    /** /shcargaison lots [caisse] : la vraie chance de chaque lot d'être dans une caisse, aujourd'hui. */
    private void lots(CommandSender sender, String[] args) {
        Textes t = plugin.textes();
        Reglages reg = plugin.reglages();
        List<Reglages.Sorte> sortes = new ArrayList<>();
        if (args.length > 1) {
            Reglages.Sorte s = reg.sorte(args[1]);
            if (s == null) {
                List<String> ids = new ArrayList<>();
                reg.sortes().forEach(x -> ids.add(x.id()));
                t.envoyer(sender, "admin.caisse-inconnue", "caisse", args[1], "caisses", String.join(", ", ids));
                return;
            }
            sortes.add(s);
        } else {
            sortes.addAll(reg.sortes());
        }
        LocalDate jour = LocalDate.now(ZoneId.of("Europe/Paris"));
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<String> lignes = new ArrayList<>();
            for (Reglages.Sorte s : sortes) {
                double[] chances = Tirage.chances(s.lots(), s.lotsParCaisse(), jour);
                lignes.add(t.texte("admin.lots-titre", "caisse", s.id(), "nom", s.nom(), "lots", Integer.toString(s.lotsParCaisse()),
                        "part", format(s.part())));
                for (int i = 0; i < s.lots().size(); i++) {
                    Lot l = s.lots().get(i);
                    String quoi = l.ligne().isEmpty() ? l.id() : l.ligne();
                    lignes.add(t.texte(chances[i] > 0 ? "admin.lots-ligne" : "admin.lots-ligne-hors", "lot", l.id(), "quoi", quoi,
                            "chance", format(chances[i] * 100), "poids", format(l.poids())));
                }
            }
            plugin.moteurOuServeur(() -> lignes.forEach(l -> t.envoyerTexte(sender, l)));
        });
    }

    private static String format(double v) {
        return v == Math.rint(v) ? Long.toString((long) v) : String.format(Locale.FRENCH, "%.2f", v);
    }

    /** /shcargaison flare &lt;joueur&gt; [fusee] [nombre] */
    private void fusee(CommandSender sender, String[] args) {
        Textes t = plugin.textes();
        if (args.length < 2) {
            usage(sender);
            return;
        }
        Player cible = Bukkit.getPlayerExact(args[1]);
        if (cible == null) {
            t.envoyer(sender, "admin.hors-ligne", "joueur", args[1]);
            return;
        }
        List<String> types = plugin.fusees().types();
        if (types.isEmpty()) {
            t.envoyer(sender, "admin.sans-fusee");
            return;
        }
        String id = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : types.get(0);
        int nombre = 1;
        if (args.length > 3) {
            try {
                nombre = Math.max(1, Math.min(64, Integer.parseInt(args[3])));
            } catch (NumberFormatException e) {
                usage(sender);
                return;
            }
        }
        ItemStack objet = plugin.fusees().objet(id, nombre);
        if (objet == null) {
            t.envoyer(sender, "admin.fusee-inconnue", "fusee", id, "fusees", String.join(", ", types));
            return;
        }
        int n = objet.getAmount();
        plugin.moteur().surFilPrincipal(() -> {
            Dons.donner(cible, objet);
            t.envoyer(sender, "admin.fusee-donnee", "joueur", cible.getName(), "nombre", Integer.toString(n));
            t.envoyer(cible, n > 1 ? "fusee.recues" : "fusee.recue", "nombre", Integer.toString(n));
            ActionLog.write(plugin, "fusees", sender.getName() + " -> " + n + " fusée(s) " + id + " données à " + cible.getName());
        });
    }

    /** /shcargaison statue : la statue du lanceur se tiendra là, tournée comme l'admin. */
    private void statue(CommandSender sender) {
        Textes t = plugin.textes();
        if (!(sender instanceof Player p)) {
            t.envoyer(sender, "admin.joueur-seulement");
            return;
        }
        Location l = p.getLocation();
        if (!l.getWorld().getName().equals(plugin.reglages().monde())) {
            t.envoyer(p, "editeur.mauvais-monde", "monde", plugin.reglages().monde());
            return;
        }
        plugin.moteur().surFilPrincipal(() -> {
            plugin.emplacements().statue(new Emplacements.Statue(l.getX(), l.getY(), l.getZ(), l.getYaw()));
            plugin.sauverEmplacements(p);
            t.envoyer(p, "admin.statue", "position", plugin.emplacements().statue().texte());
            ActionLog.write(plugin, "admin", p.getName() + " -> statue placée (" + plugin.emplacements().statue().texte() + ")");
        });
    }

    /**
     * Sans rien : le thème en cours et ceux qui existent. Un nom : il habille les prochaines caisses. « aucun » : elles retrouvent
     * leur allure ; suivi d'un nom, seulement si c'est ce thème-là qui est en cours, pour qu'une fête qui se ferme n'éteigne pas
     * celle qui vient d'ouvrir. Sur le fil principal.
     */
    private void theme(CommandSender sender, String[] args) {
        Textes t = plugin.textes();
        String actuel = plugin.nomTheme(), tous = String.join(", ", plugin.reglages().themes().keySet());
        if (args.length < 2) {
            t.envoyer(sender, tous.isEmpty() ? "admin.theme-vide" : actuel.isEmpty() ? "admin.theme-liste" : "admin.theme-etat",
                    "theme", actuel, "themes", tous);
            return;
        }
        if (args[1].equalsIgnoreCase(Reglages.SANS_THEME)) {
            if (args.length >= 3 && !args[2].equalsIgnoreCase(actuel)) {
                t.envoyer(sender, "admin.theme-autre", "theme", args[2]);
                return;
            }
            if (!actuel.isEmpty()) {
                plugin.habiller("");
                ActionLog.write(plugin, "admin", sender.getName() + " -> thème " + actuel + " retiré");
            }
            t.envoyer(sender, "admin.theme-aucun");
            return;
        }
        Reglages.Theme theme = plugin.reglages().theme(args[1]);
        if (theme == null) {
            t.envoyer(sender, tous.isEmpty() ? "admin.theme-vide" : "admin.theme-inconnu", "theme", args[1], "themes", tous);
            return;
        }
        if (!theme.id().equals(actuel)) {
            plugin.habiller(theme.id());
            ActionLog.write(plugin, "admin", sender.getName() + " -> thème " + theme.id());
        }
        t.envoyer(sender, "admin.theme-actif", "theme", theme.id());
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("cargaison")) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : SOUS) {
                if (sender.hasPermission("shcargaison.admin." + s) && s.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    out.add(s);
                }
            }
            return out;
        }
        String sous = args[0].toLowerCase(Locale.ROOT);
        if (!sender.hasPermission("shcargaison.admin." + sous)) {
            return out;
        }
        String debut = args[args.length - 1].toLowerCase(Locale.ROOT);
        if (args.length == 2 && sous.equals("start")) {
            plugin.reglages().types().keySet().stream().filter(s -> s.startsWith(debut)).forEach(out::add);
        } else if (args.length == 2 && sous.equals("lots")) {
            plugin.reglages().sortes().stream().map(Reglages.Sorte::id).filter(s -> s.toLowerCase(Locale.ROOT).startsWith(debut)).forEach(out::add);
        } else if (args.length == 2 && sous.equals("flare")) {
            Bukkit.getOnlinePlayers().stream().map(Player::getName).filter(s -> s.toLowerCase(Locale.ROOT).startsWith(debut)).forEach(out::add);
        } else if (args.length == 3 && sous.equals("flare")) {
            plugin.fusees().types().stream().filter(s -> s.startsWith(debut)).forEach(out::add);
        } else if (sous.equals("theme") && (args.length == 2 || args.length == 3 && args[1].equalsIgnoreCase(Reglages.SANS_THEME))) {
            List<String> themes = new ArrayList<>(plugin.reglages().themes().keySet());
            if (args.length == 2) {
                themes.add(Reglages.SANS_THEME);
            }
            themes.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(debut)).forEach(out::add);
        }
        return out;
    }
}
