package org.Cry_Legende.sHCargaison;

import org.bukkit.Material;

import java.time.LocalDate;
import java.util.List;

/**
 * Un lot d'une sorte de caisse.
 *
 * @param poids          chance relative : un lot de poids 20 sort deux fois plus qu'un lot de poids 10
 * @param ligne          ligne du gain dans le message, sans la puce ; vide quand une commande écrit déjà la sienne
 * @param commandes      lancées par la console, sans « / » ; {joueur} = le pseudo
 * @param objets         donnés dans l'inventaire, aux pieds du joueur s'il est plein
 * @param saufPermission si le joueur a cette permission, il reçoit le lot « sinon » à la place ; vide = jamais
 * @param sinon          identifiant d'un autre lot de la même sorte, ou vide (rien à la place)
 * @param du             premier jour où le lot peut sortir, ou null
 * @param au             dernier jour où le lot peut sortir, ou null
 * @param rang           place du lot dans la config : les gains d'une caisse s'affichent dans cet ordre
 * @param somme          ce qu'il ajoute à la somme des gains, à la fin de la Cargaison ; null : il n'y est pas
 */
record Lot(String id, double poids, String ligne, List<String> commandes, List<Objet> objets, String saufPermission, String sinon,
           LocalDate du, LocalDate au, int rang, Somme.Part somme) {

    record Objet(Material materiau, int nombre) {
    }

    /** Le lot peut-il sortir ce jour-là ? */
    boolean disponible(LocalDate jour) {
        return (du == null || !jour.isBefore(du)) && (au == null || !jour.isAfter(au));
    }
}
