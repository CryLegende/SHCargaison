package org.Cry_Legende.sHCargaison;

import org.Cry_Legende.socle.NomsJeu;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ItemDisplay;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** Ce que dit config.yml, lu une fois et vérifié : une valeur fausse arrête la lecture avec la clé fautive. */
record Reglages(String monde, Map<String, Type> types, List<Sorte> sortes, Chute chute, Ouverture ouverture, int revelation,
                Color lueurRevelation, Faisceau faisceauRare, Faisceau faisceauRevelation, Ecran ecran, Statue statue,
                Map<String, Fusee> fusees, Sons sons, Particules particules, Editeur editeur, List<String> premierDemarrage,
                Titres titres, Map<String, Theme> themes, int delaiSomme) {

    /** Le mot de /shcargaison theme qui retire le thème. */
    static final String SANS_THEME = "aucun";

    /** Les sections que le serveur remplit à sa façon : dans le jar, ce ne sont que des exemples. */
    static final String[] CONTENUS = {"types", "caisses", "themes", "fusees"};

    /**
     * Un type de Cargaison, lancé par /shcargaison start &lt;type&gt; ou par une fusée. Les caisses d'une vague suivent les
     * joueurs de l'arène : « parJoueurMin » à « parJoueurMax » caisses pour chacun (tiré une fois par vague), entre
     * « caissesMin » et « caissesMax ». Durées en ticks.
     */
    record Type(String id, String nom, int vagues, int pause, int duree, double parJoueurMin, double parJoueurMax, int caissesMin,
                int caissesMax, int entreLargages, int relance, int margeFin, double premierLargage, int joueursMinimum, boolean titre,
                List<String> meilleurCollecteur, List<String> resultats) {
    }

    /** Une sorte de caisse (ordinaire, rare...). « taille » : l'échelle du modèle ; « lueur » : son contour lumineux, ou null. */
    record Sorte(String id, double part, String nom, int lotsParCaisse, int ouverture, boolean faisceau, float taille, Color lueur,
                 List<Partie> modele, List<Lot> lots, Map<String, Lot> parId) {
    }

    /**
     * L'habit des caisses pendant une fête : un modèle par sorte de caisse. Une sorte qui n'y est pas garde le sien.
     *
     * @param modeles le modèle de chaque sorte habillée, par identifiant de sorte
     */
    record Theme(String id, Map<String, List<Partie>> modeles) {
    }

    /**
     * Un display d'un modèle : un objet (objet ou tete) ou un bloc. tete vaut « lanceur » pour le visage du joueur qui a
     * lancé la Cargaison (rien n'est montré quand c'est le serveur).
     */
    record Partie(Material objet, String tete, String bloc, String modele, ItemDisplay.ItemDisplayTransform contexte,
                  float tx, float ty, float tz, float dx, float dy, float dz, float ax, float ay, float az) {

        boolean lanceur() {
            return "lanceur".equalsIgnoreCase(tete);
        }
    }

    /**
     * @param duree          en ticks, au plus 59 (le jeu ne fait pas glisser plus longtemps)
     * @param presDesJoueurs chances en plus d'un emplacement pour chaque joueur à moins de « rayonJoueurs » blocs (0 : au hasard)
     */
    record Chute(double hauteur, int duree, List<Partie> parachute, double presDesJoueurs, double rayonJoueurs) {
    }

    /**
     * @param toleranceMaintien ticks sans clic droit du joueur qui ouvre une caisse rare avant qu'elle compte comme lâchée
     * @param prefixeBedrock    début du pseudo des joueurs Bedrock, qui ouvrent une caisse rare sans garder le clic
     */
    record Ouverture(double portee, long delaiJoueur, double eloignementMax, int toleranceMaintien, String prefixeBedrock) {
    }

    /** @param bloc nom du bloc (purple_stained_glass), vérifié au chargement par {@link #verifierBlocs} */
    record Faisceau(String bloc, float largeur, float hauteur) {
    }

    record Ecran(double distance, double distanceTexte, double distanceFaisceau, double distanceRevelation, int periode, int reprise,
                 double hauteurTexte, float boiteLargeur, float boiteHauteur, boolean boiteSolide, int luminositeBloc, int luminositeCiel) {
    }

    record Statue(float taille, int tempo, double distance, double hauteurTexte) {
    }

    /** Durées d'un titre au milieu de l'écran, en millisecondes : fondu d'apparition, maintien, fondu de disparition. */
    record Titres(long apparition, long maintien, long disparition) {
    }

    record Fusee(String id, String type, Material objet, String modele, boolean brille, int joueursMinimum, long delai) {
    }

    record Son(String nom, float volume, float hauteur) {
        static final Son AUCUN = new Son("", 0, 1);

        boolean existe() {
            return !nom.isEmpty();
        }
    }

    record Sons(Son atterrissage, Son ouverture, Son ouvertureRare, Son maintien, Son rareOuverte, Son interruption, Son refus, Son fusee,
                Son revelation) {
    }

    record Particule(Particle type, int nombre, double etalement) {
    }

    record Particules(Particule atterrissage, Particule ouverture, Particule ouvertureRare, Particule revelation, Particule fusee) {
    }

    record Editeur(double distance, Material outil) {
    }

    Type type(String id) {
        return types.get(id.toLowerCase(Locale.ROOT));
    }

    Sorte sorte(String id) {
        for (Sorte s : sortes) {
            if (s.id().equalsIgnoreCase(id)) {
                return s;
            }
        }
        return null;
    }

    /** Le thème de ce nom, sans tenir compte des majuscules ; null s'il n'existe pas. */
    Theme theme(String id) {
        for (Theme t : themes.values()) {
            if (t.id().equalsIgnoreCase(id)) {
                return t;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ lecture

    static Reglages lire(YamlConfiguration fichier, YamlConfiguration defauts) {
        return lire(fichier, defauts, avertissement -> { });
    }

    /**
     * Comme {@link #lire(YamlConfiguration, YamlConfiguration)} ; un nom d'objet du jeu inconnu (bloc, objet,
     * particule renommés par une mise à jour de Minecraft) n'arrête pas la lecture : « avertir » le reçoit et
     * l'entrée est ignorée.
     */
    static Reglages lire(YamlConfiguration fichier, YamlConfiguration defauts, Consumer<String> avertir) {
        Lecteur l = new Lecteur(fichier, defauts, avertir);
        String monde = l.texte("monde").trim();
        if (monde.isEmpty()) {
            throw new IllegalArgumentException("« monde » : le nom du monde de l'arène");
        }

        Map<String, Type> types = new LinkedHashMap<>();
        for (String id : l.cles("types")) {
            String p = "types." + id;
            double parMin = l.reel(p + ".caisses-par-joueur-min", 0, 1000), parMax = l.reel(p + ".caisses-par-joueur-max", 0, 1000);
            if (parMax < parMin) {
                throw new IllegalArgumentException("« " + p + ".caisses-par-joueur-max » : au moins caisses-par-joueur-min (" + parMin + ")");
            }
            int min = l.entier(p + ".caisses-min", 1, 5000), max = l.entier(p + ".caisses-max", 1, 5000);
            if (max < min) {
                throw new IllegalArgumentException("« " + p + ".caisses-max » : au moins caisses-min (" + min + ")");
            }
            int duree = l.duree(p + ".duree", 20, 20 * 3600);
            int entre = l.duree(p + ".entre-largages", 20, 20 * 600);
            int relance = l.duree(p + ".relance", 0, entre);
            int marge = l.duree(p + ".marge-fin", 0, duree - 20);
            int vagues = l.entier(p + ".vagues", 1, 20);
            types.put(id.toLowerCase(Locale.ROOT), new Type(id.toLowerCase(Locale.ROOT), l.texte(p + ".nom"), vagues,
                    vagues > 1 ? l.duree(p + ".pause", 0, 20 * 3600) : 0, duree, parMin, parMax, min, max, entre, relance, marge,
                    l.reel(p + ".premier-largage", 1, 10), l.entier(p + ".joueurs-minimum", 0, 1000), l.bool(p + ".titre"),
                    commandes(l, p + ".meilleur-collecteur"), commandes(l, p + ".resultats")));
        }
        if (types.isEmpty()) {
            throw new IllegalArgumentException("« types » : au moins un type de Cargaison");
        }

        List<Sorte> sortes = new ArrayList<>();
        double autres = 0;
        for (String id : l.cles("caisses")) {
            String p = "caisses." + id;
            double part = l.reel(p + ".part", 0, 100);
            if (!sortes.isEmpty()) {
                autres += part;
            }
            List<Partie> modele = parties(l, p + ".modele");
            if (modele.isEmpty()) {
                throw new IllegalArgumentException("« " + p + ".modele » : au moins un display");
            }
            Map<String, Lot> parId = new LinkedHashMap<>();
            int rang = 0;
            for (String lotId : l.cles(p + ".lots")) {
                String q = p + ".lots." + lotId;
                parId.put(lotId, lot(l, q, lotId, rang++));
            }
            for (Lot lot : parId.values()) {
                if (!lot.sinon().isEmpty() && !parId.containsKey(lot.sinon())) {
                    throw new IllegalArgumentException("« " + p + ".lots." + lot.id() + ".sinon » : le lot « " + lot.sinon() + " » n'existe pas dans " + p + ".lots");
                }
            }
            if (parId.values().stream().noneMatch(lot -> lot.poids() > 0)) {
                throw new IllegalArgumentException("« " + p + ".lots » : au moins un lot avec un poids");
            }
            sortes.add(new Sorte(id, part, l.texte(p + ".nom"), l.entier(p + ".lots-par-caisse", 1, 20),
                    l.duree(p + ".ouverture", 0, 20 * 60), l.bool(p + ".faisceau"), l.reelFacultatif(p + ".taille", 1, 0.2, 5),
                    l.couleur(p + ".lueur"), modele, List.copyOf(parId.values()), Collections.unmodifiableMap(parId)));
        }
        if (sortes.isEmpty()) {
            throw new IllegalArgumentException("« caisses » : au moins une sorte de caisse");
        }
        if (autres > 100) {
            throw new IllegalArgumentException("« caisses » : les parts des sortes après la première dépassent 100 %");
        }

        Map<String, Theme> themes = themes(l, sortes);

        double hauteur = l.reel("chute.hauteur", 0, 120);
        int chuteDuree = l.duree("chute.duree", 0, 59);
        Chute chute = new Chute(hauteur, chuteDuree, parties(l, "chute.parachute"), l.reel("chute.pres-des-joueurs", 0, 100),
                l.reel("chute.rayon-joueurs", 1, 256));

        Ouverture ouverture = new Ouverture(l.reel("ouverture.portee", 1, 16), l.millis("ouverture.delai-joueur"),
                l.reel("ouverture.eloignement-max", 1, 32), l.duree("ouverture.tolerance-maintien", 2, 100),
                l.texteFacultatif("ouverture.prefixe-bedrock").trim());

        Ecran ecran = new Ecran(l.reel("affichage.distance", 8, 256), l.reel("affichage.distance-texte", 0, 256),
                l.reel("affichage.distance-faisceau", 0, 512), l.reel("affichage.distance-revelation", 0, 512),
                l.entier("affichage.periode", 1, 200), l.duree("affichage.reprise", 0, 400),
                l.reel("affichage.hauteur-texte", -4, 8), l.reel("affichage.boite.largeur", 0.1, 8), l.reel("affichage.boite.hauteur", 0.1, 8),
                l.bool("affichage.boite.solide"),
                l.entier("affichage.luminosite.bloc", 0, 15), l.entier("affichage.luminosite.ciel", 0, 15));

        Statue statue = new Statue(l.reel("statue.taille", 0.1, 16), l.duree("statue.tempo", 1, 200), l.reel("statue.distance", 8, 512),
                l.reel("statue.hauteur-texte", -4, 16));

        Map<String, Fusee> fusees = new LinkedHashMap<>();
        for (String id : l.cles("fusees")) {
            String p = "fusees." + id;
            String type = l.texte(p + ".type").trim().toLowerCase(Locale.ROOT);
            if (!types.containsKey(type)) {
                throw new IllegalArgumentException("« " + p + ".type » : « " + type + " » n'est pas dans types");
            }
            Material objetFusee = l.objetFacultatif(p + ".objet");
            if (objetFusee == null) {
                l.avertir("« " + p + ".objet » : « " + l.texte(p + ".objet").trim() + " » n'est pas un objet du jeu, fusée ignorée");
                continue;
            }
            fusees.put(id.toLowerCase(Locale.ROOT), new Fusee(id.toLowerCase(Locale.ROOT), type, objetFusee, l.modele(p + ".modele"),
                    l.bool(p + ".brille"), l.entier(p + ".joueurs-minimum", 0, 1000), l.millis(p + ".delai")));
        }

        Sons sons = new Sons(l.son("sons.atterrissage"), l.son("sons.ouverture"), l.son("sons.ouverture-rare"), l.son("sons.maintien"),
                l.son("sons.rare-ouverte"), l.son("sons.interruption"), l.son("sons.refus"), l.son("sons.fusee"), l.son("sons.revelation"));
        Particules particules = new Particules(l.particule("particules.atterrissage"), l.particule("particules.ouverture"),
                l.particule("particules.ouverture-rare"), l.particule("particules.revelation"), l.particule("particules.fusee"));

        return new Reglages(monde, Collections.unmodifiableMap(types), List.copyOf(sortes), chute, ouverture,
                l.entier("revelation.restantes", 0, 1000), l.couleur("revelation.lueur"), l.faisceau("faisceaux.rare"),
                l.faisceau("faisceaux.revelation"), ecran, statue,
                Collections.unmodifiableMap(fusees), sons, particules,
                new Editeur(l.reel("editeur.distance", 8, 256), l.objetOuJar("editeur.outil")), commandes(l, "premier-demarrage"),
                new Titres(l.millis("affichage.titres.apparition"), l.millis("affichage.titres.maintien"),
                        l.millis("affichage.titres.disparition")), themes, l.duree("somme.delai", 0, 20 * 60));
    }

    /** La section themes du fichier du serveur ; ceux du jar ne sont qu'un exemple. */
    private static Map<String, Theme> themes(Lecteur l, List<Sorte> sortes) {
        Map<String, Theme> themes = new LinkedHashMap<>();
        for (String id : l.clesDuFichier("themes")) {
            String p = "themes." + id;
            if (id.equalsIgnoreCase(SANS_THEME)) {
                throw new IllegalArgumentException("« " + p + " » : « " + SANS_THEME + " » est le mot qui retire le thème, choisir un autre nom");
            }
            Map<String, List<Partie>> modeles = new LinkedHashMap<>();
            for (String nom : l.clesDuFichier(p)) {
                Sorte sorte = sortes.stream().filter(s -> s.id().equalsIgnoreCase(nom)).findFirst().orElse(null);
                if (sorte == null) {
                    l.avertir("« " + p + "." + nom + " » : aucune sorte de caisse de ce nom (caisses), modèle ignoré");
                    continue;
                }
                List<Partie> modele = parties(l, p + "." + nom);
                if (!modele.isEmpty()) {
                    modeles.put(sorte.id(), modele);
                }
            }
            themes.put(id, new Theme(id, Collections.unmodifiableMap(modeles)));
        }
        return Collections.unmodifiableMap(themes);
    }

    private static Lot lot(Lecteur l, String p, String id, int rang) {
        double poids = l.reel(p + ".poids", 0, 1_000_000);
        List<Lot.Objet> objets = new ArrayList<>();
        for (String o : l.textesFacultatifs(p + ".objets")) {
            String[] mots = o.trim().split("\\s+");
            Material m = NomsJeu.materiau(mots[0], null, null);
            if (m == null) {
                l.avertir("« " + p + ".objets » : « " + mots[0] + " » n'est pas un objet du jeu, objet ignoré");
                continue;
            }
            if (air(m)) {
                throw new IllegalArgumentException("« " + p + ".objets » : « " + mots[0] + " » n'est pas un objet du jeu");
            }
            int n = 1;
            if (mots.length > 1) {
                try {
                    n = Integer.parseInt(mots[1]);
                } catch (NumberFormatException e) {
                    n = -1;
                }
            }
            if (n < 1 || n > 6400 || mots.length > 2) {
                throw new IllegalArgumentException("« " + p + ".objets » : « " + o + " », écrire « MATERIAU nombre » (GRASS_BLOCK 32)");
            }
            objets.add(new Lot.Objet(m, n));
        }
        String ligne = l.texteFacultatif(p + ".ligne"), total = l.texteFacultatif(p + ".total").trim();
        Somme.Part somme;
        try {
            somme = Somme.part(ligne, total, l.boolFacultatif(p + ".monnaie"));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("« " + p + ".total » : " + e.getMessage());
        }
        return new Lot(id, poids, Somme.ligne(ligne), commandes(l, p + ".commandes"), List.copyOf(objets),
                l.texteFacultatif(p + ".sauf-permission").trim(), l.texteFacultatif(p + ".sinon").trim(), l.date(p + ".du"), l.date(p + ".au"), rang, somme);
    }

    private static List<String> commandes(Lecteur l, String cle) {
        List<String> out = new ArrayList<>();
        for (String c : l.textesFacultatifs(cle)) {
            String t = c.trim();
            if (t.startsWith("/")) {
                t = t.substring(1);
            }
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return List.copyOf(out);
    }

    private static List<Partie> parties(Lecteur l, String cle) {
        List<Partie> out = new ArrayList<>();
        List<?> brut = l.listeFacultative(cle);
        for (int i = 0; i < brut.size(); i++) {
            Partie partie = partie(l, cle + "[" + (i + 1) + "]", brut.get(i));
            if (partie != null) {
                out.add(partie);
            }
        }
        return List.copyOf(out);
    }

    /** Un display du modèle, ou null (avec un avertissement) quand son objet ou son bloc n'existe pas dans le jeu. */
    private static Partie partie(Lecteur l, String chemin, Object brut) {
        if (!(brut instanceof Map<?, ?> m)) {
            throw new IllegalArgumentException("« " + chemin + " » : une liste de réglages (objet, taille, ...)");
        }
        String objet = chaine(m.get("objet")), tete = chaine(m.get("tete")), bloc = chaine(m.get("bloc")), modele = chaine(m.get("modele"));
        int sources = (objet.isEmpty() ? 0 : 1) + (tete.isEmpty() ? 0 : 1) + (bloc.isEmpty() ? 0 : 1);
        if (sources != 1) {
            throw new IllegalArgumentException("« " + chemin + " » : « objet », « tete » ou « bloc », un seul des trois");
        }
        Material materiau = null;
        if (!objet.isEmpty()) {
            materiau = NomsJeu.materiau(objet, null, null);
            if (materiau == null) {
                l.avertir("« " + chemin + ".objet » : « " + objet + " » n'est pas un objet du jeu, display ignoré");
                return null;
            }
            if (air(materiau)) {
                throw new IllegalArgumentException("« " + chemin + ".objet » : « " + objet + " » n'est pas un objet du jeu");
            }
        }
        String donneesBloc = bloc.isEmpty() ? null : nomBloc(bloc);
        if (donneesBloc != null && !blocConnu(donneesBloc)) {
            l.avertir("« " + chemin + ".bloc » : « " + bloc + " » n'est pas un bloc du jeu, display ignoré");
            return null;
        }
        if (!modele.isEmpty() && NamespacedKey.fromString(modele) == null) {
            throw new IllegalArgumentException("« " + chemin + ".modele » : « " + modele + " » n'est pas un nom de modèle (monpack:caisse)");
        }
        String c = chaine(m.get("transformation")).isEmpty() ? "FIXED" : chaine(m.get("transformation")).toUpperCase(Locale.ROOT);
        ItemDisplay.ItemDisplayTransform contexte;
        try {
            contexte = ItemDisplay.ItemDisplayTransform.valueOf(c);
        } catch (IllegalArgumentException e) {
            l.avertir("« " + chemin + ".transformation » : « " + c + " » n'existe pas (FIXED, GROUND, HEAD, GUI, NONE...), FIXED à la place");
            contexte = ItemDisplay.ItemDisplayTransform.FIXED;
        }
        Object d = m.get("decalage"), a = m.get("angle"), taille = m.get("taille");
        float tx, ty, tz;
        if (taille instanceof Map<?, ?> axes) {
            tx = nombre(axes.get("x"), 1, 0.001, 64, chemin + ".taille.x");
            ty = nombre(axes.get("y"), 1, 0.001, 64, chemin + ".taille.y");
            tz = nombre(axes.get("z"), 1, 0.001, 64, chemin + ".taille.z");
        } else if (taille == null || taille instanceof Number) {
            tx = ty = tz = nombre(taille, 1, 0.001, 64, chemin + ".taille");
        } else {
            throw new IllegalArgumentException("« " + chemin + ".taille » : un nombre, ou x, y et z");
        }
        return new Partie(materiau, tete, donneesBloc, modele, contexte, tx, ty, tz,
                nombre(sous(d, "x"), 0, -64, 64, chemin + ".decalage.x"), nombre(sous(d, "y"), 0, -64, 64, chemin + ".decalage.y"),
                nombre(sous(d, "z"), 0, -64, 64, chemin + ".decalage.z"),
                nombre(sous(a, "x"), 0, -360, 360, chemin + ".angle.x"), nombre(sous(a, "y"), 0, -360, 360, chemin + ".angle.y"),
                nombre(sous(a, "z"), 0, -360, 360, chemin + ".angle.z"));
    }

    /** Le nom complet d'un bloc (minecraft:purple_stained_glass) ; le serveur le vérifie au chargement. */
    static String nomBloc(String texte) {
        String t = texte.trim().toLowerCase(Locale.ROOT);
        return t.contains(":") ? t : "minecraft:" + t;
    }

    /** Un bloc du jeu, ou une erreur qui cite la clé : à n'appeler qu'avec un serveur. */
    static BlockData blocDe(String nom, String cle) {
        try {
            BlockData b = Bukkit.createBlockData(nom);
            if (b.getMaterial().isAir()) {
                throw new IllegalArgumentException();
            }
            return b;
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalArgumentException("« " + cle + " » : « " + nom + " » n'est pas un bloc du jeu");
        }
    }

    /** Vrai si le serveur connaît ce bloc ; toujours vrai sans serveur (le serveur le vérifie au chargement). */
    private static boolean blocConnu(String nom) {
        if (Bukkit.getServer() == null) {
            return true;
        }
        try {
            return !Bukkit.createBlockData(nom).getMaterial().isAir();
        } catch (IllegalArgumentException | NullPointerException e) {
            return false;
        }
    }

    /** L'air ne se montre ni ne se tient (lu par le nom : sans serveur, le registre des objets n'existe pas). */
    private static boolean air(Material m) {
        return m.name().endsWith("AIR");
    }

    /** Un objet du jeu qui se tient en main, ou une erreur qui cite la clé : à n'appeler qu'avec un serveur. */
    private static void objetTenu(Material m, String cle) {
        if (m != null && !m.isItem()) {
            throw new IllegalArgumentException("« " + cle + " » : « " + m + " » n'est pas un objet que l'on peut tenir");
        }
    }

    /** Vérifie, avec le serveur, que chaque bloc nommé existe et que chaque objet se tient en main. */
    static void verifierBlocs(Reglages r) {
        for (Sorte s : r.sortes()) {
            for (int i = 0; i < s.modele().size(); i++) {
                objetTenu(s.modele().get(i).objet(), "caisses." + s.id() + ".modele[" + (i + 1) + "].objet");
            }
            for (Lot l : s.lots()) {
                for (Lot.Objet o : l.objets()) {
                    objetTenu(o.materiau(), "caisses." + s.id() + ".lots." + l.id() + ".objets");
                }
            }
        }
        for (int i = 0; i < r.chute().parachute().size(); i++) {
            objetTenu(r.chute().parachute().get(i).objet(), "chute.parachute[" + (i + 1) + "].objet");
        }
        for (Theme t : r.themes().values()) {
            t.modeles().forEach((sorte, modele) -> {
                for (int i = 0; i < modele.size(); i++) {
                    String cle = "themes." + t.id() + "." + sorte + "[" + (i + 1) + "]";
                    objetTenu(modele.get(i).objet(), cle + ".objet");
                    if (modele.get(i).bloc() != null) {
                        blocDe(modele.get(i).bloc(), cle + ".bloc");
                    }
                }
            });
        }
        for (Fusee f : r.fusees().values()) {
            objetTenu(f.objet(), "fusees." + f.id() + ".objet");
        }
        objetTenu(r.editeur().outil(), "editeur.outil");
        blocDe(r.faisceauRare().bloc(), "faisceaux.rare.bloc");
        blocDe(r.faisceauRevelation().bloc(), "faisceaux.revelation.bloc");
        for (Sorte s : r.sortes()) {
            for (int i = 0; i < s.modele().size(); i++) {
                if (s.modele().get(i).bloc() != null) {
                    blocDe(s.modele().get(i).bloc(), "caisses." + s.id() + ".modele[" + (i + 1) + "].bloc");
                }
            }
        }
        for (int i = 0; i < r.chute().parachute().size(); i++) {
            if (r.chute().parachute().get(i).bloc() != null) {
                blocDe(r.chute().parachute().get(i).bloc(), "chute.parachute[" + (i + 1) + "].bloc");
            }
        }
    }

    private static Object sous(Object m, String cle) {
        return m instanceof Map<?, ?> map ? map.get(cle) : null;
    }

    private static String chaine(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static float nombre(Object o, double defaut, double min, double max, String chemin) {
        if (o == null) {
            return (float) defaut;
        }
        if (o instanceof Number n && n.doubleValue() >= min && n.doubleValue() <= max) {
            return n.floatValue();
        }
        throw new IllegalArgumentException("« " + chemin + " » : un nombre de " + min + " à " + max);
    }

    // ------------------------------------------------------------------ lecteur

    /** Lit une clé dans le fichier du serveur, sinon dans celui du jar, et dit laquelle est fausse. */
    private static final class Lecteur {
        private final YamlConfiguration fichier, defauts;
        private final Consumer<String> avertir;

        Lecteur(YamlConfiguration fichier, YamlConfiguration defauts, Consumer<String> avertir) {
            this.fichier = fichier;
            this.defauts = defauts;
            this.avertir = avertir;
        }

        void avertir(String message) {
            avertir.accept(message);
        }

        private Object valeur(String cle) {
            Object v = fichier.get(cle);
            if (v == null) {
                v = defauts.get(cle);
            }
            if (v == null) {
                throw new IllegalArgumentException("« " + cle + " » manque");
            }
            return v;
        }

        /** Les clés d'une section du fichier du serveur (celle du jar s'il n'en a pas), dans leur ordre. */
        List<String> cles(String cle) {
            ConfigurationSection s = fichier.getConfigurationSection(cle);
            if (s == null && !fichier.contains(cle)) {
                s = defauts.getConfigurationSection(cle);
            }
            return s == null ? List.of() : new ArrayList<>(s.getKeys(false));
        }

        /** Les clés d'une section du fichier du serveur seulement : ce que le jar en dit n'est qu'un exemple. */
        List<String> clesDuFichier(String cle) {
            ConfigurationSection s = fichier.getConfigurationSection(cle);
            return s == null ? List.of() : new ArrayList<>(s.getKeys(false));
        }

        /**
         * Une option facultative vide ou absente, dans un type, une caisse, un lot ou une fusée écrits par le serveur : elle veut
         * dire « rien », même quand un exemple du jar porte le même nom et en a une.
         */
        private boolean laisseeVide(String cle) {
            int parent = cle.lastIndexOf('.');
            return parent > 0 && List.of(CONTENUS).contains(cle.substring(0, cle.indexOf('.'))) && !fichier.contains(cle)
                    && fichier.contains(cle.substring(0, parent));
        }

        /** Vrai ou faux, faux quand la clé manque. */
        boolean boolFacultatif(String cle) {
            return fichier.contains(cle) ? bool(cle) : !laisseeVide(cle) && Boolean.TRUE.equals(defauts.get(cle));
        }

        boolean bool(String cle) {
            if (valeur(cle) instanceof Boolean b) {
                return b;
            }
            throw new IllegalArgumentException("« " + cle + " » : true ou false");
        }

        int entier(String cle, int min, int max) {
            if (valeur(cle) instanceof Number n && n.doubleValue() == n.intValue() && n.intValue() >= min && n.intValue() <= max) {
                return n.intValue();
            }
            throw new IllegalArgumentException("« " + cle + " » : un nombre entier de " + min + " à " + max);
        }

        float reel(String cle, double min, double max) {
            if (valeur(cle) instanceof Number n && n.doubleValue() >= min && n.doubleValue() <= max) {
                return n.floatValue();
            }
            throw new IllegalArgumentException("« " + cle + " » : un nombre de " + min + " à " + max);
        }

        /** Un nombre qui peut manquer : « defaut » alors. */
        float reelFacultatif(String cle, double defaut, double min, double max) {
            Object v = fichier.get(cle);
            if (v == null && !fichier.contains(cle)) {
                v = defauts.get(cle);
            }
            if (v == null) {
                return (float) defaut;
            }
            if (v instanceof Number n && n.doubleValue() >= min && n.doubleValue() <= max) {
                return n.floatValue();
            }
            throw new IllegalArgumentException("« " + cle + " » : un nombre de " + min + " à " + max);
        }

        /** Une couleur « #rrggbb » qui peut manquer ou être vide : null alors. */
        Color couleur(String cle) {
            String s = texteFacultatif(cle).trim();
            if (s.isEmpty()) {
                return null;
            }
            if (!s.matches("#?[0-9a-fA-F]{6}")) {
                throw new IllegalArgumentException("« " + cle + " » : une couleur comme « #FFD84A », ou vide pour aucune");
            }
            return Color.fromRGB(Integer.parseInt(s.startsWith("#") ? s.substring(1) : s, 16));
        }

        long millis(String cle) {
            long v = Duree.millis(valeur(cle), cle);
            if (v < 0) {
                throw new IllegalArgumentException("« " + cle + " » : une durée positive");
            }
            return v;
        }

        /** Une durée lue en ticks, entre min et max ticks. */
        int duree(String cle, int min, int max) {
            int t = Duree.ticks(valeur(cle), cle);
            if (t < min || t > max) {
                throw new IllegalArgumentException("« " + cle + " » : entre " + Duree.phrase(min * 50L) + " et " + Duree.phrase(max * 50L));
            }
            return t;
        }

        String texte(String cle) {
            return String.valueOf(valeur(cle));
        }

        /** Un texte qui peut manquer : vide alors. */
        String texteFacultatif(String cle) {
            Object v = fichier.get(cle);
            if (v == null && !fichier.contains(cle) && !laisseeVide(cle)) {
                v = defauts.get(cle);
            }
            return v == null ? "" : String.valueOf(v);
        }

        /** Une date AAAA-MM-JJ qui peut manquer : null alors. */
        LocalDate date(String cle) {
            String s = texteFacultatif(cle).trim();
            if (s.isEmpty()) {
                return null;
            }
            try {
                return LocalDate.parse(s);
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("« " + cle + " » : une date comme 2026-12-01");
            }
        }

        List<?> listeFacultative(String cle) {
            Object v = fichier.get(cle);
            if (v == null && !fichier.contains(cle)) {
                v = defauts.get(cle);
            }
            if (v == null) {
                return List.of();
            }
            if (v instanceof List<?> liste) {
                return liste;
            }
            throw new IllegalArgumentException("« " + cle + " » : une liste");
        }

        /** Une liste de textes qui peut être vide, et alors écrite sans rien après les deux points. */
        List<String> textesFacultatifs(String cle) {
            List<String> out = new ArrayList<>();
            for (Object o : laisseeVide(cle) ? List.of() : listeFacultative(cle)) {
                out.add(String.valueOf(o));
            }
            return out;
        }

        /** « nom volume hauteur » (block.barrel.open 1 1), ou vide pour aucun son. */
        Son son(String cle) {
            String s = texte(cle).trim();
            if (s.isEmpty()) {
                return Son.AUCUN;
            }
            String[] mots = s.split("\\s+");
            if (NamespacedKey.fromString(mots[0].toLowerCase(Locale.ROOT)) == null || mots.length > 3) {
                throw new IllegalArgumentException("« " + cle + " » : « nom volume hauteur », comme « block.barrel.open 1 1 »");
            }
            try {
                float volume = mots.length > 1 ? Float.parseFloat(mots[1]) : 1f;
                float hauteur = mots.length > 2 ? Float.parseFloat(mots[2]) : 1f;
                if (volume < 0 || volume > 10 || hauteur < 0.5f || hauteur > 2f) {
                    throw new NumberFormatException();
                }
                return new Son(mots[0].toLowerCase(Locale.ROOT), volume, hauteur);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("« " + cle + " » : volume de 0 à 10, hauteur de 0.5 à 2");
            }
        }

        Particule particule(String cle) {
            String nom = texte(cle + ".type").trim();
            if (nom.isEmpty()) {
                return null;
            }
            Particle p = particuleDuJeu(nom);
            if (p == null) {
                avertir("« " + cle + ".type » : « " + nom + " » n'est pas une particule du jeu, aucune particule");
                return null;
            }
            if (p.getDataType() != Void.class) {
                avertir("« " + cle + ".type » : la particule « " + nom + " » a besoin d'un réglage en plus (couleur, bloc...), aucune particule ; en choisir une autre");
                return null;
            }
            return new Particule(p, entier(cle + ".nombre", 0, 500), reel(cle + ".etalement", 0, 8));
        }

        /** Avec le serveur, le nom du jeu (minecraft:x, x, ancien nom en capitales) ; sans lui, l'ancien nom. */
        private static Particle particuleDuJeu(String nom) {
            if (Bukkit.getServer() != null) {
                return NomsJeu.particule(nom, null, null);
            }
            String court = nom.contains(":") ? nom.substring(nom.indexOf(':') + 1) : nom;
            try {
                return Particle.valueOf(court.toUpperCase(Locale.ROOT).replace('.', '_'));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }

        Faisceau faisceau(String cle) {
            String bloc = texte(cle + ".bloc").trim();
            if (bloc.isEmpty()) {
                throw new IllegalArgumentException("« " + cle + ".bloc » : un bloc (purple_stained_glass)");
            }
            Object jar = defauts.get(cle + ".bloc");
            if (!blocConnu(nomBloc(bloc)) && jar != null && !String.valueOf(jar).trim().isEmpty()
                    && blocConnu(nomBloc(String.valueOf(jar)))) {
                avertir("« " + cle + ".bloc » : « " + bloc + " » n'est pas un bloc du jeu, « " + String.valueOf(jar).trim() + " » à la place");
                bloc = String.valueOf(jar).trim();
            }
            return new Faisceau(nomBloc(bloc), reel(cle + ".largeur", 0.01, 4), reel(cle + ".hauteur", 1, 320));
        }

        /** Un objet du jeu, ou null s'il n'existe pas ; l'air reste une erreur qui cite la clé. */
        Material objetFacultatif(String cle) {
            String s = texte(cle).trim();
            Material m = NomsJeu.materiau(s, null, null);
            if (m != null && air(m)) {
                throw new IllegalArgumentException("« " + cle + " » : « " + s + " » n'est pas un objet du jeu");
            }
            return m;
        }

        /** Un objet du jeu ; inconnu, celui du jar avec un avertissement, ou une erreur qui cite la clé. */
        Material objetOuJar(String cle) {
            Material m = objetFacultatif(cle);
            if (m != null) {
                return m;
            }
            String s = texte(cle).trim();
            Object jar = defauts.get(cle);
            Material j = jar == null ? null : NomsJeu.materiau(String.valueOf(jar), null, null);
            if (j == null || air(j)) {
                throw new IllegalArgumentException("« " + cle + " » : « " + s + " » n'est pas un objet du jeu");
            }
            avertir("« " + cle + " » : « " + s + " » n'est pas un objet du jeu, « " + jar + " » à la place");
            return j;
        }

        String modele(String cle) {
            String s = texteFacultatif(cle).trim();
            if (!s.isEmpty() && NamespacedKey.fromString(s) == null) {
                throw new IllegalArgumentException("« " + cle + " » : « " + s + " » n'est pas un nom de modèle (monpack:fusee)");
            }
            return s;
        }
    }
}
