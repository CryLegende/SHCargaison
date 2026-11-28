package org.Cry_Legende.sHCargaison;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Les quelques rouages du serveur qu'il faut pour montrer une entité à des joueurs sans qu'elle existe dans le monde :
 * lire ses données, fabriquer les paquets d'apparition, de données, de déplacement et de retrait, les envoyer.
 * <p>
 * Tout est cherché une fois, par son nom Mojang. C'est le serveur lui-même qui écrit les données de l'entité : le plugin
 * ne connaît ni le protocole ni les numéros de champs, qui changent d'une version à l'autre. Sur un serveur où un nom
 * indispensable manque, {@link #creer()} échoue et le plugin n'affiche rien. Les gestes de la statue (bras, tête, taille,
 * objet tenu) sont facultatifs : sans eux, la statue reste debout.
 */
final class Pont {

    private final MethodHandle getHandle;
    private final MethodHandle getEntityData;
    private final MethodHandle getType;
    private final MethodHandle nonDefault;
    private final MethodHandle packDirty;
    private final MethodHandle newAdd;
    private final MethodHandle newData;
    private final MethodHandle newRemove;
    private final MethodHandle newBundle;
    private final MethodHandle newRot;
    private final MethodHandle newPosRot;
    private final MethodHandle newEcart;
    private final MethodHandle newVec3;
    private final MethodHandle newPosition;
    private final MethodHandle newTeleport;
    private final MethodHandle getConnection;
    private final MethodHandle send;
    private final Object immobile;
    private final MethodHandle valeurDe;
    private final Class<?> pile;
    /** Gestes d'une entité vivante : null sur un serveur qui les range autrement. */
    private final MethodHandle newSwing, newRotateHead, newAttributes, getAttributes, syncables, newEquipment, getItemBySlot, pair;
    private final Object mainDroite, brasDroit, brasGauche, gesteNormal;
    /** Le numéro de la prochaine entité d'un monde : une caisse en reçoit sans qu'aucune entité ne soit fabriquée. */
    private final MethodHandle getWorldHandle, nextEntityId;
    /** Un message de chat en paquet, à partir du texte d'Adventure : converti une fois, envoyé à tous. Null s'il manque. */
    private final MethodHandle newSystemChat;

    private Pont() throws ReflectiveOperationException {
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        String craftBukkit = Bukkit.getServer().getClass().getPackage().getName();

        Method handle = Class.forName(craftBukkit + ".entity.CraftEntity").getMethod("getHandle");
        Class<?> entity = handle.getReturnType();
        getHandle = lookup.unreflect(handle);

        Method entityData = entity.getMethod("getEntityData");
        getEntityData = lookup.unreflect(entityData);
        nonDefault = lookup.unreflect(entityData.getReturnType().getMethod("getNonDefaultValues"));
        packDirty = lookup.unreflect(entityData.getReturnType().getMethod("packDirty"));

        Method type = entity.getMethod("getType");
        getType = lookup.unreflect(type);

        ClassLoader serveur = entity.getClassLoader();
        Class<?> vec3 = Class.forName("net.minecraft.world.phys.Vec3", true, serveur);
        immobile = vec3.getField("ZERO").get(null);
        newVec3 = lookup.findConstructor(vec3, MethodType.methodType(void.class, double.class, double.class, double.class));

        String paquets = "net.minecraft.network.protocol.game.";
        newAdd = lookup.findConstructor(Class.forName(paquets + "ClientboundAddEntityPacket", true, serveur),
                MethodType.methodType(void.class, int.class, UUID.class, double.class, double.class, double.class,
                        float.class, float.class, type.getReturnType(), int.class, vec3, double.class));
        newData = lookup.findConstructor(Class.forName(paquets + "ClientboundSetEntityDataPacket", true, serveur),
                MethodType.methodType(void.class, int.class, List.class));
        newRemove = lookup.findConstructor(Class.forName(paquets + "ClientboundRemoveEntitiesPacket", true, serveur),
                MethodType.methodType(void.class, int[].class));
        newBundle = lookup.findConstructor(Class.forName(paquets + "ClientboundBundlePacket", true, serveur),
                MethodType.methodType(void.class, Iterable.class));
        newRot = lookup.findConstructor(Class.forName(paquets + "ClientboundMoveEntityPacket$Rot", true, serveur),
                MethodType.methodType(void.class, int.class, byte.class, byte.class, boolean.class));

        Class<?> position = Class.forName("net.minecraft.world.entity.PositionMoveRotation", true, serveur);
        newPosition = lookup.findConstructor(position, MethodType.methodType(void.class, vec3, vec3, float.class, float.class));
        newTeleport = lookup.findConstructor(Class.forName(paquets + "ClientboundTeleportEntityPacket", true, serveur),
                MethodType.methodType(void.class, int.class, position, Set.class, boolean.class));

        MethodHandle posRot = null, ecart = null;
        try {
            Class<?> classe = Class.forName(paquets + "ClientboundMoveEntityPacket$PosRot", true, serveur);
            try {
                Class<?> ligne = Class.forName(paquets + "VecDelta$Linear", true, serveur);
                ecart = lookup.findConstructor(ligne, MethodType.methodType(void.class, short.class, short.class, short.class));
                posRot = lookup.findConstructor(classe, MethodType.methodType(void.class, int.class,
                        Class.forName(paquets + "VecDelta", true, serveur), byte.class, byte.class, boolean.class));
            } catch (ReflectiveOperationException e) {
                ecart = null;
                posRot = lookup.findConstructor(classe, MethodType.methodType(void.class, int.class, short.class, short.class,
                        short.class, byte.class, byte.class, boolean.class));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            posRot = null;
        }
        newPosRot = posRot;
        newEcart = ecart;

        Class<?> serverPlayer = Class.forName(craftBukkit + ".entity.CraftPlayer").getMethod("getHandle").getReturnType();
        Field connection = serverPlayer.getField("connection");
        getConnection = lookup.unreflectGetter(connection);
        send = lookup.unreflect(connection.getType().getMethod("send", Class.forName("net.minecraft.network.protocol.Packet", true, serveur)));

        MethodHandle valeur = null;
        Class<?> objet = null;
        try {
            valeur = lookup.unreflect(Class.forName("net.minecraft.network.syncher.SynchedEntityData$DataValue", true, serveur).getMethod("value"));
            objet = Class.forName("net.minecraft.world.item.ItemStack", true, serveur);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            valeur = null;
        }
        valeurDe = valeur;
        pile = objet;

        MethodHandle swing = null, rotateHead = null, attributes = null, getAttr = null, sync = null, equipment = null,
                bySlot = null, paire = null;
        Object main = null, droit = null, gauche = null, normal = null;
        try {
            // depuis la 26 : un geste du bras est un paquet à part (le paquet « animate » ne sert plus qu'aux joueurs)
            Class<?> mainJeu = Class.forName("net.minecraft.world.InteractionHand", true, serveur);
            Class<?> geste = Class.forName("net.minecraft.world.item.component.SwingAnimation", true, serveur);
            swing = lookup.findConstructor(Class.forName(paquets + "ClientboundSwingAnimationPacket", true, serveur),
                    MethodType.methodType(void.class, int.class, mainJeu, geste));
            droit = mainJeu.getField("MAIN_HAND").get(null);
            gauche = mainJeu.getField("OFF_HAND").get(null);
            normal = geste.getField("DEFAULT").get(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            swing = null;
        }
        try {
            rotateHead = lookup.findConstructor(Class.forName(paquets + "ClientboundRotateHeadPacket", true, serveur),
                    MethodType.methodType(void.class, entity, byte.class));
            attributes = lookup.findConstructor(Class.forName(paquets + "ClientboundUpdateAttributesPacket", true, serveur),
                    MethodType.methodType(void.class, int.class, Collection.class));
            Class<?> vivant = Class.forName("net.minecraft.world.entity.LivingEntity", true, serveur);
            Method attr = vivant.getMethod("getAttributes");
            getAttr = lookup.unreflect(attr);
            sync = lookup.unreflect(attr.getReturnType().getMethod("getSyncableAttributes"));
            Class<?> emplacement = Class.forName("net.minecraft.world.entity.EquipmentSlot", true, serveur);
            main = emplacement.getField("MAINHAND").get(null);
            bySlot = lookup.unreflect(vivant.getMethod("getItemBySlot", emplacement));
            Class<?> classePaire = Class.forName("com.mojang.datafixers.util.Pair", true, serveur);
            paire = lookup.unreflect(classePaire.getMethod("of", Object.class, Object.class));
            equipment = lookup.findConstructor(Class.forName(paquets + "ClientboundSetEquipmentPacket", true, serveur),
                    MethodType.methodType(void.class, int.class, List.class));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            // la statue reste immobile, sans taille ni objet en main
        }
        MethodHandle chat = null;
        try {
            chat = lookup.findConstructor(Class.forName(paquets + "ClientboundSystemChatPacket", true, serveur),
                    MethodType.methodType(void.class, net.kyori.adventure.text.Component.class, boolean.class));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            // les messages partent un par un
        }
        newSystemChat = chat;
        Method monde = Class.forName(craftBukkit + ".CraftWorld").getMethod("getHandle");
        getWorldHandle = lookup.unreflect(monde);
        nextEntityId = lookup.unreflect(monde.getReturnType().getMethod("getNextEntityId"));
        newSwing = swing;
        brasDroit = droit;
        brasGauche = gauche;
        gesteNormal = normal;
        newRotateHead = rotateHead;
        newAttributes = attributes;
        getAttributes = getAttr;
        syncables = sync;
        newEquipment = equipment;
        getItemBySlot = bySlot;
        pair = paire;
        mainDroite = main;
    }

    /** @throws ReflectiveOperationException quand ce serveur n'expose pas ce qu'il faut */
    static Pont creer() throws ReflectiveOperationException {
        return new Pont();
    }

    /** Ce serveur sait-il faire bouger la statue (bras, tête, taille, objet en main) ? */
    boolean gestes() {
        return newSwing != null && newRotateHead != null && newAttributes != null && newEquipment != null;
    }

    Object handle(Entity entite) {
        try {
            return getHandle.invoke(entite);
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /** Paquet d'apparition d'une entité à un endroit, tournée de « yaw » degrés, la tête dans le même sens. */
    Object apparition(Object handle, int id, UUID uuid, double x, double y, double z, float yaw) {
        return apparitionType(type(handle), id, uuid, x, y, z, yaw);
    }

    /** Le type d'une entité, pour fabriquer des apparitions d'autres entités du même type. */
    Object type(Object handle) {
        try {
            return getType.invoke(handle);
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /** Paquet d'apparition d'une entité de ce type (voir {@link #type}). */
    Object apparitionType(Object type, int id, UUID uuid, double x, double y, double z, float yaw) {
        try {
            return newAdd.invoke(id, uuid, x, y, z, 0f, yaw, type, 0, immobile, (double) yaw);
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /** Un numéro d'entité neuf dans ce monde, que le serveur ne donnera à personne d'autre. */
    int nouvelId(org.bukkit.World monde) {
        try {
            return (int) nextEntityId.invoke(getWorldHandle.invoke(monde));
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /** Tout ce qui distingue l'entité d'une entité neuve de son type : ce que reçoit un joueur qui la découvre. */
    List<?> valeurs(Object handle) {
        try {
            List<?> v = (List<?>) nonDefault.invoke(getEntityData.invoke(handle));
            return v == null ? List.of() : v;
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /**
     * Sépare les données d'une entité en deux : [tout sauf l'objet qu'elle montre, cet objet]. Un display reçoit son objet
     * après son apparition, jamais avec. Sur un serveur où on ne sait pas le reconnaître, tout reste ensemble.
     */
    List<?>[] separer(List<?> valeurs) {
        if (valeurDe == null || valeurs.isEmpty()) {
            return new List<?>[] {valeurs, List.of()};
        }
        try {
            List<Object> reste = new ArrayList<>(valeurs.size()), objet = new ArrayList<>(1);
            for (Object v : valeurs) {
                (pile.isInstance(valeurDe.invoke(v)) ? objet : reste).add(v);
            }
            return new List<?>[] {reste, objet};
        } catch (Throwable e) {
            return new List<?>[] {valeurs, List.of()};
        }
    }

    /** Ce qui a changé depuis le dernier appel : ce que reçoivent les joueurs qui voient déjà l'entité. */
    List<?> changements(Object handle) {
        try {
            return (List<?>) packDirty.invoke(getEntityData.invoke(handle));
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /** Un paquet de données, null s'il n'y a rien dedans. */
    Object donnees(int id, List<?> valeurs) {
        if (valeurs == null || valeurs.isEmpty()) {
            return null;
        }
        try {
            return newData.invoke(id, valeurs);
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    Object retrait(int... ids) {
        try {
            return newRemove.invoke(ids);
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /** Plusieurs paquets que le client applique dans la même image. La liste est gardée telle quelle : ne plus y toucher. */
    Object lot(List<Object> paquets) {
        try {
            return paquets.size() == 1 ? paquets.get(0) : newBundle.invoke((Iterable<Object>) paquets);
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /** Paquet qui tourne une entité vers « yaw » (en octets, 256 pour un tour), sans la déplacer. */
    Object rotation(int id, byte yaw) {
        try {
            return newRot.invoke(id, yaw, (byte) 0, false);
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /** Paquet qui place une entité montrée à un endroit ; le jeu la fait glisser jusque-là pendant sa durée de téléportation. */
    Object teleportation(int id, double x, double y, double z, float yaw) {
        try {
            return newTeleport.invoke(id, newPosition.invoke(newVec3.invoke(x, y, z), immobile, yaw, 0f), Set.of(), false);
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /** Un message de chat en paquet, à envoyer tel quel à plusieurs joueurs ; null si ce serveur ne sait pas le faire. */
    Object chat(net.kyori.adventure.text.Component texte) {
        if (newSystemChat == null) {
            return null;
        }
        try {
            return newSystemChat.invoke(texte, false);
        } catch (Throwable e) {
            return null;
        }
    }

    /** Ce serveur sait-il déplacer une entité de quelques blocs ? */
    boolean deplace() {
        return newPosRot != null;
    }

    /** Paquet qui déplace une entité de (dx, dy, dz) 4096e de blocs (moins de 8 blocs par axe) et la tourne vers « yaw ». */
    Object deplacement(int id, int dx, int dy, int dz, byte yaw) {
        try {
            if (newEcart != null) {
                return newPosRot.invoke(id, newEcart.invoke((short) dx, (short) dy, (short) dz), yaw, (byte) 0, false);
            }
            return newPosRot.invoke(id, (short) dx, (short) dy, (short) dz, yaw, (byte) 0, false);
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /** Un geste du bras droit (ou gauche) de l'entité ; null sur un serveur qui ne sait pas le faire. */
    Object geste(int id, boolean droit) {
        if (newSwing == null) {
            return null;
        }
        try {
            return newSwing.invoke(id, droit ? brasDroit : brasGauche, gesteNormal);
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /** La tête tournée vers « yaw » (octets) ; null sans ce paquet. */
    Object tete(Object handle, byte yaw) {
        if (newRotateHead == null) {
            return null;
        }
        try {
            return newRotateHead.invoke(handle, yaw);
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /** Les attributs que voit le jeu (la taille) ; null sans ce paquet. */
    Object attributs(int id, Object handle) {
        if (newAttributes == null) {
            return null;
        }
        try {
            return newAttributes.invoke(id, (Collection<?>) syncables.invoke(getAttributes.invoke(handle)));
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /** L'objet tenu en main droite ; null sans ce paquet. */
    Object equipement(int id, Object handle) {
        if (newEquipment == null) {
            return null;
        }
        try {
            Object objet = getItemBySlot.invoke(handle, mainDroite);
            return newEquipment.invoke(id, List.of(pair.invoke(mainDroite, objet)));
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    /** La connexion d'un joueur, à garder le temps de sa session ; null s'il n'en a pas encore. */
    Object connexion(Player joueur) {
        try {
            return getConnection.invoke(getHandle.invoke(joueur));
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    void envoyer(Object connexion, Object paquet) {
        try {
            send.invoke(connexion, paquet);
        } catch (Throwable e) {
            throw echec(e);
        }
    }

    private static RuntimeException echec(Throwable e) {
        if (e instanceof RuntimeException r) {
            return r;
        }
        if (e instanceof Error err) {
            throw err;
        }
        return new IllegalStateException(e);
    }
}
