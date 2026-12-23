package org.Cry_Legende.sHCargaison;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Shulker;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Fabrique les paquets des caisses. Chaque display d'une sorte de caisse est réglé une fois, sur une entité modèle que le
 * serveur sérialise : ses données (« gabarit ») servent ensuite à toutes les caisses de cette sorte, qui ne reçoivent que
 * leurs propres numéros d'entité. Une caisse ne coûte donc ni entité ni réglage, seulement quelques paquets. Les gabarits
 * sont refaits à chaque rechargement des réglages. Sur le fil principal seulement.
 */
final class Fabrique {

    /** Hausse du modèle pendant l'ouverture d'une caisse rare : le couvercle se soulève un peu. */
    private static final float LEVEE = 0.12f;
    /** Durée du saut d'ouverture, puis de la disparition, puis du repli du parachute, en ticks. */
    static final int DUREE_POP = 2, DUREE_FIN = 5, DUREE_REPLI = 8;
    /** Hauteur d'une ligne d'étiquette (10 pixels de texte, à 1/40 de bloc) et l'écart entre le texte et le faisceau. */
    private static final double LIGNE_TEXTE = 0.25, ECART_FAISCEAU = 0.15;

    /**
     * Ce qu'un display envoie, fait une fois : son type, ses données, son objet, les changements de ses poses, et sa lueur de
     * dernière caisse (null s'il n'en a pas).
     */
    private record Gabarit(Object type, List<?> donnees, List<?> objet, List<?> levee, List<?> repos, List<?> pop, List<?> fin,
                           List<?> repli, List<?> revele) {
    }

    private final Pont pont;
    private final Reglages reglages;
    private final Textes textes;
    private final World atelier;
    private final Map<String, Gabarit[]> corps = new HashMap<>();
    /** Le parachute de chaque sorte (à la taille de sa caisse) : celui du serveur, et celui d'un joueur (par joueur et par sorte). */
    private final Map<String, Gabarit[]> parachuteServeur = new HashMap<>();
    private final Map<String, Gabarit[]> parachuteJoueur = new HashMap<>();
    /** Les caisses habillées par un thème : par thème et par sorte. */
    private final Map<String, Gabarit[]> corpsTheme = new HashMap<>();
    /** Les caisses d'une Cargaison de joueur dont le modèle a une « tete: lanceur » : par joueur, par thème et par sorte. */
    private final Map<String, Gabarit[]> corpsJoueur = new HashMap<>();
    private final Map<String, Gabarit> etiquettes = new HashMap<>();
    /** La zone cliquable de chaque sorte, à la taille de sa caisse. */
    private final Map<String, Gabarit> zones = new HashMap<>();
    /** Le bloc invisible de chaque sorte, à la taille de sa zone (gardé entier : sa taille part dans un paquet d'attributs). */
    private final Map<String, Affichage> solides = new HashMap<>();
    private final Gabarit faisceauRare, faisceauRevelation;
    /** Un texte modèle, pour écrire l'étiquette d'une caisse rare en cours d'ouverture. */
    private final Affichage brouillon;

    /** @param theme le thème en cours, null sans thème */
    Fabrique(Pont pont, Reglages reglages, Textes textes, Reglages.Theme theme) {
        this.pont = pont;
        this.reglages = reglages;
        this.textes = textes;
        this.atelier = Bukkit.getWorlds().get(0);
        for (Reglages.Sorte s : reglages.sortes()) {
            corps.put(s.id(), modele(s, s.modele(), null));
            parachuteServeur.put(s.id(), parachute(null, s.taille()));
            Affichage z = Affichage.zone(pont, atelier, 0, 0, 0);
            Interaction in = z.zone();
            in.setInteractionWidth(reglages.ecran().boiteLargeur() * s.taille());
            in.setInteractionHeight(reglages.ecran().boiteHauteur() * s.taille());
            in.setResponsive(true);
            zones.put(s.id(), new Gabarit(pont.type(z.handle), pont.valeurs(z.handle), null, null, null, null, null, null, null));
            if (reglages.ecran().boiteSolide()) {
                solides.put(s.id(), solide(reglages.ecran().boiteLargeur() * s.taille()));
            }
        }
        faisceauRare = faisceau(reglages.faisceauRare());
        faisceauRevelation = faisceau(reglages.faisceauRevelation());
        brouillon = etiquetteModele();
        habiller(theme);
    }

    /** Prépare les caisses de ce thème, pour que son premier largage ne coûte pas plus qu'un autre. */
    void habiller(Reglages.Theme theme) {
        if (theme != null) {
            for (Reglages.Sorte s : reglages.sortes()) {
                List<Reglages.Partie> modele = theme.modeles().get(s.id());
                if (modele != null) {
                    corpsTheme.computeIfAbsent(theme.id() + "|" + s.id(), k -> modele(s, modele, null));
                }
            }
        }
    }

    // ------------------------------------------------------------------ gabarits

    /**
     * Un shulker invisible et muet, à la largeur de la zone cliquable : le jeu du joueur bute dessus comme sur un bloc, il ne
     * peut plus entrer dans la caisse. Le serveur ne le connaît pas : un pas raccourci par le jeu reste un pas permis.
     */
    private Affichage solide(float largeur) {
        Affichage a = Affichage.solide(pont, atelier, 0, 0, 0);
        Shulker sh = a.solide();
        sh.setInvisible(true);
        sh.setSilent(true);
        sh.setAI(false);
        sh.setGravity(false);
        sh.setPeek(0f);
        AttributeInstance echelle = sh.getAttribute(Attribute.SCALE);
        if (echelle != null) {
            echelle.setBaseValue(largeur);
        }
        return a;
    }

    /**
     * Les gabarits d'une sorte de caisse, à sa taille : sans « tete: lanceur » pour une Cargaison du serveur, avec le visage
     * du joueur à sa place pour la sienne. Une sorte avec une lueur a son contour lumineux dès le départ ; les autres
     * prennent celle des dernières caisses à la révélation. « modele » : celui de la sorte, ou celui de son thème.
     */
    private Gabarit[] modele(Reglages.Sorte s, List<Reglages.Partie> modele, PlayerProfile lanceur) {
        Reglages.Ecran e = reglages.ecran();
        float k = s.taille();
        List<Reglages.Partie> parties = new ArrayList<>(modele.size());
        for (Reglages.Partie p : modele) {
            if (!p.lanceur() || lanceur != null) {
                parties.add(p);
            }
        }
        Gabarit[] g = new Gabarit[parties.size()];
        for (int i = 0; i < g.length; i++) {
            Reglages.Partie p = parties.get(i);
            Affichage a = display(p, lanceur);
            Display d = a.display();
            d.setTeleportDuration(reglages.chute().duree());
            d.setDisplayWidth(1.6f * k);
            d.setDisplayHeight(1.6f * k);
            portee(d, Math.max(e.distance(), e.distanceRevelation()));
            if (s.lueur() != null) {
                d.setGlowing(true);
                d.setGlowColorOverride(s.lueur());
            }
            d.setTransformation(pose(p, k, 0f));
            List<?>[] deux = pont.separer(pont.valeurs(a.handle));
            pont.changements(a.handle);
            d.setTransformation(pose(p, k, LEVEE * k));
            a.relancer(Math.max(1, s.ouverture()));
            List<?> levee = pont.changements(a.handle);
            d.setTransformation(pose(p, k, 0f));
            a.relancer(4);
            List<?> repos = pont.changements(a.handle);
            d.setTransformation(pose(p, 1.15f * k, 0.05f * k));
            a.relancer(DUREE_POP);
            List<?> pop = pont.changements(a.handle);
            d.setTransformation(pose(p, 0.001f, 0f));
            a.relancer(DUREE_FIN);
            List<?> fin = pont.changements(a.handle);
            List<?> revele = null;
            if (s.lueur() == null && reglages.lueurRevelation() != null) {
                // seuls la lueur et sa couleur changent : le paquet ne touche pas à la pose du moment
                d.setGlowing(true);
                d.setGlowColorOverride(reglages.lueurRevelation());
                revele = pont.changements(a.handle);
            }
            g[i] = new Gabarit(pont.type(a.handle), deux[0], deux[1], levee, repos, pop, fin, null, revele);
        }
        return g;
    }

    /**
     * Les gabarits du corps d'une caisse : ceux de sa sorte, ou de son thème s'il a un modèle pour elle ; pour la Cargaison
     * d'un joueur, faits une fois avec son visage si le modèle a une « tete: lanceur ». Une sorte inconnue (retirée par un
     * rechargement) : une erreur. Un thème retiré : l'allure normale.
     */
    private Gabarit[] gabaritsCorps(Caisse c, PlayerProfile lanceur) {
        Reglages.Sorte s = c.sorte;
        Gabarit[] g = corps.get(s.id());
        if (g == null) {
            throw new IllegalStateException("sorte « " + s.id() + " » absente de config.yml");
        }
        Reglages.Theme theme = c.theme.isEmpty() ? null : reglages.theme(c.theme);
        List<Reglages.Partie> habit = theme == null ? null : theme.modeles().get(s.id());
        List<Reglages.Partie> modele = habit == null ? s.modele() : habit;
        String cle = habit == null ? "|" + s.id() : theme.id() + "|" + s.id();
        if (lanceur != null && modele.stream().anyMatch(Reglages.Partie::lanceur)) {
            return corpsJoueur.computeIfAbsent(lanceur.getId() + "|" + cle, k -> modele(s, modele, lanceur));
        }
        return habit == null ? g : corpsTheme.computeIfAbsent(cle, k -> modele(s, habit, null));
    }

    /**
     * Le parachute, à la taille « k » de la caisse qu'il porte : celui du serveur (sans visage), ou celui d'un joueur (son
     * visage à la place de « tete: lanceur »).
     */
    private Gabarit[] parachute(PlayerProfile lanceur, float k) {
        List<Reglages.Partie> parties = new ArrayList<>();
        for (Reglages.Partie p : reglages.chute().parachute()) {
            if (!p.lanceur() || lanceur != null) {
                parties.add(p);
            }
        }
        if (reglages.chute().duree() <= 0 || reglages.chute().hauteur() <= 0) {
            return new Gabarit[0];
        }
        Gabarit[] g = new Gabarit[parties.size()];
        for (int i = 0; i < g.length; i++) {
            Reglages.Partie p = parties.get(i);
            Affichage a = display(p, lanceur);
            Display d = a.display();
            d.setTeleportDuration(reglages.chute().duree());
            d.setDisplayWidth(4f * k);
            d.setDisplayHeight(4f * k);
            portee(d, reglages.ecran().distance());
            d.setTransformation(pose(p, k, 0f));
            List<?>[] deux = pont.separer(pont.valeurs(a.handle));
            pont.changements(a.handle);
            d.setTransformation(pose(p, 0.001f, 0.6f * k));
            a.relancer(DUREE_REPLI);
            g[i] = new Gabarit(pont.type(a.handle), deux[0], deux[1], null, null, null, null, pont.changements(a.handle), null);
        }
        return g;
    }

    private Gabarit faisceau(Reglages.Faisceau f) {
        Affichage a = Affichage.bloc(pont, atelier, 0, 0, 0);
        BlockDisplay b = a.bloc();
        b.setBlock(Reglages.blocDe(f.bloc(), "faisceau"));
        b.setBrightness(new Display.Brightness(15, 15));
        float l = f.largeur();
        b.setTransformation(new Transformation(new Vector3f(-l / 2, 0, -l / 2), new Quaternionf(), new Vector3f(l, f.hauteur(), l), new Quaternionf()));
        b.setDisplayWidth(Math.max(1f, l));
        b.setDisplayHeight(f.hauteur());
        portee(b, Math.max(Math.max(reglages.ecran().distanceFaisceau(), reglages.ecran().distanceRevelation()), 16));
        return new Gabarit(pont.type(a.handle), pont.valeurs(a.handle), null, null, null, null, null, null, null);
    }

    private Affichage etiquetteModele() {
        Affichage t = Affichage.texte(pont, atelier, 0, 0, 0);
        styleTexte(t.texte());
        portee(t.display(), Math.max(8, reglages.ecran().distanceTexte()));
        return t;
    }

    private Gabarit etiquette(Reglages.Sorte s, String nomLanceur) {
        return etiquettes.computeIfAbsent(s.id() + "|" + (nomLanceur == null ? "" : nomLanceur), k -> {
            Affichage t = etiquetteModele();
            t.texte().text(Textes.simple(String.join("\n", lignes(s, nomLanceur))));
            return new Gabarit(pont.type(t.handle), pont.valeurs(t.handle), null, null, null, null, null, null, null);
        });
    }

    private List<String> lignes(Reglages.Sorte s, String nomLanceur) {
        if (nomLanceur != null && textes.existe("etiquette." + s.id() + "-lanceur")) {
            return textes.lignes("etiquette." + s.id() + "-lanceur", "lanceur", nomLanceur);
        }
        return textes.lignes("etiquette." + s.id(), "lanceur", nomLanceur == null ? "" : nomLanceur);
    }

    // ------------------------------------------------------------------ caisses

    /**
     * Les numéros et les paquets d'une caisse, dans le monde de l'arène. « lanceur » : le profil du joueur qui a lancé la
     * Cargaison (son visage sur le parachute), ou null ; « nomLanceur » : son pseudo pour l'étiquette, ou null.
     */
    Caisse.Rendu construire(Caisse c, World monde, PlayerProfile lanceur, String nomLanceur) {
        Reglages.Ecran e = reglages.ecran();
        double haut = c.y + reglages.chute().hauteur();
        Caisse.Rendu r = new Caisse.Rendu();
        List<Integer> ids = new ArrayList<>(12);

        Gabarit[] gc = gabaritsCorps(c, lanceur);
        int n = gc.length;
        r.corps = new int[n];
        r.corpsHaut = new Object[n];
        r.corpsSol = new Object[n];
        r.corpsDonnees = new Object[n];
        r.corpsObjets = new Object[n];
        r.corpsChute = new Object[n];
        r.corpsLevee = new Object[n];
        r.corpsRepos = new Object[n];
        r.corpsPop = new Object[n];
        r.corpsFin = new Object[n];
        r.corpsRevele = new Object[n];
        for (int i = 0; i < n; i++) {
            Gabarit g = gc[i];
            int id = pont.nouvelId(monde);
            UUID u = uuid();
            r.corps[i] = id;
            r.corpsHaut[i] = pont.apparitionType(g.type, id, u, c.x, haut, c.z, c.yaw);
            r.corpsSol[i] = pont.apparitionType(g.type, id, u, c.x, c.y, c.z, c.yaw);
            r.corpsDonnees[i] = pont.donnees(id, g.donnees);
            r.corpsObjets[i] = pont.donnees(id, g.objet);
            r.corpsChute[i] = pont.teleportation(id, c.x, c.y, c.z, c.yaw);
            r.corpsLevee[i] = pont.donnees(id, g.levee);
            r.corpsRepos[i] = pont.donnees(id, g.repos);
            r.corpsPop[i] = pont.donnees(id, g.pop);
            r.corpsFin[i] = pont.donnees(id, g.fin);
            r.corpsRevele[i] = g.revele == null ? null : pont.donnees(id, g.revele);
            ids.add(id);
        }

        Gabarit[] gp = lanceur == null ? parachuteServeur.getOrDefault(c.sorte.id(), new Gabarit[0])
                : parachuteJoueur.computeIfAbsent(lanceur.getId() + "|" + c.sorte.id(), k -> parachute(lanceur, c.sorte.taille()));
        int m = gp.length;
        r.parachute = new int[m];
        r.paraHaut = new Object[m];
        r.paraDonnees = new Object[m];
        r.paraObjets = new Object[m];
        r.paraChute = new Object[m];
        r.paraRepli = new Object[m];
        for (int i = 0; i < m; i++) {
            Gabarit g = gp[i];
            int id = pont.nouvelId(monde);
            r.parachute[i] = id;
            r.paraHaut[i] = pont.apparitionType(g.type, id, uuid(), c.x, haut, c.z, c.yaw);
            r.paraDonnees[i] = pont.donnees(id, g.donnees);
            r.paraObjets[i] = pont.donnees(id, g.objet);
            r.paraChute[i] = pont.teleportation(id, c.x, c.y, c.z, c.yaw);
            r.paraRepli[i] = pont.donnees(id, g.repli);
            ids.add(id);
        }

        Gabarit ge = etiquette(c.sorte, nomLanceur);
        r.etiquette = pont.nouvelId(monde);
        r.etiquetteAjout = pont.apparitionType(ge.type, r.etiquette, uuid(), c.x, c.y + e.hauteurTexte() * c.sorte.taille(), c.z, 0f);
        r.etiquetteDonnees = pont.donnees(r.etiquette, ge.donnees);
        r.etiquetteCourante = r.etiquetteDonnees;
        ids.add(r.etiquette);

        r.departFaisceau = departFaisceau(c.sorte, nomLanceur);
        if (c.sorte.faisceau()) {
            poserFaisceau(r, c, monde, faisceauRare);
            ids.add(r.faisceau);
        }

        Gabarit zone = zones.get(c.sorte.id());
        r.zone = pont.nouvelId(monde);
        r.zoneAjout = pont.apparitionType(zone.type, r.zone, uuid(), c.x, c.y, c.z, 0f);
        r.zoneDonnees = pont.donnees(r.zone, zone.donnees);
        ids.add(r.zone);

        Affichage sol = solides.get(c.sorte.id());
        if (sol != null) {
            r.solide = pont.nouvelId(monde);
            r.solideAjout = pont.apparitionType(pont.type(sol.handle), r.solide, uuid(), c.x, c.y, c.z, 0f);
            r.solideDonnees = pont.donnees(r.solide, pont.valeurs(sol.handle));
            r.solideTaille = pont.attributs(r.solide, sol.handle);
            ids.add(r.solide);
        }

        r.tous = ids.stream().mapToInt(Integer::intValue).toArray();
        r.toutRetrait = pont.retrait(r.tous);
        r.paraRetrait = m == 0 ? null : pont.retrait(r.parachute);
        return r;
    }

    /** Ajoute un faisceau à une caisse qui n'en avait pas (dernières caisses). */
    void reveler(Caisse c, World monde) {
        poserFaisceau(c.rendu, c, monde, faisceauRevelation);
        int[] tous = java.util.Arrays.copyOf(c.rendu.tous, c.rendu.tous.length + 1);
        tous[tous.length - 1] = c.rendu.faisceau;
        c.rendu.tous = tous;
        c.rendu.toutRetrait = pont.retrait(tous);
    }

    /**
     * La base du faisceau, juste au-dessus de l'étiquette de la caisse (la plus haute des deux pour une caisse rare :
     * la sienne ou celle de l'ouverture). Parti du haut de la caisse, il traversait le texte et le cachait
     * (Cargaison du 28 novembre 2026).
     */
    private double departFaisceau(Reglages.Sorte s, String nomLanceur) {
        int n = lignes(s, nomLanceur).size();
        if (s.ouverture() > 0) {
            n = Math.max(n, textes.lignes("etiquette.ouverture", "joueur", "", "barre", "").size());
        }
        return reglages.ecran().hauteurTexte() * s.taille() + LIGNE_TEXTE * n + ECART_FAISCEAU;
    }

    private void poserFaisceau(Caisse.Rendu r, Caisse c, World monde, Gabarit g) {
        r.faisceau = pont.nouvelId(monde);
        r.faisceauAjout = pont.apparitionType(g.type, r.faisceau, uuid(), c.x, c.y + r.departFaisceau, c.z, 0f);
        r.faisceauDonnees = pont.donnees(r.faisceau, g.donnees);
    }

    /** Le texte de l'étiquette pendant qu'un joueur ouvre la caisse (rare), avec sa barre d'avancée, en paquet de données. */
    Object etiquetteOuverture(Caisse c, String nom, String barre) {
        brouillon.texte().text(Textes.simple(String.join("\n", textes.lignes("etiquette.ouverture", "joueur", nom, "barre", barre))));
        c.rendu.etiquetteCourante = pont.donnees(c.rendu.etiquette, pont.valeurs(brouillon.handle));
        return c.rendu.etiquetteCourante;
    }

    /** Le texte normal de l'étiquette, après une ouverture interrompue. */
    Object etiquetteNormale(Caisse c) {
        c.rendu.etiquetteCourante = c.rendu.etiquetteDonnees;
        return c.rendu.etiquetteDonnees;
    }

    private static UUID uuid() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        return new UUID(r.nextLong(), r.nextLong());
    }

    // ------------------------------------------------------------------ réglages des displays

    /** Le style des textes flottants d'Opale : sans fond, avec ombre, debout face au joueur. */
    void styleTexte(TextDisplay t) {
        t.setBillboard(Display.Billboard.VERTICAL);
        t.setBrightness(new Display.Brightness(15, 15));
        t.setSeeThrough(false);
        t.setShadowed(true);
        t.setDefaultBackground(false);
        t.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
        t.setAlignment(TextDisplay.TextAlignment.CENTER);
        t.setLineWidth(400);
        t.setDisplayWidth(3f);
        t.setDisplayHeight(1.5f);
    }

    /** Un display modèle d'une partie : un objet (ou une tête), ou un bloc. */
    private Affichage display(Reglages.Partie p, PlayerProfile lanceur) {
        Reglages.Ecran e = reglages.ecran();
        Affichage a;
        if (p.bloc() != null) {
            a = Affichage.bloc(pont, atelier, 0, 0, 0);
            a.bloc().setBlock(Reglages.blocDe(p.bloc(), "bloc"));
        } else {
            a = Affichage.objet(pont, atelier, 0, 0, 0);
            ItemDisplay d = a.objet();
            d.setItemStack(p.lanceur() ? tete(lanceur) : objet(p.objet(), p.tete(), p.modele()));
            d.setItemDisplayTransform(p.contexte());
        }
        a.display().setBrightness(new Display.Brightness(e.luminositeBloc(), e.luminositeCiel()));
        return a;
    }

    /**
     * La pose d'un display. Décalage = translation (plus « monte » en hauteur), angle = rotation gauche Rx · Ry · Rz en
     * degrés, taille = échelle par axe ; « facteur » multiplie le décalage et la taille (apparition, disparition).
     */
    static Transformation pose(Reglages.Partie p, float facteur, float monte) {
        Quaternionf angle = new Quaternionf().rotateXYZ((float) Math.toRadians(p.ax()), (float) Math.toRadians(p.ay()), (float) Math.toRadians(p.az()));
        return new Transformation(new Vector3f(p.dx() * facteur, p.dy() * facteur + monte, p.dz() * facteur), angle,
                new Vector3f(p.tx() * facteur, p.ty() * facteur, p.tz() * facteur), new Quaternionf());
    }

    /** Le jeu ne dessine un display qu'à view_range × 64 blocs : la distance voulue doit y tenir. */
    static void portee(Display d, double blocs) {
        if (blocs > 60) {
            d.setViewRange((float) (blocs / 60.0));
        }
    }

    /** La tête d'un joueur, avec sa peau : son profil porte déjà la texture. */
    static ItemStack tete(PlayerProfile profil) {
        ItemStack t = new ItemStack(Material.PLAYER_HEAD);
        if (profil != null) {
            SkullMeta meta = (SkullMeta) t.getItemMeta();
            meta.setPlayerProfile(profil);
            t.setItemMeta(meta);
        }
        return t;
    }

    /** Un objet du jeu, éventuellement avec son modèle, ou une tête à texture quand « tete » n'est pas vide. */
    static ItemStack objet(Material materiau, String tete, String modele) {
        if (tete != null && !tete.isEmpty()) {
            ItemStack t = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) t.getItemMeta();
            PlayerProfile profil = Bukkit.createProfile(UUID.nameUUIDFromBytes(tete.getBytes(StandardCharsets.UTF_8)), "SHCargaison");
            profil.setProperty(new ProfileProperty("textures", texture(tete)));
            meta.setPlayerProfile(profil);
            t.setItemMeta(meta);
            return t;
        }
        ItemStack objet = new ItemStack(materiau);
        if (modele != null && !modele.isEmpty()) {
            ItemMeta meta = objet.getItemMeta();
            meta.setItemModel(NamespacedKey.fromString(modele));
            objet.setItemMeta(meta);
        }
        return objet;
    }

    /** La valeur d'une texture : celle que donne un site de têtes, ou l'adresse de l'image qu'on met dans la valeur. */
    static String texture(String t) {
        if (t.startsWith("http://") || t.startsWith("https://")) {
            String json = "{\"textures\":{\"SKIN\":{\"url\":\"" + t + "\"}}}";
            return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        }
        return t;
    }
}
