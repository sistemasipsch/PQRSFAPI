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

    /** Mayor consecutivo con el prefijo dado (p. ej. "PQRSF-CH-2027-"); vacío si aún no hay ninguno ese año. */
    @Query(value = "SELECT consecutivo FROM pqrsf WHERE UPPER(consecutivo) LIKE CONCAT(:prefijo, '%') " +
            "ORDER BY LENGTH(consecutivo) DESC, consecutivo DESC LIMIT 1", nativeQuery = true)
    Optional<String> findMayorConsecutivo(@org.springframework.data.repository.query.Param("prefijo") String prefijo);

    java.util.List<Pqrsf> findByResponsableAsignadoIgnoreCase(String responsableAsignado);

    java.util.List<Pqrsf> findByAreaIgnoreCase(String area);

    /** Radicadas desde la fecha, de la más reciente a la más antigua (campanilla). */
    java.util.List<Pqrsf> findByFechaRadicacionGreaterThanEqualOrderByFechaRadicacionDesc(java.time.LocalDateTime desde);

    /** Solicitudes abiertas (sin solución), de la más antigua a la más reciente: las que vigila el semáforo. */
    @Query("SELECT p FROM Pqrsf p WHERE LOWER(p.estado) <> 'solucionado' ORDER BY p.fechaRadicacion")
    java.util.List<Pqrsf> findAbiertas();

    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE Pqrsf p SET p.responsableAsignado = 'Sin asignar', p.fechaActualizacion = CURRENT_TIMESTAMP WHERE LOWER(p.responsableAsignado) = LOWER(:nombre)")
    int reasignarResponsableASinAsignar(@org.springframework.data.repository.query.Param("nombre") String nombre);

    /** Tipos de las solicitudes que aún no tienen guardadas las reglas de su plazo. */
    @Query("SELECT DISTINCT p.tipoSolicitud FROM Pqrsf p WHERE p.slaPlazoHoras IS NULL")
    java.util.List<String> findTiposSinReglas();

    /** Les guarda sus reglas sin tocar nada más (ni la fecha de actualización). */
    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE Pqrsf p SET p.slaPlazoHoras = :plazo, p.slaUmbral = :umbral, p.slaJornada = :jornada " +
            "WHERE p.slaPlazoHoras IS NULL AND p.tipoSolicitud = :tipo")
    int fijarReglas(@org.springframework.data.repository.query.Param("tipo") String tipo,
                    @org.springframework.data.repository.query.Param("plazo") Long plazo,
                    @org.springframework.data.repository.query.Param("umbral") Double umbral,
                    @org.springframework.data.repository.query.Param("jornada") String jornada);

    /** Solicitudes de una sede (para no eliminar una sede en uso). */
    long countBySedeIgnoreCase(String sede);

    /** Al renombrar una sede se actualiza en los registros que la tenían. */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("UPDATE Pqrsf x SET x.sede = :nueva WHERE LOWER(x.sede) = LOWER(:anterior)")
    int renombrarSede(@org.springframework.data.repository.query.Param("anterior") String anterior,
                      @org.springframework.data.repository.query.Param("nueva") String nueva);
}
