package org.Cry_Legende.sHCargaison;

import org.Cry_Legende.socle.Dons;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Le mode éditeur des emplacements : l'admin voit chaque emplacement (un cube vert et son numéro, au travers des blocs),
 * en pose un d'un clic droit sur un bloc avec l'outil, en retire un d'un clic gauche sur sa marque. Chaque changement est
 * écrit tout de suite dans emplacements.yml. Fil principal seulement.
 */
final class Editeur {

    /** Une marque d'emplacement : ses paquets d'apparition et son retrait. */
    private record Marque(double x, double y, double z, List<Object> apparition, Object retrait, int zone) {
    }

    private final Moteur moteur;
    private final Set<UUID> editeurs = new HashSet<>();
    private final Map<Integer, Integer> parZone = new HashMap<>();
    private List<Marque> marques = List.of();

    Editeur(Moteur moteur) {
        this.moteur = moteur;
    }

    boolean estEditeur(UUID id) {
        return editeurs.contains(id);
    }

    int nombre() {
        return editeurs.size();
    }

    /** Entre en mode éditeur ou en sort ; vrai s'il y entre. */
    boolean basculer(Player p) {
        Vue v = moteur.vue(p);
        if (editeurs.remove(p.getUniqueId())) {
            if (v != null) {
                List<Object> l = new ArrayList<>();
                toutRetirer(v, l);
                if (!l.isEmpty()) {
                    moteur.envoyer(v, moteur.pont.lot(l));
                }
            }
            retirerOutil(p);
            return false;
        }
        editeurs.add(p.getUniqueId());
        ItemStack outil = moteur.plugin.fusees().outil();
        if (!p.getInventory().containsAtLeast(outil, 1)) {
            Dons.donner(p, outil);
        }
        if (v != null) {
            v.aRevoir = true;
        }
        return true;
    }

    void quitter(UUID id) {
        editeurs.remove(id);
    }

    /** Refait les marques après un changement d'emplacements ou de réglages ; les éditeurs les revoient tout de suite. */
    void refaire() {
        List<Marque> anciennes = marques;
        World monde = Bukkit.getWorld(moteur.plugin.reglages().monde());
        List<Marque> nouvelles = new ArrayList<>();
        parZone.clear();
        if (monde != null) {
            List<Emplacements.Place> places = moteur.plugin.emplacements().places();
            for (int i = 0; i < places.size(); i++) {
                Marque m = marque(monde, places.get(i), i + 1);
                nouvelles.add(m);
                parZone.put(m.zone, i);
            }
        }
        marques = nouvelles;
        for (Vue v : moteur.vues()) {
            if (!v.marques.isEmpty()) {
                List<Object> l = new ArrayList<>();
                for (int i = v.marques.nextSetBit(0); i >= 0; i = v.marques.nextSetBit(i + 1)) {
                    if (i < anciennes.size()) {
                        l.add(anciennes.get(i).retrait);
                    }
                }
                v.marques.clear();
                if (!l.isEmpty()) {
                    moteur.envoyer(v, moteur.pont.lot(l));
                }
                v.aRevoir = true;
            }
        }
    }

    private Marque marque(World monde, Emplacements.Place p, int numero) {
        Pont pont = moteur.pont;
        double x = p.x() + 0.5, y = p.y(), z = p.z() + 0.5;
        Affichage cube = Affichage.bloc(pont, monde, x, y, z);
        BlockDisplay b = cube.bloc();
        b.setBlock(Material.LIME_STAINED_GLASS.createBlockData());
        b.setTransformation(new Transformation(new Vector3f(-0.3f, 0, -0.3f), new Quaternionf(), new Vector3f(0.6f, 0.6f, 0.6f), new Quaternionf()));
        b.setGlowing(true);
        b.setGlowColorOverride(Color.fromRGB(0x55FF55));
        b.setBrightness(new Display.Brightness(15, 15));
        Fabrique.portee(b, moteur.plugin.reglages().editeur().distance());
        Affichage texte = Affichage.texte(pont, monde, x, y + 1.1, z);
        TextDisplay t = texte.texte();
        t.setBillboard(Display.Billboard.VERTICAL);
        t.setSeeThrough(true);
        t.setShadowed(true);
        t.setDefaultBackground(false);
        t.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
        t.setBrightness(new Display.Brightness(15, 15));
        t.text(Textes.simple(moteur.plugin.textes().texte("editeur.numero", "numero", Integer.toString(numero))));
        Fabrique.portee(t, moteur.plugin.reglages().editeur().distance());
        Affichage zone = Affichage.zone(pont, monde, x, y, z);
        Interaction in = zone.zone();
        in.setInteractionWidth(0.8f);
        in.setInteractionHeight(0.8f);
        List<Object> apparition = new ArrayList<>(6);
        apparition.add(cube.ajout(x, y, z, 0f));
        ajouter(apparition, cube.donnees());
        apparition.add(texte.ajout(x, y + 1.1, z, 0f));
        ajouter(apparition, texte.donnees());
        apparition.add(zone.ajout(x, y, z, 0f));
        ajouter(apparition, zone.donnees());
        return new Marque(x, y, z, apparition, pont.retrait(cube.id, texte.id, zone.id), zone.id);
    }

    private static void ajouter(List<Object> l, Object o) {
        if (o != null) {
            l.add(o);
        }
    }

    /** Les marques que cet éditeur doit voir, à sa distance. */
    void voir(Vue v, List<Object> lot, List<Integer> retraits) {
        if (!editeurs.contains(v.uuid)) {
            if (!v.marques.isEmpty()) {
                List<Object> l = new ArrayList<>();
                toutRetirer(v, l);
                lot.addAll(0, l);
            }
            return;
        }
        double d = moteur.plugin.reglages().editeur().distance();
        for (int i = 0; i < marques.size(); i++) {
            Marque m = marques.get(i);
            double dx = m.x - v.px, dy = m.y - v.py, dz = m.z - v.pz, d2 = dx * dx + dy * dy + dz * dz;
            if (v.marques.get(i)) {
                if (d2 > (d + 4) * (d + 4)) {
                    lot.add(m.retrait);
                    v.marques.clear(i);
                }
            } else if (d2 <= d * d) {
                lot.addAll(m.apparition);
                v.marques.set(i);
            }
        }
    }

    void toutRetirer(Vue v, List<Object> l) {
        for (int i = v.marques.nextSetBit(0); i >= 0; i = v.marques.nextSetBit(i + 1)) {
            if (i < marques.size()) {
                l.add(marques.get(i).retrait);
            }
        }
        v.marques.clear();
    }

    /** Un clic sur une marque : un clic gauche d'un éditeur retire l'emplacement. Vrai si le clic était pour l'éditeur. */
    boolean clic(Player p, int id, boolean coup) {
        Integer rang = parZone.get(id);
        if (rang == null || !editeurs.contains(p.getUniqueId())) {
            return false;
        }
        if (!coup) {
            moteur.plugin.textes().barreAction(p, "editeur.aide");
            return true;
        }
        Emplacements e = moteur.plugin.emplacements();
        if (rang >= e.nombre()) {
            return true;
        }
        Emplacements.Place place = e.places().get(rang);
        e.retirer(place);
        moteur.plugin.sauverEmplacements(p);
        refaire();
        moteur.plugin.textes().envoyer(p, "editeur.retire", "numero", Integer.toString(rang + 1), "position", place.texte(),
                "nombre", Integer.toString(e.nombre()));
        ActionLog.write(moteur.plugin, "admin", p.getName() + " -> emplacement retiré (" + place.texte() + ")");
        return true;
    }

    /** Clic droit d'un éditeur sur un bloc avec l'outil : un emplacement sur ce bloc. */
    void poser(Player p, Block bloc) {
        if (!editeurs.contains(p.getUniqueId())) {
            return;
        }
        if (!bloc.getWorld().getName().equals(moteur.plugin.reglages().monde())) {
            moteur.plugin.textes().envoyer(p, "editeur.mauvais-monde", "monde", moteur.plugin.reglages().monde());
            return;
        }
        Emplacements.Place place = new Emplacements.Place(bloc.getX(), bloc.getY() + 1, bloc.getZ());
        Emplacements e = moteur.plugin.emplacements();
        if (!e.ajouter(place)) {
            moteur.plugin.textes().barreAction(p, "editeur.deja");
            return;
        }
        moteur.plugin.sauverEmplacements(p);
        refaire();
        moteur.plugin.textes().envoyer(p, "editeur.ajoute", "numero", Integer.toString(e.nombre()), "position", place.texte(),
                "nombre", Integer.toString(e.nombre()));
        ActionLog.write(moteur.plugin, "admin", p.getName() + " -> emplacement ajouté (" + place.texte() + ")");
    }

    private void retirerOutil(Player p) {
        ItemStack[] contenu = p.getInventory().getContents();
        for (int i = 0; i < contenu.length; i++) {
            if (moteur.plugin.fusees().estOutil(contenu[i])) {
                p.getInventory().setItem(i, null);
            }
        }
    }

    /** À l'arrêt du plugin : les éditeurs perdent l'outil. */
    void fermer() {
        for (UUID id : editeurs) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                retirerOutil(p);
            }
        }
        editeurs.clear();
    }
}
