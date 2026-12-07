package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.dto.DashboardStatsDTO;
import co.clinicalhouse.pqrsf.dto.PqrsfRequestDTO;
import co.clinicalhouse.pqrsf.dto.PqrsfResponseDTO;
import co.clinicalhouse.pqrsf.dto.PqrsfStatusChangeDTO;
import co.clinicalhouse.pqrsf.dto.ReporteSiauDTO;
import co.clinicalhouse.pqrsf.dto.RespuestaCorreoDTO;
import co.clinicalhouse.pqrsf.security.AlcanceSedes;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.service.PqrsfService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/pqrsf")
public class PqrsfController {

    private final PqrsfService pqrsfService;
    private final PermisoService permisos;
    private final AlcanceSedes sedes;

    @Autowired
    public PqrsfController(PqrsfService pqrsfService, PermisoService permisos, AlcanceSedes sedes) {
        this.pqrsfService = pqrsfService;
        this.permisos = permisos;
        this.sedes = sedes;
    }

    /**
     * Radicar nueva solicitud PQRSF (Formulario Público).
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PqrsfResponseDTO> radicar(
            @Valid @ModelAttribute PqrsfRequestDTO requestDTO,
            @RequestParam(value = "archivos", required = false) List<MultipartFile> archivos,
            HttpServletRequest request) {

        String ipOrigen = extraerIp(request);
        String userAgent = request.getHeader("User-Agent");

        PqrsfResponseDTO response = pqrsfService.radicar(requestDTO, archivos, ipOrigen, userAgent);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Listar radicados con filtros por estado, responsable o término de búsqueda (Panel Jefe SIAU).
     */
    @GetMapping
    public ResponseEntity<Page<PqrsfResponseDTO>> listar(
            @RequestParam(required = false) String estado,
            @RequestParam(required = false) String responsable,
            @RequestParam(required = false) String area,
            @RequestParam(required = false) String sede,
            @RequestParam(required = false) String termino,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size,
            Authentication auth) {

        permisos.exigir(auth, Permiso.VER_PQRSF);
        Pageable pageable = PageRequest.of(page, Math.min(Math.max(size, 1), 200));
        Page<PqrsfResponseDTO> resultado = pqrsfService.listar(estado, responsable, area, sede, termino, pageable, sedes.de(auth));
        return ResponseEntity.ok(resultado);
    }

    /**
     * Obtener estadísticas de radicación para tarjetas del dashboard.
     */
    @GetMapping("/stats")
    public ResponseEntity<DashboardStatsDTO> obtenerEstadisticas(Authentication auth) {
        return ResponseEntity.ok(pqrsfService.obtenerEstadisticas(sedes.de(auth)));
    }

    /**
     * Consulta por consecutivo (solo funcionarios con sesión: la respuesta contiene datos personales).
     */
    @GetMapping("/consulta/{consecutivo}")
    public ResponseEntity<PqrsfResponseDTO> consultarPorConsecutivo(@PathVariable String consecutivo, Authentication auth) {
        permisos.exigir(auth, Permiso.VER_PQRSF);
        PqrsfResponseDTO p = pqrsfService.obtenerPorConsecutivo(consecutivo);
        sedes.exigir(auth, p.getSede());
        return ResponseEntity.ok(p);
    }

    /**
     * Detalle de SLA de todas las solicitudes del periodo (exportación CSV desde Reportes).
     */
    @GetMapping("/exportar")
    public ResponseEntity<List<PqrsfResponseDTO>> exportar(
            @RequestParam(required = false) String fechaDesde,
            @RequestParam(required = false) String fechaHasta,
            Authentication auth) {
        permisos.exigir(auth, Permiso.EXPORTAR_REPORTES);
        return ResponseEntity.ok(pqrsfService.exportar(fechaDesde, fechaHasta, sedes.de(auth)));
    }

    /**
     * Detalle completo de una PQRSF por ID (Panel Jefe SIAU).
     */
    @GetMapping("/{id}")
    public ResponseEntity<PqrsfResponseDTO> obtenerPorId(
            @PathVariable Long id,
            Authentication auth,
            HttpServletRequest request) {

        permisos.exigir(auth, Permiso.VER_PQRSF);
        sedes.exigir(auth, pqrsfService.sedeDe(id));
        String usuario = auth != null ? auth.getName() : "JEFE_SIAU";
        return ResponseEntity.ok(pqrsfService.obtenerPorId(id, usuario, extraerIp(request)));
    }

    /**
     * Cambiar estado de una PQRSF y registrar traza y auditoría (Panel Jefe SIAU).
     * Una solicitud Solucionada ya no puede cambiar de estado.
     */
    @PutMapping("/{id}/estado")
    public ResponseEntity<PqrsfResponseDTO> cambiarEstado(
            @PathVariable Long id,
            @Valid @RequestBody PqrsfStatusChangeDTO dto,
            Authentication auth,
            HttpServletRequest request) {

        permisos.exigir(auth, Permiso.CAMBIAR_ESTADO);
        sedes.exigir(auth, pqrsfService.sedeDe(id));
        PqrsfResponseDTO actualizado = pqrsfService.cambiarEstado(id, dto, auth.getName(), extraerIp(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(actualizado);
    }

    /**
     * Asignar funcionario responsable de la PQRSF (Panel Jefe SIAU).
     */
    @PutMapping("/{id}/responsable")
    public ResponseEntity<PqrsfResponseDTO> asignarResponsable(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload,
            Authentication auth,
            HttpServletRequest request) {

        permisos.exigir(auth, Permiso.ASIGNAR_RESPONSABLE);
        sedes.exigir(auth, pqrsfService.sedeDe(id));
        String responsable = payload.get("responsable");
        String observacion = payload.getOrDefault("observacion", "");

        PqrsfResponseDTO actualizado = pqrsfService.asignarResponsable(id, responsable, observacion,
                auth.getName(), extraerIp(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(actualizado);
    }

    /**
     * Asignar el área / servicio involucrado (catálogo de Áreas).
     */
    @PutMapping("/{id}/area")
    public ResponseEntity<PqrsfResponseDTO> asignarArea(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload,
            Authentication auth,
            HttpServletRequest request) {

        permisos.exigir(auth, Permiso.ASIGNAR_RESPONSABLE);
        sedes.exigir(auth, pqrsfService.sedeDe(id));
        return ResponseEntity.ok(pqrsfService.asignarArea(id, payload.get("area"),
                auth.getName(), extraerIp(request), request.getHeader("User-Agent")));
    }

    /**
     * Asignar (o quitar) la sede de la solicitud. Las que llegan sin sede las puede asignar cualquiera que las vea.
     */
    @PutMapping("/{id}/sede")
    public ResponseEntity<PqrsfResponseDTO> asignarSede(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload,
            Authentication auth,
            HttpServletRequest request) {

        permisos.exigir(auth, Permiso.ASIGNAR_RESPONSABLE);
        sedes.exigir(auth, pqrsfService.sedeDe(id));
        String nueva = payload.get("sede");
        // Solo se puede mover a una sede que el usuario ve (o dejarla sin sede)
        sedes.exigir(auth, nueva);
        return ResponseEntity.ok(pqrsfService.asignarSede(id, nueva,
                auth.getName(), extraerIp(request), request.getHeader("User-Agent")));
    }

    /**
     * Enviar respuesta oficial al ciudadano por correo desde el panel (Jefe SIAU).
     */
    @PostMapping("/{id}/respuesta")
    public ResponseEntity<PqrsfResponseDTO> responderPorCorreo(
            @PathVariable Long id,
            @Valid @RequestBody RespuestaCorreoDTO dto,
            Authentication auth,
            HttpServletRequest request) {

        permisos.exigir(auth, Permiso.RESPONDER_CORREO);
        sedes.exigir(auth, pqrsfService.sedeDe(id));
        PqrsfResponseDTO actualizado = pqrsfService.responderPorCorreo(
                id, dto, auth.getName(), extraerIp(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(actualizado);
    }

    /**
     * Módulo de Reportes Ejecutivos por Tiempos (SLA) y por Funcionario Responsable.
     */
    @GetMapping("/reportes")
    public ResponseEntity<ReporteSiauDTO> obtenerReportes(
            @RequestParam(required = false) String fechaDesde,
            @RequestParam(required = false) String fechaHasta,
            Authentication auth) {
        permisos.exigir(auth, Permiso.VER_REPORTES);
        return ResponseEntity.ok(pqrsfService.generarReporte(fechaDesde, fechaHasta, sedes.de(auth)));
    }

    private String extraerIp(HttpServletRequest request) {
        String xf = request.getHeader("X-Forwarded-For");
        if (xf != null && !xf.isEmpty()) {
            return xf.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
