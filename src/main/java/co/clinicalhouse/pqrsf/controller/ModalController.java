package co.clinicalhouse.pqrsf.controller;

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
 *  - El resto exige sesión y el permiso GESTIONAR_MODALES; cada cambio queda en la auditoría.
 */
@RestController
@RequestMapping("/api/modales")
public class ModalController {

    private final ModalService service;
    private final PermisoService permisos;

    public ModalController(ModalService service, PermisoService permisos) {
        this.service = service;
        this.permisos = permisos;
    }

    @GetMapping("/publico/{formulario}")
    public ResponseEntity<Map<String, Object>> publico(@PathVariable String formulario) {
        return service.publicoDe(formulario)
                .map(m -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(m))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping
    public ResponseEntity<List<ModalResponseDTO>> listar(Authentication auth) {
        permisos.exigir(auth, Permiso.GESTIONAR_MODALES);
        return ResponseEntity.ok(service.listar());
    }

    @GetMapping("/{id}/imagen")
    public ResponseEntity<Map<String, String>> imagen(@PathVariable Long id, Authentication auth) {
        permisos.exigir(auth, Permiso.GESTIONAR_MODALES);
        return ResponseEntity.ok(Map.of("imagen", service.imagen(id)));
    }

    @PostMapping(consumes = "multipart/form-data")
    public ResponseEntity<ModalResponseDTO> crear(
            @RequestParam("archivo") MultipartFile archivo,
            @RequestParam("titulo") String titulo,
            @RequestParam("formulario") String formulario,
            @RequestParam(value = "anchoPorcentaje", required = false) Integer anchoPorcentaje,
            @RequestParam(value = "activo", defaultValue = "false") boolean activo,
            Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.GESTIONAR_MODALES);
        return ResponseEntity.status(HttpStatus.CREATED).body(service.crear(archivo, titulo, formulario, anchoPorcentaje,
                activo, auth.getName(), ip(request), request.getHeader("User-Agent")));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ModalResponseDTO> editar(@PathVariable Long id, @RequestBody Map<String, Object> body,
                                                   Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.GESTIONAR_MODALES);
        Object ancho = body.get("anchoPorcentaje");
        return ResponseEntity.ok(service.editar(id, (String) body.get("titulo"), (String) body.get("formulario"),
                ancho instanceof Number n ? n.intValue() : null,
                auth.getName(), ip(request), request.getHeader("User-Agent")));
    }

    @PutMapping("/{id}/estado")
    public ResponseEntity<ModalResponseDTO> estado(@PathVariable Long id, @RequestBody Map<String, Object> body,
                                                   Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.GESTIONAR_MODALES);
        boolean activo = Boolean.TRUE.equals(body.get("activo"));
        return ResponseEntity.ok(service.cambiarEstado(id, activo, auth.getName(), ip(request), request.getHeader("User-Agent")));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> eliminar(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.GESTIONAR_MODALES);
        service.eliminar(id, auth.getName(), ip(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(Map.of("eliminado", id));
    }

    private static String ip(HttpServletRequest request) {
        String xf = request.getHeader("X-Forwarded-For");
        return xf != null && !xf.isEmpty() ? xf.split(",")[0].trim() : request.getRemoteAddr();
    }
}
