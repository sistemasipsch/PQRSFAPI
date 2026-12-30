package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.Salida;
import co.clinicalhouse.pqrsf.model.SalidaAdjunto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface SalidaRepository extends JpaRepository<Salida, Long>, JpaSpecificationExecutor<Salida> {

    boolean existsByConsecutivo(String consecutivo);

    /** Mayor consecutivo con el prefijo dado (p. ej. "CH-2027-"); vacío si aún no hay ninguno ese año. */
    @Query(value = "SELECT consecutivo FROM salidas WHERE UPPER(consecutivo) LIKE CONCAT(:prefijo, '%') " +
            "ORDER BY LENGTH(consecutivo) DESC, consecutivo DESC LIMIT 1", nativeQuery = true)
    Optional<String> findMayorConsecutivo(@Param("prefijo") String prefijo);

    @Query("SELECT a FROM SalidaAdjunto a JOIN FETCH a.salida WHERE a.nombreAlmacenado = :nombre")
    Optional<SalidaAdjunto> findAdjunto(@Param("nombre") String nombre);

    long countBySedeIgnoreCase(String sede);

    /** Al renombrar una sede se actualiza en los registros que la tenían. */
    @Modifying
    @Query("UPDATE Salida x SET x.sede = :nueva WHERE LOWER(x.sede) = LOWER(:anterior)")
    int renombrarSede(@Param("anterior") String anterior, @Param("nueva") String nueva);

    /** La respuesta sigue en la misma sede que su solicitud. */
    @Modifying
    @Query("UPDATE Salida x SET x.sede = :sede WHERE x.consecutivo = :consecutivo")
    int moverDeSede(@Param("consecutivo") String consecutivo, @Param("sede") String sede);
}
