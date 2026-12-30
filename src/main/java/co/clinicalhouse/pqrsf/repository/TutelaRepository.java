package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.Tutela;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

public interface TutelaRepository extends JpaRepository<Tutela, Long>, JpaSpecificationExecutor<Tutela> {

    boolean existsByConsecutivo(String consecutivo);

    Optional<Tutela> findByMensajeId(String mensajeId);

    boolean existsByMensajeIdIn(Collection<String> mensajes);

    @Query("SELECT t.consecutivo FROM Tutela t WHERE UPPER(t.consecutivo) LIKE :patron")
    List<String> findConsecutivos(@Param("patron") String patron);

    /**
     * Mayor consecutivo del año. El patrón lleva % donde va el número ("TUT-CH-%-27"); aquí se descartan los de otra
     * numeración que también encajen, como TUT-CH-NORTE-00001-27.
     */
    default Optional<String> findMayorConsecutivo(String patron) {
        Pattern exacto = Pattern.compile(patron.replace("%", "(\\d{1,9})"));
        return findConsecutivos(patron).stream().map(String::toUpperCase).filter(c -> exacto.matcher(c).matches())
                .max(Comparator.comparingLong(c -> {
                    var m = exacto.matcher(c);
                    return m.matches() ? Long.parseLong(m.group(1)) : 0;
                }));
    }

    /** Las que siguen esperando respuesta, también en la sala de espera. */
    @Query("SELECT t FROM Tutela t WHERE t.estado NOT IN ('solucionado', 'cancelada')")
    List<Tutela> findAbiertas();

    List<Tutela> findTop200ByEstadoOrderByFechaLimiteAsc(String estado);

    List<Tutela> findTop200ByEstadoOrderByFechaActualizacionDesc(String estado);

    List<Tutela> findByRadicadoExternoOrderByIdAsc(String radicadoExterno);

    List<Tutela> findByFechaRadicacionGreaterThanEqualOrderByFechaRadicacionDesc(LocalDateTime desde);

    long countByTipoId(Long tipoId);

    long countBySedeIgnoreCase(String sede);

    List<Tutela> findByResponsableAsignadoIgnoreCase(String nombre);

    @Modifying
    @Query("UPDATE Tutela x SET x.sede = :nueva WHERE LOWER(x.sede) = LOWER(:anterior)")
    int renombrarSede(@Param("anterior") String anterior, @Param("nueva") String nueva);
}
