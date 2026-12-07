package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.Sede;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SedeRepository extends JpaRepository<Sede, Long> {
    List<Sede> findAllByOrderByNombreAsc();
    Optional<Sede> findByNombreIgnoreCase(String nombre);
}
