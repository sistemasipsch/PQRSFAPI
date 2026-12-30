package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.dto.SalidaDTO;
import co.clinicalhouse.pqrsf.dto.SolicitudInternaDTO;
import co.clinicalhouse.pqrsf.model.Salida;
import co.clinicalhouse.pqrsf.security.AlcanceSedes;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.service.SalidaService;
import co.clinicalhouse.pqrsf.util.IpOrigen;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;

/** Solicitudes internas (oficios a otras entidades) y el registro de todos los consecutivos CH entregados. Solo desde el panel. */
@RestController
@RequestMapping("/api/internas")
public class SolicitudInternaController {

    private final SalidaService service;
    private final PermisoService permisos;
    private final AlcanceSedes sedes;

    public SolicitudInternaController(SalidaService service, PermisoService permisos, AlcanceSedes sedes) {
        this.service = service;
        this.permisos = permisos;
        this.sedes = sedes;
    }

    /** {@code tipo}: INTERNA (por defecto), PQRSF, REINTEGRO o TODAS; las respuestas piden el permiso del registro. */
    @GetMapping
    public ResponseEntity<Page<SalidaDTO>> listar(@RequestParam(defaultValue = Salida.INTERNA) String tipo,
                                                  @RequestParam(required = false) String termino, @RequestParam(required = false) String sede,
                                                  @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size,
                                                  Authentication auth) {
        Permiso permiso = Salida.INTERNA.equals(tipo) ? Permiso.LISTAR_INTERNAS : Permiso.REGISTRO_INTERNAS;
        permisos.exigir(auth, permiso);
        return ResponseEntity.ok(service.listar("TODAS".equals(tipo) ? null : tipo, termino, sede, null, null, page, size, sedes.de(auth, permiso)));
    }

    /** Las solicitudes internas de un periodo, para el consolidado. */
    @GetMapping("/exportar")
    public ResponseEntity<Page<SalidaDTO>> exportar(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "200") int size,
                                                    Authentication auth) {
        permisos.exigirAlguno(auth, Permiso.EXPORTAR_INTERNAS, Permiso.CONSOLIDADO_REPORTES);
        permisos.exigir(auth, Permiso.LISTAR_INTERNAS);
        return ResponseEntity.ok(service.listar(Salida.INTERNA, null, null, desde, hasta, page, size,
                sedes.de(auth, Permiso.EXPORTAR_INTERNAS, Permiso.CONSOLIDADO_REPORTES)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<SalidaDTO> abrir(@PathVariable Long id, Authentication auth) {
        permisos.exigir(auth, Permiso.DETALLE_INTERNAS);
        String sede = service.sedeDe(id);
        sedes.exigir(auth, Permiso.DETALLE_INTERNAS, sede);
        return ResponseEntity.ok(service.abrirInterna(id, sedes.puede(auth, Permiso.ADJUNTOS_INTERNAS, sede)));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<SalidaDTO> enviar(@Valid @ModelAttribute SolicitudInternaDTO dto,
                                            @RequestParam(value = "archivos", required = false) List<MultipartFile> archivos,
                                            Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.CREAR_INTERNAS);
        sedes.exigir(auth, Permiso.CREAR_INTERNAS, dto.getSede());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.enviarInterna(dto, archivos, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")));
    }
}
