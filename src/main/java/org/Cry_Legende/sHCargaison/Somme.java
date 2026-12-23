package org.Cry_Legende.sHCargaison;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Les gains d'un joueur pendant une Cargaison, additionnés : ce qu'il lit à la fin. Les lots qui ont le même texte, au nombre
 * près, ne font qu'un gain. D'abord les monnaies, une ligne chacune, puis le reste réuni sur aussi peu de lignes que possible.
 * Fil principal seulement.
 */
final class Somme {

    /** Le nombre qu'un lot ajoute, écrit entre accolades dans « total » : {2500}, ou {%placeholder%} pour le mesurer. */
    private static final Pattern NOMBRE = Pattern.compile("\\{(\\d{1,12})}"), MESURE = Pattern.compile("\\{(%[^%{}]+%)}");
    /** Les couleurs, le « + » et le nombre au début d'une ligne de lot : « &f+32 Blocs d'herbe ». */
    private static final Pattern LIGNE = Pattern.compile("^((?:&#[0-9a-fA-F]{6}|&[0-9a-zA-Z])*\\+)(\\d[\\d ]{0,14})(?= )");
    /** Ce qui ne s'écrit qu'au pluriel ({s}, {x}), ou change au pluriel ({al|aux}). */
    private static final Pattern PLURIEL = Pattern.compile("\\{([^{}|]*)(?:\\|([^{}|]*))?}");
    /** La place du nombre dans un texte prêt à additionner. */
    private static final String ICI = "\u0000";

    /**
     * Ce qu'un lot ajoute.
     *
     * @param texte   le gain, avec la place de son nombre
     * @param nombre  combien le lot en ajoute ; 0 : il se montre tel quel, une seule fois (un titre)
     * @param mesure  le placeholder dont la hausse, pendant que le lot est donné, vaut le nombre ; vide : le nombre est connu
     * @param monnaie sa ligne à lui, avant les autres
     * @param nomme   un « total » l'a nommé : il passe avant les objets qui n'ont que leur ligne
     */
    record Part(String texte, long nombre, String mesure, boolean monnaie, boolean nomme) {
    }

    private static final class Gain {
        final Part part;
        long nombre;

        Gain(Part part) {
            this.part = part;
        }
    }

    /** Par texte : ce qui s'écrit pareil, au nombre près, s'additionne. */
    private final Map<String, Gain> gains = new HashMap<>();

    // ------------------------------------------------------------------ lecture d'un lot

    /**
     * Ce qu'ajoute un lot, d'après « total », ou d'après sa ligne quand il n'en a pas ; null s'il n'a ni l'un ni l'autre.
     *
     * @throws IllegalArgumentException si « total » n'a pas un nombre entre accolades, et un seul
     */
    static Part part(String ligne, String total, boolean monnaie) {
        if (!total.isEmpty()) {
            List<String> nombres = entre(NOMBRE, total), mesures = entre(MESURE, total);
            if (nombres.size() + mesures.size() != 1) {
                throw new IllegalArgumentException("un nombre entre accolades, et un seul, comme « &a+{2500} SHCoins »");
            }
            if (nombres.isEmpty()) {
                return new Part(total.replace("{" + mesures.get(0) + "}", ICI), 0, mesures.get(0), monnaie, true);
            }
            return new Part(total.replace("{" + nombres.get(0) + "}", ICI), Long.parseLong(nombres.get(0)), "", monnaie, true);
        }
        if (ligne.isEmpty()) {
            return null;
        }
        Matcher l = LIGNE.matcher(ligne);
        if (!l.find()) {
            return new Part(ligne, 0, "", monnaie, false);
        }
        return new Part(l.group(1) + ICI + ligne.substring(l.end()), Long.parseLong(l.group(2).replace(" ", "")), "", monnaie, false);
    }

    /** Ce que ce motif trouve entre accolades dans un texte. */
    private static List<String> entre(Pattern motif, String texte) {
        return motif.matcher(texte).results().map(r -> r.group(1)).toList();
    }

    /** La ligne d'un lot comme on la lit à l'ouverture d'une caisse : ses marques de pluriel accordées à son nombre. */
    static String ligne(String ligne) {
        Matcher l = LIGNE.matcher(ligne);
        return accorder(ligne, l.find() ? Long.parseLong(l.group(2).replace(" ", "")) : 1);
    }

    private static String accorder(String texte, long n) {
        return PLURIEL.matcher(texte).replaceAll(m -> Matcher.quoteReplacement(m.group(2) == null ? n > 1 ? m.group(1) : ""
                : n > 1 ? m.group(2) : m.group(1)));
    }

    // ------------------------------------------------------------------ addition

    /**
     * Un lot reçu.
     *
     * @param mesuree de combien son placeholder a monté ; sans effet pour un lot dont le nombre est connu
     */
    void ajouter(Lot lot, long mesuree) {
        Part p = lot.somme();
        if (p == null || !p.mesure().isEmpty() && mesuree <= 0) {
            return;
        }
        gains.computeIfAbsent(p.texte(), k -> new Gain(p)).nombre += p.mesure().isEmpty() ? p.nombre() : mesuree;
    }

    boolean vide() {
        return gains.isEmpty();
    }

    /**
     * Les lignes de la somme : une par monnaie, puis les autres gains à la suite, séparés par « entre », coupés pour tenir dans
     * « largeur » pixels.
     *
     * @param ordre la place de chaque texte dans la config (voir {@link #ordre}) : la même pour tous les joueurs
     */
    List<String> lignes(String puce, String entre, int largeur, Map<String, Integer> ordre) {
        List<Gain> tri = new ArrayList<>(gains.values());
        tri.sort(Comparator.comparing((Gain g) -> !g.part.monnaie()).thenComparing(g -> !g.part.nomme())
                .thenComparingInt(g -> ordre.getOrDefault(g.part.texte(), Integer.MAX_VALUE)).thenComparing(g -> g.part.texte()));
        List<String> out = new ArrayList<>();
        StringBuilder ligne = new StringBuilder();
        for (Gain g : tri) {
            String t = texte(g);
            if (g.part.monnaie()) {
                out.add(puce + t);
                continue;
            }
            if (!ligne.isEmpty() && Largeur.de(puce + ligne + entre + t) > largeur) {
                out.add(puce + ligne);
                ligne.setLength(0);
            }
            ligne.append(ligne.isEmpty() ? "" : entre).append(t);
        }
        if (!ligne.isEmpty()) {
            out.add(puce + ligne);
        }
        return out;
    }

    /** La place de chaque texte : celle du premier lot qui le porte, les sortes de caisses à la suite dans l'ordre de la config. */
    static Map<String, Integer> ordre(List<Reglages.Sorte> sortes) {
        Map<String, Integer> ordre = new HashMap<>();
        for (Reglages.Sorte s : sortes) {
            for (Lot l : s.lots()) {
                if (l.somme() != null) {
                    ordre.putIfAbsent(l.somme().texte(), ordre.size());
                }
            }
        }
        return ordre;
    }

    private static String texte(Gain g) {
        return accorder(g.part.texte(), g.nombre).replace(ICI, nombre(g.nombre));
    }

    /** « 41 500 » : des espaces ordinaires, la police du jeu ne dessine pas l'espace fine du français. */
    static String nombre(long n) {
        return String.format(Locale.ROOT, "%,d", n).replace(',', ' ');
    }
}
