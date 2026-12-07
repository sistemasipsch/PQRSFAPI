package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.PqrsfAdjunto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PqrsfAdjuntoRepository extends JpaRepository<PqrsfAdjunto, Long> {
    Optional<PqrsfAdjunto> findByNombreAlmacenado(String nombreAlmacenado);
}
