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
}
