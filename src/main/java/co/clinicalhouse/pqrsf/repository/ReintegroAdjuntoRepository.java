package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.ReintegroAdjunto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ReintegroAdjuntoRepository extends JpaRepository<ReintegroAdjunto, Long> {
    Optional<ReintegroAdjunto> findByNombreAlmacenado(String nombreAlmacenado);
}
