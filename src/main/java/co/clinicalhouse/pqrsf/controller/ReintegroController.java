package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.util.IpOrigen;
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
import java.util.List;
import java.util.Map;

/**
 * Solicitudes de reintegro.
 * POST público (formulario /reintegros); el resto exige sesión y un permiso por acción (grupo Reintegros).
 */
@RestController
@RequestMapping("/api/reintegros")
public class ReintegroController {

    private final ReintegroService service;
    private final PermisoService permisos;
    private final co.clinicalhouse.pqrsf.service.SolucionService soluciones;

    private final co.clinicalhouse.pqrsf.security.AlcanceSedes sedes;

    public ReintegroController(ReintegroService service, PermisoService permisos,
                               co.clinicalhouse.pqrsf.security.AlcanceSedes sedes,
                               co.clinicalhouse.pqrsf.service.SolucionService soluciones) {
        this.soluciones = soluciones;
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

        ReintegroResponseDTO r = service.radicar(dto, documentos(cedula, rut, soportePago, poder, certificacion),
                IpOrigen.de(request), request.getHeader("User-Agent"));
        return ResponseEntity.status(HttpStatus.CREATED).body(r);
    }

    /** Radicación manual desde el panel. Quien radica se toma de la sesión, nunca del formulario. */
    @PostMapping(value = "/manual", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ReintegroResponseDTO> radicarManual(
            @Valid @ModelAttribute ReintegroRequestDTO dto,
            @RequestParam(value = "docCedula", required = false) MultipartFile cedula,
            @RequestParam(value = "docRut", required = false) MultipartFile rut,
            @RequestParam(value = "docSoportePago", required = false) MultipartFile soportePago,
            @RequestParam(value = "docPoder", required = false) MultipartFile poder,
            @RequestParam(value = "docCertificacionBancaria", required = false) MultipartFile certificacion,
            Authentication auth,
            HttpServletRequest request) {

        permisos.exigir(auth, Permiso.RADICAR_REINTEGROS);
        sedes.exigir(auth, Permiso.RADICAR_REINTEGROS, dto.getSede()); // solo en una sede que el usuario tiene asignada
        ReintegroResponseDTO r = service.radicarManual(dto, documentos(cedula, rut, soportePago, poder, certificacion),
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent"));
        return ResponseEntity.status(HttpStatus.CREATED).body(r);
    }

    private static Map<String, MultipartFile> documentos(MultipartFile cedula, MultipartFile rut, MultipartFile soportePago,
                                                         MultipartFile poder, MultipartFile certificacion) {
        Map<String, MultipartFile> docs = new LinkedHashMap<>();
        docs.put("CEDULA", cedula);
        docs.put("RUT", rut);
        docs.put("SOPORTE_PAGO", soportePago);
        docs.put("PODER", poder);
        docs.put("CERTIFICACION_BANCARIA", certificacion);
        return docs;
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
        permisos.exigir(auth, Permiso.LISTAR_REINTEGROS);
        return ResponseEntity.ok(service.listar(estado, responsable, sede, termino, page, size, sedes.de(auth, Permiso.LISTAR_REINTEGROS))
                .map(x -> limitar(x, auth)));
    }

    /** Todos los reintegros para el consolidado y los reportes, por páginas. */
    @GetMapping("/exportar")
    public ResponseEntity<Page<ReintegroResponseDTO>> exportar(@RequestParam(defaultValue = "0") int page,
                                                               @RequestParam(defaultValue = "200") int size, Authentication auth) {
        permisos.exigirAlguno(auth, Permiso.EXPORTAR_REINTEGROS, Permiso.CONSOLIDADO_REPORTES, Permiso.REINTEGROS_REPORTES);
        permisos.exigir(auth, Permiso.LISTAR_REINTEGROS);
        return ResponseEntity.ok(service.listar(null, null, null, null, page, size,
                sedes.de(auth, Permiso.EXPORTAR_REINTEGROS, Permiso.CONSOLIDADO_REPORTES, Permiso.REINTEGROS_REPORTES)));
    }

    @GetMapping("/stats")
    public ResponseEntity<Map<String, Long>> estadisticas(Authentication auth) {
        permisos.exigir(auth, Permiso.LISTAR_REINTEGROS);
        return ResponseEntity.ok(service.estadisticas(sedes.de(auth, Permiso.LISTAR_REINTEGROS)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ReintegroResponseDTO> detalle(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.DETALLE_REINTEGROS);
        sedes.exigir(auth, Permiso.DETALLE_REINTEGROS, service.sedeDe(id));
        return ResponseEntity.ok(limitar(service.detalle(id, auth.getName(), IpOrigen.de(request)), auth));
    }

    @PutMapping("/{id}/estado")
    public ResponseEntity<ReintegroResponseDTO> cambiarEstado(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload,
            Authentication auth,
            HttpServletRequest request) {
        Permiso estado = Permiso.deEstado(payload.get("nuevoEstado"), "REINTEGROS");
        permisos.exigir(auth, estado);
        sedes.exigir(auth, estado, service.sedeDe(id));
        return ResponseEntity.ok(limitar(service.cambiarEstado(id, payload.get("nuevoEstado"), payload.get("observacion"),
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    /** Cómo se solucionó: consecutivo, respuesta y archivos enviados. */
    @GetMapping("/{id}/solucion")
    public ResponseEntity<co.clinicalhouse.pqrsf.dto.SolucionDTO> solucion(@PathVariable Long id, Authentication auth) {
        permisos.exigir(auth, Permiso.SOLUCION_REINTEGROS);
        String sede = service.sedeDe(id);
        sedes.exigir(auth, Permiso.SOLUCION_REINTEGROS, sede);
        return ResponseEntity.ok(soluciones.deReintegro(id, sedes.puede(auth, Permiso.ADJUNTOS_REINTEGROS, sede)));
    }

    /** Solucionar respondiéndole al solicitante, con archivos si se quiere. */
    @PostMapping(value = "/{id}/solucion", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ReintegroResponseDTO> solucionar(
            @PathVariable Long id,
            @RequestParam String mensaje,
            @RequestParam(value = "archivos", required = false) List<MultipartFile> archivos,
            Authentication auth,
            HttpServletRequest request) {
        permisos.exigir(auth, Permiso.SOLUCIONADO_REINTEGROS);
        sedes.exigir(auth, Permiso.SOLUCIONADO_REINTEGROS, service.sedeDe(id));
        return ResponseEntity.ok(limitar(service.solucionar(id, mensaje, archivos,
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    @PutMapping("/{id}/responsable")
    public ResponseEntity<ReintegroResponseDTO> asignarResponsable(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload,
            Authentication auth,
            HttpServletRequest request) {
        permisos.exigir(auth, Permiso.RESPONSABLE_REINTEGROS);
        sedes.exigir(auth, Permiso.RESPONSABLE_REINTEGROS, service.sedeDe(id));
        return ResponseEntity.ok(limitar(service.asignarResponsable(id, payload.get("responsable"),
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    /** Registrar en la trazabilidad la descarga del PDF o el Excel (los archivos se generan en el navegador). */
    @PostMapping("/{id}/descargas")
    public ResponseEntity<ReintegroResponseDTO> registrarDescarga(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload,
            Authentication auth,
            HttpServletRequest request) {
        Permiso formato = "EXCEL".equalsIgnoreCase(payload.get("formato")) ? Permiso.EXCEL_REINTEGROS : Permiso.PDF_REINTEGROS;
        permisos.exigir(auth, formato);
        sedes.exigir(auth, formato, service.sedeDe(id));
        return ResponseEntity.ok(limitar(service.registrarDescarga(id, payload.get("formato"),
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    /** Reenviar al correo del SIAU el aviso con los documentos: lo puede hacer quien ya puede descargarlos. */
    @PostMapping("/{id}/reenvio-aviso")
    public ResponseEntity<Map<String, String>> reenviarAviso(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.DESCARGAR_ADJUNTOS_REINTEGROS);
        sedes.exigir(auth, Permiso.DESCARGAR_ADJUNTOS_REINTEGROS, service.sedeDe(id));
        return ResponseEntity.ok(Map.of("message", service.reenviarAviso(id, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent"))));
    }

    /** Asignar (o quitar) la sede del reintegro; solo a una sede que el usuario ve. */
    @PutMapping("/{id}/sede")
    public ResponseEntity<ReintegroResponseDTO> asignarSede(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload,
            Authentication auth,
            HttpServletRequest request) {
        permisos.exigir(auth, Permiso.SEDE_REINTEGROS);
        sedes.exigir(auth, Permiso.SEDE_REINTEGROS, service.sedeDe(id));
        sedes.exigir(auth, Permiso.SEDE_REINTEGROS, payload.get("sede"));
        return ResponseEntity.ok(limitar(service.asignarSede(id, payload.get("sede"),
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    /** Quita de la respuesta lo que el rol no puede ver en esa sede. */
    private ReintegroResponseDTO limitar(ReintegroResponseDTO r, Authentication auth) {
        return r.limitar(sedes.puede(auth, Permiso.DETALLE_REINTEGROS, r.sede()), sedes.puede(auth, Permiso.ADJUNTOS_REINTEGROS, r.sede()),
                sedes.puede(auth, Permiso.TRAZA_REINTEGROS, r.sede()));
    }
}
