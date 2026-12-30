package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.dto.ReporteDatosDTO;
import co.clinicalhouse.pqrsf.security.AlcanceSedes;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.service.ReporteDatosService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** Reportes de PQRSF, reintegros, tutelas y satisfacción. */
@RestController
@RequestMapping("/api/reportes")
public class ReporteController {

    private static final List<Permiso> REPORTES =
            List.of(Permiso.GENERAL_REPORTES, Permiso.SEDES_REPORTES, Permiso.AREAS_REPORTES, Permiso.RESPONSABLES_REPORTES);

    private final ReporteDatosService service;
    private final PermisoService permisos;
    private final AlcanceSedes sedes;

    public ReporteController(ReporteDatosService service, PermisoService permisos, AlcanceSedes sedes) {
        this.service = service;
        this.permisos = permisos;
        this.sedes = sedes;
    }

    /**
     * Las solicitudes radicadas en el periodo. La sede, el área y el responsable solo van si el rol tiene ese reporte, y los
     * demás módulos solo si además puede ver su bandeja.
     */
    @GetMapping("/datos")
    public ResponseEntity<ReporteDatosDTO> datos(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                                 Authentication auth) {
        permisos.exigirAlguno(auth, REPORTES.toArray(Permiso[]::new));
        boolean sede = permisos.tiene(auth, Permiso.SEDES_REPORTES);
        boolean area = permisos.tiene(auth, Permiso.AREAS_REPORTES);
        boolean responsable = permisos.tiene(auth, Permiso.RESPONSABLES_REPORTES);
        return ResponseEntity.ok(new ReporteDatosDTO(
                service.pqrsf(desde, hasta, alcance(auth, null), sede, area, responsable),
                !permisos.tiene(auth, Permiso.LISTAR_REINTEGROS) ? null
                        : service.reintegros(desde, hasta, alcance(auth, Permiso.LISTAR_REINTEGROS), sede, responsable),
                !permisos.tiene(auth, Permiso.LISTAR_TUTELAS) ? null
                        : service.tutelas(desde, hasta, alcance(auth, Permiso.LISTAR_TUTELAS), sede, responsable),
                !permisos.tiene(auth, Permiso.LISTAR_ENCUESTAS) ? null
                        : service.satisfaccion(desde, hasta, alcance(auth, Permiso.LISTAR_ENCUESTAS), sede)));
    }

    /** El alcance más corto de sus permisos de reportes (y el del módulo): si alguno es solo para sus sedes, los datos son de sus sedes. */
    private Set<String> alcance(Authentication auth, Permiso modulo) {
        for (Permiso p : REPORTES) {
            if (!permisos.tiene(auth, p)) continue;
            Set<String> suyas = sedes.de(auth, p);
            if (suyas != null) return suyas;
        }
        return modulo == null ? null : sedes.de(auth, modulo);
    }
}
