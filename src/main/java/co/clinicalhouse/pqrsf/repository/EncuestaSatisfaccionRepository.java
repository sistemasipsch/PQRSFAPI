package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.EncuestaSatisfaccion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface EncuestaSatisfaccionRepository
        extends JpaRepository<EncuestaSatisfaccion, Long>, JpaSpecificationExecutor<EncuestaSatisfaccion> {

    boolean existsByConsecutivo(String consecutivo);

    /** Mayor consecutivo con el prefijo dado (p. ej. "CH-SAT-2027-"); vacío si aún no hay ninguno ese año. */
    @Query(value = "SELECT consecutivo FROM encuestas_satisfaccion WHERE UPPER(consecutivo) LIKE CONCAT(:prefijo, '%') " +
            "ORDER BY LENGTH(consecutivo) DESC, consecutivo DESC LIMIT 1", nativeQuery = true)
    java.util.Optional<String> findMayorConsecutivo(@org.springframework.data.repository.query.Param("prefijo") String prefijo);

    /** Las que se registraron cuando todavía no llevaban número, en el orden en que llegaron. */
    java.util.List<EncuestaSatisfaccion> findByConsecutivoIsNullOrderByFechaRegistroAscIdAsc();

    /** Recibidas desde la fecha, de la más reciente a la más antigua (campanilla). */
    java.util.List<EncuestaSatisfaccion> findByFechaRegistroGreaterThanEqualOrderByFechaRegistroDesc(java.time.LocalDateTime desde);

    @Query("select coalesce(max(e.id), 0) from EncuestaSatisfaccion e")
    Long ultimoId();

    /** Solicitudes de una sede (para no eliminar una sede en uso). */
    long countBySedeIgnoreCase(String sede);

    /** Al renombrar una sede se actualiza en los registros que la tenían. */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("UPDATE EncuestaSatisfaccion x SET x.sede = :nueva WHERE LOWER(x.sede) = LOWER(:anterior)")
    int renombrarSede(@org.springframework.data.repository.query.Param("anterior") String anterior,
                      @org.springframework.data.repository.query.Param("nueva") String nueva);
}
