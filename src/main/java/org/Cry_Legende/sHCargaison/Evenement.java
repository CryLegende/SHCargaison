package org.Cry_Legende.sHCargaison;

import com.destroystokyo.paper.profile.PlayerProfile;

import java.util.ArrayList;
import java.util.Comparator;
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
    List<Caisse> caisses = List.of();
    int largagesFaits;
    long prochainLargage;
    boolean revelationFaite;
    int poseesVague;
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

    /** Les caisses de la vague pas encore ouvertes, largages à venir compris. */
    int restantes() {
        int n = 0;
        for (Caisse c : caisses) {
            if (c.restante()) {
                n++;
            }
        }
        return n;
    }

    /** Les caisses tombées et pas encore ouvertes (en chute, posées, en ouverture). */
    int aTerre() {
        int n = 0;
        for (Caisse c : caisses) {
            if (c.etat == Caisse.Etat.CHUTE || c.etat == Caisse.Etat.POSEE || c.etat == Caisse.Etat.OUVERTURE) {
                n++;
            }
        }
        return n;
    }

    /** Une caisse ouverte par ce joueur. */
    void compter(UUID id, String nom, boolean rare, long tick) {
        Compte c = comptes.computeIfAbsent(id, k -> new Compte(k, nom));
        c.nom = nom;
        c.caisses++;
        if (rare) {
            c.rares++;
        }
        c.quand = tick;
        ouvertes++;
        if (rare) {
            rares++;
        }
    }

    /** Les joueurs du plus grand nombre de caisses au plus petit ; à égalité, celui qui l'a atteint le premier. */
    List<Compte> classement() {
        List<Compte> l = new ArrayList<>(comptes.values());
        l.sort(Comparator.comparingInt((Compte c) -> c.caisses).reversed().thenComparingLong(c -> c.quand));
        return l;
    }
}
