package co.clinicalhouse.pqrsf.correo;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Entiende si un correo habla de una tutela que ya existe, sin importar quién lo envía. Es lo mismo que {@link VocabularioPqrsf} con las
 * PQRSF, pero la palabra sola no basta: «nos llegó una tutela» lo es; «si no responden pondré una tutela» es una queja, y «curso sobre
 * tutelas» no es ninguna de las dos.
 */
final class ContextoTutelas {

    private static final String T = "(?:accion(?:es)? (?:constitucional(?:es)? )?de tutela|incidentes? de desacato|tutelas?|desacatos?)(?![a-z0-9ñ])";
    /** «…una tutela y un desacato»: lo que se dice de la primera vale para las que siguen. */
    private static final String Y_OTRAS = "(?:(?:,| y| e| o| u)(?: (?:a|al|el|la|los|las|un|una))? " + T + ")*";
    private static final String PONER = "(?:interponer|poner|ponerl[eoa]s?|colocar|presentar|instaurar|entablar|meter|montar|radicar|acudir|recurrir)";

    /** Lo que todavía no ha pasado, lo que se niega y lo que solo es un tema. Sobre texto sin tildes y en minúsculas. */
    private static final List<Pattern> NO_CUENTA = patrones(
            // «voy a poner una tutela», «los voy a entutelar», «me toca acudir a la tutela», «cómo interponer una tutela»
            "(?:voy|vamos|va|van|ire|iremos|iria) a (?:[a-z]+ ){0,5}?" + T + Y_OTRAS,
            "(?<!acabo de )(?<!acabamos de )(?<!acaba de )(?<!despues de )(?<!luego de )" + PONER + " (?:[a-z]+ ){0,5}?" + T + Y_OTRAS,
            "(?:interpondr|pondr|propondr|colocar|presentar|instaurar|entablar|meter|montar|radicar|acudir|recurrir)(?:e|emos|ia|iamos) (?:[a-z]+ ){0,5}?" + T + Y_OTRAS,
            "(?:pongo|ponemos|coloco|colocamos|meto|metemos) (?:[a-z]+ ){0,3}?" + T + Y_OTRAS,
            "entutel(?:ar|are|aremos|arl[oae]s?|o)(?![a-z])",
            // «no es una tutela», «no he puesto tutela», «para evitar una tutela», «sin necesidad de tutela»
            "no (?:es|era|se trata de|quiero|queremos|deseo|(?:he|hemos) (?:puesto|interpuesto|presentado|colocado|querido)) (?:[a-z]+ ){0,4}?" + T + Y_OTRAS,
            "(?:llegar|ir|irnos) a (?:[a-z]+ ){0,3}?" + T + Y_OTRAS,
            "(?:evit|preven)[a-z]+ (?:[a-z]+ ){0,4}?" + T + Y_OTRAS,
            "(?:sin|antes de|en lugar de|en vez de) (?:[a-z]+ ){0,4}?" + T + Y_OTRAS,
            "(?:amena[zc][a-z]+|so pena|derecho|posibilidad|opcion|recurso|recomend[a-z]+|aconsej[a-z]+) (?:[a-z]+ ){0,4}?" + T + Y_OTRAS,
            // «curso sobre tutelas», «experiencia en acciones de tutela»
            "(?:cursos?|seminarios?|diplomados?|talleres|taller|capacitacion(?:es)?|charlas?|conferencias?|congresos?|webinar|experiencia|especialistas?|conocimientos|requisitos|modelo)"
                    + " (?:[a-z]+ ){0,6}?" + T + Y_OTRAS,
            // La custodia de un menor también se llama tutela
            "tutela (?:legal|testamentaria|dativa)|(?:tengo|tiene|tenemos|ejerzo|ejerce) la tutela de");

    /** Lo que se hace con una tutela: llega, se notifica, se responde… Solo se busca cuando ya se quitó lo que no cuenta. */
    private static final String HECHO = "(?<![a-zñ])(?:notific|admit|admis|avoc|traslad|rind|rend|vincul|adjunt|anex|envi|remit|reenvi|mand|alleg|lleg|recib|radic|instaur|interpu|interpong|promov|promuev|"
            + "impetr|present|formul|incoa|puse|pusi|puso|puest|coloc|fall|orden|conced|resolv|resuel|respon|contest|cumpl|incumpl|requier|requir|abri|abre|apert|sancion|impugn|decret|atiend|atend|tramit|gan)[a-z]*";
    private static final List<Pattern> CIERTA = patrones(
            HECHO + "[^.]{0,60}?(?<![a-zñ])" + T,
            "(?<![a-zñ])" + T + "[^.]{0,60}?" + HECHO,
            "(?<![a-zñ])(?:ya|hay|existe|tengo|tenemos|tienen) (?:[a-z]+ ){0,3}?" + T);
    /** Lo que solo dice una actuación judicial o quien la presenta. Basta en un documento o en un derecho de petición, que suelen citar la tutela sin serlo. */
    private static final List<Pattern> JUDICIAL = patrones(
            "auto admisorio",
            "(?:admit|avoc|inadmit)[a-z]*[^.]{0,60}?(?<![a-zñ])" + T,
            "(?:juzgado|juez|jueza|tribunal|despacho)(?![a-z])[^.]{0,120}?(?:notific|admit|orden|requier|requir|solicit|vincul|fall|decret|conced|abri|abre|corre|resolv|resuel)[a-z]*[^.]{0,100}?(?<![a-zñ])" + T,
            "(?:interpongo|instauro|promuevo|presento|formulo|interponemos|impetro|incoo)[^.]{0,60}?accion (?:constitucional )?de tutela",
            "(?:apertura|abr[a-z]+|inici[a-z]+|tramite) (?:[a-z]+ ){0,3}?incidente",
            "(?:notific|adjunt|remit|envi|lleg)[a-z]*[^.]{0,40}?(?:fallo|sentencia) de tutela",
            "tutel(?:o|a|ar|aron) (?:el|los|mis|sus) derechos?",
            "accionantes?(?: \\([a-z/]+\\))? ?:[\\s\\S]*(?:accionad[oa]s?(?: \\([a-z/]+\\))? ?:|juzgado)");
    private static final Pattern PETICION = Pattern.compile("derechos? de peticion");

    /** Lo que se advierte o se niega: no dice de qué tipo es la actuación. */
    private static final List<Pattern> ADVERTENCIAS = patrones(
            "(?:so pena|se (?:le |les )?advierte|adviert[a-z]+|en caso de (?:incumpl|no )|de no (?:cumplir|hacerlo|acatar)|da(?:r|ra)? lugar|procede[^.]{0,25}impugna|(?:podra|puede|podran)[^.]{0,25}impugna|incurr[a-z]+ en|si no (?:es|fuere) impugnad)[^.]*",
            "incumplimiento[^.]{0,80}desacato",
            "(?:nieg|neg|no (?:se )?(?:conced|decret|acced|orden))[a-z]*[^.]{0,30}medidas? provisional(?:es)?",
            "(?:solicitud|solicit[oa]) (?:de )?(?:la )?medidas? provisional(?:es)?");

    /** El correo da inicio a la tutela: lo demás que nombre (la EPS vinculada, el informe que pide) es parte del auto. */
    private static final Pattern ADMITE = Pattern.compile("auto admisorio|(?<![a-z])(?:admit|avoc)[a-z]*[^.]{0,50}tutela|admitir");
    /** Cómo se dice cada actuación cuando no usa las palabras del catálogo. La llave es parte del nombre del tipo. */
    private static final Map<String, Pattern> ACTUACIONES = Map.of(
            "desacato", frase("(?:apertura|abr[a-z]+|inici[a-z]+|tramite)[^.]{0,30}incidente|(?:notific|abri|abre|inici|sancion|consulta|requerimiento previo)[a-z]*[^.]{0,40}desacato"),
            "medida provisional", frase("(?:decret|conced|orden|otorg)[a-z]*[^.]{0,30}medidas? provisional(?:es)?"),
            "impugna", frase("(?:conced|present|interpu|remit|admit)[a-z]*[^.]{0,30}impugnacion|impugn(?:o|a|aron) (?:el|la)[^.]{0,20}(?:fallo|sentencia|decision)"),
            "fallo", frase("(?:fallo|sentencia)(?![a-z])[^.]{0,20}tutela|fall(?:o|aron) (?:la|una|en|a)(?![a-z])[^.]{0,40}(?:tutela|favor)|tutel(?:o|ar|aron) (?:el|los|mis|sus) derechos?"
                    + "|(?:conced|nieg|neg)[a-z]*[^.]{0,20}amparo|declar[a-z]+[^.]{0,20}improcedente"),
            "vincula", frase("vincul(?:ar|a|o|ad[oa]s?|acion|ando)(?![a-z])"),
            "requerimiento", frase("(?:requier|requir|solicit|orden)[a-z]*[^.]{0,90}(?:informe|informacion|alleg|aport|remit|historia clinica)[a-z]*"));
    /** Vinculan a la IPS, no a otra entidad. */
    private static final Pattern NOS_VINCULA = Pattern.compile("vincul(?:ar|a|o|ad[oa])(?: (?:a|de|la|el|como|oficio|al|tramite))* (?:clinical|clinica|ips|ustedes|esa entidad|esta entidad|su entidad)|se (?:le|les) vincula");
    /** «Incumplimiento de fallo»: puede ser el fallo mismo o el desacato, y eso lo dice el mensaje. */
    static final Pattern CUMPLIMIENTO = Pattern.compile("cumpl[a-z]+ (?:(?:de|del|el|al|a|la) )*(?:fallo|sentencia)");
    private static final Pattern NOMBRA = Pattern.compile("(?<![a-zñ])" + T);

    private ContextoTutelas() {}

    private static List<Pattern> patrones(String... p) {
        return java.util.Arrays.stream(p).map(ContextoTutelas::frase).toList();
    }

    private static Pattern frase(String p) {
        return Pattern.compile("(?<![a-z0-9ñ])(?:" + p + ")");
    }

    /** Sin tildes, en minúsculas y con un punto al final de cada renglón: una frase no se junta con la siguiente. */
    private static String plano(String texto) {
        // Un renglón que sigue en minúscula es la misma frase, cortada por el programa de correo
        return texto == null ? "" : texto.replaceAll("\\s*\\n(?=\\p{Ll})", " ").lines().map(ClasificadorTutelas::normal).filter(r -> !r.isBlank())
                .map(r -> r.replaceAll("[;¿?¡!]", " . ")).collect(Collectors.joining(" . "));
    }

    private static String quitar(String texto, List<Pattern> patrones) {
        for (Pattern p : patrones) texto = p.matcher(texto).replaceAll(" ");
        return texto;
    }

    /** Lo que dice, sin las tutelas que no existen: amenazas, preguntas, cursos… */
    static String cierto(String texto) {
        return quitar(plano(texto), NO_CUENTA);
    }

    /** Para saber de qué tipo es: además, sin las advertencias que trae todo auto o fallo. */
    static String actuacion(String texto) {
        return quitar(cierto(texto), ADVERTENCIAS);
    }

    private static boolean alguna(List<Pattern> patrones, String texto) {
        return patrones.stream().anyMatch(p -> p.matcher(texto).find());
    }

    /**
     * @param titulo     el asunto y los nombres de los archivos
     * @param mensaje    lo que escribió la persona
     * @param documentos lo que dicen los adjuntos
     */
    static boolean esTutela(String titulo, String mensaje, String documentos) {
        String t = cierto(titulo);
        String m = cierto(mensaje);
        String todo = t + " . " + m;
        if (alguna(JUDICIAL, todo) || alguna(JUDICIAL, cierto(documentos))) return true;
        if (PETICION.matcher(todo).find()) return false;
        if (alguna(CIERTA, m) || alguna(CIERTA, t)) return true;
        // «Tutela María Pérez»: el asunto basta, si el mensaje no aclara que apenas la van a poner
        return NOMBRA.matcher(t).find() && m.equals(plano(mensaje));
    }

    /** Dónde empieza a decir que es de ese tipo; -1 si no lo dice. */
    static int posicion(String nombreTipo, String texto) {
        for (Map.Entry<String, Pattern> a : ACTUACIONES.entrySet()) {
            if (!nombreTipo.contains(a.getKey())) continue;
            // Un juzgado también requiere y vincula en procesos que no son tutelas
            if (List.of("vincula", "requerimiento").contains(a.getKey()) && !NOMBRA.matcher(texto).find()) return -1;
            var m = a.getValue().matcher(texto);
            return m.find() ? m.start() : -1;
        }
        return -1;
    }

    /** En un auto que admite la tutela, solo la medida provisional y nuestra vinculación cambian el tipo; los que agregó la IPS al catálogo, también. */
    static boolean cabe(String nombreTipo, String texto) {
        if (!ADMITE.matcher(texto).find() || nombreTipo.contains("medida provisional")) return true;
        if (nombreTipo.contains("vincula")) return NOS_VINCULA.matcher(texto).find();
        return ACTUACIONES.keySet().stream().noneMatch(nombreTipo::contains);
    }
}
