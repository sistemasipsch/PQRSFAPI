package co.clinicalhouse.pqrsf.security;

import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.security.AccesoUsuariosException.Motivo;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Acceso al módulo de Usuarios (se mira en la base, no solo en el token):
 * <ul>
 *   <li><b>Super Administrador</b> activo: todos los usuarios, todas las acciones.</li>
 *   <li><b>Coordinador de sede</b> (rol con permisos del grupo Usuarios): solo los usuarios cuyas sedes son todas suyas
 *       (o los de cualquier sede, si el permiso es en todas), y solo las acciones que tenga permitidas (ver, crear, editar, activar, contraseña, eliminar).
 *       No crea Super Administradores ni otorga más permisos de los que él mismo tiene (el rol que asigna debe
 *       tener un subconjunto de los suyos).</li>
 * </ul>
 */
@Service
public class AccesoUsuariosService {

    private final UsuarioRepository usuarioRepository;
    private final PermisoService permisos;

    public AccesoUsuariosService(UsuarioRepository usuarioRepository, PermisoService permisos) {
        this.usuarioRepository = usuarioRepository;
        this.permisos = permisos;
    }

    /** Quién administra y sobre qué sedes. */
    public final class Alcance {
        private final Usuario gestor;
        private final boolean superAdmin;
        private final Set<String> sedes; // en minúsculas
        private final Set<String> permisosGestor; // con su alcance: VER_MODALES y VER_MODALES:TODAS
        private final boolean todasLasSedes;

        private Alcance(Usuario gestor, Permiso accion) {
            this.todasLasSedes = permisos.enTodasLasSedes(gestor.getRol(), accion);
            this.gestor = gestor;
            this.superAdmin = PermisoService.SUPER_ADMIN.equalsIgnoreCase(gestor.getRol());
            this.sedes = gestor.getSedes().stream().map(AccesoUsuariosService::clave).collect(Collectors.toUnmodifiableSet());
            this.permisosGestor = Set.copyOf(permisos.codigosDe(gestor));
        }

        public boolean esSuperAdmin() { return superAdmin; }
        public String correo() { return gestor.getCorreo(); }

        /** ¿Puede ver y administrar a este usuario? */
        public boolean gestiona(Usuario u) {
            if (superAdmin) return true;
            if (u == null || u.getCorreo().equalsIgnoreCase(gestor.getCorreo())) return false; // su cuenta: en Mi perfil
            if (PermisoService.SUPER_ADMIN.equalsIgnoreCase(u.getRol())) return false;
            return dentroDeSusSedes(u.getSedes()) && permisosGestor.containsAll(permisos.codigosDe(u));
        }

        /** Lanza 403 si el usuario no es de sus sedes. */
        public void exigir(Usuario u) {
            if (!gestiona(u)) {
                throw new AccesoUsuariosException(Motivo.FUERA_DE_ALCANCE,
                        "Solo puede administrar usuarios de sus sedes con permisos iguales o menores a los suyos.");
            }
        }

        /**
         * Valida los datos con que quedará un usuario creado o editado por un coordinador.
         * Las sedes ya vienen validadas contra el catálogo.
         */
        public void validarDatos(String rol, Collection<String> sedesUsuario) {
            if (superAdmin) return;
            if (PermisoService.SUPER_ADMIN.equalsIgnoreCase(rol)) {
                throw new AccesoUsuariosException(Motivo.FUERA_DE_ALCANCE, "Solo un Super Administrador puede asignar ese rol.");
            }
            if (!todasLasSedes && (sedesUsuario == null || sedesUsuario.isEmpty())) {
                throw new IllegalArgumentException("Asigne al usuario al menos una de sus sedes.");
            }
            if (!dentroDeSusSedes(sedesUsuario)) {
                throw new AccesoUsuariosException(Motivo.FUERA_DE_ALCANCE,
                        "Solo puede asignar sus sedes: " + String.join(", ", gestor.getSedes()) + ".");
            }
            if (!permisosGestor.containsAll(permisos.codigosDeRol(rol))) {
                throw new AccesoUsuariosException(Motivo.FUERA_DE_ALCANCE,
                        "El rol «" + permisos.nombreDeRol(rol)
                                + "» tiene permisos que usted no tiene. Elija otro rol o pídaselo a un Super Administrador.");
            }
        }

        private boolean dentroDeSusSedes(Collection<String> sedesUsuario) {
            return todasLasSedes || (sedesUsuario != null && !sedesUsuario.isEmpty()
                    && sedesUsuario.stream().allMatch(s -> sedes.contains(clave(s))));
        }
    }

    /**
     * Alcance de la sesión en el módulo de Usuarios: Super Administrador activo, o coordinador de sede activo
     * con el permiso de esa acción en sus sedes (al menos una) o en todas.
     */
    public Alcance alcance(String sesionCorreo, Permiso accion) {
        Usuario u = activo(sesionCorreo);
        if (u != null) {
            if (PermisoService.SUPER_ADMIN.equalsIgnoreCase(u.getRol())) return new Alcance(u, accion);
            if (permisos.permisosDe(u).contains(accion)
                    && (!u.getSedes().isEmpty() || permisos.enTodasLasSedes(u.getRol(), accion))) {
                return new Alcance(u, accion);
            }
        }
        throw new AccesoUsuariosException(Motivo.NO_SUPER_ADMIN,
                "Su rol no tiene permiso para esta acción de Usuarios.");
    }

    private Usuario activo(String correo) {
        return correo == null ? null : usuarioRepository.findByCorreo(correo)
                .filter(x -> Boolean.TRUE.equals(x.getActivo()))
                .orElse(null);
    }

    private static String clave(String sede) {
        return sede == null ? "" : sede.trim().toLowerCase(Locale.ROOT);
    }
}
