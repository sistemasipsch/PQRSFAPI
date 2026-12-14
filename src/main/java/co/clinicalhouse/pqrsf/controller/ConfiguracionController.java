package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.model.Area;
import co.clinicalhouse.pqrsf.model.Sede;
import co.clinicalhouse.pqrsf.model.Cargo;
import co.clinicalhouse.pqrsf.model.Rol;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.service.AuditoriaService;
import co.clinicalhouse.pqrsf.service.ConfiguracionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Configuración del sistema desde el panel.
 *  - Tiempos de respuesta: lectura para todos; edición con el permiso CONFIGURAR_TIEMPOS.
 *  - Áreas, cargos y permisos: lectura de catálogos para todos; edición SOLO Super Administrador.
 */
@RestController
@RequestMapping("/api/config")
public class ConfiguracionController {

    private final ConfiguracionService config;
    private final PermisoService permisos;
    private final AuditoriaService auditoria;

    public ConfiguracionController(ConfiguracionService config, PermisoService permisos, AuditoriaService auditoria) {
        this.config = config;
        this.permisos = permisos;
        this.auditoria = auditoria;
    }

    // ------------------------------------------------------------------ Tiempos de respuesta
    @GetMapping("/sla")
    public ResponseEntity<Map<String, Object>> obtenerSla() {
        return ResponseEntity.ok(config.obtenerSla());
    }

    @PutMapping("/sla")
    public ResponseEntity<Map<String, Object>> guardarSla(@RequestBody Map<String, Object> body, Authentication auth,
                                                          HttpServletRequest request) {
        permisos.exigir(auth, Permiso.CONFIGURAR_TIEMPOS);
        Map<String, Long> plazos = new LinkedHashMap<>();
        Object raw = body.get("plazosHoras");
        if (raw instanceof Map<?, ?> m) {
            m.forEach((k, v) -> plazos.put(String.valueOf(k), aLong(v, "plazo de " + k)));
        }
        Long umbral = body.get("umbralAlertaPorcentaje") == null ? null : aLong(body.get("umbralAlertaPorcentaje"), "umbral de alerta");
        return ResponseEntity.ok(config.guardarSla(plazos, umbral, auth.getName(), ip(request)));
    }

    // ------------------------------------------------------------------ Áreas
    @GetMapping("/areas")
    public ResponseEntity<List<Area>> listarAreas() {
        return ResponseEntity.ok(config.listarAreas());
    }

    @PostMapping("/areas")
    public ResponseEntity<Area> crearArea(@RequestBody Map<String, Object> body, Authentication auth, HttpServletRequest request) {
        permisos.exigirSuperAdmin(auth);
        return ResponseEntity.status(HttpStatus.CREATED).body(config.guardarArea(null, texto(body, "nombre"),
                texto(body, "descripcion"), booleano(body, "activo"), auth.getName(), ip(request)));
    }

    @PutMapping("/areas/{id}")
    public ResponseEntity<Area> editarArea(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication auth,
                                           HttpServletRequest request) {
        permisos.exigirSuperAdmin(auth);
        return ResponseEntity.ok(config.guardarArea(id, texto(body, "nombre"), texto(body, "descripcion"),
                booleano(body, "activo"), auth.getName(), ip(request)));
    }

    @DeleteMapping("/areas/{id}")
    public ResponseEntity<Map<String, String>> eliminarArea(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigirSuperAdmin(auth);
        config.eliminarArea(id, auth.getName(), ip(request));
        return ResponseEntity.ok(Map.of("message", "Área eliminada."));
    }

    // ------------------------------------------------------------------ Sedes
    /** Pública: nombres de las sedes activas, para la lista de los formularios. */
    @GetMapping("/sedes/activas")
    public ResponseEntity<List<String>> sedesActivas() {
        return ResponseEntity.ok(config.sedesActivas());
    }

    @GetMapping("/sedes")
    public ResponseEntity<List<Sede>> listarSedes() {
        return ResponseEntity.ok(config.listarSedes());
    }

    @PostMapping("/sedes")
    public ResponseEntity<Sede> crearSede(@RequestBody Map<String, Object> body, Authentication auth, HttpServletRequest request) {
        permisos.exigirSuperAdmin(auth);
        return ResponseEntity.status(HttpStatus.CREATED).body(config.guardarSede(null, texto(body, "nombre"),
                texto(body, "descripcion"), booleano(body, "activo"), auth.getName(), ip(request)));
    }

    @PutMapping("/sedes/{id}")
    public ResponseEntity<Sede> editarSede(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication auth,
                                           HttpServletRequest request) {
        permisos.exigirSuperAdmin(auth);
        return ResponseEntity.ok(config.guardarSede(id, texto(body, "nombre"), texto(body, "descripcion"),
                booleano(body, "activo"), auth.getName(), ip(request)));
    }

    @DeleteMapping("/sedes/{id}")
    public ResponseEntity<Map<String, String>> eliminarSede(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigirSuperAdmin(auth);
        config.eliminarSede(id, auth.getName(), ip(request));
        return ResponseEntity.ok(Map.of("message", "Sede eliminada."));
    }

    // ------------------------------------------------------------------ Cargos
    @GetMapping("/cargos")
    public ResponseEntity<List<Cargo>> listarCargos() {
        return ResponseEntity.ok(config.listarCargos());
    }

    @PostMapping("/cargos")
    public ResponseEntity<Cargo> crearCargo(@RequestBody Map<String, Object> body, Authentication auth, HttpServletRequest request) {
        permisos.exigirSuperAdmin(auth);
        return ResponseEntity.status(HttpStatus.CREATED).body(config.guardarCargo(null, texto(body, "nombre"),
                texto(body, "descripcion"), booleano(body, "activo"), auth.getName(), ip(request)));
    }

    @PutMapping("/cargos/{id}")
    public ResponseEntity<Cargo> editarCargo(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication auth,
                                             HttpServletRequest request) {
        permisos.exigirSuperAdmin(auth);
        return ResponseEntity.ok(config.guardarCargo(id, texto(body, "nombre"), texto(body, "descripcion"),
                booleano(body, "activo"), auth.getName(), ip(request)));
    }

    @DeleteMapping("/cargos/{id}")
    public ResponseEntity<Map<String, String>> eliminarCargo(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigirSuperAdmin(auth);
        config.eliminarCargo(id, auth.getName(), ip(request));
        return ResponseEntity.ok(Map.of("message", "Cargo eliminado."));
    }

    // ------------------------------------------------------------------ Roles
    /** Catálogo de roles (para las listas al crear o editar usuarios). */
    @GetMapping("/roles")
    public ResponseEntity<List<Rol>> listarRoles() {
        return ResponseEntity.ok(permisos.listarRoles());
    }

    /** Body: { "nombre": "Auditor", "descripcion": "...", "copiarDe": "FUNCIONARIO_SIAU" (opcional) } */
    @PostMapping("/roles")
    public ResponseEntity<Rol> crearRol(@RequestBody Map<String, Object> body, Authentication auth, HttpServletRequest request) {
        permisos.exigirSuperAdmin(auth);
        return ResponseEntity.status(HttpStatus.CREATED).body(permisos.guardarRol(null, texto(body, "nombre"),
                texto(body, "descripcion"), booleano(body, "activo"), texto(body, "copiarDe"), auth.getName(), ip(request)));
    }

    @PutMapping("/roles/{id}")
    public ResponseEntity<Rol> editarRol(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication auth,
                                         HttpServletRequest request) {
        permisos.exigirSuperAdmin(auth);
        return ResponseEntity.ok(permisos.guardarRol(id, texto(body, "nombre"), texto(body, "descripcion"),
                booleano(body, "activo"), null, auth.getName(), ip(request)));
    }

    @DeleteMapping("/roles/{id}")
    public ResponseEntity<Map<String, String>> eliminarRol(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigirSuperAdmin(auth);
        permisos.eliminarRol(id, auth.getName(), ip(request));
        return ResponseEntity.ok(Map.of("message", "Rol eliminado."));
    }

    // ------------------------------------------------------------------ Permisos por rol
    @GetMapping("/permisos")
    public ResponseEntity<Map<String, Object>> matrizPermisos(Authentication auth) {
        permisos.exigirSuperAdmin(auth);
        return ResponseEntity.ok(permisos.matriz());
    }

    /** Body: { "rol": "FUNCIONARIO_SIAU", "permisos": ["VER_PQRSF", ...] } */
    @PutMapping("/permisos")
    public ResponseEntity<Map<String, Object>> guardarPermisos(@RequestBody Map<String, Object> body,
                                                               Authentication auth, HttpServletRequest request) {
        permisos.exigirSuperAdmin(auth);
        Object lista = body.get("permisos");
        List<String> codigos = lista instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of();
        List<String> antes = permisos.codigosDeRol(texto(body, "rol"));
        String rol = permisos.guardar(texto(body, "rol"), codigos);
        List<String> despues = permisos.codigosDeRol(rol);
        // Detalle: qué permisos se otorgaron y cuáles se quitaron, con su nombre legible
        java.util.function.Function<List<String>, String> nombres = l -> l.isEmpty() ? null : String.join(", ",
                l.stream().map(c -> { try { return co.clinicalhouse.pqrsf.security.Permiso.valueOf(c).getDescripcion(); }
                                      catch (IllegalArgumentException e) { return c; } }).toList());
        auditoria.registrar("SISTEMA", "PERMISOS-ROL", "CONFIGURACION_PERMISOS", auth.getName(), ip(request), null,
                new co.clinicalhouse.pqrsf.service.CambiosAuditoria()
                        .dato("rol", permisos.nombreDeRol(rol))
                        .cambio("Permisos otorgados", null, nombres.apply(despues.stream().filter(c -> !antes.contains(c)).toList()))
                        .cambio("Permisos quitados", nombres.apply(antes.stream().filter(c -> !despues.contains(c)).toList()), null)
                        .json());
        return ResponseEntity.ok(permisos.matriz());
    }

    // ------------------------------------------------------------------ utilidades
    private static String texto(Map<String, Object> body, String campo) {
        Object v = body.get(campo);
        return v == null ? null : v.toString();
    }

    private static Boolean booleano(Map<String, Object> body, String campo) {
        Object v = body.get(campo);
        return v == null ? null : Boolean.valueOf(v.toString());
    }

    private static Long aLong(Object v, String campo) {
        try {
            return v == null ? null : Math.round(Double.parseDouble(v.toString()));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Valor numérico inválido para " + campo + ".");
        }
    }

    private static String ip(HttpServletRequest request) {
        String xf = request.getHeader("X-Forwarded-For");
        return xf != null && !xf.isEmpty() ? xf.split(",")[0].trim() : request.getRemoteAddr();
    }
}
