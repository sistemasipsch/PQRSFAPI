package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.dto.ReintegroRequestDTO;
import co.clinicalhouse.pqrsf.dto.ReintegroResponseDTO;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.service.ReintegroService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Solicitudes de reintegro.
 * POST público (formulario /reintegros); el resto exige sesión y los permisos VER_REINTEGROS / GESTIONAR_REINTEGROS.
 */
@RestController
@RequestMapping("/api/reintegros")
public class ReintegroController {

    private final ReintegroService service;
    private final PermisoService permisos;

    private final co.clinicalhouse.pqrsf.security.AlcanceSedes sedes;

    public ReintegroController(ReintegroService service, PermisoService permisos,
                               co.clinicalhouse.pqrsf.security.AlcanceSedes sedes) {
        this.sedes = sedes;
        this.service = service;
        this.permisos = permisos;
    }

    /** Radicación pública. Cada documento soporte llega en su propio campo de archivo. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ReintegroResponseDTO> radicar(
            @Valid @ModelAttribute ReintegroRequestDTO dto,
            @RequestParam(value = "docCedula", required = false) MultipartFile cedula,
            @RequestParam(value = "docRut", required = false) MultipartFile rut,
            @RequestParam(value = "docSoportePago", required = false) MultipartFile soportePago,
            @RequestParam(value = "docPoder", required = false) MultipartFile poder,
            @RequestParam(value = "docCertificacionBancaria", required = false) MultipartFile certificacion,
            HttpServletRequest request) {

        Map<String, MultipartFile> docs = new LinkedHashMap<>();
        docs.put("CEDULA", cedula);
        docs.put("RUT", rut);
        docs.put("SOPORTE_PAGO", soportePago);
        docs.put("PODER", poder);
        docs.put("CERTIFICACION_BANCARIA", certificacion);

        ReintegroResponseDTO r = service.radicar(dto, docs, extraerIp(request), request.getHeader("User-Agent"));
        return ResponseEntity.status(HttpStatus.CREATED).body(r);
    }

    @GetMapping
    public ResponseEntity<Page<ReintegroResponseDTO>> listar(
            @RequestParam(required = false) String estado,
            @RequestParam(required = false) String responsable,
            @RequestParam(required = false) String sede,
            @RequestParam(required = false) String termino,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size,
            Authentication auth) {
        permisos.exigir(auth, Permiso.VER_REINTEGROS);
        return ResponseEntity.ok(service.listar(estado, responsable, sede, termino, page, size, sedes.de(auth)));
    }

    @GetMapping("/stats")
    public ResponseEntity<Map<String, Long>> estadisticas(Authentication auth) {
        permisos.exigir(auth, Permiso.VER_REINTEGROS);
        return ResponseEntity.ok(service.estadisticas(sedes.de(auth)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ReintegroResponseDTO> detalle(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.VER_REINTEGROS);
        sedes.exigir(auth, service.sedeDe(id));
        return ResponseEntity.ok(service.detalle(id, auth.getName(), extraerIp(request)));
    }

    @PutMapping("/{id}/estado")
    public ResponseEntity<ReintegroResponseDTO> cambiarEstado(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload,
            Authentication auth,
            HttpServletRequest request) {
        permisos.exigir(auth, Permiso.GESTIONAR_REINTEGROS);
        sedes.exigir(auth, service.sedeDe(id));
        return ResponseEntity.ok(service.cambiarEstado(id, payload.get("nuevoEstado"), payload.get("observacion"),
                auth.getName(), extraerIp(request), request.getHeader("User-Agent")));
    }

    @PutMapping("/{id}/responsable")
    public ResponseEntity<ReintegroResponseDTO> asignarResponsable(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload,
            Authentication auth,
            HttpServletRequest request) {
        permisos.exigir(auth, Permiso.GESTIONAR_REINTEGROS);
        sedes.exigir(auth, service.sedeDe(id));
        return ResponseEntity.ok(service.asignarResponsable(id, payload.get("responsable"),
                auth.getName(), extraerIp(request), request.getHeader("User-Agent")));
    }

    /** Asignar (o quitar) la sede del reintegro; solo a una sede que el usuario ve. */
    @PutMapping("/{id}/sede")
    public ResponseEntity<ReintegroResponseDTO> asignarSede(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload,
            Authentication auth,
            HttpServletRequest request) {
        permisos.exigir(auth, Permiso.GESTIONAR_REINTEGROS);
        sedes.exigir(auth, service.sedeDe(id));
        sedes.exigir(auth, payload.get("sede"));
        return ResponseEntity.ok(service.asignarSede(id, payload.get("sede"),
                auth.getName(), extraerIp(request), request.getHeader("User-Agent")));
    }

    private String extraerIp(HttpServletRequest request) {
        String xf = request.getHeader("X-Forwarded-For");
        if (xf != null && !xf.isEmpty()) return xf.split(",")[0].trim();
        return request.getRemoteAddr();
    }
}
