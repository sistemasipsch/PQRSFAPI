package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.PermisoRol;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/** Permisos guardados por rol (versión anterior a los permisos por cargo); solo se leen para sembrar cargos nuevos. */
@Repository
public interface PermisoRolRepository extends JpaRepository<PermisoRol, Long> {
    List<PermisoRol> findByRol(String rol);
}
