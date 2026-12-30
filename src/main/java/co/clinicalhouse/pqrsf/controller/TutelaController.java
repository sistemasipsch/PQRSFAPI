package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.correo.RadicacionTutelas;
import co.clinicalhouse.pqrsf.dto.SolucionDTO;
import co.clinicalhouse.pqrsf.dto.TutelaDatosDTO;
import co.clinicalhouse.pqrsf.dto.TutelaResponseDTO;
import co.clinicalhouse.pqrsf.model.TipoTutela;
import co.clinicalhouse.pqrsf.model.Tutela;
import co.clinicalhouse.pqrsf.security.AlcanceSedes;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.service.SolucionService;
import co.clinicalhouse.pqrsf.service.TipoTutelaService;
import co.clinicalhouse.pqrsf.service.TutelaService;
import co.clinicalhouse.pqrsf.util.IpOrigen;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Tutelas y entes de control. Lo que está en la sala de espera pide sus propios permisos; lo radicado, los de la bandeja. */
@RestController
@RequestMapping("/api/tutelas")
public class TutelaController {

    private final TutelaService service;
    private final RadicacionTutelas correos;
    private final TipoTutelaService tipos;
    private final SolucionService soluciones;
    private final PermisoService permisos;
    private final AlcanceSedes sedes;
    private final ObjectMapper json;

    public TutelaController(TutelaService service, RadicacionTutelas correos, TipoTutelaService tipos, SolucionService soluciones,
                            PermisoService permisos, AlcanceSedes sedes, ObjectMapper json) {
        this.service = service;
        this.correos = correos;
        this.tipos = tipos;
        this.soluciones = soluciones;
        this.permisos = permisos;
        this.sedes = sedes;
        this.json = json;
    }

    // ------------------------------------------------------------------ Bandeja

    @GetMapping
    public ResponseEntity<Page<TutelaResponseDTO>> listar(
            @RequestParam(required = false) String estado, @RequestParam(required = false) String clase, @RequestParam(required = false) Long tipo,
            @RequestParam(required = false) String responsable, @RequestParam(required = false) String sede, @RequestParam(required = false) String termino,
            @RequestParam(required = false) String plazo,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, Authentication auth) {
        permisos.exigir(auth, Permiso.LISTAR_TUTELAS);
        return ResponseEntity.ok(service.bandeja(estado, clase, tipo, responsable, sede, termino, plazo, page, size, sedes.de(auth, Permiso.LISTAR_TUTELAS)));
    }

    /** Las de un periodo, para el consolidado. */
    @GetMapping("/exportar")
    public ResponseEntity<Page<TutelaResponseDTO>> exportar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "200") int size, Authentication auth) {
        permisos.exigir(auth, Permiso.EXPORTAR_TUTELAS);
        return ResponseEntity.ok(service.listar(null, null, null, null, null, null, desde, hasta, page, size, sedes.de(auth, Permiso.EXPORTAR_TUTELAS)));
    }

    @GetMapping("/stats")
    public ResponseEntity<Map<String, Long>> estadisticas(Authentication auth) {
        permisos.exigir(auth, Permiso.LISTAR_TUTELAS);
        return ResponseEntity.ok(service.estadisticas(sedes.de(auth, Permiso.LISTAR_TUTELAS)));
    }

    /** Los tipos, para los filtros y formularios. Los administra Configuración. */
    @GetMapping("/tipos")
    public ResponseEntity<List<TipoTutela>> tipos(Authentication auth) {
        permisos.exigirAlguno(auth, Permiso.LISTAR_TUTELAS, Permiso.RADICAR_TUTELAS, Permiso.ESPERA_TUTELAS);
        return ResponseEntity.ok(tipos.listar());
    }

    @GetMapping("/{id}")
    public ResponseEntity<TutelaResponseDTO> detalle(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        exigir(auth, ver(service.ficha(id)), id);
        return ResponseEntity.ok(limitar(service.detalle(id, auth.getName(), IpOrigen.de(request)), auth));
    }

    // ------------------------------------------------------------------ Entrada

    /** Cómo se entiende un correo pegado o subido. No guarda nada. */
    @PostMapping(value = "/interpretar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<RadicacionTutelas.Vista> interpretar(@RequestParam(value = "archivos", required = false) List<MultipartFile> archivos,
                                                               @RequestParam(required = false) String texto, Authentication auth) throws IOException {
        permisos.exigir(auth, Permiso.RADICAR_TUTELAS);
        return ResponseEntity.ok(correos.interpretar(archivos, texto));
    }

    /**
     * Agrega una tutela. {@code correo} true: los archivos y el texto son el correo que se pegó o subió; false: se escribió a mano y los
     * archivos son sus documentos. Con {@code esperar}, o si faltan datos, queda en la sala de espera.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<TutelaResponseDTO> crear(@RequestParam(value = "archivos", required = false) List<MultipartFile> archivos,
                                                   @RequestParam(required = false) String texto, @RequestParam String datos,
                                                   @RequestParam(defaultValue = "false") boolean correo, @RequestParam(defaultValue = "false") boolean esperar,
                                                   @RequestParam(required = false) String serie, Authentication auth, HttpServletRequest request) throws IOException {
        permisos.exigir(auth, Permiso.RADICAR_TUTELAS);
        TutelaDatosDTO d;
        try {
            d = json.readValue(datos, TutelaDatosDTO.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Hay un dato con un formato que no se entiende. Revise las fechas y el término.");
        }
        sedes.exigir(auth, Permiso.RADICAR_TUTELAS, d.sede());
        String ip = IpOrigen.de(request), navegador = request.getHeader("User-Agent");
        TutelaResponseDTO t = correo ? correos.importar(archivos, texto, d, esperar, serie, auth.getName(), ip, navegador)
                : service.crear(d, archivos, null, !esperar, serie, auth.getName(), ip, navegador);
        return ResponseEntity.status(HttpStatus.CREATED).body(limitar(t, auth));
    }

    /** {@code canceladas} false: las que esperan decisión, primero la que vence antes. */
    @GetMapping("/espera")
    public ResponseEntity<List<TutelaResponseDTO>> espera(@RequestParam(defaultValue = "false") boolean canceladas, Authentication auth) {
        permisos.exigir(auth, Permiso.ESPERA_TUTELAS);
        return ResponseEntity.ok(service.espera(canceladas, sedes.de(auth, Permiso.ESPERA_TUTELAS)));
    }

    @GetMapping("/espera/pendientes")
    public ResponseEntity<Map<String, Long>> pendientes(Authentication auth) {
        permisos.exigir(auth, Permiso.ESPERA_TUTELAS);
        return ResponseEntity.ok(Map.of("pendientes", service.enEspera(sedes.de(auth, Permiso.ESPERA_TUTELAS))));
    }

    @PostMapping("/{id}/aceptar")
    public ResponseEntity<TutelaResponseDTO> aceptar(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body, Authentication auth, HttpServletRequest request) {
        exigir(auth, Permiso.ACEPTAR_TUTELAS, id);
        return ResponseEntity.ok(limitar(service.aceptar(id, body == null ? null : body.get("serie"), auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    @PostMapping("/{id}/cancelar")
    public ResponseEntity<TutelaResponseDTO> cancelar(@PathVariable Long id, @RequestBody Map<String, String> body, Authentication auth, HttpServletRequest request) {
        exigir(auth, Permiso.CANCELAR_TUTELAS, id);
        return ResponseEntity.ok(limitar(service.cancelar(id, body.get("motivo"), auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    @PostMapping("/{id}/devolver")
    public ResponseEntity<TutelaResponseDTO> devolver(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        exigir(auth, Permiso.CANCELAR_TUTELAS, id);
        return ResponseEntity.ok(limitar(service.devolver(id, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    // ------------------------------------------------------------------ Gestión

    /** Corregir los datos o el término. En la sala de espera también puede quien acepta. */
    @PutMapping("/{id}/datos")
    public ResponseEntity<TutelaResponseDTO> editar(@PathVariable Long id, @RequestBody TutelaDatosDTO datos, Authentication auth, HttpServletRequest request) {
        Tutela t = service.ficha(id);
        Permiso accion = !t.radicada() && permisos.tiene(auth, Permiso.ACEPTAR_TUTELAS) ? Permiso.ACEPTAR_TUTELAS : Permiso.EDITAR_DATOS_TUTELAS;
        exigir(auth, accion, id);
        if (!t.radicada()) sedes.exigir(auth, accion, datos.sede());
        return ResponseEntity.ok(limitar(service.editar(id, datos, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    @PutMapping("/{id}/estado")
    public ResponseEntity<TutelaResponseDTO> cambiarEstado(@PathVariable Long id, @RequestBody Map<String, String> body, Authentication auth, HttpServletRequest request) {
        exigir(auth, Permiso.deEstado(body.get("estado"), "TUTELAS"), id);
        return ResponseEntity.ok(limitar(service.cambiarEstado(id, body.get("estado"), body.get("observacion"),
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    /** Cómo se solucionó: consecutivo, respuesta y archivos enviados. */
    @GetMapping("/{id}/solucion")
    public ResponseEntity<SolucionDTO> solucion(@PathVariable Long id, Authentication auth) {
        exigir(auth, Permiso.SOLUCION_TUTELAS, id);
        return ResponseEntity.ok(soluciones.deTutela(id, sedes.puede(auth, Permiso.ADJUNTOS_TUTELAS, service.ficha(id).getSede())));
    }

    /** Responder por correo al juzgado o al ente y solucionarla. */
    @PostMapping(value = "/{id}/solucion", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<TutelaResponseDTO> solucionar(@PathVariable Long id, @RequestParam String mensaje, @RequestParam(required = false) String destino,
                                                        @RequestParam(value = "archivos", required = false) List<MultipartFile> archivos,
                                                        Authentication auth, HttpServletRequest request) {
        exigir(auth, Permiso.SOLUCIONADO_TUTELAS, id);
        return ResponseEntity.ok(limitar(service.solucionar(id, destino, mensaje, archivos, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    @PutMapping("/{id}/responsable")
    public ResponseEntity<TutelaResponseDTO> asignarResponsable(@PathVariable Long id, @RequestBody Map<String, String> body, Authentication auth, HttpServletRequest request) {
        exigir(auth, Permiso.RESPONSABLE_TUTELAS, id);
        return ResponseEntity.ok(limitar(service.asignarResponsable(id, body.get("responsable"), auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    @PutMapping("/{id}/sede")
    public ResponseEntity<TutelaResponseDTO> asignarSede(@PathVariable Long id, @RequestBody Map<String, String> body, Authentication auth, HttpServletRequest request) {
        exigir(auth, Permiso.SEDE_TUTELAS, id);
        sedes.exigir(auth, Permiso.SEDE_TUTELAS, body.get("sede"));
        return ResponseEntity.ok(limitar(service.asignarSede(id, body.get("sede"), auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    /** Deja en la trazabilidad la descarga del PDF o el Excel (los archivos se generan en el navegador). */
    @PostMapping("/{id}/descargas")
    public ResponseEntity<TutelaResponseDTO> registrarDescarga(@PathVariable Long id, @RequestBody Map<String, String> body, Authentication auth, HttpServletRequest request) {
        exigir(auth, "EXCEL".equalsIgnoreCase(body.get("formato")) ? Permiso.EXCEL_TUTELAS : Permiso.PDF_TUTELAS, id);
        return ResponseEntity.ok(limitar(service.registrarDescarga(id, body.get("formato"), auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")), auth));
    }

    private void exigir(Authentication auth, Permiso permiso, Long id) {
        permisos.exigir(auth, permiso);
        sedes.exigir(auth, permiso, service.ficha(id).getSede());
    }

    private static Permiso ver(Tutela t) {
        return t.radicada() ? Permiso.DETALLE_TUTELAS : Permiso.ESPERA_TUTELAS;
    }

    /** Quita de la respuesta lo que el rol no puede ver en esa sede. En la sala de espera, quien la ve puede ver todo para decidir. */
    private TutelaResponseDTO limitar(TutelaResponseDTO t, Authentication auth) {
        if (!Tutela.ESTADOS.contains(t.estado())) {
            boolean ve = sedes.puede(auth, Permiso.ESPERA_TUTELAS, t.sede());
            return t.limitar(ve, ve, ve);
        }
        return t.limitar(sedes.puede(auth, Permiso.DETALLE_TUTELAS, t.sede()), sedes.puede(auth, Permiso.ADJUNTOS_TUTELAS, t.sede()),
                sedes.puede(auth, Permiso.TRAZA_TUTELAS, t.sede()));
    }
}
