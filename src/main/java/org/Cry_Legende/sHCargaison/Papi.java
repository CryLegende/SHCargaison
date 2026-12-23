package org.Cry_Legende.sHCargaison;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.entity.Player;

/** Remplace les placeholders de PlaceholderAPI dans un texte. Cette classe n'est chargée que si PlaceholderAPI est là. */
final class Papi {

    private Papi() {
    }

    static String remplir(Player joueur, String texte) {
        return PlaceholderAPI.setPlaceholders(joueur, texte);
    }

    /** Un placeholder qui rend un nombre entier (espaces permis) ; 0 s'il rend autre chose. */
    static long nombre(Player joueur, String placeholder) {
        try {
            return Long.parseLong(remplir(joueur, placeholder).replaceAll("[\\s\\u00a0\\u202f]", ""));
        } catch (RuntimeException | LinkageError e) {
            return 0;
        }
    }
}
