package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.Reintegro;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ReintegroRepository extends JpaRepository<Reintegro, Long>, JpaSpecificationExecutor<Reintegro> {

    Optional<Reintegro> findByConsecutivo(String consecutivo);

    /** Mayor consecutivo con el prefijo dado (p. ej. "CH-REI-2027-"); vacío si aún no hay ninguno ese año. */
    @Query(value = "SELECT consecutivo FROM reintegros WHERE UPPER(consecutivo) LIKE CONCAT(:prefijo, '%') " +
            "ORDER BY LENGTH(consecutivo) DESC, consecutivo DESC LIMIT 1", nativeQuery = true)
    Optional<String> findMayorConsecutivo(@org.springframework.data.repository.query.Param("prefijo") String prefijo);

    /** Radicados desde la fecha, del más reciente al más antiguo (campanilla). */
    java.util.List<Reintegro> findByFechaRadicacionGreaterThanEqualOrderByFechaRadicacionDesc(java.time.LocalDateTime desde);

    /** [fechaRadicacion, sede, estado] de los reintegros sin solucionar (color de los indicadores). */
    @Query("SELECT r.fechaRadicacion, r.sede, r.estado FROM Reintegro r WHERE LOWER(r.estado) <> 'solucionado'")
    java.util.List<Object[]> findAbiertos();

    long countByEstadoIgnoreCase(String estado);

    /** Solicitudes de una sede (para no eliminar una sede en uso). */
    long countBySedeIgnoreCase(String sede);

    /** Al renombrar una sede se actualiza en los registros que la tenían. */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("UPDATE Reintegro x SET x.sede = :nueva WHERE LOWER(x.sede) = LOWER(:anterior)")
    int renombrarSede(@org.springframework.data.repository.query.Param("anterior") String anterior,
                      @org.springframework.data.repository.query.Param("nueva") String nueva);
}
