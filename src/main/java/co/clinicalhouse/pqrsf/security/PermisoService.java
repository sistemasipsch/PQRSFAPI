package co.clinicalhouse.pqrsf.security;

import co.clinicalhouse.pqrsf.model.Cargo;
import co.clinicalhouse.pqrsf.model.PermisoCargo;
import co.clinicalhouse.pqrsf.model.PermisoRol;
import co.clinicalhouse.pqrsf.model.Rol;
import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.CargoRepository;
import co.clinicalhouse.pqrsf.repository.PermisoCargoRepository;
import co.clinicalhouse.pqrsf.repository.PermisoRolRepository;
import co.clinicalhouse.pqrsf.repository.RolRepository;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.service.AuditoriaService;
import co.clinicalhouse.pqrsf.service.CambiosAuditoria;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Roles y permisos de funcionalidades.
 * <ul>
 *   <li>Los roles se crean en Configuración → Roles (tabla roles) y sus permisos se marcan en
 *       Configuración → Permisos (tabla permisos_rol, cacheada en memoria).</li>
 *   <li>Cada usuario recibe los permisos de su rol. El cargo es solo el nombre del puesto.</li>
 *   <li>El SUPER_ADMIN siempre tiene todos los permisos: no se configura, no se desactiva ni se elimina.</li>
 * </ul>
 * Antes los permisos iban por cargo (tabla permisos_cargo). La primera vez que arranca con roles,
 * {@link #migrarARoles()} pasa a cada usuario a un rol con exactamente los permisos que ya tenía.
 */
@Service
public class PermisoService {

    public static final String SUPER_ADMIN = "SUPER_ADMIN";
    public static final String JEFE_SIAU = "JEFE_SIAU";
    public static final String FUNCIONARIO_SIAU = "FUNCIONARIO_SIAU";

    private final PermisoRolRepository permisoRolRepository;
    private final RolRepository rolRepository;
    private final PermisoCargoRepository permisoCargoRepository;
    private final CargoRepository cargoRepository;
    private final UsuarioRepository usuarioRepository;
    private final AuditoriaService auditoria;

    /** código del rol (en mayúsculas) → permisos */
    private final Map<String, Set<Permiso>> cache = new ConcurrentHashMap<>();

    public PermisoService(PermisoRolRepository permisoRolRepository, RolRepository rolRepository,
                          PermisoCargoRepository permisoCargoRepository, CargoRepository cargoRepository,
                          UsuarioRepository usuarioRepository, AuditoriaService auditoria) {
        this.permisoRolRepository = permisoRolRepository;
        this.rolRepository = rolRepository;
        this.permisoCargoRepository = permisoCargoRepository;
        this.cargoRepository = cargoRepository;
        this.usuarioRepository = usuarioRepository;
        this.auditoria = auditoria;
    }

    // =====================================================================
    // ARRANQUE Y MIGRACIÓN
    // =====================================================================

    @Transactional
    public void inicializar() {
        limpiarPermisosEliminados();
        if (rolRepository.count() == 0) migrarARoles();
        recargar();
    }

    /**
     * Paso de permisos por cargo a permisos por rol (una sola vez, con la tabla roles vacía).
     * Se crean los roles base (Super administrador, Jefe SIAU, Funcionario SIAU con sus permisos predeterminados).
     * Cada usuario cuyo cargo le daba permisos distintos a los de su rol pasa a un rol nuevo con el nombre
     * de su cargo y esos mismos permisos: nadie gana ni pierde funcionalidades.
     */
    private void migrarARoles() {
        // Permisos efectivos con el esquema anterior: los del cargo; si el cargo no estaba configurado, los del rol
        Map<String, Set<Permiso>> porCargo = new HashMap<>();
        for (PermisoCargo pc : permisoCargoRepository.findAll()) {
            agregar(porCargo.computeIfAbsent(clave(pc.getCargo()), k -> EnumSet.noneOf(Permiso.class)), pc.getPermiso());
        }
        for (Cargo c : cargoRepository.findAll()) porCargo.putIfAbsent(clave(c.getNombre()), EnumSet.noneOf(Permiso.class));

        permisoRolRepository.deleteAll(); // restos de una versión anterior que guardaba permisos por rol
        permisoRolRepository.flush();

        Map<String, Set<Permiso>> roles = new HashMap<>();
        crearRolBase(roles, SUPER_ADMIN, "Super administrador", "Tiene todos los permisos.", EnumSet.noneOf(Permiso.class));
        crearRolBase(roles, JEFE_SIAU, "Jefe SIAU", null, Permiso.predeterminados(JEFE_SIAU));
        crearRolBase(roles, FUNCIONARIO_SIAU, "Funcionario SIAU", null, Permiso.predeterminados(FUNCIONARIO_SIAU));

        Map<String, Rol> creados = new HashMap<>(); // nombre del cargo (minúsculas) → rol creado para él
        for (Usuario u : usuarioRepository.findAll()) {
            String rol = u.getRol() == null ? JEFE_SIAU : u.getRol().trim().toUpperCase(Locale.ROOT);
            if (SUPER_ADMIN.equals(rol)) continue;
            Set<Permiso> delCargo = u.getCargo() == null ? null : porCargo.get(clave(u.getCargo()));
            EnumSet<Permiso> antes = EnumSet.noneOf(Permiso.class);
            antes.addAll(delCargo != null ? delCargo : Permiso.predeterminados(rol));
            if (antes.equals(roles.get(rol))) continue;

            // Rol con el nombre del cargo (o del rol anterior, si no tiene cargo) y los permisos que ya tenía.
            // Todos los usuarios de un mismo cargo tenían los mismos permisos: comparten el rol nuevo.
            String nombre = u.getCargo() != null && !u.getCargo().isBlank() ? u.getCargo().trim() : rol;
            Rol destino = creados.computeIfAbsent(clave(nombre), k -> {
                Rol nuevo = rolRepository.save(new Rol(codigoLibre(nombre), nombreLibre(nombre),
                        "Creado a partir del cargo «" + nombre + "»."));
                antes.forEach(p -> permisoRolRepository.save(new PermisoRol(nuevo.getCodigo(), p.name())));
                roles.put(nuevo.getCodigo(), antes);
                return nuevo;
            });
            u.setRol(destino.getCodigo());
            usuarioRepository.save(u);
        }
    }

    private void crearRolBase(Map<String, Set<Permiso>> roles, String codigo, String nombre, String descripcion, Set<Permiso> permisos) {
        rolRepository.save(new Rol(codigo, nombre, descripcion));
        permisos.forEach(p -> permisoRolRepository.save(new PermisoRol(codigo, p.name())));
        roles.put(codigo, permisos.isEmpty() ? EnumSet.noneOf(Permiso.class) : EnumSet.copyOf(permisos));
    }

    /**
     * Otorga un permiso a todos los roles. Se usa una sola vez al aparecer el permiso,
     * para no quitarle a nadie lo que ya veía.
     */
    @Transactional
    public void otorgarATodosLosRoles(Permiso permiso) {
        for (Rol r : rolRepository.findAll()) {
            if (SUPER_ADMIN.equals(r.getCodigo())) continue;
            boolean yaLoTiene = permisoRolRepository.findByRol(r.getCodigo()).stream()
                    .anyMatch(pr -> permiso.name().equals(pr.getPermiso()));
            if (!yaLoTiene) permisoRolRepository.save(new PermisoRol(r.getCodigo(), permiso.name()));
        }
        recargar();
    }

    private void recargar() {
        cache.clear();
        for (Rol r : rolRepository.findAll()) cache.put(r.getCodigo().toUpperCase(Locale.ROOT), EnumSet.noneOf(Permiso.class));
        for (PermisoRol pr : permisoRolRepository.findAll()) {
            agregar(cache.computeIfAbsent(pr.getRol().toUpperCase(Locale.ROOT), k -> EnumSet.noneOf(Permiso.class)), pr.getPermiso());
        }
    }

    /** Borra de la base los permisos que ya no existen en el sistema (p. ej. RESPONDER_WHATSAPP). */
    private void limpiarPermisosEliminados() {
        Set<String> vigentes = new HashSet<>();
        for (Permiso p : Permiso.values()) vigentes.add(p.name());
        permisoCargoRepository.deleteAll(permisoCargoRepository.findAll().stream().filter(pc -> !vigentes.contains(pc.getPermiso())).toList());
        permisoRolRepository.deleteAll(permisoRolRepository.findAll().stream().filter(pr -> !vigentes.contains(pr.getPermiso())).toList());
    }

    private static void agregar(Set<Permiso> set, String codigo) {
        try {
            set.add(Permiso.valueOf(codigo));
        } catch (IllegalArgumentException ignorado) {
            // Permiso eliminado del código: se ignora
        }
    }

    private static String clave(String texto) {
        return texto == null ? "" : texto.trim().toLowerCase(Locale.ROOT);
    }

    // =====================================================================
    // CONSULTA
    // =====================================================================

    /** Permisos efectivos de un usuario según su rol. */
    public Set<Permiso> permisosDe(Usuario u) {
        if (u == null) return EnumSet.noneOf(Permiso.class);
        return permisosDe(u.getRol());
    }

    public Set<Permiso> permisosDe(String rol) {
        if (SUPER_ADMIN.equalsIgnoreCase(rol)) return EnumSet.allOf(Permiso.class);
        Set<Permiso> set = rol == null ? null : cache.get(rol.trim().toUpperCase(Locale.ROOT));
        return set == null ? EnumSet.noneOf(Permiso.class) : EnumSet.copyOf((EnumSet<Permiso>) set);
    }

    public List<String> codigosDe(Usuario u) {
        return permisosDe(u).stream().map(Enum::name).toList();
    }

    /**
     * Código del rol tal como está en el catálogo, si existe y está activo.
     * Sirve para validar el rol que se asigna a un usuario.
     */
    @Transactional(readOnly = true)
    public Optional<String> rolActivo(String rol) {
        if (rol == null || rol.isBlank()) return Optional.empty();
        return rolRepository.findByCodigoIgnoreCase(rol.trim())
                .filter(r -> Boolean.TRUE.equals(r.getActivo()))
                .map(Rol::getCodigo);
    }

    /** Nombre visible del rol (o el código si no está en el catálogo). */
    @Transactional(readOnly = true)
    public String nombreDeRol(String rol) {
        if (rol == null) return null;
        return rolRepository.findByCodigoIgnoreCase(rol.trim()).map(Rol::getNombre).orElse(rol);
    }

    /** Rol del usuario autenticado (a partir de la autoridad ROLE_X del JWT). */
    public static String rolDe(Authentication auth) {
        if (auth == null) return null;
        Collection<? extends GrantedAuthority> auths = auth.getAuthorities();
        return auths.stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring(5))
                .findFirst().orElse(null);
    }

    /** Lanza 403 si el usuario autenticado no tiene el permiso. */
    public void exigir(Authentication auth, Permiso permiso) {
        if (!permisosDe(rolDe(auth)).contains(permiso)) {
            throw new AccessDeniedException("Sin permiso: " + permiso.name());
        }
    }

    /** Lanza 403 si el usuario no es Super Administrador. */
    public void exigirSuperAdmin(Authentication auth) {
        if (!SUPER_ADMIN.equalsIgnoreCase(rolDe(auth))) {
            throw new SecurityException("Solo un Super Administrador puede realizar esta acción.");
        }
    }

    // =====================================================================
    // CATÁLOGO DE ROLES (Configuración → Roles)
    // =====================================================================

    @Transactional(readOnly = true)
    public List<Rol> listarRoles() {
        return rolRepository.findAllByOrderByNombreAsc();
    }

    /**
     * Crea (id null) o edita un rol. Un rol nuevo arranca sin permisos, o con los del rol {@code copiarDe}.
     * El código se genera del nombre y no cambia al renombrar.
     */
    @Transactional
    public Rol guardarRol(Long id, String nombre, String descripcion, Boolean activo, String copiarDe,
                          String usuario, String ip) {
        String limpio = nombre == null ? "" : nombre.trim();
        if (limpio.length() < 2 || limpio.length() > 100) {
            throw new IllegalArgumentException("El nombre del rol debe tener entre 2 y 100 caracteres.");
        }
        rolRepository.findByNombreIgnoreCase(limpio)
                .filter(r -> !r.getId().equals(id))
                .ifPresent(r -> { throw new IllegalArgumentException("Ya existe un rol llamado «" + r.getNombre() + "»."); });

        Rol rol = id == null ? new Rol() : rolRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Rol no encontrado."));
        String antesNombre = rol.getNombre();
        String antesDescripcion = rol.getDescripcion();
        Boolean antesActivo = id == null ? null : rol.getActivo();

        if (id == null) rol.setCodigo(codigoLibre(limpio));
        if (SUPER_ADMIN.equals(rol.getCodigo()) && Boolean.FALSE.equals(activo)) {
            throw new IllegalArgumentException("El rol Super administrador no se puede desactivar.");
        }
        rol.setNombre(limpio);
        rol.setDescripcion(descripcion != null && !descripcion.isBlank() ? descripcion.trim() : null);
        if (activo != null) rol.setActivo(activo);
        Rol guardado = rolRepository.save(rol);

        if (id == null && copiarDe != null && !copiarDe.isBlank()) {
            Set<Permiso> base = permisosDe(copiarDe);
            if (!SUPER_ADMIN.equalsIgnoreCase(copiarDe)) {
                base.forEach(p -> permisoRolRepository.save(new PermisoRol(guardado.getCodigo(), p.name())));
            }
        }
        recargar();

        auditoria.registrar("SISTEMA", "ROL-" + guardado.getId(), id == null ? "CREACION_ROL" : "EDICION_ROL",
                usuario, ip, null, new CambiosAuditoria()
                        .dato("rol", limpio)
                        .cambio("Nombre", antesNombre, limpio)
                        .cambio("Descripción", antesDescripcion, guardado.getDescripcion())
                        .cambio("Estado", estado(antesActivo), estado(guardado.getActivo()))
                        .json());
        return guardado;
    }

    @Transactional
    public void eliminarRol(Long id, String usuario, String ip) {
        Rol rol = rolRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Rol no encontrado."));
        if (SUPER_ADMIN.equals(rol.getCodigo())) {
            throw new IllegalArgumentException("El rol Super administrador no se puede eliminar.");
        }
        long enUso = usuarioRepository.findAll().stream().filter(u -> rol.getCodigo().equalsIgnoreCase(u.getRol())).count();
        if (enUso > 0) {
            throw new IllegalArgumentException("El rol «" + rol.getNombre() + "» lo tienen " + enUso
                    + " usuario(s). Cámbieles el rol o desactívelo en lugar de eliminarlo.");
        }
        permisoRolRepository.deleteAll(permisoRolRepository.findByRol(rol.getCodigo()));
        rolRepository.delete(rol);
        recargar();
        auditoria.registrar("SISTEMA", "ROL-" + id, "ELIMINACION_ROL", usuario, ip, null,
                new CambiosAuditoria().dato("rol", rol.getNombre()).json());
    }

    private static String estado(Boolean activo) {
        return activo == null ? null : (activo ? "Activo" : "Inactivo");
    }

    /** Código a partir del nombre: «Auditor interno» → AUDITOR_INTERNO (único). */
    private String codigoLibre(String nombre) {
        String base = Normalizer.normalize(nombre, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (base.isEmpty()) base = "ROL";
        if (base.length() > 34) base = base.substring(0, 34);
        String codigo = base;
        for (int n = 2; rolRepository.findByCodigoIgnoreCase(codigo).isPresent(); n++) codigo = base + "_" + n;
        return codigo;
    }

    /** Nombre que no choque con otro rol: «Jefe SIAU» → «Jefe SIAU (cargo)». */
    private String nombreLibre(String nombre) {
        String candidato = nombre;
        for (int n = 1; rolRepository.findByNombreIgnoreCase(candidato).isPresent(); n++) {
            candidato = nombre + (n == 1 ? " (cargo)" : " (cargo " + n + ")");
        }
        return candidato;
    }

    // =====================================================================
    // PERMISOS DE CADA ROL (Configuración → Permisos)
    // =====================================================================

    /** Matriz rol → permisos para la pantalla de Configuración → Permisos (sin el Super Admin: tiene todo). */
    @Transactional(readOnly = true)
    public Map<String, Object> matriz() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("permisos", Arrays.stream(Permiso.values()).map(p -> Map.of(
                "codigo", p.name(), "descripcion", p.getDescripcion(), "grupo", p.getGrupo())).toList());

        List<Usuario> usuarios = usuarioRepository.findAll();
        List<Map<String, Object>> roles = new ArrayList<>();
        for (Rol r : rolRepository.findAllByOrderByNombreAsc()) {
            if (SUPER_ADMIN.equals(r.getCodigo())) continue;
            Map<String, Object> fila = new LinkedHashMap<>();
            fila.put("rol", r.getCodigo());
            fila.put("nombre", r.getNombre());
            fila.put("activo", r.getActivo());
            fila.put("usuarios", usuarios.stream().filter(u -> r.getCodigo().equalsIgnoreCase(u.getRol()))
                    .map(u -> Map.of("nombre", u.getNombre())).toList());
            fila.put("permisos", codigosDeRol(r.getCodigo()));
            roles.add(fila);
        }
        m.put("roles", roles);
        return m;
    }

    /** Reemplaza los permisos de un rol. Devuelve el código del rol. */
    @Transactional
    public String guardar(String rol, List<String> codigos) {
        Rol r = rolRepository.findByCodigoIgnoreCase(rol == null ? "" : rol.trim())
                .orElseThrow(() -> new IllegalArgumentException("El rol «" + rol + "» no existe."));
        if (SUPER_ADMIN.equals(r.getCodigo())) {
            throw new IllegalArgumentException("El Super administrador siempre tiene todos los permisos.");
        }
        Set<Permiso> nuevos = EnumSet.noneOf(Permiso.class);
        for (String cod : codigos == null ? List.<String>of() : codigos) {
            try {
                nuevos.add(Permiso.valueOf(cod));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Permiso no reconocido: " + cod);
            }
        }
        permisoRolRepository.deleteAll(permisoRolRepository.findByRol(r.getCodigo()));
        permisoRolRepository.flush(); // los borrados antes de insertar (restricción única rol + permiso)
        nuevos.forEach(p -> permisoRolRepository.save(new PermisoRol(r.getCodigo(), p.name())));
        recargar();
        return r.getCodigo();
    }

    public List<String> codigosDeRol(String rol) {
        return permisosDe(rol).stream().map(Enum::name).toList();
    }
}
