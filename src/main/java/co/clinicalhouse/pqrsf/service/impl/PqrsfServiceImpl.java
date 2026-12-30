package co.clinicalhouse.pqrsf.service.impl;

import co.clinicalhouse.pqrsf.dto.*;
import co.clinicalhouse.pqrsf.model.NombrePersona;
import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.model.PqrsfAdjunto;
import co.clinicalhouse.pqrsf.model.TrazaPqrsf;
import co.clinicalhouse.pqrsf.repository.PqrsfAdjuntoRepository;
import co.clinicalhouse.pqrsf.repository.PqrsfRepository;
import co.clinicalhouse.pqrsf.repository.TrazaPqrsfRepository;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.sla.SlaPolicy;
import co.clinicalhouse.pqrsf.service.DatosCorreo;
import co.clinicalhouse.pqrsf.service.AuditoriaService;
import co.clinicalhouse.pqrsf.service.EmailService;
import co.clinicalhouse.pqrsf.service.FileStorageService;
import co.clinicalhouse.pqrsf.service.PqrsfService;
import co.clinicalhouse.pqrsf.service.RecepcionCorreo;
import co.clinicalhouse.pqrsf.security.AlcanceSedes;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import co.clinicalhouse.pqrsf.service.FormatoDescarga;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class PqrsfServiceImpl implements PqrsfService {

    private final PqrsfRepository pqrsfRepository;
    private final PqrsfAdjuntoRepository adjuntoRepository;
    private final TrazaPqrsfRepository trazaRepository;
    private final FileStorageService fileStorageService;
    private final EmailService emailService;
    private final AuditoriaService auditoriaService;
    private final UsuarioRepository usuarioRepository;
    private final co.clinicalhouse.pqrsf.service.ConfiguracionService configuracionService;
    private final co.clinicalhouse.pqrsf.service.ConsecutivoService consecutivos;
    private final co.clinicalhouse.pqrsf.service.SalidaService salidas;

    public static final String SIN_ASIGNAR = "Sin asignar";
    /** Al viajar por correo los archivos crecen un tercio, y Gmail y Outlook rechazan los mensajes de más de 20 a 25 MB. */
    private static final long MAX_RESPUESTA_BYTES = 15L * 1024 * 1024;

    private static final List<String> ESTADOS_VALIDOS = List.of("radicado", "revisado", "en proceso", "solucionado");

    @Autowired
    public PqrsfServiceImpl(PqrsfRepository pqrsfRepository,
                            PqrsfAdjuntoRepository adjuntoRepository,
                            TrazaPqrsfRepository trazaRepository,
                            FileStorageService fileStorageService,
                            EmailService emailService,
                            AuditoriaService auditoriaService,
                            UsuarioRepository usuarioRepository,
                            co.clinicalhouse.pqrsf.service.ConfiguracionService configuracionService,
                            co.clinicalhouse.pqrsf.service.ConsecutivoService consecutivos,
                            co.clinicalhouse.pqrsf.service.SalidaService salidas) {
        this.salidas = salidas;
        this.consecutivos = consecutivos;
        this.configuracionService = configuracionService;
        this.pqrsfRepository = pqrsfRepository;
        this.adjuntoRepository = adjuntoRepository;
        this.trazaRepository = trazaRepository;
        this.fileStorageService = fileStorageService;
        this.emailService = emailService;
        this.auditoriaService = auditoriaService;
        this.usuarioRepository = usuarioRepository;
    }

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager em;

    /**
     * La solicitud, reservada hasta terminar el cambio: si dos personas la modifican a la vez, la segunda espera y ve
     * lo que hizo la primera (así no se cierra ni se avisa dos veces).
     */
    private Pqrsf paraCambiar(Long id) {
        Pqrsf pqrsf = pqrsfRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("PQRSF no encontrada con ID: " + id));
        em.lock(pqrsf, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE); // espera el turno…
        em.refresh(pqrsf); // …y lee lo que haya cambiado mientras tanto
        return pqrsf;
    }

    /** Normaliza "en_proceso" / "En Proceso" → "en proceso". */
    private static String normalizarEstado(String estado) {
        return estado == null ? "" : estado.trim().toLowerCase().replace('_', ' ');
    }

    /**
     * Una solicitud marcada como SOLUCIONADA queda cerrada: su estado ya no se puede cambiar
     * (la traza conserva quién y cuándo la solucionó).
     */
    private static void validarNoSolucionada(Pqrsf p) {
        if ("solucionado".equals(normalizarEstado(p.getEstado()))) {
            throw new IllegalArgumentException("La solicitud " + p.getConsecutivo()
                    + " ya fue marcada como Solucionada y su estado no se puede modificar.");
        }
    }

    /** Guarda quién asignó el área actual y cuándo (si se quitó el área, se limpia; la traza conserva el historial). */
    private void registrarAsignacionArea(Pqrsf p, String usuario) {
        boolean conArea = p.getArea() != null;
        p.setAreaAsignadaPor(conArea ? usuario : null);
        p.setAreaAsignadaPorNombre(conArea ? nombreDe(usuario) : null);
        p.setFechaAsignacionArea(conArea ? LocalDateTime.now() : null);
    }

    /** Nombre del funcionario a partir de su correo (el correo mismo si no se encuentra). */
    private String nombreDe(String correo) {
        return usuarioRepository.findByCorreo(correo).map(u -> u.getNombre()).orElse(correo);
    }

    private static String resumir(String texto, int max) {
        String t = texto == null ? "" : texto.trim();
        return t.length() > max ? t.substring(0, max) + "…" : t;
    }

    @Override
    @Transactional
    public PqrsfResponseDTO asignarArea(Long id, String area, String usuarioResponsable, String ipOrigen, String userAgent) {
        Pqrsf pqrsf = pqrsfRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("PQRSF no encontrada con ID: " + id));
        String nueva = configuracionService.validarAreaEnSedes(area,
                pqrsf.getSede() == null ? List.of() : List.of(pqrsf.getSede()));
        String anterior = pqrsf.getArea();
        if (java.util.Objects.equals(anterior, nueva)) return mapearADTO(pqrsf);

        pqrsf.setArea(nueva);
        registrarAsignacionArea(pqrsf, usuarioResponsable);
        pqrsf.setFechaActualizacion(LocalDateTime.now());
        pqrsf = pqrsfRepository.save(pqrsf);

        TrazaPqrsf traza = new TrazaPqrsf(pqrsf, pqrsf.getEstado(), pqrsf.getEstado(),
                nueva == null ? "Se quitó el área involucrada (" + anterior + ")." : "Área involucrada: " + nueva
                        + (anterior != null ? " (antes: " + anterior + ")" : ""),
                usuarioResponsable);
        trazaRepository.save(traza);
        pqrsf.addTraza(traza);

        auditoriaService.registrar("PQRSF", pqrsf.getConsecutivo(), "ASIGNACION_AREA", usuarioResponsable, ipOrigen, userAgent,
                new co.clinicalhouse.pqrsf.service.CambiosAuditoria()
                        .dato("areaAnterior", anterior == null ? "" : anterior).dato("nuevaArea", nueva == null ? "" : nueva).json());
        return mapearADTO(pqrsf);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PqrsfResponseDTO> exportar(String fechaDesdeStr, String fechaHastaStr, java.util.Set<String> alcance) {
        LocalDate desde = fechaDesdeStr != null && !fechaDesdeStr.isBlank() ? LocalDate.parse(fechaDesdeStr.trim()) : null;
        LocalDate hasta = fechaHastaStr != null && !fechaHastaStr.isBlank() ? LocalDate.parse(fechaHastaStr.trim()) : null;
        return pqrsfRepository.findAll().stream()
                .filter(p -> AlcanceSedes.visible(alcance, p.getSede()))
                .filter(p -> {
                    LocalDate f = p.getFechaRadicacion().toLocalDate();
                    return (desde == null || !f.isBefore(desde)) && (hasta == null || !f.isAfter(hasta));
                })
                .sorted((a, b) -> b.getFechaRadicacion().compareTo(a.getFechaRadicacion()))
                .map(this::mapearADTO)
                .toList();
    }

    @Override
    @Transactional
    public synchronized PqrsfResponseDTO radicar(PqrsfRequestDTO dto, List<MultipartFile> files,
                                                 String ipOrigen, String userAgent) {
        return registrarSolicitud(dto, files, null, null, null, ipOrigen, userAgent);
    }

    @Override
    @Transactional
    public synchronized PqrsfResponseDTO radicarCorreo(PqrsfRequestDTO dto, List<MultipartFile> files, RecepcionCorreo correo,
                                                       String ipOrigen, String userAgent) {
        return registrarSolicitud(dto, files, null, null, correo, ipOrigen, userAgent);
    }

    /** Datos que se pueden completar en una solicitud recibida por correo: nombre para la auditoría, largo y si es obligatorio. */
    @Override
    @Transactional
    public PqrsfResponseDTO completarDatos(Long id, Map<String, String> datos, String usuarioResponsable, String ipOrigen, String userAgent) {
        Pqrsf pqrsf = pqrsfRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("PQRSF no encontrada con ID: " + id));
        if (!Pqrsf.ORIGEN_CORREO.equals(pqrsf.getOrigen())) {
            throw new IllegalArgumentException("Solo se pueden completar los datos de las solicitudes que llegaron por correo.");
        }
        validarNoSolucionada(pqrsf);

        org.springframework.beans.BeanWrapperImpl campos = new org.springframework.beans.BeanWrapperImpl(pqrsf);
        var auditoria = new co.clinicalhouse.pqrsf.service.CambiosAuditoria().dato("consecutivo", pqrsf.getConsecutivo());
        List<String> cambiados = new ArrayList<>();
        DatosCorreo.revisar(datos, false).forEach((campo, valor) -> {
            Object antes = campos.getPropertyValue(campo);
            if (valor.equals(antes == null ? "" : antes)) return;
            campos.setPropertyValue(campo, valor);
            auditoria.cambio(DatosCorreo.nombre(campo), antes, valor);
            cambiados.add(DatosCorreo.nombre(campo));
        });
        String comunicacion = DatosCorreo.comunicacion(datos);
        for (String q : List.of("fam", "pac")) {
            String numero = (String) campos.getPropertyValue(q + "NumeroDocumento");
            campos.setPropertyValue(q + "NumeroDocumento", numeroDocumento((String) campos.getPropertyValue(q + "TipoDocumento"), numero,
                    q.equals("fam") ? "del familiar" : "del paciente"));
        }
        if (cambiados.isEmpty() && comunicacion.isEmpty()) return mapearADTO(pqrsf);
        if (!comunicacion.isEmpty()) auditoria.dato("comunicacion", comunicacion);

        pqrsf.setFechaActualizacion(LocalDateTime.now());
        pqrsf = pqrsfRepository.save(pqrsf);
        TrazaPqrsf traza = new TrazaPqrsf(pqrsf, pqrsf.getEstado(), pqrsf.getEstado(),
                (cambiados.isEmpty() ? "" : "Datos completados: " + String.join(", ", cambiados) + ".")
                        + (comunicacion.isEmpty() ? "" : (cambiados.isEmpty() ? "" : " ") + "Comunicación con el paciente: " + comunicacion), usuarioResponsable);
        trazaRepository.save(traza);
        pqrsf.addTraza(traza);
        auditoriaService.registrar("PQRSF", pqrsf.getConsecutivo(), "EDICION_DATOS", usuarioResponsable, ipOrigen, userAgent, auditoria.json());
        return mapearADTO(pqrsf);
    }

    @Override
    @Transactional
    public synchronized PqrsfResponseDTO radicarManual(PqrsfRequestDTO dto, String area, List<MultipartFile> files,
                                                       String usuarioRadicador, String ipOrigen, String userAgent) {
        String sede = configuracionService.validarSede(dto.getSede());
        if (sede == null) {
            throw new IllegalArgumentException("Seleccione la sede de la solicitud.");
        }
        String areaValida = configuracionService.validarAreaEnSedes(area, List.of(sede));
        if (areaValida == null) {
            throw new IllegalArgumentException("Seleccione el área a la que corresponde la solicitud.");
        }
        return registrarSolicitud(dto, files, areaValida, usuarioRadicador, null, ipOrigen, userAgent);
    }

    private static String trazaCorreo(RecepcionCorreo c) {
        StringBuilder t = new StringBuilder((c.remitente() == null || c.remitente().isBlank() ? "Un funcionario la agregó desde un correo exportado"
                : "Llegó por correo de " + c.remitente())
                + (c.enteControl() == null ? "" : " (ente de control: " + c.enteControl() + ")")
                + (c.automatica() ? " y se radicó automáticamente, sin pasar por la sala de espera." : " y se aceptó en la sala de espera."));
        t.append(c.faltantes().isEmpty() ? " Venían todos los datos del formulario." : " Datos que no venían: " + String.join(", ", c.faltantes()) + ".");
        c.notas().forEach(n -> t.append(' ').append(Character.toUpperCase(n.charAt(0))).append(n.substring(1)).append('.'));
        return t.append(" La autorización de tratamiento de datos no se registró: llegó por correo.").toString();
    }

    /** Correo de contacto: el del familiar si lo dio (registros anteriores) o el del paciente. */
    private static String correoContacto(Pqrsf p) {
        return p.getFamEmail() != null && !p.getFamEmail().isBlank() ? p.getFamEmail() : p.getPacEmail();
    }

    /** La firma debe ser una imagen PNG en base64 (así la envía el formulario); vacía = sin firma. */
    private static String firmaValida(String firma) {
        if (firma == null || firma.isBlank()) return null;
        String inicio = "data:image/png;base64,";
        if (firma.startsWith(inicio)) {
            try {
                byte[] png = java.util.Base64.getDecoder().decode(firma.substring(inicio.length()));
                if (png.length > 8 && (png[0] & 0xFF) == 0x89 && png[1] == 'P' && png[2] == 'N' && png[3] == 'G') return firma;
            } catch (IllegalArgumentException e) {
                // no es base64: se rechaza abajo
            }
        }
        throw new IllegalArgumentException("La firma no es válida; bórrela y firme de nuevo.");
    }

    /** Número de documento obligatorio, salvo «Adulto sin identificación» y «Menor sin identificación», que no llevan número. */
    private static String numeroDocumento(String tipo, String numero, String de) {
        if (tipo.toLowerCase().contains("sin identificaci")) return "";
        if (numero == null || numero.isBlank()) {
            throw new IllegalArgumentException("El número de documento " + de + " es obligatorio.");
        }
        return numero.trim();
    }

    /**
     * Registro común de la solicitud. {@code radicador} es el correo del funcionario en la radicación manual,
     * o null cuando la radica el ciudadano en el formulario público (sin área). {@code correo}: solo si llegó al buzón.
     */
    private PqrsfResponseDTO registrarSolicitud(PqrsfRequestDTO dto, List<MultipartFile> files, String area,
                                                String radicador, RecepcionCorreo correo, String ipOrigen, String userAgent) {
        boolean manual = radicador != null;

        // 0. Sin autorización de tratamiento de datos no se puede radicar. Por correo no hay casilla que marcar:
        // se radica, pero sin registrar una autorización que la persona no dio expresamente
        if (correo == null && !Boolean.TRUE.equals(dto.getAceptaTratamientoDatos())) {
            throw new IllegalArgumentException(
                    "Para radicar su solicitud debe aceptar la política de tratamiento de datos personales.");
        }

        // 1. Validar archivos adjuntos si existen
        fileStorageService.validarArchivos(files);

        // 2. Generar consecutivo anual: PQRSF-CH-2026-00001
        String consecutivo = generarSiguienteConsecutivo(manual && correo == null ? dto.getSerie() : null);

        // 3. Mapear y construir entidad Pqrsf
        Pqrsf pqrsf = new Pqrsf();
        pqrsf.setConsecutivo(consecutivo);
        pqrsf.setFechaRecepcion(dto.getFechaRecepcion());
        pqrsf.setFechaRadicacion(LocalDateTime.now());
        if (correo == null) {
            pqrsf.setAceptaTratamientoDatos(true);
            pqrsf.setFechaAceptacionDatos(LocalDateTime.now());
            pqrsf.setVersionPoliticaDatos(dto.getVersionPoliticaDatos() != null && !dto.getVersionPoliticaDatos().isBlank()
                    ? dto.getVersionPoliticaDatos().trim() : "sin versión");
            pqrsf.setIpAceptacionDatos(ipOrigen);
        }

        // Familiar / Acompañante
        pqrsf.setFamPrimerApellido(NombrePersona.capitalizar(dto.getFamPrimerApellido()));
        pqrsf.setFamSegundoApellido(dto.getFamSegundoApellido() == null ? "" : NombrePersona.capitalizar(dto.getFamSegundoApellido()));
        pqrsf.setFamPrimerNombre(NombrePersona.capitalizar(dto.getFamPrimerNombre()));
        pqrsf.setFamSegundoNombre(NombrePersona.capitalizar(dto.getFamSegundoNombre()));
        pqrsf.setFamTipoDocumento(dto.getFamTipoDocumento().trim());
        pqrsf.setFamNumeroDocumento(numeroDocumento(dto.getFamTipoDocumento(), dto.getFamNumeroDocumento(), "del familiar"));
        pqrsf.setFamEmail(dto.getFamEmail() == null ? "" : dto.getFamEmail().trim().toLowerCase());
        pqrsf.setFamDireccion(dto.getFamDireccion().trim());
        pqrsf.setFamTelefono(dto.getFamTelefono().trim());

        // Paciente
        pqrsf.setPacPrimerApellido(NombrePersona.capitalizar(dto.getPacPrimerApellido()));
        pqrsf.setPacSegundoApellido(dto.getPacSegundoApellido() == null ? "" : NombrePersona.capitalizar(dto.getPacSegundoApellido()));
        pqrsf.setPacPrimerNombre(NombrePersona.capitalizar(dto.getPacPrimerNombre()));
        pqrsf.setPacSegundoNombre(NombrePersona.capitalizar(dto.getPacSegundoNombre()));
        pqrsf.setPacTipoDocumento(dto.getPacTipoDocumento().trim());
        pqrsf.setPacNumeroDocumento(numeroDocumento(dto.getPacTipoDocumento(), dto.getPacNumeroDocumento(), "del paciente"));
        pqrsf.setPacEmail(dto.getPacEmail().trim().toLowerCase());
        pqrsf.setPacDireccion(dto.getPacDireccion().trim());
        pqrsf.setPacTelefono(dto.getPacTelefono().trim());
        pqrsf.setPacRegimen(dto.getPacRegimen().trim());
        pqrsf.setPacEntidad(dto.getPacEntidad().trim());
        pqrsf.setPacPoblacion(dto.getPacPoblacion().trim());

        // Solicitud
        pqrsf.setTipoSolicitud(dto.getTipoPeticion().trim());
        pqrsf.fijarReglas(SlaPolicy.vigentes(SlaPolicy.riesgoPara(pqrsf.getTipoSolicitud())));
        pqrsf.setDescripcion(dto.getDescripcionPeticion().trim());
        pqrsf.setObservaciones(dto.getObservaciones() == null || dto.getObservaciones().isBlank()
                ? null : dto.getObservaciones().trim());
        pqrsf.setFirma(firmaValida(dto.getFirma()));
        pqrsf.setFirmaDocumento(dto.getFirmaDocumento() == null || dto.getFirmaDocumento().isBlank()
                ? null : dto.getFirmaDocumento().trim());

        // Canal de respuesta (A, B, o C)
        String canal = dto.getMedioRespuesta().trim().toUpperCase();
        pqrsf.setMedioRespuesta(canal);
        pqrsf.setSede(configuracionService.validarSede(dto.getSede())); // opcional: vacío = «Sin sede»
        if ("A".equals(canal)) {
            pqrsf.setRespDireccion(dto.getRespDireccion());
            pqrsf.setRespBarrio(dto.getRespBarrio());
            pqrsf.setRespMunicipio(dto.getRespMunicipio());
        } else if ("B".equals(canal)) {
            pqrsf.setRespCelular(dto.getRespCelular());
            pqrsf.setRespTelefonoFijo(dto.getRespTelefono());
        } else if ("C".equals(canal)) {
            pqrsf.setRespCorreo(dto.getRespCorreo() != null && !dto.getRespCorreo().isBlank()
                    ? dto.getRespCorreo().trim().toLowerCase() : correoContacto(pqrsf));
        }

        // Origen y autoría
        pqrsf.setOrigen(manual ? Pqrsf.ORIGEN_MANUAL : correo != null ? Pqrsf.ORIGEN_CORREO : Pqrsf.ORIGEN_WEB);
        String ente = correo != null ? correo.enteControl() : manual ? dto.getEnteControl() : null;
        pqrsf.setEnteControl(ente == null || ente.isBlank() ? null : ente.trim());
        if (correo != null) {
            // El tiempo en la sala de espera cuenta. Un correo con la fecha adelantada no da más plazo
            if (correo.recibidoEl().isBefore(pqrsf.getFechaRadicacion())) pqrsf.setInicioPlazo(correo.recibidoEl());
            pqrsf.setRadicadoPor(correo.aceptadaPor());
            pqrsf.setRadicadoPorNombre(nombreDe(correo.aceptadaPor()));
        }
        if (manual) {
            pqrsf.setRadicadoPor(radicador);
            pqrsf.setRadicadoPorNombre(nombreDe(radicador));
            pqrsf.setArea(area);
            registrarAsignacionArea(pqrsf, radicador);
        }

        pqrsf.setEstado("radicado");
        pqrsf.setResponsableAsignado(SIN_ASIGNAR);
        pqrsf.setFechaActualizacion(LocalDateTime.now());

        // Guardar la entidad principal
        pqrsf = pqrsfRepository.save(pqrsf);

        // 4. Guardar adjuntos
        if (files != null && !files.isEmpty()) {
            for (MultipartFile file : files) {
                if (file != null && !file.isEmpty()) {
                    String storedName = fileStorageService.guardarArchivo(file);
                    PqrsfAdjunto adj = new PqrsfAdjunto(
                            pqrsf,
                            file.getOriginalFilename(),
                            storedName,
                            fileStorageService.getRutaAlmacenamiento().resolve(storedName).toString(),
                            file.getContentType() != null ? file.getContentType() : "application/octet-stream",
                            file.getSize()
                    );
                    adjuntoRepository.save(adj);
                    pqrsf.addAdjunto(adj);
                }
            }
        }

        // 5. Crear primer registro de TRAZA
        TrazaPqrsf trazaInicial = new TrazaPqrsf(
                pqrsf,
                null,
                "radicado",
                manual
                        ? "Radicación manual en el panel SIAU por " + pqrsf.getRadicadoPorNombre() + ". Sede: " + pqrsf.getSede()
                                + (pqrsf.getEnteControl() == null ? "" : ". La envió un ente de control: " + pqrsf.getEnteControl())
                                + ". El funcionario confirmó la autorización de tratamiento de datos del ciudadano."
                        : correo != null ? trazaCorreo(correo)
                        : "Radicación inicial exitosa a través del formulario web oficial SIAU.",
                manual ? radicador : correo != null ? correo.aceptadaPor() : "PORTAL_WEB_PUBLICO"
        );
        trazaRepository.save(trazaInicial);
        pqrsf.addTraza(trazaInicial);

        if (manual) {
            TrazaPqrsf trazaArea = new TrazaPqrsf(pqrsf, "radicado", "radicado",
                    "Área asignada al radicar: " + area + ". Asignada por " + pqrsf.getAreaAsignadaPorNombre() + ".",
                    radicador);
            // Un instante después de la radicación, para que la trazabilidad las muestre siempre en orden
            trazaArea.setFechaRegistro(trazaInicial.getFechaRegistro().plus(Duration.ofMillis(1)));
            trazaRepository.save(trazaArea);
            pqrsf.addTraza(trazaArea);
        }

        // 6. Registrar en AUDITORÍA del sistema
        String detalleAuditoria = new co.clinicalhouse.pqrsf.service.CambiosAuditoria()
                .dato("consecutivo", pqrsf.getConsecutivo())
                .dato("paciente", pqrsf.getPacPrimerNombre() + " " + pqrsf.getPacPrimerApellido())
                .dato("documento", pqrsf.getPacNumeroDocumento())
                .dato("tipo", pqrsf.getTipoSolicitud())
                .dato("adjuntos", pqrsf.getAdjuntos().size())
                .json();
        if (correo != null) {
            detalleAuditoria = new co.clinicalhouse.pqrsf.service.CambiosAuditoria()
                    .dato("consecutivo", pqrsf.getConsecutivo())
                    .dato("remitente", correo.remitente())
                    .dato("paciente", pqrsf.getPacPrimerNombre() + " " + pqrsf.getPacPrimerApellido())
                    .dato("documento", pqrsf.getPacNumeroDocumento())
                    .dato("tipo", pqrsf.getTipoSolicitud())
                    .dato("adjuntos", pqrsf.getAdjuntos().size())
                    .dato("datosFaltantes", String.join(", ", correo.faltantes()))
                    .json();
        }
        if (manual) {
            detalleAuditoria = new co.clinicalhouse.pqrsf.service.CambiosAuditoria()
                    .dato("consecutivo", pqrsf.getConsecutivo())
                    .dato("radicadoPor", pqrsf.getRadicadoPorNombre())
                    .dato("areaAsignadaPor", pqrsf.getAreaAsignadaPorNombre())
                    .dato("sede", pqrsf.getSede())
                    .dato("area", area)
                    .dato("paciente", pqrsf.getPacPrimerNombre() + " " + pqrsf.getPacPrimerApellido())
                    .dato("documento", pqrsf.getPacNumeroDocumento())
                    .dato("tipo", pqrsf.getTipoSolicitud())
                    .dato("adjuntos", pqrsf.getAdjuntos().size())
                    .json();
        }
        auditoriaService.registrar(
                "PQRSF",
                pqrsf.getConsecutivo(),
                manual ? "RADICACION_MANUAL" : correo != null ? "RADICACION_CORREO" : "RADICACION",
                manual ? radicador : correo != null ? correo.aceptadaPor() : correoContacto(pqrsf),
                ipOrigen,
                userAgent,
                detalleAuditoria
        );

        // 7. Notificaciones por correo, solo cuando la solicitud ya quedó guardada
        Pqrsf radicada = pqrsf;
        co.clinicalhouse.pqrsf.util.AlGuardar.ejecutar(() -> {
            if (correo == null) emailService.enviarReciboRadicacionUsuario(radicada);
            emailService.enviarNotificacionTrazaJefeSiau(radicada);
        });

        return mapearADTO(pqrsf);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PqrsfResponseDTO> listar(String estado, String responsable, String area, String sede, String termino,
                                         Pageable pageable, java.util.Set<String> alcance) {
        Specification<Pqrsf> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // Filtro por estado
            if (estado != null && !estado.trim().isEmpty() && !"todos".equalsIgnoreCase(estado)) {
                predicates.add(cb.equal(cb.lower(root.get("estado")), normalizarEstado(estado)));
            }

            // Filtro por responsable asignado
            if (responsable != null && !responsable.trim().isEmpty() && !"todos".equalsIgnoreCase(responsable)) {
                predicates.add(cb.equal(cb.lower(root.get("responsableAsignado")), responsable.trim().toLowerCase()));
            }

            // Filtro por área ("sin-area" = solicitudes que aún no tienen área)
            if (area != null && !area.trim().isEmpty() && !"todos".equalsIgnoreCase(area)) {
                if ("sin-area".equalsIgnoreCase(area.trim())) {
                    predicates.add(cb.or(cb.isNull(root.get("area")), cb.equal(cb.trim(root.get("area")), "")));
                } else {
                    predicates.add(cb.equal(cb.lower(root.get("area")), area.trim().toLowerCase()));
                }
            }

            // Solo las sedes que ve el usuario (y las que aún no tienen sede)
            Predicate porAlcance = AlcanceSedes.predicado(cb, root.get("sede"), alcance);
            if (porAlcance != null) predicates.add(porAlcance);

            // Filtro por sede ("sin-sede" = solicitudes que aún no tienen sede)
            if (sede != null && !sede.trim().isEmpty() && !"todos".equalsIgnoreCase(sede)) {
                if ("sin-sede".equalsIgnoreCase(sede.trim())) {
                    predicates.add(cb.or(cb.isNull(root.get("sede")), cb.equal(cb.trim(root.get("sede")), "")));
                } else {
                    predicates.add(cb.equal(cb.lower(root.get("sede")), sede.trim().toLowerCase()));
                }
            }

            // Buscador por término
            if (termino != null && !termino.trim().isEmpty()) {
                String pattern = "%" + termino.trim().toLowerCase() + "%";
                Predicate porConsecutivo = cb.or(cb.like(cb.lower(root.get("consecutivo")), pattern), cb.like(cb.lower(cb.coalesce(root.get("consecutivoRespuesta"), "")), pattern));
                Predicate porNombre = cb.like(cb.lower(root.get("pacPrimerNombre")), pattern);
                Predicate porApellido = cb.like(cb.lower(root.get("pacPrimerApellido")), pattern);
                Predicate porDoc = cb.like(cb.lower(root.get("pacNumeroDocumento")), pattern);
                Predicate porEmail = cb.or(cb.like(cb.lower(root.get("famEmail")), pattern),
                        cb.like(cb.lower(root.get("pacEmail")), pattern));
                Predicate porSegundoApellido = cb.like(cb.lower(root.get("pacSegundoApellido")), pattern);
                Predicate porDocFamiliar = cb.like(cb.lower(root.get("famNumeroDocumento")), pattern);
                Predicate porNombreFamiliar = cb.like(cb.lower(root.get("famPrimerNombre")), pattern);
                Predicate porResponsable = cb.like(cb.lower(root.get("responsableAsignado")), pattern);
                Predicate porTipo = cb.like(cb.lower(root.get("tipoSolicitud")), pattern);
                Predicate porEnte = cb.like(cb.lower(cb.coalesce(root.get("enteControl"), "")), pattern);
                Predicate porDescripcion = cb.like(cb.lower(root.get("descripcion")), pattern);
                predicates.add(cb.or(porConsecutivo, porNombre, porApellido, porDoc, porEmail, porSegundoApellido,
                        porDocFamiliar, porNombreFamiliar, porResponsable, porTipo, porDescripcion, porEnte));
            }

            query.orderBy(cb.desc(root.get("fechaRadicacion")));
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        return pqrsfRepository.findAll(spec, pageable).map(p -> {
            PqrsfResponseDTO dto = mapearADTO(p);
            dto.setFirma(null); // la imagen solo va en el detalle
            return dto;
        });
    }

    @Override
    @Transactional // no es readOnly: registra la consulta en la auditoría
    public PqrsfResponseDTO obtenerPorId(Long id, String usuarioAuditoria, String ipOrigen) {
        Pqrsf pqrsf = pqrsfRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("PQRSF no encontrada con ID: " + id));

        if (usuarioAuditoria != null) {
            auditoriaService.registrar(
                    "PQRSF",
                    pqrsf.getConsecutivo(),
                    "CONSULTA_DETALLE",
                    usuarioAuditoria,
                    ipOrigen,
                    null,
                    "{\"accion\":\"Consulta de detalle de requerimiento\"}"
            );
        }

        return mapearADTO(pqrsf);
    }

    @Override
    @Transactional(readOnly = true)
    public PqrsfResponseDTO obtenerPorConsecutivo(String consecutivo) {
        Pqrsf pqrsf = pqrsfRepository.findByConsecutivo(consecutivo.toUpperCase())
                .orElseThrow(() -> new RuntimeException("No se encontró solicitud con el consecutivo: " + consecutivo));
        return mapearADTO(pqrsf);
    }

    @Override
    @Transactional
    public PqrsfResponseDTO cambiarEstado(Long id, PqrsfStatusChangeDTO dto,
                                          String usuarioResponsable, String ipOrigen, String userAgent) {
        Pqrsf pqrsf = paraCambiar(id);

        String estadoAnterior = pqrsf.getEstado();
        String nuevoEstado = normalizarEstado(dto.getNuevoEstado());

        if (!ESTADOS_VALIDOS.contains(nuevoEstado)) {
            throw new IllegalArgumentException("Estado no reconocido: " + nuevoEstado);
        }
        if (nuevoEstado.equals(normalizarEstado(estadoAnterior))) {
            return mapearADTO(pqrsf); // sin cambios: no se duplica la traza
        }
        validarNoSolucionada(pqrsf);

        pqrsf.setEstado(nuevoEstado);
        if ("solucionado".equals(nuevoEstado)) numerarRespuesta(pqrsf, null, usuarioResponsable);
        pqrsf.setFechaActualizacion(LocalDateTime.now());
        pqrsf = pqrsfRepository.save(pqrsf);

        // Crear registro en TRAZA
        TrazaPqrsf traza = new TrazaPqrsf(
                pqrsf,
                estadoAnterior,
                nuevoEstado,
                (dto.getObservacion() != null ? dto.getObservacion().trim() : "Cambio de estado por la Jefe SIAU")
                        + ("solucionado".equals(nuevoEstado) ? " | Consecutivo de respuesta: " + pqrsf.getConsecutivoRespuesta() : ""),
                usuarioResponsable
        );
        trazaRepository.save(traza);
        pqrsf.addTraza(traza);

        // Registrar en AUDITORÍA
        String detalle = new co.clinicalhouse.pqrsf.service.CambiosAuditoria()
                .dato("estadoAnterior", estadoAnterior)
                .dato("nuevoEstado", nuevoEstado)
                .dato("consecutivoRespuesta", pqrsf.getConsecutivoRespuesta())
                .dato("observacion", dto.getObservacion() != null ? dto.getObservacion() : "")
                .json();
        auditoriaService.registrar(
                "PQRSF",
                pqrsf.getConsecutivo(),
                "CAMBIO_ESTADO",
                usuarioResponsable,
                ipOrigen,
                userAgent,
                detalle
        );

        Pqrsf cambiada = pqrsf;
        co.clinicalhouse.pqrsf.util.AlGuardar.ejecutar(() -> emailService.enviarNotificacionCambioEstado(cambiada, estadoAnterior, nuevoEstado, dto.getObservacion()));

        return mapearADTO(pqrsf);
    }

    @Override
    @Transactional
    public PqrsfResponseDTO asignarResponsable(Long id, String responsable, String observacion,
                                               String usuarioResponsable, String ipOrigen, String userAgent) {
        Pqrsf pqrsf = paraCambiar(id);

        // El responsable debe ser un funcionario activo del sistema (o "Sin asignar")
        String nombre = responsable == null ? "" : responsable.trim();
        boolean valido = SIN_ASIGNAR.equalsIgnoreCase(nombre) || usuarioRepository
                .findByActivoTrueOrderByNombreAsc().stream()
                .anyMatch(u -> u.getNombre().equalsIgnoreCase(nombre));
        if (!valido) {
            throw new IllegalArgumentException("El responsable debe ser un funcionario activo registrado en Usuarios.");
        }

        String anterior = pqrsf.getResponsableAsignado();
        pqrsf.setResponsableAsignado(nombre);
        pqrsf.setFechaActualizacion(LocalDateTime.now());
        pqrsf = pqrsfRepository.save(pqrsf);

        // Registro de traza
        TrazaPqrsf traza = new TrazaPqrsf(
                pqrsf,
                pqrsf.getEstado(),
                pqrsf.getEstado(),
                "Reasignación de responsable a: " + responsable + (observacion != null && !observacion.isEmpty() ? " | Nota: " + observacion : ""),
                usuarioResponsable
        );
        trazaRepository.save(traza);
        pqrsf.addTraza(traza);

        // Auditoría
        auditoriaService.registrar(
                "PQRSF",
                pqrsf.getConsecutivo(),
                "ASIGNACION_RESPONSABLE",
                usuarioResponsable,
                ipOrigen,
                userAgent,
                new co.clinicalhouse.pqrsf.service.CambiosAuditoria()
                        .dato("responsableAnterior", anterior).dato("nuevoResponsable", responsable).json()
        );

        // Aviso al nuevo encargado (no si ya lo era o si la solicitud está cerrada)
        if (!nombre.equalsIgnoreCase(anterior) && !"solucionado".equals(normalizarEstado(pqrsf.getEstado()))) {
            Pqrsf asignada = pqrsf;
            usuarioRepository.findByActivoTrueOrderByNombreAsc().stream().filter(u -> u.getNombre().equalsIgnoreCase(nombre)).findFirst()
                    .ifPresent(u -> {
                        String quien = nombreDe(usuarioResponsable);
                        co.clinicalhouse.pqrsf.util.AlGuardar.ejecutar(() -> emailService.enviarAsignacion(asignada, u.getCorreo(), u.getNombre(), quien));
                    });
        }

        return mapearADTO(pqrsf);
    }

    @Override
    @Transactional
    public PqrsfResponseDTO responderPorCorreo(Long id, RespuestaCorreoDTO dto, List<MultipartFile> files, String usuarioResponsable,
                                               String ipOrigen, String userAgent) {
        Pqrsf pqrsf = paraCambiar(id); // dos respuestas a la vez no deben tomar dos consecutivos

        String destino = dto.getCorreoDestino() != null && !dto.getCorreoDestino().isBlank()
                ? dto.getCorreoDestino().trim().toLowerCase()
                : (pqrsf.getRespCorreo() != null && !pqrsf.getRespCorreo().isBlank() ? pqrsf.getRespCorreo() : correoContacto(pqrsf));

        if (destino == null || !destino.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalArgumentException("El correo de destino no es válido.");
        }

        // Firma del funcionario que responde (Mi perfil → Firma de correo)
        co.clinicalhouse.pqrsf.mail.Firma firma = co.clinicalhouse.pqrsf.mail.Firma.de(
                usuarioRepository.findByCorreo(usuarioResponsable).orElse(null));
        String estadoAnterior = pqrsf.getEstado();
        // Si ya estaba solucionada se mantiene así (el estado solucionado no se revierte)
        String estadoFinal = dto.isMarcarSolucionado() ? "solucionado" : estadoAnterior;
        // Antes de enviar, para que el número vaya en el correo; si el envío falla no se gasta
        if ("solucionado".equals(normalizarEstado(estadoFinal))) numerarRespuesta(pqrsf, destino, usuarioResponsable);
        List<PqrsfAdjunto> enviados = guardarDeRespuesta(pqrsf, files);
        boolean enviadoSmtp;
        try {
            enviadoSmtp = emailService.enviarRespuestaCiudadano(pqrsf, destino, dto.getAsunto().trim(), dto.getMensaje().trim(), firma, enviados);
        } catch (RuntimeException e) {
            // No salió: los archivos no quedan en la solicitud
            enviados.forEach(a -> new java.io.File(a.getRutaAlmacenamiento()).delete());
            throw e;
        }
        for (PqrsfAdjunto a : enviados) pqrsf.addAdjunto(adjuntoRepository.save(a));

        pqrsf.setEstado(estadoFinal);
        pqrsf.setFechaActualizacion(LocalDateTime.now());
        pqrsf = pqrsfRepository.save(pqrsf);

        String resumen = dto.getMensaje().trim();
        if (resumen.length() > 500) resumen = resumen.substring(0, 500) + "…";
        TrazaPqrsf traza = new TrazaPqrsf(
                pqrsf,
                estadoAnterior,
                estadoFinal,
                "Respuesta enviada por correo a " + destino + (enviadoSmtp ? "" : " (modo simulación)") +
                        (pqrsf.getConsecutivoRespuesta() == null ? "" : " | Consecutivo de respuesta: " + pqrsf.getConsecutivoRespuesta()) +
                        " | Asunto: " + dto.getAsunto().trim() +
                        (enviados.isEmpty() ? "" : " | Archivos enviados: "
                                + enviados.stream().map(PqrsfAdjunto::getNombreOriginal).collect(Collectors.joining(", "))) +
                        " | " + resumen,
                usuarioResponsable
        ).conRespuesta(destino, dto.getAsunto().trim(), dto.getMensaje().trim());
        trazaRepository.save(traza);
        pqrsf.addTraza(traza);

        auditoriaService.registrar(
                "PQRSF",
                pqrsf.getConsecutivo(),
                "RESPUESTA_CORREO",
                usuarioResponsable,
                ipOrigen,
                userAgent,
                new co.clinicalhouse.pqrsf.service.CambiosAuditoria()
                        .dato("consecutivoRespuesta", pqrsf.getConsecutivoRespuesta())
                        .dato("destino", destino).dato("smtp", enviadoSmtp).dato("marcarSolucionado", dto.isMarcarSolucionado())
                        .dato("archivos", enviados.isEmpty() ? null : enviados.stream().map(PqrsfAdjunto::getNombreOriginal).collect(Collectors.joining(", ")))
                        .json()
        );

        return mapearADTO(pqrsf);
    }

    /** Guarda en el servidor los archivos que acompañan la respuesta (los mismos formatos y cantidad que los del ciudadano). */
    /** Una sola vez por solicitud: las respuestas posteriores llevan el mismo número. */
    private void numerarRespuesta(Pqrsf p, String destino, String usuario) {
        if (p.getConsecutivoRespuesta() == null) {
            p.setConsecutivoRespuesta(salidas.numerarRespuesta(co.clinicalhouse.pqrsf.model.Salida.PQRSF, p.getConsecutivo(), p.getSede(), destino, usuario));
        }
    }

    private List<PqrsfAdjunto> guardarDeRespuesta(Pqrsf pqrsf, List<MultipartFile> files) {
        List<MultipartFile> lista = files == null ? List.of() : files.stream().filter(f -> f != null && !f.isEmpty()).toList();
        fileStorageService.validarArchivos(lista);
        if (lista.stream().mapToLong(MultipartFile::getSize).sum() > MAX_RESPUESTA_BYTES) {
            throw new IllegalArgumentException("Los archivos de la respuesta suman más de 15 MB y el correo no los recibiría. Envíe menos archivos o más livianos.");
        }
        List<PqrsfAdjunto> guardados = new java.util.ArrayList<>();
        for (MultipartFile f : lista) {
            // Algunos navegadores mandan la ruta completa: solo interesa el nombre
            String nombre = f.getOriginalFilename() == null ? "archivo" : f.getOriginalFilename().replaceAll(".*[/\\\\]", "").replaceAll("\\p{Cntrl}", "");
            String almacenado = fileStorageService.guardarArchivo(f, "resp_");
            PqrsfAdjunto a = new PqrsfAdjunto(pqrsf, nombre, almacenado, fileStorageService.getRutaAlmacenamiento().resolve(almacenado).toString(),
                    f.getContentType() != null ? f.getContentType() : "application/octet-stream", f.getSize());
            a.setEnRespuesta(true);
            guardados.add(a);
        }
        return guardados;
    }

    @Override
    @Transactional(readOnly = true)
    public DashboardStatsDTO obtenerEstadisticas(java.util.Set<String> alcance) {
        long total = contar(alcance, null);
        long radicados = contar(alcance, "radicado");
        long revisados = contar(alcance, "revisado");
        long enProceso = contar(alcance, "en proceso");
        long solucionados = contar(alcance, "solucionado");

        DashboardStatsDTO stats = new DashboardStatsDTO(total, radicados, revisados, enProceso, solucionados);
        for (Pqrsf p : pqrsfRepository.findAbiertas()) {
            if (!AlcanceSedes.visible(alcance, p.getSede())) continue;
            SlaPolicy.Evaluacion sla = SlaPolicy.evaluar(p);
            if (sla.semaforo() != SlaPolicy.Semaforo.ROJO && "radicado".equalsIgnoreCase(p.getEstado())) {
                stats.setNuevas(stats.getNuevas() + 1);
            }
            switch (SlaPolicy.urgencia(sla)) {
                case VERDE -> stats.setVerde(stats.getVerde() + 1);
                case AMARILLO -> stats.setAmarillo(stats.getAmarillo() + 1);
                case ROJO -> stats.setRojo(stats.getRojo() + 1);
                default -> { }
            }
        }
        return stats;
    }

    /** Cuenta las solicitudes visibles para el usuario (opcionalmente de un estado). */
    private long contar(java.util.Set<String> alcance, String estado) {
        return pqrsfRepository.count((root, q, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            Predicate porAlcance = AlcanceSedes.predicado(cb, root.get("sede"), alcance);
            if (porAlcance != null) ps.add(porAlcance);
            if (estado != null) ps.add(cb.equal(cb.lower(root.get("estado")), estado));
            return cb.and(ps.toArray(new Predicate[0]));
        });
    }

    @Override
    @Transactional
    public PqrsfResponseDTO asignarSede(Long id, String sede, String usuarioResponsable, String ipOrigen, String userAgent) {
        Pqrsf pqrsf = pqrsfRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("PQRSF no encontrada con ID: " + id));
        String nueva = configuracionService.validarSede(sede);
        String anterior = pqrsf.getSede();
        if (java.util.Objects.equals(anterior, nueva)) return mapearADTO(pqrsf);

        pqrsf.setSede(nueva);
        salidas.moverDeSede(pqrsf.getConsecutivoRespuesta(), nueva);
        // Si el área no existe en la nueva sede, se quita: hay que asignarle una de esa sede
        String areaQuitada = nueva != null && pqrsf.getArea() != null
                && !configuracionService.areaEnSedes(pqrsf.getArea(), List.of(nueva)) ? pqrsf.getArea() : null;
        if (areaQuitada != null) {
            pqrsf.setArea(null);
            registrarAsignacionArea(pqrsf, usuarioResponsable);
        }
        pqrsf.setFechaActualizacion(LocalDateTime.now());
        pqrsf = pqrsfRepository.save(pqrsf);

        TrazaPqrsf traza = new TrazaPqrsf(pqrsf, pqrsf.getEstado(), pqrsf.getEstado(),
                nueva == null ? "Se quitó la sede (" + anterior + ")." : "Sede: " + nueva
                        + (anterior != null ? " (antes: " + anterior + ")" : "")
                        + (areaQuitada != null ? ". Se quitó el área «" + areaQuitada + "» porque no pertenece a esta sede." : ""),
                usuarioResponsable);
        trazaRepository.save(traza);
        pqrsf.addTraza(traza);

        auditoriaService.registrar("PQRSF", pqrsf.getConsecutivo(), "ASIGNACION_SEDE", usuarioResponsable, ipOrigen, userAgent,
                new co.clinicalhouse.pqrsf.service.CambiosAuditoria().cambio("Sede", anterior, nueva)
                        .cambio("Área", areaQuitada, areaQuitada == null ? null : "Sin área").json());
        return mapearADTO(pqrsf);
    }

    @Override
    @Transactional
    public PqrsfResponseDTO registrarDescarga(Long id, String formato, String usuario, String ipOrigen, String userAgent) {
        FormatoDescarga f = FormatoDescarga.de(formato);
        Pqrsf pqrsf = pqrsfRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("PQRSF no encontrada con ID: " + id));
        // No cambia la fecha de actualización: descargar no es una gestión sobre la solicitud
        TrazaPqrsf traza = new TrazaPqrsf(pqrsf, pqrsf.getEstado(), pqrsf.getEstado(), f.descripcion(), usuario);
        trazaRepository.save(traza);
        pqrsf.addTraza(traza);
        auditoriaService.registrar("PQRSF", pqrsf.getConsecutivo(), f.accion(), usuario, ipOrigen, userAgent, null);
        return mapearADTO(pqrsf);
    }

    @Override
    @Transactional
    public String reenviarAviso(Long id, String usuario, String ipOrigen, String userAgent) {
        Pqrsf pqrsf = pqrsfRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("PQRSF no encontrada con ID: " + id));
        co.clinicalhouse.pqrsf.service.EmailService.Reenvio e = emailService.reenviarAvisoPqrsf(pqrsf);
        TrazaPqrsf traza = new TrazaPqrsf(pqrsf, pqrsf.getEstado(), pqrsf.getEstado(), e.descripcion(), usuario);
        trazaRepository.save(traza);
        pqrsf.addTraza(traza);
        auditoriaService.registrar("PQRSF", pqrsf.getConsecutivo(), "REENVIO_AVISO", usuario, ipOrigen, userAgent,
                new co.clinicalhouse.pqrsf.service.CambiosAuditoria().dato("destino", e.destino()).dato("documentos", e.enviados()).json());
        return e.descripcion();
    }

    @Override
    @Transactional(readOnly = true)
    public String sedeDe(Long id) {
        // Ojo: no usar map(getSede): con sede null el Optional queda vacío y parecería «no encontrada»
        return pqrsfRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("PQRSF no encontrada con ID: " + id))
                .getSede();
    }

    private static final String SIN_AREA = "Sin área";

    private static final String SIN_SEDE = "Sin sede";

    /** Indicadores de un grupo (área o sede): semáforo, cumplimiento, tipos y estados. */
    private record Grupo(String nombre, long total, long enTermino, long porVencer, long vencidas, long solucionadas,
                         double cumplimiento, Map<String, Long> tipos, Map<String, Long> estados) {}

    /** Agrupa las solicitudes del periodo por área, con su semáforo, tipos y estados. */
    private List<ReporteSiauDTO.AreaReporteItemDTO> construirReportePorArea(List<Pqrsf> filtradas,
                                                                         Map<Long, SlaPolicy.Evaluacion> evaluaciones) {
        // Las áreas activas del catálogo aparecen aunque no tengan solicitudes en el periodo
        List<String> catalogo = configuracionService.listarAreas().stream()
                .filter(a -> Boolean.TRUE.equals(a.getActivo())).map(a -> a.getNombre()).toList();
        return agrupar(filtradas, evaluaciones, catalogo, Pqrsf::getArea, SIN_AREA).stream()
                .map(g -> new ReporteSiauDTO.AreaReporteItemDTO(g.nombre(), g.total(), g.enTermino(), g.porVencer(),
                        g.vencidas(), g.solucionadas(), g.cumplimiento(), g.tipos(), g.estados()))
                .toList();
    }

    /** Agrupa las solicitudes del periodo por sede (solo las sedes que el usuario ve, más «Sin sede»). */
    private List<ReporteSiauDTO.SedeReporteItemDTO> construirReportePorSede(List<Pqrsf> filtradas,
                                                                         Map<Long, SlaPolicy.Evaluacion> evaluaciones,
                                                                         java.util.Set<String> alcance) {
        // Las sedes activas que el usuario ve aparecen aunque no tengan solicitudes en el periodo
        List<String> catalogo = configuracionService.listarSedes().stream()
                .filter(s -> Boolean.TRUE.equals(s.getActivo()))
                .map(s -> s.getNombre())
                .filter(nombre -> AlcanceSedes.visible(alcance, nombre))
                .toList();
        return agrupar(filtradas, evaluaciones, catalogo, Pqrsf::getSede, SIN_SEDE).stream()
                .map(g -> new ReporteSiauDTO.SedeReporteItemDTO(g.nombre(), g.total(), g.enTermino(), g.porVencer(),
                        g.vencidas(), g.solucionadas(), g.cumplimiento(), g.tipos(), g.estados()))
                .toList();
    }

    /**
     * Agrupa las solicitudes por el valor que devuelve {@code campo} (sin distinguir mayúsculas).
     * Los nombres del catálogo aparecen aunque no tengan solicitudes; las que no tienen valor van a {@code sinValor}.
     * Orden: más solicitudes primero; {@code sinValor} siempre al final.
     */
    private List<Grupo> agrupar(List<Pqrsf> filtradas, Map<Long, SlaPolicy.Evaluacion> evaluaciones,
                                List<String> catalogo, java.util.function.Function<Pqrsf, String> campo, String sinValor) {
        Map<String, List<Pqrsf>> porGrupo = new LinkedHashMap<>();
        catalogo.forEach(nombre -> porGrupo.put(nombre, new ArrayList<>()));
        for (Pqrsf p : filtradas) {
            String valor = campo.apply(p);
            String nombre = valor != null && !valor.isBlank() ? valor.trim() : sinValor;
            String clave = porGrupo.keySet().stream().filter(k -> k.equalsIgnoreCase(nombre)).findFirst().orElse(nombre);
            porGrupo.computeIfAbsent(clave, k -> new ArrayList<>()).add(p);
        }

        List<Grupo> lista = new ArrayList<>();
        porGrupo.forEach((area, ps) -> {
            long verde = 0, amarillo = 0, rojo = 0, sol = 0;
            Map<String, Long> tipos = new LinkedHashMap<>();
            Map<String, Long> estados = new LinkedHashMap<>();
            for (Pqrsf p : ps) {
                switch (evaluaciones.get(p.getId()).semaforo()) {
                    case VERDE -> verde++;
                    case AMARILLO -> amarillo++;
                    case ROJO -> rojo++;
                    case FINALIZADO -> sol++;
                }
                tipos.merge(p.getTipoSolicitud() != null ? p.getTipoSolicitud() : "(P) Petición", 1L, Long::sum);
                estados.merge(normalizarEstado(p.getEstado()), 1L, Long::sum);
            }
            double cumplimiento = ps.isEmpty() ? 100.0 : Math.round(((double) (ps.size() - rojo) / ps.size()) * 1000.0) / 10.0;
            lista.add(new Grupo(area, ps.size(), verde, amarillo, rojo, sol, cumplimiento, tipos, estados));
        });
        lista.sort(Comparator.comparing((Grupo g) -> sinValor.equals(g.nombre()))
                .thenComparing(Comparator.comparingLong(Grupo::total).reversed())
                .thenComparing(Grupo::nombre));
        return lista;
    }

    @Override
    @Transactional(readOnly = true)
    public ReporteSiauDTO generarReporte(String fechaDesdeStr, String fechaHastaStr, java.util.Set<String> alcance) {
        List<Pqrsf> todas = pqrsfRepository.findAll().stream().filter(p -> AlcanceSedes.visible(alcance, p.getSede())).toList();

        LocalDate desde = (fechaDesdeStr != null && !fechaDesdeStr.trim().isEmpty())
                ? LocalDate.parse(fechaDesdeStr.trim()) : null;
        LocalDate hasta = (fechaHastaStr != null && !fechaHastaStr.trim().isEmpty())
                ? LocalDate.parse(fechaHastaStr.trim()) : null;

        List<Pqrsf> filtradas = todas.stream().filter(p -> {
            LocalDate f = p.getFechaRadicacion().toLocalDate();
            if (desde != null && f.isBefore(desde)) return false;
            if (hasta != null && f.isAfter(hasta)) return false;
            return true;
        }).toList();

        ReporteSiauDTO reporte = new ReporteSiauDTO();
        reporte.setTotalRequerimientos(filtradas.size());

        // Las series temporales se calculan siempre (aunque no haya datos) para que los gráficos tengan eje
        reporte.setSerieMensual(construirSerieMensual(todas));
        reporte.setSerieDiaria(construirSerieDiaria(todas));

        if (filtradas.isEmpty()) {
            reporte.setCumplimientoPorcentaje(100.0);
            return reporte;
        }

        long verde = 0;
        long amarillo = 0;
        long rojo = 0;
        long solucionados = 0;
        long totalDias = 0;

        Map<String, Long> distEstados = new HashMap<>();
        Map<String, Long> distTipos = new HashMap<>();
        Map<String, Long> distCanales = new HashMap<>();
        Map<String, Long> distRiesgo = new LinkedHashMap<>();
        for (SlaPolicy.NivelRiesgo r : SlaPolicy.NivelRiesgo.values()) distRiesgo.put(r.name(), 0L);
        Map<String, List<Pqrsf>> porResp = new HashMap<>();
        Map<Long, SlaPolicy.Evaluacion> evaluaciones = new HashMap<>();

        for (Pqrsf p : filtradas) {
            SlaPolicy.Evaluacion sla = SlaPolicy.evaluar(p);
            evaluaciones.put(p.getId(), sla);

            String est = p.getEstado() != null ? p.getEstado().toLowerCase() : "radicado";
            distEstados.merge(est, 1L, Long::sum);
            distTipos.merge(p.getTipoSolicitud() != null ? p.getTipoSolicitud() : "(P) Petición", 1L, Long::sum);
            distCanales.merge(p.getMedioRespuesta() != null ? p.getMedioRespuesta() : "C", 1L, Long::sum);
            distRiesgo.merge(sla.riesgo().name(), 1L, Long::sum);

            String resp = p.getResponsableAsignado() != null && !p.getResponsableAsignado().trim().isEmpty()
                    ? p.getResponsableAsignado().trim() : "Sin asignar";
            porResp.computeIfAbsent(resp, k -> new ArrayList<>()).add(p);

            totalDias += Duration.between(p.getInicioPlazo(), LocalDateTime.now()).toDays();

            switch (sla.semaforo()) {
                case FINALIZADO -> solucionados++;
                case VERDE -> verde++;
                case AMARILLO -> amarillo++;
                case ROJO -> rojo++;
            }
        }

        reporte.setEnTerminoVerde(verde);
        reporte.setAlertaAmarillo(amarillo);
        reporte.setVencidasRojo(rojo);
        reporte.setSolucionados(solucionados);

        // Cumplimiento: todo lo que no está vencido (verde, amarillo o solucionado)
        double pctCumplimiento = ((double) (filtradas.size() - rojo) / filtradas.size()) * 100.0;
        reporte.setCumplimientoPorcentaje(Math.round(pctCumplimiento * 10.0) / 10.0);

        double tiempoPromedio = (double) totalDias / filtradas.size();
        reporte.setTiempoPromedioDias(Math.round(tiempoPromedio * 10.0) / 10.0);

        reporte.setDistribucionEstados(distEstados);
        reporte.setDistribucionTipos(distTipos);
        reporte.setDistribucionCanales(distCanales);
        reporte.setDistribucionRiesgo(distRiesgo);

        List<ReporteSiauDTO.ResponsableReporteItemDTO> respList = new ArrayList<>();
        for (Map.Entry<String, List<Pqrsf>> entry : porResp.entrySet()) {
            List<Pqrsf> listaResp = entry.getValue();

            long totalAsig = listaResp.size();
            long solResp = listaResp.stream().filter(p -> "solucionado".equalsIgnoreCase(p.getEstado())).count();
            long procResp = listaResp.stream().filter(p -> "en proceso".equalsIgnoreCase(p.getEstado())).count();
            long pendResp = listaResp.stream().filter(p -> List.of("radicado", "revisado").contains(normalizarEstado(p.getEstado()))).count();
            long vencResp = listaResp.stream()
                    .filter(p -> evaluaciones.get(p.getId()).semaforo() == SlaPolicy.Semaforo.ROJO)
                    .count();

            double efectividad = totalAsig > 0 ? ((double) solResp / totalAsig) * 100.0 : 0.0;

            respList.add(new ReporteSiauDTO.ResponsableReporteItemDTO(
                    entry.getKey(), totalAsig, solResp, procResp, pendResp, vencResp,
                    Math.round(efectividad * 10.0) / 10.0
            ));
        }

        respList.sort((a, b) -> Long.compare(b.getTotalAsignadas(), a.getTotalAsignadas()));
        reporte.setReportePorResponsable(respList);
        reporte.setReportePorArea(construirReportePorArea(filtradas, evaluaciones));
        reporte.setReportePorSede(construirReportePorSede(filtradas, evaluaciones, alcance));

        return reporte;
    }

    /** Últimos 12 meses: radicadas por fecha de radicación, solucionadas por fecha de última actualización. */
    private ReporteSiauDTO.SerieTemporalDTO construirSerieMensual(List<Pqrsf> todas) {
        Locale es = Locale.forLanguageTag("es-CO");
        YearMonth actual = YearMonth.now();
        Map<YearMonth, long[]> buckets = new LinkedHashMap<>();
        for (int i = 11; i >= 0; i--) buckets.put(actual.minusMonths(i), new long[2]);

        for (Pqrsf p : todas) {
            long[] b = buckets.get(YearMonth.from(p.getFechaRadicacion()));
            if (b != null) b[0]++;
            if ("solucionado".equalsIgnoreCase(p.getEstado()) && p.getFechaActualizacion() != null) {
                long[] s = buckets.get(YearMonth.from(p.getFechaActualizacion()));
                if (s != null) s[1]++;
            }
        }

        ReporteSiauDTO.SerieTemporalDTO serie = new ReporteSiauDTO.SerieTemporalDTO();
        buckets.forEach((mes, v) -> {
            String nombre = mes.getMonth().getDisplayName(TextStyle.SHORT, es).replace(".", "");
            serie.getEtiquetas().add(Character.toUpperCase(nombre.charAt(0)) + nombre.substring(1));
            serie.getRadicadas().add(v[0]);
            serie.getSolucionadas().add(v[1]);
        });
        return serie;
    }

    /** Últimos 30 días. */
    private ReporteSiauDTO.SerieTemporalDTO construirSerieDiaria(List<Pqrsf> todas) {
        LocalDate hoy = LocalDate.now();
        Map<LocalDate, long[]> buckets = new LinkedHashMap<>();
        for (int i = 29; i >= 0; i--) buckets.put(hoy.minusDays(i), new long[2]);

        for (Pqrsf p : todas) {
            long[] b = buckets.get(p.getFechaRadicacion().toLocalDate());
            if (b != null) b[0]++;
            if ("solucionado".equalsIgnoreCase(p.getEstado()) && p.getFechaActualizacion() != null) {
                long[] s = buckets.get(p.getFechaActualizacion().toLocalDate());
                if (s != null) s[1]++;
            }
        }

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM");
        ReporteSiauDTO.SerieTemporalDTO serie = new ReporteSiauDTO.SerieTemporalDTO();
        buckets.forEach((dia, v) -> {
            serie.getEtiquetas().add(dia.format(fmt));
            serie.getRadicadas().add(v[0]);
            serie.getSolucionadas().add(v[1]);
        });
        return serie;
    }

    /**
     * Consecutivo anual: PQRSF-CH-2026-00001. La numeración vuelve a 00001 cada año.
     */
    private String generarSiguienteConsecutivo(String elegido) {
        // Año en hora de Colombia: el 01/01 a las 12:00 a. m. arranca de nuevo en 00001
        return consecutivos.siguienteCon(elegido, co.clinicalhouse.pqrsf.service.ConsecutivoService.PQRSF, pqrsfRepository::findMayorConsecutivo,
                c -> pqrsfRepository.findByConsecutivo(c).isPresent());
    }

    private PqrsfResponseDTO mapearADTO(Pqrsf p) {
        PqrsfResponseDTO dto = new PqrsfResponseDTO();
        dto.setId(p.getId());
        dto.setConsecutivo(p.getConsecutivo().toUpperCase());
        dto.setConsecutivoRespuesta(p.getConsecutivoRespuesta());
        dto.setFechaRecepcion(p.getFechaRecepcion());
        dto.setFechaRadicacion(p.getFechaRadicacion());
        dto.setInicioPlazo(p.getInicioPlazo());

        // Familiar
        dto.setFamPrimerApellido(p.getFamPrimerApellido());
        dto.setFamSegundoApellido(p.getFamSegundoApellido());
        dto.setFamPrimerNombre(p.getFamPrimerNombre());
        dto.setFamSegundoNombre(p.getFamSegundoNombre());
        dto.setFamNombreCompleto(p.getFamPrimerNombre() + " " +
                (p.getFamSegundoNombre() != null ? p.getFamSegundoNombre() + " " : "") +
                p.getFamPrimerApellido() +
                (p.getFamSegundoApellido() != null && !p.getFamSegundoApellido().isBlank() ? " " + p.getFamSegundoApellido() : ""));
        dto.setFamTipoDocumento(p.getFamTipoDocumento());
        dto.setFamNumeroDocumento(p.getFamNumeroDocumento());
        dto.setFamEmail(p.getFamEmail());
        dto.setFamDireccion(p.getFamDireccion());
        dto.setFamTelefono(p.getFamTelefono());

        // Paciente
        dto.setPacPrimerApellido(p.getPacPrimerApellido());
        dto.setPacSegundoApellido(p.getPacSegundoApellido());
        dto.setPacPrimerNombre(p.getPacPrimerNombre());
        dto.setPacSegundoNombre(p.getPacSegundoNombre());
        dto.setPacNombreCompleto(p.getPacPrimerNombre() + " " +
                (p.getPacSegundoNombre() != null ? p.getPacSegundoNombre() + " " : "") +
                p.getPacPrimerApellido() +
                (p.getPacSegundoApellido() != null && !p.getPacSegundoApellido().isBlank() ? " " + p.getPacSegundoApellido() : ""));
        dto.setPacTipoDocumento(p.getPacTipoDocumento());
        dto.setPacNumeroDocumento(p.getPacNumeroDocumento());
        dto.setPacEmail(p.getPacEmail());
        dto.setPacDireccion(p.getPacDireccion());
        dto.setPacTelefono(p.getPacTelefono());
        dto.setPacRegimen(p.getPacRegimen());
        dto.setPacEntidad(p.getPacEntidad());
        dto.setPacPoblacion(p.getPacPoblacion());

        // Solicitud
        dto.setTipoSolicitud(p.getTipoSolicitud());
        dto.setDescripcion(p.getDescripcion());
        dto.setObservaciones(p.getObservaciones());
        dto.setFirma(p.getFirma());
        dto.setFirmaDocumento(p.getFirmaDocumento());

        // Respuesta
        dto.setMedioRespuesta(p.getMedioRespuesta());
        dto.setRespDireccion(p.getRespDireccion());
        dto.setRespBarrio(p.getRespBarrio());
        dto.setRespMunicipio(p.getRespMunicipio());
        dto.setRespCelular(p.getRespCelular());
        dto.setRespTelefonoFijo(p.getRespTelefonoFijo());
        dto.setRespCorreo(p.getRespCorreo());

        // Estado y Responsable
        dto.setEstado(p.getEstado());
        dto.setResponsableAsignado(p.getResponsableAsignado() != null && !p.getResponsableAsignado().isBlank() ? p.getResponsableAsignado() : SIN_ASIGNAR);
        dto.setArea(p.getArea());
        dto.setSede(p.getSede());
        dto.setEnteControl(p.getEnteControl());
        dto.setOrigen(p.getOrigen() != null ? p.getOrigen() : Pqrsf.ORIGEN_WEB);
        dto.setRadicadoPor(p.getRadicadoPor());
        dto.setRadicadoPorNombre(p.getRadicadoPorNombre());
        dto.setAreaAsignadaPor(p.getAreaAsignadaPor());
        dto.setAreaAsignadaPorNombre(p.getAreaAsignadaPorNombre());
        dto.setFechaAsignacionArea(p.getFechaAsignacionArea());
        dto.setFechaActualizacion(p.getFechaActualizacion());

        // ==================== SEMAFORIZACIÓN AUTOMÁTICA POR NIVEL DE RIESGO ====================
        long diasTranscurridos = Duration.between(p.getInicioPlazo(), LocalDateTime.now()).toDays();
        dto.setDiasTranscurridos(diasTranscurridos);

        SlaPolicy.Evaluacion sla = SlaPolicy.evaluar(p);
        dto.setNivelRiesgo(sla.riesgo().name());
        dto.setNivelRiesgoEtiqueta(sla.riesgo().getEtiqueta());
        dto.setPlazoHoras(sla.plazoHoras());
        dto.setHorasLaborales(sla.laboral());
        dto.setFechaLimite(sla.fechaLimite());
        dto.setMinutosRestantes(sla.minutosRestantes());
        dto.setNivelSemaforo(sla.semaforo().name());
        dto.setUrgencia(SlaPolicy.urgencia(sla).name());
        dto.setTiempoRespuestaTexto(sla.texto());
        dto.setDiasRestantes(Math.max(0, Duration.between(LocalDateTime.now(), sla.fechaLimite()).toDays()));

        // Adjuntos
        if (p.getAdjuntos() != null) {
            dto.setAdjuntos(p.getAdjuntos().stream().map(a -> new AdjuntoResponseDTO(
                    a.getId(),
                    a.getNombreOriginal(),
                    a.getNombreAlmacenado(),
                    a.getTipoMime(),
                    a.getTamanoBytes(),
                    "/api/files/" + a.getNombreAlmacenado(),
                    a.getSubidoEl(),
                    a.isEnRespuesta()
            )).collect(Collectors.toList()));
        }

        // Trazas
        if (p.getTrazas() != null) {
            dto.setTrazas(p.getTrazas().stream().map(t -> new TrazaResponseDTO(
                    t.getId(),
                    p.getId(),
                    t.getEstadoAnterior(),
                    t.getEstadoNuevo(),
                    t.getObservacion(),
                    t.getUsuarioResponsable(),
                    t.getFechaRegistro()
            )).collect(Collectors.toList()));
        }

        return dto;
    }
}
