package org.Cry_Legende.sHCargaison;

import org.bukkit.entity.Player;

import java.util.BitSet;
import java.util.UUID;

/** Ce qu'un joueur connecté voit en ce moment. Lu et modifié sur le fil principal seulement. */
final class Vue {

    final Player joueur;
    final UUID uuid;
    /** Sa connexion, cherchée une fois : chaque envoi y va tout droit. */
    Object connexion;
    /** Décale les passages des joueurs les uns par rapport aux autres. */
    final int tour;

    /** Est dans le monde de l'arène à son dernier passage. */
    boolean dansArene;
    /** Où il était à son dernier passage : rien n'est recalculé tant qu'il n'a pas bougé d'un bloc. */
    double px, py, pz;
    /** À repasser sans attendre : arrivée, caisses qui tombent, réglages changés. */
    boolean aRevoir = true;
    /** Prochain passage même sans mouvement : un chunk qui arrive. */
    long prochain;
    /** Rien ne lui est envoyé avant ce tick : son jeu finit de charger (arrivée, mort, changement de monde). */
    long pret;

    /** Les caisses de la vague qu'il voit, par rang : le corps (et la zone cliquable), le parachute, l'étiquette, le faisceau. */
    final BitSet corps = new BitSet(), enHaut = new BitSet(), parachute = new BitSet(), replies = new BitSet(), zones = new BitSet(),
            etiquettes = new BitSet(), faisceaux = new BitSet();
    /** Tick où il a reçu le corps de chaque caisse. */
    long[] apparu = new long[128];
    /** La statue du lanceur. */
    boolean statue;
    /** Éditeur : les marques d'emplacements qu'il voit, par rang. */
    final BitSet marques = new BitSet();
    /** Dernier tick où un de ses clics a compté : un clic droit arrive en deux paquets. */
    long dernierClic = -1;
    /** Joueur Bedrock : il ouvre une caisse rare sans garder le clic. */
    boolean bedrock;
    /** Pas de nouveau sous-titre ni de son de refus avant ces ticks : un clic gardé arrive tous les 4 ticks. */
    long prochainSousTitre, prochainRefus;
    /** Le délai jusqu'à sa prochaine caisse, affiché en barre d'action (millisecondes) ; finDelai 0 = rien à afficher. */
    long debutDelai, finDelai;

    Vue(Player joueur, int tour) {
        this.joueur = joueur;
        this.uuid = joueur.getUniqueId();
        this.tour = tour;
    }

    void apparu(int rang, long tick) {
        if (rang >= apparu.length) {
            apparu = java.util.Arrays.copyOf(apparu, Math.max(rang + 1, apparu.length * 2));
        }
        apparu[rang] = tick;
    }

    long apparu(int rang) {
        return rang < apparu.length ? apparu[rang] : -1;
    }

    /** Oublie toutes les caisses (nouvelle vague ou tout a été retiré chez lui). */
    void viderCaisses() {
        corps.clear();
        enHaut.clear();
        parachute.clear();
        replies.clear();
        zones.clear();
        etiquettes.clear();
        faisceaux.clear();
    }

    boolean voitQuelqueChose() {
        return !corps.isEmpty() || !etiquettes.isEmpty() || !faisceaux.isEmpty() || statue || !marques.isEmpty();
    }
}
