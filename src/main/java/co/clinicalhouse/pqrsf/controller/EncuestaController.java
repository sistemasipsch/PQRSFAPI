package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.dto.EncuestaRequestDTO;
import co.clinicalhouse.pqrsf.dto.EncuestaResponseDTO;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.service.EncuestaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Encuesta de satisfacción sobre la atención ambulatoria y domiciliaria.
 * POST público (formulario /satisfaccion); la consulta de resultados exige sesión y el permiso VER_ENCUESTAS.
 */
@RestController
@RequestMapping("/api/encuestas")
public class EncuestaController {

    private final EncuestaService service;
    private final PermisoService permisos;

    private final co.clinicalhouse.pqrsf.security.AlcanceSedes sedes;

    public EncuestaController(EncuestaService service, PermisoService permisos,
                              co.clinicalhouse.pqrsf.security.AlcanceSedes sedes) {
        this.sedes = sedes;
        this.service = service;
        this.permisos = permisos;
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> registrar(@Valid @RequestBody EncuestaRequestDTO dto, HttpServletRequest request) {
        EncuestaResponseDTO e = service.registrar(dto, extraerIp(request), request.getHeader("User-Agent"));
        // Al ciudadano solo se le confirma el registro (no se devuelven sus datos)
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", e.id(), "fechaRegistro", e.fechaRegistro()));
    }

    @GetMapping
    public ResponseEntity<Page<EncuestaResponseDTO>> listar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) String sede,
            @RequestParam(required = false) String servicio,
            @RequestParam(required = false) String termino,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size,
            Authentication auth) {
        permisos.exigir(auth, Permiso.VER_ENCUESTAS);
        return ResponseEntity.ok(service.listar(desde, hasta, sede, servicio, termino, page, size, sedes.de(auth)));
    }

    @GetMapping("/resumen")
    public ResponseEntity<Map<String, Object>> resumen(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) String sede,
            @RequestParam(required = false) String servicio,
            Authentication auth) {
        permisos.exigir(auth, Permiso.VER_ENCUESTAS);
        return ResponseEntity.ok(service.resumen(desde, hasta, sede, servicio, sedes.de(auth)));
    }

    /** Indicador del panel: encuestas nuevas desde la última vez que el usuario abrió el módulo. */
    @GetMapping("/notificaciones")
    public ResponseEntity<Map<String, Object>> notificaciones(Authentication auth) {
        permisos.exigir(auth, Permiso.VER_ENCUESTAS);
        return ResponseEntity.ok(service.notificaciones(auth.getName(), sedes.de(auth)));
    }

    /** El usuario abrió el módulo de encuestas: las recibidas hasta ahora quedan vistas. */
    @PostMapping("/notificaciones/vistas")
    public ResponseEntity<Map<String, Object>> marcarVistas(Authentication auth) {
        permisos.exigir(auth, Permiso.VER_ENCUESTAS);
        return ResponseEntity.ok(service.marcarVistas(auth.getName(), sedes.de(auth)));
    }

    @GetMapping("/exportar")
    public ResponseEntity<List<EncuestaResponseDTO>> exportar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) String sede,
            @RequestParam(required = false) String servicio,
            Authentication auth) {
        permisos.exigir(auth, Permiso.VER_ENCUESTAS);
        return ResponseEntity.ok(service.exportar(desde, hasta, sede, servicio, sedes.de(auth)));
    }

    private String extraerIp(HttpServletRequest request) {
        String xf = request.getHeader("X-Forwarded-For");
        if (xf != null && !xf.isEmpty()) return xf.split(",")[0].trim();
        return request.getRemoteAddr();
    }
}
