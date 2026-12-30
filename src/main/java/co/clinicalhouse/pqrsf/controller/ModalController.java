package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.util.IpOrigen;
import co.clinicalhouse.pqrsf.dto.ModalResponseDTO;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.service.ModalService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * Módulo de modales de los formularios públicos.
 *  - GET /api/modales/publico/{formulario}: público, devuelve el modal habilitado (o 204 si no hay).
 *  - El resto exige sesión y un permiso por acción (grupo Modales); cada cambio queda en la auditoría.
 */
@RestController
@RequestMapping("/api/modales")
public class ModalController {

    private final ModalService service;
    private final PermisoService permisos;
    private final co.clinicalhouse.pqrsf.security.AlcanceSedes sedes;

    public ModalController(ModalService service, PermisoService permisos, co.clinicalhouse.pqrsf.security.AlcanceSedes sedes) {
        this.sedes = sedes;
        this.service = service;
        this.permisos = permisos;
    }

    @GetMapping("/publico/{formulario}")
    public ResponseEntity<Map<String, Object>> publico(@PathVariable String formulario, @RequestParam(required = false) String sede) {
        return service.publicoDe(formulario, sede)
                .map(m -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(m))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping
    public ResponseEntity<List<ModalResponseDTO>> listar(Authentication auth) {
        permisos.exigir(auth, Permiso.VER_MODALES);
        return ResponseEntity.ok(service.listar(sedes.de(auth, Permiso.VER_MODALES)));
    }

    @GetMapping("/{id}/imagen")
    public ResponseEntity<Map<String, String>> imagen(@PathVariable Long id, Authentication auth) {
        permisos.exigir(auth, Permiso.VER_MODALES);
        sedes.exigir(auth, Permiso.VER_MODALES, service.sedeDe(id));
        return ResponseEntity.ok(Map.of("imagen", service.imagen(id)));
    }

    @PostMapping(consumes = "multipart/form-data")
    public ResponseEntity<ModalResponseDTO> crear(
            @RequestParam("archivo") MultipartFile archivo,
            @RequestParam("titulo") String titulo,
            @RequestParam("formulario") String formulario,
            @RequestParam(value = "sede", required = false) String sede,
            @RequestParam(value = "anchoPorcentaje", required = false) Integer anchoPorcentaje,
            @RequestParam(value = "activo", defaultValue = "false") boolean activo,
            Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.CREAR_MODALES);
        sedes.exigirTodas(auth, Permiso.CREAR_MODALES, enSede(sede));
        if (activo) { // subirlo ya habilitado es también habilitarlo
            permisos.exigir(auth, Permiso.ACTIVAR_MODALES);
            sedes.exigirTodas(auth, Permiso.ACTIVAR_MODALES, enSede(sede));
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(service.crear(archivo, titulo, formulario, sede, anchoPorcentaje,
                activo, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ModalResponseDTO> editar(@PathVariable Long id, @RequestBody Map<String, Object> body,
                                                   Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.EDITAR_MODALES);
        String sede = (String) body.get("sede");
        sedes.exigirTodas(auth, Permiso.EDITAR_MODALES, enSede(service.sedeDe(id)));
        sedes.exigirTodas(auth, Permiso.EDITAR_MODALES, enSede(sede));
        Object ancho = body.get("anchoPorcentaje");
        return ResponseEntity.ok(service.editar(id, (String) body.get("titulo"), (String) body.get("formulario"), sede,
                ancho instanceof Number n ? n.intValue() : null,
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")));
    }

    @PutMapping("/{id}/estado")
    public ResponseEntity<ModalResponseDTO> estado(@PathVariable Long id, @RequestBody Map<String, Object> body,
                                                   Authentication auth, HttpServletRequest request) {
        boolean activo = Boolean.TRUE.equals(body.get("activo"));
        Permiso accion = activo ? Permiso.ACTIVAR_MODALES : Permiso.DESACTIVAR_MODALES;
        permisos.exigir(auth, accion);
        sedes.exigirTodas(auth, accion, enSede(service.sedeDe(id)));
        return ResponseEntity.ok(service.cambiarEstado(id, activo, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")));
    }

    /** Vacía si el modal es general: ese aplica en todas las sedes. */
    private static List<String> enSede(String sede) {
        return sede == null || sede.isBlank() ? List.of() : List.of(sede);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> eliminar(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.ELIMINAR_MODALES);
        sedes.exigirTodas(auth, Permiso.ELIMINAR_MODALES, enSede(service.sedeDe(id)));
        service.eliminar(id, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(Map.of("eliminado", id));
    }
}
