package org.Cry_Legende.sHCargaison;

import io.papermc.paper.event.entity.EntityLoadCrossbowEvent;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Locale;

/**
 * Les objets du plugin : les fusées de Cargaison (un joueur lance une Cargaison d'un clic droit) et l'outil de l'éditeur.
 * Les deux sont reconnus par une marque dans leurs données, jamais par leur nom. Les clics arrivent sur le fil du monde du
 * joueur : ils sont annulés tout de suite (la fusée ne part pas comme un feu d'artifice), le reste se fait au tick suivant.
 */
final class Fusees implements Listener {

    private final SHCargaison plugin;
    private final NamespacedKey cle, cleOutil;

    Fusees(SHCargaison plugin) {
        this.plugin = plugin;
        this.cle = new NamespacedKey(plugin, "fusee");
        this.cleOutil = new NamespacedKey(plugin, "outil");
    }

    /** Une fusée de ce type, en « nombre » exemplaires ; null si le type n'existe pas. */
    ItemStack objet(String id, int nombre) {
        Reglages.Fusee f = plugin.reglages().fusees().get(id.toLowerCase(Locale.ROOT));
        if (f == null) {
            return null;
        }
        Reglages.Type type = plugin.reglages().type(f.type());
        ItemStack objet = Fabrique.objet(f.objet(), "", f.modele());
        objet.setAmount(Math.max(1, Math.min(nombre, objet.getMaxStackSize())));
        ItemMeta meta = objet.getItemMeta();
        Textes t = plugin.textes();
        String nom = type == null ? f.type() : type.nom();
        meta.displayName(Textes.objet(t.texte("fusee.objet.nom", "nom", nom)));
        meta.lore(t.lignes("fusee.objet.lore", "nom", nom, "minimum", Integer.toString(f.joueursMinimum())).stream().map(Textes::objet).toList());
        if (f.brille()) {
            meta.setEnchantmentGlintOverride(true);
        }
        meta.getPersistentDataContainer().set(cle, PersistentDataType.STRING, f.id());
        objet.setItemMeta(meta);
        return objet;
    }

    /** Ce que tient la statue du lanceur : la première fusée de la config, ou un feu d'artifice. */
    ItemStack pourStatue() {
        for (String id : plugin.reglages().fusees().keySet()) {
            ItemStack o = objet(id, 1);
            if (o != null) {
                return o;
            }
        }
        return new ItemStack(Material.FIREWORK_ROCKET);
    }

    /**
     * Le type de fusée de cet objet, ou null s'il n'en est pas une. Demandé à chaque clic de chaque joueur : la marque se lit
     * sans copier la description de l'objet.
     */
    String id(ItemStack objet) {
        return objet == null || objet.isEmpty() ? null : objet.getPersistentDataContainer().get(cle, PersistentDataType.STRING);
    }

    ItemStack outil() {
        ItemStack o = new ItemStack(plugin.reglages().editeur().outil());
        ItemMeta meta = o.getItemMeta();
        Textes t = plugin.textes();
        meta.displayName(Textes.objet(t.texte("editeur.outil.nom")));
        meta.lore(t.lignes("editeur.outil.lore").stream().map(Textes::objet).toList());
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(cleOutil, PersistentDataType.BYTE, (byte) 1);
        o.setItemMeta(meta);
        return o;
    }

    boolean estOutil(ItemStack objet) {
        return objet != null && !objet.isEmpty() && objet.getPersistentDataContainer().has(cleOutil, PersistentDataType.BYTE);
    }

    List<String> types() {
        return List.copyOf(plugin.reglages().fusees().keySet());
    }

    // ------------------------------------------------------------------ événements (fil du monde du joueur)

    @EventHandler(priority = EventPriority.LOW)
    public void onClic(PlayerInteractEvent e) {
        ItemStack objet = e.getItem();
        if (objet == null) {
            return;
        }
        Moteur moteur = plugin.moteur();
        Action a = e.getAction();
        String id = id(objet);
        if (id != null) {
            e.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            e.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            e.setCancelled(true);
            if (moteur != null && (a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK)) {
                Player p = e.getPlayer();
                EquipmentSlot main = e.getHand() == null ? EquipmentSlot.HAND : e.getHand();
                moteur.plusTard(() -> moteur.fusee(p, main, id));
            }
            return;
        }
        if (estOutil(objet) && moteur != null && moteur.editeur().estEditeur(e.getPlayer().getUniqueId())) {
            e.setCancelled(true);
            if (a == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null && e.getHand() == EquipmentSlot.HAND) {
                Player p = e.getPlayer();
                org.bukkit.block.Block b = e.getClickedBlock();
                moteur.plusTard(() -> moteur.editeur().poser(p, b));
            }
        }
    }

    /** Un distributeur ne tire pas une fusée de Cargaison comme un feu d'artifice. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDistributeur(BlockDispenseEvent e) {
        if (id(e.getItem()) != null) {
            e.setCancelled(true);
        }
    }

    /** Une arbalète non plus : elle prend pour projectile ce que le joueur tient dans l'une ou l'autre main. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onArbalete(EntityLoadCrossbowEvent e) {
        EntityEquipment mains = e.getEntity().getEquipment();
        if (mains != null && (id(mains.getItemInMainHand()) != null || id(mains.getItemInOffHand()) != null)) {
            e.setCancelled(true);
        }
    }

    /** L'outil de l'éditeur ne quitte pas le serveur avec le joueur. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDepart(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        ItemStack[] contenu = p.getInventory().getContents();
        for (int i = 0; i < contenu.length; i++) {
            if (estOutil(contenu[i])) {
                p.getInventory().setItem(i, null);
            }
        }
    }
}
