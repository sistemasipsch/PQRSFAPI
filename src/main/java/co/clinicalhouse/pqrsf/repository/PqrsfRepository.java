package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.Pqrsf;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PqrsfRepository extends JpaRepository<Pqrsf, Long>, JpaSpecificationExecutor<Pqrsf> {

    Optional<Pqrsf> findByConsecutivo(String consecutivo);

    long countByEstadoIgnoreCase(String estado);

    @Query("SELECT COUNT(p) FROM Pqrsf p")
    long countTotal();

    /** Mayor consecutivo con el prefijo dado (p. ej. "PQRSF-CH-2027-"); vacío si aún no hay ninguno ese año. */
    @Query(value = "SELECT consecutivo FROM pqrsf WHERE UPPER(consecutivo) LIKE CONCAT(:prefijo, '%') " +
            "ORDER BY LENGTH(consecutivo) DESC, consecutivo DESC LIMIT 1", nativeQuery = true)
    Optional<String> findMayorConsecutivo(@org.springframework.data.repository.query.Param("prefijo") String prefijo);

    java.util.List<Pqrsf> findByResponsableAsignadoIgnoreCase(String responsableAsignado);

    java.util.List<Pqrsf> findByAreaIgnoreCase(String area);

    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE Pqrsf p SET p.responsableAsignado = 'Sin asignar', p.fechaActualizacion = CURRENT_TIMESTAMP WHERE LOWER(p.responsableAsignado) = LOWER(:nombre)")
    int reasignarResponsableASinAsignar(@org.springframework.data.repository.query.Param("nombre") String nombre);

    /** Solicitudes de una sede (para no eliminar una sede en uso). */
    long countBySedeIgnoreCase(String sede);

    /** Al renombrar una sede se actualiza en los registros que la tenían. */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("UPDATE Pqrsf x SET x.sede = :nueva WHERE LOWER(x.sede) = LOWER(:anterior)")
    int renombrarSede(@org.springframework.data.repository.query.Param("anterior") String anterior,
                      @org.springframework.data.repository.query.Param("nueva") String nueva);
}
