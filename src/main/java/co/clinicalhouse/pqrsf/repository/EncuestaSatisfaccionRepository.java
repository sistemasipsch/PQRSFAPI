package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.EncuestaSatisfaccion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface EncuestaSatisfaccionRepository
        extends JpaRepository<EncuestaSatisfaccion, Long>, JpaSpecificationExecutor<EncuestaSatisfaccion> {

    /** Encuestas recibidas después de la última que vio el usuario (indicador de nuevas). */
    long countByIdGreaterThan(Long id);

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
