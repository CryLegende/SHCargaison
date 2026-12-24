package org.Cry_Legende.sHCargaison;

import com.destroystokyo.paper.event.player.PlayerUseUnknownEntityEvent;
import com.destroystokyo.paper.profile.PlayerProfile;
import io.papermc.paper.event.player.PlayerClientLoadedWorldEvent;
import org.Cry_Legende.socle.Dons;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.MetadataValue;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.logging.Level;

/**
 * Le cœur du plugin : la Cargaison en cours, ce que voit chaque joueur de l'arène, les clics sur les caisses.
 * <p>
 * Tout se passe sur le fil principal. Les événements (qui avec les mondes en parallèle arrivent sur le fil de leur monde) ne
 * font que déposer une tâche, exécutée au tick suivant. Une seule tâche tourne, à chaque tick ; hors Cargaison elle ne
 * fait presque rien. Un joueur n'est regardé que tous les « affichage.periode » ticks, et seulement s'il a bougé d'un bloc ou
 * que quelque chose a changé ; les paquets d'une caisse sont faits une fois et envoyés tels quels à chacun.
 */
final class Moteur implements Listener {

    /** Ticks avant qu'un display qui vient d'apparaître puisse être bougé : plus tôt, le jeu le fait sauter à sa pose. */
    static final int DELAI_MOUVEMENT = 4;
    /** Ticks entre l'apparition d'un display et l'envoi de son objet : le jeu du joueur a eu le temps de le poser. */
    static final int DELAI_OBJET = 2;
    /** Ticks entre la fin d'une Cargaison et le départ de celle qui attendait. */
    static final int DELAI_ATTENTE = 100;
    /** Ticks entre le départ d'une vague et son premier largage : le titre de la vague s'affiche d'abord. */
    static final int PREPARATION = 20;
    /** Caisses d'un largage qui partent au plus par tick : un gros largage tombe en cascade sur quelques ticks. */
    static final int LANCEES_PAR_TICK = 6;
    /** Ticks entre deux mises à jour de la barre d'ouverture d'une caisse rare, et de celle du délai entre deux caisses. */
    static final int PAS_BARRE = 5;
    /** Joueurs revus au plus par tick quand beaucoup attendent (un largage, une révélation) : le reste suit aux ticks suivants. */
    static final int REVUES_PAR_TICK = 25;
    /**
     * Ticks pendant lesquels une caisse qui vient de partir est encore montrée en haut, à un joueur revu un peu plus tard :
     * elle se pose (et devient cliquable) une fois tombée chez le dernier.
     */
    static final int RETARD_CHUTE = 10;
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    /** Une Cargaison demandée pendant qu'une autre tournait. */
    private record Attente(Reglages.Type type, CommandSender demandeur) {
    }

    private record Planifie(long tick, long ordre, Runnable action) {
    }

    /**
     * Ce que lisent les placeholders, depuis n'importe quel fil : refait à chaque changement et chaque seconde. « restantes » :
     * caisses de la vague pas encore ouvertes sur « total » prévues ; « auSol » : posées en ce moment.
     */
    record Instantane(boolean actif, String nom, int vague, int vagues, boolean pause, int restantes, int total, int auSol, long finMs,
                      long largageMs, String lanceur, List<Evenement.Compte> podium) {
        static final Instantane VIDE = new Instantane(false, "", 0, 0, false, 0, 0, 0, 0, -1, "", List.of());
    }

    enum Depart {LANCEE, EN_ATTENTE, DEJA_EN_ATTENTE, MONDE_ABSENT, SANS_EMPLACEMENT, PAS_ASSEZ_DE_JOUEURS}

    /** Ce qu'a fait /shcargaison stop : arrêtée (celle en attente part ensuite, « suite »), l'attente annulée, ou rien. */
    enum Arret {ARRETEE, ARRETEE_SUITE, ATTENTE_ANNULEE, RIEN}

    final SHCargaison plugin;
    final Pont pont;
    private final SplittableRandom hasard = new SplittableRandom();
    private final ConcurrentLinkedQueue<Runnable> file = new ConcurrentLinkedQueue<>();
    private final PriorityQueue<Planifie> planning = new PriorityQueue<>((a, b) -> a.tick != b.tick ? Long.compare(a.tick, b.tick)
            : Long.compare(a.ordre, b.ordre));
    private final List<Vue> liste = new ArrayList<>();
    private final Map<UUID, Vue> vues = new HashMap<>();
    /** Numéro de la zone cliquable d'une caisse posée → la caisse. */
    private final Map<Integer, Caisse> parZone = new HashMap<>();
    /** Quand chaque joueur peut ouvrir sa prochaine caisse (millisecondes). */
    private final Map<UUID, Long> delais = new HashMap<>();
    /** Les joueurs dans l'arène à leur dernier passage : lu par la barre du haut, de n'importe quel fil. */
    private final Set<UUID> dansArene = ConcurrentHashMap.newKeySet();
    /**
     * Rang de la prochaine caisse, indice de ce que voit chaque joueur : jamais repris (pas même d'une Cargaison à l'autre),
     * une tâche en retard d'une caisse partie ne peut pas toucher une nouvelle.
     */
    private int prochainRang;
    private final Editeur editeur;
    private Fabrique fabrique;
    /** La Cargaison en cours, ou null. Changée sur le fil principal, lue aussi par PlaceholderAPI depuis d'autres fils. */
    private volatile Evenement evenement;
    private Statue statue;
    private Attente attente;
    private long departAttente = -1;
    private long derniereFusee;
    private long tick, ordre;
    /** Où commencent les revues de ce tick : chacun son tour quand beaucoup de joueurs attendent. */
    private int debutRevue;
    private int tours;
    private int erreurs;
    private long derniereAlerte = -1000;
    private volatile Instantane instantane = Instantane.VIDE;
    /** Le fil principal du serveur, noté au premier tick du moteur. */
    private volatile Thread principal;
    /** Les retraits de fin de vague qui attendent la fin du rétrécissement : faits tout de suite si le plugin s'arrête avant. */
    private final List<Runnable> retraitsDifferes = new ArrayList<>();
    /** Le jeu refuse un lot de plus de 4096 paquets, et déconnecte le joueur : au-delà de ce nombre, plusieurs lots. */
    static final int PAQUETS_PAR_LOT = 1000;

    /** Temps passé sur le fil principal et paquets envoyés, sur la dernière minute glissante (douze tranches de cent ticks). */
    private static final int TRANCHES = 12, TICKS_TRANCHE = 100;
    private final long[] nanos = new long[TRANCHES], pires = new long[TRANCHES], ticks = new long[TRANCHES], paquets = new long[TRANCHES];
    private int tranche;

    Moteur(SHCargaison plugin, Pont pont) {
        this.plugin = plugin;
        this.pont = pont;
        this.editeur = new Editeur(this);
    }

    // ------------------------------------------------------------------ accès

    Editeur editeur() {
        return editeur;
    }

    Instantane instantane() {
        return instantane;
    }

    /** Les caisses ouvertes par ce joueur pendant la Cargaison en cours (lisible de tout fil). */
    int caissesDe(UUID id) {
        Evenement e = evenement;
        if (e == null) {
            return 0;
        }
        Evenement.Compte c = e.comptes.get(id);
        return c == null ? 0 : c.caisses;
    }

    boolean actif() {
        return evenement != null;
    }

    long tick() {
        return tick;
    }

    int erreurs() {
        return erreurs;
    }

    int connectes() {
        return liste.size();
    }

    /** Depuis n'importe quel fil : à faire au prochain tick, sur le fil principal. */
    void plusTard(Runnable r) {
        file.add(r);
    }

    /**
     * Tout de suite si on est sur le fil principal, au prochain tick sinon. Pas Bukkit.isPrimaryThread() : sur DivineMC il
     * répond oui aussi sur les fils des mondes (une commande lancée par un autre plugin pendant le tick d'un monde).
     */
    void surFilPrincipal(Runnable r) {
        if (Thread.currentThread() == principal) {
            r.run();
        } else {
            file.add(r);
        }
    }

    private void planifier(long quand, Runnable r) {
        planning.add(new Planifie(quand, ordre++, r));
    }

    /** À appeler une fois au démarrage, puis après chaque rechargement des réglages. */
    void appliquer() {
        fabrique = new Fabrique(pont, plugin.reglages(), plugin.textes(), plugin.theme());
        plugin.textes().diffuseur(this::diffuser);
        editeur.refaire();
        for (Vue v : liste) {
            v.aRevoir = true;
        }
    }

    /** Le thème vient de changer : il vaut pour les caisses des prochains largages, celles déjà parties gardent leur allure. */
    void habiller() {
        fabrique.habiller(plugin.theme());
    }

    void demarrer() {
        appliquer();
        for (Player p : Bukkit.getOnlinePlayers()) {
            arrivee(p);
        }
    }

    // ------------------------------------------------------------------ tick

    void avancer() {
        long debut = System.nanoTime();
        if (principal == null) {
            principal = Thread.currentThread();
        }
        tick++;
        Runnable r;
        while ((r = file.poll()) != null) {
            executer(r);
        }
        Planifie p;
        while ((p = planning.peek()) != null && p.tick <= tick) {
            planning.poll();
            executer(p.action);
        }
        if (evenement != null) {
            executer(this::progresser);
        } else if (attente != null && departAttente >= 0 && tick >= departAttente) {
            Attente a = attente;
            attente = null;
            departAttente = -1;
            executer(() -> lancer(a.type, null, a.demandeur, true));
        }
        Reglages reg = plugin.reglages();
        int periode = reg.ecran().periode();
        int revues = 0, n = liste.size();
        for (int k = 0; k < n; k++) {
            Vue v = liste.get((debutRevue + k) % n);
            boolean periodique = (tick + v.tour) % periode == 0;
            if (periodique || v.aRevoir && revues < REVUES_PAR_TICK) {
                if (v.aRevoir) {
                    revues++;
                }
                try {
                    joueur(v, reg);
                } catch (Throwable e) {
                    signaler(e);
                }
            }
        }
        debutRevue = n == 0 ? 0 : (debutRevue + REVUES_PAR_TICK) % n;
        if (evenement != null && tick % PAS_BARRE == 0) {
            executer(this::afficherDelais);
        }
        if (statue != null && tick % reg.statue().tempo() == 0) {
            executer(() -> envoyerStatue(statue.danser()));
        }
        long t = System.nanoTime() - debut;
        nanos[tranche] += t;
        if (t > pires[tranche]) {
            pires[tranche] = t;
        }
        if (++ticks[tranche] == TICKS_TRANCHE) {
            tranche = (tranche + 1) % TRANCHES;
            nanos[tranche] = 0;
            pires[tranche] = 0;
            ticks[tranche] = 0;
            paquets[tranche] = 0;
        }
        if (evenement != null && tick % 20 == 0) {
            publier();
        }
    }

    private void executer(Runnable r) {
        try {
            r.run();
        } catch (Throwable e) {
            signaler(e);
        }
    }

    /** Une erreur ne doit jamais gêner le jeu : elle est comptée, les dix premières avec leur détail. */
    void signaler(Throwable e) {
        if (erreurs++ < 10) {
            plugin.getLogger().log(Level.WARNING, "Erreur de la Cargaison", e);
        }
    }

    /** [moyenne µs par tick, pire µs, paquets par seconde] sur la dernière minute. */
    double[] cout() {
        long n = 0, t = 0, pire = 0, envoyes = 0;
        for (int i = 0; i < TRANCHES; i++) {
            n += ticks[i];
            t += nanos[i];
            pire = Math.max(pire, pires[i]);
            envoyes += paquets[i];
        }
        return new double[] {n == 0 ? 0 : t / 1000.0 / n, pire / 1000.0, n == 0 ? 0 : envoyes * 20.0 / n};
    }

    // ------------------------------------------------------------------ départ et fin

    /**
     * Lance une Cargaison de ce type, par un joueur (fusée) ou par le serveur (lanceur null). Si une Cargaison tourne déjà :
     * celle du serveur attend la fin, celle d'un joueur est refusée (voir {@link #fusee}).
     */
    Depart lancer(Reglages.Type type, Player lanceur, CommandSender demandeur, boolean depuisAttente) {
        Reglages reg = plugin.reglages();
        if (evenement != null) {
            if (attente != null) {
                return Depart.DEJA_EN_ATTENTE;
            }
            attente = new Attente(type, demandeur);
            ActionLog.write(plugin, "admin", nom(demandeur) + " -> " + type.id() + " en attente de la fin de la Cargaison en cours");
            return Depart.EN_ATTENTE;
        }
        World monde = Bukkit.getWorld(reg.monde());
        if (monde == null) {
            return Depart.MONDE_ABSENT;
        }
        if (plugin.emplacements().nombre() == 0) {
            return Depart.SANS_EMPLACEMENT;
        }
        if (Bukkit.getOnlinePlayers().size() < Math.max(1, type.joueursMinimum())) {
            return Depart.PAS_ASSEZ_DE_JOUEURS;
        }
        PlayerProfile profil = lanceur == null ? null : lanceur.getPlayerProfile();
        Evenement e = new Evenement(type, lanceur == null ? null : lanceur.getUniqueId(), lanceur == null ? null : lanceur.getName(), profil);
        evenement = e;
        if (lanceur != null && plugin.emplacements().statue() != null) {
            try {
                statue = new Statue(pont, fabrique, monde, plugin.emplacements().statue(), reg.statue().taille(),
                        reg.statue().hauteurTexte(), profil, plugin.fusees().pourStatue(), plugin.textes().texte("statue.titre",
                        "lanceur", lanceur.getName(), "nom", type.nom()));
            } catch (RuntimeException ex) {
                statue = null;
                signaler(ex);
            }
        }
        Textes t = plugin.textes();
        if (lanceur == null) {
            t.diffuser("debut.serveur", "nom", type.nom(), "duree", Duree.phrase(type.duree() * 50L * type.vagues()));
        } else {
            t.diffuser("debut.joueur", "nom", type.nom(), "lanceur", lanceur.getName(), "duree", Duree.phrase(type.duree() * 50L * type.vagues()));
        }
        ActionLog.write(plugin, "admin", (lanceur == null ? nom(demandeur) : lanceur.getName()) + " -> début " + type.id()
                + (depuisAttente ? " (après la précédente)" : ""));
        nouvelleVague();
        return Depart.LANCEE;
    }

    private static String nom(CommandSender s) {
        return s == null ? "Console" : s.getName();
    }

    /** Le nom de la Cargaison qui attend la fin de celle en cours, vide s'il n'y en a pas. */
    String nomAttente() {
        Attente a = attente;
        return a == null ? "" : a.type.nom();
    }

    /**
     * Arrête tout de suite la Cargaison en cours, sans podium. Celle qui attendait sa fin (le calendrier) part quand même,
     * DELAI_ATTENTE plus tard ; sans Cargaison en cours, un stop annule celle qui attend.
     */
    Arret arreter(CommandSender par) {
        if (evenement == null) {
            if (attente == null) {
                return Arret.RIEN;
            }
            ActionLog.write(plugin, "admin", nom(par) + " -> départ en attente annulé (" + attente.type.id() + ")");
            attente = null;
            departAttente = -1;
            publier();
            return Arret.ATTENTE_ANNULEE;
        }
        ActionLog.write(plugin, "admin", nom(par) + " -> arrêt de " + evenement.type.id() + " (vague " + evenement.vague + ")");
        retirerCaisses(true);
        retirerStatue();
        evenement = null;
        oublierDelais();
        publier();
        plugin.textes().diffuser("arret");
        if (attente != null) {
            departAttente = tick + DELAI_ATTENTE;
            return Arret.ARRETEE_SUITE;
        }
        return Arret.ARRETEE;
    }

    private void nouvelleVague() {
        Evenement e = evenement;
        Reglages.Type type = e.type;
        e.vague++;
        e.pause = false;
        e.revelationFaite = false;
        e.videNote = false;
        e.larguees = 0;
        e.ouvertesVague = 0;
        e.perdues = 0;
        e.largages = 0;
        e.parSorte.clear();
        for (Vue v : liste) {
            v.viderCaisses();
        }
        e.caisses = new ArrayList<>();
        e.parJoueur = type.parJoueurMin() + hasard.nextDouble() * (type.parJoueurMax() - type.parJoueurMin());
        e.maxJoueurs = joueursArene();
        e.prevues = budget(e);
        e.debutVague = tick + PREPARATION;
        e.finVague = e.debutVague + type.duree();
        e.finLargages = e.finVague - type.margeFin();
        e.prochainLargage = e.debutVague;
        Textes t = plugin.textes();
        if (type.titre()) {
            t.titrePourTous(type.vagues() > 1 ? "titre.vague" : "titre.debut", "nom", type.nom(), "vague", Integer.toString(e.vague),
                    "vagues", Integer.toString(type.vagues()), "caisses", Integer.toString(e.prevues), "lanceur",
                    e.nomLanceur == null ? "" : e.nomLanceur);
        }
        ActionLog.write(plugin, "vagues", type.nom() + " vague " + e.vague + "/" + type.vagues() + " -> " + e.maxJoueurs
                + " joueur(s) dans l'arène, " + e.prevues + " caisses prévues (" + String.format(Locale.FRENCH, "%.1f", e.parJoueur)
                + " par joueur)" + (e.nomLanceur == null ? "" : ", lancée par " + e.nomLanceur));
        publier();
    }

    /** Les caisses prévues pour la vague : tant par joueur vu dans l'arène, dans les bornes du type. */
    private static int budget(Evenement e) {
        long n = Math.round(e.parJoueur * e.maxJoueurs);
        return (int) Math.max(e.type.caissesMin(), Math.min(e.type.caissesMax(), n));
    }

    /** Les joueurs de l'arène qui peuvent ouvrir des caisses. */
    private int joueursArene() {
        int n = 0;
        for (Vue v : liste) {
            if (v.dansArene && participe(v.joueur)) {
                n++;
            }
        }
        return n;
    }

    /** Ni spectateur, ni en créatif, ni caché (vanish) : il compte parmi les joueurs de l'arène. */
    private static boolean participe(Player p) {
        GameMode m = p.getGameMode();
        if (m == GameMode.SPECTATOR || m == GameMode.CREATIVE) {
            return false;
        }
        for (MetadataValue v : p.getMetadata("vanished")) {
            if (v.asBoolean()) {
                return false;
            }
        }
        return true;
    }

    /** Ce qui avance à chaque tick pendant une Cargaison. */
    private void progresser() {
        Evenement e = evenement;
        Reglages reg = plugin.reglages();
        if (e.pause) {
            if (tick >= e.finPause) {
                nouvelleVague();
            }
            return;
        }
        if (tick % 20 == 0) {
            // les caisses prévues suivent le plus de joueurs vus dans l'arène : un joueur qui arrive en ajoute, aucun n'en retire
            int n = joueursArene();
            if (n > e.maxJoueurs) {
                e.maxJoueurs = n;
                e.prevues = Math.max(e.prevues, budget(e));
            }
        }
        if (tick >= e.prochainLargage && e.larguees < e.prevues && tick < e.finLargages) {
            larguer(e);
        }
        fairePartir(e);
        for (Caisse c : e.caisses) {
            if (c.etat == Caisse.Etat.CHUTE && tick >= c.arrivee) {
                atterrir(c);
            } else if (c.etat == Caisse.Etat.OUVERTURE) {
                suivreOuverture(c, reg);
            }
        }
        int enJeu = e.enJeu();
        if (enJeu == 0 && e.larguees > 0 && !e.videNote) {
            // plus rien à prendre : le largage suivant arrive vite, l'arène ne reste pas vide
            e.videNote = true;
            if (e.type.relance() > 0) {
                e.prochainLargage = Math.min(e.prochainLargage, tick + e.type.relance());
            }
        }
        boolean derniers = e.larguees >= e.prevues || tick >= e.finLargages;
        if (derniers && !e.revelationFaite && reg.revelation() > 0 && enJeu > 0 && enJeu <= reg.revelation()) {
            reveler();
        }
        if (tick >= e.finVague || derniers && enJeu == 0) {
            finVague();
        }
    }

    /**
     * Un largage : sa part des caisses qui restent à larguer, réparties sur les largages qui restent d'ici « marge-fin » (le
     * premier en a plus), sur des emplacements libres, plutôt près des joueurs. Elles partent ensuite quelques-unes par tick.
     */
    private void larguer(Evenement e) {
        Reglages reg = plugin.reglages();
        Reglages.Type type = e.type;
        int reste = e.prevues - e.larguees;
        long temps = Math.max(0, e.finLargages - tick);
        int largagesRestants = 1 + (int) (temps / type.entreLargages());
        int n = (int) Math.ceil((double) reste / largagesRestants);
        if (e.largages == 0) {
            n = (int) Math.ceil(n * type.premierLargage());
        }
        n = Math.max(1, Math.min(n, reste));
        List<Emplacements.Place> places = placesLibres(e, n);
        if (places.isEmpty()) {
            // tous les emplacements ont déjà une caisse : nouvel essai dans une seconde
            e.prochainLargage = tick + 20;
            return;
        }
        List<Reglages.Sorte> sortes = sortesDuLargage(e, places.size(), reg.sortes());
        Reglages.Theme theme = plugin.theme();
        String habit = theme == null ? "" : theme.id();
        for (int i = 0; i < places.size(); i++) {
            e.caisses.add(new Caisse(prochainRang++, places.get(i), sortes.get(i), e.largages, 90f * hasard.nextInt(4), habit));
        }
        e.larguees += places.size();
        e.largages++;
        e.videNote = false;
        e.prochainLargage = tick + type.entreLargages();
        if (statue != null) {
            envoyerStatue(statue.lancer());
        }
        publier();
    }

    /** Les sortes des caisses d'un largage : chaque sorte après la première garde sa part exacte des caisses de la vague. */
    private List<Reglages.Sorte> sortesDuLargage(Evenement e, int n, List<Reglages.Sorte> sortes) {
        List<Reglages.Sorte> l = new ArrayList<>(n);
        int total = e.larguees + n;
        for (int i = 1; i < sortes.size() && l.size() < n; i++) {
            Reglages.Sorte s = sortes.get(i);
            int voulues = (int) Math.round(total * s.part() / 100.0) - e.parSorte.getOrDefault(s.id(), 0);
            voulues = Math.max(0, Math.min(voulues, n - l.size()));
            for (int j = 0; j < voulues; j++) {
                l.add(s);
            }
            e.parSorte.merge(s.id(), voulues, Integer::sum);
        }
        while (l.size() < n) {
            l.add(sortes.get(0));
        }
        Collections.shuffle(l, new java.util.Random(hasard.nextLong()));
        return l;
    }

    /**
     * Au plus « n » emplacements sans caisse à prendre dessus, tirés au hasard : un emplacement a « chute.pres-des-joueurs »
     * chances de plus pour chaque joueur de l'arène à moins de « chute.rayon-joueurs » blocs.
     */
    private List<Emplacements.Place> placesLibres(Evenement e, int n) {
        Set<Emplacements.Place> prises = new HashSet<>();
        for (Caisse c : e.caisses) {
            if (c.restante()) {
                prises.add(c.place);
            }
        }
        List<Emplacements.Place> libres = new ArrayList<>();
        for (Emplacements.Place p : plugin.emplacements().places()) {
            if (!prises.contains(p)) {
                libres.add(p);
            }
        }
        if (libres.size() <= n) {
            Collections.shuffle(libres, new java.util.Random(hasard.nextLong()));
            return libres;
        }
        Reglages.Chute chute = plugin.reglages().chute();
        double r2 = chute.rayonJoueurs() * chute.rayonJoueurs();
        List<Vue> joueurs = new ArrayList<>();
        for (Vue v : liste) {
            if (v.dansArene && participe(v.joueur)) {
                joueurs.add(v);
            }
        }
        double[] poids = new double[libres.size()];
        double somme = 0;
        for (int i = 0; i < poids.length; i++) {
            Emplacements.Place p = libres.get(i);
            int proches = 0;
            for (Vue v : joueurs) {
                double dx = v.px - (p.x() + 0.5), dy = v.py - p.y(), dz = v.pz - (p.z() + 0.5);
                if (dx * dx + dy * dy + dz * dz <= r2) {
                    proches++;
                }
            }
            poids[i] = 1 + chute.presDesJoueurs() * proches;
            somme += poids[i];
        }
        List<Emplacements.Place> choisies = new ArrayList<>(n);
        for (int k = 0; k < n; k++) {
            double x = hasard.nextDouble() * somme;
            int j = -1;
            for (int i = 0; i < poids.length; i++) {
                if (poids[i] <= 0) {
                    continue;
                }
                j = i;
                x -= poids[i];
                if (x < 0) {
                    break;
                }
            }
            if (j < 0) {
                break;
            }
            choisies.add(libres.get(j));
            somme -= poids[j];
            poids[j] = 0;
        }
        return choisies;
    }

    /** Les caisses d'un largage partent quelques-unes par tick : fabriquées, puis montrées en haut à chaque joueur de l'arène. */
    private void fairePartir(Evenement e) {
        World monde = null;
        Reglages.Chute chute = plugin.reglages().chute();
        int parties = 0;
        for (int i = 0; i < e.caisses.size() && parties < LANCEES_PAR_TICK; i++) {
            Caisse c = e.caisses.get(i);
            if (c.etat != Caisse.Etat.ATTENTE) {
                continue;
            }
            if (monde == null) {
                monde = Bukkit.getWorld(plugin.reglages().monde());
                if (monde == null) {
                    return;
                }
            }
            if (!fabriquer(c, monde, e)) {
                e.caisses.remove(i--);
                e.perdues++;
                continue;
            }
            c.etat = Caisse.Etat.CHUTE;
            c.depart = tick;
            c.arrivee = tick + (chute.duree() > 0 ? RETARD_CHUTE + DELAI_MOUVEMENT + chute.duree() : 0);
            parties++;
        }
        if (parties > 0) {
            // chaque joueur de l'arène les reçoit à son prochain passage, au plus REVUES_PAR_TICK joueurs par tick
            for (Vue v : liste) {
                if (v.dansArene) {
                    v.aRevoir = true;
                }
            }
        }
    }

    /**
     * Fabrique les paquets d'une caisse. Si c'est impossible (sa sorte a disparu de config.yml à un rechargement), la caisse
     * ne tombera pas : elle compte comme ouverte, et la vague continue sans elle.
     */
    private boolean fabriquer(Caisse c, World monde, Evenement e) {
        try {
            c.rendu = fabrique.construire(c, monde, e.profilLanceur, e.nomLanceur);
            return true;
        } catch (RuntimeException ex) {
            c.rendu = null;
            c.etat = Caisse.Etat.OUVERTE;
            erreurs++;
            if (tick - derniereAlerte >= 100) {
                derniereAlerte = tick;
                plugin.getLogger().warning("Une caisse « " + c.sorte.id() + " » ne peut pas être fabriquée (" + ex
                        + "), elle ne tombera pas. Sorte retirée de config.yml pendant la vague ?");
            }
            return false;
        }
    }

    private void atterrir(Caisse c) {
        c.etat = Caisse.Etat.POSEE;
        parZone.put(c.rendu.zone, c);
        if (c.rendu.solide >= 0) {
            parZone.put(c.rendu.solide, c);
        }
        World monde = Bukkit.getWorld(plugin.reglages().monde());
        Reglages reg = plugin.reglages();
        if (monde != null) {
            Location l = new Location(monde, c.x, c.y + 0.3, c.z);
            jouer(monde, l, reg.sons().atterrissage());
            particules(monde, l, reg.particules().atterrissage());
        }
        // chaque joueur qui la voit est revu : repli du parachute, zone cliquable, étiquette, faisceau (voir « voir »)
        for (Vue v : liste) {
            if (v.corps.get(c.rang)) {
                v.aRevoir = true;
            }
        }
    }

    /**
     * Les dernières caisses s'illuminent : un faisceau, une lueur qui se voit à travers les murs, et elles se voient de plus loin.
     * Plus de vague bloquée par une caisse que personne ne trouve.
     */
    private void reveler() {
        Evenement e = evenement;
        e.revelationFaite = true;
        World monde = Bukkit.getWorld(plugin.reglages().monde());
        if (monde == null) {
            return;
        }
        Reglages reg = plugin.reglages();
        int n = 0;
        for (Caisse c : e.caisses) {
            if (c.restante() && c.etat != Caisse.Etat.ATTENTE && c.rendu != null && !c.sorte.faisceau() && !c.revelee) {
                fabrique.reveler(c, monde);
                c.revelee = true;
                n++;
                Location l = new Location(monde, c.x, c.y + c.sorte.taille(), c.z);
                jouer(monde, l, reg.sons().revelation());
                particules(monde, l, reg.particules().revelation());
                // la lueur chez ceux qui la voient déjà ; les autres l'ont avec la caisse
                List<Object> lueur = new ArrayList<>(c.rendu.corpsRevele.length);
                for (Object o : c.rendu.corpsRevele) {
                    if (o != null) {
                        lueur.add(o);
                    }
                }
                if (!lueur.isEmpty()) {
                    Object lot = pont.lot(lueur);
                    for (Vue v : liste) {
                        if (v.corps.get(c.rang)) {
                            envoyer(v, lot);
                        }
                    }
                }
            }
        }
        if (n > 0) {
            int enJeu = e.enJeu();
            for (Vue v : liste) {
                if (v.dansArene) {
                    plugin.textes().envoyer(v.joueur, "revelation", "restantes", Integer.toString(enJeu), "caisses", plugin.textes().caisses(enJeu));
                    v.aRevoir = true;
                }
            }
        }
    }

    private void finVague() {
        Evenement e = evenement;
        ActionLog.write(plugin, "vagues", e.type.nom() + " vague " + e.vague + "/" + e.type.vagues() + " finie -> "
                + e.ouvertesVague + "/" + e.larguees + " caisses ouvertes (" + e.prevues + " prévues) en " + e.largages
                + " largage(s), " + e.maxJoueurs + " joueur(s) au plus dans l'arène");
        retirerCaisses(true);
        if (e.vague < e.type.vagues()) {
            e.pause = true;
            e.finPause = tick + e.type.pause();
            e.caisses = new ArrayList<>();
            plugin.textes().diffuser("vague-finie", "nom", e.type.nom(), "vague", Integer.toString(e.vague), "suivante",
                    Integer.toString(e.vague + 1), "vagues", Integer.toString(e.type.vagues()), "pause", Duree.phrase(e.type.pause() * 50L));
            publier();
            return;
        }
        finCargaison();
    }

    private void finCargaison() {
        Evenement e = evenement;
        evenement = null;
        retirerStatue();
        oublierDelais();
        Textes t = plugin.textes();
        List<Evenement.Compte> podium = e.classement();
        Joueurs joueurs = plugin.joueurs();
        if (podium.isEmpty() || podium.get(0).caisses == 0) {
            t.diffuser("fin.aucun", "nom", e.type.nom());
        } else {
            String[] noms = new String[3], nombres = new String[3];
            for (int i = 0; i < 3; i++) {
                noms[i] = i < podium.size() ? podium.get(i).nom : "";
                nombres[i] = i < podium.size() ? (i == 0 ? t.caisses(podium.get(i).caisses) : Integer.toString(podium.get(i).caisses)) : "0";
            }
            String podiumTexte = t.texte("fin.podium-" + Math.min(3, podium.size()), "premier", noms[0], "premier-caisses", nombres[0],
                    "deuxieme", noms[1], "deuxieme-caisses", nombres[1], "troisieme", noms[2], "troisieme-caisses", nombres[2]);
            t.diffuser("fin.tous", "nom", e.type.nom(), "caisses", t.caisses(e.ouvertes), "joueurs", t.joueurs(podium.size()),
                    "podium", podiumTexte);
            for (int i = 0; i < podium.size(); i++) {
                Evenement.Compte c = podium.get(i);
                // son record d'avant, lu avant que cette Cargaison ne l'écrase
                int recordAvant = joueurs.fiche(c.id).meilleure();
                joueurs.fin(c.id, c.nom, c.caisses, i == 0);
                int rang = i + 1;
                // les lignes personnelles partent par paquets de REVUES_PAR_TICK joueurs, sur les ticks suivants
                planifier(tick + 1 + i / REVUES_PAR_TICK, () -> {
                    Player p = Bukkit.getPlayer(c.id);
                    if (p != null) {
                        t.envoyer(p, "fin.perso", "caisses", t.caisses(c.caisses), "place", place(rang), "rares", Integer.toString(c.rares));
                        String record = RecordCaisses.cle(recordAvant, c.caisses);
                        if (!record.isEmpty()) {
                            t.envoyer(p, record, "caisses", t.caisses(c.caisses), "avant", Integer.toString(recordAvant), "record", t.caisses(recordAvant));
                        }
                    }
                });
                // la somme de ses gains un peu après, le temps de lire le podium
                planifier(tick + 1 + i / REVUES_PAR_TICK + plugin.reglages().delaiSomme(), () -> envoyerSomme(c, e.type.nom()));
            }
            Evenement.Compte premier = podium.get(0);
            Player gagnant = Bukkit.getPlayer(premier.id);
            if (!e.type.meilleurCollecteur().isEmpty()) {
                if (gagnant != null) {
                    t.envoyer(gagnant, "fin.meilleur", "nom", e.type.nom(), "caisses", t.caisses(premier.caisses));
                    for (String cmd : e.type.meilleurCollecteur()) {
                        commande(cmd, premier.nom);
                    }
                } else {
                    // parti avant la fin : sa récompense l'attend, elle part à sa prochaine connexion
                    List<String> cmds = new ArrayList<>();
                    for (String cmd : e.type.meilleurCollecteur()) {
                        cmds.add(cmd.replace("{joueur}", premier.nom).replace("%player%", premier.nom));
                    }
                    joueurs.ajouterAttente(premier.id, new Joueurs.Attente(e.type.nom(), t.caisses(premier.caisses), cmds));
                    ActionLog.write(plugin, "vagues", premier.nom + " parti avant la fin : récompense du meilleur collecteur gardée pour sa prochaine connexion");
                }
            }
            for (int i = 0; i < Math.min(3, podium.size()); i++) {
                Evenement.Compte c = podium.get(i);
                for (String cmd : e.type.resultats()) {
                    commande(Textes.remplacer(cmd, "place", Integer.toString(i + 1), "caisses", Integer.toString(c.caisses)), c.nom);
                }
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(3, podium.size()); i++) {
                sb.append(i == 0 ? "" : ", ").append(place(i + 1)).append(' ').append(podium.get(i).nom).append(" (").append(podium.get(i).caisses).append(')');
            }
            ActionLog.write(plugin, "vagues", e.type.nom() + " finie -> " + e.ouvertes + " caisses ouvertes par " + podium.size()
                    + " joueur(s), dont " + e.rares + " rare(s) ; " + sb);
        }
        plugin.sauverJoueurs();
        publier();
        if (attente != null) {
            departAttente = tick + DELAI_ATTENTE;
        }
    }

    /** Ce que ses caisses ont donné à ce joueur pendant toute la Cargaison, additionné ; rien si « fin.gains » est vide. */
    private void envoyerSomme(Evenement.Compte c, String nom) {
        Player p = Bukkit.getPlayer(c.id);
        Textes t = plugin.textes();
        if (p == null || c.gains.vide() || !t.existe("fin.gains")) {
            return;
        }
        t.envoyer(p, "fin.gains", "nom", nom);
        for (String ligne : c.gains.lignes(t.texte("caisse.puce"), t.texte("fin.gains-entre"), Largeur.CHAT, Somme.ordre(plugin.reglages().sortes()))) {
            t.envoyerTexte(p, ligne);
        }
    }

    private String place(int rang) {
        return rang == 1 ? plugin.textes().texte("fin.premier") : rang + plugin.textes().texte("fin.suffixe");
    }

    private void commande(String cmd, String joueur) {
        String c = cmd.replace("{joueur}", joueur).replace("%player%", joueur);
        try {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c);
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Commande « " + c + " » : " + ex.getMessage());
        }
    }

    /**
     * Retire les caisses de la vague chez tout le monde ; « effet » : elles rétrécissent avant de partir. Le retrait final
     * est un seul paquet avec tous les numéros de la vague, le même pour tous : il ne dépend plus de ce que chacun voit,
     * une nouvelle vague peut commencer entre-temps sans rien laisser derrière.
     */
    private void retirerCaisses(boolean effet) {
        Evenement e = evenement;
        if (e == null) {
            return;
        }
        for (Caisse c : e.caisses) {
            if (c.etat == Caisse.Etat.OUVERTURE) {
                interrompre(c, null);
            }
        }
        parZone.clear();
        List<Integer> tous = new ArrayList<>();
        for (Caisse c : e.caisses) {
            if (c.rendu != null) {
                for (int id : c.rendu.tous) {
                    tous.add(id);
                }
            }
        }
        // les caisses encore là rétrécissent : un seul lot pour tout le monde (le jeu ignore les numéros qu'il n'a pas)
        List<Object> fins = new ArrayList<>();
        if (effet) {
            for (Caisse c : e.caisses) {
                if (c.rendu != null && c.etat != Caisse.Etat.OUVERTE && c.etat != Caisse.Etat.ATTENTE) {
                    for (Object o : c.rendu.corpsFin) {
                        if (o != null) {
                            fins.add(o);
                        }
                    }
                }
            }
        }
        List<Object> lotsFins = lots(fins);
        List<Vue> concernes = new ArrayList<>();
        for (Vue v : liste) {
            if (!v.corps.isEmpty() || !v.etiquettes.isEmpty() || !v.faisceaux.isEmpty() || !v.parachute.isEmpty()) {
                concernes.add(v);
                if (!v.corps.isEmpty()) {
                    for (Object l : lotsFins) {
                        envoyer(v, l);
                    }
                }
            }
            v.viderCaisses();
        }
        for (Caisse c : e.caisses) {
            c.etat = Caisse.Etat.OUVERTE;
        }
        if (tous.isEmpty() || concernes.isEmpty()) {
            return;
        }
        Object retrait = pont.retrait(tous.stream().mapToInt(Integer::intValue).toArray());
        Runnable envoi = () -> {
            for (Vue v : concernes) {
                if (v.joueur.isOnline()) {
                    envoyer(v, retrait);
                }
            }
        };
        if (effet) {
            // après le rétrécissement ; si le plugin s'arrête avant, fermer() le fait tout de suite
            Runnable[] differe = new Runnable[1];
            differe[0] = () -> {
                if (retraitsDifferes.remove(differe[0])) {
                    envoi.run();
                }
            };
            retraitsDifferes.add(differe[0]);
            planifier(tick + Fabrique.DUREE_FIN + 1, differe[0]);
        } else {
            envoi.run();
        }
    }

    /** Des paquets en lots que le jeu accepte (PAQUETS_PAR_LOT au plus chacun) ; aucun lot pour une liste vide. */
    private List<Object> lots(List<Object> paquets) {
        if (paquets.isEmpty()) {
            return List.of();
        }
        if (paquets.size() <= PAQUETS_PAR_LOT) {
            return List.of(pont.lot(paquets));
        }
        List<Object> l = new ArrayList<>(paquets.size() / PAQUETS_PAR_LOT + 1);
        for (int i = 0; i < paquets.size(); i += PAQUETS_PAR_LOT) {
            l.add(pont.lot(new ArrayList<>(paquets.subList(i, Math.min(paquets.size(), i + PAQUETS_PAR_LOT)))));
        }
        return l;
    }

    private void retirerStatue() {
        if (statue == null) {
            return;
        }
        for (Vue v : liste) {
            if (v.statue) {
                v.statue = false;
                envoyer(v, statue.retrait());
            }
        }
        statue = null;
    }

    // ------------------------------------------------------------------ ouverture

    /** Un clic sur une entité que le serveur ne connaît pas : une caisse ou une marque d'éditeur. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onClic(PlayerUseUnknownEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!e.isAttack() && e.getClickedRelativePosition() == null) {
            // un clic droit arrive deux fois, avec et sans position : un seul compte
            return;
        }
        Player p = e.getPlayer();
        int id = e.getEntityId();
        boolean coup = e.isAttack();
        plusTard(() -> clic(p, id, coup));
    }

    private void clic(Player p, int id, boolean coup) {
        Vue v = vues.get(p.getUniqueId());
        if (v == null || v.dernierClic == tick) {
            return;
        }
        if (editeur.clic(p, id, coup)) {
            v.dernierClic = tick;
            return;
        }
        Caisse c = parZone.get(id);
        if (c == null || evenement == null) {
            return;
        }
        v.dernierClic = tick;
        if (coup && frapperDedans(p, c)) {
            return;
        }
        ouvrir(p, c, coup);
    }

    /**
     * Un coup donné dans une caisse posée touche le joueur qui s'y colle ou s'y tient (un joueur Bedrock, dont le jeu ne
     * bute pas sur le bloc invisible) : la caisse ne sert pas de bouclier pendant une ouverture rare. Vrai si le coup est parti.
     */
    private boolean frapperDedans(Player auteur, Caisse c) {
        Reglages.Ecran ecran = plugin.reglages().ecran();
        if (!ecran.boiteSolide() || auteur.isDead()) {
            return false;
        }
        double demi = ecran.boiteLargeur() * c.sorte.taille() / 2 + 0.3, haut = ecran.boiteHauteur() * c.sorte.taille();
        Location oeil = auteur.getEyeLocation();
        Player cible = null;
        double mieux = 4.5 * 4.5;
        for (Player x : auteur.getWorld().getPlayers()) {
            if (x == auteur || x.isDead() || x.getGameMode() == GameMode.SPECTATOR || x.getGameMode() == GameMode.CREATIVE
                    || !auteur.canSee(x)) {
                continue;
            }
            Location l = x.getLocation();
            if (Math.abs(l.getX() - c.x) > demi || Math.abs(l.getZ() - c.z) > demi || l.getY() < c.y - 1.8 || l.getY() > c.y + haut) {
                continue;
            }
            double d2 = l.clone().add(0, 0.9, 0).distanceSquared(oeil);
            if (d2 < mieux) {
                mieux = d2;
                cible = x;
            }
        }
        if (cible == null) {
            return false;
        }
        auteur.attack(cible);
        return true;
    }

    /** Vrai si ce joueur est en train d'ouvrir une caisse rare : une seule à la fois. */
    private boolean ouvreDeja(UUID id) {
        Evenement e = evenement;
        if (e == null) {
            return false;
        }
        for (Caisse x : e.caisses) {
            if (x.etat == Caisse.Etat.OUVERTURE && id.equals(x.ouvreur)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Un clic sur une caisse posée. Une caisse ordinaire s'ouvre d'un clic ; une rare en gardant le clic droit dessus
     * (« ouverture » de sa sorte), sauf pour un joueur Bedrock, qui reste juste près d'elle. Trop tôt après la caisse
     * précédente, le temps qui reste s'affiche au milieu de l'écran : en gardant le clic, elle s'ouvre dès que c'est possible.
     */
    private void ouvrir(Player p, Caisse c, boolean coup) {
        Reglages reg = plugin.reglages();
        Vue v = vues.get(p.getUniqueId());
        if (c.etat == Caisse.Etat.OUVERTURE) {
            if (p.getUniqueId().equals(c.ouvreur)) {
                if (!coup) {
                    // il garde le clic droit : son jeu redit le clic tous les 4 ticks
                    c.dernierMaintien = tick;
                }
            } else {
                sousTitre(p, v, "caisse.prise", false, "joueur", c.nomOuvreur);
            }
            return;
        }
        if (ouvreDeja(p.getUniqueId())) {
            sousTitre(p, v, "caisse.une-seule", false);
            return;
        }
        if (!c.ouvrable() || !p.isOnline() || p.isDead() || !p.getWorld().getName().equals(reg.monde())) {
            return;
        }
        if (!p.hasPermission("shcargaison.use")) {
            return;
        }
        boolean bypass = p.hasPermission("shcargaison.bypass");
        GameMode mode = p.getGameMode();
        if (mode == GameMode.SPECTATOR || mode == GameMode.CREATIVE && !bypass) {
            return;
        }
        Location oeil = p.getEyeLocation();
        float k = c.sorte.taille();
        double dx = oeil.getX() - c.x, dy = oeil.getY() - (c.y + 0.5 * k), dz = oeil.getZ() - c.z;
        double portee = reg.ouverture().portee() + 0.75 * k;
        if (dx * dx + dy * dy + dz * dz > portee * portee) {
            return;
        }
        long maintenant = System.currentTimeMillis();
        Long libre = delais.get(p.getUniqueId());
        if (!bypass && libre != null && libre > maintenant) {
            sousTitre(p, v, "caisse.delai", false, "temps", Duree.dixiemes(libre - maintenant));
            if (v != null && tick >= v.prochainRefus) {
                v.prochainRefus = tick + 30;
                son(p, reg.sons().refus());
            }
            return;
        }
        if (c.sorte.ouverture() > 0) {
            boolean sansMaintien = v != null && v.bedrock;
            if (coup && !sansMaintien) {
                // un clic gauche ne se garde pas : il faut le clic droit
                sousTitre(p, v, "rare.maintenir", false, "duree", Duree.phrase(c.sorte.ouverture() * 50L));
                return;
            }
            commencerOuverture(p, c, sansMaintien);
        } else {
            donner(p, c);
        }
    }

    private void commencerOuverture(Player p, Caisse c, boolean sansMaintien) {
        c.etat = Caisse.Etat.OUVERTURE;
        c.ouvreur = p.getUniqueId();
        c.nomOuvreur = p.getName();
        c.finOuverture = tick + c.sorte.ouverture();
        c.prochaineBarre = tick;
        c.dernierMaintien = tick;
        c.sansMaintien = sansMaintien;
        c.pas = 0;
        Object texte = fabrique.etiquetteOuverture(c, p.getName(), barre(0, "rare"));
        for (Vue v : liste) {
            List<Object> l = new ArrayList<>(c.rendu.corpsLevee.length + 1);
            if (v.corps.get(c.rang)) {
                for (Object o : c.rendu.corpsLevee) {
                    if (o != null) {
                        l.add(o);
                    }
                }
            }
            if (v.etiquettes.get(c.rang) && texte != null) {
                l.add(texte);
            }
            if (!l.isEmpty()) {
                envoyer(v, pont.lot(l));
            }
        }
        World monde = p.getWorld();
        jouer(monde, new Location(monde, c.x, c.y + 0.5, c.z), plugin.reglages().sons().ouvertureRare());
    }

    /**
     * Chaque tick d'une ouverture de caisse rare : coupée si le joueur part, s'éloigne ou lâche le clic droit ; sinon sa barre
     * avance au milieu de son écran et sur l'étiquette de la caisse (vue de tous), avec un son à chaque seconde.
     */
    private void suivreOuverture(Caisse c, Reglages reg) {
        Player p = Bukkit.getPlayer(c.ouvreur);
        if (p == null || !p.isOnline() || p.isDead() || !p.getWorld().getName().equals(reg.monde())) {
            interrompre(c, null);
            return;
        }
        Location l = p.getLocation();
        double dx = l.getX() - c.x, dz = l.getZ() - c.z, dy = l.getY() - c.y;
        double max = reg.ouverture().eloignementMax() + 0.5 * (c.sorte.taille() - 1);
        if (dx * dx + dy * dy + dz * dz > max * max) {
            interrompre(c, "rare.loin");
            return;
        }
        if (!c.sansMaintien && tick - c.dernierMaintien > reg.ouverture().toleranceMaintien()) {
            interrompre(c, "rare.lachee");
            return;
        }
        if (tick >= c.finOuverture) {
            donner(p, c);
            return;
        }
        if (tick >= c.prochaineBarre) {
            c.prochaineBarre = tick + PAS_BARRE;
            int total = Math.max(1, c.sorte.ouverture());
            long reste = c.finOuverture - tick;
            String b = barre((total - reste) / (double) total, "rare");
            plugin.textes().sousTitre(p, c.sansMaintien ? "rare.ouverture-bedrock" : "rare.ouverture", PAS_BARRE * 3, "barre", b,
                    "temps", Duree.dixiemes(reste * 50));
            Object texte = fabrique.etiquetteOuverture(c, c.nomOuvreur, b);
            for (Vue v : liste) {
                if (v.etiquettes.get(c.rang)) {
                    envoyer(v, texte);
                }
            }
            int secondes = (int) ((total - reste) / 20);
            if (secondes > c.pas) {
                c.pas = secondes;
                Reglages.Son s = reg.sons().maintien();
                if (s.existe()) {
                    p.playSound(p.getLocation(), s.nom(), s.volume(), Math.min(2f, s.hauteur() * (1f + 0.25f * secondes)));
                }
            }
        }
    }

    /** Une ouverture de caisse rare s'arrête : la caisse redevient libre. « cle » : ce que le joueur lit au milieu de l'écran. */
    private void interrompre(Caisse c, String cle) {
        if (c.etat != Caisse.Etat.OUVERTURE) {
            return;
        }
        UUID ouvreur = c.ouvreur;
        c.etat = Caisse.Etat.POSEE;
        c.ouvreur = null;
        Object texte = fabrique.etiquetteNormale(c);
        for (Vue v : liste) {
            List<Object> l = new ArrayList<>(c.rendu.corpsRepos.length + 1);
            if (v.corps.get(c.rang)) {
                for (Object o : c.rendu.corpsRepos) {
                    if (o != null) {
                        l.add(o);
                    }
                }
            }
            if (v.etiquettes.get(c.rang) && texte != null) {
                l.add(texte);
            }
            if (!l.isEmpty()) {
                envoyer(v, pont.lot(l));
            }
        }
        Player p = ouvreur == null ? null : Bukkit.getPlayer(ouvreur);
        if (cle != null && p != null) {
            plugin.textes().sousTitre(p, cle, 40, "duree", Duree.phrase(c.sorte.ouverture() * 50L));
            son(p, plugin.reglages().sons().interruption());
        }
    }

    /** Le joueur qui ouvre une caisse rare prend un coup, meurt, part : l'ouverture s'arrête. */
    private void interrompreJoueur(UUID id, String cle) {
        Evenement e = evenement;
        if (e == null) {
            return;
        }
        for (Caisse c : e.caisses) {
            if (c.etat == Caisse.Etat.OUVERTURE && id.equals(c.ouvreur)) {
                interrompre(c, cle);
            }
        }
    }

    /** La caisse s'ouvre pour ce joueur : elle disparaît chez tout le monde et il reçoit ses lots. */
    private void donner(Player p, Caisse c) {
        Evenement e = evenement;
        Reglages reg = plugin.reglages();
        Textes t = plugin.textes();
        boolean rare = c.sorte.ouverture() > 0 || c.sorte.faisceau();
        c.etat = Caisse.Etat.OUVERTE;
        c.ouvreur = null;
        parZone.remove((Integer) c.rendu.zone);
        parZone.remove((Integer) c.rendu.solide);
        for (Vue v : liste) {
            List<Object> l = new ArrayList<>(8);
            List<Integer> retraits = new ArrayList<>();
            if (v.zones.get(c.rang)) {
                retraits.add(c.rendu.zone);
                if (c.rendu.solide >= 0) {
                    retraits.add(c.rendu.solide);
                }
                v.zones.clear(c.rang);
            }
            if (v.etiquettes.get(c.rang)) {
                retraits.add(c.rendu.etiquette);
                v.etiquettes.clear(c.rang);
            }
            if (v.faisceaux.get(c.rang) && c.rendu.faisceau >= 0) {
                retraits.add(c.rendu.faisceau);
                v.faisceaux.clear(c.rang);
            }
            if (v.corps.get(c.rang)) {
                for (Object o : c.rendu.corpsPop) {
                    if (o != null) {
                        l.add(o);
                    }
                }
            }
            envoyerTout(v, l, retraits);
        }
        planifier(tick + Fabrique.DUREE_POP, () -> {
            for (Vue v : liste) {
                if (v.corps.get(c.rang)) {
                    List<Object> l = new ArrayList<>(c.rendu.corpsFin.length);
                    for (Object o : c.rendu.corpsFin) {
                        if (o != null) {
                            l.add(o);
                        }
                    }
                    if (!l.isEmpty()) {
                        envoyer(v, pont.lot(l));
                    }
                }
            }
        });
        planifier(tick + Fabrique.DUREE_POP + Fabrique.DUREE_FIN + 1, () -> {
            for (Vue v : liste) {
                if (v.corps.get(c.rang) || v.parachute.get(c.rang)) {
                    v.corps.clear(c.rang);
                    v.parachute.clear(c.rang);
                    envoyer(v, c.rendu.toutRetrait);
                }
            }
            // partie de chez tout le monde : elle sort de la vague (sans effet si la vague a changé)
            c.parti = true;
            e.caisses.remove(c);
        });
        World monde = p.getWorld();
        Location l = new Location(monde, c.x, c.y + 0.5, c.z);
        if (rare) {
            // Le son de récompense d'une caisse rare n'est que pour celui qui l'a ouverte
            son(p, reg.sons().rareOuverte());
            t.sousTitre(p, "rare.reussie", 30);
            particules(monde, l, reg.particules().ouvertureRare());
        } else {
            jouer(monde, l, reg.sons().ouverture());
        }
        particules(monde, l, reg.particules().ouverture());

        List<Lot> lots = Tirage.tirer(c.sorte.lots(), c.sorte.parId(), c.sorte.lotsParCaisse(), LocalDate.now(PARIS), p::hasPermission,
                hasard);
        String source = e.nomLanceur != null && t.existe("caisse.source-lanceur")
                ? t.texte("caisse.source-lanceur", "nom", c.sorte.nom(), "lanceur", e.nomLanceur) : c.sorte.nom();
        t.envoyer(p, "caisse.titre", "source", source);
        String puce = t.texte("caisse.puce");
        Evenement.Compte compte = e.compter(p.getUniqueId(), p.getName(), rare, tick);
        StringBuilder journal = new StringBuilder();
        for (Lot lot : lots) {
            if (!lot.ligne().isEmpty()) {
                t.envoyerTexte(p, puce + lot.ligne());
            }
            // un lot sans nombre connu (plafond ou multiplicateur d'un autre plugin) : on regarde de combien il fait monter
            String mesure = lot.somme() == null ? "" : lot.somme().mesure();
            long avant = mesure.isEmpty() ? 0 : plugin.nombre(p, mesure);
            for (String cmd : lot.commandes()) {
                commande(cmd, p.getName());
            }
            for (Lot.Objet o : lot.objets()) {
                donnerObjet(p, new ItemStack(o.materiau(), o.nombre()));
            }
            compte.gains.ajouter(lot, mesure.isEmpty() ? 0 : plugin.nombre(p, mesure) - avant);
            journal.append(journal.isEmpty() ? "" : ", ").append(lot.ligne().isEmpty() ? lot.id() : Textes.brut(lot.ligne()));
        }
        long maintenant = System.currentTimeMillis(), delai = reg.ouverture().delaiJoueur();
        delais.put(p.getUniqueId(), maintenant + delai);
        Vue vue = vues.get(p.getUniqueId());
        if (vue != null && delai > 0 && !p.hasPermission("shcargaison.bypass")) {
            // le délai jusqu'à la prochaine caisse, en barre d'action (voir afficherDelais)
            vue.debutDelai = maintenant;
            vue.finDelai = maintenant + delai;
        }
        plugin.joueurs().caisse(p.getUniqueId(), p.getName(), rare);
        ActionLog.write(plugin, "caisses", p.getName() + " -> " + c.sorte.nom() + " (" + journal + ")");
        publier();
    }

    private void donnerObjet(Player p, ItemStack objet) {
        Dons.donner(p, objet);
    }

    // ------------------------------------------------------------------ fusées

    /** Un joueur lance une fusée de Cargaison qu'il tient dans cette main. */
    void fusee(Player p, EquipmentSlot main, String id) {
        Reglages reg = plugin.reglages();
        Textes t = plugin.textes();
        Reglages.Fusee f = reg.fusees().get(id);
        if (f == null || !p.isOnline()) {
            return;
        }
        ItemStack tenu = p.getInventory().getItem(main);
        if (!id.equals(plugin.fusees().id(tenu))) {
            return;
        }
        if (!p.hasPermission("shcargaison.fusee")) {
            t.envoyer(p, "fusee.permission");
            return;
        }
        if (evenement != null || attente != null) {
            t.envoyer(p, "fusee.en-cours");
            return;
        }
        Reglages.Type type = reg.type(f.type());
        int connectes = Bukkit.getOnlinePlayers().size();
        int minimum = Math.max(f.joueursMinimum(), type.joueursMinimum());
        if (connectes < minimum) {
            t.envoyer(p, "fusee.joueurs", "minimum", Integer.toString(minimum), "connectes", Integer.toString(connectes));
            return;
        }
        long maintenant = System.currentTimeMillis();
        if (derniereFusee > 0 && maintenant < derniereFusee + f.delai()) {
            t.envoyer(p, "fusee.delai", "temps", Duree.phrase(derniereFusee + f.delai() - maintenant));
            return;
        }
        Depart d = lancer(type, p, p, false);
        if (d != Depart.LANCEE) {
            t.envoyer(p, "fusee.refus");
            return;
        }
        tenu.setAmount(tenu.getAmount() - 1);
        p.getInventory().setItem(main, tenu.getAmount() <= 0 ? null : tenu);
        derniereFusee = maintenant;
        Location l = p.getLocation().add(0, 1, 0);
        jouer(p.getWorld(), l, reg.sons().fusee());
        particules(p.getWorld(), l, reg.particules().fusee());
        t.envoyer(p, "fusee.lancee", "nom", type.nom());
        ActionLog.write(plugin, "fusees", p.getName() + " -> fusée " + f.id() + " (" + type.nom() + ")");
    }

    // ------------------------------------------------------------------ joueurs

    private void arrivee(Player p) {
        UUID id = p.getUniqueId();
        Vue v = new Vue(p, tours++);
        v.pret = tick + plugin.reglages().ecran().reprise();
        v.bedrock = bedrock(p);
        Vue ancienne = vues.put(id, v);
        if (ancienne != null) {
            liste.remove(ancienne);
        }
        liste.add(v);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        plusTard(() -> {
            if (p.isOnline()) {
                arrivee(p);
                if (plugin.joueurs().aEnAttente(p.getUniqueId())) {
                    // trois secondes après l'arrivée, quand les autres plugins ont chargé le joueur
                    planifier(tick + 60, () -> recompensesEnAttente(p));
                }
            }
        });
    }

    /** Les récompenses de meilleur collecteur gagnées pendant qu'il n'était plus là. */
    private void recompensesEnAttente(Player p) {
        if (!p.isOnline()) {
            return;
        }
        List<Joueurs.Attente> a = plugin.joueurs().prendreAttente(p.getUniqueId());
        if (a.isEmpty()) {
            return;
        }
        Textes t = plugin.textes();
        for (Joueurs.Attente r : a) {
            t.envoyer(p, "fin.meilleur", "nom", r.evenement(), "caisses", r.caisses());
            for (String cmd : r.commandes()) {
                commande(cmd, p.getName());
            }
            ActionLog.write(plugin, "vagues", p.getName() + " -> récompense du meilleur collecteur (" + r.evenement() + ") donnée à sa connexion");
        }
        plugin.sauverJoueurs();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        plusTard(() -> {
            interrompreJoueur(id, null);
            editeur.quitter(id);
            Vue v = vues.get(id);
            if (v != null && v.joueur == p) {
                vues.remove(id);
                liste.remove(v);
                dansArene.remove(id);
            }
        });
    }

    /** Le jeu oublie toutes ses entités en changeant de monde : on les lui retire quand même, puis on repart de zéro. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onMonde(PlayerChangedWorldEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        plusTard(() -> {
            interrompreJoueur(id, null);
            Vue v = vues.get(id);
            if (v != null) {
                toutRetirer(v);
                v.pret = Math.max(v.pret, tick + plugin.reglages().ecran().reprise());
                v.aRevoir = true;
            }
        });
    }

    /** Une téléportation, une mort : ce que le joueur a reçu a pu se perdre, tout lui est retiré puis renvoyé. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        plusTard(() -> {
            Vue v = vues.get(id);
            if (v != null) {
                toutRetirer(v);
                v.aRevoir = true;
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        plusTard(() -> {
            Vue v = vues.get(id);
            if (v != null) {
                toutRetirer(v);
                v.pret = Math.max(v.pret, tick + plugin.reglages().ecran().reprise());
                v.aRevoir = true;
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onMort(PlayerDeathEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        plusTard(() -> interrompreJoueur(id, null));
    }

    /** Le jeu du joueur a fini de charger le monde : tout part maintenant. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onCharge(PlayerClientLoadedWorldEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        plusTard(() -> {
            Vue v = vues.get(id);
            if (v != null) {
                v.pret = tick;
                v.aRevoir = true;
            }
        });
    }

    /** Un coup d'un joueur (ou de sa flèche) coupe l'ouverture d'une caisse rare. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCoup(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victime)) {
            return;
        }
        Player auteur = null;
        if (e.getDamager() instanceof Player p) {
            auteur = p;
        } else if (e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Player p) {
            auteur = p;
        }
        if (auteur == null || auteur == victime) {
            return;
        }
        UUID id = victime.getUniqueId();
        plusTard(() -> interrompreJoueur(id, "rare.coup"));
    }

    // ------------------------------------------------------------------ ce que voit un joueur

    private void joueur(Vue v, Reglages reg) {
        Player p = v.joueur;
        Location l = p.getLocation();
        World w = l.getWorld();
        boolean arene = w != null && w.getName().equals(reg.monde());
        if (!arene) {
            if (v.dansArene || v.voitQuelqueChose()) {
                toutRetirer(v);
            }
            v.dansArene = false;
            dansArene.remove(v.uuid);
            v.aRevoir = false;
            return;
        }
        boolean bouge = !v.dansArene || distance2(l, v) >= 1.0;
        if (!v.aRevoir && !bouge && tick < v.prochain) {
            return;
        }
        v.dansArene = true;
        dansArene.add(v.uuid);
        v.aRevoir = false;
        v.px = l.getX();
        v.py = l.getY();
        v.pz = l.getZ();
        v.prochain = tick + reg.ecran().periode() * 4L;
        if (tick < v.pret) {
            v.prochain = v.pret;
            return;
        }
        List<Object> lot = new ArrayList<>();
        List<Integer> retraits = new ArrayList<>();
        Evenement e = evenement;
        if (e != null) {
            for (Caisse c : e.caisses) {
                if (c.rendu != null) {
                    voir(v, c, lot, retraits);
                }
            }
        }
        if (statue != null) {
            double d = reg.statue().distance();
            boolean voulu = statue.distance2(v.px, v.py, v.pz) <= d * d && chunk(v, statue.x, statue.z);
            if (voulu && !v.statue) {
                lot.addAll(statue.apparition());
                v.statue = true;
            } else if (!voulu && v.statue && statue.distance2(v.px, v.py, v.pz) > (d + 8) * (d + 8)) {
                envoyer(v, statue.retrait());
                v.statue = false;
            }
        }
        editeur.voir(v, lot, retraits);
        envoyerTout(v, lot, retraits);
    }

    private static double distance2(Location l, Vue v) {
        double dx = l.getX() - v.px, dy = l.getY() - v.py, dz = l.getZ() - v.pz;
        return dx * dx + dy * dy + dz * dz;
    }

    private static boolean chunk(Vue v, double x, double z) {
        return v.joueur.isChunkSent(Chunk.getChunkKey((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4));
    }

    /**
     * Ce que le joueur doit voir de cette caisse, comparé à ce qu'il a : les apparitions vont dans « lot », les numéros à
     * retirer dans « retraits ». Une marge de quelques blocs évite qu'une caisse clignote à la limite.
     */
    private void voir(Vue v, Caisse c, List<Object> lot, List<Integer> retraits) {
        Reglages.Ecran ecran = plugin.reglages().ecran();
        Caisse.Rendu r = c.rendu;
        int rang = c.rang;
        double d2 = c.distance2(v.px, v.py, v.pz);
        boolean vivante = c.etat == Caisse.Etat.CHUTE || c.etat == Caisse.Etat.POSEE || c.etat == Caisse.Etat.OUVERTURE;
        boolean posee = c.etat == Caisse.Etat.POSEE || c.etat == Caisse.Etat.OUVERTURE;
        boolean charge = chunk(v, c.x, c.z);
        // les dernières caisses (révélées) se voient de plus loin
        double dist = c.revelee ? Math.max(ecran.distance(), ecran.distanceRevelation()) : ecran.distance(), marge = 4;

        // le corps, avec le parachute pendant la chute et la zone cliquable une fois posée
        if (v.corps.get(rang)) {
            if (!vivante || d2 > (dist + marge) * (dist + marge)) {
                retraits.addAll(ids(r.corps));
                if (v.parachute.get(rang)) {
                    retraits.addAll(ids(r.parachute));
                }
                if (v.zones.get(rang)) {
                    retraits.add(r.zone);
                    if (r.solide >= 0) {
                        retraits.add(r.solide);
                    }
                }
                v.corps.clear(rang);
                v.parachute.clear(rang);
                v.enHaut.clear(rang);
                v.zones.clear(rang);
            }
        } else if (vivante && charge && d2 <= dist * dist) {
            boolean haut = c.etat == Caisse.Etat.CHUTE && tick <= c.depart + RETARD_CHUTE;
            for (int i = 0; i < r.corps.length; i++) {
                lot.add(haut ? r.corpsHaut[i] : r.corpsSol[i]);
                if (r.corpsDonnees[i] != null) {
                    lot.add(r.corpsDonnees[i]);
                }
            }
            if (haut) {
                for (int i = 0; i < r.parachute.length; i++) {
                    lot.add(r.paraHaut[i]);
                    if (r.paraDonnees[i] != null) {
                        lot.add(r.paraDonnees[i]);
                    }
                }
                if (r.parachute.length > 0) {
                    v.parachute.set(rang);
                }
                v.enHaut.set(rang);
            }
            if (c.revelee) {
                for (Object o : r.corpsRevele) {
                    if (o != null) {
                        lot.add(o);
                    }
                }
            }
            if (c.etat == Caisse.Etat.OUVERTURE) {
                for (Object o : r.corpsLevee) {
                    if (o != null) {
                        lot.add(o);
                    }
                }
            }
            v.corps.set(rang);
            v.apparu(rang, tick);
            long quand = tick;
            planifier(tick + DELAI_OBJET, () -> reveler(v, c, quand));
            if (haut) {
                planifier(tick + DELAI_MOUVEMENT, () -> glisser(v, c, quand));
            }
        }
        // posée : le parachute se replie puis part, chez ce joueur
        if (posee && v.parachute.get(rang) && !v.replies.get(rang)) {
            for (Object o : r.paraRepli) {
                if (o != null) {
                    lot.add(o);
                }
            }
            v.replies.set(rang);
            v.enHaut.clear(rang);
            long quand = v.apparu(rang);
            planifier(tick + Fabrique.DUREE_REPLI + 1, () -> {
                if (v.parachute.get(rang) && v.apparu(rang) == quand && c.rendu != null) {
                    v.parachute.clear(rang);
                    envoyer(v, c.rendu.paraRetrait);
                }
            });
        }
        if (v.corps.get(rang) && posee && !v.zones.get(rang)) {
            lot.add(r.zoneAjout);
            if (r.zoneDonnees != null) {
                lot.add(r.zoneDonnees);
            }
            if (r.solide >= 0) {
                lot.add(r.solideAjout);
                if (r.solideDonnees != null) {
                    lot.add(r.solideDonnees);
                }
                if (r.solideTaille != null) {
                    lot.add(r.solideTaille);
                }
            }
            v.zones.set(rang);
        }

        // l'étiquette
        double dt = ecran.distanceTexte();
        if (v.etiquettes.get(rang)) {
            if (!posee || d2 > (dt + marge) * (dt + marge)) {
                retraits.add(r.etiquette);
                v.etiquettes.clear(rang);
            }
        } else if (posee && charge && dt > 0 && d2 <= dt * dt) {
            lot.add(r.etiquetteAjout);
            Object donnees = r.etiquetteCourante;
            if (donnees != null) {
                lot.add(donnees);
            }
            v.etiquettes.set(rang);
        }

        // le faisceau
        double df = c.revelee ? Math.max(ecran.distanceFaisceau(), ecran.distanceRevelation()) : ecran.distanceFaisceau();
        boolean faisceau = c.aFaisceau() && r.faisceau >= 0;
        if (v.faisceaux.get(rang)) {
            if (!faisceau || d2 > (df + marge) * (df + marge)) {
                retraits.add(r.faisceau);
                v.faisceaux.clear(rang);
            }
        } else if (faisceau && charge && df > 0 && d2 <= df * df) {
            lot.add(r.faisceauAjout);
            if (r.faisceauDonnees != null) {
                lot.add(r.faisceauDonnees);
            }
            v.faisceaux.set(rang);
        }
    }

    /** La chute chez ce joueur : la caisse et son parachute glissent jusqu'au sol, quatre ticks après leur apparition. */
    private void glisser(Vue v, Caisse c, long quand) {
        if (!v.joueur.isOnline() || !v.enHaut.get(c.rang) || v.apparu(c.rang) != quand || c.rendu == null) {
            return;
        }
        List<Object> l = new ArrayList<>(c.rendu.corpsChute.length + c.rendu.paraChute.length);
        Collections.addAll(l, c.rendu.corpsChute);
        if (v.parachute.get(c.rang)) {
            Collections.addAll(l, c.rendu.paraChute);
        }
        envoyer(v, pont.lot(l));
    }

    /** L'objet des displays d'une caisse, deux ticks après qu'elle est apparue chez ce joueur, s'il la voit encore. */
    private void reveler(Vue v, Caisse c, long quand) {
        if (!v.joueur.isOnline() || !v.corps.get(c.rang) || v.apparu(c.rang) != quand || c.rendu == null) {
            return;
        }
        List<Object> l = new ArrayList<>(4);
        for (Object o : c.rendu.corpsObjets) {
            if (o != null) {
                l.add(o);
            }
        }
        if (v.parachute.get(c.rang)) {
            for (Object o : c.rendu.paraObjets) {
                if (o != null) {
                    l.add(o);
                }
            }
        }
        if (!l.isEmpty()) {
            envoyer(v, pont.lot(l));
        }
    }

    private static List<Integer> ids(int[] a) {
        List<Integer> l = new ArrayList<>(a.length);
        for (int x : a) {
            l.add(x);
        }
        return l;
    }

    /** Retire chez ce joueur tout ce qu'il voit du plugin. */
    private void toutRetirer(Vue v) {
        List<Object> l = new ArrayList<>();
        Evenement e = evenement;
        if (e != null) {
            for (Caisse c : e.caisses) {
                if (c.rendu != null && (v.corps.get(c.rang) || v.etiquettes.get(c.rang) || v.faisceaux.get(c.rang) || v.parachute.get(c.rang))) {
                    l.add(c.rendu.toutRetrait);
                }
            }
        }
        v.viderCaisses();
        if (v.statue && statue != null) {
            l.add(statue.retrait());
        }
        v.statue = false;
        editeur.toutRetirer(v, l);
        if (!l.isEmpty()) {
            envoyer(v, pont.lot(l));
        }
    }

    private void envoyerStatue(List<Object> paquetsStatue) {
        if (paquetsStatue.isEmpty()) {
            return;
        }
        Object p = pont.lot(new ArrayList<>(paquetsStatue));
        for (Vue v : liste) {
            if (v.statue) {
                envoyer(v, p);
            }
        }
    }

    // ------------------------------------------------------------------ envoi

    void envoyer(Vue v, Object paquet) {
        if (paquet == null) {
            return;
        }
        if (v.connexion == null) {
            v.connexion = pont.connexion(v.joueur);
            if (v.connexion == null) {
                return;
            }
        }
        pont.envoyer(v.connexion, paquet);
        paquets[tranche]++;
    }

    /** Les retraits d'abord, puis les apparitions, dans un même lot que le jeu applique d'un coup. */
    void envoyerTout(Vue v, List<Object> lot, List<Integer> retraits) {
        if (lot.isEmpty() && retraits.isEmpty()) {
            return;
        }
        List<Object> tout = new ArrayList<>(lot.size() + 1);
        if (!retraits.isEmpty()) {
            tout.add(pont.retrait(retraits.stream().mapToInt(Integer::intValue).toArray()));
        }
        for (Object o : lot) {
            if (o != null) {
                tout.add(o);
            }
        }
        for (Object l : lots(tout)) {
            envoyer(v, l);
        }
    }

    Vue vue(Player p) {
        return vues.get(p.getUniqueId());
    }

    /** Un même message à tous les joueurs : converti une fois en paquet, le même pour tous (un par un sinon). */
    void diffuser(net.kyori.adventure.text.Component texte) {
        Object paquet = pont.chat(texte);
        for (Vue v : liste) {
            if (paquet != null) {
                envoyer(v, paquet);
            } else {
                v.joueur.sendMessage(texte);
            }
        }
    }

    List<Vue> vues() {
        return liste;
    }

    // ------------------------------------------------------------------ effets

    /** Au milieu de l'écran (sous-titre) ; sans « force », pas plus d'un tous les 4 ticks pour ce joueur. */
    private void sousTitre(Player p, Vue v, String cle, boolean force, String... remplacements) {
        if (v != null && !force) {
            if (tick < v.prochainSousTitre) {
                return;
            }
            v.prochainSousTitre = tick + 4;
        }
        plugin.textes().sousTitre(p, cle, 15, remplacements);
    }

    /** Une barre de dix cases remplie à « fait » (de 0 à 1), avec « cle.barre-pleine » et « cle.barre-vide » de messages.yml. */
    private String barre(double fait, String cle) {
        Textes t = plugin.textes();
        int n = (int) Math.max(0, Math.min(10, Math.round(10 * fait)));
        return t.texte(cle + ".barre-pleine").repeat(n) + t.texte(cle + ".barre-vide").repeat(10 - n);
    }

    /**
     * Le délai avant la prochaine caisse de chaque joueur de l'arène, en barre d'action après chaque caisse ouverte, puis
     * « prête » quand il peut en ouvrir une autre.
     */
    private void afficherDelais() {
        long maintenant = System.currentTimeMillis();
        Textes t = plugin.textes();
        for (Vue v : liste) {
            if (v.finDelai == 0) {
                continue;
            }
            if (!v.dansArene || !v.joueur.isOnline()) {
                v.finDelai = 0;
                continue;
            }
            long reste = v.finDelai - maintenant;
            if (reste > 0) {
                double fait = 1 - reste / (double) Math.max(1, v.finDelai - v.debutDelai);
                t.barreAction(v.joueur, "caisse.attente", "barre", barre(fait, "caisse"), "temps", Duree.dixiemes(reste));
            } else {
                v.finDelai = 0;
                t.barreAction(v.joueur, "caisse.prete");
            }
        }
    }

    /** Fin de la Cargaison : plus de délai affiché (la suivante ne doit pas commencer par un « prête »). */
    private void oublierDelais() {
        for (Vue v : liste) {
            v.finDelai = 0;
        }
    }

    private static void son(Player p, Reglages.Son s) {
        if (s != null && s.existe()) {
            p.playSound(p.getLocation(), s.nom(), s.volume(), s.hauteur());
        }
    }

    /** Un joueur Bedrock (Geyser) : identifiant Floodgate, ou pseudo qui commence par « ouverture.prefixe-bedrock ». */
    private boolean bedrock(Player p) {
        if (p.getUniqueId().getMostSignificantBits() == 0L) {
            return true;
        }
        String prefixe = plugin.reglages().ouverture().prefixeBedrock();
        return !prefixe.isEmpty() && p.getName().startsWith(prefixe);
    }

    /** Vrai si ce joueur était dans l'arène à son dernier passage (lisible de n'importe quel fil). */
    boolean estDansArene(UUID id) {
        return dansArene.contains(id);
    }

    private static void jouer(World monde, Location l, Reglages.Son s) {
        if (s != null && s.existe()) {
            monde.playSound(l, s.nom(), s.volume(), s.hauteur());
        }
    }

    private static void particules(World monde, Location l, Reglages.Particule p) {
        if (p != null && p.nombre() > 0) {
            monde.spawnParticle(p.type(), l, p.nombre(), p.etalement(), p.etalement(), p.etalement(), 0.02);
        }
    }

    // ------------------------------------------------------------------ placeholders

    /** Refait ce que lisent les placeholders. */
    void publier() {
        Evenement e = evenement;
        if (e == null) {
            instantane = Instantane.VIDE;
            return;
        }
        long maintenant = System.currentTimeMillis();
        long fin = e.pause ? e.finPause : e.finVague;
        long largage = !e.pause && e.larguees < e.prevues && e.prochainLargage < e.finLargages
                ? maintenant + Math.max(0, e.prochainLargage - tick) * 50 : -1;
        List<Evenement.Compte> classement = e.classement();
        instantane = new Instantane(true, e.type.nom(), e.vague, e.type.vagues(), e.pause, e.restantes(), e.prevues, e.auSol(),
                maintenant + Math.max(0, fin - tick) * 50, largage, e.nomLanceur == null ? "" : e.nomLanceur,
                List.copyOf(classement.subList(0, Math.min(3, classement.size()))));
    }

    /** L'état pour /shcargaison info, sur le fil principal. */
    String etat() {
        Evenement e = evenement;
        if (e == null) {
            return attente == null ? "" : "attente " + attente.type.id();
        }
        return String.format(Locale.ROOT, "%s, vague %d/%d%s, %d au sol, %d/%d ouvertes (%d prévues pour %d joueur(s)), %d largage(s), %d en tout",
                e.type.id(), e.vague, e.type.vagues(), e.pause ? " (pause)" : "", e.auSol(), e.ouvertesVague, e.larguees, e.prevues,
                e.maxJoueurs, e.largages, e.ouvertes);
    }

    /** À l'arrêt du plugin : tout est retiré chez chaque joueur. */
    void fermer() {
        Evenement e = evenement;
        if (e != null) {
            ActionLog.write(plugin, "admin", "Console -> arrêt du serveur pendant " + e.type.id() + " (vague " + e.vague + ")");
        }
        // les retraits de fin de vague pas encore partis : ce qu'ils retirent n'est plus noté dans les vues
        for (Runnable r : new ArrayList<>(retraitsDifferes)) {
            try {
                r.run();
            } catch (Throwable ex) {
                // le joueur part de toute façon
            }
        }
        for (Vue v : liste) {
            try {
                toutRetirer(v);
            } catch (Throwable ex) {
                // le joueur part de toute façon
            }
        }
        editeur.fermer();
        evenement = null;
        statue = null;
        dansArene.clear();
        instantane = Instantane.VIDE;
    }
}
