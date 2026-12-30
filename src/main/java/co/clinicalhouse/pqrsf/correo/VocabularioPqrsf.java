package co.clinicalhouse.pqrsf.correo;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reconoce una PQRSF por lo que dice el texto, de dos maneras:
 * <ul>
 *   <li>Palabras del vocabulario (configurable): «queja», «reclamo»… Completas, sin importar mayúsculas, tildes ni plural.</li>
 *   <li>Frases con las que la gente se queja o pide algo sin nombrarlo: «nadie me contesta», «me dejaron caer al niño».</li>
 * </ul>
 */
final class VocabularioPqrsf {

    private static final String QUEJA = "(Q) Queja";
    private static final String RECLAMO = "(R) Reclamo";
    private static final String PETICION = "(P) Petición";
    private static final String SUGERENCIA = "(S) Sugerencia";
    private static final String FELICITACION = "(F) Felicitación";
    private static final String TUTELA = "(T) Tutela";

    /** De la que exige respuesta más pronta a la que menos: si el texto indica varias, manda la primera. */
    private static final List<String> PRIORIDAD = List.of(TUTELA, RECLAMO, QUEJA, PETICION, SUGERENCIA, FELICITACION);

    private static final String[][] TIPOS = {
            {"tutela", TUTELA}, {"reclam", RECLAMO}, {"queja", QUEJA}, {"inconform", QUEJA}, {"peticion", PETICION},
            {"sugerencia", SUGERENCIA}, {"felicitacion", FELICITACION}
    };

    /** Frases, escritas sin tildes. «.{0,40}» deja palabras en medio: «no me han querido entregar». */
    private static final Map<Pattern, String> FRASES = new LinkedHashMap<>();

    static {
        String nadie = "(?:me|nos|le|les|se|lo|la|los|las)";
        String[][] frases = {
                {QUEJA, "(?:pesim|horribl|terribl|deficient|mal)[aoe]?s? (?:atencion|servicio|trato|experiencia)"},
                {QUEJA, "(?:atencion|servicio|trato) (?:es |fue |muy |tan |una? |de )*(?:pesim|horribl|terribl|mal|deficient|indign|mrd|mierda|asco)\\w*"},
                {QUEJA, "(?:atend|trat)\\w+ (?:muy |super |re)?mal"},
                {QUEJA, "(?:grosero|grosera|maltrat|irrespet|negligen|humill|discrimin)\\w*"},
                {QUEJA, "nadie (?:" + nadie + " )?(?:contest|respond|atiend|ayud|da |dio |explic|solucion)\\w*"},
                {QUEJA, "(?:no|ni) (?:" + nadie + " )?(?:han |ha |quieren |quisieron |quiso )?(?:querido )?(?:contest|respond|atend|atiend|solucion|resolv|resuelv|ayud|explic)\\w*"},
                {QUEJA, "(?:enfermer|terapeuta|fisioterapeuta|medic|doctor|auxiliar|cuidador)[a-z]* .{0,40}(?:no|nunca) (?:volvi|regres|vin|vien|llego|asisti|aparec|se present)\\w*"},
                {QUEJA, "(?:me|le|lo|la|nos) (?:dejaron|dejo|hicieron|lastim\\w+|golpe\\w+|quem\\w+) .{0,30}(?:morad|herid|moreton|infect|lastimad|sangr|dolor|brazo)\\w*"},
                {QUEJA, "no (?:fue|fui|fuimos|fueron|ha sido|he sido|hemos sido) (?:bien |debidamente )?atendid\\w*|no cumpl\\w+ .{0,30}(?:horario|turno|visita|cita|servicio)\\w*"},
                {QUEJA, "(?:son|es|fue) lo peor"},
                {QUEJA, "(?:dejaron|dejo|dejan|djearon) caer|se (?:me |le |nos )?cayo"},
                {QUEJA, "(?:estoy|estamos|muy|quede|quedamos) (?:muy )?(?:inconform|insatisfech|molest|decepcion|indignad|disgustad)\\w*"},
                {QUEJA, "(?:falta de respeto|mala practica|error medico|mal procedimiento)"},
                {RECLAMO, "(?:no|ni) (?:" + nadie + " )?(?:han |ha |quieren |quisieron |quiso )?(?:querido )?(?:entreg|trai|traj|envi|autoriz|asign|program|devolv|devuelv|agend|dieron|daron|dan |acept)\\w*"},
                {RECLAMO, "(?:no|ni) (?:" + nadie + " )?(?:han |ha |he |hemos |estan |esta )?(?:vuelto a )?(?:recib|hac|hech|hicier|mand|pon)\\w* .{0,40}(?:medicament|terapia|curacion|cita|enfermer|insumo|panal|examen|tratamiento|visita)\\w*"},
                {RECLAMO, "(?:nego|negaron|niegan|negando)\\w* (?:la |el |las |los |mi |una? )?(?:cita|servicio|atencion|terapia|medicamento|autorizacion|insumo|examen|procedimiento)\\w*"},
                {RECLAMO, "(?:llev|sig|segu|estoy|estamos)\\w* .{0,40}(?:esperando|sin (?:recibir |el |la |los |las |su )?(?:respuesta|solucion|cita|terapia|medicamento|atencion|oxigeno|insumo|panal|tratamiento|visita|enfermer))\\w*"},
                {RECLAMO, "(?:cancel|incumpl|aplaz)\\w+ (?:con )?(?:la |el |las |los |mi |mis |su )?(?:cita|terapia|visita|servicio|sesion)\\w*"},
                {RECLAMO, "(?:(?:me|nos|le) cobr(?:aron|an|o)|cobr\\w+ (?:de mas|doble|algo|un valor)|cobro (?:injust|indebid|excesiv)\\w*)"},
                {RECLAMO, "(?:demora|retraso)s? (?:en|de|para|con) (?:la |el |las |los )?(?:cita|entrega|atencion|servicio|respuesta|terapia|autorizacion|medicamento)\\w*"},
                {RECLAMO, "(?:exijo|exigimos|vulner\\w+ .{0,30}derecho)"},
                {PETICION, "(?:solicito|solicitamos|requiero|requerimos|necesito|necesitamos|quisiera|pido|pedimos) .{0,50}(?:cita|autorizacion|historia clinica|medicamento|terapia|examen|insumo|orden medica|incapacidad|traslado|visita medica|enfermera|cuidador)\\w*"},
                {SUGERENCIA, "(?:sugiero|sugerimos|sugerirles?|deberian mejorar|podrian mejorar)"},
                {FELICITACION, "(?:excelente|maravillos[ao]|buenisim[ao]|gran) (?:atencion|servicio|trato|labor)"},
                {FELICITACION, "(?:agrade[cz]\\w+|gracias) .{0,60}(?:atencion (?:recibida|brindada|prestada)|buen trato|excelente|profesionalismo)"},
                {FELICITACION, "(?:felicito|felicitamos|felicitarlos|felicitar)"}
        };
        for (String[] f : frases) FRASES.put(Pattern.compile("(?<![a-z0-9])(?:" + f[1] + ")(?![a-z0-9])"), f[0]);
    }

    private final Map<String, Pattern> palabras = new LinkedHashMap<>();

    /**
     * @param encontradas palabras y frases, como aparecen en el texto
     * @param tipo        tipo de solicitud que indican; null si no lo indican (p. ej. solo «PQRS»)
     */
    record Hallazgo(Set<String> encontradas, String tipo) {
        boolean vacio() {
            return encontradas.isEmpty();
        }
    }

    VocabularioPqrsf(List<String> lista) {
        for (String original : lista) {
            // Los archivos de configuración se leen sin UTF-8: «petición» llega como «peticiÃ³n»
            String p = original.contains("Ã") ? new String(original.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8) : original;
            String limpia = Palabra.sinTildes(p).trim().replaceAll("\\s+", " ");
            if (limpia.isEmpty()) continue;
            String patron = Pattern.quote(limpia).replace(" ", "\\E\\s+\\Q");
            palabras.put(p.trim().toLowerCase(), Pattern.compile("(?<![a-z0-9])" + patron + "(?:s|es)?(?![a-z0-9])"));
        }
    }

    /** Busca las palabras y las frases en un texto. */
    Hallazgo buscar(String texto) {
        String t = Palabra.sinTildes(texto).replaceAll("\\s+", " ");
        Set<String> encontradas = new LinkedHashSet<>();
        Set<String> tipos = new LinkedHashSet<>();
        palabras.forEach((palabra, patron) -> {
            if (!patron.matcher(t).find()) return;
            encontradas.add(palabra);
            for (String[] tipo : TIPOS) if (Palabra.sinTildes(palabra).contains(tipo[0])) tipos.add(tipo[1]);
        });
        boolean conPalabra = !tipos.isEmpty();
        FRASES.forEach((patron, tipo) -> {
            Matcher m = patron.matcher(t);
            if (!m.find()) return;
            encontradas.add("«" + (m.group().length() > 60 ? m.group().substring(0, 60) + "…" : m.group()) + "»");
            // Si la persona ya dijo que es una queja, la frase no cambia el tipo
            if (!conPalabra) tipos.add(tipo);
        });
        return new Hallazgo(encontradas, masUrgente(tipos));
    }

    private static String masUrgente(Collection<String> tipos) {
        return PRIORIDAD.stream().filter(tipos::contains).findFirst().orElse(null);
    }
}
