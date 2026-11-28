package org.Cry_Legende.sHCargaison;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Écrit un fichier du plugin hors du fil principal. Chaque changement demande une écriture tout de suite ; un seul fil écrit, dans
 * l'ordre, et quand plusieurs demandes attendent seule la dernière est écrite : le fichier finit toujours sur le dernier
 * état. Le fichier est écrit à côté puis mis en place d'un coup, une coupure ne laisse jamais un fichier à moitié écrit.
 */
final class Ecriture {

    private record Demande(java.util.function.Supplier<String> contenu, Consumer<IOException> echec) {
    }

    private final Path cible, temporaire;
    private final ExecutorService fil = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "SHCargaison-ecriture");
        t.setDaemon(true);
        return t;
    });
    private final AtomicReference<Demande> attente = new AtomicReference<>();

    Ecriture(Path cible) {
        this.cible = cible;
        this.temporaire = cible.resolveSibling(cible.getFileName() + ".tmp");
    }

    /** Écrit ce contenu dès que possible ; « echec » est appelé depuis le fil d'écriture si le fichier n'a pas pu l'être. */
    void demander(String contenu, Consumer<IOException> echec) {
        demander(() -> contenu, echec);
    }

    /** Pareil, le contenu fait sur le fil d'écriture : un gros fichier ne coûte rien au fil principal. */
    void demander(java.util.function.Supplier<String> contenu, Consumer<IOException> echec) {
        attente.set(new Demande(contenu, echec));
        try {
            fil.execute(this::ecrireAttente);
        } catch (java.util.concurrent.RejectedExecutionException e) {
            // le plugin s'arrête : le fil ne prend plus rien, on écrit ici
            ecrireAttente();
        }
    }

    private void ecrireAttente() {
        Demande d = attente.getAndSet(null);
        if (d != null) {
            try {
                ecrire(cible, temporaire, d.contenu().get());
            } catch (IOException e) {
                d.echec().accept(e);
            }
        }
    }

    /** Attend que les écritures demandées soient faites (au plus quelques secondes) : avant de relire le fichier. */
    void attendre() {
        try {
            fil.submit(() -> { }).get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            // le fil d'écriture est arrêté ou bloqué : on lit ce qui est sur le disque
        }
    }

    /** Écrit ce qui attend encore, puis arrête le fil. */
    void fermer() {
        fil.shutdown();
        try {
            fil.awaitTermination(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        ecrireAttente();
    }

    /** Écriture directe, sur le fil qui appelle : au démarrage, avant que le plugin tourne. */
    static void ecrire(Path cible, String contenu) throws IOException {
        ecrire(cible, cible.resolveSibling(cible.getFileName() + ".tmp"), contenu);
    }

    private static void ecrire(Path cible, Path temporaire, String contenu) throws IOException {
        Files.createDirectories(cible.getParent());
        Files.writeString(temporaire, contenu, StandardCharsets.UTF_8);
        try {
            Files.move(temporaire, cible, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporaire, cible, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
