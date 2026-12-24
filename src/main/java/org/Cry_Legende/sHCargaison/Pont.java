package org.Cry_Legende.sHCargaison;

import org.Cry_Legende.socle.PontServeur;
import net.kyori.adventure.text.Component;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

/** Des entités montrées à des joueurs sans qu'elles existent dans le monde : leurs paquets, fabriqués par le serveur (voir {@link PontServeur}). */
final class Pont {

    private final PontServeur serveur;

    private Pont(PontServeur serveur) {
        this.serveur = serveur;
    }

    /** @throws ReflectiveOperationException quand ce serveur n'expose pas ce qu'il faut */
    static Pont creer() throws ReflectiveOperationException {
        PontServeur serveur = PontServeur.creer();
        if (!serveur.sait(PontServeur.Savoir.TELEPORTER) || !serveur.sait(PontServeur.Savoir.NUMEROTER)) {
            throw new NoSuchMethodException("déplacement ou numéro d'une entité");
        }
        return new Pont(serveur);
    }

    /** L'objet serveur d'une entité. */
    Object handle(Entity entite) {
        return serveur.handle(entite);
    }

    /** Paquet d'apparition d'une entité à un endroit, tournée de « yaw » degrés, la tête dans le même sens. */
    Object apparition(Object handle, int id, UUID uuid, double x, double y, double z, float yaw) {
        return apparitionType(type(handle), id, uuid, x, y, z, yaw);
    }

    /** Le type d'une entité, pour fabriquer des apparitions d'autres entités du même type. */
    Object type(Object handle) {
        return serveur.type(handle);
    }

    /** Paquet d'apparition d'une entité de ce type (voir {@link #type}). */
    Object apparitionType(Object type, int id, UUID uuid, double x, double y, double z, float yaw) {
        return serveur.apparition(type, id, uuid, x, y, z, 0f, yaw, 0, yaw);
    }

    /** Un numéro d'entité neuf dans ce monde, que le serveur ne donnera à personne d'autre. */
    int nouvelId(World monde) {
        return serveur.nouvelId(monde);
    }

    /** Ce serveur sait-il faire bouger la statue (bras, tête, taille, objet en main) ? */
    boolean gestes() {
        return serveur.sait(PontServeur.Savoir.ANIMER);
    }

    /** Tout ce qui distingue l'entité d'une entité neuve de son type : ce que reçoit un joueur qui la découvre. */
    List<?> valeurs(Object handle) {
        return serveur.valeurs(handle);
    }

    /** [Tout sauf l'objet que l'entité montre, cet objet] : un display reçoit son objet après son apparition, jamais avec. */
    List<?>[] separer(List<?> valeurs) {
        return serveur.separer(valeurs);
    }

    /** Ce qui a changé depuis le dernier appel : ce que reçoivent les joueurs qui voient déjà l'entité. */
    List<?> changements(Object handle) {
        return serveur.changements(handle);
    }

    /** Un paquet de données, null s'il n'y a rien dedans. */
    Object donnees(int id, List<?> valeurs) {
        return serveur.donnees(id, valeurs);
    }

    Object retrait(int... ids) {
        return serveur.retrait(ids);
    }

    /** Plusieurs paquets que le client applique dans la même image. La liste est gardée telle quelle : ne plus y toucher. */
    Object lot(List<Object> paquets) {
        return serveur.lot(paquets);
    }

    /** Paquet qui tourne une entité vers « yaw » (en octets, 256 pour un tour), sans la déplacer. */
    Object rotation(int id, byte yaw) {
        return serveur.rotation(id, yaw);
    }

    /** Paquet qui place une entité montrée à un endroit ; le jeu la fait glisser jusque-là pendant sa durée de téléportation. */
    Object teleportation(int id, double x, double y, double z, float yaw) {
        return serveur.teleportation(id, x, y, z, yaw, 0f);
    }

    /** Un message de chat en paquet, à envoyer tel quel à plusieurs joueurs ; null si ce serveur ne sait pas le faire. */
    Object chat(Component texte) {
        return serveur.sait(PontServeur.Savoir.CHAT) ? serveur.chat(texte) : null;
    }

    /** Ce serveur sait-il déplacer une entité de quelques blocs ? */
    boolean deplace() {
        return serveur.sait(PontServeur.Savoir.GLISSER);
    }

    /** Paquet qui déplace une entité de (dx, dy, dz) 4096e de blocs (moins de 8 blocs par axe) et la tourne vers « yaw ». */
    Object deplacement(int id, int dx, int dy, int dz, byte yaw) {
        return serveur.deplacement(id, dx, dy, dz, yaw);
    }

    /** Un geste du bras droit (ou gauche) de l'entité ; null sur un serveur qui ne sait pas le faire. */
    Object geste(int id, boolean droit) {
        return gestes() ? serveur.geste(id, droit) : null;
    }

    /** La tête tournée vers « yaw » (octets) ; null sans ce paquet. */
    Object tete(Object handle, byte yaw) {
        return gestes() ? serveur.tete(handle, yaw) : null;
    }

    /** Les attributs que voit le jeu (la taille) ; null sans ce paquet. */
    Object attributs(int id, Object handle) {
        return gestes() ? serveur.attributs(id, handle) : null;
    }

    /** L'objet tenu en main droite ; null sans ce paquet. */
    Object equipement(int id, Object handle) {
        return gestes() ? serveur.equipement(id, handle) : null;
    }

    /** La connexion d'un joueur, à garder le temps de sa session ; null s'il n'en a pas encore. */
    Object connexion(Player joueur) {
        return serveur.connexion(joueur);
    }

    void envoyer(Object connexion, Object paquet) {
        serveur.envoyer(connexion, paquet);
    }
}
