package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.ReintegroRequestDTO;
import co.clinicalhouse.pqrsf.dto.ReintegroResponseDTO;
import co.clinicalhouse.pqrsf.model.NombrePersona;
import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.model.Reintegro;
import co.clinicalhouse.pqrsf.model.ReintegroAdjunto;
import co.clinicalhouse.pqrsf.model.ReintegroTraza;
import co.clinicalhouse.pqrsf.repository.ReintegroRepository;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.security.AlcanceSedes;
import co.clinicalhouse.pqrsf.sla.SlaPolicy;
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

/**
 * Solicitudes de reintegro: radicación desde el formulario público y gestión desde el panel SIAU.
 */
@Service
public class ReintegroService {

    public static final String SIN_ASIGNAR = "Sin asignar";
    public static final List<String> ESTADOS = List.of("radicado", "revisado", "en proceso", "solucionado");
    public static final List<String> TIPOS_CUENTA = List.of("Ahorros", "Corriente");
    public static final String TIPO_NATURAL = "NATURAL";
    public static final String TIPO_JURIDICA = "JURIDICA";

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
    private final ConfiguracionService configuracionService;
    private final UsuarioRepository usuarioRepository;
    private final ConsecutivoService consecutivos;
    private final SalidaService salidas;

    public ReintegroService(ReintegroRepository repository, FileStorageService fileStorageService,
                            AuditoriaService auditoriaService, EmailService emailService,
                            ConfiguracionService configuracionService, UsuarioRepository usuarioRepository,
                            ConsecutivoService consecutivos, SalidaService salidas) {
        this.salidas = salidas;
        this.consecutivos = consecutivos;
        this.usuarioRepository = usuarioRepository;
        this.configuracionService = configuracionService;
        this.repository = repository;
        this.fileStorageService = fileStorageService;
        this.auditoriaService = auditoriaService;
        this.emailService = emailService;
    }

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager em;

    // =====================================================================
    // RADICACIÓN (FORMULARIO PÚBLICO Y RADICACIÓN MANUAL)
    // =====================================================================

    @Transactional
    public synchronized ReintegroResponseDTO radicar(ReintegroRequestDTO dto, Map<String, MultipartFile> documentos,
                                                     String ipOrigen, String userAgent) {
        return registrar(dto, documentos, null, ipOrigen, userAgent);
    }

    /** Radicación manual: un funcionario registra la solicitud que recibió. La sede es obligatoria. */
    @Transactional
    public synchronized ReintegroResponseDTO radicarManual(ReintegroRequestDTO dto, Map<String, MultipartFile> documentos,
                                                           String radicador, String ipOrigen, String userAgent) {
        if (!StringUtils.hasText(dto.getSede())) {
            throw new IllegalArgumentException("Seleccione la sede de la solicitud.");
        }
        return registrar(dto, documentos, radicador, ipOrigen, userAgent);
    }

    /** Registro común. {@code radicador}: correo del funcionario en la radicación manual, o null si llega del formulario web. */
    private ReintegroResponseDTO registrar(ReintegroRequestDTO dto, Map<String, MultipartFile> documentos,
                                           String radicador, String ipOrigen, String userAgent) {
        boolean manual = radicador != null;
        if (!manual && !Boolean.TRUE.equals(dto.getNoSoyRobot())) {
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
        r.setConsecutivo(siguienteConsecutivo(manual ? dto.getSerie() : null));
        r.setFechaRecepcion(dto.getFechaRecepcion());
        r.setFechaRadicacion(LocalDateTime.now());
        r.setFechaActualizacion(LocalDateTime.now());

        Persona pagador = persona(dto.getPagadorTipoPersona(), dto.getPagadorPrimerApellido(), dto.getPagadorSegundoApellido(),
                dto.getPagadorPrimerNombre(), dto.getPagadorSegundoNombre(), dto.getPagadorRazonSocial(),
                new String[]{dto.getPagadorRepPrimerApellido(), dto.getPagadorRepSegundoApellido(),
                        dto.getPagadorRepPrimerNombre(), dto.getPagadorRepSegundoNombre()},
                "de quien realizó el pago");
        r.setPagadorTipoPersona(pagador.tipo());
        r.setPagador(pagador.natural());
        r.setPagadorNombre(pagador.nombre());
        r.setPagadorRepresentante(pagador.representante());
        r.setPagadorRepresentanteLegal(pagador.representante() == null ? null : pagador.representante().completo());
        r.setPagadorTipoDocumento(limpio(dto.getPagadorTipoDocumento()));
        r.setPagadorNumeroDocumento(limpio(dto.getPagadorNumeroDocumento()));
        r.setPagadorCorreo(limpio(dto.getPagadorCorreo()).toLowerCase(Locale.ROOT));
        r.setPagadorTelefono(opcional(dto.getPagadorTelefono()));

        r.setServicioAdquirido(opcional(dto.getServicioAdquirido()));
        r.setNumeroFactura(opcional(dto.getNumeroFactura()));
        r.setMotivo(limpio(dto.getMotivo()));

        // 3. Tercero: la sección es opcional; si se diligencia algo, debe quedar completa
        String[] terceroRep = {dto.getTerceroRepPrimerApellido(), dto.getTerceroRepSegundoApellido(),
                dto.getTerceroRepPrimerNombre(), dto.getTerceroRepSegundoNombre()};
        boolean hayTercero = NombrePersona.alguno(dto.getTerceroPrimerApellido(), dto.getTerceroSegundoApellido(),
                dto.getTerceroPrimerNombre(), dto.getTerceroSegundoNombre(), dto.getTerceroRazonSocial(),
                dto.getTerceroNumeroDocumento()) || NombrePersona.alguno(terceroRep);
        if (hayTercero) {
            Persona tercero = persona(dto.getTerceroTipoPersona(), dto.getTerceroPrimerApellido(), dto.getTerceroSegundoApellido(),
                    dto.getTerceroPrimerNombre(), dto.getTerceroSegundoNombre(), dto.getTerceroRazonSocial(), terceroRep,
                    "del tercero");
            if (!StringUtils.hasText(dto.getTerceroNumeroDocumento()) || dto.getTerceroNumeroDocumento().trim().length() < 3) {
                throw new IllegalArgumentException("Para el pago a un tercero, indique un número de identificación válido.");
            }
            r.setTerceroTipoPersona(tercero.tipo());
            r.setTercero(tercero.natural());
            r.setTerceroNombre(tercero.nombre());
            r.setTerceroRepresentante(tercero.representante());
            r.setTerceroRepresentanteLegal(tercero.representante() == null ? null : tercero.representante().completo());
            r.setTerceroTipoDocumento(opcional(dto.getTerceroTipoDocumento()));
            r.setTerceroNumeroDocumento(limpio(dto.getTerceroNumeroDocumento()));
        }

        // 4. Titular de la cuenta (sin representante legal)
        Persona titular = persona(dto.getTitularTipoPersona(), dto.getTitularPrimerApellido(), dto.getTitularSegundoApellido(),
                dto.getTitularPrimerNombre(), dto.getTitularSegundoNombre(), dto.getTitularRazonSocial(), null,
                "del titular de la cuenta");
        r.setTitularTipoPersona(titular.tipo());
        r.setTitular(titular.natural());
        r.setTitularNombre(titular.nombre());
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
        r.setSede(configuracionService.validarSede(dto.getSede())); // opcional: vacío = «Sin sede»
        r.setOrigen(manual ? Pqrsf.ORIGEN_MANUAL : Pqrsf.ORIGEN_WEB);
        if (manual) {
            r.setRadicadoPor(radicador);
            r.setRadicadoPorNombre(nombreDe(radicador));
        }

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
                manual
                        ? "Radicación manual en el panel SIAU por " + r.getRadicadoPorNombre() + ". Sede: " + r.getSede() + "."
                        : "Radicación inicial a través del formulario web de solicitud de reintegro.",
                manual ? radicador : "PORTAL_WEB_PUBLICO"));
        r = repository.save(r);

        auditoriaService.registrar("REINTEGRO", r.getConsecutivo(),
                manual ? "RADICACION_MANUAL" : "RADICACION", manual ? radicador : r.getPagadorCorreo(), ipOrigen, userAgent,
                String.format("{\"consecutivo\":\"%s\",\"documento\":\"%s\",\"adjuntos\":%d}",
                        r.getConsecutivo(), r.getPagadorNumeroDocumento(), r.getAdjuntos().size()));

        Reintegro radicado = r;
        co.clinicalhouse.pqrsf.util.AlGuardar.ejecutar(() -> {
            emailService.enviarReciboReintegro(radicado);
            emailService.enviarNotificacionReintegroJefeSiau(radicado);
        });

        return ReintegroResponseDTO.de(r, false);
    }

    /** Nombre del funcionario (o su correo si la cuenta no tiene nombre). */
    private String nombreDe(String correo) {
        return usuarioRepository.findByCorreo(correo).map(u -> u.getNombre())
                .filter(StringUtils::hasText).orElse(correo);
    }

    /** Persona de la solicitud ya validada: nombre por partes (natural) o razón social y representante (jurídica). */
    private record Persona(String tipo, NombrePersona natural, String nombre, NombrePersona representante) {
    }

    /**
     * Valida una persona según su tipo.
     *
     * @param representante partes del nombre del representante legal (null si la persona no lleva representante);
     *                      es opcional, pero si se diligencia debe quedar completo
     * @param de            a quién se refiere, para los mensajes (p. ej. "del tercero")
     */
    private static Persona persona(String tipo, String primerApellido, String segundoApellido, String primerNombre,
                                   String segundoNombre, String razonSocial, String[] representante, String de) {
        String t = tipo == null ? "" : tipo.trim().toUpperCase(Locale.ROOT);
        if (TIPO_NATURAL.equals(t)) {
            NombrePersona n = NombrePersona.de(primerApellido, segundoApellido, primerNombre, segundoNombre, de);
            return new Persona(t, n, n.completo(), null);
        }
        if (TIPO_JURIDICA.equals(t)) {
            if (!StringUtils.hasText(razonSocial)) throw new IllegalArgumentException("Ingrese la razón social " + de + ".");
            NombrePersona rep = representante != null && NombrePersona.alguno(representante)
                    ? NombrePersona.de(representante[0], representante[1], representante[2], representante[3],
                    "del representante legal " + de)
                    : null;
            return new Persona(t, null, razonSocial.trim().replaceAll("\\s+", " "), rep);
        }
        throw new IllegalArgumentException("Indique el tipo de persona " + de + " (natural o jurídica).");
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
    private String siguienteConsecutivo(String elegido) {
        return consecutivos.siguienteCon(elegido, ConsecutivoService.REINTEGRO, repository::findMayorConsecutivo, c -> repository.findByConsecutivo(c).isPresent());
    }

    // =====================================================================
    // PANEL SIAU
    // =====================================================================

    @Transactional(readOnly = true)
    public Page<ReintegroResponseDTO> listar(String estado, String responsable, String sede, String termino, int page, int size,
                                             java.util.Set<String> alcance) {
        Specification<Reintegro> spec = (root, q, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            Predicate porAlcance = AlcanceSedes.predicado(cb, root.get("sede"), alcance);
            if (porAlcance != null) ps.add(porAlcance);
            if (StringUtils.hasText(sede) && !"todos".equalsIgnoreCase(sede)) {
                ps.add("sin-sede".equalsIgnoreCase(sede.trim())
                        ? cb.or(cb.isNull(root.get("sede")), cb.equal(cb.trim(root.get("sede")), ""))
                        : cb.equal(cb.lower(root.get("sede")), sede.trim().toLowerCase(Locale.ROOT)));
            }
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
                        cb.like(cb.lower(cb.coalesce(root.get("consecutivoRespuesta"), "")), like),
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
    public Map<String, Long> estadisticas(java.util.Set<String> alcance) {
        long total = contar(alcance, null);
        long solucionados = contar(alcance, "solucionado");
        long verde = 0, amarillo = 0, rojo = 0, nuevos = 0;
        for (Object[] r : repository.findAbiertos()) {
            if (!AlcanceSedes.visible(alcance, (String) r[1])) continue;
            SlaPolicy.Semaforo color = SlaPolicy.urgenciaReintegro(null, (java.time.LocalDateTime) r[0]);
            if (color != SlaPolicy.Semaforo.ROJO && "radicado".equalsIgnoreCase((String) r[2])) nuevos++;
            switch (color) {
                case ROJO -> rojo++;
                case AMARILLO -> amarillo++;
                default -> verde++;
            }
        }
        return Map.of("total", total, "pendientes", total - solucionados, "nuevos", nuevos,
                "verde", verde, "amarillo", amarillo, "rojo", rojo);
    }

    @Transactional
    public ReintegroResponseDTO detalle(Long id, String usuario, String ip) {
        Reintegro r = buscar(id);
        auditoriaService.registrar("REINTEGRO", r.getConsecutivo(), "CONSULTA_DETALLE", usuario, ip, null, null);
        return ReintegroResponseDTO.de(r, true);
    }

    /** Deja en la trazabilidad que el usuario descargó la solicitud (no cambia su fecha de actualización). */
    @Transactional
    public ReintegroResponseDTO registrarDescarga(Long id, String formato, String usuario, String ip, String userAgent) {
        FormatoDescarga f = FormatoDescarga.de(formato);
        Reintegro r = buscar(id);
        r.addTraza(new ReintegroTraza(r.getEstado(), r.getEstado(), f.descripcion(), usuario));
        repository.saveAndFlush(r);
        auditoriaService.registrar("REINTEGRO", r.getConsecutivo(), f.accion(), usuario, ip, userAgent, null);
        return ReintegroResponseDTO.de(r, true);
    }

    /** Repite completo el correo a la jefe del SIAU, con los documentos de la solicitud, y lo deja en la trazabilidad. Devuelve el mensaje para el funcionario. */
    @Transactional
    public String reenviarAviso(Long id, String usuario, String ip, String userAgent) {
        Reintegro r = buscar(id);
        EmailService.Reenvio e = emailService.reenviarAvisoReintegro(r);
        String nota = e.descripcion();
        r.addTraza(new ReintegroTraza(r.getEstado(), r.getEstado(), nota, usuario));
        repository.saveAndFlush(r);
        auditoriaService.registrar("REINTEGRO", r.getConsecutivo(), "REENVIO_AVISO", usuario, ip, userAgent,
                new CambiosAuditoria().dato("destino", e.destino()).dato("documentos", e.enviados()).json());
        return nota;
    }

    @Transactional
    public ReintegroResponseDTO cambiarEstado(Long id, String nuevoEstado, String observacion,
                                              String usuario, String ip, String userAgent) {
        String nuevo = nuevoEstado == null ? "" : nuevoEstado.trim().toLowerCase(Locale.ROOT).replace('_', ' ');
        if (!ESTADOS.contains(nuevo)) throw new IllegalArgumentException("Estado no válido: " + nuevoEstado);
        Reintegro r = paraCambiar(id);
        String anterior = r.getEstado();
        if ("solucionado".equalsIgnoreCase(anterior)) {
            throw new IllegalArgumentException("La solicitud " + r.getConsecutivo() + " ya está solucionada y su estado no se puede modificar.");
        }
        if (nuevo.equalsIgnoreCase(anterior)) return ReintegroResponseDTO.de(r, true);

        r.setEstado(nuevo);
        r.setFechaActualizacion(LocalDateTime.now());
        String nota = opcional(observacion);
        if ("solucionado".equals(nuevo)) {
            r.setConsecutivoRespuesta(salidas.numerarRespuesta(co.clinicalhouse.pqrsf.model.Salida.REINTEGRO, r.getConsecutivo(), r.getSede(), r.getPagadorCorreo(), usuario));
            nota = (nota == null ? "" : nota + " | ") + "Consecutivo de respuesta: " + r.getConsecutivoRespuesta();
        }
        r.addTraza(new ReintegroTraza(anterior, nuevo, nota, usuario));
        repository.save(r);

        auditoriaService.registrar("REINTEGRO", r.getConsecutivo(), "CAMBIO_ESTADO", usuario, ip, userAgent,
                new CambiosAuditoria()
                        .dato("estadoAnterior", anterior)
                        .dato("nuevoEstado", nuevo)
                        .dato("consecutivoRespuesta", r.getConsecutivoRespuesta())
                        .dato("observacion", opcional(observacion))
                        .json());
        Reintegro cambiado = r;
        co.clinicalhouse.pqrsf.util.AlGuardar.ejecutar(() -> emailService.enviarCambioEstadoReintegro(cambiado, anterior, nuevo, observacion));
        return ReintegroResponseDTO.de(r, true);
    }

    @Transactional
    public ReintegroResponseDTO asignarResponsable(Long id, String responsable, String usuario, String ip, String userAgent) {
        String nombre = StringUtils.hasText(responsable) ? responsable.trim() : SIN_ASIGNAR;
        Reintegro r = paraCambiar(id);
        String anterior = r.getResponsableAsignado();
        if (nombre.equalsIgnoreCase(anterior)) return ReintegroResponseDTO.de(r, true);
        if (!SIN_ASIGNAR.equalsIgnoreCase(nombre) && usuarioRepository.findByActivoTrueOrderByNombreAsc().stream()
                .noneMatch(u -> u.getNombre().equalsIgnoreCase(nombre))) {
            throw new IllegalArgumentException("El responsable debe ser un funcionario activo registrado en Usuarios.");
        }

        r.setResponsableAsignado(nombre);
        r.setFechaActualizacion(LocalDateTime.now());
        r.addTraza(new ReintegroTraza(r.getEstado(), r.getEstado(), "Responsable asignado: " + nombre + ".", usuario));
        repository.save(r);

        auditoriaService.registrar("REINTEGRO", r.getConsecutivo(), "ASIGNACION_RESPONSABLE", usuario, ip, userAgent,
                new CambiosAuditoria()
                        .dato("responsableAnterior", anterior)
                        .dato("nuevoResponsable", nombre)
                        .json());
        return ReintegroResponseDTO.de(r, true);
    }

    /** Cuenta los reintegros visibles para el usuario (opcionalmente de un estado). */
    private long contar(java.util.Set<String> alcance, String estado) {
        return repository.count((root, q, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            Predicate porAlcance = AlcanceSedes.predicado(cb, root.get("sede"), alcance);
            if (porAlcance != null) ps.add(porAlcance);
            if (estado != null) ps.add(cb.equal(cb.lower(root.get("estado")), estado));
            return cb.and(ps.toArray(new Predicate[0]));
        });
    }

    /** Sede del reintegro (para validar que el usuario lo pueda ver). */
    @Transactional(readOnly = true)
    public String sedeDe(Long id) {
        return buscar(id).getSede();
    }

    @Transactional
    public ReintegroResponseDTO asignarSede(Long id, String sede, String usuario, String ip, String userAgent) {
        Reintegro r = buscar(id);
        String nueva = configuracionService.validarSede(sede);
        String anterior = r.getSede();
        if (java.util.Objects.equals(anterior, nueva)) return ReintegroResponseDTO.de(r, true);

        r.setSede(nueva);
        salidas.moverDeSede(r.getConsecutivoRespuesta(), nueva);
        r.setFechaActualizacion(LocalDateTime.now());
        r.addTraza(new ReintegroTraza(r.getEstado(), r.getEstado(),
                nueva == null ? "Se quitó la sede (" + anterior + ")." : "Sede: " + nueva + (anterior != null ? " (antes: " + anterior + ")" : "") + ".",
                usuario));
        repository.save(r);

        auditoriaService.registrar("REINTEGRO", r.getConsecutivo(), "ASIGNACION_SEDE", usuario, ip, userAgent,
                new CambiosAuditoria().cambio("Sede", anterior, nueva).json());
        return ReintegroResponseDTO.de(r, true);
    }

    /**
     * Soluciona el reintegro con una respuesta al solicitante y, si se quiere, archivos (el comprobante del pago, por ejemplo).
     * Si el correo no sale, no se guarda nada ni se gasta el consecutivo.
     */
    @Transactional
    public ReintegroResponseDTO solucionar(Long id, String respuesta, List<MultipartFile> files, String usuario, String ip, String userAgent) {
        String mensaje = respuesta == null ? "" : respuesta.trim();
        if (mensaje.length() < 10) throw new IllegalArgumentException("Escriba la respuesta para el solicitante (al menos 10 caracteres).");
        List<MultipartFile> lista = files == null ? List.of() : files.stream().filter(f -> f != null && !f.isEmpty()).toList();
        fileStorageService.validarArchivos(lista);
        if (lista.stream().mapToLong(MultipartFile::getSize).sum() > SalidaService.MAX_BYTES) {
            throw new IllegalArgumentException("Los archivos suman más de 15 MB y el correo no los recibiría. Envíe menos archivos o más livianos.");
        }
        Reintegro r = paraCambiar(id);
        String anterior = r.getEstado();
        if ("solucionado".equalsIgnoreCase(anterior)) {
            throw new IllegalArgumentException("La solicitud " + r.getConsecutivo() + " ya está solucionada y su estado no se puede modificar.");
        }
        if (r.getPagadorCorreo() == null || !r.getPagadorCorreo().contains("@")) {
            throw new IllegalArgumentException("La solicitud no tiene un correo válido para responder.");
        }

        r.setEstado("solucionado");
        r.setFechaActualizacion(LocalDateTime.now());
        r.setConsecutivoRespuesta(salidas.numerarRespuesta(co.clinicalhouse.pqrsf.model.Salida.REINTEGRO, r.getConsecutivo(), r.getSede(), r.getPagadorCorreo(), usuario));
        String asunto = "Respuesta a su solicitud de reintegro " + r.getConsecutivo() + " - IPS Clinical House";
        List<ReintegroAdjunto> enviados = new ArrayList<>();
        boolean salio;
        try {
            for (MultipartFile f : lista) {
                // Algunos navegadores mandan la ruta completa: solo interesa el nombre
                String nombre = f.getOriginalFilename() == null ? "archivo" : f.getOriginalFilename().replaceAll(".*[/\\\\]", "").replaceAll("\\p{Cntrl}", "");
                String almacenado = fileStorageService.guardarArchivo(f, "resp_");
                ReintegroAdjunto a = new ReintegroAdjunto(ReintegroAdjunto.RESPUESTA, nombre, almacenado,
                        fileStorageService.getRutaAlmacenamiento().resolve(almacenado).toString(),
                        f.getContentType() != null ? f.getContentType() : "application/octet-stream", f.getSize());
                enviados.add(a);
                r.addAdjunto(a);
            }
            r.addTraza(new ReintegroTraza(anterior, "solucionado", "Respuesta enviada por correo a " + r.getPagadorCorreo()
                    + " | Consecutivo de respuesta: " + r.getConsecutivoRespuesta()
                    + (enviados.isEmpty() ? "" : " | Archivos enviados: " + String.join(", ", enviados.stream().map(ReintegroAdjunto::getNombreOriginal).toList()))
                    + " | " + (mensaje.length() > 500 ? mensaje.substring(0, 500) + "…" : mensaje), usuario)
                    .conRespuesta(r.getPagadorCorreo(), asunto, mensaje));
            repository.saveAndFlush(r); // antes de enviar: lo que no se pueda guardar, que no salga
            salio = emailService.enviarSolucionReintegro(r, asunto, mensaje, co.clinicalhouse.pqrsf.mail.Firma.de(usuarioRepository.findByCorreo(usuario).orElse(null)), enviados);
        } catch (RuntimeException e) {
            enviados.forEach(a -> new java.io.File(a.getRutaAlmacenamiento()).delete());
            throw e;
        }
        auditoriaService.registrar("REINTEGRO", r.getConsecutivo(), "CAMBIO_ESTADO", usuario, ip, userAgent,
                new CambiosAuditoria()
                        .dato("estadoAnterior", anterior)
                        .dato("nuevoEstado", "solucionado")
                        .dato("consecutivoRespuesta", r.getConsecutivoRespuesta())
                        .dato("destino", r.getPagadorCorreo()).dato("smtp", salio)
                        .dato("archivos", enviados.isEmpty() ? null : String.join(", ", enviados.stream().map(ReintegroAdjunto::getNombreOriginal).toList()))
                        .json());
        return ReintegroResponseDTO.de(r, true);
    }

    /** Reservado hasta terminar el cambio, para que dos personas a la vez no lo cierren ni avisen dos veces. */
    private Reintegro paraCambiar(Long id) {
        Reintegro r = buscar(id);
        em.lock(r, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE); // espera el turno…
        em.refresh(r); // …y lee lo que haya cambiado mientras tanto
        return r;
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
