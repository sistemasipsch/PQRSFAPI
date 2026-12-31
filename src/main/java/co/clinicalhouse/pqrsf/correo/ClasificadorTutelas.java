package co.clinicalhouse.pqrsf.correo;

import co.clinicalhouse.pqrsf.correo.CorreoEntrante.Anexo;
import co.clinicalhouse.pqrsf.model.TipoTutela;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.text.Normalizer;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Reconoce si un correo es de un juzgado o de un ente de control, de qué tipo es (con las palabras de Configuración → Tipos de tutela)
 * y saca sus datos: número del proceso, juzgado, accionante, término para responder…
 * <p>
 * Entra si el correo es oficial (escribe o se reenvía de una cuenta .gov.co), si trae un número de proceso judicial de 23 dígitos o si por el
 * contexto se entiende que la tutela ya existe (ver {@link ContextoTutelas}). Un ciudadano que solo amenaza con ponerla no entra.
 */
final class ClasificadorTutelas {

    private static final Logger log = LoggerFactory.getLogger(ClasificadorTutelas.class);

    /** @param dudoso hay un dato obligatorio que se leyó de una imagen: una persona debe compararlo antes de radicar
     * @param oficial lo envía o se reenvía de una entidad pública */
    record Lectura(TipoTutela tipo, List<String> motivos, Map<String, String> datos, Integer plazo, String unidad, List<String> notas,
                   boolean dudoso, boolean oficial) {
        String dato(String campo) { return datos.get(campo); }
    }

    private record Termino(int numero, String unidad) {
        int horas() { return TipoTutela.HORAS.equals(unidad) ? numero : numero * 24; }
        String texto() { return co.clinicalhouse.pqrsf.service.TipoTutelaService.termino(numero, unidad); }
    }

    private static final int I = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern OFICIAL = Pattern.compile("[\\w.+-]+@(?:[\\w-]+\\.)*gov\\.co", I);
    private static final Pattern REENVIADO = Pattern.compile("^[\\s>*]*(?:de|from)\\s*:[^\\n]*?([\\w.+-]+@(?:[\\w-]+\\.)*gov\\.co)", I | Pattern.MULTILINE);
    private static final Pattern NO_RESPONDER = Pattern.compile("^(no-?_?reply|noresponder|no-?responder|donotreply|notificacionesautomaticas).*", I);
    /** Departamento y ciudad, corporación, sala, despacho, año, número e instancia. */
    private static final Pattern PROCESO = Pattern.compile("(?<!\\d)(\\d{2}S\\d{3})S(\\d{2})S(\\d{2})S(\\d{3})S(\\d{4})S(\\d{5})S(\\d{2})(?!\\d)".replace("S", "[-\\s.–]{0,3}"));
    private static final Pattern PROCESO_CORTO = Pattern.compile("(?:radicad[oa]|radicaci[oó]n|rad\\.?|proceso|expediente|tutela)\\s*(?:n[°ºo.]*|n[uú]mero|no\\.?)?\\s*[:#]?\\s*((?:19|20)\\d{2}\\s?-\\s?\\d{3,5}(?:-\\d{2})?)(?!\\d)", I);
    private static final Pattern OFICIO = Pattern.compile("(?:radicad[oa]|radicaci[oó]n|oficio|pqrd|nurc|expediente|caso|requerimiento)\\s*(?:n[°ºo.]*|n[uú]mero|no\\.?)?\\s*[:#]?\\s*((?=[A-Z0-9/-]*\\d{4})[A-Z0-9][A-Z0-9/-]{4,40})", I);
    private static final String HASTA = "[^\\n,;:<>()]";
    private static final Pattern JUZGADO = Pattern.compile("\\b(juzgado\\s+" + HASTA + "{4,120}|tribunal\\s+(?:superior|administrativo|contencioso)" + HASTA
            + "{0,110}|corte\\s+(?:constitucional|suprema\\s+de\\s+justicia))", I);
    private static final Pattern ENTE = Pattern.compile("\\b((?:secretar[ií]a|instituto|direcci[oó]n)\\s+(?:de|del|departamental|municipal|distrital|seccional|territorial)" + HASTA
            + "{2,90}|(?:personer[ií]a|procuradur[ií]a|contralor[ií]a|defensor[ií]a)\\s+" + HASTA + "{2,90})", I);
    /** Dónde termina el valor cuando la siguiente etiqueta va en el mismo renglón. */
    private static final String CORTE = "(?i)\\s*(?:\\b(?:accionad[oa]s?|demandad[oa]s?|accionantes?|demandantes?|vinculad[oa]s?|radicad[oa]|radicaci[oó]n|proceso|asunto|referencia|identificad[oa]|"
            + "c\\.?\\s?c\\.?|t\\.?\\s?i\\.?|nit|c[eé]dula|contra|en contra|agente oficios[oa]|en representaci[oó]n|en calidad|actuando|quien|en nombre|y otros?)(?![\\wáéíóúñ])|[;<>(]|\\s-\\s|\\s{3,}).*";
    private static final Pattern PROMOVIDA = Pattern.compile("(?:promovida|instaurada|interpuesta|presentada|formulada|incoada|impetrada)\\s+por\\s+(?:(?:el|la)\\s+)?(?:se[ñn]or(?:a)?\\s+)?([^,;.:\\d]{5,140})", I);
    private static final Pattern CONTRA = Pattern.compile("(?:promovida|instaurada|interpuesta|presentada|formulada|incoada|impetrada)\\s+por\\s+[^.;]{5,220}?\\s(?:en\\s+)?contra\\s+(?:de\\s+)?(?:la\\s+|el\\s+)?([^.;:\\d]{4,200})", I);
    private static final Pattern AGENTE = Pattern.compile("(?:agente\\s+oficios[oa]\\s+de|en\\s+representaci[oó]n\\s+de|en\\s+nombre\\s+(?:y\\s+representaci[oó]n\\s+)?de)\\s+(?:(?:su|la|el)\\s+)?(?:(?:menor|hij[oa]|madre|padre|espos[oa]|se[ñn]ora?|herman[oa])\\s+)*([^,;.:\\d]{5,120})", I);
    private static final Pattern DOCUMENTO = Pattern.compile("(?:c\\.?\\s?c\\.?|t\\.?\\s?i\\.?|r\\.?\\s?c\\.?|c[eé]dula(?:\\s+de\\s+ciudadan[ií]a)?|tarjeta\\s+de\\s+identidad|documento)\\s*(?:n[°ºo.]*|n[uú]mero|no\\.?)?\\s*:?\\s*(\\d[\\d.]{4,13}\\d)", I);

    private static final Map<String, Integer> NUMEROS = new LinkedHashMap<>();
    static {
        String[] n = {"un", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve", "diez"};
        for (int i = 0; i < n.length; i++) NUMEROS.put(n[i], i + 1);
        NUMEROS.put("una", 1);
        NUMEROS.put("doce", 12);
        NUMEROS.put("quince", 15);
        NUMEROS.put("veinticuatro", 24);
        NUMEROS.put("treinta y seis", 36);
        NUMEROS.put("cuarenta y ocho", 48);
        NUMEROS.put("setenta y dos", 72);
    }
    /** Sobre texto sin tildes y en minúsculas. */
    private static final Pattern TERMINO = Pattern.compile("(?:termino|plazo|lapso|dentro de|en el curso de|maximo|conced[a-z]+|otorg[a-z]+|traslado)[^.;\\d]{0,45}?\\b("
            + String.join("|", NUMEROS.keySet().stream().sorted((a, b) -> b.length() - a.length()).toList())
            + "|\\d{1,2})\\s*(?:\\(\\s*(\\d{1,2})\\s*\\)\\s*)?(horas?|dias?)\\b");

    private ClasificadorTutelas() {}

    /**
     * @param tipos  los activos, en orden
     * @param subido lo agregó un funcionario: ya se sabe que es una tutela o un requerimiento
     */
    static Lectura leer(CorreoEntrante correo, List<TipoTutela> tipos, boolean subido) {
        return leer(correo, tipos, subido, null);
    }

    /** @param sabido el tipo, cuando ya se sabe cuál es; null si hay que averiguarlo */
    static Lectura leer(CorreoEntrante correo, List<TipoTutela> tipos, boolean subido, TipoTutela sabido) {
        List<String> notas = new ArrayList<>();
        StringBuilder digital = new StringBuilder();
        StringBuilder escaneado = new StringBuilder();
        for (Anexo a : correo.anexos()) {
            if (!LectorAnexos.seLee(a.nombre(), a.contenido())) {
                notas.add("«" + a.nombre() + "» no se lee automáticamente: ábralo");
                continue;
            }
            try {
                LectorAnexos.Contenido c = LectorAnexos.abrir(a.nombre(), a.contenido());
                String texto = RadicacionCorreoService.comoTexto(c.palabras());
                if (texto.isBlank()) notas.add("en «" + a.nombre() + "» no se encontró texto: revíselo");
                else (c.escaneado() ? escaneado : digital).append(texto).append("\n\n");
            } catch (Exception | StackOverflowError e) {
                log.warn("No se pudo leer un adjunto del correo {}: {}", correo.mensajeId(), e.toString());
                notas.add("no se pudo leer «" + a.nombre() + "»");
            }
        }
        String asunto = correo.asunto() == null ? "" : correo.asunto();
        String mensaje = asunto + "\n" + correo.texto();
        String todo = mensaje + "\n\n" + digital + "\n\n" + escaneado;

        // 1. ¿De dónde viene?
        String remitente = correo.remitente() == null ? "" : correo.remitente();
        Matcher reenvio = REENVIADO.matcher(correo.texto());
        String reenviado = reenvio.find() ? reenvio.group(1).toLowerCase(Locale.ROOT) : null;
        boolean oficial = OFICIAL.matcher(remitente).matches() || reenviado != null;
        String proceso = proceso(todo);
        // En una respuesta el asunto lo puso el mensaje anterior: solo cuenta lo que la persona escribió
        String titulo = (correo.esRespuesta() && !oficial ? "" : asunto) + "\n"
                + correo.anexos().stream().map(a -> a.nombre().replaceAll("[_\\-.]", " ")).collect(Collectors.joining("\n"));
        boolean contexto = ContextoTutelas.esTutela(titulo, correo.texto(), digital + "\n" + escaneado);
        if (!subido && !oficial && proceso == null && !contexto) return new Lectura(null, List.of(), Map.of(), null, null, List.of(), false, false);

        // 2. ¿Qué es?
        List<String> motivos = new ArrayList<>();
        if (subido) motivos.add("la agregó un funcionario");
        if (oficial) motivos.add("viene de " + (reenviado != null ? reenviado : remitente));
        TipoTutela tipo = sabido != null ? sabido : tipo(tipos, titulo, correo, reenviado, digital + "\n" + escaneado, oficial || subido, contexto, todo, proceso != null, motivos);
        if (proceso != null) motivos.add("trae el número de un proceso judicial");

        // 3. Sus datos: primero lo escrito en el correo y en los documentos digitales; de lo escaneado, solo lo que falte
        boolean ente = tipo != null && TipoTutela.ENTE_CONTROL.equals(tipo.getClase());
        Map<String, String> datos = datos(mensaje + "\n\n" + digital, correo.nombreRemitente(), ente, tipo);
        boolean dudoso = false;
        if (!escaneado.isEmpty()) {
            Map<String, String> leidos = datos(escaneado.toString(), null, ente, tipo);
            for (Map.Entry<String, String> d : leidos.entrySet()) {
                if (datos.putIfAbsent(d.getKey(), d.getValue()) == null && List.of("radicadoExterno", "entidad", "accionante").contains(d.getKey())) dudoso = true;
            }
            notas.add("hay documentos escaneados: compare los nombres y números con el archivo");
        }
        String responder = reenviado != null ? reenviado : OFICIAL.matcher(remitente).matches() ? remitente : null;
        if (responder == null || NO_RESPONDER.matcher(responder).matches()) {
            String otro = OFICIAL.matcher(todo).results().map(r -> r.group().toLowerCase(Locale.ROOT)).filter(c -> !NO_RESPONDER.matcher(c).matches()).findFirst().orElse(null);
            if (responder != null) notas.add("llegó de una cuenta que no recibe respuestas (" + responder + "): confirme a qué correo se responde");
            responder = otro;
        }
        if (responder != null) datos.put("correoEntidad", responder);

        // 4. El término
        String plano = normal(todo);
        Termino termino = termino(plano, tipo, notas);
        if (reenviado != null && !OFICIAL.matcher(remitente).matches()) notas.add("es un correo reenviado: confirme la fecha en que se notificó, porque desde ahí corre el término");
        if (plano.contains("a mas tardar")) notas.add("el documento dice «a más tardar…»: si da un día o una hora, escríbalos en la fecha límite");
        if (plano.contains("medida provisional") && (tipo == null || !normal(tipo.getNombre()).contains("medida provisional"))) {
            notas.add("menciona una medida provisional: revise si el juez la ordenó, porque se cumple de inmediato");
        }
        if (Pattern.compile("sharepoint|onedrive|1drv\\.ms|drive\\.google|wetransfer").matcher(plano).find()) {
            notas.add("trae un enlace para descargar documentos: ábralo y agréguelos, porque el enlace puede vencerse");
        }
        return new Lectura(tipo, motivos, datos, termino == null ? null : termino.numero(), termino == null ? null : termino.unidad(), notas, dudoso, oficial);
    }

    // =====================================================================
    // TIPO
    // =====================================================================

    private static TipoTutela tipo(List<TipoTutela> tipos, String encabezado, CorreoEntrante correo, String reenviado, String adjuntos, boolean confiable,
                                   boolean contexto, String todo, boolean conProceso, List<String> motivos) {
        List<TipoTutela> entes = tipos.stream().filter(t -> TipoTutela.ENTE_CONTROL.equals(t.getClase())).toList();
        List<TipoTutela> tutelas = tipos.stream().filter(t -> TipoTutela.TUTELA.equals(t.getClase())).toList();

        // La propia cuenta dice de qué ente es: supersalud.gov.co, «Procuraduría Regional»…
        if (confiable) {
            String quien = junto(correo.remitente() + " " + correo.nombreRemitente() + " " + reenviado);
            for (TipoTutela t : entes) {
                if (palabras(t).stream().anyMatch(p -> p.length() > 6 && quien.contains(p.replace(" ", "")))) return t;
            }
        }
        String titulo = normal(encabezado.replace("\n", " . "));
        String plano = normal(todo);
        boolean judicial = correo.remitente() != null && correo.remitente().contains("ramajudicial");
        if (conProceso || contexto || judicial || Pattern.compile("\\b(tutela|desacato|juzgado|tribunal|juez|jueza)\\b").matcher(plano).find()) {
            String corto = ContextoTutelas.actuacion(encabezado);
            // «Notificación tutela» no dice de qué: el mensaje o los documentos pueden decir que es el fallo, un desacato…
            TipoTutela general = tutelas.stream().filter(t -> palabras(t).contains("tutela")).reduce((a, b) -> b).orElse(null);
            TipoTutela porTitulo = null;
            String dice = null;
            for (TipoTutela t : tutelas) {
                for (String p : palabras(t)) {
                    if (posicion(corto, p) < 0) continue;
                    if (t != general && !ContextoTutelas.CUMPLIMIENTO.matcher(corto).find()) return por(t, "el asunto o los archivos dicen «" + p + "»", motivos);
                    if (porTitulo == null) {
                        porTitulo = t;
                        dice = p;
                    }
                    break;
                }
            }
            // Un auto admisorio advierte sobre el desacato y la impugnación: eso ya se quitó, y de lo demás cuenta lo que se dice primero
            for (String parte : List.of(ContextoTutelas.actuacion(correo.texto()), ContextoTutelas.actuacion(adjuntos))) {
                Map<TipoTutela, Integer> donde = new LinkedHashMap<>();
                for (TipoTutela t : tutelas) {
                    if (!ContextoTutelas.cabe(normal(t.getNombre()), parte)) continue;
                    int en = java.util.stream.IntStream.concat(frases(t).stream().mapToInt(p -> posicion(parte, p)),
                            java.util.stream.IntStream.of(ContextoTutelas.posicion(normal(t.getNombre()), parte))).filter(x -> x >= 0).min().orElse(-1);
                    if (en >= 0) donde.put(t, en);
                }
                if (donde.isEmpty()) continue;
                int primero = donde.values().stream().min(Integer::compare).orElseThrow();
                TipoTutela t = donde.entrySet().stream().filter(e -> e.getValue() <= primero + 300).findFirst().orElseThrow().getKey();
                int en = donde.get(t);
                return por(t, "dice «" + parte.substring(en, Math.min(parte.length(), en + 60)).trim() + "…»", motivos);
            }
            if (porTitulo != null) return por(porTitulo, "el asunto o los archivos dicen «" + dice + "»", motivos);
            if (contexto && general != null) return por(general, "por lo que dice, la tutela ya existe", motivos);
        }
        if (confiable) {
            for (String parte : List.of(titulo, normal(correo.texto()), normal(adjuntos))) {
                for (TipoTutela t : entes) for (String p : parte.equals(titulo) ? palabras(t) : frases(t)) {
                    if (posicion(parte, p) >= 0) return por(t, "dice «" + p + "»", motivos);
                }
            }
        }
        return null;
    }

    private static TipoTutela por(TipoTutela t, String motivo, List<String> motivos) {
        motivos.add(motivo);
        return t;
    }

    static List<String> palabras(TipoTutela t) {
        return Arrays.stream(t.getPalabras().split(",")).map(ClasificadorTutelas::normal).filter(p -> !p.isBlank()).toList();
    }

    private static List<String> frases(TipoTutela t) {
        return palabras(t).stream().filter(p -> p.contains(" ")).toList();
    }

    private static int posicion(String texto, String palabra) {
        Matcher m = Pattern.compile("(?<![a-z0-9ñ])" + Pattern.quote(palabra) + "(?![a-z0-9ñ])").matcher(texto);
        return m.find() ? m.start() : -1;
    }

    // =====================================================================
    // DATOS
    // =====================================================================

    private static Map<String, String> datos(String texto, String nombreRemitente, boolean ente, TipoTutela tipo) {
        Map<String, String> d = new LinkedHashMap<>();
        String seguido = texto.replaceAll("\\s+", " ");
        if (ente) {
            poner(d, "radicadoExterno", primero(OFICIO, texto));
            String nombre = nombreRemitente != null && ENTE.matcher(nombreRemitente).find() ? nombreRemitente.trim() : soloNombre(primero(ENTE, texto));
            boolean generico = normal(tipo.getNombre()).contains(" o ") || normal(tipo.getNombre()).startsWith("otro");
            poner(d, "entidad", normal(tipo.getNombre()).startsWith("superintendencia") ? tipo.getNombre() : nombre != null ? nombre : generico ? null : tipo.getNombre());
        } else {
            String proceso = proceso(texto);
            poner(d, "radicadoExterno", proceso != null ? proceso : primero(PROCESO_CORTO, texto) == null ? null : primero(PROCESO_CORTO, texto).replace(" ", ""));
            poner(d, "entidad", nombreRemitente != null && JUZGADO.matcher(nombreRemitente).find() ? nombreRemitente.trim() : soloNombre(primero(JUZGADO, texto)));
        }
        String accionante = etiqueta(texto, "accionantes?|demandantes?|tutelantes?|peticionari[oa]s?");
        String promovida = primero(PROMOVIDA, seguido);
        poner(d, "accionante", persona(accionante != null ? accionante : promovida));
        poner(d, "accionanteDocumento", documento(seguido, d.get("accionante")));
        String accionado = etiqueta(texto, "accionad[oa]s?|demandad[oa]s?");
        poner(d, "accionado", accionado != null ? accionado : recortar(primero(CONTRA, seguido)));
        String paciente = etiqueta(texto, "afectad[oa]s?|agenciad[oa]|paciente|usuari[oa]");
        poner(d, "afectado", persona(paciente != null ? paciente : primero(AGENTE, seguido)));
        if (d.containsKey("afectado") && normal(d.get("afectado")).equals(normal(d.getOrDefault("accionante", "")))) d.remove("afectado");
        poner(d, "afectadoDocumento", documento(seguido, d.get("afectado")));
        return d;
    }

    private static void poner(Map<String, String> d, String campo, String valor) {
        if (valor == null) return;
        String v = valor.replaceAll("\\s+", " ").replaceAll("^[\\s*:.\\-–]+|[\\s*:.,\\-–]+$", "");
        int max = campo.equals("accionado") ? 300 : campo.equals("radicadoExterno") ? 60 : campo.endsWith("Documento") ? 40 : 200;
        if (!v.isEmpty()) d.put(campo, v.length() > max ? v.substring(0, max) : v);
    }

    /** El número de 23 dígitos que más se repite. */
    private static String proceso(String texto) {
        Map<String, Integer> veces = new LinkedHashMap<>();
        PROCESO.matcher(texto).results().forEach(m -> {
            int anio = Integer.parseInt(m.group(5));
            if (anio < 1991 || anio > Year.now().getValue() + 1) return;
            veces.merge(m.group(1).replaceAll("\\D", "") + m.group(2) + m.group(3) + m.group(4) + m.group(5) + m.group(6) + m.group(7), 1, Integer::sum);
        });
        return veces.entrySet().stream().reduce((a, b) -> b.getValue() > a.getValue() ? b : a).map(Map.Entry::getKey).orElse(null);
    }

    /** «Accionante: María Pérez», al empezar un renglón o después de otra etiqueta. */
    private static String etiqueta(String texto, String nombres) {
        Matcher m = Pattern.compile("(?:^|[\\s*|])(?:" + nombres + ")(?:\\s*\\([a-z/]+\\))?\\s*[:：][ \\t*]*([^\\n]{3,300})", I).matcher(texto);
        while (m.find()) {
            String v = recortar(m.group(1));
            if (v != null && v.length() >= 3) return v;
        }
        return null;
    }

    private static String recortar(String v) {
        return v == null ? null : v.replaceFirst(CORTE, "").trim();
    }

    /** «Juzgado Primero Civil de Cúcuta notifica que…» → hasta antes del verbo. */
    private static String soloNombre(String v) {
        return v == null ? null : v.replaceFirst("(?iu)\\s+(?:notific|comunic|inform|profiri|orden[óa]|admiti|admite|avoc|resolvi|resuelve|dispuso|dispone|conced|requiere|requiri|vincul|decret|remit|"
                + "solicit|mediante|dentro|tel[eé]f|correo|direcci[oó]n|que\\b|se\\b|le\\b|ha\\b|en (?:el|la|auto|providencia|sentencia|cumplimiento)\\b).*", "");
    }

    /** Un nombre: sin «el señor», sin números y con más de una palabra. */
    private static String persona(String v) {
        if (v == null) return null;
        String n = recortar(v).replaceFirst("(?iu)^(?:(?:el|la|los)\\s+)?(?:se[ñn]or(?:a|es)?|sr\\.?|sra\\.?|ciudadan[oa])\\s+", "").replaceAll("[\\d,.*].*$", "").trim();
        return n.contains(" ") && n.length() >= 5 && n.length() <= 140 ? n : null;
    }

    /** El documento que está justo después del nombre. */
    private static String documento(String seguido, String nombre) {
        if (nombre == null) return null;
        String minusculas = seguido.toLowerCase(Locale.ROOT);
        for (int en = minusculas.indexOf(nombre.toLowerCase(Locale.ROOT)); en >= 0; en = minusculas.indexOf(nombre.toLowerCase(Locale.ROOT), en + 1)) {
            int fin = Math.min(en + nombre.length(), seguido.length());
            Matcher m = DOCUMENTO.matcher(seguido.substring(fin, Math.min(fin + 90, seguido.length())));
            if (m.find()) return m.group(1).replace(".", "");
        }
        return null;
    }

    private static String primero(Pattern p, String texto) {
        Matcher m = p.matcher(texto);
        return m.find() ? m.group(1) : null;
    }

    // =====================================================================
    // TÉRMINO
    // =====================================================================

    /** El término que da el documento. Con varios se toma el más corto y se avisa; sin ninguno, null: se usará el del tipo. */
    private static Termino termino(String plano, TipoTutela tipo, List<String> notas) {
        boolean impugnacion = tipo != null && normal(tipo.getNombre()).contains("impugna");
        Set<Termino> hallados = new LinkedHashSet<>();
        Matcher m = TERMINO.matcher(plano);
        while (m.find()) {
            // Solo la misma frase: «cumpla en 48 horas. Contra el fallo procede la impugnación…»
            int desde = plano.lastIndexOf(". ", m.start()) + 1;
            int hasta = plano.indexOf(". ", m.end());
            String alrededor = plano.substring(Math.max(desde, m.start() - 90), Math.min(hasta < 0 ? plano.length() : hasta, m.end() + 90));
            // El plazo para impugnar y el del juez para fallar no son el nuestro para responder
            if (!impugnacion && alrededor.contains("impugna") || alrededor.matches(".*\\b(fallar|dictar|proferir|resolver|decidir)\\b.*")) continue;
            int n = m.group(2) != null ? Integer.parseInt(m.group(2)) : NUMEROS.containsKey(m.group(1)) ? NUMEROS.get(m.group(1)) : Integer.parseInt(m.group(1));
            boolean horas = m.group(3).startsWith("hora");
            if (n >= 1 && n <= (horas ? 99 : 60)) hallados.add(new Termino(n, horas ? TipoTutela.HORAS : TipoTutela.DIAS_HABILES));
        }
        if (hallados.isEmpty()) {
            notas.add("no se encontró el término en el documento" + (tipo == null ? "" : ": se puso el del tipo «" + tipo.getNombre() + "»") + ". Confírmelo");
            return null;
        }
        Termino corto = hallados.stream().min(java.util.Comparator.comparingInt(Termino::horas)).orElseThrow();
        if (hallados.size() > 1) {
            notas.add("se encontraron varios términos (" + hallados.stream().map(Termino::texto).collect(Collectors.joining(", ")) + "): se puso el más corto. Confírmelo");
        }
        return corto;
    }

    /** Minúsculas, sin tildes y con un solo espacio; la ñ se conserva. */
    static String normal(String v) {
        if (v == null) return "";
        String s = v.toLowerCase(Locale.ROOT).replace('ñ', '\u0001');
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace('\u0001', 'ñ').replaceAll("\\s+", " ").trim();
    }

    private static String junto(String v) {
        return normal(v).replace(" ", "");
    }
}
