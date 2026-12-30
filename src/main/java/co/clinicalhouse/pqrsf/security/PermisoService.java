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
    /** código del rol → permisos que tiene en todas las sedes */
    private final Map<String, Set<Permiso>> enTodas = new ConcurrentHashMap<>();

    /** Módulos que se publican cuando la IPS lo decida. Apagado, nadie tiene sus permisos (tampoco el Super Administrador) y no aparece en el panel. */
    @org.springframework.beans.factory.annotation.Value("${app.modulos.tutelas:false}")
    private boolean tutelas;
    @org.springframework.beans.factory.annotation.Value("${app.modulos.satisfaccion-servicios:false}")
    private boolean satisfaccionServicios;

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
        separarPermisosAnteriores();
        limpiarPermisosEliminados();
        if (rolRepository.count() == 0) migrarARoles();
        separarAlcance();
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
        // Instalación nueva (nunca hubo permisos por cargo): cada usuario se queda con los de su rol
        if (!porCargo.isEmpty()) for (Cargo c : cargoRepository.findAll()) porCargo.putIfAbsent(clave(c.getNombre()), EnumSet.noneOf(Permiso.class));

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

    /**
     * Da a un rol todos los permisos de un módulo nuevo, si no los tiene. Se usa una sola vez, al aparecer el módulo.
     * Quien ve las PQRSF de todas las sedes queda con el mismo alcance.
     */
    @Transactional
    public void otorgarGrupo(String rol, String grupo) {
        if (rolRepository.findByCodigoIgnoreCase(rol).isEmpty()) return;
        Set<String> tiene = new HashSet<>();
        permisoRolRepository.findByRol(rol).forEach(pr -> tiene.add(pr.getPermiso()));
        boolean todas = tiene.contains(Permiso.LISTAR_PQRSF.enTodas());
        for (Permiso p : Permiso.values()) {
            if (!p.getGrupo().equals(grupo)) continue;
            if (tiene.add(p.name())) permisoRolRepository.save(new PermisoRol(rol, p.name()));
            if (todas && p.isPorSede() && tiene.add(p.enTodas())) permisoRolRepository.save(new PermisoRol(rol, p.enTodas()));
        }
        recargar();
    }

    private void recargar() {
        cache.clear();
        enTodas.clear();
        for (Rol r : rolRepository.findAll()) cache.put(r.getCodigo().toUpperCase(Locale.ROOT), EnumSet.noneOf(Permiso.class));
        for (PermisoRol pr : permisoRolRepository.findAll()) {
            if (pr.getPermiso().endsWith(Permiso.TODAS)) {
                agregar(enTodas.computeIfAbsent(pr.getRol().toUpperCase(Locale.ROOT), k -> EnumSet.noneOf(Permiso.class)),
                        pr.getPermiso().substring(0, pr.getPermiso().length() - Permiso.TODAS.length()));
                continue;
            }
            agregar(cache.computeIfAbsent(pr.getRol().toUpperCase(Locale.ROOT), k -> EnumSet.noneOf(Permiso.class)), pr.getPermiso());
        }
    }

    /** Los permisos que agrupaban varias acciones pasan a ser uno por acción, en los mismos roles. Después no queda ninguno y no hace nada. */
    private void separarPermisosAnteriores() {
        List<PermisoRol> filas = permisoRolRepository.findAll();
        Set<String> tiene = new HashSet<>();
        filas.forEach(f -> tiene.add(f.getRol() + "|" + f.getPermiso()));
        for (PermisoRol f : filas) {
            for (Permiso p : Permiso.ANTERIORES.getOrDefault(sinAlcance(f.getPermiso()), Set.of())) {
                if (f.getPermiso().endsWith(Permiso.TODAS)) {
                    if (p.isPorSede() && tiene.add(f.getRol() + "|" + p.enTodas())) permisoRolRepository.save(new PermisoRol(f.getRol(), p.enTodas()));
                    continue;
                }
                if (tiene.add(f.getRol() + "|" + p.name())) permisoRolRepository.save(new PermisoRol(f.getRol(), p.name()));
                // Los modales no distinguían sede: quien los administraba sigue con todos
                if ("GESTIONAR_MODALES".equals(f.getPermiso()) && tiene.add(f.getRol() + "|" + p.enTodas())) {
                    permisoRolRepository.save(new PermisoRol(f.getRol(), p.enTodas()));
                }
            }
        }
    }

    /**
     * «Ver todas las sedes» era uno solo para todo: ahora cada permiso por sede tiene su alcance. Los roles que lo tenían quedan con
     * «todas las sedes» en los suyos. Los de Usuarios ya eran solo de sus sedes y siguen así; los de Modales no distinguían sede.
     */
    private void separarAlcance() {
        permisoRolRepository.flush();
        List<PermisoRol> filas = permisoRolRepository.findAll();
        List<PermisoRol> anteriores = filas.stream().filter(x -> Permiso.VER_TODAS_SEDES.name().equals(x.getPermiso())).toList();
        if (anteriores.isEmpty()) return;
        Set<String> roles = new HashSet<>();
        anteriores.forEach(x -> roles.add(x.getRol()));
        Set<String> tiene = new HashSet<>();
        filas.forEach(x -> tiene.add(x.getRol() + "|" + x.getPermiso()));
        for (PermisoRol x : filas) {
            Permiso p = permiso(x.getPermiso());
            if (p == null || !p.isPorSede() || "Usuarios".equals(p.getGrupo())) continue;
            if ((roles.contains(x.getRol()) || "Modales".equals(p.getGrupo())) && tiene.add(x.getRol() + "|" + p.enTodas())) {
                permisoRolRepository.save(new PermisoRol(x.getRol(), p.enTodas()));
            }
        }
        permisoRolRepository.deleteAll(anteriores);
    }

    private static String sinAlcance(String codigo) {
        return codigo.endsWith(Permiso.TODAS) ? codigo.substring(0, codigo.length() - Permiso.TODAS.length()) : codigo;
    }

    private static Permiso permiso(String codigo) {
        try {
            return Permiso.valueOf(codigo);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Borra de la base los permisos que ya no existen en el sistema (p. ej. RESPONDER_WHATSAPP). */
    private void limpiarPermisosEliminados() {
        Set<String> vigentes = new HashSet<>();
        for (Permiso p : Permiso.values()) {
            vigentes.add(p.name());
            if (p.isPorSede()) vigentes.add(p.enTodas());
        }
        permisoCargoRepository.deleteAll(permisoCargoRepository.findAll().stream()
                .filter(pc -> !vigentes.contains(pc.getPermiso()) && !Permiso.ANTERIORES.containsKey(pc.getPermiso())).toList());
        permisoRolRepository.deleteAll(permisoRolRepository.findAll().stream().filter(pr -> !vigentes.contains(pr.getPermiso())).toList());
    }

    private static void agregar(Set<Permiso> set, String codigo) {
        set.addAll(Permiso.ANTERIORES.getOrDefault(codigo, Set.of()));
        if (Permiso.ANTERIORES.containsKey(codigo)) return;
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

    private boolean apagado(Permiso p) {
        return switch (p.getGrupo()) {
            case "Tutelas", "Tipos de tutela" -> !tutelas;
            case "Satisfacción de servicios" -> !satisfaccionServicios;
            default -> false;
        };
    }

    /** Permisos efectivos de un usuario según su rol. */
    public Set<Permiso> permisosDe(Usuario u) {
        if (u == null) return EnumSet.noneOf(Permiso.class);
        return permisosDe(u.getRol());
    }

    public Set<Permiso> permisosDe(String rol) {
        Set<Permiso> set = SUPER_ADMIN.equalsIgnoreCase(rol) ? EnumSet.allOf(Permiso.class)
                : rol == null ? null : cache.get(rol.trim().toUpperCase(Locale.ROOT));
        if (set == null) return EnumSet.noneOf(Permiso.class);
        Set<Permiso> efectivos = EnumSet.copyOf((EnumSet<Permiso>) set);
        efectivos.removeIf(this::apagado);
        return efectivos;
    }

    public List<String> codigosDe(Usuario u) {
        return u == null ? List.of() : codigosDeRol(u.getRol());
    }

    public boolean tiene(Authentication auth, Permiso permiso) {
        return permisosDe(rolDe(auth)).contains(permiso);
    }

    /** ¿El rol tiene el permiso en todas las sedes, y no solo en las del usuario? */
    public boolean enTodasLasSedes(String rol, Permiso permiso) {
        if (SUPER_ADMIN.equalsIgnoreCase(rol)) return true;
        return rol != null && permisosDe(rol).contains(permiso)
                && enTodas.getOrDefault(rol.trim().toUpperCase(Locale.ROOT), Set.of()).contains(permiso);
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

    /** Lanza 403 si no tiene ninguno de los permisos. */
    public void exigirAlguno(Authentication auth, Permiso... alguno) {
        Set<Permiso> tiene = permisosDe(rolDe(auth));
        if (Arrays.stream(alguno).noneMatch(tiene::contains)) {
            throw new AccessDeniedException("Sin permiso: " + Arrays.toString(alguno));
        }
    }

    /**
     * Quien administra roles sin ser Super Administrador solo toca los que no tienen más permisos que él:
     * así nadie puede darse, ni quitarle a otro, algo que no tiene. El rol Super Administrador queda siempre fuera.
     */
    public void exigirRolAlcanzable(Authentication auth, String rol) {
        String propio = rolDe(auth);
        if (SUPER_ADMIN.equalsIgnoreCase(propio)) return;
        if (SUPER_ADMIN.equalsIgnoreCase(rol) || !codigosDeRol(propio).containsAll(codigosDeRol(rol))) {
            throw new SecurityException("Ese rol tiene permisos que usted no tiene. Pídaselo a un Super Administrador.");
        }
    }

    public void exigirRolAlcanzable(Authentication auth, Long id) {
        rolRepository.findById(id).ifPresent(r -> exigirRolAlcanzable(auth, r.getCodigo()));
    }

    /** Solo se dan o se quitan permisos que uno mismo tiene. */
    public void exigirCambiosPropios(Authentication auth, String rol, List<String> codigos) {
        String propio = rolDe(auth);
        if (SUPER_ADMIN.equalsIgnoreCase(propio)) return;
        Set<String> cambian = new HashSet<>(codigosDeRol(rol));
        Set<String> pedidos = new HashSet<>(codigos);
        Set<String> iguales = new HashSet<>(cambian);
        iguales.retainAll(pedidos);
        cambian.addAll(pedidos);
        cambian.removeAll(iguales);
        if (!codigosDeRol(propio).containsAll(cambian)) {
            throw new SecurityException("Solo puede dar o quitar permisos que usted tiene.");
        }
    }

    /** Activa o desactiva un rol sin tocar lo demás. */
    @Transactional
    public Rol cambiarEstadoRol(Long id, boolean activo, String usuario, String ip) {
        Rol r = rolRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Rol no encontrado."));
        return guardarRol(id, r.getNombre(), r.getDescripcion(), activo, null, usuario, ip);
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
            List<String> base = codigosDeRol(copiarDe);
            if (!SUPER_ADMIN.equalsIgnoreCase(copiarDe)) {
                base.forEach(p -> permisoRolRepository.save(new PermisoRol(guardado.getCodigo(), p)));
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
        m.put("permisos", Arrays.stream(Permiso.values()).filter(p -> p != Permiso.VER_TODAS_SEDES && !apagado(p)).map(p -> Map.of(
                "porSede", p.isPorSede(),
                "codigo", p.name(), "descripcion", p.getDescripcion(), "grupo", p.getGrupo(),
                "requiere", p.getRequiere() == null ? "" : p.getRequiere())).toList());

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
        Set<String> nuevos = new java.util.LinkedHashSet<>();
        Set<String> enTodasPedidos = new java.util.LinkedHashSet<>();
        for (String cod : codigos == null ? List.<String>of() : codigos) {
            boolean todas = cod.endsWith(Permiso.TODAS);
            Permiso p = permiso(todas ? cod.substring(0, cod.length() - Permiso.TODAS.length()) : cod);
            if (p == null || p == Permiso.VER_TODAS_SEDES || (todas && !p.isPorSede())) {
                throw new IllegalArgumentException("Permiso no reconocido: " + cod);
            }
            if (todas) enTodasPedidos.add(p.name());
            else nuevos.add(p.name());
        }
        enTodasPedidos.stream().filter(nuevos::contains).toList().forEach(p -> nuevos.add(p + Permiso.TODAS)); // el alcance solo vale con el permiso
        // Los de un módulo apagado no se ven en la pantalla: se conservan para cuando se encienda
        permisoRolRepository.deleteAll(permisoRolRepository.findByRol(r.getCodigo()).stream().filter(pr -> {
            Permiso p = permiso(sinAlcance(pr.getPermiso()));
            return p == null || !apagado(p);
        }).toList());
        nuevos.removeIf(c -> apagado(permiso(sinAlcance(c))));
        permisoRolRepository.flush(); // los borrados antes de insertar (restricción única rol + permiso)
        nuevos.forEach(p -> permisoRolRepository.save(new PermisoRol(r.getCodigo(), p)));
        recargar();
        return r.getCodigo();
    }

    /** Códigos de los permisos del rol; los que tiene en todas las sedes llevan además su código con {@link Permiso#TODAS}. */
    public List<String> codigosDeRol(String rol) {
        List<String> codigos = new ArrayList<>();
        for (Permiso p : permisosDe(rol)) {
            if (p == Permiso.VER_TODAS_SEDES) continue;
            codigos.add(p.name());
            if (p.isPorSede() && enTodasLasSedes(rol, p)) codigos.add(p.enTodas());
        }
        return codigos;
    }
}
