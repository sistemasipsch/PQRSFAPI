package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UsuarioRepository extends JpaRepository<Usuario, Long> {
    Optional<Usuario> findByCorreo(String correo);
    boolean existsByCorreo(String correo);
    Optional<Usuario> findFirstByCorreoIgnoreCaseOrderByIdAsc(String correo);

    /** Cuenta por correo, aunque se haya guardado con mayúsculas (p. ej. creada por SQL). Prefiere la coincidencia exacta. */
    default Optional<Usuario> buscarCuenta(String correo) {
        return findByCorreo(correo).or(() -> findFirstByCorreoIgnoreCaseOrderByIdAsc(correo));
    }

    /** Todos los funcionarios y usuarios activos del sistema para asignación oficial. */
    java.util.List<Usuario> findByActivoTrueOrderByNombreAsc();

    /** El usuario abrió la campanilla (sin tocar actualizado_el, que es de sus datos). */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update Usuario u set u.notificacionesVistasEl = :fecha where u.correo = :correo")
    int marcarNotificacionesVistas(@org.springframework.data.repository.query.Param("correo") String correo,
                                   @org.springframework.data.repository.query.Param("fecha") java.time.LocalDateTime fecha);

    /** Marca hasta qué encuesta vio el usuario (sin tocar actualizado_el, que es de sus datos). */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update Usuario u set u.encuestaVistaHastaId = :id where u.correo = :correo")
    int marcarEncuestasVistas(@org.springframework.data.repository.query.Param("correo") String correo,
                              @org.springframework.data.repository.query.Param("id") Long id);
}
