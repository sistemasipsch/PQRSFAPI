package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.ReintegroRequestDTO;
import co.clinicalhouse.pqrsf.dto.ReintegroResponseDTO;
import co.clinicalhouse.pqrsf.model.Reintegro;
import co.clinicalhouse.pqrsf.model.ReintegroAdjunto;
import co.clinicalhouse.pqrsf.model.ReintegroTraza;
import co.clinicalhouse.pqrsf.repository.ReintegroRepository;
import co.clinicalhouse.pqrsf.util.ConsecutivoAnual;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Solicitudes de reintegro: radicación desde el formulario público y gestión desde el panel SIAU.
 */
@Service
public class ReintegroService {

    public static final String SIN_ASIGNAR = "Sin asignar";
    public static final List<String> ESTADOS = List.of("radicado", "revisado", "en proceso", "solucionado");
    public static final List<String> TIPOS_CUENTA = List.of("Ahorros", "Corriente");

    /** Máximo por documento: 10 MB. Formatos: PDF o imagen. */
    public static final long MAX_BYTES_DOCUMENTO = 10L * 1024 * 1024;
    private static final List<String> EXTENSIONES = List.of(".pdf", ".jpg", ".jpeg", ".png");

    /** Documento soporte → ¿es obligatorio? (el orden es el del formulario). */
    public static final Map<String, Boolean> DOCUMENTOS = new LinkedHashMap<>();
    static {
        DOCUMENTOS.put("CEDULA", true);
        DOCUMENTOS.put("RUT", false);
        DOCUMENTOS.put("SOPORTE_PAGO", true);
        DOCUMENTOS.put("PODER", false);
        DOCUMENTOS.put("CERTIFICACION_BANCARIA", true);
    }

    private final ReintegroRepository repository;
    private final FileStorageService fileStorageService;
    private final AuditoriaService auditoriaService;
    private final EmailService emailService;

    public ReintegroService(ReintegroRepository repository, FileStorageService fileStorageService,
                            AuditoriaService auditoriaService, EmailService emailService) {
        this.repository = repository;
        this.fileStorageService = fileStorageService;
        this.auditoriaService = auditoriaService;
        this.emailService = emailService;
    }

    // =====================================================================
    // RADICACIÓN (FORMULARIO PÚBLICO)
    // =====================================================================

    @Transactional
    public synchronized ReintegroResponseDTO radicar(ReintegroRequestDTO dto, Map<String, MultipartFile> documentos,
                                                     String ipOrigen, String userAgent) {
        if (!Boolean.TRUE.equals(dto.getNoSoyRobot())) {
            throw new IllegalArgumentException("Marque la casilla «No soy un robot» para enviar la solicitud.");
        }
        if (!Boolean.TRUE.equals(dto.getAceptaTratamientoDatos())) {
            throw new IllegalArgumentException("Para radicar su solicitud debe aceptar el tratamiento de sus datos personales.");
        }
        if (!Boolean.TRUE.equals(dto.getAceptaTerminos())) {
            throw new IllegalArgumentException("Para radicar su solicitud debe aceptar la declaración y los términos del reintegro.");
        }
        if (dto.getFechaRecepcion().isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha de recepción no puede ser posterior a hoy.");
        }
        if (!TIPOS_CUENTA.contains(dto.getTipoCuenta())) {
            throw new IllegalArgumentException("El tipo de cuenta debe ser Ahorros o Corriente.");
        }
        validarDocumentos(documentos);

        Reintegro r = new Reintegro();
        r.setConsecutivo(siguienteConsecutivo());
        r.setFechaRecepcion(dto.getFechaRecepcion());
        r.setFechaRadicacion(LocalDateTime.now());
        r.setFechaActualizacion(LocalDateTime.now());

        r.setPagadorNombre(limpio(dto.getPagadorNombre()));
        r.setPagadorRepresentanteLegal(opcional(dto.getPagadorRepresentanteLegal()));
        r.setPagadorTipoDocumento(limpio(dto.getPagadorTipoDocumento()));
        r.setPagadorNumeroDocumento(limpio(dto.getPagadorNumeroDocumento()));
        r.setPagadorCorreo(limpio(dto.getPagadorCorreo()).toLowerCase(Locale.ROOT));
        r.setPagadorTelefono(opcional(dto.getPagadorTelefono()));

        r.setServicioAdquirido(opcional(dto.getServicioAdquirido()));
        r.setNumeroFactura(opcional(dto.getNumeroFactura()));
        r.setMotivo(limpio(dto.getMotivo()));

        r.setTerceroNombre(opcional(dto.getTerceroNombre()));
        r.setTerceroRepresentanteLegal(opcional(dto.getTerceroRepresentanteLegal()));
        r.setTerceroNumeroDocumento(opcional(dto.getTerceroNumeroDocumento()));
        // El tipo de documento del tercero solo tiene sentido si hay un número
        r.setTerceroTipoDocumento(r.getTerceroNumeroDocumento() == null ? null : opcional(dto.getTerceroTipoDocumento()));

        r.setTitularNombre(limpio(dto.getTitularNombre()));
        r.setTitularTipoDocumento(limpio(dto.getTitularTipoDocumento()));
        r.setTitularNumeroDocumento(limpio(dto.getTitularNumeroDocumento()));
        r.setBanco(limpio(dto.getBanco()));
        r.setTipoCuenta(dto.getTipoCuenta());
        r.setNumeroCuenta(limpio(dto.getNumeroCuenta()));

        r.setAceptaTerminos(true);
        r.setAceptaTratamientoDatos(true);
        r.setIpOrigen(ipOrigen);
        r.setEstado("radicado");
        r.setResponsableAsignado(SIN_ASIGNAR);

        // Documentos soporte
        for (Map.Entry<String, MultipartFile> e : documentos.entrySet()) {
            MultipartFile f = e.getValue();
            if (f == null || f.isEmpty()) continue;
            String almacenado = fileStorageService.guardarArchivo(f, "reint_");
            r.addAdjunto(new ReintegroAdjunto(
                    e.getKey(),
                    StringUtils.cleanPath(f.getOriginalFilename() != null ? f.getOriginalFilename() : "documento"),
                    almacenado,
                    fileStorageService.getRutaAlmacenamiento().resolve(almacenado).toString(),
                    f.getContentType() != null ? f.getContentType() : "application/octet-stream",
                    f.getSize()));
        }

        r.addTraza(new ReintegroTraza(null, "radicado",
                "Radicación inicial a través del formulario web de solicitud de reintegro.", "PORTAL_WEB_PUBLICO"));
        r = repository.save(r);

        auditoriaService.registrar("REINTEGRO", r.getConsecutivo(), "RADICACION", r.getPagadorCorreo(), ipOrigen, userAgent,
                String.format("{\"consecutivo\":\"%s\",\"documento\":\"%s\",\"adjuntos\":%d}",
                        r.getConsecutivo(), r.getPagadorNumeroDocumento(), r.getAdjuntos().size()));

        emailService.enviarReciboReintegro(r);
        emailService.enviarNotificacionReintegroJefeSiau(r);

        return ReintegroResponseDTO.de(r, false);
    }

    private void validarDocumentos(Map<String, MultipartFile> documentos) {
        for (Map.Entry<String, Boolean> d : DOCUMENTOS.entrySet()) {
            MultipartFile f = documentos.get(d.getKey());
            boolean vacio = f == null || f.isEmpty();
            String nombreDoc = co.clinicalhouse.pqrsf.mail.EmailTemplates.etiquetaDocumentoReintegro(d.getKey());
            if (vacio) {
                if (d.getValue()) throw new IllegalArgumentException("Debe adjuntar el documento: " + nombreDoc + ".");
                continue;
            }
            if (f.getSize() > MAX_BYTES_DOCUMENTO) {
                throw new IllegalArgumentException("El documento «" + nombreDoc + "» supera el máximo de 10 MB.");
            }
            String nombre = f.getOriginalFilename() == null ? "" : f.getOriginalFilename().toLowerCase(Locale.ROOT);
            int punto = nombre.lastIndexOf('.');
            String ext = punto >= 0 ? nombre.substring(punto) : "";
            if (!EXTENSIONES.contains(ext)) {
                throw new IllegalArgumentException("El documento «" + nombreDoc + "» debe ser PDF o imagen (JPG, PNG).");
            }
        }
    }

    /** Consecutivo anual CH-REI-AAAA-00001: el 01/01 (hora Colombia) vuelve a 00001 con el año nuevo. */
    private synchronized String siguienteConsecutivo() {
        return ConsecutivoAnual.siguiente("CH-REI", ConsecutivoAnual.anioActual(java.time.Clock.systemUTC()),
                repository::findMayorConsecutivo, c -> repository.findByConsecutivo(c).isPresent());
    }

    // =====================================================================
    // PANEL SIAU
    // =====================================================================

    @Transactional(readOnly = true)
    public Page<ReintegroResponseDTO> listar(String estado, String responsable, String termino, int page, int size) {
        Specification<Reintegro> spec = (root, q, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (StringUtils.hasText(estado) && !"todos".equalsIgnoreCase(estado)) {
                ps.add(cb.equal(cb.lower(root.get("estado")), estado.toLowerCase(Locale.ROOT)));
            }
            if (StringUtils.hasText(responsable) && !"todos".equalsIgnoreCase(responsable)) {
                ps.add(cb.equal(cb.lower(root.get("responsableAsignado")), responsable.toLowerCase(Locale.ROOT)));
            }
            if (StringUtils.hasText(termino)) {
                String like = "%" + termino.trim().toLowerCase(Locale.ROOT) + "%";
                ps.add(cb.or(
                        cb.like(cb.lower(root.get("consecutivo")), like),
                        cb.like(cb.lower(root.get("pagadorNombre")), like),
                        cb.like(cb.lower(root.get("pagadorNumeroDocumento")), like),
                        cb.like(cb.lower(root.get("pagadorCorreo")), like),
                        cb.like(cb.lower(root.get("titularNombre")), like),
                        cb.like(cb.lower(cb.coalesce(root.get("numeroFactura"), "")), like)));
            }
            return cb.and(ps.toArray(new Predicate[0]));
        };
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200), Sort.by(Sort.Direction.DESC, "id"));
        return repository.findAll(spec, pageable).map(r -> ReintegroResponseDTO.de(r, false));
    }

    @Transactional(readOnly = true)
    public Map<String, Long> estadisticas() {
        long total = repository.count();
        long solucionados = repository.countByEstadoIgnoreCase("solucionado");
        return Map.of("total", total, "pendientes", total - solucionados);
    }

    @Transactional
    public ReintegroResponseDTO detalle(Long id, String usuario, String ip) {
        Reintegro r = buscar(id);
        auditoriaService.registrar("REINTEGRO", r.getConsecutivo(), "CONSULTA_DETALLE", usuario, ip, null, null);
        return ReintegroResponseDTO.de(r, true);
    }

    @Transactional
    public ReintegroResponseDTO cambiarEstado(Long id, String nuevoEstado, String observacion,
                                              String usuario, String ip, String userAgent) {
        String nuevo = nuevoEstado == null ? "" : nuevoEstado.trim().toLowerCase(Locale.ROOT).replace('_', ' ');
        if (!ESTADOS.contains(nuevo)) throw new IllegalArgumentException("Estado no válido: " + nuevoEstado);
        Reintegro r = buscar(id);
        String anterior = r.getEstado();
        if ("solucionado".equalsIgnoreCase(anterior)) {
            throw new IllegalArgumentException("La solicitud " + r.getConsecutivo() + " ya está solucionada y su estado no se puede modificar.");
        }
        if (nuevo.equalsIgnoreCase(anterior)) return ReintegroResponseDTO.de(r, true);

        r.setEstado(nuevo);
        r.setFechaActualizacion(LocalDateTime.now());
        r.addTraza(new ReintegroTraza(anterior, nuevo, opcional(observacion), usuario));
        repository.save(r);

        auditoriaService.registrar("REINTEGRO", r.getConsecutivo(), "CAMBIO_ESTADO", usuario, ip, userAgent,
                String.format("{\"de\":\"%s\",\"a\":\"%s\"}", anterior, nuevo));
        emailService.enviarCambioEstadoReintegro(r, anterior, nuevo, observacion);
        return ReintegroResponseDTO.de(r, true);
    }

    @Transactional
    public ReintegroResponseDTO asignarResponsable(Long id, String responsable, String usuario, String ip, String userAgent) {
        String nombre = StringUtils.hasText(responsable) ? responsable.trim() : SIN_ASIGNAR;
        Reintegro r = buscar(id);
        String anterior = r.getResponsableAsignado();
        if (nombre.equalsIgnoreCase(anterior)) return ReintegroResponseDTO.de(r, true);

        r.setResponsableAsignado(nombre);
        r.setFechaActualizacion(LocalDateTime.now());
        r.addTraza(new ReintegroTraza(r.getEstado(), r.getEstado(), "Responsable asignado: " + nombre + ".", usuario));
        repository.save(r);

        auditoriaService.registrar("REINTEGRO", r.getConsecutivo(), "ASIGNACION_RESPONSABLE", usuario, ip, userAgent,
                String.format("{\"de\":\"%s\",\"a\":\"%s\"}", anterior, nombre.replace("\"", "'")));
        return ReintegroResponseDTO.de(r, true);
    }

    private Reintegro buscar(Long id) {
        return repository.findById(id).orElseThrow(() -> new RuntimeException("No se encontró la solicitud de reintegro."));
    }

    private static String limpio(String s) {
        return s == null ? "" : s.trim();
    }

    private static String opcional(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
