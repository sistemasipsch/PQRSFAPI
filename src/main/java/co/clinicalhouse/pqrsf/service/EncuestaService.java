package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.EncuestaRequestDTO;
import co.clinicalhouse.pqrsf.dto.EncuestaResponseDTO;
import co.clinicalhouse.pqrsf.model.EncuestaSatisfaccion;
import co.clinicalhouse.pqrsf.model.NombrePersona;
import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.repository.EncuestaSatisfaccionRepository;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.security.AlcanceSedes;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Encuesta de satisfacción: registro desde el formulario público y consulta de resultados en el panel SIAU.
 */
@Service
public class EncuestaService {

    /** Opciones de respuesta, con el texto exacto del formato de la encuesta. */
    public static final List<String> OPCIONES_ATENCION = List.of("muy bueno", "bueno", "por mejorar");
    public static final List<String> OPCIONES_EXPERIENCIA = List.of("muy buena", "buena", "regular", "mala", "muy mala");
    public static final List<String> OPCIONES_RECOMENDARIA = List.of(
            "definitivamente si", "probablemente si", "probablemente no", "definitivamente no");

    private final EncuestaSatisfaccionRepository repository;
    private final AuditoriaService auditoriaService;
    private final EmailService emailService;
    private final UsuarioRepository usuarioRepository;
    private final ConfiguracionService configuracionService;
    private final ConsecutivoService consecutivos;

    public EncuestaService(EncuestaSatisfaccionRepository repository, AuditoriaService auditoriaService,
                           EmailService emailService, UsuarioRepository usuarioRepository,
                           ConfiguracionService configuracionService, ConsecutivoService consecutivos) {
        this.consecutivos = consecutivos;
        this.configuracionService = configuracionService;
        this.repository = repository;
        this.auditoriaService = auditoriaService;
        this.emailService = emailService;
        this.usuarioRepository = usuarioRepository;
    }

    // =====================================================================
    // REGISTRO (FORMULARIO PÚBLICO Y RADICACIÓN MANUAL)
    // =====================================================================

    @Transactional
    public EncuestaResponseDTO registrar(EncuestaRequestDTO dto, String ipOrigen, String userAgent) {
        return guardar(dto, null, ipOrigen, userAgent);
    }

    /** Registro manual: un funcionario pasa al sistema la encuesta que respondió el paciente. */
    @Transactional
    public EncuestaResponseDTO registrarManual(EncuestaRequestDTO dto, String radicador, String ipOrigen, String userAgent) {
        return guardar(dto, radicador, ipOrigen, userAgent);
    }

    /** Registro común. {@code radicador}: correo del funcionario en el registro manual, o null si llega del formulario web. */
    private EncuestaResponseDTO guardar(EncuestaRequestDTO dto, String radicador, String ipOrigen, String userAgent) {
        boolean manual = radicador != null;
        if (!manual && !Boolean.TRUE.equals(dto.getNoSoyRobot())) {
            throw new IllegalArgumentException("Marque la casilla «No soy un robot» para enviar la encuesta.");
        }
        if (!Boolean.TRUE.equals(dto.getAceptaTratamientoDatos())) {
            throw new IllegalArgumentException("Para enviar la encuesta debe aceptar el tratamiento de sus datos personales.");
        }

        EncuestaSatisfaccion e = new EncuestaSatisfaccion();
        e.setFechaRegistro(LocalDateTime.now());
        e.setPaciente(NombrePersona.de(dto.getPacientePrimerApellido(), dto.getPacienteSegundoApellido(),
                dto.getPacientePrimerNombre(), dto.getPacienteSegundoNombre(), "del paciente"));
        e.setTipoDocumento(limpio(dto.getTipoDocumento()));
        e.setDocumento(limpio(dto.getDocumento()));
        e.setTelefono(limpio(dto.getTelefono()));
        e.setEntidad(limpio(dto.getEntidad()));
        e.setSede(configuracionService.validarSede(dto.getSede())); // debe ser una sede activa del catálogo
        e.setServicio(limpio(dto.getServicio()));
        e.setProfesional(limpio(dto.getProfesional()));

        e.setAtencionAsistencial(opcion(dto.getAtencionAsistencial(), OPCIONES_ATENCION,
                "la atención recibida por parte del personal asistencial"));
        e.setAtencionAsistencial2(opcion(dto.getAtencionAsistencial2(), OPCIONES_ATENCION,
                "la atención recibida por parte del personal asistencial (segunda pregunta)"));
        e.setCanales(StringUtils.hasText(dto.getCanales())
                ? opcion(dto.getCanales(), OPCIONES_ATENCION, "los canales de acceso a los servicios")
                : null);
        e.setExperienciaGlobal(opcion(dto.getExperienciaGlobal(), OPCIONES_EXPERIENCIA, "su experiencia global"));
        e.setRecomendaria(opcion(dto.getRecomendaria(), OPCIONES_RECOMENDARIA, "si recomendaría los servicios"));

        e.setServicioMejorar(limpio(dto.getServicioMejorar()));
        e.setExpectativas(opcional(dto.getExpectativas()));
        e.setAceptaTratamientoDatos(true);
        e.setIpOrigen(ipOrigen);
        e.setOrigen(manual ? Pqrsf.ORIGEN_MANUAL : Pqrsf.ORIGEN_WEB);
        if (manual) {
            e.setRadicadoPor(radicador);
            e.setRadicadoPorNombre(nombreDe(radicador));
        }
        e.setConsecutivo(consecutivos.siguienteCon(manual ? dto.getSerie() : null, ConsecutivoService.SATISFACCION, repository::findMayorConsecutivo, repository::existsByConsecutivo));
        e = repository.save(e);

        auditoriaService.registrar("ENCUESTA", e.getConsecutivo(), manual ? "REGISTRO_MANUAL" : "REGISTRO",
                manual ? radicador : "PORTAL_WEB_PUBLICO", ipOrigen, userAgent,
                String.format("{\"sede\":\"%s\",\"servicio\":\"%s\"}", json(e.getSede()), json(e.getServicio())));
        EncuestaSatisfaccion guardada = e;
        co.clinicalhouse.pqrsf.util.AlGuardar.ejecutar(() -> emailService.enviarNotificacionEncuestaJefeSiau(guardada));
        return EncuestaResponseDTO.de(e);
    }

    /** Al arrancar: numera las encuestas anteriores a los consecutivos, cada una en su año y en el orden en que llegaron. */
    @Transactional
    public void numerarAnteriores() {
        for (EncuestaSatisfaccion e : repository.findByConsecutivoIsNullOrderByFechaRegistroAscIdAsc()) {
            e.setConsecutivo(consecutivos.siguiente(ConsecutivoService.SATISFACCION, e.getFechaRegistro().getYear(),
                    repository::findMayorConsecutivo, repository::existsByConsecutivo));
            repository.saveAndFlush(e);
        }
    }

    /** Nombre del funcionario (o su correo si la cuenta no tiene nombre). */
    private String nombreDe(String correo) {
        return usuarioRepository.findByCorreo(correo).map(u -> u.getNombre())
                .filter(StringUtils::hasText).orElse(correo);
    }

    /** Valida que la respuesta sea una de las opciones del formato y la devuelve normalizada. */
    private static String opcion(String valor, List<String> opciones, String pregunta) {
        String v = valor == null ? "" : valor.trim().toLowerCase(Locale.ROOT)
                .replace('í', 'i').replace('á', 'a').replace('é', 'e').replace('ó', 'o').replace('ú', 'u');
        if (!opciones.contains(v)) {
            throw new IllegalArgumentException("Seleccione una opción válida para " + pregunta + ".");
        }
        return v;
    }

    // =====================================================================
    // INDICADOR DE ENCUESTAS NUEVAS (por usuario)
    // =====================================================================

    /**
     * Encuestas recibidas desde la última vez que el usuario abrió el módulo.
     * vistaHastaId: id de la última encuesta que ya vio (0 si nunca lo ha abierto).
     */
    @Transactional(readOnly = true)
    public Map<String, Object> notificaciones(String correo, java.util.Set<String> alcance) {
        long vistaHasta = usuarioRepository.findByCorreo(correo)
                .map(u -> u.getEncuestaVistaHastaId() == null ? 0L : u.getEncuestaVistaHastaId()).orElse(0L);
        Map<String, Object> r = new LinkedHashMap<>();
        // Solo cuentan las encuestas de las sedes que ve el usuario
        r.put("nuevas", repository.count((root, q, cb) -> {
            Predicate nueva = cb.greaterThan(root.get("id"), vistaHasta);
            Predicate porAlcance = AlcanceSedes.predicado(cb, root.get("sede"), alcance);
            return porAlcance == null ? nueva : cb.and(nueva, porAlcance);
        }));
        r.put("vistaHastaId", vistaHasta);
        return r;
    }

    /** El usuario abrió el módulo: todas las encuestas recibidas hasta ahora quedan vistas. */
    @Transactional
    public Map<String, Object> marcarVistas(String correo, java.util.Set<String> alcance) {
        Map<String, Object> r = new LinkedHashMap<>(notificaciones(correo, alcance));
        usuarioRepository.marcarEncuestasVistas(correo, repository.ultimoId());
        r.put("nuevas", 0L);
        return r;
    }

    // =====================================================================
    // PANEL SIAU
    // =====================================================================

    private static Specification<EncuestaSatisfaccion> filtro(LocalDate desde, LocalDate hasta, String sede,
                                                             String servicio, String termino, java.util.Set<String> alcance) {
        return (root, q, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            Predicate porAlcance = AlcanceSedes.predicado(cb, root.get("sede"), alcance);
            if (porAlcance != null) ps.add(porAlcance);
            if (desde != null) ps.add(cb.greaterThanOrEqualTo(root.get("fechaRegistro"), desde.atStartOfDay()));
            if (hasta != null) ps.add(cb.lessThan(root.get("fechaRegistro"), hasta.plusDays(1).atStartOfDay()));
            if (StringUtils.hasText(sede) && !"todos".equalsIgnoreCase(sede)) {
                ps.add(cb.equal(cb.lower(root.get("sede")), sede.trim().toLowerCase(Locale.ROOT)));
            }
            if (StringUtils.hasText(servicio) && !"todos".equalsIgnoreCase(servicio)) {
                ps.add(cb.equal(cb.lower(root.get("servicio")), servicio.trim().toLowerCase(Locale.ROOT)));
            }
            if (StringUtils.hasText(termino)) {
                String like = "%" + termino.trim().toLowerCase(Locale.ROOT) + "%";
                ps.add(cb.or(
                        cb.like(cb.lower(root.get("consecutivo")), like),
                        cb.like(cb.lower(root.get("pacienteNombre")), like),
                        cb.like(cb.lower(root.get("documento")), like),
                        cb.like(cb.lower(root.get("profesional")), like),
                        cb.like(cb.lower(root.get("entidad")), like)));
            }
            return cb.and(ps.toArray(new Predicate[0]));
        };
    }

    @Transactional(readOnly = true)
    public Page<EncuestaResponseDTO> listar(LocalDate desde, LocalDate hasta, String sede, String servicio,
                                            String termino, int page, int size, java.util.Set<String> alcance) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200),
                Sort.by(Sort.Direction.DESC, "id"));
        return repository.findAll(filtro(desde, hasta, sede, servicio, termino, alcance), pageable).map(EncuestaResponseDTO::de);
    }

    /** Todas las encuestas del filtro (para exportar a CSV). */
    @Transactional(readOnly = true)
    public List<EncuestaResponseDTO> exportar(LocalDate desde, LocalDate hasta, String sede, String servicio,
                                              java.util.Set<String> alcance) {
        return repository.findAll(filtro(desde, hasta, sede, servicio, null, alcance), Sort.by(Sort.Direction.DESC, "id"))
                .stream().map(EncuestaResponseDTO::de).toList();
    }

    /**
     * Resultados agregados: total de encuestas y, por cada pregunta cerrada, cuántas personas eligieron cada opción.
     * Incluye además los conteos por sede, servicio y entidad.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> resumen(LocalDate desde, LocalDate hasta, String sede, String servicio,
                                       java.util.Set<String> alcance) {
        List<EncuestaSatisfaccion> todas = repository.findAll(filtro(desde, hasta, sede, servicio, null, alcance));

        Map<String, Object> preguntas = new LinkedHashMap<>();
        preguntas.put("atencionAsistencial", conteo(todas, EncuestaSatisfaccion::getAtencionAsistencial, OPCIONES_ATENCION));
        preguntas.put("atencionAsistencial2", conteo(todas, EncuestaSatisfaccion::getAtencionAsistencial2, OPCIONES_ATENCION));
        preguntas.put("canales", conteo(todas, EncuestaSatisfaccion::getCanales, OPCIONES_ATENCION));
        preguntas.put("experienciaGlobal", conteo(todas, EncuestaSatisfaccion::getExperienciaGlobal, OPCIONES_EXPERIENCIA));
        preguntas.put("recomendaria", conteo(todas, EncuestaSatisfaccion::getRecomendaria, OPCIONES_RECOMENDARIA));

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("total", todas.size());
        r.put("preguntas", preguntas);
        r.put("porSede", agrupar(todas, EncuestaSatisfaccion::getSede));
        r.put("porServicio", agrupar(todas, EncuestaSatisfaccion::getServicio));
        r.put("porEntidad", agrupar(todas, EncuestaSatisfaccion::getEntidad));
        return r;
    }

    /** Opción → cantidad, en el orden del formato (incluye las opciones sin respuestas, con 0). */
    private static Map<String, Long> conteo(List<EncuestaSatisfaccion> lista, Function<EncuestaSatisfaccion, String> campo,
                                            List<String> opciones) {
        Map<String, Long> m = new LinkedHashMap<>();
        opciones.forEach(o -> m.put(o, 0L));
        for (EncuestaSatisfaccion e : lista) {
            String v = campo.apply(e);
            if (v != null && m.containsKey(v)) m.merge(v, 1L, Long::sum);
        }
        return m;
    }

    private static Map<String, Long> agrupar(List<EncuestaSatisfaccion> lista, Function<EncuestaSatisfaccion, String> campo) {
        Map<String, Long> m = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (EncuestaSatisfaccion e : lista) {
            String v = campo.apply(e);
            if (StringUtils.hasText(v)) m.merge(v.trim(), 1L, Long::sum);
        }
        return m;
    }

    private static String limpio(String s) {
        return s == null ? "" : s.trim();
    }

    private static String opcional(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String json(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "'");
    }
}
