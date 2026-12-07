package co.clinicalhouse.pqrsf.security;

import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.security.AccesoUsuariosException.Motivo;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Acceso al módulo de Usuarios (se mira en la base, no solo en el token):
 * <ul>
 *   <li><b>Super Administrador</b> activo: todos los usuarios, todas las acciones.</li>
 *   <li><b>Coordinador de sede</b> (cargo con {@link Permiso#GESTIONAR_USUARIOS_SEDE} y al menos una sede):
 *       solo los usuarios cuyas sedes son todas suyas. Puede crearlos, editarlos, activarlos/desactivarlos y
 *       cambiarles la contraseña, pero no eliminarlos, no crear Super Administradores y no otorgar
 *       más permisos de los que él mismo tiene (el cargo que asigna debe tener un subconjunto de los suyos).</li>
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
        private final Set<Permiso> permisosGestor;

        private Alcance(Usuario gestor) {
            this.gestor = gestor;
            this.superAdmin = PermisoService.SUPER_ADMIN.equalsIgnoreCase(gestor.getRol());
            this.sedes = gestor.getSedes().stream().map(AccesoUsuariosService::clave).collect(Collectors.toUnmodifiableSet());
            this.permisosGestor = permisos.permisosDe(gestor);
        }

        public boolean esSuperAdmin() { return superAdmin; }
        public String correo() { return gestor.getCorreo(); }
        public List<String> sedesGestor() { return List.copyOf(gestor.getSedes()); }

        /** ¿Puede ver y administrar a este usuario? */
        public boolean gestiona(Usuario u) {
            if (superAdmin) return true;
            if (u == null || u.getCorreo().equalsIgnoreCase(gestor.getCorreo())) return false; // su cuenta: en Mi perfil
            if (PermisoService.SUPER_ADMIN.equalsIgnoreCase(u.getRol())) return false;
            return dentroDeSusSedes(u.getSedes()) && permisosGestor.containsAll(permisos.permisosDe(u));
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
        public void validarDatos(String rol, String cargo, Collection<String> sedesUsuario) {
            if (superAdmin) return;
            if (PermisoService.SUPER_ADMIN.equalsIgnoreCase(rol)) {
                throw new AccesoUsuariosException(Motivo.FUERA_DE_ALCANCE, "Solo un Super Administrador puede asignar ese rol.");
            }
            if (sedesUsuario == null || sedesUsuario.isEmpty()) {
                throw new IllegalArgumentException("Asigne al usuario al menos una de sus sedes.");
            }
            if (!dentroDeSusSedes(sedesUsuario)) {
                throw new AccesoUsuariosException(Motivo.FUERA_DE_ALCANCE,
                        "Solo puede asignar sus sedes: " + String.join(", ", gestor.getSedes()) + ".");
            }
            if (!permisosGestor.containsAll(permisos.permisosDe(rol, cargo))) {
                throw new AccesoUsuariosException(Motivo.FUERA_DE_ALCANCE,
                        "El cargo «" + (cargo == null ? "Funcionario SIAU" : cargo)
                                + "» tiene permisos que usted no tiene. Elija otro cargo o pídaselo a un Super Administrador.");
            }
        }

        private boolean dentroDeSusSedes(Collection<String> sedesUsuario) {
            return sedesUsuario != null && !sedesUsuario.isEmpty()
                    && sedesUsuario.stream().allMatch(s -> sedes.contains(clave(s)));
        }
    }

    /**
     * Alcance de la sesión en el módulo de Usuarios: Super Administrador activo, o coordinador de sede activo
     * con el permiso {@link Permiso#GESTIONAR_USUARIOS_SEDE} y al menos una sede asignada.
     */
    public Alcance alcance(String sesionCorreo) {
        Usuario u = activo(sesionCorreo);
        if (u != null) {
            if (PermisoService.SUPER_ADMIN.equalsIgnoreCase(u.getRol())) return new Alcance(u);
            if (!u.getSedes().isEmpty() && permisos.permisosDe(u).contains(Permiso.GESTIONAR_USUARIOS_SEDE)) {
                return new Alcance(u);
            }
        }
        throw new AccesoUsuariosException(Motivo.NO_SUPER_ADMIN,
                "Solo los Super Administradores y los coordinadores de sede tienen acceso a Usuarios.");
    }

    /**
     * Verifica que la sesión sea de un Super Administrador activo (acciones exclusivas, p. ej. eliminar).
     * @return correo del Super Administrador (el de la sesión).
     */
    public String verificar(String sesionCorreo) {
        Usuario u = activo(sesionCorreo);
        if (u == null || !PermisoService.SUPER_ADMIN.equalsIgnoreCase(u.getRol())) {
            throw new AccesoUsuariosException(Motivo.NO_SUPER_ADMIN,
                    "Solo los Super Administradores pueden realizar esta acción.");
        }
        return u.getCorreo();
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
