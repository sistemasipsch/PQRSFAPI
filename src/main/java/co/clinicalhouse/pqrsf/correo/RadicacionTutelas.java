package co.clinicalhouse.pqrsf.correo;

import co.clinicalhouse.pqrsf.correo.ClasificadorTutelas.Lectura;
import co.clinicalhouse.pqrsf.correo.CorreoEntrante.Anexo;
import co.clinicalhouse.pqrsf.dto.TutelaDatosDTO;
import co.clinicalhouse.pqrsf.dto.TutelaResponseDTO;
import co.clinicalhouse.pqrsf.dto.TutelaResponseDTO.Relacionada;
import co.clinicalhouse.pqrsf.model.TipoTutela;
import co.clinicalhouse.pqrsf.model.Tutela;
import co.clinicalhouse.pqrsf.repository.TipoTutelaRepository;
import co.clinicalhouse.pqrsf.repository.TutelaRepository;
import co.clinicalhouse.pqrsf.service.TipoTutelaService;
import co.clinicalhouse.pqrsf.service.TutelaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Observa los correos del buzón antes que las PQRSF y aparta las tutelas, las envíe el juzgado o cualquier otra persona. Si trae todos los datos, lo radica;
 * si falta alguno, no se leyó con claridad o ya hay otra igual, lo deja en la sala de espera de «Tutelas y entes de control».
 * También atiende los correos que pega o sube un funcionario.
 */
@Service
public class RadicacionTutelas {

    private static final Logger log = LoggerFactory.getLogger(RadicacionTutelas.class);
    /** Quién la radicó cuando nadie tuvo que aceptarla. */
    static final String AUTOMATICO = RadicacionCorreoService.AUTOMATICO;
    private static final Pattern REBOTE = Pattern.compile("^(mailer-daemon|postmaster)@.*");
    private static final Pattern RESPUESTA_AUTOMATICA = Pattern.compile("(?iu)^\\s*(re:\\s*)?(respuesta autom[aá]tica|automatic reply|auto(?:matic)?[- ]?reply|acuse|confirmaci[oó]n de (?:lectura|recibido|entrega)|le[ií]do:|fuera de (?:la )?oficina|out of office|no se puede entregar|undeliverable).*");
    /** Cuentas de las que siempre conviene revisar lo que llega, aunque no se reconozca. */
    private static final Pattern JUDICIAL = Pattern.compile(".*@.*(ramajudicial|notificacionesrj|corteconstitucional|cortesuprema|consejodeestado).*");
    private static final Pattern DE_CONTROL = Pattern.compile(".*@.*(supersalud|procuraduria|defensoria|personeria|contraloria).*");
    private static final Pattern REENVIO_OFICIAL = Pattern.compile("(?im)^[\\s>*]*(?:de|from)\\s*:[^\\n]*\\.gov\\.co");

    /** Apagado el módulo, lo de los juzgados se atiende como PQRSF: ver {@link #sinModulo}. */
    @org.springframework.beans.factory.annotation.Value("${app.modulos.tutelas:false}")
    private boolean activo;

    private final TipoTutelaRepository tipos;
    private final TutelaRepository tutelas;
    private final TutelaService servicio;

    RadicacionTutelas(TipoTutelaRepository tipos, TutelaRepository tutelas, TutelaService servicio) {
        this.tipos = tipos;
        this.tutelas = tutelas;
        this.servicio = servicio;
    }

    boolean yaEntro(String mensajeId) {
        return tutelas.findByMensajeId(mensajeId).isPresent();
    }

    private static boolean esAviso(CorreoEntrante c) {
        return REBOTE.matcher(c.remitente()).matches() || (c.automatico() && RESPUESTA_AUTOMATICA.matcher(c.asunto()).matches());
    }

    /** @param tomada era de un juzgado: ya quedó como tutela. Si no, es una PQRSF, y {@code ente} dice si la envía un ente de control */
    record Revision(boolean tomada, Ente ente) {}

    private static final Revision NO_ES = new Revision(false, null);

    Revision procesar(CorreoEntrante c) {
        if (esAviso(c)) return NO_ES;
        boolean oficial = c.remitente().endsWith(".gov.co");
        // Un aviso automático que no es de una entidad pública (los propios del sistema, un boletín) nunca es una notificación
        if (c.automatico() && !oficial) return NO_ES;
        // La copia de una respuesta nuestra trae el número del proceso, pero no es algo nuevo
        if (!oficial && Pattern.compile("[A-Z]+(?:-[A-Z]+)*-\\d{5,}-\\d{2}(?!\\d)").matcher(c.asunto().toUpperCase()).results()
                .anyMatch(r -> tutelas.existsByConsecutivo(r.group()))) return NO_ES;
        Lectura l = clasificar(c);
        Ente ente = l.tipo() == null ? sePresenta(c) : ente(l);
        if (l.tipo() == null || ente != null || !activo) return new Revision(false, ente);
        registrar(c, l);
        return new Revision(true, null);
    }

    /** Es de un juzgado o parece una tutela, y el módulo está apagado: debe quedar en la sala de espera de PQRSF, porque puede tener un término de horas. */
    boolean sinModulo(CorreoEntrante c) {
        if (activo || esAviso(c)) return false;
        if (JUDICIAL.matcher(c.remitente()).matches()) return true;
        if (c.automatico() && !c.remitente().endsWith(".gov.co")) return false;
        TipoTutela tipo = clasificar(c).tipo();
        return tipo != null && TipoTutela.TUTELA.equals(tipo.getClase());
    }

    /**
     * Ente de control que envía un correo. Lo suyo es una PQRSF más: el ente es solo el medio por el que llegó.
     *
     * @param correo a dónde se le responde; null si no se encontró
     * @param notas  su número de oficio, el término que pide y lo que haya que revisar
     */
    record Ente(String nombre, String correo, List<String> notas) {}

    /** El ente de control que lo envía, directamente o reenviado; null si no es de uno. */
    Ente ente(CorreoEntrante c) {
        if (esAviso(c)) return null;
        if (!c.remitente().endsWith(".gov.co") && !REENVIO_OFICIAL.matcher(c.texto()).find()) return sePresenta(c);
        Lectura l = clasificar(c);
        return l.tipo() == null ? sePresenta(c) : ente(l);
    }

    /** A quién se dirige o ante quién se queja un ciudadano no es quien escribe: «ante la Supersalud», «señores Personería»… */
    private static final String DIRIGIDO = "(?<!(?:\\b(?:ante|a|al|en|con|contra|para|hacia|copia|senores|señores|doctora?)\\s(?:(?:la|el|los)\\s)?))";
    private static final String OFICIA = "\\b(?:(?:da|corre|dio|corrio) traslado|traslada|remite|requiere|solicita|ordena|comunica|notifica|informa|pide|allega|envia)\\b";

    /**
     * El ente de control que escribe desde una cuenta que no es oficial (Gmail, Hotmail…): se reconoce por el nombre del remitente, por el
     * asunto o porque el mensaje lo dice («soy de la Personería», «La Supersalud da traslado de…», el membrete o la firma).
     * Un ciudadano que solo menciona a uno no lo es.
     */
    private Ente sePresenta(CorreoEntrante c) {
        if (c.automatico() || JUDICIAL.matcher(c.remitente()).matches()) return null;
        String quien = ClasificadorTutelas.normal(c.nombreRemitente());
        String asunto = ClasificadorTutelas.normal(c.asunto());
        List<String> renglones = c.texto() == null ? List.of() : c.texto().lines().map(ClasificadorTutelas::normal).filter(r -> !r.isBlank()).toList();
        String mensaje = String.join(" . ", renglones);
        for (TipoTutela t : tipos.findByActivoTrueOrderByOrdenAscNombreAsc()) {
            if (!TipoTutela.ENTE_CONTROL.equals(t.getClase())) continue;
            boolean generico = ClasificadorTutelas.normal(t.getNombre()).startsWith("otro");
            List<String> palabras = new ArrayList<>(ClasificadorTutelas.palabras(t));
            // «Requerimiento de información» lo puede escribir cualquiera: del genérico solo sirve que diga que es un ente de control
            if (generico) palabras.removeIf(p -> !p.contains("ente"));
            if (ClasificadorTutelas.normal(t.getNombre()).startsWith("superintendencia")) palabras.add("superintendencia");
            if (palabras.isEmpty()) continue;
            String ella = "(?:" + String.join("|", palabras.stream().sorted((a, b) -> b.length() - a.length()).map(Pattern::quote).toList()) + ")(?![a-z0-9ñ])";
            boolean firma = Pattern.compile("(?<![a-z0-9ñ])" + ella).matcher(quien).find();
            if (!firma && !Pattern.compile(DIRIGIDO + "(?<![a-z0-9ñ])" + ella).matcher(asunto).find() && !loDice(ella, mensaje, renglones)) continue;

            Ente leido = ente(ClasificadorTutelas.leer(c, List.of(t), true, t));
            List<String> notas = new ArrayList<>(leido.notas());
            notas.add(0, "lo envía un ente de control desde un correo que no es oficial (" + c.remitente() + "): confirme que sí es de la entidad antes de darle datos del paciente");
            return new Ente(firma ? c.nombreRemitente().trim() : generico ? "Ente de control" : t.getNombre(), null, notas);
        }
        return null;
    }

    private static boolean loDice(String ella, String mensaje, List<String> renglones) {
        // «Soy de la Personería», «escribimos de la Supersalud», «en nombre de la Defensoría», «somos un ente de control»
        if (Pattern.compile("\\b(?:(?:soy|somos|(?:le|les|te) (?:escrib|habl)\\w+|escrib(?:o|imos)|hablamos)(?: (?:funcionari[oa]s?|delegad[oa]s?|representantes?))?"
                + "|en (?:nombre|representacion)|(?:enviad|remitid|radicad)[oa] por)(?: (?:de parte de|de|del|desde|por))?(?: (?:la|el|un|una))? " + ella).matcher(mensaje).find()) return true;
        // «La Supersalud da traslado de…», pero no «la Supersalud me informa que…»
        if (Pattern.compile(DIRIGIDO + "(?<![a-z0-9ñ])" + ella + "(?:(?! (?:me|nos|mi) )[^.;]){0,70}?(?<! me )(?<! nos )" + OFICIA).matcher(mensaje).find()) return true;
        // El membrete o la firma: un renglón corto que es el nombre de la entidad
        for (int i = 0; i < renglones.size(); i++) {
            String r = renglones.get(i);
            boolean dirigido = i > 0 && renglones.get(i - 1).matches("(?:senor|señor|doctor|dr|para|a:|atn|atencion).*") && renglones.get(i - 1).length() < 40;
            if (!dirigido && r.length() <= 80 && Pattern.compile("^(?:la |el )?" + ella + "(?: (?:de|del|general|regional|provincial|municipal|distrital|departamental|delegada|nacional)\\b[^,:;?!]*)?[.,]?$").matcher(r).find()) return true;
        }
        return false;
    }

    /** Un juzgado no es un ente de control aunque mencione a uno. */
    private Lectura clasificar(CorreoEntrante c) {
        return ClasificadorTutelas.leer(c, JUDICIAL.matcher(c.remitente()).matches() ? deJuzgados() : tipos.findByActivoTrueOrderByOrdenAscNombreAsc(), false);
    }

    private static Ente ente(Lectura l) {
        if (l.tipo() == null || !TipoTutela.ENTE_CONTROL.equals(l.tipo().getClase())) return null;
        List<String> notas = new ArrayList<>();
        if (l.dato("radicadoExterno") != null) notas.add("radicado u oficio del ente de control: " + l.dato("radicadoExterno"));
        if (l.plazo() != null) notas.add("el ente de control pide la respuesta en " + TipoTutelaService.termino(l.plazo(), l.unidad()) + ": revise el documento");
        l.notas().stream().filter(n -> !n.startsWith("hay documentos escaneados") && !n.startsWith("no se encontró el término"))
                .map(n -> n.replace(": se puso el más corto. Confírmelo", "")).forEach(notas::add);
        return new Ente(l.dato("entidad") != null ? l.dato("entidad") : l.tipo().getNombre(), l.dato("correoEntidad"), notas);
    }

    /** Escribe una entidad pública que no es un juzgado. De las cuentas automáticas, solo los entes de control. */
    boolean deEntidadPublica(CorreoEntrante c) {
        return !esAviso(c) && !JUDICIAL.matcher(c.remitente()).matches()
                && (c.automatico() ? DE_CONTROL.matcher(c.remitente()).matches() : c.remitente().endsWith(".gov.co"));
    }

    /**
     * Escribió un juzgado y no se supo qué era: puede ser algo con término, así que lo revisa una persona.
     */
    boolean dejarEnEspera(CorreoEntrante c) {
        if (!activo || esAviso(c) || !JUDICIAL.matcher(c.remitente()).matches()) return false;
        Lectura l = ClasificadorTutelas.leer(c, deJuzgados(), false);
        List<String> notas = new ArrayList<>(l.notas());
        notas.add(0, "es de un juzgado, pero no se reconoció qué tipo de solicitud es: elíjalo o cancélela");
        servicio.crear(datos(c, l), anexos(c, notas), recepcion(c, l, notas), false, null, AUTOMATICO, null, null);
        return true;
    }

    private void registrar(CorreoEntrante c, Lectura l) {
        List<String> notas = new ArrayList<>(l.notas());
        List<MultipartFile> archivos = anexos(c, notas);
        TutelaDatosDTO datos = datos(c, l);
        boolean directa = !l.dudoso();
        if (!l.oficial()) notas.add(0, "no la envía el juzgado, sino " + c.remitente() + ": confirme los datos con el documento y desde cuándo corre el término");
        if (l.dudoso()) notas.add("no se radicó sola porque el número, el juzgado o el accionante se leyeron de un escaneado");
        List<Relacionada> iguales = repetidas(l);
        if (!iguales.isEmpty()) {
            directa = false;
            notas.add("ya hay " + nombre(iguales.get(0)) + " del mismo proceso y tipo sin responder: revise si es la misma");
        }
        if (directa) {
            try {
                TutelaResponseDTO t = servicio.crear(datos, archivos, recepcion(c, l, notas), true, null, AUTOMATICO, null, null);
                log.info("Un correo se tomó como {}: {}", l.tipo().getNombre(), t.consecutivo() == null ? "quedó en la sala de espera" : "se radicó como " + t.consecutivo());
                return;
            } catch (RuntimeException e) {
                log.error("No se pudo radicar sola la tutela del correo {}: queda en la sala de espera", c.mensajeId(), e);
                notas.add("no se pudo radicar sola: revise los datos");
            }
        }
        servicio.crear(datos, archivos, recepcion(c, l, notas), false, null, AUTOMATICO, null, null);
        log.info("Un correo se tomó como {} y quedó en la sala de espera", l.tipo().getNombre());
    }

    /** Sin responder, del mismo proceso y tipo: puede ser la misma notificación enviada dos veces. */
    private List<Relacionada> repetidas(Lectura l) {
        return servicio.delProceso(l.dato("radicadoExterno"), null).stream()
                .filter(r -> !Tutela.SOLUCIONADO.equals(r.estado()) && l.tipo() != null && l.tipo().getNombre().equals(r.tipo())).toList();
    }

    private static String nombre(Relacionada r) {
        return r.consecutivo() != null ? "la " + r.consecutivo() : "otra en la sala de espera";
    }

    // =====================================================================
    // CORREOS QUE PEGA O SUBE UN FUNCIONARIO
    // =====================================================================

    /** Cómo quedaría la tutela de un correo pegado o subido. No guarda nada. */
    public record Vista(TutelaDatosDTO datos, List<String> faltantes, List<String> notas, String motivo, String mensaje, List<Archivo> archivos,
                        List<Relacionada> relacionadas) {}

    public record Archivo(String nombre, long tamanoBytes) {}

    public Vista interpretar(List<MultipartFile> archivos, String texto) throws IOException {
        CorreoEntrante c = CorreoExportado.abrir(archivos, texto);
        Lectura l = ClasificadorTutelas.leer(c, deJuzgados(), true);
        List<String> notas = new ArrayList<>(l.notas());
        List<MultipartFile> anexos = anexos(c, notas);
        Ente ente = ente(c);
        if (ente != null) notas.add(0, "lo envía un ente de control (" + ente.nombre() + "): agréguelo en Gestión de PQRSF → Radicadas por correo");
        servicio.porMensaje(c.mensajeId()).ifPresent(t -> notas.add(0, yaEsta(t)));
        List<Relacionada> relacionadas = servicio.delProceso(l.dato("radicadoExterno"), null);
        Tutela prueba = new Tutela();
        prueba.setTipo(l.tipo());
        prueba.setEntidad(l.dato("entidad"));
        prueba.setRadicadoExterno(l.dato("radicadoExterno"));
        prueba.setAccionante(l.dato("accionante"));
        return new Vista(datos(c, l), prueba.faltantes(), notas, String.join("; ", l.motivos()), c.texto(),
                anexos.stream().map(a -> new Archivo(a.getOriginalFilename(), a.getSize())).toList(), relacionadas);
    }

    /** Guarda el correo con los datos que revisó el funcionario: se radica si están completos; si no, queda en la sala de espera. */
    public TutelaResponseDTO importar(List<MultipartFile> archivos, String texto, TutelaDatosDTO datos, boolean esperar, String serie,
                                      String usuario, String ip, String navegador) throws IOException {
        CorreoEntrante c = CorreoExportado.abrir(archivos, texto);
        servicio.porMensaje(c.mensajeId()).ifPresent(t -> { throw new IllegalArgumentException(yaEsta(t)); });
        Lectura l = ClasificadorTutelas.leer(c, deJuzgados(), true);
        // Si se radica, la persona ya vio las notas al revisar los datos: solo quedan en la sala de espera
        List<String> notas = new ArrayList<>(esperar ? l.notas() : List.of());
        List<MultipartFile> anexos = anexos(c, notas);
        return servicio.crear(datos == null ? datos(c, l) : datos, anexos, recepcion(c, l, notas), !esperar, serie, usuario, ip, navegador);
    }

    private static String yaEsta(TutelaResponseDTO t) {
        return "Ese correo ya está en el sistema: " + (t.consecutivo() != null ? "es la " + t.consecutivo() + "."
                : Tutela.CANCELADA.equals(t.estado()) ? "está en «Canceladas»." : "está en la sala de espera.");
    }

    // =====================================================================
    // AYUDAS
    // =====================================================================

    private List<TipoTutela> deJuzgados() {
        return tipos.findByActivoTrueOrderByOrdenAscNombreAsc().stream().filter(t -> TipoTutela.TUTELA.equals(t.getClase())).toList();
    }

    private static TutelaDatosDTO datos(CorreoEntrante c, Lectura l) {
        LocalDateTime recibido = c.recibidoEl().isAfter(LocalDateTime.now()) ? LocalDateTime.now() : c.recibidoEl();
        String asunto = c.asunto() == null ? "" : c.asunto().replaceAll("\\s+", " ").trim();
        return new TutelaDatosDTO(l.tipo() == null ? null : l.tipo().getId(), l.dato("radicadoExterno"), l.dato("entidad"), l.dato("correoEntidad"),
                l.dato("accionante"), l.dato("accionanteDocumento"), l.dato("afectado"), l.dato("afectadoDocumento"), l.dato("accionado"),
                asunto.length() > 300 ? asunto.substring(0, 300) : asunto, null, null, recibido.withNano(0),
                l.plazo() != null ? l.plazo() : l.tipo() == null ? null : l.tipo().getPlazo(),
                l.unidad() != null ? l.unidad() : l.tipo() == null ? null : l.tipo().getUnidad(), null, null, null);
    }

    private static TutelaService.Recepcion recepcion(CorreoEntrante c, Lectura l, List<String> notas) {
        return new TutelaService.Recepcion(c.mensajeId(), c.remitente(), c.nombreRemitente(), c.texto(), String.join("; ", l.motivos()), notas);
    }

    /** Los que se pueden guardar; de los demás queda la nota, porque siguen en el correo original. */
    private static List<MultipartFile> anexos(CorreoEntrante c, List<String> notas) {
        List<MultipartFile> lista = new ArrayList<>();
        List<String> fuera = new ArrayList<>(c.anexosGrandes());
        long total = 0;
        for (Anexo a : c.anexos()) {
            if (!TutelaService.admite(a.nombre()) || lista.size() == TutelaService.MAX_ARCHIVOS || total + a.getSize() > TutelaService.MAX_BYTES) {
                fuera.add(a.nombre());
                continue;
            }
            total += a.getSize();
            lista.add(a);
        }
        if (!fuera.isEmpty()) notas.add("anexos que no se guardaron y siguen en el correo original: " + String.join(", ", fuera));
        return lista;
    }
}
