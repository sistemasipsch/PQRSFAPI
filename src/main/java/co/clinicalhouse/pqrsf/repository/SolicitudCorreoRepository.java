package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.SolicitudCorreo;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SolicitudCorreoRepository extends JpaRepository<SolicitudCorreo, Long> {
    boolean existsByMensajeId(String mensajeId);

    java.util.Optional<SolicitudCorreo> findByMensajeId(String mensajeId);
    boolean existsByMensajeIdIn(Collection<String> mensajesId);
    long countByEstado(String estado);
    List<SolicitudCorreo> findTop200ByEstadoOrderByRecibidoElAsc(String estado);
    List<SolicitudCorreo> findTop200ByEstadoOrderByResueltaElDesc(String estado);

    @Query("select count(s) > 0 from SolicitudCorreo s join s.adjuntos a where a.nombreAlmacenado = ?1")
    boolean tieneArchivo(String nombreAlmacenado);

    /** La reserva mientras se resuelve: dos personas no pueden radicar el mismo correo a la vez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SolicitudCorreo s where s.id = ?1")
    Optional<SolicitudCorreo> reservar(Long id);
}
