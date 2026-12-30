package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.TrazaPqrsf;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface TrazaPqrsfRepository extends JpaRepository<TrazaPqrsf, Long> {

    /** Asignaciones de responsable desde la fecha, en solicitudes que hoy tiene a cargo el funcionario (la más reciente primero). */
    @Query("SELECT t FROM TrazaPqrsf t JOIN FETCH t.pqrsf p WHERE t.fechaRegistro >= :desde " +
            "AND LOWER(p.responsableAsignado) = LOWER(:nombre) AND t.observacion LIKE 'Reasignación de responsable a: %' " +
            "ORDER BY t.fechaRegistro DESC")
    List<TrazaPqrsf> findAsignacionesDe(@Param("nombre") String nombre, @Param("desde") LocalDateTime desde);
}
