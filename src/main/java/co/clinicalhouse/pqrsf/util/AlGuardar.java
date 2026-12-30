package co.clinicalhouse.pqrsf.util;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Acciones que solo tienen sentido si los cambios quedaron guardados, como avisar por correo de un radicado. */
public final class AlGuardar {

    private AlGuardar() {}

    /** Ejecuta la acción cuando la transacción en curso se confirme; si no hay ninguna, de inmediato. */
    public static void ejecutar(Runnable accion) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            accion.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                accion.run();
            }
        });
    }
}
