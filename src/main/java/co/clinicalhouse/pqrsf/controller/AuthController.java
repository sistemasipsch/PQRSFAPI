package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.util.IpOrigen;
import co.clinicalhouse.pqrsf.dto.ActualizarPerfilDTO;
import co.clinicalhouse.pqrsf.dto.CrearUsuarioRequestDTO;
import co.clinicalhouse.pqrsf.dto.LoginRequestDTO;
import co.clinicalhouse.pqrsf.dto.LoginResponseDTO;
import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.security.AccesoUsuariosService;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AccesoUsuariosService accesoUsuarios;
    private final co.clinicalhouse.pqrsf.repository.UsuarioRepository usuarioRepository;

    @Autowired
    public AuthController(AuthService authService, AccesoUsuariosService accesoUsuarios,
                          co.clinicalhouse.pqrsf.repository.UsuarioRepository usuarioRepository) {
        this.authService = authService;
        this.accesoUsuarios = accesoUsuarios;
        this.usuarioRepository = usuarioRepository;
    }

    /**
     * Inicio de sesión para la Jefe de SIAU y Super Admin.
     */
    @PostMapping("/login")
    public ResponseEntity<?> login(
            @Valid @RequestBody LoginRequestDTO request,
            HttpServletRequest httpRequest) {

        String ipOrigen = IpOrigen.de(httpRequest);
        String userAgent = httpRequest.getHeader("User-Agent");

        try {
            LoginResponseDTO response = authService.autenticar(request, ipOrigen, userAgent);
            return ResponseEntity.ok(response);
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", e.getMessage(), "error", "Unauthorized"));
        }
    }

    /**
     * Paso 1: Solicitar código de recuperación de contraseña.
     */
    @PostMapping("/recuperar/solicitar")
    public ResponseEntity<?> solicitarRecuperacion(
            @RequestBody Map<String, String> payload,
            HttpServletRequest httpRequest) {

        String correo = payload.get("correo");
        if (correo == null || correo.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "El correo es obligatorio"));
        }

        String ipOrigen = IpOrigen.de(httpRequest);
        String userAgent = httpRequest.getHeader("User-Agent");

        try {
            authService.solicitarRecuperacion(correo, ipOrigen, userAgent);
            return ResponseEntity.ok(Map.of(
                    "message", "Si el correo corresponde a una cuenta activa, recibirá un código de seguridad de 6 dígitos. Revise también la carpeta de spam."
            ));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    /**
     * Paso 2: Confirmar código y actualizar contraseña.
     */
    @PostMapping("/recuperar/confirmar")
    public ResponseEntity<?> confirmarRecuperacion(
            @RequestBody Map<String, String> payload,
            HttpServletRequest httpRequest) {

        String correo = payload.get("correo");
        String codigo = payload.get("codigo");
        String nuevoPassword = payload.get("nuevoPassword");

        if (correo == null || codigo == null || nuevoPassword == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "Todos los campos son obligatorios"));
        }

        String ipOrigen = IpOrigen.de(httpRequest);
        String userAgent = httpRequest.getHeader("User-Agent");

        try {
            authService.confirmarRecuperacion(correo, codigo, nuevoPassword, ipOrigen, userAgent);
            return ResponseEntity.ok(Map.of("message", "Contraseña restablecida exitosamente. Ya puede iniciar sesión."));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    /**
     * Datos y permisos vigentes de la sesión. El panel lo consulta al cargar para aplicar
     * cambios de permisos hechos por el Super Admin sin obligar a cerrar sesión.
     */
    @GetMapping("/sesion")
    public ResponseEntity<LoginResponseDTO> sesionActual(Authentication auth) {
        return ResponseEntity.ok(authService.sesionActual(auth.getName()));
    }

    /**
     * Funcionarios que pueden ser responsables de una PQRSF: usuarios activos del sistema.
     * Disponible para cualquier funcionario autenticado.
     */
    @GetMapping("/responsables")
    public ResponseEntity<List<Map<String, Object>>> listarResponsables() {
        return ResponseEntity.ok(usuarioRepository.findByActivoTrueOrderByNombreAsc().stream()
                .map(u -> {
                    Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("id", u.getId());
                    m.put("nombre", u.getNombre());
                    m.put("correo", u.getCorreo());
                    m.put("cargo", u.getCargo());
                    m.put("area", u.getArea());
                    m.put("rol", u.getRol());
                    return m;
                })
                .toList());
    }

    // =====================================================================
    // MÓDULO DE USUARIOS: Super Administrador (todos) y coordinadores de sede (los de sus sedes), cada acción con su permiso.
    // =====================================================================

    /** Listar usuarios: todos (Super Admin) o los de sus sedes (coordinador de sede). */
    @GetMapping("/usuarios")
    public ResponseEntity<List<Usuario>> listarUsuarios(
            Authentication auth) {
        return ResponseEntity.ok(authService.listarUsuarios(accesoUsuarios.alcance(auth.getName(), Permiso.VER_USUARIOS)));
    }

    /** Crear usuario (Super Admin, o coordinador de sede con sedes suyas). */
    @PostMapping("/usuarios")
    public ResponseEntity<?> crearUsuario(
            @RequestBody CrearUsuarioRequestDTO nuevo,
            Authentication auth,
            HttpServletRequest request) {
        Usuario creado = authService.crearUsuario(nuevo, accesoUsuarios.alcance(auth.getName(), Permiso.CREAR_USUARIOS), IpOrigen.de(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(creado);
    }

    /**
     * Actualizar el perfil del usuario autenticado (nombre, correo, cargo, contraseña).
     */
    @PutMapping("/perfil")
    public ResponseEntity<LoginResponseDTO> actualizarPerfil(
            @RequestBody ActualizarPerfilDTO dto,
            Authentication auth,
            HttpServletRequest request) {

        LoginResponseDTO sesion = authService.actualizarPerfil(
                auth.getName(), dto, IpOrigen.de(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(sesion);
    }

    /** Firma de correo del usuario de la sesión (Mi perfil). No pide la contraseña: no da acceso a nada. */
    @PutMapping("/perfil/firma")
    public ResponseEntity<LoginResponseDTO> actualizarFirma(
            @RequestBody Map<String, String> firma,
            Authentication auth,
            HttpServletRequest request) {
        return ResponseEntity.ok(authService.actualizarFirma(
                auth.getName(), firma, IpOrigen.de(request), request.getHeader("User-Agent")));
    }

    /** Activar o desactivar un usuario (Super Admin o coordinador de su sede). */
    @PutMapping("/usuarios/{id}/estado")
    public ResponseEntity<?> cambiarEstadoUsuario(
            @PathVariable Long id,
            @RequestBody Map<String, Boolean> payload,
            Authentication auth,
            HttpServletRequest request) {
        AccesoUsuariosService.Alcance alcance = accesoUsuarios.alcance(auth.getName(),
                Boolean.TRUE.equals(payload.get("activo")) ? Permiso.ACTIVAR_USUARIOS : Permiso.DESACTIVAR_USUARIOS);

        Boolean activo = payload.get("activo");
        if (activo == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "El parámetro 'activo' es obligatorio."));
        }
        return ResponseEntity.ok(authService.cambiarEstadoUsuario(id, activo, alcance, IpOrigen.de(request)));
    }

    /** Editar un usuario (nombre, correo, cargo, área, sedes, rol, firma) (Super Admin o coordinador de su sede). */
    @PutMapping("/usuarios/{id}")
    public ResponseEntity<?> editarUsuario(
            @PathVariable Long id,
            @RequestBody Map<String, Object> payload,
            Authentication auth,
            HttpServletRequest request) {
        AccesoUsuariosService.Alcance alcance = accesoUsuarios.alcance(auth.getName(), Permiso.EDITAR_USUARIOS);
        try {
            Usuario actualizado = authService.editarUsuario(
                    id,
                    texto(payload, "nombre"),
                    texto(payload, "correo"),
                    texto(payload, "cargo"),
                    texto(payload, "area"),
                    payload.get("sedes") instanceof List<?> l ? l.stream().map(String::valueOf).toList() : null,
                    texto(payload, "rol"),
                    payload.get("firma") instanceof Map<?, ?> f ? mapaTexto(f) : null,
                    alcance,
                    IpOrigen.de(request)
            );
            return ResponseEntity.ok(actualizado);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    /** Cambiar la contraseña de un usuario (Super Admin o coordinador de su sede). */
    @PutMapping("/usuarios/{id}/password")
    public ResponseEntity<Usuario> cambiarPasswordUsuario(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload,
            Authentication auth,
            HttpServletRequest request) {
        return ResponseEntity.ok(authService.cambiarPasswordUsuario(id, payload.get("nuevoPassword"),
                accesoUsuarios.alcance(auth.getName(), Permiso.CLAVE_USUARIOS), IpOrigen.de(request)));
    }

    /** Eliminar usuario permanentemente (Super Admin, o coordinador de su sede con ese permiso). */
    @DeleteMapping("/usuarios/{id}")
    public ResponseEntity<?> eliminarUsuario(
            @PathVariable Long id,
            Authentication auth,
            HttpServletRequest request) {
        AccesoUsuariosService.Alcance alcance = accesoUsuarios.alcance(auth.getName(), Permiso.ELIMINAR_USUARIOS);
        usuarioRepository.findById(id).ifPresent(alcance::exigir);
        try {
            authService.eliminarUsuario(id, alcance.correo(), auth.getName(), IpOrigen.de(request));
            return ResponseEntity.ok(Map.of("message", "Usuario eliminado exitosamente."));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    private static Map<String, String> mapaTexto(Map<?, ?> m) {
        Map<String, String> r = new java.util.HashMap<>();
        m.forEach((k, v) -> r.put(String.valueOf(k), v == null ? null : v.toString()));
        return r;
    }

    private static String texto(Map<String, Object> m, String clave) {
        Object v = m.get(clave);
        return v == null ? null : v.toString();
    }
}
