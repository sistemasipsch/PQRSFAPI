package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.util.IpOrigen;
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
    private final co.clinicalhouse.pqrsf.service.SolucionService soluciones;

    @Autowired
    public PqrsfController(PqrsfService pqrsfService, PermisoService permisos, AlcanceSedes sedes,
                           co.clinicalhouse.pqrsf.service.SolucionService soluciones) {
        this.soluciones = soluciones;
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

        String ipOrigen = IpOrigen.de(request);
        String userAgent = request.getHeader("User-Agent");

        PqrsfResponseDTO response = pqrsfService.radicar(requestDTO, archivos, ipOrigen, userAgent);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Radicación manual desde el panel: mismos datos del formulario público más el área a la que corresponde.
     * Quien radica se toma de la sesión, nunca del formulario.
     */
    @PostMapping(value = "/manual", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PqrsfResponseDTO> radicarManual(
            @Valid @ModelAttribute PqrsfRequestDTO requestDTO,
            @RequestParam(value = "area", required = false) String area,
            @RequestParam(value = "archivos", required = false) List<MultipartFile> archivos,
            Authentication auth,
            HttpServletRequest request) {

        permisos.exigir(auth, Permiso.RADICAR_PQRSF);
        // Solo se radica en una sede que el usuario tiene asignada
        sedes.exigir(auth, Permiso.RADICAR_PQRSF, requestDTO.getSede());
        PqrsfResponseDTO response = pqrsfService.radicarManual(requestDTO, area, archivos,
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent"));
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

        permisos.exigir(auth, Permiso.LISTAR_PQRSF);
        Pageable pageable = PageRequest.of(page, Math.min(Math.max(size, 1), 200));
        Page<PqrsfResponseDTO> resultado = pqrsfService.listar(estado, responsable, area, sede, termino, pageable, sedes.de(auth, Permiso.LISTAR_PQRSF));
        return ResponseEntity.ok(resultado.map(p -> limitar(p, auth)));
    }

    /**
     * Obtener estadísticas de radicación para tarjetas del dashboard.
     */
    @GetMapping("/stats")
    public ResponseEntity<DashboardStatsDTO> obtenerEstadisticas(Authentication auth) {
        permisos.exigir(auth, Permiso.LISTAR_PQRSF);
        return ResponseEntity.ok(pqrsfService.obtenerEstadisticas(sedes.de(auth, Permiso.LISTAR_PQRSF)));
    }

    /**
     * Consulta por consecutivo (solo funcionarios con sesión: la respuesta contiene datos personales).
     */
    @GetMapping("/consulta/{consecutivo}")
    public ResponseEntity<PqrsfResponseDTO> consultarPorConsecutivo(@PathVariable String consecutivo, Authentication auth) {
        permisos.exigir(auth, Permiso.DETALLE_PQRSF);
        PqrsfResponseDTO p = pqrsfService.obtenerPorConsecutivo(consecutivo);
        sedes.exigir(auth, Permiso.DETALLE_PQRSF, p.getSede());
        return ResponseEntity.ok(limitar(p, auth));
    }

    /**
     * Detalle de SLA de todas las solicitudes del periodo (exportación CSV desde Reportes).
     */
    @GetMapping("/exportar")
    public ResponseEntity<List<PqrsfResponseDTO>> exportar(
            @RequestParam(required = false) String fechaDesde,
            @RequestParam(required = false) String fechaHasta,
            Authentication auth) {
        permisos.exigirAlguno(auth, Permiso.EXPORTAR_PQRSF, Permiso.CONSOLIDADO_REPORTES, Permiso.DETALLE_REPORTES);
        return ResponseEntity.ok(pqrsfService.exportar(fechaDesde, fechaHasta, sedes.de(auth, Permiso.EXPORTAR_PQRSF, Permiso.CONSOLIDADO_REPORTES, Permiso.DETALLE_REPORTES)));
    }

    /**
     * Detalle completo de una PQRSF por ID (Panel Jefe SIAU).
     */
    @GetMapping("/{id}")
    public ResponseEntity<PqrsfResponseDTO> obtenerPorId(
            @PathVariable Long id,
            Authentication auth,
            HttpServletRequest request) {

        permisos.exigir(auth, Permiso.DETALLE_PQRSF);
        sedes.exigir(auth, Permiso.DETALLE_PQRSF, pqrsfService.sedeDe(id));
        String usuario = auth != null ? auth.getName() : "JEFE_SIAU";
        return ResponseEntity.ok(limitar(pqrsfService.obtenerPorId(id, usuario, IpOrigen.de(request)), auth));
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

        Permiso estado = Permiso.deEstado(dto.getNuevoEstado(), "PQRSF");
        permisos.exigir(auth, estado);
        sedes.exigir(auth, estado, pqrsfService.sedeDe(id));
        PqrsfResponseDTO actualizado = pqrsfService.cambiarEstado(id, dto, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(limitar(actualizado, auth));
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

        permisos.exigir(auth, Permiso.RESPONSABLE_PQRSF);
        sedes.exigir(auth, Permiso.RESPONSABLE_PQRSF, pqrsfService.sedeDe(id));
        String responsable = payload.get("responsable");
        String observacion = payload.getOrDefault("observacion", "");

        PqrsfResponseDTO actualizado = pqrsfService.asignarResponsable(id, responsable, observacion,
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(limitar(actualizado, auth));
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

        permisos.exigir(auth, Permiso.AREA_PQRSF);
        sedes.exigir(auth, Permiso.AREA_PQRSF, pqrsfService.sedeDe(id));
        return ResponseEntity.ok(limitar(pqrsfService.asignarArea(id, payload.get("area"),
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    /**
     * Completar los datos que no venían en una solicitud recibida por correo.
     */
    @PutMapping("/{id}/datos")
    public ResponseEntity<PqrsfResponseDTO> completarDatos(
            @PathVariable Long id,
            @RequestBody Map<String, String> datos,
            Authentication auth,
            HttpServletRequest request) {

        permisos.exigir(auth, Permiso.EDITAR_DATOS_PQRSF);
        sedes.exigir(auth, Permiso.EDITAR_DATOS_PQRSF, pqrsfService.sedeDe(id));
        return ResponseEntity.ok(limitar(pqrsfService.completarDatos(id, datos,
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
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

        permisos.exigir(auth, Permiso.SEDE_PQRSF);
        sedes.exigir(auth, Permiso.SEDE_PQRSF, pqrsfService.sedeDe(id));
        String nueva = payload.get("sede");
        // Solo se puede mover a una sede que el usuario ve (o dejarla sin sede)
        sedes.exigir(auth, Permiso.SEDE_PQRSF, nueva);
        return ResponseEntity.ok(limitar(pqrsfService.asignarSede(id, nueva,
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    /**
     * Registrar en la trazabilidad la descarga del PDF o el Excel (los archivos se generan en el navegador).
     */
    @PostMapping("/{id}/descargas")
    public ResponseEntity<PqrsfResponseDTO> registrarDescarga(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload,
            Authentication auth,
            HttpServletRequest request) {

        Permiso formato = "EXCEL".equalsIgnoreCase(payload.get("formato")) ? Permiso.EXCEL_PQRSF : Permiso.PDF_PQRSF;
        permisos.exigir(auth, formato);
        sedes.exigir(auth, formato, pqrsfService.sedeDe(id));
        return ResponseEntity.ok(limitar(pqrsfService.registrarDescarga(id, payload.get("formato"),
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    /**
     * Reenviar a la jefe del SIAU el correo completo, con los adjuntos: lo puede hacer quien ya puede descargarlos.
     */
    @PostMapping("/{id}/reenvio-aviso")
    public ResponseEntity<Map<String, String>> reenviarAviso(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.DESCARGAR_ADJUNTOS_PQRSF);
        sedes.exigir(auth, Permiso.DESCARGAR_ADJUNTOS_PQRSF, pqrsfService.sedeDe(id));
        return ResponseEntity.ok(Map.of("message", pqrsfService.reenviarAviso(id, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent"))));
    }

    /**
     * Enviar respuesta oficial al ciudadano por correo desde el panel (Jefe SIAU).
     */
    @PostMapping(value = "/{id}/respuesta", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PqrsfResponseDTO> responderPorCorreo(
            @PathVariable Long id,
            @Valid @ModelAttribute RespuestaCorreoDTO dto,
            @RequestParam(value = "archivos", required = false) List<MultipartFile> archivos,
            Authentication auth,
            HttpServletRequest request) {

        permisos.exigir(auth, Permiso.RESPONDER_CORREO);
        sedes.exigir(auth, Permiso.RESPONDER_CORREO, pqrsfService.sedeDe(id));
        if (dto.isMarcarSolucionado()) { // cerrarla al responder es también solucionarla
            permisos.exigir(auth, Permiso.SOLUCIONADO_PQRSF);
            sedes.exigir(auth, Permiso.SOLUCIONADO_PQRSF, pqrsfService.sedeDe(id));
        }
        PqrsfResponseDTO actualizado = pqrsfService.responderPorCorreo(
                id, dto, archivos, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(limitar(actualizado, auth));
    }

    /**
     * Módulo de Reportes Ejecutivos por Tiempos (SLA) y por Funcionario Responsable.
     */
    @GetMapping("/reportes")
    public ResponseEntity<ReporteSiauDTO> obtenerReportes(
            @RequestParam(required = false) String fechaDesde,
            @RequestParam(required = false) String fechaHasta,
            Authentication auth) {
        permisos.exigirAlguno(auth, Permiso.GENERAL_REPORTES, Permiso.SEDES_REPORTES, Permiso.AREAS_REPORTES, Permiso.RESPONSABLES_REPORTES);
        // Cada parte con su permiso y sus sedes; se calcula una sola vez por cada alcance distinto
        Map<Object, ReporteSiauDTO> calculados = new java.util.HashMap<>();
        java.util.function.Function<Permiso, ReporteSiauDTO> parte = p -> {
            if (!permisos.tiene(auth, p)) return new ReporteSiauDTO();
            java.util.Set<String> alcance = sedes.de(auth, p);
            return calculados.computeIfAbsent(alcance == null ? "todas" : alcance, k -> pqrsfService.generarReporte(fechaDesde, fechaHasta, alcance));
        };
        var porSede = parte.apply(Permiso.SEDES_REPORTES).getReportePorSede();
        var porArea = parte.apply(Permiso.AREAS_REPORTES).getReportePorArea();
        var porResponsable = parte.apply(Permiso.RESPONSABLES_REPORTES).getReportePorResponsable();
        ReporteSiauDTO r = parte.apply(Permiso.GENERAL_REPORTES);
        r.setReportePorSede(porSede);
        r.setReportePorArea(porArea);
        r.setReportePorResponsable(porResponsable);
        return ResponseEntity.ok(r);
    }

    /** Cómo se solucionó: consecutivo, respuestas y archivos enviados. */
    @GetMapping("/{id}/solucion")
    public ResponseEntity<co.clinicalhouse.pqrsf.dto.SolucionDTO> solucion(@PathVariable Long id, Authentication auth) {
        permisos.exigir(auth, Permiso.SOLUCION_PQRSF);
        String sede = pqrsfService.sedeDe(id);
        sedes.exigir(auth, Permiso.SOLUCION_PQRSF, sede);
        return ResponseEntity.ok(soluciones.dePqrsf(id, sedes.puede(auth, Permiso.ADJUNTOS_PQRSF, sede)));
    }

    /** Quita de la respuesta lo que el rol no puede ver en esa sede. */
    private PqrsfResponseDTO limitar(PqrsfResponseDTO p, Authentication auth) {
        if (!sedes.puede(auth, Permiso.DETALLE_PQRSF, p.getSede())) {
            p.setDescripcion(null);
            p.setObservaciones(null);
        }
        if (!sedes.puede(auth, Permiso.ADJUNTOS_PQRSF, p.getSede())) p.setAdjuntos(List.of());
        if (!sedes.puede(auth, Permiso.TRAZA_PQRSF, p.getSede())) p.setTrazas(List.of());
        return p;
    }
}
