package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.util.IpOrigen;
import co.clinicalhouse.pqrsf.model.Area;
import co.clinicalhouse.pqrsf.sla.Jornada;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Set;
import co.clinicalhouse.pqrsf.model.Sede;
import co.clinicalhouse.pqrsf.model.Cargo;
import co.clinicalhouse.pqrsf.model.Rol;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.service.AlertasSemaforoService;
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
 *  - Tiempos de respuesta: lectura para todos; edición con el permiso EDITAR_TIEMPOS.
 *  - Lo demás: leer los catálogos está abierto a los funcionarios (llenan las listas); cada cambio pide su permiso,
 *    y los de áreas y sedes solo alcanzan a las sedes del usuario si no son «en todas».
 */
@RestController
@RequestMapping("/api/config")
public class ConfiguracionController {

    private final ConfiguracionService config;
    private final PermisoService permisos;
    private final AuditoriaService auditoria;
    private final AlertasSemaforoService alertas;
    private final co.clinicalhouse.pqrsf.security.AlcanceSedes alcance;
    private final co.clinicalhouse.pqrsf.service.ConsecutivoService consecutivos;

    public ConfiguracionController(ConfiguracionService config, PermisoService permisos, AuditoriaService auditoria,
                                   AlertasSemaforoService alertas, co.clinicalhouse.pqrsf.service.ConsecutivoService consecutivos,
                                   co.clinicalhouse.pqrsf.security.AlcanceSedes alcance) {
        this.alcance = alcance;
        this.consecutivos = consecutivos;
        this.alertas = alertas;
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
        permisos.exigir(auth, Permiso.EDITAR_TIEMPOS);
        Map<String, Long> plazos = new LinkedHashMap<>();
        Object raw = body.get("plazosHoras");
        if (raw instanceof Map<?, ?> m) {
            m.forEach((k, v) -> plazos.put(String.valueOf(k), aLong(v, "plazo de " + k)));
        }
        Long umbral = body.get("umbralAlertaPorcentaje") == null ? null : aLong(body.get("umbralAlertaPorcentaje"), "umbral de alerta");
        Map<String, Boolean> laborales = new LinkedHashMap<>();
        if (body.get("laborales") instanceof Map<?, ?> m) {
            m.forEach((k, v) -> laborales.put(String.valueOf(k), Boolean.TRUE.equals(v)));
        }
        return ResponseEntity.ok(config.guardarSla(plazos, umbral, laborales, jornada(body.get("jornada")), auth.getName(), IpOrigen.de(request)));
    }

    /** { dias: [1..7], tramos: [{ inicio: "08:00", fin: "12:00" }, { inicio: "14:00", fin: "18:00" }] }; null si no viene. */
    private static Jornada jornada(Object raw) {
        if (!(raw instanceof Map<?, ?> m)) return null;
        Set<DayOfWeek> dias = EnumSet.noneOf(DayOfWeek.class);
        List<LocalTime[]> horas = new ArrayList<>();
        try {
            if (m.get("dias") instanceof List<?> l) l.forEach(d -> dias.add(DayOfWeek.of(((Number) d).intValue())));
            for (Object t : (List<?>) m.get("tramos")) {
                Map<?, ?> tramo = (Map<?, ?>) t;
                horas.add(new LocalTime[]{hora(tramo.get("inicio")), hora(tramo.get("fin"))});
            }
        } catch (DateTimeException | ClassCastException | NullPointerException e) {
            throw new IllegalArgumentException("El horario laboral no es válido.");
        }
        return new Jornada(dias, horas.stream().map(h -> new Jornada.Tramo(h[0], h[1])).toList());
    }

    private static LocalTime hora(Object valor) {
        return LocalTime.parse(String.valueOf(valor)).withSecond(0).withNano(0);
    }

    // ------------------------------------------------------------------ Alertas del semáforo
    @GetMapping("/alertas")
    public ResponseEntity<Map<String, Object>> estadoAlertas(Authentication auth) {
        permisos.exigir(auth, Permiso.VER_ALERTAS);
        return ResponseEntity.ok(alertas.estado());
    }

    /** Envía los correos de ejemplo al correo indicado, para ver cómo llegan. No toca ninguna PQRSF. */
    @PostMapping("/alertas/prueba")
    public ResponseEntity<Map<String, String>> probarAlertas(@RequestBody Map<String, Object> body, Authentication auth) {
        permisos.exigir(auth, Permiso.PROBAR_ALERTAS);
        String correo = texto(body, "correo") == null ? "" : texto(body, "correo").trim().toLowerCase();
        if (!correo.matches("^[^@\\s,;]+@[^@\\s,;]+\\.[a-z]{2,}$")) throw new IllegalArgumentException("Escriba un correo válido.");
        int enviados = alertas.enviarPrueba(correo);
        if (enviados < AlertasSemaforoService.CORREOS_PRUEBA) {
            throw new IllegalArgumentException("Solo salieron " + enviados + " de " + AlertasSemaforoService.CORREOS_PRUEBA
                    + " correos. Revise la configuración del correo del sistema.");
        }
        return ResponseEntity.ok(Map.of("message", "Se enviaron " + enviados + " correos de prueba a " + correo + "."));
    }

    // ------------------------------------------------------------------ Áreas
    @GetMapping("/areas")
    public ResponseEntity<List<Area>> listarAreas() {
        return ResponseEntity.ok(config.listarAreas());
    }

    @PostMapping("/areas")
    public ResponseEntity<Area> crearArea(@RequestBody Map<String, Object> body, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.CREAR_AREAS);
        alcance.exigirTodas(auth, Permiso.CREAR_AREAS, lista(body, "sedes"));
        return ResponseEntity.status(HttpStatus.CREATED).body(config.guardarArea(null, texto(body, "nombre"),
                texto(body, "descripcion"), booleano(body, "activo"), lista(body, "sedes"), ids(body, "jefes"), auth.getName(), IpOrigen.de(request)));
    }

    @PutMapping("/areas/{id}")
    public ResponseEntity<Area> editarArea(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication auth,
                                           HttpServletRequest request) {
        permisos.exigir(auth, Permiso.EDITAR_AREAS);
        alcance.exigirTodas(auth, Permiso.EDITAR_AREAS, config.sedesDeArea(id));
        if (lista(body, "sedes") != null) alcance.exigirTodas(auth, Permiso.EDITAR_AREAS, lista(body, "sedes"));
        return ResponseEntity.ok(config.guardarArea(id, texto(body, "nombre"), texto(body, "descripcion"),
                null, lista(body, "sedes"), ids(body, "jefes"), auth.getName(), IpOrigen.de(request)));
    }

    /** Activa o desactiva sin cambiar lo demás. Body: { "activo": true }. */
    @PutMapping("/areas/{id}/estado")
    public ResponseEntity<Area> estadoArea(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication auth,
                                            HttpServletRequest request) {
        Permiso accion = activo(body) ? Permiso.ACTIVAR_AREAS : Permiso.DESACTIVAR_AREAS;
        permisos.exigir(auth, accion);
        alcance.exigirTodas(auth, accion, config.sedesDeArea(id));
        return ResponseEntity.ok(config.cambiarEstadoArea(id, activo(body), auth.getName(), IpOrigen.de(request)));
    }

    @DeleteMapping("/areas/{id}")
    public ResponseEntity<Map<String, String>> eliminarArea(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.ELIMINAR_AREAS);
        alcance.exigirTodas(auth, Permiso.ELIMINAR_AREAS, config.sedesDeArea(id));
        config.eliminarArea(id, auth.getName(), IpOrigen.de(request));
        return ResponseEntity.ok(Map.of("message", "Área eliminada."));
    }

    // ------------------------------------------------------------------ Sedes
    /** Pública: nombres de las sedes activas, para la lista de los formularios. */
    @GetMapping("/sedes/activas")
    public ResponseEntity<List<String>> sedesActivas() {
        return ResponseEntity.ok(config.sedesActivas());
    }

    // ------------------------------------------------------------------ Consecutivos
    @GetMapping("/consecutivos")
    public ResponseEntity<List<co.clinicalhouse.pqrsf.service.ConsecutivoService.Serie>> listarConsecutivos(Authentication auth) {
        permisos.exigir(auth, Permiso.VER_CONSECUTIVOS);
        return ResponseEntity.ok(consecutivos.listar());
    }

    @PostMapping("/consecutivos")
    public ResponseEntity<co.clinicalhouse.pqrsf.service.ConsecutivoService.Serie> crearConsecutivo(
            @RequestBody Map<String, Object> body, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.CREAR_CONSECUTIVOS);
        return ResponseEntity.status(HttpStatus.CREATED).body(consecutivos.crear(texto(body, "modulo"), texto(body, "prefijo"),
                Boolean.TRUE.equals(booleano(body, "activo")), auth.getName(), IpOrigen.de(request)));
    }

    /** Los que se pueden elegir al radicar manualmente. Cualquier funcionario con sesión. */
    @GetMapping("/consecutivos/activos")
    public ResponseEntity<List<co.clinicalhouse.pqrsf.service.ConsecutivoService.Serie>> consecutivosActivos() {
        return ResponseEntity.ok(consecutivos.listar().stream().filter(s -> s.activo()).toList());
    }

    /** El que usan los formularios web y el correo en ese módulo. */
    @PutMapping("/consecutivos/{base}/principal")
    public ResponseEntity<co.clinicalhouse.pqrsf.service.ConsecutivoService.Serie> consecutivoPrincipal(
            @PathVariable String base, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.PRINCIPAL_CONSECUTIVOS);
        return ResponseEntity.ok(consecutivos.hacerPrincipal(base, auth.getName(), IpOrigen.de(request)));
    }

    /** Activa o desactiva. No cambia los demás. */
    @PutMapping("/consecutivos/{base}/estado")
    public ResponseEntity<co.clinicalhouse.pqrsf.service.ConsecutivoService.Serie> estadoConsecutivo(
            @PathVariable String base, @RequestBody Map<String, Object> body, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, activo(body) ? Permiso.ACTIVAR_CONSECUTIVOS : Permiso.DESACTIVAR_CONSECUTIVOS);
        return ResponseEntity.ok(consecutivos.cambiarEstado(base, activo(body), auth.getName(), IpOrigen.de(request)));
    }

    @DeleteMapping("/consecutivos/{base}")
    public ResponseEntity<Map<String, String>> eliminarConsecutivo(@PathVariable String base, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.ELIMINAR_CONSECUTIVOS);
        consecutivos.eliminar(base, auth.getName(), IpOrigen.de(request));
        return ResponseEntity.ok(Map.of("message", "Consecutivo eliminado."));
    }

    @PutMapping("/consecutivos/{base}")
    public ResponseEntity<co.clinicalhouse.pqrsf.service.ConsecutivoService.Serie> guardarConsecutivo(
            @PathVariable String base, @RequestBody Map<String, Object> body, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.EDITAR_CONSECUTIVOS);
        return ResponseEntity.ok(consecutivos.guardar(base, texto(body, "prefijo"), auth.getName(), IpOrigen.de(request)));
    }

    @GetMapping("/sedes")
    public ResponseEntity<List<Sede>> listarSedes() {
        return ResponseEntity.ok(config.listarSedes());
    }

    @PostMapping("/sedes")
    public ResponseEntity<Sede> crearSede(@RequestBody Map<String, Object> body, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.CREAR_SEDES);
        return ResponseEntity.status(HttpStatus.CREATED).body(config.guardarSede(null, texto(body, "nombre"),
                texto(body, "descripcion"), booleano(body, "activo"), auth.getName(), IpOrigen.de(request)));
    }

    @PutMapping("/sedes/{id}")
    public ResponseEntity<Sede> editarSede(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication auth,
                                           HttpServletRequest request) {
        permisos.exigir(auth, Permiso.EDITAR_SEDES);
        alcance.exigirTodas(auth, Permiso.EDITAR_SEDES, config.nombreDeSede(id));
        return ResponseEntity.ok(config.guardarSede(id, texto(body, "nombre"), texto(body, "descripcion"),
                null, auth.getName(), IpOrigen.de(request)));
    }

    /** Activa o desactiva sin cambiar lo demás. Body: { "activo": true }. */
    @PutMapping("/sedes/{id}/estado")
    public ResponseEntity<Sede> estadoSede(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication auth,
                                            HttpServletRequest request) {
        Permiso accion = activo(body) ? Permiso.ACTIVAR_SEDES : Permiso.DESACTIVAR_SEDES;
        permisos.exigir(auth, accion);
        alcance.exigirTodas(auth, accion, config.nombreDeSede(id));
        return ResponseEntity.ok(config.cambiarEstadoSede(id, activo(body), auth.getName(), IpOrigen.de(request)));
    }

    @DeleteMapping("/sedes/{id}")
    public ResponseEntity<Map<String, String>> eliminarSede(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.ELIMINAR_SEDES);
        alcance.exigirTodas(auth, Permiso.ELIMINAR_SEDES, config.nombreDeSede(id));
        config.eliminarSede(id, auth.getName(), IpOrigen.de(request));
        return ResponseEntity.ok(Map.of("message", "Sede eliminada."));
    }

    // ------------------------------------------------------------------ Cargos
    @GetMapping("/cargos")
    public ResponseEntity<List<Cargo>> listarCargos() {
        return ResponseEntity.ok(config.listarCargos());
    }

    @PostMapping("/cargos")
    public ResponseEntity<Cargo> crearCargo(@RequestBody Map<String, Object> body, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.CREAR_CARGOS);
        return ResponseEntity.status(HttpStatus.CREATED).body(config.guardarCargo(null, texto(body, "nombre"),
                texto(body, "descripcion"), booleano(body, "activo"), auth.getName(), IpOrigen.de(request)));
    }

    @PutMapping("/cargos/{id}")
    public ResponseEntity<Cargo> editarCargo(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication auth,
                                             HttpServletRequest request) {
        permisos.exigir(auth, Permiso.EDITAR_CARGOS);
        return ResponseEntity.ok(config.guardarCargo(id, texto(body, "nombre"), texto(body, "descripcion"),
                null, auth.getName(), IpOrigen.de(request)));
    }

    /** Activa o desactiva sin cambiar lo demás. Body: { "activo": true }. */
    @PutMapping("/cargos/{id}/estado")
    public ResponseEntity<Cargo> estadoCargo(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication auth,
                                            HttpServletRequest request) {
        permisos.exigir(auth, activo(body) ? Permiso.ACTIVAR_CARGOS : Permiso.DESACTIVAR_CARGOS);
        return ResponseEntity.ok(config.cambiarEstadoCargo(id, activo(body), auth.getName(), IpOrigen.de(request)));
    }

    @DeleteMapping("/cargos/{id}")
    public ResponseEntity<Map<String, String>> eliminarCargo(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.ELIMINAR_CARGOS);
        config.eliminarCargo(id, auth.getName(), IpOrigen.de(request));
        return ResponseEntity.ok(Map.of("message", "Cargo eliminado."));
    }

    // ------------------------------------------------------------------ Tipos de tutela y de ente de control
    @org.springframework.beans.factory.annotation.Autowired
    private co.clinicalhouse.pqrsf.service.TipoTutelaService tiposTutela;

    @GetMapping("/tipos_tutela")
    public ResponseEntity<List<co.clinicalhouse.pqrsf.model.TipoTutela>> listarTiposTutela(Authentication auth) {
        permisos.exigir(auth, Permiso.VER_TIPOS_TUTELA);
        return ResponseEntity.ok(tiposTutela.listar());
    }

    @PostMapping("/tipos_tutela")
    public ResponseEntity<co.clinicalhouse.pqrsf.model.TipoTutela> crearTipoTutela(@RequestBody Map<String, Object> body, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.CREAR_TIPOS_TUTELA);
        return ResponseEntity.status(HttpStatus.CREATED).body(guardarTipoTutela(null, body, auth, request));
    }

    @PutMapping("/tipos_tutela/{id}")
    public ResponseEntity<co.clinicalhouse.pqrsf.model.TipoTutela> editarTipoTutela(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication auth,
                                                                                    HttpServletRequest request) {
        permisos.exigir(auth, Permiso.EDITAR_TIPOS_TUTELA);
        return ResponseEntity.ok(guardarTipoTutela(id, body, auth, request));
    }

    private co.clinicalhouse.pqrsf.model.TipoTutela guardarTipoTutela(Long id, Map<String, Object> body, Authentication auth, HttpServletRequest request) {
        return tiposTutela.guardar(id, texto(body, "nombre"), texto(body, "clase"), texto(body, "descripcion"), texto(body, "palabras"),
                numero(body, "plazo", "El término"), texto(body, "unidad"), numero(body, "orden", "El orden"), auth.getName(), IpOrigen.de(request));
    }

    private static Long numero(Map<String, Object> body, String campo, String nombre) {
        String v = texto(body, campo);
        if (v == null || v.isBlank()) return null;
        if (!v.trim().matches("\\d{1,6}")) throw new IllegalArgumentException(nombre + " debe ser un número entero.");
        return Long.valueOf(v.trim());
    }

    /** Activa o desactiva sin cambiar lo demás. Body: { "activo": true }. */
    @PutMapping("/tipos_tutela/{id}/estado")
    public ResponseEntity<co.clinicalhouse.pqrsf.model.TipoTutela> estadoTipoTutela(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication auth,
                                                                                    HttpServletRequest request) {
        permisos.exigir(auth, activo(body) ? Permiso.ACTIVAR_TIPOS_TUTELA : Permiso.DESACTIVAR_TIPOS_TUTELA);
        return ResponseEntity.ok(tiposTutela.cambiarEstado(id, activo(body), auth.getName(), IpOrigen.de(request)));
    }

    @DeleteMapping("/tipos_tutela/{id}")
    public ResponseEntity<Map<String, String>> eliminarTipoTutela(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.ELIMINAR_TIPOS_TUTELA);
        tiposTutela.eliminar(id, auth.getName(), IpOrigen.de(request));
        return ResponseEntity.ok(Map.of("message", "Tipo eliminado."));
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
        permisos.exigir(auth, Permiso.CREAR_ROLES);
        if (texto(body, "copiarDe") != null && !texto(body, "copiarDe").isBlank()) permisos.exigirRolAlcanzable(auth, texto(body, "copiarDe"));
        return ResponseEntity.status(HttpStatus.CREATED).body(permisos.guardarRol(null, texto(body, "nombre"),
                texto(body, "descripcion"), booleano(body, "activo"), texto(body, "copiarDe"), auth.getName(), IpOrigen.de(request)));
    }

    @PutMapping("/roles/{id}")
    public ResponseEntity<Rol> editarRol(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication auth,
                                         HttpServletRequest request) {
        permisos.exigir(auth, Permiso.EDITAR_ROLES);
        permisos.exigirRolAlcanzable(auth, id);
        return ResponseEntity.ok(permisos.guardarRol(id, texto(body, "nombre"), texto(body, "descripcion"),
                null, null, auth.getName(), IpOrigen.de(request)));
    }

    /** Activa o desactiva sin cambiar lo demás. Body: { "activo": true }. */
    @PutMapping("/roles/{id}/estado")
    public ResponseEntity<Rol> estadoRol(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication auth,
                                            HttpServletRequest request) {
        permisos.exigir(auth, activo(body) ? Permiso.ACTIVAR_ROLES : Permiso.DESACTIVAR_ROLES);
        permisos.exigirRolAlcanzable(auth, id);
        return ResponseEntity.ok(permisos.cambiarEstadoRol(id, activo(body), auth.getName(), IpOrigen.de(request)));
    }

    @DeleteMapping("/roles/{id}")
    public ResponseEntity<Map<String, String>> eliminarRol(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.ELIMINAR_ROLES);
        permisos.exigirRolAlcanzable(auth, id);
        permisos.eliminarRol(id, auth.getName(), IpOrigen.de(request));
        return ResponseEntity.ok(Map.of("message", "Rol eliminado."));
    }

    // ------------------------------------------------------------------ Permisos por rol
    @GetMapping("/permisos")
    public ResponseEntity<Map<String, Object>> matrizPermisos(Authentication auth) {
        permisos.exigir(auth, Permiso.VER_PERMISOS);
        return ResponseEntity.ok(permisos.matriz());
    }

    /** Body: { "rol": "FUNCIONARIO_SIAU", "permisos": ["LISTAR_PQRSF", ...] } */
    @PutMapping("/permisos")
    public ResponseEntity<Map<String, Object>> guardarPermisos(@RequestBody Map<String, Object> body,
                                                               Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.EDITAR_PERMISOS);
        Object lista = body.get("permisos");
        List<String> codigos = lista instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of();
        permisos.exigirCambiosPropios(auth, texto(body, "rol"), codigos);
        List<String> antes = permisos.codigosDeRol(texto(body, "rol"));
        String rol = permisos.guardar(texto(body, "rol"), codigos);
        List<String> despues = permisos.codigosDeRol(rol);
        // Detalle: qué permisos se otorgaron y cuáles se quitaron, con su nombre legible
        java.util.function.Function<List<String>, String> nombres = l -> l.isEmpty() ? null : String.join(", ",
                l.stream().map(c -> {
                    boolean todas = c.endsWith(Permiso.TODAS);
                    Permiso p = Permiso.valueOf(todas ? c.substring(0, c.length() - Permiso.TODAS.length()) : c);
                    return p.getGrupo() + ": " + p.getDescripcion() + (todas ? " (en todas las sedes)" : "");
                }).toList());
        auditoria.registrar("SISTEMA", "PERMISOS-ROL", "CONFIGURACION_PERMISOS", auth.getName(), IpOrigen.de(request), null,
                new co.clinicalhouse.pqrsf.service.CambiosAuditoria()
                        .dato("rol", permisos.nombreDeRol(rol))
                        .cambio("Permisos otorgados", null, nombres.apply(despues.stream().filter(c -> !antes.contains(c)).toList()))
                        .cambio("Permisos quitados", nombres.apply(antes.stream().filter(c -> !despues.contains(c)).toList()), null)
                        .json());
        return ResponseEntity.ok(permisos.matriz());
    }

    // ------------------------------------------------------------------ utilidades
    private static boolean activo(Map<String, Object> body) {
        Boolean activo = booleano(body, "activo");
        if (activo == null) throw new IllegalArgumentException("Indique si se activa o se desactiva.");
        return activo;
    }

    private static String texto(Map<String, Object> body, String campo) {
        Object v = body.get(campo);
        return v == null ? null : v.toString();
    }

    /** Lista de textos; null si el campo no viene. */
    private static List<String> lista(Map<String, Object> body, String campo) {
        return body.get(campo) instanceof List<?> l ? l.stream().filter(java.util.Objects::nonNull).map(Object::toString).toList() : null;
    }

    /** Lista de identificadores; null si el campo no viene. */
    private static List<Long> ids(Map<String, Object> body, String campo) {
        List<String> valores = lista(body, campo);
        return valores == null ? null : valores.stream().map(v -> aLong(v, campo)).toList();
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
}
