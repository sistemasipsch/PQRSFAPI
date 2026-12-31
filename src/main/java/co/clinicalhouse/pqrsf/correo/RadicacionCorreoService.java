package co.clinicalhouse.pqrsf.correo;

import co.clinicalhouse.pqrsf.correo.CorreoEntrante.Anexo;
import co.clinicalhouse.pqrsf.correo.VocabularioPqrsf.Hallazgo;
import co.clinicalhouse.pqrsf.dto.PqrsfRequestDTO;
import co.clinicalhouse.pqrsf.dto.PqrsfResponseDTO;
import co.clinicalhouse.pqrsf.dto.SolicitudCorreoDTO;
import co.clinicalhouse.pqrsf.model.CorreoRevisado;
import co.clinicalhouse.pqrsf.model.CorreoRevisado.Resultado;
import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.model.SolicitudCorreo;
import co.clinicalhouse.pqrsf.repository.CorreoRevisadoRepository;
import co.clinicalhouse.pqrsf.repository.PqrsfRepository;
import co.clinicalhouse.pqrsf.repository.SolicitudCorreoRepository;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.mail.Firma;
import co.clinicalhouse.pqrsf.service.AuditoriaService;
import co.clinicalhouse.pqrsf.service.CambiosAuditoria;
import co.clinicalhouse.pqrsf.service.DatosCorreo;
import co.clinicalhouse.pqrsf.service.EmailService;
import co.clinicalhouse.pqrsf.service.FileStorageService;
import co.clinicalhouse.pqrsf.service.PqrsfService;
import co.clinicalhouse.pqrsf.service.RecepcionCorreo;
import co.clinicalhouse.pqrsf.sla.SlaPolicy;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Convierte los correos en solicitudes PQRSF:
 * <ol>
 *   <li>Lee el correo completo: quién escribe, asunto, mensaje y contenido de los adjuntos (PDF y Word).</li>
 *   <li>Si parece una PQRSF, llena el formulario con lo que encuentre. Si no falta ningún dato, se radica sola.</li>
 *   <li>Si falta alguno, queda en la sala de espera del panel: la jefe la acepta (se radica y se responde con el número) o la rechaza.</li>
 * </ol>
 */
@Service
public class RadicacionCorreoService {

    private static final Logger log = LoggerFactory.getLogger(RadicacionCorreoService.class);
    private static final int MAX_ANEXOS = 3;
    private static final long MAX_TOTAL = 20L * 1024 * 1024;

    /** Datos obligatorios del formulario y cómo se nombran al avisar que faltan. */
    private static final Map<String, String> OBLIGATORIOS = new LinkedHashMap<>();

    static {
        String[][] datos = {
                {"famPrimerNombre", "Nombre del familiar"}, {"famPrimerApellido", "Apellido del familiar"},
                {"famTipoDocumento", "Tipo de documento del familiar"}, {"famNumeroDocumento", "Número de documento del familiar"},
                {"famDireccion", "Dirección del familiar"}, {"famTelefono", "Teléfono del familiar"},
                {"pacPrimerNombre", "Nombre del paciente"}, {"pacPrimerApellido", "Apellido del paciente"},
                {"pacTipoDocumento", "Tipo de documento del paciente"}, {"pacNumeroDocumento", "Número de documento del paciente"},
                {"pacDireccion", "Dirección del paciente"}, {"pacTelefono", "Teléfono del paciente"},
                {"pacRegimen", "Régimen de afiliación"}, {"pacEntidad", "EPS o entidad"}, {"pacPoblacion", "Tipo de población"}
        };
        for (String[] d : datos) OBLIGATORIOS.put(d[0], d[1]);
    }

    /** Lo máximo que cabe en cada columna (las demás, 80). */
    private static final Map<String, Integer> LARGOS = Map.ofEntries(
            Map.entry("famDireccion", 200), Map.entry("pacDireccion", 200), Map.entry("respDireccion", 200),
            Map.entry("respBarrio", 100), Map.entry("respMunicipio", 100), Map.entry("pacEntidad", 120),
            Map.entry("pacEmail", 150), Map.entry("respCorreo", 150),
            Map.entry("descripcionPeticion", 20000), Map.entry("observaciones", 2000));

    private static final ObjectMapper JSON = new ObjectMapper();
    /** Más largo que esto (unas tres hojas) no es una carta de una persona. */
    private static final int MAX_CARTA = 9000;
    /** Quién radicó, cuando el correo venía completo y nadie tuvo que aceptarlo. */
    static final String AUTOMATICO = "Correo (automático)";
    private static final String SUBIDO = "la agregó un funcionario";
    private static final String PUBLICA = "escribe una entidad pública";
    private static final String JUZGADO = "parece una tutela o una notificación de un juzgado: revise ya el término";
    private static final String CORREGIDOS = "datos corregidos por ";
    private static final String NO_GUARDADOS = "anexos que no se guardaron y siguen en el correo original: ";

    private final PqrsfService pqrsfService;
    private final PqrsfRepository pqrsf;
    private final UsuarioRepository usuarios;
    private final EmailService emailService;
    private final AuditoriaService auditoria;
    private final FileStorageService archivos;
    private final CorreoRevisadoRepository revisados;
    private final SolicitudCorreoRepository solicitudes;
    private final ComprensionIa comprension;
    private final TransactionTemplate transaccion;
    private final VocabularioPqrsf vocabulario;
    private final RadicacionTutelas tutelas;

    RadicacionCorreoService(PqrsfService pqrsfService, PqrsfRepository pqrsf, UsuarioRepository usuarios, EmailService emailService, AuditoriaService auditoria, FileStorageService archivos,
                            CorreoRevisadoRepository revisados, SolicitudCorreoRepository solicitudes, ComprensionIa comprension,
                            TransactionTemplate transaccion, RadicacionTutelas tutelas, @Value("${app.correo-entrante.palabras}") List<String> palabras) {
        this.pqrsfService = pqrsfService;
        this.pqrsf = pqrsf;
        this.usuarios = usuarios;
        this.emailService = emailService;
        this.auditoria = auditoria;
        this.archivos = archivos;
        this.revisados = revisados;
        this.solicitudes = solicitudes;
        this.comprension = comprension;
        this.transaccion = transaccion;
        this.tutelas = tutelas;
        this.vocabulario = new VocabularioPqrsf(palabras);
    }

    /** No es un dato del formulario: se guarda aparte. */
    private static final String ENTE = "enteControl";

    /** El asunto trae el número de una PQRSF: con el prefijo de siempre, o con otro si esa PQRSF existe. */
    private boolean nombraUnaPqrsf(String asunto) {
        return asunto.matches(".*PQRSF-CH-\\d{4}-\\d+.*") || java.util.regex.Pattern.compile("[A-Z]+(?:-[A-Z]+)*-\\d{4}-\\d{5}").matcher(asunto).results()
                .anyMatch(r -> pqrsf.findByConsecutivo(r.group()).isPresent());
    }

    /** Revisa un correo completo (quién escribe, asunto, mensaje y adjuntos) y, si parece una PQRSF, lo radica (si venía completo) o lo deja en la sala de espera. */
    void procesar(CorreoEntrante correo) {
        if (revisados.existsByMensajeId(correo.mensajeId()) || solicitudes.existsByMensajeId(correo.mensajeId()) || tutelas.yaEntro(correo.mensajeId())) return;
        // Primero las tutelas: los juzgados notifican también desde cuentas que no reciben respuesta
        RadicacionTutelas.Revision revision = tutelas.procesar(correo);
        if (revision.tomada()) return;
        if (revision.ente() != null) {
            recibir(correo, leer(correo, null, true, revision.ente()), !esDeUnaYaRecibida(correo));
            return;
        }
        if (tutelas.sinModulo(correo)) {
            recibir(correo, leer(correo, JUZGADO, true, null), false);
            return;
        }
        if (correo.automatico()) {
            if (tutelas.dejarEnEspera(correo)) return;
            if (tutelas.deEntidadPublica(correo)) {
                recibir(correo, leer(correo, PUBLICA, true, null), false);
                return;
            }
            anotar(correo, Resultado.OMITIDO, "Correo automático");
            return;
        }
        if (esDeUnaYaRecibida(correo)) {
            anotar(correo, Resultado.OMITIDO, "Es sobre una solicitud que ya se recibió");
            return;
        }

        Lectura l = leer(correo, null, true, null);
        if (l.motivos().isEmpty()) {
            if (tutelas.dejarEnEspera(correo)) return;
            if (tutelas.deEntidadPublica(correo)) {
                recibir(correo, leer(correo, PUBLICA, false, null), false);
                return;
            }
            anotar(correo, Resultado.SIN_COINCIDENCIA, null);
            return;
        }
        recibir(correo, l, true);
    }

    /** Responde a otra o la menciona en el asunto. */
    private boolean esDeUnaYaRecibida(CorreoEntrante correo) {
        return nombraUnaPqrsf(correo.asunto().toUpperCase()) || (!correo.referencias().isEmpty()
                && (solicitudes.existsByMensajeIdIn(correo.referencias())
                || revisados.existsByMensajeIdInAndResultado(correo.referencias(), Resultado.RADICADO)));
    }

    /** @param sola se puede radicar sin que nadie la revise, si viene completa */
    private void recibir(CorreoEntrante correo, Lectura l, boolean sola) {
        // Lo de un ente de control no se descarta aunque hable de una anterior: puede pedir algo nuevo
        if (!sola && l.ente() != null) l.notas().add(0, "parece sobre una solicitud que ya se recibió: si no pide nada nuevo, cancélela");
        SolicitudCorreo s = guardar(correo, l);
        if (sola) radicarSiEstaCompleta(s, AUTOMATICO, null, null);
        avisarSiQuedoEnEspera(s.getId());
    }

    /** Si el aviso falla, el correo sigue en la sala de espera: no se trata como un correo que no se pudo leer. */
    private void avisarSiQuedoEnEspera(Long id) {
        try {
            solicitudes.findById(id).filter(s -> SolicitudCorreo.PENDIENTE.equals(s.getEstado())).map(this::aDto).ifPresent(emailService::enviarAvisoSalaEspera);
        } catch (RuntimeException e) {
            log.error("No se pudo avisar que el correo {} quedó en la sala de espera", id, e);
        }
    }

    /**
     * Si no falta ningún dato, se radica sin esperar a que alguien la acepte. Si no se puede radicar, sigue en la sala de espera:
     * el correo ya quedó guardado y no se pierde.
     */
    private void radicarSiEstaCompleta(SolicitudCorreo s, String usuario, String ip, String navegador) {
        if (!leer(s.getFaltantes(), LISTA).isEmpty()) return;
        try {
            radicar(s.getId(), usuario, true, ip, navegador);
        } catch (RuntimeException e) {
            log.error("El correo {} venía completo pero no se pudo radicar solo: queda en la sala de espera", s.getId(), e);
        }
    }

    /** A la sala de espera, con sus archivos. */
    private SolicitudCorreo guardar(CorreoEntrante correo, Lectura l) {
        List<SolicitudCorreo.Adjunto> guardados = new ArrayList<>();
        try {
            for (Anexo a : archivos(correo, l.formato(), l.notas())) {
                guardados.add(new SolicitudCorreo.Adjunto(a.nombre(), archivos.guardarArchivo(a, "correo_"), cortar(a.tipo(), 120), a.getSize()));
            }
            SolicitudCorreo s = solicitudes.save(new SolicitudCorreo(correo.mensajeId(), cortar(correo.remitente(), 150), cortar(correo.nombreRemitente(), 150),
                    cortar(correo.asunto(), 300), cortar(correo.texto(), 20000), correo.recibidoEl(), cortar(String.join("; ", l.motivos()), 500),
                    json(l.datos()), json(l.faltantes()), json(l.notas()), guardados, l.ente()));
            log.info("Un correo quedó en la sala de espera de PQRSF ({} adjunto(s), {} dato(s) sin informar)", guardados.size(), l.faltantes().size());
            return s;
        } catch (RuntimeException e) {
            borrar(guardados);
            throw e;
        }
    }

    // =====================================================================
    // CORREOS QUE SUBE UN FUNCIONARIO
    // =====================================================================

    /** Cómo quedaría la PQRSF de un correo exportado de Gmail o de un documento. No guarda nada. */
    public SolicitudCorreoDTO interpretar(List<MultipartFile> archivos, String texto) throws java.io.IOException {
        CorreoEntrante c = CorreoExportado.abrir(archivos, texto);
        // Se llama mientras la persona escribe: sin la IA, que tarda y se cobra por consulta
        Lectura l = leer(c, SUBIDO, false, tutelas.ente(c));
        List<SolicitudCorreo.Adjunto> anexos = archivos(c, l.formato(), l.notas()).stream()
                .map(a -> new SolicitudCorreo.Adjunto(a.nombre(), "", a.tipo(), a.getSize())).toList();
        return new SolicitudCorreoDTO(null, SolicitudCorreo.PENDIENTE, c.remitente(), c.nombreRemitente(), c.asunto(), c.texto(), c.recibidoEl(),
                String.join("; ", l.motivos()), l.datos(), l.faltantes(), l.notas(), anexos, null, null, null, null, null, null, l.ente());
    }

    /** Agrega un correo que el sistema no recibió o descartó: se radica si está completo; si no, queda en la sala de espera. La persona ya decidió que es una PQRSF. */
    public SolicitudCorreoDTO importar(List<MultipartFile> archivos, String texto, String usuario, String ip, String navegador) throws java.io.IOException {
        return importar(archivos, texto, Map.of(), usuario, ip, navegador);
    }

    /** @param corregidos lo que el funcionario cambió en la hoja antes de guardar */
    public SolicitudCorreoDTO importar(List<MultipartFile> archivos, String texto, Map<String, String> corregidos, String usuario, String ip, String navegador)
            throws java.io.IOException {
        DatosCorreo.revisar(corregidos, true); // si hay un dato mal escrito, no se guarda nada
        CorreoEntrante c = CorreoExportado.abrir(archivos, texto);
        solicitudes.findByMensajeId(c.mensajeId()).ifPresent(s -> {
            throw new IllegalArgumentException("Ese correo ya está en el sistema: " + switch (s.getEstado()) {
                case SolicitudCorreo.ACEPTADA -> "es la PQRSF " + s.getConsecutivo() + ".";
                case SolicitudCorreo.RECHAZADA -> "está en «Canceladas».";
                default -> "está en la sala de espera.";
            });
        });
        if (revisados.existsByMensajeIdInAndResultado(List.of(c.mensajeId()), Resultado.RADICADO)) {
            throw new IllegalArgumentException("Ese correo ya se había radicado.");
        }
        SolicitudCorreo s = guardar(c, leer(c, SUBIDO, true, tutelas.ente(c)));
        auditoria.registrar("PQRSF", "CORREO-" + s.getId(), "IMPORTACION_CORREO", usuario, ip, navegador, new CambiosAuditoria()
                .dato("remitente", s.getRemitente()).dato("asunto", s.getAsunto()).json());
        if (!corregidos.isEmpty()) corregir(s.getId(), corregidos, usuario, ip, navegador);
        radicarSiEstaCompleta(solicitudes.findById(s.getId()).orElseThrow(), usuario, ip, navegador);
        return aDto(solicitudes.findById(s.getId()).orElseThrow());
    }

    /** Lo que se entendió de un correo. Sin motivos, no parece una PQRSF. {@code ente}: el ente de control que la envía, o null. */
    private record Lectura(Anexo formato, List<String> motivos, Map<String, String> datos, List<String> faltantes, List<String> notas, String ente) {}

    /**
     * @param fijo motivo cuando ya se sabe que es una PQRSF, p. ej. porque la subió un funcionario; null si hay que averiguarlo
     * @param ente el ente de control que la envía: también es una PQRSF, diga lo que diga
     */
    private Lectura leer(CorreoEntrante correo, String fijo, boolean conIa, RadicacionTutelas.Ente ente) {
        String nombreEnte = ente == null ? null : cortar(ente.nombre(), 150);
        // 1. Leer todos los adjuntos
        List<String> notas = new ArrayList<>(ente == null ? List.of() : ente.notas());
        Map<String, String> datos = new LinkedHashMap<>();
        Map<String, String> cartas = new LinkedHashMap<>();
        Anexo formato = null;
        java.util.Set<String> dudosos = new java.util.HashSet<>();
        for (Anexo a : correo.anexos()) {
            if (!LectorAnexos.seLee(a.nombre(), a.contenido())) {
                notas.add("«" + a.nombre() + "» no se lee automáticamente: ábralo");
                continue;
            }
            try {
                LectorAnexos.Contenido abierto = LectorAnexos.abrir(a.nombre(), a.contenido());
                List<Palabra> contenido = abierto.palabras();
                if (abierto.impreso() != null && formato == null) {
                    formato = a;
                    datos.putAll(abierto.impreso().datos());
                    dudosos.addAll(abierto.dudosos());
                    notas.add("«" + a.nombre() + "» es el formato llenado a mano: compare todos los datos con el escaneado");
                    if (!abierto.impreso().sinLeer().isEmpty()) {
                        notas.add("hay algo escrito que no se entendió en: " + String.join(", ", abierto.impreso().sinLeer()));
                    }
                    continue;
                }
                Map<String, String> leidos = FormularioPqrsf.leerFormato(contenido);
                if (contenido.isEmpty()) {
                    notas.add("en «" + a.nombre() + "» no se encontró texto: revíselo");
                    continue;
                }
                dudosos.addAll(abierto.dudosos());
                if (abierto.escaneado()) notas.add("«" + a.nombre() + "» es una foto o un escaneado: compare los nombres y números con el archivo");
                if (!leidos.isEmpty() && formato == null) {
                    formato = a;
                    datos.putAll(leidos);
                } else {
                    cartas.put(a.nombre(), comoTexto(contenido));
                }
            } catch (Exception | StackOverflowError e) {
                log.warn("No se pudo leer un adjunto del correo {}: {}", correo.mensajeId(), e.toString());
                notas.add("no se pudo leer «" + a.nombre() + "»");
            }
        }

        // 2. ¿Es una PQRSF? En una respuesta el asunto lo puso el mensaje anterior: solo cuenta lo que la persona escribió
        String asunto = correo.esRespuesta() ? "" : correo.asunto();
        Hallazgo enAsunto = vocabulario.buscar(asunto);
        Hallazgo enMensaje = vocabulario.buscar(asunto + ". " + correo.texto() + ". " + (correo.nombreRemitente() == null ? "" : correo.nombreRemitente()));
        Hallazgo enAdjuntos = vocabulario.buscar(String.join(". ", correo.anexos().stream().map(a -> a.nombre().replaceAll("[_\\-.]", " ")).toList())
                + ". " + String.join(". ", cartas.values()));
        Optional<ComprensionIa.Analisis> ia = conIa ? comprension.analizar(correo, String.join("\n\n", cartas.values())) : Optional.empty();
        List<String> motivos = new ArrayList<>();
        if (fijo != null) motivos.add(fijo);
        if (ente != null) motivos.add("la envía un ente de control: " + nombreEnte);
        if (formato != null) motivos.add("trae el formato PSIAU-FO-05");
        if (!enMensaje.vacio()) motivos.add("dice " + String.join(", ", enMensaje.encontradas()));
        if (!enAdjuntos.vacio()) motivos.add("los adjuntos dicen " + String.join(", ", enAdjuntos.encontradas()));
        ia.filter(ComprensionIa.Analisis::esPqrsf).ifPresent(a -> motivos.add(0, a.motivo()));
        if (motivos.isEmpty()) return new Lectura(formato, motivos, datos, List.of(), notas, null);

        // 3. Datos del formulario: el formato, las cartas, el mensaje y, para lo que falte, la IA
        cartas.forEach((nombre, texto) -> {
            // Un listado o un informe largo trae datos de muchas personas: no se sabe cuáles son los de esta solicitud
            if (texto.length() > MAX_CARTA) notas.add("«" + nombre + "» es un documento extenso: no se tomaron datos de ahí");
            else FormularioPqrsf.leerTexto(texto).forEach(datos::putIfAbsent);
        });
        FormularioPqrsf.leerTexto(correo.texto()).forEach(datos::putIfAbsent);
        ia.ifPresent(a -> FormularioPqrsf.deIa(a).forEach(datos::putIfAbsent));
        List<String> cartasCortas = cartas.values().stream().filter(c -> c.length() <= MAX_CARTA).toList();
        InterpretePqrsf.completar(datos, correo.texto(), cartasCortas, correo.remitente(), correo.nombreRemitente())
                .forEach(aviso -> notas.add("confirme: " + aviso));
        // «Si no responden pondré una tutela» no es una tutela: el tipo sale de lo demás que diga
        String tipo = java.util.stream.Stream.of(tipo(enAsunto, asunto), tipo(enMensaje, asunto + "\n" + correo.texto()), tipo(enAdjuntos, String.join("\n", cartas.values()))).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        // Un número mal leído es peor que uno que falta: los que no quedaron claros se avisan uno por uno
        for (String campo : List.of("pacNumeroDocumento", "famNumeroDocumento", "pacTelefono", "famTelefono")) {
            String numero = datos.getOrDefault(campo, "").replaceFirst("^\\+57 ", "");
            if (numero.isEmpty() || dudosos.stream().noneMatch(d -> d.contains(numero))) continue;
            String nombre = OBLIGATORIOS.get(campo);
            if (campo.endsWith("Documento") && numero.startsWith("0")) {
                datos.remove(campo);
                notas.add("el " + nombre.toLowerCase() + " no se leyó bien en el escaneado (parece " + numero + "): escríbalo usted");
            } else {
                notas.add("el " + nombre.toLowerCase() + " (" + numero + ") no se leyó con claridad en el escaneado: compárelo con el archivo");
            }
        }
        // Se le responde al ente, aunque lo haya reenviado otra persona o venga de una cuenta que no recibe respuestas
        if (ente != null && ente.correo() != null) datos.put("respCorreo", ente.correo());
        List<String> faltantes = completar(datos, correo, cartas, tipo);

        return new Lectura(formato, motivos, datos, faltantes, new ArrayList<>(new java.util.LinkedHashSet<>(notas)), nombreEnte);
    }

    private String tipo(Hallazgo h, String texto) {
        return VocabularioPqrsf.TUTELA.equals(h.tipo()) ? vocabulario.buscar(ContextoTutelas.cierto(texto)).tipo() : h.tipo();
    }

    // =====================================================================
    // SALA DE ESPERA
    // =====================================================================

    public long pendientes() {
        return solicitudes.countByEstado(SolicitudCorreo.PENDIENTE);
    }

    /** Los que esperan decisión (el más antiguo primero) o los cancelados (el más reciente primero). */
    public List<SolicitudCorreoDTO> listar(boolean rechazadas) {
        return (rechazadas ? solicitudes.findTop200ByEstadoOrderByResueltaElDesc(SolicitudCorreo.RECHAZADA)
                : solicitudes.findTop200ByEstadoOrderByRecibidoElAsc(SolicitudCorreo.PENDIENTE)).stream().map(this::aDto).toList();
    }

    /** Vuelve a leer el mensaje y los adjuntos de un correo en espera (p. ej. si el sistema aprendió a reconocer más datos). */
    public SolicitudCorreoDTO releer(Long id) {
        return transaccion.execute(t -> {
            SolicitudCorreo s = reservar(id, SolicitudCorreo.PENDIENTE);
            CorreoEntrante correo = new CorreoEntrante(s.getMensajeId(), s.getRemitente(), s.getNombreRemitente(), s.getAsunto(), s.getRecibidoEl(), List.of(),
                    false, s.getMensaje(), abrir(s), List.of());
            Lectura l = leer(correo, s.getMotivo().startsWith(SUBIDO) ? SUBIDO : s.getMotivo().startsWith(PUBLICA) ? PUBLICA
                    : s.getMotivo().startsWith(JUZGADO) ? JUZGADO : null, true, tutelas.ente(correo));
            if (!l.motivos().isEmpty()) {
                List<String> notas = new ArrayList<>(l.notas());
                leer(s.getNotas(), LISTA).stream().filter(n -> n.startsWith(NO_GUARDADOS) || n.startsWith(CORREGIDOS)).forEach(notas::add);
                // Lo que escribió un funcionario vale más que lo que lea el sistema
                Map<String, String> datos = new LinkedHashMap<>(l.datos());
                Map<String, String> anteriores = leer(s.getDatos(), MAPA);
                List<String> corregidos = corregidos(s);
                corregidos.stream().filter(campo -> !ENTE.equals(campo)).forEach(campo -> datos.put(campo, anteriores.getOrDefault(campo, "")));
                s.actualizarLectura(cortar(String.join("; ", l.motivos()), 500), json(datos), json(faltantes(datos, l.faltantes(), corregidos)), json(notas),
                        l.ente() != null && !corregidos.contains(ENTE) ? l.ente() : s.getEnteControl());
                solicitudes.save(s);
            }
            return aDto(s);
        });
    }

    /** Un funcionario corrige o completa los datos antes de aceptarla (p. ej. después de hablar con el paciente). */
    public SolicitudCorreoDTO corregir(Long id, Map<String, String> escritos, String usuario, String ip, String navegador) {
        Map<String, String> nuevos = DatosCorreo.revisar(escritos, true);
        String comunicacion = DatosCorreo.comunicacion(escritos);
        return transaccion.execute(t -> {
            SolicitudCorreo s = reservar(id, SolicitudCorreo.PENDIENTE);
            Map<String, String> datos = new LinkedHashMap<>(leer(s.getDatos(), MAPA));
            java.util.Set<String> corregidos = new java.util.LinkedHashSet<>(corregidos(s));
            List<String> nombres = new ArrayList<>();
            CambiosAuditoria cambios = new CambiosAuditoria().dato("remitente", s.getRemitente()).dato("asunto", s.getAsunto());
            datos.put(ENTE, s.getEnteControl() == null ? "" : s.getEnteControl());
            nuevos.forEach((campo, valor) -> {
                String antes = datos.getOrDefault(campo, "");
                if (valor.equals(antes)) return;
                datos.put(campo, valor);
                corregidos.add(campo);
                nombres.add(DatosCorreo.nombre(campo));
                cambios.cambio(DatosCorreo.nombre(campo), antes, valor);
            });
            s.setEnteControl(datos.remove(ENTE));
            for (String q : List.of("pac", "fam")) {
                String numero = q + "NumeroDocumento";
                if (datos.getOrDefault(q + "TipoDocumento", "").contains("sin identificación")) datos.put(numero, "");
                else if (datos.getOrDefault(numero, "").isEmpty()) datos.put(numero, Pqrsf.NO_INFORMADO);
            }
            // Quien guarda ve el tipo de solicitud en la ventana: queda confirmado
            if (nuevos.containsKey("tipoPeticion")) corregidos.add("tipoPeticion");
            if (nombres.isEmpty() && comunicacion.isEmpty()) {
                s.corregir(json(datos), json(faltantes(datos, leer(s.getFaltantes(), LISTA), corregidos)), s.getNotas(), json(corregidos));
                solicitudes.save(s);
                return aDto(s);
            }

            List<String> notas = new ArrayList<>(leer(s.getNotas(), LISTA));
            notas.add(CORREGIDOS + usuario + " el " + java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")) + (nombres.isEmpty() ? "" : ": " + String.join(", ", nombres))
                    + (comunicacion.isEmpty() ? "" : ". Comunicación con el paciente: " + comunicacion.replaceAll("[.\\s]+$", "")));
            s.corregir(json(datos), json(faltantes(datos, leer(s.getFaltantes(), LISTA), corregidos)), json(notas), json(corregidos));
            solicitudes.save(s);
            if (!comunicacion.isEmpty()) cambios.dato("comunicacion", comunicacion);
            auditoria.registrar("PQRSF", "CORREO-" + id, "EDICION_DATOS", usuario, ip, navegador, cambios.json());
            return aDto(s);
        });
    }

    private static List<String> corregidos(SolicitudCorreo s) {
        return s.getCorregidos() == null ? List.of() : leer(s.getCorregidos(), LISTA);
    }

    /** Los obligatorios que siguen sin informar, y el tipo de solicitud mientras nadie lo confirme. */
    private static List<String> faltantes(Map<String, String> datos, List<String> anteriores, java.util.Collection<String> corregidos) {
        List<String> faltan = new ArrayList<>();
        OBLIGATORIOS.forEach((campo, nombre) -> { if (Pqrsf.NO_INFORMADO.equals(datos.get(campo))) faltan.add(nombre); });
        if (!corregidos.contains("tipoPeticion")) anteriores.stream().filter(f -> f.startsWith("Tipo de solicitud")).forEach(faltan::add);
        return faltan;
    }

    private List<Anexo> abrir(SolicitudCorreo s) {
        List<Anexo> lista = new ArrayList<>();
        for (SolicitudCorreo.Adjunto a : s.getAdjuntos()) {
            try (var entrada = archivos.cargarComoRecurso(a.nombreAlmacenado()).getInputStream()) {
                lista.add(new Anexo(a.nombreOriginal(), a.tipoMime(), entrada.readAllBytes()));
            } catch (java.io.IOException e) {
                throw new IllegalStateException("No se pudo abrir el adjunto «" + a.nombreOriginal() + "».", e);
            }
        }
        return lista;
    }

    /** La jefe la acepta: se radica, y a quien escribió se le responde con el número. */
    public PqrsfResponseDTO aceptar(Long id, String usuario, String ip, String navegador) {
        return radicar(id, usuario, false, ip, navegador);
    }

    private PqrsfResponseDTO radicar(Long id, String usuario, boolean automatica, String ip, String navegador) {
        record Radicada(PqrsfResponseDTO pqrsf, SolicitudCorreo correo, List<SolicitudCorreo.Adjunto> archivos) {}
        Radicada r = transaccion.execute(t -> {
            SolicitudCorreo s = reservar(id, SolicitudCorreo.PENDIENTE);
            PqrsfRequestDTO dto = new PqrsfRequestDTO();
            BeanWrapperImpl campos = new BeanWrapperImpl(dto);
            leer(s.getDatos(), new TypeReference<Map<String, String>>() {}).forEach(campos::setPropertyValue);
            if (!s.getRemitente().isBlank()) dto.setFamEmail(s.getRemitente());
            dto.setFechaRecepcion(s.getRecibidoEl().toLocalDate());
            List<MultipartFile> adjuntos = new ArrayList<>(abrir(s));
            PqrsfResponseDTO p = pqrsfService.radicarCorreo(dto, adjuntos,
                    new RecepcionCorreo(s.getRemitente(), s.getRecibidoEl(), usuario, automatica, leer(s.getFaltantes(), LISTA), leer(s.getNotas(), LISTA), s.getEnteControl()), ip, navegador);
            List<SolicitudCorreo.Adjunto> copias = List.copyOf(s.getAdjuntos());
            s.getAdjuntos().clear(); // los archivos ya quedaron con la PQRSF
            s.resolver(SolicitudCorreo.ACEPTADA, usuario, null, p.getConsecutivo());
            solicitudes.saveAndFlush(s);
            return new Radicada(p, s, copias);
        });
        borrar(r.archivos());
        // Un documento o un texto sin remitente: no hay a quién responderle
        if (!r.correo().getRemitente().isBlank()) emailService.responderCorreoRadicado(r.pqrsf(), r.correo().getRemitente(), r.correo().getAsunto(), r.correo().getMensajeId(),
                leer(r.correo().getFaltantes(), LISTA));
        return r.pqrsf();
    }

    /**
     * No cumple para ser una PQRSF: queda «Cancelada» y a quien escribió se le envía {@code mensaje}. Si el correo no sale, no se cancela.
     * Sin remitente (un documento o un texto pegado) no hay a quién escribirle.
     */
    public SolicitudCorreoDTO rechazar(Long id, String motivo, String asunto, String mensaje, String usuario, String ip, String navegador) {
        return transaccion.execute(t -> {
            SolicitudCorreo s = reservar(id, SolicitudCorreo.PENDIENTE);
            String razon = motivo == null || motivo.isBlank() ? null : cortar(motivo.trim(), 500);
            boolean enviado = false;
            String titulo = asunto == null ? "" : asunto.replaceAll("\\s+", " ").trim();
            String texto = mensaje == null ? "" : mensaje.trim();
            if (!s.getRemitente().isBlank()) {
                if (titulo.isEmpty() || titulo.length() > 200) throw new IllegalArgumentException("Escriba el asunto del correo (máximo 200 caracteres).");
                if (texto.length() < 10 || texto.length() > 5000) throw new IllegalArgumentException("El mensaje del correo debe tener entre 10 y 5000 caracteres.");
                enviado = emailService.enviarCancelacionCorreo(s.getRemitente(), titulo, texto, s.getMensajeId(), Firma.de(usuarios.findByCorreo(usuario).orElse(null)));
            }
            s.resolver(SolicitudCorreo.RECHAZADA, usuario, razon, null);
            if (enviado) s.setCorreoCancelacion("Asunto: " + titulo + "\n\n" + texto);
            solicitudes.save(s);
            auditoria.registrar("PQRSF", "CORREO-" + id, "RECHAZO_CORREO", usuario, ip, navegador, new CambiosAuditoria()
                    .dato("remitente", s.getRemitente()).dato("asunto", s.getAsunto()).dato("motivo", razon).dato("correoEnviado", enviado).json());
            return aDto(s);
        });
    }

    /** Se rechazó por error: vuelve a la sala de espera. */
    public void devolver(Long id, String usuario, String ip, String navegador) {
        cambiar(id, SolicitudCorreo.RECHAZADA, SolicitudCorreo.PENDIENTE, null, "DEVOLUCION_CORREO", usuario, ip, navegador);
    }

    private void cambiar(Long id, String de, String a, String motivo, String accion, String usuario, String ip, String navegador) {
        transaccion.executeWithoutResult(t -> {
            SolicitudCorreo s = reservar(id, de);
            s.resolver(a, usuario, motivo, null);
            solicitudes.save(s);
            auditoria.registrar("PQRSF", "CORREO-" + id, accion, usuario, ip, navegador, new CambiosAuditoria()
                    .dato("remitente", s.getRemitente()).dato("asunto", s.getAsunto()).dato("motivo", motivo).json());
        });
    }

    private SolicitudCorreo reservar(Long id, String estado) {
        SolicitudCorreo s = solicitudes.reservar(id).orElseThrow(() -> new IllegalArgumentException("Ese correo ya no existe."));
        if (!s.getEstado().equals(estado)) {
            throw new IllegalArgumentException("Otra persona ya resolvió este correo" + (s.getConsecutivo() == null ? "." : ": es la PQRSF " + s.getConsecutivo() + "."));
        }
        return s;
    }

    private SolicitudCorreoDTO aDto(SolicitudCorreo s) {
        Map<String, String> datos = leer(s.getDatos(), MAPA);
        // El plazo depende del tipo de solicitud y corre desde la fecha del correo, no desde que alguien la acepta
        SolicitudCorreoDTO.Tiempo tiempo = !SolicitudCorreo.PENDIENTE.equals(s.getEstado()) ? null
                : SolicitudCorreoDTO.Tiempo.de(SlaPolicy.evaluar(datos.get("tipoPeticion"), "radicado", s.getRecibidoEl(), LocalDateTime.now()));
        return new SolicitudCorreoDTO(s.getId(), s.getEstado(), s.getRemitente(), s.getNombreRemitente(), s.getAsunto(), s.getMensaje(), s.getRecibidoEl(),
                s.getMotivo(), datos, leer(s.getFaltantes(), LISTA), leer(s.getNotas(), LISTA),
                s.getAdjuntos(), s.getResueltaPor(), s.getResueltaEl(), s.getMotivoRechazo(), s.getCorreoCancelacion(), s.getConsecutivo(), tiempo, s.getEnteControl());
    }

    private void borrar(List<SolicitudCorreo.Adjunto> lista) {
        for (SolicitudCorreo.Adjunto a : lista) {
            try {
                java.nio.file.Files.deleteIfExists(archivos.getRutaAlmacenamiento().resolve(a.nombreAlmacenado()));
            } catch (java.io.IOException e) {
                log.warn("No se pudo borrar la copia temporal {}", a.nombreAlmacenado());
            }
        }
    }

    private static final TypeReference<List<String>> LISTA = new TypeReference<>() {};
    private static final TypeReference<Map<String, String>> MAPA = new TypeReference<>() {};

    private static String json(Object v) {
        try {
            return JSON.writeValueAsString(v);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static <T> T leer(String json, TypeReference<T> tipo) {
        try {
            return JSON.readValue(json, tipo);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Deja constancia de un correo que no se pudo radicar, para no reintentarlo sin fin. */
    void anotarError(String mensajeId, String remitente, java.time.LocalDateTime recibidoEl, String motivo) {
        if (revisados.existsByMensajeId(mensajeId)) return;
        revisados.save(new CorreoRevisado(mensajeId, cortar(remitente, 150), null, recibidoEl, Resultado.ERROR, cortar(motivo, 500), null));
    }

    private void anotar(CorreoEntrante c, Resultado resultado, String detalle) {
        revisados.save(new CorreoRevisado(c.mensajeId(), cortar(c.remitente(), 150), null, c.recibidoEl(), resultado, detalle, null));
    }

    /** Completa los datos encontrados con lo que se sabe del correo y devuelve los obligatorios que no venían. */
    private static List<String> completar(Map<String, String> datos, CorreoEntrante correo, Map<String, String> cartas, String tipo) {
        List<String> faltantes = new ArrayList<>();
        OBLIGATORIOS.forEach((campo, nombre) -> {
            boolean sinNumero = campo.endsWith("NumeroDocumento")
                    && datos.getOrDefault(campo.replace("Numero", "Tipo"), "").contains("sin identificación");
            if (!datos.containsKey(campo) && !sinNumero) {
                faltantes.add(nombre);
                datos.put(campo, Pqrsf.NO_INFORMADO);
            }
        });
        if (!datos.containsKey("tipoPeticion")) {
            if (tipo == null) {
                faltantes.add("Tipo de solicitud (se registró como Petición)");
                tipo = "(P) Petición";
            }
            datos.put("tipoPeticion", tipo);
        }

        // La negrita de Gmail llega como *asteriscos*, y los renglones cortados
        String mensaje = FormularioPqrsf.sinCortes(correo.texto()).replaceAll("\\*+(?=\\S)|(?<=\\S)\\*+", "");
        if (!datos.containsKey("descripcionPeticion")) {
            StringBuilder texto = new StringBuilder(!mensaje.isBlank() ? mensaje : correo.asunto());
            cartas.forEach((nombre, carta) -> {
                if (carta.length() <= MAX_CARTA) texto.append("\n\nDel archivo «").append(nombre).append("»:\n").append(carta);
            });
            datos.put("descripcionPeticion", texto.toString().isBlank() ? "Ver los documentos adjuntos." : texto.toString().trim());
        } else if (!mensaje.isBlank()) {
            datos.merge("observaciones", "Mensaje del correo: " + mensaje, (a, b) -> a + "\n\n" + b);
        }
        datos.putIfAbsent("pacEmail", "");
        datos.putIfAbsent("medioRespuesta", "C");
        // Teléfono fijo sin indicativo, como lo guarda el formulario
        datos.computeIfPresent("respTelefono", (k, v) -> v.replace("+57 ", ""));

        datos.replaceAll((campo, valor) -> cortar(valor, LARGOS.getOrDefault(campo, 80)));
        return faltantes;
    }

    /** Anexos que se guardan con la solicitud: el formato primero, y los mismos límites del formulario web. */
    private static List<Anexo> archivos(CorreoEntrante correo, Anexo formato, List<String> notas) {
        List<Anexo> elegidos = new ArrayList<>();
        List<String> fuera = new ArrayList<>(correo.anexosGrandes());
        long total = 0;
        for (Anexo a : correo.anexos().stream().sorted(Comparator.comparing((Anexo a) -> a != formato)).toList()) {
            if (elegidos.size() < MAX_ANEXOS && total + a.getSize() <= MAX_TOTAL
                    && a.nombre().toLowerCase().matches(".*\\.(pdf|docx?|jpe?g|png)$")) {
                elegidos.add(a);
                total += a.getSize();
            } else {
                fuera.add(a.nombre());
            }
        }
        if (!fuera.isEmpty()) notas.add(NO_GUARDADOS + String.join(", ", fuera));
        return elegidos;
    }

    static String comoTexto(List<Palabra> palabras) {
        StringBuilder texto = new StringBuilder();
        Palabra previa = null;
        for (Palabra p : palabras) {
            if (previa != null) texto.append(Math.abs(p.y() - previa.y()) > 3 || p.celda() != previa.celda() && !previa.texto().endsWith(":") ? '\n' : ' ');
            texto.append(p.texto());
            previa = p;
        }
        return texto.toString();
    }

    private static String cortar(String v, int max) {
        return v == null || v.length() <= max ? v : v.substring(0, max);
    }
}
