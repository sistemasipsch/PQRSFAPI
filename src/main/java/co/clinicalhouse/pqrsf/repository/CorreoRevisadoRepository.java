package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.CorreoRevisado;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;

public interface CorreoRevisadoRepository extends JpaRepository<CorreoRevisado, Long> {
    boolean existsByMensajeId(String mensajeId);

    /** ¿Alguno de estos correos ya generó un radicado? (para reconocer las respuestas de una misma conversación). */
    boolean existsByMensajeIdInAndResultado(Collection<String> mensajesId, CorreoRevisado.Resultado resultado);
}
