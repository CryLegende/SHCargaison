package org.Cry_Legende.sHCargaison;

import com.destroystokyo.paper.profile.PlayerProfile;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * La statue géante du joueur qui a lancé la Cargaison : un mannequin à sa peau, qui tient sa fusée et danse au milieu de
 * l'arène tant que sa Cargaison dure, avec son nom au-dessus. Montrée par paquets aux seuls joueurs proches ; chaque pas
 * de danse est un ou deux petits paquets, les mêmes pour tous.
 */
final class Statue {

    private final Pont pont;
    private final Affichage corps, texte;
    final double x, y, z;
    private final float yaw, taille;
    private final Object ajout, donnees, attributs, equipement, texteAjout, texteDonnees, retrait;
    private int pas;
    /** Le sens où elle regarde en ce moment, en degrés : elle tourne d'un huitième de tour à chaque refrain. */
    private float sens;

    Statue(Pont pont, Fabrique fabrique, World monde, Emplacements.Statue ou, float taille, double hauteurTexte, PlayerProfile profil,
           ItemStack enMain, String titre) {
        this.pont = pont;
        this.x = ou.x();
        this.y = ou.y();
        this.z = ou.z();
        this.yaw = ou.yaw();
        this.sens = ou.yaw();
        this.taille = taille;
        corps = Affichage.mannequin(pont, monde, x, y, z);
        Mannequin m = corps.mannequin();
        m.setProfile(ResolvableProfile.resolvableProfile(profil));
        m.setImmovable(true);
        m.setCustomNameVisible(false);
        try {
            m.setDescription(null);
        } catch (RuntimeException e) {
            // le serveur garde sa description
        }
        cacherDescription(corps.handle);
        m.setRotation(yaw, 0f);
        AttributeInstance echelle = m.getAttribute(Attribute.SCALE);
        if (echelle != null) {
            echelle.setBaseValue(taille);
        }
        if (enMain != null) {
            m.getEquipment().setItemInMainHand(enMain);
        }
        ajout = corps.ajout(x, y, z, yaw);
        donnees = corps.donnees();
        attributs = pont.attributs(corps.id, corps.handle);
        equipement = enMain == null ? null : pont.equipement(corps.id, corps.handle);
        corps.oublierChangements();

        double ty = y + 1.9 * taille + hauteurTexte;
        texte = Affichage.texte(pont, monde, x, ty, z);
        TextDisplay t = texte.texte();
        fabrique.styleTexte(t);
        t.text(Textes.simple(titre));
        float tt = Math.max(1f, taille / 2f);
        t.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(), new org.joml.Quaternionf(),
                new org.joml.Vector3f(tt, tt, tt), new org.joml.Quaternionf()));
        Fabrique.portee(t, 160);
        texteAjout = texte.ajout(x, ty, z, 0f);
        texteDonnees = texte.donnees();
        retrait = pont.retrait(corps.id, texte.id);
    }

    /** Ce que reçoit un joueur qui découvre la statue. */
    List<Object> apparition() {
        List<Object> l = new ArrayList<>(8);
        l.add(ajout);
        if (donnees != null) {
            l.add(donnees);
        }
        if (attributs != null) {
            l.add(attributs);
        }
        if (equipement != null) {
            l.add(equipement);
        }
        l.add(texteAjout);
        if (texteDonnees != null) {
            l.add(texteDonnees);
        }
        return l;
    }

    Object retrait() {
        return retrait;
    }

    /** Le pas de danse suivant, pour tous ceux qui la voient ; vide quand le serveur ne sait pas la faire bouger. */
    List<Object> danser() {
        List<Object> l = new ArrayList<>(3);
        Mannequin m = corps.mannequin();
        int p = pas++ % 8;
        switch (p) {
            case 0, 2, 6 -> {
                m.setPose(Pose.SNEAKING);
                ajouter(l, corps.changements());
            }
            case 1 -> {
                m.setPose(Pose.STANDING);
                ajouter(l, corps.changements());
                ajouter(l, pont.geste(corps.id, true));
            }
            case 3 -> {
                m.setPose(Pose.STANDING);
                ajouter(l, corps.changements());
                ajouter(l, pont.geste(corps.id, false));
            }
            case 4 -> ajouter(l, pont.tete(corps.handle, octet(sens + 40)));
            case 5 -> ajouter(l, pont.tete(corps.handle, octet(sens - 40)));
            case 7 -> {
                m.setPose(Pose.STANDING);
                ajouter(l, corps.changements());
                // fin du refrain : un huitième de tour, pour que tout le monde voie son visage à son tour
                sens += 45;
                ajouter(l, pont.rotation(corps.id, octet(sens)));
                ajouter(l, pont.tete(corps.handle, octet(sens)));
            }
            default -> {
            }
        }
        return l;
    }

    /** Les deux bras d'un coup : la statue lance un largage. */
    List<Object> lancer() {
        List<Object> l = new ArrayList<>(2);
        ajouter(l, pont.geste(corps.id, true));
        ajouter(l, pont.geste(corps.id, false));
        return l;
    }

    private static void ajouter(List<Object> l, Object paquet) {
        if (paquet != null) {
            l.add(paquet);
        }
    }

    private static byte octet(float degres) {
        return (byte) Math.round(degres * 256f / 360f);
    }

    double distance2(double px, double py, double pz) {
        double dx = x - px, dy = y - py, dz = z - pz;
        return dx * dx + dy * dy + dz * dz;
    }

    float taille() {
        return taille;
    }

    /** Cache la ligne de description que le jeu écrit sous un mannequin (« NPC »), si le serveur sait le faire. */
    private static void cacherDescription(Object handle) {
        try {
            handle.getClass().getMethod("setHideDescription", boolean.class).invoke(handle, true);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // sans effet sur un serveur qui l'appelle autrement
        }
    }
}
