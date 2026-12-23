package org.Cry_Legende.sHCargaison;

import com.destroystokyo.paper.profile.PlayerProfile;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Une Cargaison en cours : son type, son lanceur, sa vague, ses caisses et ce que chacun a ouvert. Fil principal seulement, sauf les comptes. */
final class Evenement {

    /** Ce qu'un joueur a ouvert pendant la Cargaison ; « quand » : le tick où il a atteint son nombre, pour départager. */
    static final class Compte {
        final UUID id;
        volatile String nom;
        volatile int caisses, rares;
        volatile long quand;
        /** Ce que ses caisses lui ont donné, additionné. Fil principal seulement. */
        final Somme gains = new Somme();

        Compte(UUID id, String nom) {
            this.id = id;
            this.nom = nom;
        }
    }

    final Reglages.Type type;
    final UUID lanceur;
    final String nomLanceur;
    final PlayerProfile profilLanceur;
    final long debutMs;

    int vague;
    boolean pause;
    long finPause;
    long debutVague, finVague;
    /** Plus aucun largage à partir de ce tick : le temps d'ouvrir les dernières caisses avant la fin de la vague. */
    long finLargages;
    /**
     * Les caisses de la vague encore là : en attente de partir, en chute, posées, en ouverture, ou ouvertes le temps de leur
     * disparition. Une caisse partie de chez tout le monde en sort.
     */
    List<Caisse> caisses = new ArrayList<>();
    /** Caisses par joueur de la vague (tiré entre les deux du type) et le plus de joueurs vus dans l'arène pendant la vague. */
    double parJoueur;
    int maxJoueurs;
    /** Caisses prévues pour la vague : elles suivent les joueurs de l'arène, sans jamais baisser. */
    int prevues;
    /** Caisses de la vague déjà larguées, ouvertes, perdues (impossibles à fabriquer) ; largages faits. */
    int larguees, ouvertesVague, perdues, largages;
    /** Caisses larguées de chaque sorte (sauf la première), pour garder leur part exacte. */
    final Map<String, Integer> parSorte = new HashMap<>();
    long prochainLargage;
    /** Le sol s'est vidé depuis le dernier largage : le suivant a déjà été avancé. */
    boolean videNote;
    boolean revelationFaite;
    /** Ce que chacun a ouvert pendant toute la Cargaison (toutes vagues) : lu aussi par PlaceholderAPI. */
    final Map<UUID, Compte> comptes = new ConcurrentHashMap<>();
    int ouvertes, rares;

    Evenement(Reglages.Type type, UUID lanceur, String nomLanceur, PlayerProfile profilLanceur) {
        this.type = type;
        this.lanceur = lanceur;
        this.nomLanceur = nomLanceur;
        this.profilLanceur = profilLanceur;
        this.debutMs = System.currentTimeMillis();
    }

    boolean parUnJoueur() {
        return lanceur != null;
    }

    /** Les caisses de la vague pas encore ouvertes, celles des largages à venir comprises. */
    int restantes() {
        return Math.max(0, prevues - ouvertesVague - perdues);
    }

    /** Les caisses encore à prendre en ce moment : sur le point de partir, en chute, posées ou en ouverture. */
    int enJeu() {
        int n = 0;
        for (Caisse c : caisses) {
            if (c.restante()) {
                n++;
            }
        }
        return n;
    }

    /** Les caisses posées et pas encore ouvertes. */
    int auSol() {
        int n = 0;
        for (Caisse c : caisses) {
            if (c.etat == Caisse.Etat.POSEE || c.etat == Caisse.Etat.OUVERTURE) {
                n++;
            }
        }
        return n;
    }

    /** Une caisse ouverte par ce joueur ; rend son compte, où ses lots s'additionnent. */
    Compte compter(UUID id, String nom, boolean rare, long tick) {
        Compte c = comptes.computeIfAbsent(id, k -> new Compte(k, nom));
        c.nom = nom;
        c.caisses++;
        if (rare) {
            c.rares++;
        }
        c.quand = tick;
        ouvertes++;
        ouvertesVague++;
        if (rare) {
            rares++;
        }
        return c;
    }

    /** Les joueurs du plus grand nombre de caisses au plus petit ; à égalité, celui qui l'a atteint le premier. */
    List<Compte> classement() {
        List<Compte> l = new ArrayList<>(comptes.values());
        l.sort(Comparator.comparingInt((Compte c) -> c.caisses).reversed().thenComparingLong(c -> c.quand));
        return l;
    }
}
