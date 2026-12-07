package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.ModalFormulario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ModalFormularioRepository extends JpaRepository<ModalFormulario, Long> {

    List<ModalFormulario> findAllByOrderByFormularioAscActivoDescFechaActualizacionDesc();

    List<ModalFormulario> findByFormularioAndActivoTrue(String formulario);

    Optional<ModalFormulario> findFirstByFormularioAndActivoTrueOrderByFechaActualizacionDesc(String formulario);

    /** Borrado físico con SQL: la base elimina la imagen en cascada (ON DELETE CASCADE). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "DELETE FROM modales WHERE id = :id", nativeQuery = true)
    int eliminarDefinitivo(@Param("id") Long id);
}
