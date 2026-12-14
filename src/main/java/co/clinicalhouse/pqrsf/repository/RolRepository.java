package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.Rol;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RolRepository extends JpaRepository<Rol, Long> {
    List<Rol> findAllByOrderByNombreAsc();
    Optional<Rol> findByCodigoIgnoreCase(String codigo);
    Optional<Rol> findByNombreIgnoreCase(String nombre);
}
