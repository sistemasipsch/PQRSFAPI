package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.model.TarjetaQr;
import co.clinicalhouse.pqrsf.security.AlcanceSedes;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.service.AuditoriaService;
import co.clinicalhouse.pqrsf.service.CambiosAuditoria;
import co.clinicalhouse.pqrsf.service.EncuestaServicioService;
import co.clinicalhouse.pqrsf.service.EncuestaServicioService.Filtro;
import co.clinicalhouse.pqrsf.service.HojaRespuestasService;
import co.clinicalhouse.pqrsf.service.TarjetaQrService;
import co.clinicalhouse.pqrsf.util.IpOrigen;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** Encuesta de satisfacción de servicios (la del QR de las tarjetas): carga del Excel, reportes, respuestas y tarjeta. */
@RestController
@RequestMapping("/api/encuestas-servicios")
public class EncuestaServicioController {

    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final EncuestaServicioService service;
    private final HojaRespuestasService hoja;
    private final TarjetaQrService tarjeta;
    private final PermisoService permisos;
    private final AlcanceSedes sedes;
    private final AuditoriaService auditoria;

    public EncuestaServicioController(EncuestaServicioService service, HojaRespuestasService hoja, TarjetaQrService tarjeta, PermisoService permisos, AlcanceSedes sedes,
                                      AuditoriaService auditoria) {
        this.service = service;
        this.hoja = hoja;
        this.tarjeta = tarjeta;
        this.permisos = permisos;
        this.sedes = sedes;
        this.auditoria = auditoria;
    }

    @PostMapping("/importar")
    public EncuestaServicioService.Carga importar(@RequestParam("archivo") MultipartFile archivo, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.IMPORTAR_SERVICIOS);
        return service.cargar(archivo, auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent"));
    }

    @GetMapping("/estado")
    public Map<String, Object> estado(Authentication auth) {
        permisos.exigir(auth, Permiso.VER_SERVICIOS);
        Map<String, Object> estado = new LinkedHashMap<>(service.estado(sedes.de(auth, Permiso.VER_SERVICIOS)));
        estado.put("google", hoja.estado());
        return estado;
    }

    /** Trae ya las respuestas nuevas de la hoja de Google, sin esperar a la próxima revisión. La hoja solo se lee. */
    @PostMapping("/actualizar")
    public EncuestaServicioService.Carga actualizar(Authentication auth) {
        permisos.exigir(auth, Permiso.IMPORTAR_SERVICIOS);
        return hoja.sincronizar();
    }

    /** Datos de las gráficas, sin datos personales. */
    @GetMapping("/datos")
    public Map<String, Object> datos(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                     Authentication auth) {
        permisos.exigir(auth, Permiso.VER_SERVICIOS);
        return service.datos(Filtro.de(desde, hasta, sedes.de(auth, Permiso.VER_SERVICIOS)));
    }

    /** {@code filtros}: además de los de esta lista, uno por cada dimensión (sede, aseguradora, servicio…). */
    @GetMapping("/respuestas")
    public Map<String, Object> respuestas(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                          @RequestParam(required = false) String termino,
                                          @RequestParam(defaultValue = "false") boolean comentarios,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "15") int size,
                                          @RequestParam Map<String, String> filtros, Authentication auth) {
        permisos.exigir(auth, Permiso.RESPUESTAS_SERVICIOS);
        return service.respuestas(new Filtro(desde, hasta, dimensiones(filtros), termino, comentarios, sedes.de(auth, Permiso.RESPUESTAS_SERVICIOS)), page, size);
    }

    @GetMapping("/excel")
    public ResponseEntity<byte[]> excel(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                        @RequestParam Map<String, String> filtros, Authentication auth, HttpServletRequest request) throws IOException {
        permisos.exigir(auth, Permiso.EXPORTAR_SERVICIOS);
        Map<String, String> puestos = dimensiones(filtros);
        String periodo = desde == null && hasta == null ? "Todo el historial"
                : (desde == null ? "Desde el inicio" : desde.format(DIA)) + " – " + (hasta == null ? "hoy" : hasta.format(DIA));
        String conFiltros = puestos.entrySet().stream().map(e -> e.getKey() + ": " + e.getValue()).collect(Collectors.joining(" · "));
        ByteArrayOutputStream libro = new ByteArrayOutputStream(1 << 20);
        service.excel(new Filtro(desde, hasta, puestos, null, false, sedes.de(auth, Permiso.EXPORTAR_SERVICIOS)),
                "Periodo: " + periodo + (conFiltros.isEmpty() ? "" : " · Filtros: " + conFiltros) + " · Generado el "
                        + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")), libro);
        auditoria.registrar("ENCUESTA_SERVICIOS", "EXCEL", "EXPORTACION_ENCUESTAS_SERVICIOS", auth.getName(), IpOrigen.de(request),
                request.getHeader("User-Agent"), new CambiosAuditoria().dato("periodo", periodo).dato("filtros", conFiltros).json());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CACHE_CONTROL, "no-store").body(libro.toByteArray());
    }

    private static Map<String, String> dimensiones(Map<String, String> parametros) {
        Map<String, String> m = new LinkedHashMap<>();
        EncuestaServicioService.DIMENSIONES.keySet().forEach(d -> {
            String v = parametros.get(d);
            if (v != null && !v.isBlank()) m.put(d, v);
        });
        return m;
    }

    @GetMapping("/tarjeta")
    public TarjetaQr tarjeta(Authentication auth) {
        permisos.exigirAlguno(auth, Permiso.TARJETA_SERVICIOS, Permiso.CONFIGURAR_TARJETA_SERVICIOS);
        return tarjeta.obtener();
    }

    @PutMapping(value = "/tarjeta", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TarjetaQr guardarTarjeta(@RequestParam(required = false) String enlace, @RequestParam(required = false) String titulo,
                                    @RequestParam(required = false) String texto, @RequestParam(required = false) MultipartFile imagen,
                                    @RequestParam(defaultValue = "false") boolean quitarImagen, @RequestParam(defaultValue = "true") boolean ponerQr,
                                    @RequestParam(defaultValue = "50") double qrX, @RequestParam(defaultValue = "60") double qrY,
                                    @RequestParam(defaultValue = "40") double qrLado, Authentication auth, HttpServletRequest request) {
        permisos.exigir(auth, Permiso.CONFIGURAR_TARJETA_SERVICIOS);
        return tarjeta.guardar(enlace, titulo, texto, imagen, quitarImagen, ponerQr, qrX, qrY, qrLado,
                auth.getName(), IpOrigen.de(request), request.getHeader("User-Agent"));
    }
}
