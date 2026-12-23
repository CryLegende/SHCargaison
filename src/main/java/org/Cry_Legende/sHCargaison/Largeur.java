package org.Cry_Legende.sHCargaison;

/** La largeur d'un texte dans le chat, en pixels de la police du jeu, pour couper une ligne avant que le jeu ne le fasse. */
final class Largeur {

    /** Une ligne de chat, avec les réglages d'origine du jeu. */
    static final int CHAT = 320;

    private Largeur() {
    }

    /** La largeur d'un texte avec ses codes de couleur (&amp;a, &amp;l, &amp;#rrggbb), qui ne prennent pas de place. */
    static int de(String texte) {
        int px = 0;
        boolean gras = false;
        for (int i = 0; i < texte.length(); i++) {
            char c = texte.charAt(i);
            if (c == '&' && i + 1 < texte.length()) {
                char code = Character.toLowerCase(texte.charAt(i + 1));
                if (code == '#' && i + 7 < texte.length()) {
                    gras = false;
                    i += 7;
                    continue;
                }
                if ("0123456789abcdefklmnor".indexOf(code) >= 0) {
                    // une couleur ou un &r retire le gras, les autres styles le gardent
                    gras = code == 'l' || gras && "kmno".indexOf(code) >= 0;
                    i++;
                    continue;
                }
            }
            px += avance(c) + (gras ? 1 : 0);
        }
        return px;
    }

    private static int avance(char c) {
        if ("!',.:;i|".indexOf(c) >= 0) {
            return 2;
        }
        if ("`l•’".indexOf(c) >= 0) {
            return 3;
        }
        if (" \"()*I[]t{}îïÎÏ".indexOf(c) >= 0) {
            return 4;
        }
        if ("<>fk°".indexOf(c) >= 0) {
            return 5;
        }
        if ("@~«»€".indexOf(c) >= 0) {
            return 7;
        }
        if ("æœÆŒ".indexOf(c) >= 0) {
            return 10;
        }
        // les autres lettres font 6, un symbole (❄, ✦) au plus 9
        return c < 0x250 ? 6 : 9;
    }
}
