package org.Cry_Legende.sHCargaison;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** La ligne de record de fin de Cargaison : record battu, premier record, record pas battu, rien. */
class RecordCaissesTest {

    @Test
    void battuQuandLePlusDeCaissesQueLAncienRecord() {
        assertEquals("fin.record-nouveau", RecordCaisses.cle(11, 14));
    }

    @Test
    void egaliteOuMoinsEstUnRecordPasBattu() {
        assertEquals("fin.record-actuel", RecordCaisses.cle(12, 12));
        assertEquals("fin.record-actuel", RecordCaisses.cle(12, 5));
    }

    @Test
    void sansRecordLePremierDevientLeRecord() {
        assertEquals("fin.record-premier", RecordCaisses.cle(0, 9));
    }

    @Test
    void sansCaisseRien() {
        assertEquals("", RecordCaisses.cle(12, 0));
        assertEquals("", RecordCaisses.cle(0, 0));
    }
}
