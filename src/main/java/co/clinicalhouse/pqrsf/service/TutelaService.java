package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.TutelaDatosDTO;
import co.clinicalhouse.pqrsf.dto.TutelaResponseDTO;
import co.clinicalhouse.pqrsf.dto.TutelaResponseDTO.Relacionada;
import co.clinicalhouse.pqrsf.mail.Firma;
import co.clinicalhouse.pqrsf.model.Salida;
import co.clinicalhouse.pqrsf.model.TipoTutela;
import co.clinicalhouse.pqrsf.model.Tutela;
import co.clinicalhouse.pqrsf.model.TutelaAdjunto;
import co.clinicalhouse.pqrsf.model.TutelaTraza;
import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.TipoTutelaRepository;
import co.clinicalhouse.pqrsf.repository.TutelaRepository;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.security.AlcanceSedes;
import co.clinicalhouse.pqrsf.sla.SlaPolicy;
import co.clinicalhouse.pqrsf.util.AlGuardar;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Tutelas, desacatos y requerimientos de entes de control: sala de espera, radicación (TUT-CH-00001-27) y gestión hasta la respuesta. */
@Service
public class TutelaService {

    public static final String SIN_ASIGNAR = "Sin asignar";
    private static final String AUDITORIA = "TUTELA";
    /** Los juzgados suelen enviar más documentos que un ciudadano: auto, escrito de tutela, anexos… */
    public static final int MAX_ARCHIVOS = 10;
    public static final long MAX_BYTES = 45L * 1024 * 1024;
    private static final String EXTENSIONES = "(?i).*\\.(pdf|docx?|jpe?g|png)$";
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy, h:mm a", Locale.forLanguageTag("es-CO"));

    /** El correo con el que llegó. {@code motivo}: por qué se tomó como tutela; {@code notas}: lo que hay que confirmar. */
    public record Recepcion(String mensajeId, String remitente, String nombreRemitente, String mensaje, String motivo, List<String> notas) {}

    private final TutelaRepository repository;
    private final TipoTutelaRepository tipos;
    private final FileStorageService archivos;
    private final AuditoriaService auditoria;
    private final EmailService correo;
    private final ConfiguracionService configuracion;
    private final UsuarioRepository usuarios;
    private final ConsecutivoService consecutivos;
    private final SalidaService salidas;

    @PersistenceContext
    private EntityManager em;

    public TutelaService(TutelaRepository repository, TipoTutelaRepository tipos, FileStorageService archivos, AuditoriaService auditoria,
                         EmailService correo, ConfiguracionService configuracion, UsuarioRepository usuarios, ConsecutivoService consecutivos,
                         SalidaService salidas) {
        this.repository = repository;
        this.tipos = tipos;
        this.archivos = archivos;
        this.auditoria = auditoria;
        this.correo = correo;
        this.configuracion = configuracion;
        this.usuarios = usuarios;
        this.consecutivos = consecutivos;
        this.salidas = salidas;
    }

    // =====================================================================
    // ENTRADA: SALA DE ESPERA Y RADICACIÓN
    // =====================================================================

    /** ¿Ese archivo se puede guardar? (los comprimidos y otros formatos se quedan en el correo original). */
    public static boolean admite(String nombre) {
        return nombre != null && nombre.matches(EXTENSIONES);
    }

    /**
     * Guarda lo que llegó y, si {@code radicar} y no falta ningún dato, le da número de una vez; si no, queda en la sala de espera.
     *
     * @param recepcion el correo; null si la escribió un funcionario sin correo
     * @param serie     numeración elegida; vacía = la principal
     * @param usuario   correo del funcionario, o el nombre del proceso automático
     */
    @Transactional
    public TutelaResponseDTO crear(TutelaDatosDTO datos, List<MultipartFile> files, Recepcion recepcion, boolean radicar, String serie,
                                   String usuario, String ip, String navegador) {
        List<MultipartFile> lista = files == null ? List.of() : files.stream().filter(f -> f != null && !f.isEmpty()).toList();
        validarArchivos(lista);
        Tutela t = new Tutela();
        t.setOrigen(recepcion == null ? "MANUAL" : "CORREO");
        t.setRadicadoPor(usuario);
        t.setRadicadoPorNombre(nombre(usuario));
        aplicar(t, datos);
        ponerSede(t, datos.sede());
        ponerResponsable(t, datos.responsable(), usuario);
        if (recepcion != null) {
            t.setMensajeId(cortar(recepcion.mensajeId(), 300));
            t.setRemitente(cortar(recepcion.remitente(), 150));
            t.setNombreRemitente(cortar(recepcion.nombreRemitente(), 150));
            t.setMensaje(cortar(recepcion.mensaje(), 50000));
            t.setMotivo(cortar(recepcion.motivo(), 500));
            t.setNotas(String.join("\n", recepcion.notas().stream().map(n -> n.replaceAll("\\s+", " ")).toList()));
        }
        List<TutelaAdjunto> guardados = new ArrayList<>();
        try {
            guardar(t, lista, TutelaAdjunto.RECIBIDO, "tut_", guardados);
            t.addTraza(new TutelaTraza(null, t.getEstado(), recepcion == null ? "La registró un funcionario." : "Llegó por correo"
                    + (vacio(t.getRemitente()) ? "" : " de " + t.getRemitente()) + (vacio(t.getMotivo()) ? "" : " (" + t.getMotivo() + ")") + ".", usuario));
            t = repository.saveAndFlush(t);
            if (radicar && t.faltantes().isEmpty()) numerar(t, serie, usuario);
            repository.saveAndFlush(t);
        } catch (RuntimeException e) {
            borrar(guardados);
            throw e;
        }
        auditoria.registrar(AUDITORIA, referencia(t), t.radicada() ? "RADICACION_TUTELA" : "RECEPCION_TUTELA", usuario, ip, navegador, resumen(t).json());
        TutelaResponseDTO dto = dto(t, true);
        AlGuardar.ejecutar(() -> correo.enviarAvisoTutela(dto));
        avisarEncargado(t, usuario);
        return dto;
    }

    /** Una persona la revisó: se radica. */
    @Transactional
    public TutelaResponseDTO aceptar(Long id, String serie, String usuario, String ip, String navegador) {
        Tutela t = enEspera(id, Tutela.EN_ESPERA);
        List<String> faltan = t.faltantes();
        if (!faltan.isEmpty()) throw new IllegalArgumentException("Antes de radicarla complete: " + String.join(", ", faltan) + ".");
        t.setRadicadoPor(usuario);
        t.setRadicadoPorNombre(nombre(usuario));
        numerar(t, serie, usuario);
        repository.saveAndFlush(t);
        auditoria.registrar(AUDITORIA, t.getConsecutivo(), "RADICACION_TUTELA", usuario, ip, navegador, resumen(t).json());
        return dto(t, true);
    }

    @Transactional
    public TutelaResponseDTO cancelar(Long id, String motivo, String usuario, String ip, String navegador) {
        String razon = motivo == null ? "" : motivo.trim();
        if (razon.length() < 5 || razon.length() > 500) throw new IllegalArgumentException("Escriba por qué se cancela (entre 5 y 500 caracteres).");
        Tutela t = enEspera(id, Tutela.EN_ESPERA);
        t.setMotivoCancelacion(razon);
        return mover(t, Tutela.CANCELADA, "Cancelada: " + razon, "CANCELACION_TUTELA", usuario, ip, navegador);
    }

    /** Se canceló por error: vuelve a la sala de espera. */
    @Transactional
    public TutelaResponseDTO devolver(Long id, String usuario, String ip, String navegador) {
        Tutela t = enEspera(id, Tutela.CANCELADA);
        t.setMotivoCancelacion(null);
        return mover(t, Tutela.EN_ESPERA, "Volvió a la sala de espera.", "DEVOLUCION_TUTELA", usuario, ip, navegador);
    }

    /** Las que esperan decisión (primero la que vence antes) o las canceladas (la más reciente primero). */
    @Transactional(readOnly = true)
    public List<TutelaResponseDTO> espera(boolean canceladas, Set<String> alcance) {
        return (canceladas ? repository.findTop200ByEstadoOrderByFechaActualizacionDesc(Tutela.CANCELADA)
                : repository.findTop200ByEstadoOrderByFechaLimiteAsc(Tutela.EN_ESPERA)).stream()
                .filter(t -> AlcanceSedes.visible(alcance, t.getSede())).map(t -> dto(t, false)).toList();
    }

    /** Lo que ya entró con ese correo, para no recibirlo dos veces. */
    @Transactional(readOnly = true)
    public java.util.Optional<TutelaResponseDTO> porMensaje(String mensajeId) {
        return repository.findByMensajeId(mensajeId).map(t -> dto(t, false));
    }

    /** Otras del mismo proceso, sin contar las canceladas. */
    @Transactional(readOnly = true)
    public List<Relacionada> delProceso(String radicadoExterno, Long menos) {
        if (vacio(radicadoExterno)) return List.of();
        return repository.findByRadicadoExternoOrderByIdAsc(radicadoExterno.trim()).stream()
                .filter(t -> !t.getId().equals(menos) && !Tutela.CANCELADA.equals(t.getEstado()))
                .map(t -> new Relacionada(t.getId(), t.getConsecutivo(), t.getTipo() == null ? null : t.getTipo().getNombre(), t.getEstado(), t.getFechaRecepcion())).toList();
    }

    /** Desde cuándo y hasta cuándo: el término que dice el documento manda; si no dice, el del tipo; sin tipo, 24 horas para que no se pase. */
    public static LocalDateTime limite(LocalDateTime desde, int plazo, String unidad) {
        return TipoTutela.DIAS_HABILES.equals(unidad) ? SlaPolicy.getJornada().finDelDiaHabil(desde, plazo) : desde.plusHours(plazo);
    }

    private void numerar(Tutela t, String serie, String usuario) {
        String anterior = t.getEstado();
        t.setConsecutivo(consecutivos.siguienteCon(serie, ConsecutivoService.TUTELA, repository::findMayorConsecutivo, repository::existsByConsecutivo));
        t.setEstado(Tutela.RADICADO);
        t.setFechaRadicacion(LocalDateTime.now());
        t.setFechaActualizacion(t.getFechaRadicacion());
        t.addTraza(new TutelaTraza(anterior, Tutela.RADICADO, "Radicada con el consecutivo " + t.getConsecutivo() + ". Vence el "
                + t.getFechaLimite().format(FECHA) + ".", usuario));
    }

    private TutelaResponseDTO mover(Tutela t, String estado, String nota, String accion, String usuario, String ip, String navegador) {
        String anterior = t.getEstado();
        t.setEstado(estado);
        t.setFechaActualizacion(LocalDateTime.now());
        t.addTraza(new TutelaTraza(anterior, estado, nota, usuario));
        repository.saveAndFlush(t);
        auditoria.registrar(AUDITORIA, referencia(t), accion, usuario, ip, navegador, resumen(t).dato("motivo", t.getMotivoCancelacion()).json());
        return dto(t, true);
    }

    private Tutela enEspera(Long id, String estado) {
        Tutela t = paraCambiar(id);
        if (!estado.equals(t.getEstado())) {
            throw new IllegalArgumentException("Otra persona ya la resolvió" + (t.getConsecutivo() == null ? "." : ": es la " + t.getConsecutivo() + "."));
        }
        return t;
    }

    // =====================================================================
    // DATOS
    // =====================================================================

    /** Corrige los datos o el término. Si cambia la fecha límite, los avisos de vencimiento vuelven a empezar. */
    @Transactional
    public TutelaResponseDTO editar(Long id, TutelaDatosDTO d, String usuario, String ip, String navegador) {
        Tutela t = paraCambiar(id);
        if (Tutela.SOLUCIONADO.equals(t.getEstado()) || Tutela.CANCELADA.equals(t.getEstado())) {
            throw new IllegalArgumentException("Ya está " + (t.radicada() ? "solucionada" : "cancelada") + " y sus datos no se pueden modificar.");
        }
        Map<String, String> antes = valores(t);
        LocalDateTime limite = t.getFechaLimite();
        aplicar(t, d);
        if (t.radicada()) {
            List<String> faltan = t.faltantes();
            if (!faltan.isEmpty()) throw new IllegalArgumentException("Ya está radicada: no puede quedar sin " + String.join(", ", faltan) + ".");
        } else {
            ponerSede(t, d.sede());
            String encargado = t.getResponsableAsignado();
            ponerResponsable(t, d.responsable(), usuario);
            if (!encargado.equalsIgnoreCase(t.getResponsableAsignado())) avisarEncargado(t, usuario);
        }
        if (!t.getFechaLimite().equals(limite)) t.setAvisoEnviado(null);
        CambiosAuditoria cambios = new CambiosAuditoria();
        List<String> texto = new ArrayList<>();
        valores(t).forEach((campo, valor) -> {
            String previo = antes.get(campo);
            if (Objects.equals(previo, valor)) return;
            cambios.cambio(campo, previo, valor);
            texto.add(campo + ": " + (previo == null ? "sin dato" : cortar(previo, 120)) + " → " + (valor == null ? "sin dato" : cortar(valor, 120)));
        });
        if (texto.isEmpty()) return dto(t, true);
        t.setFechaActualizacion(LocalDateTime.now());
        t.addTraza(new TutelaTraza(t.getEstado(), t.getEstado(), "Datos corregidos. " + String.join("; ", texto) + ".", usuario));
        repository.saveAndFlush(t);
        auditoria.registrar(AUDITORIA, referencia(t), "EDICION_TUTELA", usuario, ip, navegador, cambios.json());
        return dto(t, true);
    }

    private void aplicar(Tutela t, TutelaDatosDTO d) {
        TipoTutela tipo = d.tipoId() == null ? null : tipos.findById(d.tipoId()).orElseThrow(() -> new IllegalArgumentException("Ese tipo ya no existe. Elija otro."));
        if (tipo != null && !tipo.getActivo() && (t.getTipo() == null || !t.getTipo().getId().equals(tipo.getId()))) {
            throw new IllegalArgumentException("El tipo «" + tipo.getNombre() + "» está inactivo. Elija otro.");
        }
        String correoEntidad = texto(d.correoEntidad(), 150, "El correo");
        if (correoEntidad != null && !correoEntidad.matches("[^@\\s,;]+@[^@\\s,;]+\\.[^@\\s,;]{2,}")) {
            throw new IllegalArgumentException("El correo del juzgado o ente no es válido.");
        }
        t.setTipo(tipo);
        t.setRadicadoExterno(numero(texto(d.radicadoExterno(), 60, "El número del proceso u oficio")));
        t.setEntidad(texto(d.entidad(), 200, "El juzgado o ente"));
        t.setCorreoEntidad(correoEntidad == null ? null : correoEntidad.toLowerCase(Locale.ROOT));
        t.setAccionante(texto(d.accionante(), 200, "El accionante"));
        t.setAccionanteDocumento(documento(d.accionanteDocumento(), "El documento del accionante"));
        t.setAfectado(texto(d.afectado(), 200, "El paciente"));
        t.setAfectadoDocumento(documento(d.afectadoDocumento(), "El documento del paciente"));
        t.setAccionado(texto(d.accionado(), 300, "El accionado"));
        t.setAsunto(texto(d.asunto(), 300, "El asunto"));
        t.setDescripcion(largo(d.descripcion(), "La descripción"));
        t.setObservaciones(largo(d.observaciones(), "Las observaciones"));

        LocalDateTime desde = d.fechaRecepcion() == null ? LocalDateTime.now() : d.fechaRecepcion();
        if (desde.isAfter(LocalDateTime.now().plusMinutes(10))) throw new IllegalArgumentException("La fecha de notificación no puede ser futura.");
        if (desde.toLocalDate().isBefore(LocalDate.now().minusYears(5))) throw new IllegalArgumentException("Revise la fecha de notificación.");
        String unidad = StringUtils.hasText(d.unidad()) ? d.unidad() : tipo != null ? tipo.getUnidad() : TipoTutela.HORAS;
        if (!TipoTutela.HORAS.equals(unidad) && !TipoTutela.DIAS_HABILES.equals(unidad)) throw new IllegalArgumentException("El término va en horas o en días hábiles.");
        int plazo = d.plazo() != null ? d.plazo() : tipo != null ? tipo.getPlazo() : 24;
        if (plazo < 1 || plazo > (TipoTutela.HORAS.equals(unidad) ? 2160 : 90)) throw new IllegalArgumentException("Revise el término para responder.");
        if (d.fechaLimite() != null && !d.fechaLimite().isAfter(desde)) throw new IllegalArgumentException("La fecha límite debe ser posterior a la notificación.");
        t.setFechaRecepcion(desde);
        t.setPlazo(plazo);
        t.setUnidad(unidad);
        t.setLimiteExacto(d.fechaLimite() != null);
        t.setFechaLimite(d.fechaLimite() != null ? d.fechaLimite() : limite(desde, plazo, unidad));
    }

    /** El número del proceso judicial se guarda sin guiones ni espacios, para reconocer el mismo proceso se escriba como se escriba. */
    private static String numero(String v) {
        if (v == null) return null;
        String soloDigitos = v.replaceAll("[\\s.\\-–]", "");
        return soloDigitos.matches("\\d{23}") ? soloDigitos : v;
    }

    /** Lo que se compara para saber qué cambió, con el nombre que ve la persona. */
    private static Map<String, String> valores(Tutela t) {
        Map<String, String> v = new java.util.LinkedHashMap<>();
        v.put("Tipo", t.getTipo() == null ? null : t.getTipo().getNombre());
        v.put("Número del proceso u oficio", t.getRadicadoExterno());
        v.put("Juzgado o ente", t.getEntidad());
        v.put("Correo para responder", t.getCorreoEntidad());
        v.put("Accionante", t.getAccionante());
        v.put("Documento del accionante", t.getAccionanteDocumento());
        v.put("Paciente", t.getAfectado());
        v.put("Documento del paciente", t.getAfectadoDocumento());
        v.put("Accionado", t.getAccionado());
        v.put("Asunto", t.getAsunto());
        v.put("Descripción", t.getDescripcion());
        v.put("Observaciones", t.getObservaciones());
        v.put("Notificada el", t.getFechaRecepcion().format(FECHA));
        v.put("Término", Boolean.TRUE.equals(t.getLimiteExacto()) ? "Hasta la fecha indicada" : TipoTutelaService.termino(t.getPlazo(), t.getUnidad()));
        v.put("Fecha límite", t.getFechaLimite().format(FECHA));
        v.put("Sede", t.getSede());
        v.put("Responsable", t.getResponsableAsignado());
        return v;
    }

    // =====================================================================
    // BANDEJA
    // =====================================================================

    /** @param desde y {@code hasta}: por fecha de radicación (consolidado); null = todas */
    @Transactional(readOnly = true)
    public Page<TutelaResponseDTO> listar(String estado, String clase, Long tipoId, String responsable, String sede, String termino,
                                          LocalDate desde, LocalDate hasta, int page, int size, Set<String> alcance) {
        return listar(estado, clase, tipoId, responsable, sede, termino, null, desde, hasta, false, page, size, alcance);
    }

    /**
     * La bandeja: primero las que faltan por responder, empezando por la que vence antes; las solucionadas van al final.
     *
     * @param plazo vencidas | hoy (vencen hoy) | despues (vencen otro día): solo las que faltan por responder. Vacío o «todos», todas
     */
    @Transactional(readOnly = true)
    public Page<TutelaResponseDTO> bandeja(String estado, String clase, Long tipoId, String responsable, String sede, String termino, String plazo,
                                           int page, int size, Set<String> alcance) {
        return listar(estado, clase, tipoId, responsable, sede, termino, plazo, null, null, true, page, size, alcance);
    }

    private Page<TutelaResponseDTO> listar(String estado, String clase, Long tipoId, String responsable, String sede, String termino, String plazo,
                                           LocalDate desde, LocalDate hasta, boolean porVencer, int page, int size, Set<String> alcance) {
        LocalDateTime ahora = LocalDateTime.now();
        Page<Tutela> pagina = repository.findAll((root, q, cb) -> {
            List<Predicate> ps = radicadas(root, cb, alcance);
            Predicate solucionada = cb.equal(root.get("estado"), Tutela.SOLUCIONADO);
            if (elegido(plazo)) {
                jakarta.persistence.criteria.Path<LocalDateTime> limite = root.get("fechaLimite");
                LocalDateTime manana = ahora.toLocalDate().plusDays(1).atStartOfDay();
                ps.add(cb.not(solucionada));
                switch (plazo.trim().toLowerCase(Locale.ROOT)) {
                    case "vencidas" -> ps.add(cb.lessThanOrEqualTo(limite, ahora));
                    case "hoy" -> { ps.add(cb.greaterThan(limite, ahora)); ps.add(cb.lessThan(limite, manana)); }
                    case "despues" -> ps.add(cb.greaterThanOrEqualTo(limite, manana));
                    default -> throw new IllegalArgumentException("Plazo no válido: " + plazo);
                }
            }
            // La consulta que solo cuenta no lleva orden
            if (porVencer && q.getResultType() == Tutela.class) {
                q.orderBy(cb.asc(cb.<Integer>selectCase().when(solucionada, 1).otherwise(0)),
                        cb.asc(cb.<LocalDateTime>selectCase().when(solucionada, cb.nullLiteral(LocalDateTime.class)).otherwise(root.<LocalDateTime>get("fechaLimite"))),
                        cb.desc(root.get("fechaActualizacion")), cb.desc(root.get("id")));
            }
            if (elegido(sede)) ps.add("sin-sede".equalsIgnoreCase(sede.trim())
                    ? cb.or(cb.isNull(root.get("sede")), cb.equal(cb.trim(root.get("sede")), ""))
                    : cb.equal(cb.lower(root.get("sede")), sede.trim().toLowerCase(Locale.ROOT)));
            if (elegido(estado)) ps.add(cb.equal(root.get("estado"), estado.trim().toLowerCase(Locale.ROOT)));
            if (elegido(clase)) ps.add(cb.equal(root.get("tipo").get("clase"), clase.trim()));
            if (tipoId != null) ps.add(cb.equal(root.get("tipo").get("id"), tipoId));
            if (elegido(responsable)) ps.add(cb.equal(cb.lower(root.get("responsableAsignado")), responsable.trim().toLowerCase(Locale.ROOT)));
            if (desde != null) ps.add(cb.greaterThanOrEqualTo(root.get("fechaRadicacion"), desde.atStartOfDay()));
            if (hasta != null) ps.add(cb.lessThan(root.get("fechaRadicacion"), hasta.plusDays(1).atStartOfDay()));
            if (StringUtils.hasText(termino)) {
                String like = "%" + termino.trim().toLowerCase(Locale.ROOT) + "%";
                List<Predicate> campos = new ArrayList<>();
                for (String c : List.of("consecutivo", "consecutivoRespuesta", "entidad", "accionante", "accionanteDocumento", "afectado",
                        "afectadoDocumento", "asunto")) campos.add(cb.like(cb.lower(cb.coalesce(root.<String>get(c), "")), like));
                // El número del proceso se guarda sin guiones: se encuentra también si se busca con ellos
                String numero = termino.replaceAll("[\\s.\\-–]", "");
                campos.add(cb.like(cb.lower(cb.coalesce(root.<String>get("radicadoExterno"), "")), numero.matches("\\d{8,}") ? "%" + numero + "%" : like));
                ps.add(cb.or(campos.toArray(new Predicate[0])));
            }
            return cb.and(ps.toArray(new Predicate[0]));
        }, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200),
                porVencer ? Sort.unsorted() : Sort.by(Sort.Direction.DESC, "fechaRadicacion", "id")));
        return pagina.map(t -> dto(t, false));
    }

    private static boolean elegido(String filtro) {
        return StringUtils.hasText(filtro) && !"todos".equalsIgnoreCase(filtro.trim());
    }

    /** Lo radicado y visible: ni la sala de espera ni las canceladas salen en la bandeja. */
    private static List<Predicate> radicadas(Root<Tutela> root, CriteriaBuilder cb, Set<String> alcance) {
        List<Predicate> ps = new ArrayList<>();
        ps.add(root.get("estado").in(Tutela.ESTADOS));
        Predicate porAlcance = AlcanceSedes.predicado(cb, root.get("sede"), alcance);
        if (porAlcance != null) ps.add(porAlcance);
        return ps;
    }

    @Transactional(readOnly = true)
    public Map<String, Long> estadisticas(Set<String> alcance) {
        long total = repository.count((root, q, cb) -> cb.and(radicadas(root, cb, alcance).toArray(new Predicate[0])));
        long verde = 0, amarillo = 0, rojo = 0, nuevos = 0, pendientes = 0;
        for (Tutela t : repository.findAbiertas()) {
            if (!t.radicada() || !AlcanceSedes.visible(alcance, t.getSede())) continue;
            pendientes++;
            SlaPolicy.Semaforo color = SlaPolicy.urgencia(TutelaResponseDTO.semaforo(t));
            if (color != SlaPolicy.Semaforo.ROJO && Tutela.RADICADO.equals(t.getEstado())) nuevos++;
            switch (color) {
                case ROJO -> rojo++;
                case AMARILLO -> amarillo++;
                default -> verde++;
            }
        }
        return Map.of("total", total, "pendientes", pendientes, "nuevos", nuevos, "verde", verde, "amarillo", amarillo, "rojo", rojo);
    }

    /** Cuántas esperan decisión. */
    @Transactional(readOnly = true)
    public long enEspera(Set<String> alcance) {
        return repository.findAbiertas().stream().filter(t -> !t.radicada() && AlcanceSedes.visible(alcance, t.getSede())).count();
    }

    // =====================================================================
    // GESTIÓN
    // =====================================================================

    /** Sede y estado, para saber qué permiso se necesita. */
    @Transactional(readOnly = true)
    public Tutela ficha(Long id) {
        return buscar(id);
    }

    @Transactional
    public TutelaResponseDTO detalle(Long id, String usuario, String ip) {
        Tutela t = buscar(id);
        auditoria.registrar(AUDITORIA, referencia(t), "CONSULTA_DETALLE", usuario, ip, null, null);
        return dto(t, true);
    }

    @Transactional
    public TutelaResponseDTO registrarDescarga(Long id, String formato, String usuario, String ip, String navegador) {
        FormatoDescarga f = FormatoDescarga.de(formato);
        Tutela t = buscar(id);
        t.addTraza(new TutelaTraza(t.getEstado(), t.getEstado(), f.descripcion(), usuario));
        repository.saveAndFlush(t);
        auditoria.registrar(AUDITORIA, referencia(t), f.accion(), usuario, ip, navegador, null);
        return dto(t, true);
    }

    /** Cambia el estado. Para solucionarla sin enviar correo (se respondió por la plataforma del juzgado) hay que explicar cómo se respondió. */
    @Transactional
    public TutelaResponseDTO cambiarEstado(Long id, String nuevoEstado, String observacion, String usuario, String ip, String navegador) {
        String nuevo = nuevoEstado == null ? "" : nuevoEstado.trim().toLowerCase(Locale.ROOT).replace('_', ' ');
        if (!Tutela.ESTADOS.contains(nuevo)) throw new IllegalArgumentException("Estado no válido: " + nuevoEstado);
        Tutela t = abierta(id);
        String anterior = t.getEstado();
        if (nuevo.equals(anterior)) return dto(t, true);
        String nota = largo(observacion, "La observación");
        boolean cierra = Tutela.SOLUCIONADO.equals(nuevo);
        if (cierra && (nota == null || nota.length() < 10)) {
            throw new IllegalArgumentException("Explique cómo se respondió, por ejemplo: «Se radicó por la plataforma del juzgado el 05/01» (al menos 10 caracteres).");
        }
        t.setEstado(nuevo);
        t.setFechaActualizacion(LocalDateTime.now());
        if (cierra) {
            t.setConsecutivoRespuesta(salidas.numerarRespuesta(Salida.TUTELA, t.getConsecutivo(), t.getSede(), t.getCorreoEntidad(), usuario));
        }
        t.addTraza(new TutelaTraza(anterior, nuevo, cierra ? nota + " | Consecutivo de respuesta: " + t.getConsecutivoRespuesta() : nota, usuario));
        repository.saveAndFlush(t);
        auditoria.registrar(AUDITORIA, t.getConsecutivo(), "CAMBIO_ESTADO", usuario, ip, navegador, new CambiosAuditoria()
                .dato("estadoAnterior", anterior).dato("nuevoEstado", nuevo).dato("consecutivoRespuesta", t.getConsecutivoRespuesta())
                .dato("observacion", nota).json());
        return dto(t, true);
    }

    /** Responde por correo al juzgado o al ente y la soluciona. Si el correo no sale, no se guarda nada ni se gasta el consecutivo. */
    @Transactional
    public TutelaResponseDTO solucionar(Long id, String destino, String respuesta, List<MultipartFile> files, String usuario, String ip, String navegador) {
        String mensaje = respuesta == null ? "" : respuesta.trim();
        if (mensaje.length() < 10) throw new IllegalArgumentException("Escriba la respuesta (al menos 10 caracteres).");
        List<MultipartFile> lista = files == null ? List.of() : files.stream().filter(f -> f != null && !f.isEmpty()).toList();
        validarArchivos(lista);
        if (lista.stream().mapToLong(MultipartFile::getSize).sum() > SalidaService.MAX_BYTES) {
            throw new IllegalArgumentException("Los archivos suman más de 15 MB y el correo no los recibiría. Envíe menos archivos o más livianos.");
        }
        Tutela t = abierta(id);
        String para = (StringUtils.hasText(destino) ? destino : t.getCorreoEntidad() == null ? "" : t.getCorreoEntidad()).trim().toLowerCase(Locale.ROOT);
        if (!para.matches("[^@\\s,;]+@[^@\\s,;]+\\.[^@\\s,;]{2,}")) throw new IllegalArgumentException("Escriba el correo al que se responde.");
        String anterior = t.getEstado();
        t.setEstado(Tutela.SOLUCIONADO);
        t.setCorreoEntidad(para);
        t.setFechaActualizacion(LocalDateTime.now());
        t.setConsecutivoRespuesta(salidas.numerarRespuesta(Salida.TUTELA, t.getConsecutivo(), t.getSede(), para, usuario));
        String asunto = cortar("Respuesta " + (t.esDeEnteControl() ? "al requerimiento " : "a la tutela, proceso ") + t.getRadicadoExterno()
                + (vacio(t.getAccionante()) ? "" : " · " + t.getAccionante()) + " · " + t.getConsecutivo() + " - IPS Clinical House", 290);
        List<TutelaAdjunto> enviados = new ArrayList<>();
        boolean salio;
        try {
            guardar(t, lista, TutelaAdjunto.RESPUESTA, "resp_", enviados);
            String nombres = String.join(", ", enviados.stream().map(TutelaAdjunto::getNombreOriginal).toList());
            t.addTraza(new TutelaTraza(anterior, Tutela.SOLUCIONADO, "Respuesta enviada por correo a " + para
                    + " | Consecutivo de respuesta: " + t.getConsecutivoRespuesta() + (enviados.isEmpty() ? "" : " | Archivos enviados: " + nombres)
                    + " | " + (mensaje.length() > 500 ? mensaje.substring(0, 500) + "…" : mensaje), usuario).conRespuesta(para, asunto, mensaje));
            repository.saveAndFlush(t); // antes de enviar: lo que no se pueda guardar, que no salga
            salio = correo.enviarSolucionTutela(t, asunto, mensaje, Firma.de(usuarios.findByCorreo(usuario).orElse(null)), enviados);
            auditoria.registrar(AUDITORIA, t.getConsecutivo(), "CAMBIO_ESTADO", usuario, ip, navegador, new CambiosAuditoria()
                    .dato("estadoAnterior", anterior).dato("nuevoEstado", Tutela.SOLUCIONADO).dato("consecutivoRespuesta", t.getConsecutivoRespuesta())
                    .dato("destino", para).dato("smtp", salio).dato("archivos", enviados.isEmpty() ? null : nombres).json());
        } catch (RuntimeException e) {
            borrar(enviados);
            throw e;
        }
        return dto(t, true);
    }

    @Transactional
    public TutelaResponseDTO asignarResponsable(Long id, String responsable, String usuario, String ip, String navegador) {
        Tutela t = radicada(id);
        String anterior = t.getResponsableAsignado();
        ponerResponsable(t, responsable, usuario);
        if (t.getResponsableAsignado().equalsIgnoreCase(anterior)) return dto(t, true);
        t.setFechaActualizacion(LocalDateTime.now());
        t.addTraza(new TutelaTraza(t.getEstado(), t.getEstado(), "Responsable asignado: " + t.getResponsableAsignado() + ".", usuario));
        repository.saveAndFlush(t);
        auditoria.registrar(AUDITORIA, t.getConsecutivo(), "ASIGNACION_RESPONSABLE", usuario, ip, navegador, new CambiosAuditoria()
                .dato("responsableAnterior", anterior).dato("nuevoResponsable", t.getResponsableAsignado()).json());
        avisarEncargado(t, usuario);
        return dto(t, true);
    }

    @Transactional
    public TutelaResponseDTO asignarSede(Long id, String sede, String usuario, String ip, String navegador) {
        Tutela t = radicada(id);
        String anterior = t.getSede();
        ponerSede(t, sede);
        if (Objects.equals(anterior, t.getSede())) return dto(t, true);
        salidas.moverDeSede(t.getConsecutivoRespuesta(), t.getSede());
        t.setFechaActualizacion(LocalDateTime.now());
        t.addTraza(new TutelaTraza(t.getEstado(), t.getEstado(), t.getSede() == null ? "Se quitó la sede (" + anterior + ")."
                : "Sede: " + t.getSede() + (anterior != null ? " (antes: " + anterior + ")" : "") + ".", usuario));
        repository.saveAndFlush(t);
        auditoria.registrar(AUDITORIA, t.getConsecutivo(), "ASIGNACION_SEDE", usuario, ip, navegador, new CambiosAuditoria().cambio("Sede", anterior, t.getSede()).json());
        return dto(t, true);
    }

    /** El funcionario cambió de nombre o se eliminó: sus tutelas siguen a su nombre nuevo o quedan sin asignar. */
    @Transactional
    public void cambiarFuncionario(String anterior, String nuevo, String usuario) {
        for (Tutela t : repository.findByResponsableAsignadoIgnoreCase(anterior)) {
            t.setResponsableAsignado(nuevo == null ? SIN_ASIGNAR : nuevo);
            t.addTraza(new TutelaTraza(t.getEstado(), t.getEstado(), nuevo == null ? "Quedó sin asignar: se eliminó el funcionario " + anterior + "."
                    : "El funcionario asignado cambió de nombre: " + anterior + " → " + nuevo + ".", usuario));
        }
    }

    // =====================================================================
    // AYUDAS
    // =====================================================================

    private void ponerResponsable(Tutela t, String responsable, String usuario) {
        String nombre = StringUtils.hasText(responsable) ? responsable.trim() : SIN_ASIGNAR;
        if (nombre.equalsIgnoreCase(t.getResponsableAsignado())) return;
        boolean quitar = SIN_ASIGNAR.equalsIgnoreCase(nombre);
        if (!quitar && encargado(nombre) == null) throw new IllegalArgumentException("El responsable debe ser un funcionario activo registrado en Usuarios.");
        t.setResponsableAsignado(quitar ? SIN_ASIGNAR : nombre);
        t.setAsignadaEl(quitar ? null : LocalDateTime.now());
        t.setAsignadaPor(quitar ? null : usuario);
    }

    private void ponerSede(Tutela t, String sede) {
        t.setSede(configuracion.validarSede(sede));
    }

    private Usuario encargado(String nombre) {
        return usuarios.findByActivoTrueOrderByNombreAsc().stream().filter(u -> u.getNombre().equalsIgnoreCase(nombre)).findFirst().orElse(null);
    }

    /** Le avisa por correo a quien quedó encargado, si no se la asignó él mismo. */
    private void avisarEncargado(Tutela t, String usuario) {
        Usuario u = encargado(t.getResponsableAsignado());
        if (u == null || u.getCorreo().equalsIgnoreCase(usuario)) return;
        TutelaResponseDTO dto = dto(t, false);
        String asignadaPor = nombre(usuario);
        AlGuardar.ejecutar(() -> correo.enviarAsignacionTutela(dto, u.getCorreo(), u.getNombre(), asignadaPor));
    }

    private void validarArchivos(List<MultipartFile> lista) {
        if (lista.size() > MAX_ARCHIVOS) throw new IllegalArgumentException("Solo se permiten " + MAX_ARCHIVOS + " archivos.");
        if (lista.stream().mapToLong(MultipartFile::getSize).sum() > MAX_BYTES) throw new IllegalArgumentException("Los archivos suman más de 45 MB.");
        for (MultipartFile f : lista) {
            if (!admite(f.getOriginalFilename())) {
                throw new IllegalArgumentException("«" + nombreDe(f) + "» no se puede guardar: use PDF, Word o imágenes (JPG, PNG).");
            }
        }
    }

    private void guardar(Tutela t, List<MultipartFile> lista, String tipo, String prefijo, List<TutelaAdjunto> guardados) {
        for (MultipartFile f : lista) {
            String almacenado = archivos.guardarArchivo(f, prefijo);
            TutelaAdjunto a = new TutelaAdjunto(tipo, nombreDe(f), almacenado, archivos.getRutaAlmacenamiento().resolve(almacenado).toString(),
                    cortar(f.getContentType() != null ? f.getContentType() : "application/octet-stream", 120), f.getSize());
            guardados.add(a);
            t.addAdjunto(a);
        }
    }

    /** Algunos navegadores mandan la ruta completa: solo interesa el nombre. */
    private static String nombreDe(MultipartFile f) {
        String n = f.getOriginalFilename() == null ? "archivo" : f.getOriginalFilename().replaceAll(".*[/\\\\]", "").replaceAll("\\p{Cntrl}", "");
        return n.length() > 250 ? n.substring(n.length() - 250) : n;
    }

    private static void borrar(List<TutelaAdjunto> lista) {
        lista.forEach(a -> new File(a.getRutaAlmacenamiento()).delete());
    }

    private Tutela abierta(Long id) {
        Tutela t = radicada(id);
        if (Tutela.SOLUCIONADO.equals(t.getEstado())) {
            throw new IllegalArgumentException("La " + t.getConsecutivo() + " ya está solucionada y su estado no se puede modificar.");
        }
        return t;
    }

    private Tutela radicada(Long id) {
        Tutela t = paraCambiar(id);
        if (!t.radicada()) throw new IllegalArgumentException("Primero hay que radicarla desde la sala de espera.");
        return t;
    }

    /** Reservada hasta terminar el cambio, para que dos personas a la vez no la cierren ni la numeren dos veces. */
    private Tutela paraCambiar(Long id) {
        Tutela t = buscar(id);
        em.lock(t, LockModeType.PESSIMISTIC_WRITE); // espera el turno…
        em.refresh(t); // …y lee lo que haya cambiado mientras tanto
        return t;
    }

    private Tutela buscar(Long id) {
        return repository.findById(id).orElseThrow(() -> new RuntimeException("No se encontró la tutela."));
    }

    private TutelaResponseDTO dto(Tutela t, boolean completo) {
        return TutelaResponseDTO.de(t, completo, completo ? delProceso(t.getRadicadoExterno(), t.getId()) : List.of());
    }

    private static CambiosAuditoria resumen(Tutela t) {
        return new CambiosAuditoria().dato("tipo", t.getTipo() == null ? null : t.getTipo().getNombre()).dato("entidad", t.getEntidad())
                .dato("radicadoExterno", t.getRadicadoExterno()).dato("asunto", t.getAsunto());
    }

    /** Su número o, mientras no lo tenga, con qué se identifica en la auditoría. */
    private static String referencia(Tutela t) {
        return t.getConsecutivo() != null ? t.getConsecutivo() : "TUTELA-" + t.getId();
    }

    private String nombre(String usuario) {
        return usuarios.findByCorreo(usuario).map(Usuario::getNombre).orElse(usuario);
    }

    private static String texto(String v, int max, String nombre) {
        String s = v == null ? "" : v.trim().replaceAll("\\s+", " ");
        if (s.length() > max) throw new IllegalArgumentException(nombre + " es demasiado largo (máximo " + max + " caracteres).");
        return s.isEmpty() ? null : s;
    }

    /** Documento de identidad: solo números, como en todo el sistema. */
    private static String documento(String v, String nombre) {
        String s = v == null ? "" : v.trim();
        if (s.isEmpty()) return null;
        if (!s.matches("[0-9]{3,15}")) throw new IllegalArgumentException(nombre + " lleva solo números, entre 3 y 15.");
        return s;
    }

    private static String largo(String v, String nombre) {
        String s = v == null ? "" : v.trim();
        if (s.length() > 20000) throw new IllegalArgumentException(nombre + " no puede pasar de 20000 caracteres.");
        return s.isEmpty() ? null : s;
    }

    private static boolean vacio(String s) {
        return s == null || s.isBlank();
    }

    private static String cortar(String v, int max) {
        return v == null || v.length() <= max ? v : v.substring(0, max);
    }
}
