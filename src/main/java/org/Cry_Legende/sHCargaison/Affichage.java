package org.Cry_Legende.sHCargaison;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Shulker;
import org.bukkit.entity.TextDisplay;

import java.util.List;
import java.util.UUID;

/**
 * Une entité que seuls des joueurs voient : elle est fabriquée par le serveur mais jamais posée dans le monde, donc ni
 * tick, ni suivi, ni sauvegarde. On la règle comme n'importe quelle entité, puis on en tire les paquets à envoyer. Elle
 * garde le même numéro toute sa vie : remontrée à un joueur, elle remplace l'ancienne chez lui.
 */
final class Affichage {

    private final Pont pont;
    private final Entity entite;
    final Object handle;
    final int id;
    private final UUID uuid;

    private Affichage(Pont pont, Entity entite) {
        this.pont = pont;
        this.entite = entite;
        this.handle = pont.handle(entite);
        this.id = entite.getEntityId();
        this.uuid = entite.getUniqueId();
    }

    private static Location ou(World monde, double x, double y, double z) {
        return new Location(monde, x, y, z);
    }

    static Affichage objet(Pont pont, World monde, double x, double y, double z) {
        return new Affichage(pont, monde.createEntity(ou(monde, x, y, z), ItemDisplay.class));
    }

    static Affichage bloc(Pont pont, World monde, double x, double y, double z) {
        return new Affichage(pont, monde.createEntity(ou(monde, x, y, z), BlockDisplay.class));
    }

    static Affichage texte(Pont pont, World monde, double x, double y, double z) {
        return new Affichage(pont, monde.createEntity(ou(monde, x, y, z), TextDisplay.class));
    }

    static Affichage zone(Pont pont, World monde, double x, double y, double z) {
        return new Affichage(pont, monde.createEntity(ou(monde, x, y, z), Interaction.class));
    }

    /** Le bloc invisible qui rend une caisse posée solide : un shulker, seule entité où l'on bute sans qu'elle bouge. */
    static Affichage solide(Pont pont, World monde, double x, double y, double z) {
        return new Affichage(pont, monde.createEntity(ou(monde, x, y, z), Shulker.class));
    }

    static Affichage mannequin(Pont pont, World monde, double x, double y, double z) {
        return new Affichage(pont, monde.createEntity(ou(monde, x, y, z), Mannequin.class));
    }

    ItemDisplay objet() {
        return (ItemDisplay) entite;
    }

    BlockDisplay bloc() {
        return (BlockDisplay) entite;
    }

    TextDisplay texte() {
        return (TextDisplay) entite;
    }

    Interaction zone() {
        return (Interaction) entite;
    }

    Shulker solide() {
        return (Shulker) entite;
    }

    Mannequin mannequin() {
        return (Mannequin) entite;
    }

    Display display() {
        return (Display) entite;
    }

    /** Le paquet d'apparition à cet endroit, tournée de « yaw » degrés. */
    Object ajout(double x, double y, double z, float yaw) {
        return pont.apparition(handle, id, uuid, x, y, z, yaw);
    }

    /** Tout ce qui distingue l'entité d'une entité neuve, sans l'objet d'un display : [données, objet], chacun null si vide. */
    Object[] donneesEtObjet() {
        List<?>[] deux = pont.separer(pont.valeurs(handle));
        return new Object[] {pont.donnees(id, deux[0]), pont.donnees(id, deux[1])};
    }

    /** Tout ce qui distingue l'entité d'une entité neuve, en un paquet (null s'il n'y a rien). */
    Object donnees() {
        return pont.donnees(id, pont.valeurs(handle));
    }

    /** Ce qui a changé depuis le dernier appel, en un paquet ; null si rien n'a changé. */
    Object changements() {
        return pont.donnees(id, pont.changements(handle));
    }

    /** Oublie ce qui a changé jusqu'ici : déjà compris dans un paquet fait autrement. */
    void oublierChangements() {
        pont.changements(handle);
    }

    Object retrait() {
        return pont.retrait(id);
    }

    /**
     * Fait repartir le glissement au prochain envoi : le client ne relance une interpolation que s'il reçoit son délai, même
     * inchangé. À appeler après avoir réglé la durée et la nouvelle pose.
     */
    void relancer(int duree) {
        Display d = display();
        d.setInterpolationDuration(duree);
        d.setInterpolationDelay(1);
        d.setInterpolationDelay(0);
    }
}
