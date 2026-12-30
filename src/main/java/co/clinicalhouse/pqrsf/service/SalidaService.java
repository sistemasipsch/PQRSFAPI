package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.SalidaDTO;
import co.clinicalhouse.pqrsf.dto.SolicitudInternaDTO;
import co.clinicalhouse.pqrsf.mail.Firma;
import co.clinicalhouse.pqrsf.model.Salida;
import co.clinicalhouse.pqrsf.model.SalidaAdjunto;
import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.SalidaRepository;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.security.AlcanceSedes;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Salidas con consecutivo CH-AAAA-0001: respuestas a PQRSF y reintegros, y solicitudes internas a otras entidades. Todas toman el
 * siguiente número de la misma cuenta, en el orden en que salen.
 */
@Service
public class SalidaService {

    /** Al viajar por correo los archivos crecen un tercio, y Gmail y Outlook rechazan los mensajes muy pesados. */
    static final long MAX_BYTES = 15L * 1024 * 1024;
    private static final int MAX_CORREOS = 10;

    private final SalidaRepository repository;
    private final ConsecutivoService consecutivos;
    private final FileStorageService archivos;
    private final EmailService correo;
    private final AuditoriaService auditoria;
    private final ConfiguracionService configuracion;
    private final UsuarioRepository usuarios;

    public SalidaService(SalidaRepository repository, ConsecutivoService consecutivos, FileStorageService archivos, EmailService correo,
                         AuditoriaService auditoria, ConfiguracionService configuracion, UsuarioRepository usuarios) {
        this.repository = repository;
        this.consecutivos = consecutivos;
        this.archivos = archivos;
        this.correo = correo;
        this.auditoria = auditoria;
        this.configuracion = configuracion;
        this.usuarios = usuarios;
    }

    /**
     * Consecutivo de la respuesta con la que se soluciona una solicitud. Va en la misma transacción: si el cierre no se guarda,
     * el número no se gasta.
     *
     * @param tipo {@link Salida#PQRSF}, {@link Salida#REINTEGRO} o {@link Salida#TUTELA}
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public String numerarRespuesta(String tipo, String radicado, String sede, String correoDestino, String usuario) {
        Salida s = new Salida(siguiente(null), tipo, radicado, sede, "Respuesta a la solicitud " + radicado, usuario, nombre(usuario));
        s.setCorreoDestino(correoDestino);
        return repository.saveAndFlush(s).getConsecutivo();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void moverDeSede(String consecutivo, String sede) {
        if (consecutivo != null) repository.moverDeSede(consecutivo, sede);
    }

    /** Numera, envía y guarda una solicitud interna. Si el correo no sale, no se guarda ni se gasta el número. */
    @Transactional
    public SalidaDTO enviarInterna(SolicitudInternaDTO dto, List<MultipartFile> files, String usuario, String ip, String userAgent) {
        String sede = configuracion.validarSede(dto.getSede());
        String destino = correos(dto.getCorreoDestino(), "de destino");
        String copia = StringUtils.hasText(dto.getCopia()) ? correos(dto.getCopia(), "de la copia") : null;
        List<MultipartFile> lista = files == null ? List.of() : files.stream().filter(f -> f != null && !f.isEmpty()).toList();
        archivos.validarArchivos(lista);
        if (lista.stream().mapToLong(MultipartFile::getSize).sum() > MAX_BYTES) {
            throw new IllegalArgumentException("Los archivos suman más de 15 MB y el correo no los recibiría. Envíe menos archivos o más livianos.");
        }

        Salida s = new Salida(siguiente(dto.getSerie()), Salida.INTERNA, null, sede, dto.getAsunto().trim().replaceAll("\\s+", " "), usuario, nombre(usuario));
        s.setEntidad(dto.getEntidad().trim());
        s.setDirigidoA(StringUtils.hasText(dto.getDirigidoA()) ? dto.getDirigidoA().trim() : null);
        s.setCorreoDestino(destino);
        s.setCopia(copia);
        s.setMensaje(dto.getMensaje().trim());
        try {
            for (MultipartFile f : lista) {
                // Algunos navegadores mandan la ruta completa: solo interesa el nombre
                String nombre = f.getOriginalFilename() == null ? "archivo" : f.getOriginalFilename().replaceAll(".*[/\\\\]", "").replaceAll("\\p{Cntrl}", "");
                String almacenado = archivos.guardarArchivo(f, "int_");
                s.addAdjunto(new SalidaAdjunto(nombre, almacenado, archivos.getRutaAlmacenamiento().resolve(almacenado).toString(),
                        f.getContentType() != null ? f.getContentType() : "application/octet-stream", f.getSize()));
            }
            repository.saveAndFlush(s); // antes de enviar: lo que no se pueda guardar, que no salga
            s.setEnviado(correo.enviarSolicitudInterna(s, Firma.de(usuarios.findByCorreo(usuario).orElse(null))));
        } catch (RuntimeException e) {
            s.getAdjuntos().forEach(a -> new File(a.getRutaAlmacenamiento()).delete());
            throw e;
        }

        auditoria.registrar("SOLICITUD_INTERNA", s.getConsecutivo(), "ENVIO_SOLICITUD_INTERNA", usuario, ip, userAgent, new CambiosAuditoria()
                .dato("entidad", s.getEntidad()).dato("destino", destino).dato("copia", copia).dato("asunto", s.getAsunto()).dato("sede", sede)
                .dato("smtp", s.getEnviado())
                .dato("archivos", s.getAdjuntos().isEmpty() ? null : s.getAdjuntos().stream().map(SalidaAdjunto::getNombreOriginal).collect(Collectors.joining(", ")))
                .json());
        return SalidaDTO.de(s, true, true);
    }

    /** @param tipo INTERNA, PQRSF, REINTEGRO o vacío = todas las salidas */
    @Transactional(readOnly = true)
    public Page<SalidaDTO> listar(String tipo, String termino, String sede, LocalDate desde, LocalDate hasta, int page, int size, Set<String> alcance) {
        Specification<Salida> filtro = (root, q, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            Predicate visible = AlcanceSedes.predicado(cb, root.get("sede"), alcance);
            if (visible != null) ps.add(visible);
            if (StringUtils.hasText(tipo)) ps.add(cb.equal(root.get("tipo"), tipo));
            if (StringUtils.hasText(sede) && !"todos".equalsIgnoreCase(sede)) ps.add(cb.equal(cb.lower(root.get("sede")), sede.toLowerCase(Locale.ROOT)));
            if (desde != null) ps.add(cb.greaterThanOrEqualTo(root.get("fecha"), desde.atStartOfDay()));
            if (hasta != null) ps.add(cb.lessThan(root.get("fecha"), hasta.plusDays(1).atStartOfDay()));
            if (StringUtils.hasText(termino)) {
                String like = "%" + termino.trim().toLowerCase(Locale.ROOT) + "%";
                ps.add(cb.or(java.util.stream.Stream.of("consecutivo", "radicado", "entidad", "dirigidoA", "correoDestino", "asunto")
                        .map(c -> cb.like(cb.lower(cb.coalesce(root.get(c), "")), like)).toArray(Predicate[]::new)));
            }
            return cb.and(ps.toArray(Predicate[]::new));
        };
        return repository.findAll(filtro, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200), Sort.by(Sort.Direction.DESC, "id")))
                .map(s -> SalidaDTO.de(s, false, false));
    }

    @Transactional(readOnly = true)
    public SalidaDTO abrirInterna(Long id, boolean conAdjuntos) {
        return SalidaDTO.de(interna(id), true, conAdjuntos);
    }

    @Transactional(readOnly = true)
    public String sedeDe(Long id) {
        return interna(id).getSede();
    }

    private Salida interna(Long id) {
        return repository.findById(id).filter(s -> Salida.INTERNA.equals(s.getTipo()))
                .orElseThrow(() -> new IllegalArgumentException("Esa solicitud interna no existe."));
    }

    private String siguiente(String serie) {
        return consecutivos.siguienteCon(serie, ConsecutivoService.SALIDA, repository::findMayorConsecutivo, repository::existsByConsecutivo);
    }

    private String nombre(String usuario) {
        return usuarios.findByCorreo(usuario).map(Usuario::getNombre).orElse(usuario);
    }

    /** "a@x.co; b@y.co" → "a@x.co, b@y.co", validados y sin repetidos. */
    private static String correos(String texto, String cual) {
        List<String> lista = java.util.Arrays.stream(texto.trim().toLowerCase(Locale.ROOT).split("[,;\\s]+")).filter(c -> !c.isEmpty()).distinct().toList();
        for (String c : lista) {
            if (!c.matches("[^@<>\"]+@[^@<>\"]+\\.[^@<>\".]+")) throw new IllegalArgumentException("El correo " + cual + " no es válido: " + c);
        }
        if (lista.isEmpty()) throw new IllegalArgumentException("Escriba el correo " + cual + ".");
        if (lista.size() > MAX_CORREOS || String.join(", ", lista).length() > 1000) {
            throw new IllegalArgumentException("Son demasiados correos: el máximo es " + MAX_CORREOS + ".");
        }
        return String.join(", ", lista);
    }
}
