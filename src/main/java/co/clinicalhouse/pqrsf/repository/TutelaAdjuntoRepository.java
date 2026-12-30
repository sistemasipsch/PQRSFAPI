package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.TutelaAdjunto;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TutelaAdjuntoRepository extends JpaRepository<TutelaAdjunto, Long> {
    Optional<TutelaAdjunto> findByNombreAlmacenado(String nombreAlmacenado);
}
