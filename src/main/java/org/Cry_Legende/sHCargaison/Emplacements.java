package org.Cry_Legende.sHCargaison;

import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * emplacements.yml : où les caisses peuvent tomber (un bloc par emplacement, la caisse se pose dessus, au centre) et où se
 * tient la statue du lanceur. Écrit par l'éditeur et par /shcargaison statue ; lu et modifié sur le fil principal.
 */
final class Emplacements {

    /** Le bloc où la caisse se pose : ses pieds sont à y, au centre du bloc. */
    record Place(int x, int y, int z) {
        String texte() {
            return x + " " + y + " " + z;
        }
    }

    /** La statue : ses pieds, et le sens où elle regarde. */
    record Statue(double x, double y, double z, float yaw) {
        String texte() {
            return String.format(Locale.ROOT, "%.2f %.2f %.2f %.1f", x, y, z, yaw);
        }
    }

    private static final Pattern CRAZY = Pattern.compile("World:([^,]+),\\s*X:(-?\\d+),\\s*Y:(-?\\d+),\\s*Z:(-?\\d+)");

    private final List<Place> places;
    private Statue statue;

    Emplacements(List<Place> places, Statue statue) {
        this.places = new ArrayList<>(places);
        this.statue = statue;
    }

    List<Place> places() {
        return Collections.unmodifiableList(places);
    }

    int nombre() {
        return places.size();
    }

    Statue statue() {
        return statue;
    }

    void statue(Statue s) {
        this.statue = s;
    }

    /** Ajoute un emplacement ; faux s'il y était déjà. */
    boolean ajouter(Place p) {
        if (places.contains(p)) {
            return false;
        }
        places.add(p);
        return true;
    }

    boolean retirer(Place p) {
        return places.remove(p);
    }

    static Emplacements lire(YamlConfiguration f) {
        List<Place> places = new ArrayList<>();
        List<String> lignes = f.getStringList("emplacements");
        for (int i = 0; i < lignes.size(); i++) {
            places.add(place(lignes.get(i), "emplacements[" + (i + 1) + "]"));
        }
        String s = f.getString("statue", "").trim();
        Statue statue = null;
        if (!s.isEmpty()) {
            String[] m = s.split("\\s+");
            try {
                statue = new Statue(Double.parseDouble(m[0]), Double.parseDouble(m[1]), Double.parseDouble(m[2]),
                        m.length > 3 ? Float.parseFloat(m[3]) : 0f);
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("« statue » : « x y z sens », comme « -24.5 76 117.5 90 »");
            }
        }
        return new Emplacements(places, statue);
    }

    private static Place place(String texte, String cle) {
        String[] m = texte.trim().split("\\s+");
        try {
            if (m.length != 3) {
                throw new NumberFormatException();
            }
            return new Place(Integer.parseInt(m[0]), Integer.parseInt(m[1]), Integer.parseInt(m[2]));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("« " + cle + " » : « x y z » en nombres entiers, pas « " + texte + " »");
        }
    }

    /** Le contenu de emplacements.yml. */
    String ecrire() {
        StringBuilder sb = new StringBuilder(64 + places.size() * 16);
        sb.append("# Emplacements des caisses (x y z du bloc où la caisse se pose), écrits par /shcargaison edit.\n");
        sb.append("# La statue du lanceur (x y z sens), écrite par /shcargaison statue ; vide = pas de statue.\n");
        sb.append("statue: \"").append(statue == null ? "" : statue.texte()).append("\"\n");
        if (places.isEmpty()) {
            sb.append("emplacements: []\n");
        } else {
            sb.append("emplacements:\n");
            for (Place p : places) {
                sb.append("  - \"").append(p.texte()).append("\"\n");
            }
        }
        return sb.toString();
    }

    /**
     * Les emplacements de CrazyEnvoys (users.yml, Locations.Spawns : « World:arene, X:-41, Y:71, Z:113 ») qui sont dans ce
     * monde. Leur Y est le bloc où la caisse était posée.
     */
    static List<Place> depuisCrazyEnvoys(String texte, String monde) {
        List<Place> out = new ArrayList<>();
        boolean dans = false;
        for (String ligne : texte.split("\\R")) {
            String t = ligne.trim();
            if (t.startsWith("Spawns:")) {
                dans = true;
                continue;
            }
            if (dans && !t.startsWith("-")) {
                if (!t.isEmpty()) {
                    dans = false;
                }
                continue;
            }
            if (dans) {
                Matcher m = CRAZY.matcher(t);
                if (m.find() && m.group(1).trim().equalsIgnoreCase(monde)) {
                    Place p = new Place(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)));
                    if (!out.contains(p)) {
                        out.add(p);
                    }
                }
            }
        }
        return out;
    }
}
