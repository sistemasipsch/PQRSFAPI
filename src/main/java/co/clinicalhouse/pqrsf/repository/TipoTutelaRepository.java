package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.TipoTutela;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TipoTutelaRepository extends JpaRepository<TipoTutela, Long> {
    List<TipoTutela> findAllByOrderByOrdenAscNombreAsc();
    List<TipoTutela> findByActivoTrueOrderByOrdenAscNombreAsc();
    Optional<TipoTutela> findByNombreIgnoreCase(String nombre);
}
