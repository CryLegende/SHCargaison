package org.Cry_Legende.sHCargaison;

/** La ligne de record de caisses de fin de Cargaison : quel texte de messages.yml dire à un joueur. */
final class RecordCaisses {

    private RecordCaisses() {
    }

    /**
     * Clé du texte (fin.record-nouveau, fin.record-premier, fin.record-actuel), vide s'il n'y a rien à dire.
     *
     * @param avant   son record avant cette Cargaison (0 : il n'en avait pas)
     * @param caisses ses caisses de cette Cargaison
     */
    static String cle(int avant, int caisses) {
        if (caisses <= 0) {
            return "";
        }
        if (avant <= 0) {
            return "fin.record-premier";
        }
        return caisses > avant ? "fin.record-nouveau" : "fin.record-actuel";
    }
}
