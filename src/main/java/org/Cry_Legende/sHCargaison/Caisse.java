package org.Cry_Legende.sHCargaison;

import java.util.UUID;

/**
 * Une caisse d'une vague, de sa chute à son ouverture. Ses paquets sont faits une fois (voir {@link Fabrique}) : ce sont
 * les mêmes pour chaque joueur qui la voit. Lue et modifiée sur le fil principal seulement.
 */
final class Caisse {

    enum Etat {ATTENTE, CHUTE, POSEE, OUVERTURE, OUVERTE}

    /** Rang dans la vague : sert d'indice dans ce que voit chaque joueur. */
    final int rang;
    final Emplacements.Place place;
    final Reglages.Sorte sorte;
    /** Largage où elle tombe (0 = le premier). */
    final int largage;
    /** Centre du bloc, pieds de la caisse. */
    final double x, y, z;
    /** Le sens de la caisse, un quart de tour au hasard : l'avant ne regarde pas partout du même côté. */
    final float yaw;
    /** Le thème en cours quand elle est partie, vide sans thème : elle le garde, même s'il change avant qu'on l'ouvre. */
    final String theme;

    Etat etat = Etat.ATTENTE;
    /** Tick où elle a commencé à tomber. */
    long depart;
    /** Tick où elle se pose. */
    long arrivee;
    Rendu rendu;
    /** Le joueur qui ouvre une caisse rare, et le tick où l'ouverture finit. */
    UUID ouvreur;
    String nomOuvreur;
    long finOuverture;
    long prochaineBarre;
    /** Dernier tick où le joueur qui ouvre la caisse rare gardait le clic droit dessus (son jeu le redit tous les 4 ticks). */
    long dernierMaintien;
    /** Ouverte par un joueur Bedrock : elle s'ouvre sans garder le clic, en restant près d'elle. */
    boolean sansMaintien;
    /** Secondes d'ouverture déjà sonnées. */
    int pas;
    /** Retirée de chez tout le monde : elle sort de la vague. */
    boolean parti;
    /** Le faisceau de révélation a été ajouté (dernières caisses). */
    boolean revelee;

    Caisse(int rang, Emplacements.Place place, Reglages.Sorte sorte, int largage, float yaw, String theme) {
        this.rang = rang;
        this.place = place;
        this.sorte = sorte;
        this.largage = largage;
        this.x = place.x() + 0.5;
        this.y = place.y();
        this.z = place.z() + 0.5;
        this.yaw = yaw;
        this.theme = theme;
    }

    boolean ouvrable() {
        return etat == Etat.POSEE;
    }

    /** Encore à prendre : pas encore tombée, en chute, posée ou en cours d'ouverture. */
    boolean restante() {
        return etat != Etat.OUVERTE;
    }

    /** Une caisse dont le faisceau se voit : rare, ou révélée. */
    boolean aFaisceau() {
        return (sorte.faisceau() || revelee) && (etat == Etat.POSEE || etat == Etat.OUVERTURE);
    }

    double distance2(double px, double py, double pz) {
        double dx = x - px, dy = y - py, dz = z - pz;
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * Les numéros d'entité d'une caisse et tous ses paquets, faits par {@link Fabrique} d'après les gabarits de sa sorte :
     * aucune entité n'existe pour elle, seulement ses numéros.
     */
    static final class Rendu {
        /**
         * Le modèle : apparition en haut (chute) ou au sol, données, objet, glissement vers le sol, levée, repos, saut, fin, et
         * la lueur des dernières caisses (chaque case null si rien).
         */
        int[] corps;
        Object[] corpsHaut, corpsSol, corpsDonnees, corpsObjets, corpsChute, corpsLevee, corpsRepos, corpsPop, corpsFin, corpsRevele;
        /** Le parachute : apparition en haut, données, objet, glissement, repli. */
        int[] parachute;
        Object[] paraHaut, paraDonnees, paraObjets, paraChute, paraRepli;
        /** L'étiquette ; « etiquetteCourante » : ses données en ce moment (texte d'une ouverture rare compris). */
        int etiquette;
        Object etiquetteAjout, etiquetteDonnees, etiquetteCourante;
        /** Le faisceau de lumière (rare ou révélée) ; -1 sans faisceau. « departFaisceau » : sa base, au-dessus de l'étiquette. */
        int faisceau = -1;
        Object faisceauAjout, faisceauDonnees;
        double departFaisceau = 1;
        /** La zone cliquable. */
        int zone;
        Object zoneAjout, zoneDonnees;
        /** Le bloc invisible qui rend la caisse solide ; -1 sans lui (« affichage.boite.solide » à false). */
        int solide = -1;
        Object solideAjout, solideDonnees, solideTaille;
        /** Tous les numéros d'entité de la caisse, pour un retrait d'un coup. */
        int[] tous;
        /** Les retraits tout faits : toute la caisse, le parachute. */
        Object toutRetrait, paraRetrait;
    }
}
