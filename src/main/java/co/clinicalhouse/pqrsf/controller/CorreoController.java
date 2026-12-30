package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.util.IpOrigen;
import co.clinicalhouse.pqrsf.correo.RadicacionCorreoService;
import co.clinicalhouse.pqrsf.dto.PqrsfResponseDTO;
import co.clinicalhouse.pqrsf.dto.SolicitudCorreoDTO;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** Sala de espera de las PQRSF que llegan por correo: aceptar, rechazar y consultar las rechazadas. */
@RestController
@RequestMapping("/api/correos")
public class CorreoController {

    private final RadicacionCorreoService service;
    private final PermisoService permisos;

    public CorreoController(RadicacionCorreoService service, PermisoService permisos) {
        this.service = service;
        this.permisos = permisos;
    }

    @GetMapping
    public ResponseEntity<List<SolicitudCorreoDTO>> listar(@RequestParam(defaultValue = "false") boolean rechazadas, Authentication auth) {
        permisos.exigir(auth, rechazadas ? Permiso.CANCELADAS_CORREOS : Permiso.ESPERA_CORREOS);
        return ResponseEntity.ok(service.listar(rechazadas));
    }

    @GetMapping("/pendientes")
    public ResponseEntity<Map<String, Long>> pendientes(Authentication auth) {
        permisos.exigir(auth, Permiso.ESPERA_CORREOS);
        return ResponseEntity.ok(Map.of("total", service.pendientes()));
    }

    /** Cómo quedaría la PQRSF de un correo exportado de Gmail o de un formato escaneado (no guarda nada). */
    @PostMapping("/interpretar")
    public ResponseEntity<SolicitudCorreoDTO> interpretar(@RequestParam(required = false) List<MultipartFile> archivos,
                                                          @RequestParam(required = false) String texto, Authentication auth) throws IOException {
        permisos.exigirAlguno(auth, Permiso.IMPORTAR_CORREOS, Permiso.RADICAR_PQRSF);
        return ResponseEntity.ok(service.interpretar(archivos, texto));
    }

    /** Lo deja en la sala de espera. */
    @PostMapping("/importar")
    public ResponseEntity<SolicitudCorreoDTO> importar(@RequestParam(required = false) List<MultipartFile> archivos, @RequestParam(required = false) String texto,
                                                       @RequestParam(required = false) String datos, Authentication auth, HttpServletRequest request) throws IOException {
        permisos.exigir(auth, Permiso.IMPORTAR_CORREOS);
        Map<String, String> corregidos = datos == null || datos.isBlank() ? Map.of()
                : new com.fasterxml.jackson.databind.ObjectMapper().readValue(datos, new com.fasterxml.jackson.core.type.TypeReference<Map<String, String>>() {});
        return ResponseEntity.ok(service.importar(archivos, texto, corregidos, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")));
    }

    @PostMapping("/{id}/releer")
    public ResponseEntity<SolicitudCorreoDTO> releer(@PathVariable Long id, Authentication auth) {
        permisos.exigir(auth, Permiso.RELEER_CORREOS);
        return ResponseEntity.ok(service.releer(id));
    }

    /** Corregir o completar los datos antes de aceptarla. */
    @PutMapping("/{id}/datos")
    public ResponseEntity<SolicitudCorreoDTO> corregir(@PathVariable Long id, @RequestBody Map<String, String> datos, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.COMPLETAR_CORREOS);
        return ResponseEntity.ok(service.corregir(id, datos, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")));
    }

    @PostMapping("/{id}/aceptar")
    public ResponseEntity<PqrsfResponseDTO> aceptar(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.ACEPTAR_CORREOS);
        return ResponseEntity.ok(service.aceptar(id, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")));
    }

    @PostMapping("/{id}/rechazar")
    public ResponseEntity<SolicitudCorreoDTO> rechazar(@PathVariable Long id, @RequestBody Map<String, String> datos, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.CANCELAR_CORREOS);
        return ResponseEntity.ok(service.rechazar(id, datos.get("motivo"), datos.get("asunto"), datos.get("mensaje"), auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent")));
    }

    @PostMapping("/{id}/devolver")
    public ResponseEntity<Void> devolver(@PathVariable Long id, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.DEVOLVER_CORREOS);
        service.devolver(id, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }
}
